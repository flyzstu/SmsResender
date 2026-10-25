package com.example.smsforwarder.core

import com.example.smsforwarder.data.db.RuleEntity
import com.example.smsforwarder.data.model.RuleType

/**
 * 规则决策结果。
 * @param shouldForward 是否应当转发
 * @param matchedRule 命中的白名单规则（无则为 null）
 * @param blockedRule 拦截的黑名单规则（无则为 null）
 */
data class Decision(
    val shouldForward: Boolean,
    val matchedRule: RuleEntity? = null,
    val blockedRule: RuleEntity? = null,
)

object RuleMatcher {

    /** 单条规则是否命中：发送者与内容条件都满足才算命中（条件留空视为不限） */
    fun ruleMatches(rule: RuleEntity, sender: String, body: String): Boolean {
        if (!rule.enabled) return false
        return matchesField(rule.senderKeyword, sender, rule.useRegex) &&
            matchesField(rule.contentKeyword, body, rule.useRegex)
    }

    /**
     * 决策逻辑：
     * 1. 黑名单始终优先，命中即不转发；
     * 2. forwardAll 开启时，其余短信全部转发；
     * 3. 否则仅当命中任一启用中的白名单规则才转发。
     */
    fun decide(forwardAll: Boolean, rules: List<RuleEntity>, sender: String, body: String): Decision {
        val blocked = rules.firstOrNull {
            it.type == RuleType.BLACKLIST && ruleMatches(it, sender, body)
        }
        if (blocked != null) return Decision(shouldForward = false, blockedRule = blocked)

        if (forwardAll) return Decision(shouldForward = true)

        val matched = rules.firstOrNull {
            it.type == RuleType.WHITELIST && ruleMatches(it, sender, body)
        }
        return Decision(shouldForward = matched != null, matchedRule = matched)
    }

    private fun matchesField(keyword: String, value: String, useRegex: Boolean): Boolean {
        val trimmed = keyword.trim()
        if (trimmed.isEmpty()) return true
        return try {
            if (useRegex) Regex(trimmed, RegexOption.IGNORE_CASE).containsMatchIn(value)
            else value.contains(trimmed, ignoreCase = true)
        } catch (_: Exception) {
            // 非法正则视为不匹配（UI 保存时会校验，正常不会出现）
            false
        }
    }
}
