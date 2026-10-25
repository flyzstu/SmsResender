package com.example.smsforwarder.data.model

/** 一条短信的转发状态 */
enum class ForwardStatus {
    /** 已决定转发，等待 Worker 执行 */
    PENDING,

    /** 转发成功（HTTP 2xx） */
    SUCCESS,

    /** 转发失败（重试耗尽或未配置 API） */
    FAILED,

    /** 未命中任何规则，未转发 */
    SKIPPED,
}

/** 规则类型 */
enum class RuleType {
    /** 白名单：命中才转发 */
    WHITELIST,

    /** 黑名单：命中则不转发 */
    BLACKLIST,
}
