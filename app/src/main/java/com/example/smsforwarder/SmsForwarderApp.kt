package com.example.smsforwarder

import android.app.Application
import com.example.smsforwarder.di.AppContainer

class SmsForwarderApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
