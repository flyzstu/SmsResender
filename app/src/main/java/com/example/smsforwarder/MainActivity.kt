package com.example.smsforwarder

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.smsforwarder.ui.SmsApp
import com.example.smsforwarder.ui.theme.SmsForwarderTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as SmsForwarderApp).container
        setContent {
            SmsForwarderTheme {
                SmsApp(container = container)
            }
        }
    }
}
