package cn.wx2020.smsresender.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.util.Log
import cn.wx2020.smsresender.SmsResenderApp
import cn.wx2020.smsresender.core.SimHelper
import kotlinx.coroutines.launch

/** 系统短信到达广播接收器：解析 PDU 与卡槽信息 → 交给容器决策并入库/入队 */
class SmsReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (messages.isNullOrEmpty()) return

        val sender = messages.firstNotNullOfOrNull { it.originatingAddress } ?: return
        // 多段 PDU 在同一个 intent 中到达时按顺序拼接
        val body = messages.joinToString("") { it.displayMessageBody.orEmpty() }
        val receivedAt = messages.maxOfOrNull { it.timestampMillis } ?: System.currentTimeMillis()
        val simInfo = SimHelper.extractSimInfo(context, intent)

        val pendingResult = goAsync()
        val container = (context.applicationContext as SmsResenderApp).container
        container.applicationScope.launch {
            try {
                container.handleIncomingSms(
                    sender = sender,
                    body = body,
                    receivedAt = receivedAt,
                    simSlot = simInfo.slot,
                    receiverPhone = simInfo.phoneNumber,
                    simDisplayName = simInfo.displayName,
                )
            } catch (e: Exception) {
                Log.e(TAG, "处理短信失败", e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private const val TAG = "SmsReceiver"
    }
}
