package cn.wx2020.smsresender.di

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import cn.wx2020.smsresender.core.ForwardEngine
import cn.wx2020.smsresender.core.HttpForwarder
import cn.wx2020.smsresender.core.SimHelper
import cn.wx2020.smsresender.data.SettingsRepository
import cn.wx2020.smsresender.data.db.AppDatabase
import cn.wx2020.smsresender.data.db.MessageDao
import cn.wx2020.smsresender.data.db.MessageEntity
import cn.wx2020.smsresender.data.db.RuleDao
import cn.wx2020.smsresender.data.model.ForwardStatus
import cn.wx2020.smsresender.notify.FailureNotifier
import cn.wx2020.smsresender.work.ForwardWorker
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeUnit as TimeUnit2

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

    /** 短信到达入口：规则决策 → 入库 → 转发策略分流（goAsync 即时转发 或 默认 WorkManager 队列） */
    suspend fun handleIncomingSms(
        sender: String,
        body: String,
        receivedAt: Long,
        simSlot: Int? = null,
        receiverPhone: String? = null,
        simDisplayName: String? = null,
    ) {
        val settings = settingsRepository.current()
        val rules = ruleDao.getEnabled()
        val decision = cn.wx2020.smsresender.core.RuleMatcher.decide(
            forwardAll = settings.forwardAll,
            rules = rules,
            sender = sender,
            body = body,
        )
        val status = if (decision.shouldForward) ForwardStatus.PENDING else ForwardStatus.SKIPPED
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
        )
        val id = messageDao.insert(entity)
        if (status == ForwardStatus.PENDING) {
            if (settings.directForward) {
                // 打开开关：使用 goAsync 协程就地直接发起 HTTP 转发
                val insertedMessage = entity.copy(id = id)
                val updated = try {
                    forwardEngine.forward(insertedMessage)
                } catch (e: Exception) {
                    android.util.Log.e("AppContainer", "goAsync直接转发异常: ${e.message}", e)
                    null
                }
                // 若直接转发未成功（如离线/异常），则交由 WorkManager 在后台等待网络并重试
                if (updated?.status != ForwardStatus.SUCCESS) {
                    enqueueForward(id)
                }
            } else {
                // 关闭开关：默认交由 WorkManager 队列调度
                enqueueForward(id)
            }
        }
    }

    /** 从系统收件箱导入最近短信（去重），用于验收/补录，返回导入条数 */
    suspend fun importFromInbox(limit: Int = 20): Int = withContext(Dispatchers.IO) {
        val existing = messageDao.getAllOnce()
            .mapTo(HashSet()) { "${it.sender}|${it.body}|${it.receivedAt}" }
        var imported = 0
        appContext.contentResolver.query(
            android.provider.Telephony.Sms.CONTENT_URI,
            arrayOf(
                android.provider.Telephony.Sms.ADDRESS,
                android.provider.Telephony.Sms.BODY,
                android.provider.Telephony.Sms.DATE,
                android.provider.Telephony.Sms.SUBSCRIPTION_ID,
            ),
            null,
            null,
            "${android.provider.Telephony.Sms.DATE} DESC",
        )?.use { cursor ->
            val addrIdx = cursor.getColumnIndexOrThrow(android.provider.Telephony.Sms.ADDRESS)
            val bodyIdx = cursor.getColumnIndexOrThrow(android.provider.Telephony.Sms.BODY)
            val dateIdx = cursor.getColumnIndexOrThrow(android.provider.Telephony.Sms.DATE)
            val subIdx = cursor.getColumnIndex(android.provider.Telephony.Sms.SUBSCRIPTION_ID)
            while (cursor.moveToNext() && imported < limit) {
                val sender = cursor.getString(addrIdx) ?: continue
                val text = cursor.getString(bodyIdx) ?: continue
                val date = cursor.getLong(dateIdx)
                val subId = if (subIdx >= 0 && !cursor.isNull(subIdx)) cursor.getInt(subIdx) else -1
                val simInfo = SimHelper.getSimInfo(appContext, subId, -1)

                val key = "$sender|$text|$date"
                if (key in existing) continue
                existing.add(key)
                handleIncomingSms(
                    sender = sender,
                    body = text,
                    receivedAt = date,
                    simSlot = simInfo.slot,
                    receiverPhone = simInfo.phoneNumber,
                    simDisplayName = simInfo.displayName,
                )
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
}
