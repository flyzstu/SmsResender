package cn.wx2020.smsresender

import android.app.Application
import cn.wx2020.smsresender.di.AppContainer

class SmsResenderApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

/** 兼容别名 */
typealias SmsForwarderApp = SmsResenderApp
