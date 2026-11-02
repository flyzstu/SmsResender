package cn.wx2020.smsresender

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import cn.wx2020.smsresender.ui.SmsApp
import cn.wx2020.smsresender.ui.theme.SmsResenderTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as SmsResenderApp).container
        setContent {
            SmsResenderTheme {
                SmsApp(container = container)
            }
        }
    }
}
