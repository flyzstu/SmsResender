package cn.wx2020.smsresender.core

import cn.wx2020.smsresender.data.model.ForwardStatus

/**
 * 补偿扫描的补发准入策略（纯 Kotlin，供单元测试）。
 *
 * 用户拍板语义：回扫补发近 7 天未转发短信；更早的只归档不转发。
 * now 取扫描时刻（每次 catchUpInbox 调用时取一次），不是进程启动时间。
 */
object IngestPolicy {

    /** 回补窗口：7 天 */
    const val BACKFILL_WINDOW_MS: Long = 7L * 24 * 60 * 60 * 1000

    /** 上界容差：收件箱 date 可能略超前（时钟偏差/PDU 与库时间差） */
    const val FUTURE_TOLERANCE_MS: Long = 5L * 60 * 1000

    /** 单次扫描最多重入队的 stuck 记录数（防失败积压一次性冲出去） */
    const val MAX_STUCK_REQUEUE_PER_SCAN = 20

    /**
     * 是否允许本次补发。关掉开关时完全退回保守行为（只归档不转发）。
     */
    fun shouldForwardOnCatchUp(
        receivedAt: Long,
        scanTimeMillis: Long,
        replayEnabled: Boolean = true,
    ): Boolean {
        if (!replayEnabled) return false
        return receivedAt >= scanTimeMillis - BACKFILL_WINDOW_MS &&
            receivedAt <= scanTimeMillis + FUTURE_TOLERANCE_MS
    }

    /**
     * 已存在的记录能否回炉重发：只有 PENDING / FAILED 可以。
     * SUCCESS 与 SKIPPED（归档/规则跳过）永不回炉 —— 否则 7 天内被归档的记录会被翻出来全发。
     */
    fun shouldRequeueExisting(status: ForwardStatus): Boolean =
        status == ForwardStatus.PENDING || status == ForwardStatus.FAILED
}
