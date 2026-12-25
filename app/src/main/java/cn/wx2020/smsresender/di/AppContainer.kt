package cn.wx2020.smsresender.di

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.SystemClock
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import cn.wx2020.smsresender.core.ContentFingerprint
import cn.wx2020.smsresender.core.ForwardEngine
import cn.wx2020.smsresender.core.HttpForwarder
import cn.wx2020.smsresender.core.InboxScanner
import cn.wx2020.smsresender.core.IngestPolicy
import cn.wx2020.smsresender.core.RuleMatcher
import cn.wx2020.smsresender.core.SimHelper
import cn.wx2020.smsresender.data.SettingsRepository
import cn.wx2020.smsresender.data.db.AppDatabase
import cn.wx2020.smsresender.data.db.MessageDao
import cn.wx2020.smsresender.data.db.MessageEntity
import cn.wx2020.smsresender.data.db.RuleDao
import cn.wx2020.smsresender.data.model.ForwardStatus
import cn.wx2020.smsresender.notify.FailureNotifier
import cn.wx2020.smsresender.sms.CatchUpAlarmReceiver
import cn.wx2020.smsresender.work.ForwardWorker
import cn.wx2020.smsresender.work.InboxRescanWorker
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeUnit as TimeUnit2

/** 入库结果，供补偿扫描统计（重复短信不再产生第二次入库/转发/通知） */
enum class IngestOutcome {
    INSERTED,
    REQUEUED,
    SKIPPED_DUPLICATE,
    SKIPPED_BY_RULE,
}

/** 一次补偿扫描的结果 */
data class CatchUpResult(
    val scanned: Int = 0,
    val inserted: Int = 0,
    val requeued: Int = 0,
    val skipped: Int = 0,
)

/**
 * 轻量手动依赖注入容器（规模小，不引入注解处理器）。
 * 应用进程内单例，由 [cn.wx2020.smsresender.SmsResenderApp] 持有。
 */
class AppContainer(private val appContext: Context) {

    val applicationScope: CoroutineScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, e ->
            android.util.Log.e("SmsResender", "后台协程未捕获异常", e)
        },
    )

    private val database: AppDatabase by lazy { AppDatabase.build(appContext) }

    val messageDao: MessageDao get() = database.messageDao()
    val ruleDao: RuleDao get() = database.ruleDao()

    val settingsRepository: SettingsRepository by lazy { SettingsRepository(appContext) }

    val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    val httpForwarder: HttpForwarder by lazy { HttpForwarder(httpClient) }

    val forwardEngine: ForwardEngine by lazy {
        ForwardEngine(messageDao, settingsRepository, httpForwarder, FailureNotifier(appContext))
    }

    val inboxScanner: InboxScanner by lazy { InboxScanner(appContext) }

    /**
     * 补偿扫描互斥：App 启动 / BOOT_COMPLETED / PeriodicWork / Alarm 四处都会触发，
     * 并发扫描会各自查不到对方刚插入的记录 ⇒ 重复入库。必须串行。
     */
    private val catchUpMutex = Mutex()

    /** 短信到达入口：去重 → 规则决策 → 入库 → 转发策略分流（goAsync 即时转发 或 默认 WorkManager 队列） */
    suspend fun handleIncomingSms(
        sender: String,
        body: String,
        receivedAt: Long,
        simSlot: Int? = null,
        receiverPhone: String? = null,
        simDisplayName: String? = null,
        systemSmsId: Long? = null,
        /** 仅补偿扫描的 Alarm 兜底路径使用：绕过 WorkManager 直接执行，避免组件被禁用时永久积压 */
        forceDirect: Boolean = false,
        /** true = 只归档不转发（回扫历史短信）；实时广播路径保持默认 false */
        ingestOnly: Boolean = false,
    ): IngestOutcome {
        val settings = settingsRepository.current()
        val rules = ruleDao.getEnabled()
        val decision = RuleMatcher.decide(
            forwardAll = settings.forwardAll,
            rules = rules,
            sender = sender,
            body = body,
        )

        // 去重：优先系统 _id，回退正文指纹 + 5 分钟窗
        // （广播走 PDU timestampMillis、回扫走收件箱 date，真机实证可差 36s）
        val fingerprint = ContentFingerprint.compute(sender, body)
        val duplicate = systemSmsId?.let { messageDao.getBySystemSmsId(it) }
            ?: messageDao.findByFingerprint(
                fingerprint = fingerprint,
                from = receivedAt - ContentFingerprint.DEDUP_WINDOW_MS,
                to = receivedAt + ContentFingerprint.DEDUP_WINDOW_MS,
            )
        if (duplicate != null) {
            // SKIPPED（归档/规则跳过）与 SUCCESS 永不回炉；只有 PENDING/FAILED 可重入队
            if (ingestOnly || !decision.shouldForward || !IngestPolicy.shouldRequeueExisting(duplicate.status)) {
                return IngestOutcome.SKIPPED_DUPLICATE
            }
            // 已存在但未成功：补齐 _id、清零重试计数后重新入队，不重复入库
            val repaired = duplicate.copy(
                systemSmsId = duplicate.systemSmsId ?: systemSmsId,
                fingerprint = duplicate.fingerprint ?: fingerprint,
                status = ForwardStatus.PENDING,
                attempts = 0,
                lastError = null,
                responsePreview = null,
                forwardedAt = null,
            )
            messageDao.update(repaired)
            dispatchForward(repaired, settings.directForward || forceDirect)
            return IngestOutcome.REQUEUED
        }

        // 补录历史一律 SKIPPED 只归档；实时新短信才按规则转发
        val shouldForward = decision.shouldForward && !ingestOnly
        val status = if (shouldForward) ForwardStatus.PENDING else ForwardStatus.SKIPPED
        val entity = MessageEntity(
            sender = sender,
            body = body,
            receivedAt = receivedAt,
            status = status,
            matchedRuleId = decision.matchedRule?.id,
            matchedRuleName = decision.matchedRule?.name,
            simSlot = simSlot,
            receiverPhone = receiverPhone,
            simDisplayName = simDisplayName,
            systemSmsId = systemSmsId,
            fingerprint = fingerprint,
        )
        val id = messageDao.insert(entity)
        if (status == ForwardStatus.PENDING) {
            dispatchForward(entity.copy(id = id), settings.directForward || forceDirect)
        }
        return IngestOutcome.INSERTED
    }

    /** 统一转发分流：默认 WorkManager；forceDirect 只用于无用户交互的兜底补偿 */
    private suspend fun dispatchForward(message: MessageEntity, direct: Boolean) {
        if (!direct) {
            enqueueForward(message.id)
            return
        }
        val updated = try {
            forwardEngine.forward(message)
        } catch (e: Exception) {
            Log.e("AppContainer", "兜底直接转发异常: ${e.message}", e)
            null
        }
        // SKIPPED 表示发出前重复校验命中，不该再入队（否则同样会反复走一遍）
        if (updated?.status != ForwardStatus.SUCCESS && updated?.status != ForwardStatus.SKIPPED) {
            enqueueForward(message.id)
        }
    }

    /** 定向去重：按 systemSmsId 分组保留 MIN(id)，只删重复行；NULL 行与其他表不动 */
    suspend fun deduplicateMessages(): Int = withContext(Dispatchers.IO) {
        messageDao.deleteDuplicateBySystemId()
    }

    /**
     * 补偿扫描：每次 App 启动 / BOOT_COMPLETED / 定时触发时调用。
     * 把系统收件箱里尚未成功转发的短信补录 Room 并入队；Room 里遗留的 PENDING/FAILED 也重新入队。
     * uniqueWork + ForwardWorker 的 SUCCESS 短路保证不会重复转发。
     */
    suspend fun catchUpInbox(limit: Int = 200, forceDirect: Boolean = false): CatchUpResult = withContext(Dispatchers.IO) {
        catchUpMutex.withLock {
        ensureWorkManagerComponentsEnabled()
        // now 必须是本次扫描时刻（不是进程启动时刻）；开关关闭时完全退回只归档
        val scanTimeMillis = System.currentTimeMillis()
        val replayEnabled = settingsRepository.current().catchUpReplayEnabled
        val inbox = inboxScanner.scan(limit)
        var inserted = 0
        var requeued = 0
        var skipped = 0
        for (item in inbox) {
            val simInfo = SimHelper.getSimInfo(appContext, item.subId ?: -1, -1)
            when (
                handleIncomingSms(
                    sender = item.address,
                    body = item.body,
                    receivedAt = item.date,
                    simSlot = simInfo.slot,
                    receiverPhone = simInfo.phoneNumber,
                    simDisplayName = simInfo.displayName,
                    systemSmsId = item.id,
                    forceDirect = forceDirect,
                    // 近 7 天（扫描时刻算）才允许转发，更早的只归档；开关关闭则全部只归档
                    ingestOnly = !IngestPolicy.shouldForwardOnCatchUp(item.date, scanTimeMillis, replayEnabled),
                )
            ) {
                IngestOutcome.INSERTED -> inserted++
                IngestOutcome.REQUEUED -> requeued++
                else -> skipped++
            }
        }
        // 收件箱 limit 之外、Room 里仍卡住的记录（PENDING/FAILED）：套同一 7 天窗口，
        // 按 receivedAt 升序取最旧的 20 条，防止失败积压一次性冲出去。
        if (replayEnabled) {
            val stuckToRequeue = messageDao.getUnforwarded()
                .filter { IngestPolicy.shouldForwardOnCatchUp(it.receivedAt, scanTimeMillis, replayEnabled) }
                .sortedBy { it.receivedAt }
                .take(IngestPolicy.MAX_STUCK_REQUEUE_PER_SCAN)
            for (stuck in stuckToRequeue) {
                enqueueForward(stuck.id)
            }
        }
        val result = CatchUpResult(inbox.size, inserted, requeued, skipped)
        if (inbox.isNotEmpty() || requeued > 0) {
            Log.i(TAG, "补偿扫描：scanned=${result.scanned} inserted=$inserted requeued=$requeued skipped=$skipped")
        }
        result
        }
    }

    /** 兼容旧调用：手动导入系统短信最近 N 条（去重），返回新导入条数，-1 表示无权限 */
    suspend fun importFromInbox(limit: Int = 20): Int = withContext(Dispatchers.IO) {
        val inbox = inboxScanner.scan(limit)
        var imported = 0
        for (item in inbox) {
            val simInfo = SimHelper.getSimInfo(appContext, item.subId ?: -1, -1)
            if (handleIncomingSms(
                    sender = item.address,
                    body = item.body,
                    receivedAt = item.date,
                    simSlot = simInfo.slot,
                    receiverPhone = simInfo.phoneNumber,
                    simDisplayName = simInfo.displayName,
                    systemSmsId = item.id,
                ) == IngestOutcome.INSERTED
            ) {
                imported++
            }
        }
        imported
    }

    /** 入队一次转发任务：等待网络、指数退避、按消息 ID 去重 */
    fun enqueueForward(messageId: Long) {
        val request = OneTimeWorkRequestBuilder<ForwardWorker>()
            .setInputData(workDataOf(ForwardWorker.KEY_MESSAGE_ID to messageId))
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit2.SECONDS)
            .addTag(ForwardWorker.TAG)
            .build()
        WorkManager.getInstance(appContext)
            .enqueueUniqueWork("forward-$messageId", ExistingWorkPolicy.REPLACE, request)
    }

    /**
     * 缺陷④兜底：ColorOS 会把 SystemJobService / RescheduleReceiver 置为 disabled，
     * 导致 WorkManager 任务无人调度。App 启动 / 开机广播时重新启用本 App 的这两个组件。
     */
    fun ensureWorkManagerComponentsEnabled() {
        enableIfDisabled("androidx.work.impl.background.systemjob.SystemJobService")
        enableIfDisabled("androidx.work.impl.background.systemalarm.RescheduleReceiver")
    }

    private fun enableIfDisabled(className: String) {
        try {
            val component = ComponentName(appContext, className)
            val pm = appContext.packageManager
            if (pm.getComponentEnabledSetting(component) == PackageManager.COMPONENT_ENABLED_STATE_DISABLED) {
                pm.setComponentEnabledSetting(
                    component,
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP,
                )
                Log.i(TAG, "已重新启用 WorkManager 组件: $className")
            }
        } catch (e: Exception) {
            Log.w(TAG, "重新启用 $className 失败：${e.message}")
        }
    }

    /** 15 分钟周期的补偿扫描（不要求网络：扫描本身离线可做，入队的转发任务才要求网络） */
    fun scheduleCatchUp() {
        ensureWorkManagerComponentsEnabled()
        val request = PeriodicWorkRequestBuilder<InboxRescanWorker>(15, TimeUnit.MINUTES)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.NOT_REQUIRED)
                    .build(),
            )
            .addTag(InboxRescanWorker.TAG)
            .build()
        WorkManager.getInstance(appContext)
            .enqueueUniquePeriodicWork("sms-catchup", ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    /**
     * 不依赖 WorkManager 的兜底闹钟：30 分钟一次唤醒 [CatchUpAlarmReceiver]。
     * 即便 ROM 再次禁用 JobScheduler 组件，也能在无人交互时把积压短信冲刷掉。
     */
    fun scheduleCatchUpAlarm() {
        val alarm = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(appContext, CatchUpAlarmReceiver::class.java)
        val pi = PendingIntent.getBroadcast(
            appContext,
            ALARM_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        try {
            alarm.setInexactRepeating(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + ALARM_INTERVAL_MS,
                ALARM_INTERVAL_MS,
                pi,
            )
        } catch (e: Exception) {
            Log.w(TAG, "安排补偿闹钟失败：${e.message}")
        }
    }

    companion object {
        private const val TAG = "AppContainer"
        private const val ALARM_REQUEST_CODE = 1001
        private const val ALARM_INTERVAL_MS = 30L * 60 * 1000
    }
}
