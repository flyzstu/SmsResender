package cn.wx2020.smsresender.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import cn.wx2020.smsresender.SmsResenderApp
import kotlinx.coroutines.launch

/**
 * 开机补偿入口。刻意只监听 BOOT_COMPLETED：
 * ColorOS 的 OplusAppStartupManager 把 USER_PRESENT 列入"进程不存在就丢"的受控 6 条，
 * 而 BOOT_COMPLETED 不在其中，死进程也能被拉起。
 *
 * 进程拉起时 Application.onCreate 已会触发一次补偿扫描；这里再显式调度定时与兜底闹钟，
 * 并做一次补偿（全流程幂等：uniqueWork + 去重键 + ForwardWorker 的 SUCCESS 短路）。
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val pending = goAsync()
        val app = context.applicationContext as SmsResenderApp
        val wakeLock = (context.getSystemService(Context.POWER_SERVICE) as? PowerManager)
            ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SmsResender:BootCatchUp")
            ?.apply {
                setReferenceCounted(false)
                try { acquire(60_000L) } catch (_: Exception) {}
            }
        app.container.applicationScope.launch {
            try {
                app.container.ensureWorkManagerComponentsEnabled()
                app.container.scheduleCatchUp()
                app.container.scheduleCatchUpAlarm()
                app.container.catchUpInbox()
            } finally {
                try { if (wakeLock?.isHeld == true) wakeLock.release() } catch (_: Exception) {}
                pending.finish()
            }
        }
    }
}
