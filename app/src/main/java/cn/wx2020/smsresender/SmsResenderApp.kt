package cn.wx2020.smsresender

import android.app.Application
import cn.wx2020.smsresender.di.AppContainer
import kotlinx.coroutines.launch

class SmsResenderApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // 每次进程启动（用户打开 App / 开机广播拉起）都补扫一次，并恢复被 ROM 禁用的调度组件。
        // 开机场景 BootReceiver 也会显式做一遍，全流程幂等（去重键 + uniqueWork + SUCCESS 短路）。
        container.applicationScope.launch {
            container.ensureWorkManagerComponentsEnabled()
            container.catchUpInbox()
            container.scheduleCatchUp()
            container.scheduleCatchUpAlarm()
        }
    }
}

/** 兼容别名 */
typealias SmsForwarderApp = SmsResenderApp
