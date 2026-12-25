package cn.wx2020.smsresender.core

import android.content.Context
import android.provider.BaseColumns
import android.provider.Telephony
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 系统收件箱一条短信的最小投影（`_id` 是补扫去重的首选键） */
data class InboxSms(
    val id: Long,
    val address: String,
    val body: String,
    val date: Long,
    val subId: Int?,
)

/**
 * 只读 `content://sms/inbox` 的扫描器 —— 不含去重、入库、转发逻辑。
 * 供 App 启动 / BOOT_COMPLETED / 定时 Alarm 触发的补偿扫描使用。
 */
class InboxScanner(private val context: Context) {

    suspend fun scan(limit: Int = 200): List<InboxSms> = withContext(Dispatchers.IO) {
        val out = ArrayList<InboxSms>(limit.coerceAtMost(64))
        try {
            val projection = arrayOf(
                BaseColumns._ID,
                Telephony.Sms.ADDRESS,
                Telephony.Sms.BODY,
                Telephony.Sms.DATE,
                Telephony.Sms.SUBSCRIPTION_ID,
            )
            context.contentResolver.query(
                Telephony.Sms.Inbox.CONTENT_URI,
                projection,
                null,
                null,
                "${Telephony.Sms.DATE} DESC",
            )?.use { cursor ->
                val idxId = cursor.getColumnIndex(BaseColumns._ID)
                val idxAddr = cursor.getColumnIndex(Telephony.Sms.ADDRESS)
                val idxBody = cursor.getColumnIndex(Telephony.Sms.BODY)
                val idxDate = cursor.getColumnIndex(Telephony.Sms.DATE)
                val idxSub = cursor.getColumnIndex(Telephony.Sms.SUBSCRIPTION_ID)
                if (idxId < 0 || idxAddr < 0 || idxBody < 0 || idxDate < 0) {
                    Log.w(TAG, "收件箱投影缺列，跳过补扫")
                    return@withContext out
                }
                while (cursor.moveToNext() && out.size < limit) {
                    val address = cursor.getString(idxAddr).orEmpty()
                    val body = cursor.getString(idxBody).orEmpty()
                    if (address.isEmpty() || body.isEmpty()) continue
                    val subId = if (idxSub >= 0 && !cursor.isNull(idxSub)) cursor.getInt(idxSub) else null
                    out.add(
                        InboxSms(
                            id = cursor.getLong(idxId),
                            address = address,
                            body = body,
                            date = cursor.getLong(idxDate),
                            subId = subId,
                        ),
                    )
                }
            }
        } catch (e: Exception) {
            // 无 READ_SMS 权限 / 厂商 Provider 限制时静默返回已扫到的部分，不能影响主流程
            Log.w(TAG, "扫描系统收件箱失败：${e.message}")
        }
        out
    }

    /**
     * 广播路径补系统 _id：按 (address, body, date 时间窗) 反查收件箱。
     * 广播只有 PDU 时间戳（与收件箱 date 可差几十秒），且拿不到 _id；
     * 查到后让广播与回扫归一到同一条记录。查不到（如广播早于入库）时返回 null，
     * 由正文指纹 + 5 分钟窗兜底。
     */
    suspend fun findSystemId(
        address: String,
        body: String,
        aroundDate: Long,
        windowMs: Long,
    ): Long? = withContext(Dispatchers.IO) {
        try {
            val selection =
                "${Telephony.Sms.ADDRESS}=? AND ${Telephony.Sms.BODY}=? AND " +
                    "${Telephony.Sms.DATE} BETWEEN ? AND ?"
            val args = arrayOf(
                address,
                body,
                (aroundDate - windowMs).toString(),
                (aroundDate + windowMs).toString(),
            )
            context.contentResolver.query(
                Telephony.Sms.Inbox.CONTENT_URI,
                arrayOf(BaseColumns._ID),
                selection,
                args,
                "${Telephony.Sms.DATE} ASC",
            )?.use { cursor ->
                val idxId = cursor.getColumnIndex(BaseColumns._ID)
                if (idxId >= 0 && cursor.moveToFirst()) {
                    return@withContext cursor.getLong(idxId)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "按正文反查系统 _id 失败：${e.message}")
        }
        null
    }

    companion object {
        private const val TAG = "InboxScanner"
    }
}
