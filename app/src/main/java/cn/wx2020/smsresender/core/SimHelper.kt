package cn.wx2020.smsresender.core

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.SubscriptionInfo
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import java.util.Locale

/**
 * 接收短信时的单次 SIM 卡与电话信息
 */
data class SimInfo(
    val slot: Int? = null,
    val phoneNumber: String? = null,
    val displayName: String? = null,
)

/**
 * 卡槽概览信息
 */
data class SlotOverview(
    val slotIndex: Int,              // 1-based (1, 2)
    val isPresent: Boolean,          // 卡槽是否有卡
    val displayName: String,         // 显示名，如 "中国移动"
    val carrierName: String,         // 运营商，如 "中国移动"
    val phoneNumber: String?,        // 手机号码（若未写入则为 null）
    val subscriptionId: Int = -1,
)

/**
 * 设备与所有卡槽概览
 */
data class DeviceSimOverview(
    val brand: String,               // 品牌，如 "OPPO"
    val manufacturer: String,        // 制造厂商
    val model: String,               // 型号，如 "PHZ110"
    val marketName: String,          // 完整展示名，如 "OPPO PHZ110"
    val androidVersion: String,      // 系统版本，如 "Android 14 (API 34)"
    val slots: List<SlotOverview>,
)

object SimHelper {

    /** 从广播 Intent 中解析卡槽及手机号 */
    fun extractSimInfo(context: Context, intent: Intent): SimInfo {
        val subId = findSubscriptionId(intent)
        val slotIndex = findSlotIndex(intent)
        return getSimInfo(context, subId, slotIndex)
    }

    private fun findSubscriptionId(intent: Intent): Int {
        val keys = arrayOf(
            "subscription",
            "android.telephony.extra.SUBSCRIPTION_INDEX",
            "sub_id",
            "subscription_id",
        )
        for (k in keys) {
            val v = intent.getIntExtra(k, SubscriptionManager.INVALID_SUBSCRIPTION_ID)
            if (v != SubscriptionManager.INVALID_SUBSCRIPTION_ID && v >= 0) {
                return v
            }
        }
        return SubscriptionManager.INVALID_SUBSCRIPTION_ID
    }

    private fun findSlotIndex(intent: Intent): Int {
        val keys = arrayOf("slot", "simId", "phone", "simSlot", "slot_id", "sim_id")
        for (k in keys) {
            val v = intent.getIntExtra(k, -1)
            if (v >= 0) return v
        }
        return -1
    }

    /**
     * 根据 subscriptionId 或 slotIndex 解析 SIM 卡槽与号码
     */
    fun getSimInfo(context: Context, subId: Int, slotIndex: Int): SimInfo {
        val hasState = ContextCompat.checkSelfPermission(
            context, Manifest.permission.READ_PHONE_STATE,
        ) == PackageManager.PERMISSION_GRANTED
        val hasNumbers = ContextCompat.checkSelfPermission(
            context, Manifest.permission.READ_PHONE_NUMBERS,
        ) == PackageManager.PERMISSION_GRANTED

        val fallbackSlot = if (slotIndex >= 0) slotIndex + 1 else null

        if (!hasState && !hasNumbers) {
            return SimInfo(slot = fallbackSlot)
        }

        return try {
            val subManager = context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? SubscriptionManager
            val subInfo: SubscriptionInfo? = when {
                subId != SubscriptionManager.INVALID_SUBSCRIPTION_ID && subId >= 0 ->
                    subManager?.getActiveSubscriptionInfo(subId)
                slotIndex >= 0 ->
                    subManager?.getActiveSubscriptionInfoForSimSlotIndex(slotIndex)
                else ->
                    subManager?.activeSubscriptionInfoList?.firstOrNull()
            }

            if (subInfo != null) {
                val resolvedSlot = subInfo.simSlotIndex + 1
                val carrier = subInfo.displayName?.toString()
                    ?: subInfo.carrierName?.toString()
                    ?: "卡槽 $resolvedSlot"
                val phone = resolvePhoneNumber(context, subManager, subInfo)
                SimInfo(
                    slot = resolvedSlot,
                    phoneNumber = phone,
                    displayName = carrier,
                )
            } else {
                SimInfo(slot = fallbackSlot)
            }
        } catch (_: SecurityException) {
            SimInfo(slot = fallbackSlot)
        } catch (_: Exception) {
            SimInfo(slot = fallbackSlot)
        }
    }

    /** 获取当前设备的型号及所有卡槽手机号详情 */
    fun getDeviceOverview(context: Context): DeviceSimOverview {
        val brand = Build.BRAND.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
        val manufacturer = Build.MANUFACTURER
        val model = Build.MODEL
        val marketName = if (model.contains(brand, ignoreCase = true)) model else "$brand $model"
        val androidVersion = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"

        val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        val maxSlots = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                tm?.supportedModemCount ?: 2
            } else {
                @Suppress("DEPRECATION")
                tm?.phoneCount ?: 2
            }
        } catch (_: Exception) {
            2
        }.coerceAtLeast(1)

        val hasState = ContextCompat.checkSelfPermission(
            context, Manifest.permission.READ_PHONE_STATE,
        ) == PackageManager.PERMISSION_GRANTED
        val hasNumbers = ContextCompat.checkSelfPermission(
            context, Manifest.permission.READ_PHONE_NUMBERS,
        ) == PackageManager.PERMISSION_GRANTED

        val subManager = context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? SubscriptionManager
        val activeList = if ((hasState || hasNumbers) && subManager != null) {
            try {
                subManager.activeSubscriptionInfoList.orEmpty()
            } catch (_: Exception) {
                emptyList()
            }
        } else {
            emptyList()
        }

        val activeMapBySlot = activeList.associateBy { it.simSlotIndex + 1 }
        val slotList = mutableListOf<SlotOverview>()

        for (s in 1..maxSlots) {
            val subInfo = activeMapBySlot[s]
            if (subInfo != null) {
                val carrier = subInfo.carrierName?.toString()?.takeIf { it.isNotBlank() }
                val display = subInfo.displayName?.toString()?.takeIf { it.isNotBlank() } ?: carrier ?: "卡槽 $s"
                val phone = resolvePhoneNumber(context, subManager, subInfo)
                slotList.add(
                    SlotOverview(
                        slotIndex = s,
                        isPresent = true,
                        displayName = display,
                        carrierName = carrier ?: display,
                        phoneNumber = phone,
                        subscriptionId = subInfo.subscriptionId,
                    ),
                )
            } else {
                slotList.add(
                    SlotOverview(
                        slotIndex = s,
                        isPresent = false,
                        displayName = "卡槽 $s (无卡)",
                        carrierName = "未插卡",
                        phoneNumber = null,
                    ),
                )
            }
        }

        return DeviceSimOverview(
            brand = brand,
            manufacturer = manufacturer,
            model = model,
            marketName = marketName,
            androidVersion = androidVersion,
            slots = slotList,
        )
    }

    private fun resolvePhoneNumber(
        context: Context,
        subManager: SubscriptionManager?,
        subInfo: SubscriptionInfo,
    ): String? {
        // 1. Android 13+ (API 33) 官方推荐 getPhoneNumber
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && subManager != null) {
            try {
                val num = subManager.getPhoneNumber(subInfo.subscriptionId)
                if (!num.isNullOrBlank()) return num
            } catch (_: Exception) {}
        }

        // 2. TelephonyManager.line1Number (配合 createForSubscriptionId)
        try {
            val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            val subTm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && subInfo.subscriptionId >= 0) {
                tm?.createForSubscriptionId(subInfo.subscriptionId)
            } else tm
            val line1 = subTm?.line1Number
            if (!line1.isNullOrBlank()) return line1
        } catch (_: Exception) {}

        // 3. SubscriptionInfo.number (旧 API 降级兼容)
        try {
            @Suppress("DEPRECATION")
            val legacy = subInfo.number
            if (!legacy.isNullOrBlank()) return legacy
        } catch (_: Exception) {}

        return null
    }
}
