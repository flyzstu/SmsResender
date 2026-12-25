package cn.wx2020.smsresender.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import cn.wx2020.smsresender.SmsResenderApp
import cn.wx2020.smsresender.data.model.ForwardStatus

/**
 * 转发任务：由 [cn.wx2020.smsresender.sms.SmsReceiver] 入队，
 * 支持 NetworkType.CONNECTED 约束与指数退避重试。
 */
class ForwardWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val messageId = inputData.getLong(KEY_MESSAGE_ID, -1L)
        if (messageId < 0) return Result.failure()

        val container = (applicationContext as SmsResenderApp).container
        val message = container.messageDao.getById(messageId) ?: return Result.failure()
        if (message.status == ForwardStatus.SUCCESS) return Result.success()

        val updated = container.forwardEngine.forward(message)

        // SKIPPED = 发出前重复校验命中，属于正常结束，不能 retry（否则无限循环）
        if (updated.status == ForwardStatus.SUCCESS || updated.status == ForwardStatus.SKIPPED) {
            return Result.success()
        }
        val settings = container.settingsRepository.current()
        return if (updated.attempts < settings.maxAttempts) Result.retry() else Result.failure()
    }

    companion object {
        const val KEY_MESSAGE_ID = "message_id"
        const val TAG = "sms-forward"
    }
}
