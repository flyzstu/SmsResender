package cn.wx2020.smsresender.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.provider.Telephony
import android.util.Log
import cn.wx2020.smsresender.SmsResenderApp
import cn.wx2020.smsresender.core.ContentFingerprint
import cn.wx2020.smsresender.core.SimHelper
import kotlinx.coroutines.launch

/** 系统短信到达广播接收器：解析 PDU 与卡槽信息 → 交给容器按设置策略处理（goAsync即时转发 或 WorkManager调度） */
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

        Log.i(TAG, "收到短信广播：来自 $sender，卡槽=${simInfo.slot}，内容长度=${body.length}")

        val pendingResult = goAsync()
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val wakeLock = powerManager?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SmsResender:SmsReceiverWakeLock")?.apply {
            setReferenceCounted(false)
            try { acquire(25_000) } catch (_: Exception) {}
        }

        val container = (context.applicationContext as SmsResenderApp).container
        container.applicationScope.launch {
            try {
                // 广播路径主动按 (sender, body, date 时间窗) 反查系统 _id，
                // 与收件箱回扫归一到同一条；查不到则由正文指纹 + 5 分钟窗兜底。
                val systemId = container.inboxScanner.findSystemId(
                    address = sender,
                    body = body,
                    aroundDate = receivedAt,
                    windowMs = ContentFingerprint.DEDUP_WINDOW_MS,
                )
                container.handleIncomingSms(
                    sender = sender,
                    body = body,
                    receivedAt = receivedAt,
                    simSlot = simInfo.slot,
                    receiverPhone = simInfo.phoneNumber,
                    simDisplayName = simInfo.displayName,
                    systemSmsId = systemId,
                )
            } catch (e: Exception) {
                Log.e(TAG, "处理短信失败", e)
            } finally {
                try {
                    if (wakeLock?.isHeld == true) wakeLock.release()
                } catch (_: Exception) {}
                pendingResult.finish()
            }
        }
    }

    companion object {
        private const val TAG = "SmsReceiver"
    }
}
