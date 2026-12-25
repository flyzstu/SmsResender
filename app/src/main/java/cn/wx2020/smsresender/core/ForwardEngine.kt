package cn.wx2020.smsresender.core

import cn.wx2020.smsresender.data.db.MessageDao
import cn.wx2020.smsresender.core.ContentFingerprint
import cn.wx2020.smsresender.data.db.MessageEntity
import cn.wx2020.smsresender.data.SettingsRepository
import cn.wx2020.smsresender.data.model.ForwardStatus
import cn.wx2020.smsresender.notify.FailureNotifier

/** 转发引擎：执行一次转发并把结果写回数据库 */
class ForwardEngine(
    private val messageDao: MessageDao,
    private val settingsRepository: SettingsRepository,
    private val httpForwarder: HttpForwarder,
    private val failureNotifier: FailureNotifier,
) {
    suspend fun forward(message: MessageEntity): MessageEntity {
        // 幂等：补偿扫描（WorkManager / Alarm 兜底）可能与在途任务撞车，已成功的绝不重发
        if (message.status == ForwardStatus.SUCCESS) return message

        // 发出前再查一次：同一短信（systemSmsId 优先，回退 sender+body+3s）若已有
        // SUCCESS 或 PENDING/已入队的记录，直接跳过，不再发 HTTP、不再外发。
        // 两条路径（goAsync 直发 / WorkManager ForwardWorker）都经过这里，统一拦截。
        val fingerprint = ContentFingerprint.compute(message.sender, message.body)
        val duplicate: MessageEntity? =
            (if (message.systemSmsId != null) {
                messageDao.getBySystemSmsIdExcluding(message.systemSmsId, message.id)
            } else {
                null
            }) ?: messageDao.findByFingerprintExcluding(
                fingerprint = fingerprint,
                from = message.receivedAt - ContentFingerprint.DEDUP_WINDOW_MS,
                to = message.receivedAt + ContentFingerprint.DEDUP_WINDOW_MS,
                excludeId = message.id,
            )
        if (duplicate != null &&
            (duplicate.status == ForwardStatus.SUCCESS || duplicate.status == ForwardStatus.PENDING)
        ) {
            val skipped = message.copy(
                status = ForwardStatus.SKIPPED,
                lastError = "重复短信：已有记录 id=${duplicate.id}（${duplicate.status}），跳过外发",
            )
            messageDao.update(skipped)
            return skipped
        }

        val settings = settingsRepository.current()

        if (!settings.configured) {
            val updated = message.copy(
                status = ForwardStatus.FAILED,
                attempts = message.attempts + 1,
                lastError = "转发 API 未配置，请在「设置」中完成配置",
            )
            messageDao.update(updated)
            return updated
        }

        return when (val result = httpForwarder.send(
            settings = settings,
            sender = message.sender,
            body = message.body,
            receivedAt = message.receivedAt,
            receiver = message.receiverPhone,
            simSlot = message.simSlot,
            simName = message.simDisplayName,
            deviceModel = android.os.Build.MODEL,
        )) {
            is HttpForwarder.Result.Success -> {
                val updated = message.copy(
                    status = ForwardStatus.SUCCESS,
                    attempts = message.attempts + 1,
                    forwardedAt = System.currentTimeMillis(),
                    lastError = null,
                    responsePreview = "HTTP ${result.code}\n${result.body}".take(500).ifBlank { null },
                )
                messageDao.update(updated)
                updated
            }
            is HttpForwarder.Result.Failure -> {
                val updated = message.copy(
                    status = ForwardStatus.FAILED,
                    attempts = message.attempts + 1,
                    lastError = listOfNotNull(result.message, result.body?.take(300))
                        .joinToString("\n")
                        .take(500),
                )
                messageDao.update(updated)
                if (settings.notifyOnFailure) failureNotifier.notifyFailure(updated)
                updated
            }
        }
    }
}
