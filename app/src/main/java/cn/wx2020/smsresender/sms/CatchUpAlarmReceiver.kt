package cn.wx2020.smsresender.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.util.Log
import cn.wx2020.smsresender.SmsResenderApp
import kotlinx.coroutines.launch

/**
 * 不依赖 WorkManager 调度组件的兜底闹钟（30 分钟一次，由 AppContainer.scheduleCatchUpAlarm 安排）。
 *
 * ROM 把 SystemJobService / RescheduleReceiver 禁用时，WorkManager 的定时任务不会跑；
 * 这里用 forceDirect=true 直接调用转发引擎，确保"无用户交互"时积压短信也能真正发出去。
 * 默认转发模式未被改变（direct_forward 仍为 false，主链路仍走 WorkManager）。
 */
class CatchUpAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val app = context.applicationContext as SmsResenderApp
        val wakeLock = (context.getSystemService(Context.POWER_SERVICE) as? PowerManager)
            ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SmsResender:AlarmCatchUp")
            ?.apply {
                setReferenceCounted(false)
                // 直发路径最长 connect 15s + read 20s，留足余量
                try { acquire(90_000L) } catch (_: Exception) {}
            }
        app.container.applicationScope.launch {
            try {
                val result = app.container.catchUpInbox(forceDirect = true)
                if (result.scanned > 0 || result.requeued > 0) {
                    Log.i(TAG, "闹钟补偿：scanned=${result.scanned} inserted=${result.inserted} requeued=${result.requeued}")
                }
            } catch (e: Exception) {
                Log.e(TAG, "闹钟补偿失败：${e.message}", e)
            } finally {
                try { if (wakeLock?.isHeld == true) wakeLock.release() } catch (_: Exception) {}
                pending.finish()
            }
        }
    }

    companion object {
        private const val TAG = "CatchUpAlarm"
    }
}
