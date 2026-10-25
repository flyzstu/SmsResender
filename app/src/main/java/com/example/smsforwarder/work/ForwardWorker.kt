package com.example.smsforwarder.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.smsforwarder.SmsForwarderApp
import com.example.smsforwarder.data.model.ForwardStatus

/**
 * 转发任务：由 [com.example.smsforwarder.sms.SmsReceiver] 入队，
 * 支持 NetworkType.CONNECTED 约束与指数退避重试。
 */
class ForwardWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val messageId = inputData.getLong(KEY_MESSAGE_ID, -1L)
        if (messageId < 0) return Result.failure()

        val container = (applicationContext as SmsForwarderApp).container
        val message = container.messageDao.getById(messageId) ?: return Result.failure()
        if (message.status == ForwardStatus.SUCCESS) return Result.success()

        val updated = container.forwardEngine.forward(message)

        return if (updated.status == ForwardStatus.SUCCESS) {
            Result.success()
        } else {
            val settings = container.settingsRepository.current()
            if (updated.attempts < settings.maxAttempts) Result.retry() else Result.failure()
        }
    }

    companion object {
        const val KEY_MESSAGE_ID = "message_id"
        const val TAG = "sms-forward"
    }
}
