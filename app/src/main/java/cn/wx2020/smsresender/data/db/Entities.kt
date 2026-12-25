package cn.wx2020.smsresender.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey
import cn.wx2020.smsresender.data.model.ForwardStatus
import cn.wx2020.smsresender.data.model.RuleType

/** 收到的短信 + 转发结果记录 */
@Entity(tableName = "messages")
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sender: String,
    val body: String,
    val receivedAt: Long,
    val status: ForwardStatus = ForwardStatus.PENDING,
    val attempts: Int = 0,
    val matchedRuleId: Long? = null,
    val matchedRuleName: String? = null,
    val forwardedAt: Long? = null,
    val lastError: String? = null,
    val responsePreview: String? = null,
    val simSlot: Int? = null,
    val receiverPhone: String? = null,
    val simDisplayName: String? = null,
    /** 系统收件箱 _id；广播路径拿不到（null），补扫/导入路径写入，作为去重首选键 */
    val systemSmsId: Long? = null,
    /** sender + 规范化正文的指纹，用于跨路径（广播 PDU 时间 vs 收件箱 date）去重 */
    val fingerprint: String? = null,
)

/** 过滤规则：条件之间是 AND，规则之间是 OR（白名单任一命中即转发） */
@Entity(tableName = "rules")
data class RuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val type: RuleType = RuleType.WHITELIST,
    val enabled: Boolean = true,
    /** 发送者关键词，留空表示不限 */
    val senderKeyword: String = "",
    /** 内容关键词，留空表示不限 */
    val contentKeyword: String = "",
    /** 关键词按正则解释（忽略大小写） */
    val useRegex: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
)
