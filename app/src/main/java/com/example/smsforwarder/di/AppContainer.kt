package com.example.smsforwarder.di

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.example.smsforwarder.core.ForwardEngine
import com.example.smsforwarder.core.HttpForwarder
import com.example.smsforwarder.data.SettingsRepository
import com.example.smsforwarder.data.db.AppDatabase
import com.example.smsforwarder.data.db.MessageDao
import com.example.smsforwarder.data.db.MessageEntity
import com.example.smsforwarder.data.db.RuleDao
import com.example.smsforwarder.data.model.ForwardStatus
import com.example.smsforwarder.notify.FailureNotifier
import com.example.smsforwarder.work.ForwardWorker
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
 * 应用进程内单例，由 [com.example.smsforwarder.SmsForwarderApp] 持有。
 */
class AppContainer(private val appContext: Context) {

    val applicationScope: CoroutineScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, e ->
            android.util.Log.e("SmsForwarder", "后台协程未捕获异常", e)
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

    /** 短信到达入口：规则决策 → 入库 → 需要转发则入队 Worker */
    suspend fun handleIncomingSms(sender: String, body: String, receivedAt: Long) {
        val settings = settingsRepository.current()
        val rules = ruleDao.getEnabled()
        val decision = com.example.smsforwarder.core.RuleMatcher.decide(
            forwardAll = settings.forwardAll,
            rules = rules,
            sender = sender,
            body = body,
        )
        val status = if (decision.shouldForward) ForwardStatus.PENDING else ForwardStatus.SKIPPED
        val id = messageDao.insert(
            MessageEntity(
                sender = sender,
                body = body,
                receivedAt = receivedAt,
                status = status,
                matchedRuleId = decision.matchedRule?.id,
                matchedRuleName = decision.matchedRule?.name,
            ),
        )
        if (status == ForwardStatus.PENDING) enqueueForward(id)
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
            ),
            null,
            null,
            "${android.provider.Telephony.Sms.DATE} DESC",
        )?.use { cursor ->
            val addrIdx = cursor.getColumnIndexOrThrow(android.provider.Telephony.Sms.ADDRESS)
            val bodyIdx = cursor.getColumnIndexOrThrow(android.provider.Telephony.Sms.BODY)
            val dateIdx = cursor.getColumnIndexOrThrow(android.provider.Telephony.Sms.DATE)
            while (cursor.moveToNext() && imported < limit) {
                val sender = cursor.getString(addrIdx) ?: continue
                val text = cursor.getString(bodyIdx) ?: continue
                val date = cursor.getLong(dateIdx)
                val key = "$sender|$text|$date"
                if (key in existing) continue
                existing.add(key)
                handleIncomingSms(sender, text, date)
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
