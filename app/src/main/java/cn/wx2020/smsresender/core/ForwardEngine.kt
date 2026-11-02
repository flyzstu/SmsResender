package cn.wx2020.smsresender.core

import cn.wx2020.smsresender.data.db.MessageDao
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
