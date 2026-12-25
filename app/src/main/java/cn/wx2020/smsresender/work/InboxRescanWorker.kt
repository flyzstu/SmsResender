package cn.wx2020.smsresender.work

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import cn.wx2020.smsresender.SmsResenderApp

/**
 * 15 分钟周期的补偿扫描任务：扫 content://sms，把未成功转发的短信补录并入队。
 * 扫描本身不要求网络；真正发 HTTP 的 [ForwardWorker] 才有 NetworkType.CONNECTED 约束。
 */
class InboxRescanWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = try {
        (applicationContext as SmsResenderApp).container.catchUpInbox()
        Result.success()
    } catch (e: Exception) {
        Log.e(TAG, "补偿扫描失败：${e.message}", e)
        Result.retry()
    }

    companion object {
        const val TAG = "sms-catchup"
    }
}
