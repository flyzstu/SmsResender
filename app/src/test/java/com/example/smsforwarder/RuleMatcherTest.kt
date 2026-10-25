package com.example.smsforwarder

import com.example.smsforwarder.core.RuleMatcher
import com.example.smsforwarder.data.db.RuleEntity
import com.example.smsforwarder.data.model.RuleType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RuleMatcherTest {

    private fun rule(
        name: String = "r",
        type: RuleType = RuleType.WHITELIST,
        enabled: Boolean = true,
        sender: String = "",
        content: String = "",
        regex: Boolean = false,
    ) = RuleEntity(
        id = 1,
        name = name,
        type = type,
        enabled = enabled,
        senderKeyword = sender,
        contentKeyword = content,
        useRegex = regex,
    )

    @Test
    fun `whitelist content keyword matches`() {
        val d = RuleMatcher.decide(false, listOf(rule(content = "验证码")), "10086", "您的验证码是123456")
        assertTrue(d.shouldForward)
        assertEquals("r", d.matchedRule?.name)
    }

    @Test
    fun `whitelist no match means skip`() {
        val d = RuleMatcher.decide(false, listOf(rule(content = "验证码")), "10086", "今晚一起吃饭吗")
        assertFalse(d.shouldForward)
        assertNull(d.matchedRule)
    }

    @Test
    fun `forwardAll forwards without any rules`() {
        val d = RuleMatcher.decide(true, emptyList(), "10086", "任意内容")
        assertTrue(d.shouldForward)
    }

    @Test
    fun `blacklist blocks even when forwardAll on`() {
        val d = RuleMatcher.decide(true, listOf(rule(type = RuleType.BLACKLIST, content = "广告")), "10086", "这是广告短信")
        assertFalse(d.shouldForward)
        assertEquals(RuleType.BLACKLIST, d.blockedRule?.type)
    }

    @Test
    fun `blacklist wins over whitelist match`() {
        val rules = listOf(
            rule(name = "white", content = "验证码"),
            rule(name = "black", type = RuleType.BLACKLIST, sender = "10086"),
        )
        val d = RuleMatcher.decide(false, rules, "10086", "验证码 888888")
        assertFalse(d.shouldForward)
        assertEquals("black", d.blockedRule?.name)
    }

    @Test
    fun `sender and content must both match within one rule`() {
        val r = rule(sender = "10086", content = "验证码")
        assertTrue(RuleMatcher.decide(false, listOf(r), "10086", "验证码 888").shouldForward)
        assertFalse(RuleMatcher.decide(false, listOf(r), "10010", "验证码 888").shouldForward)
        assertFalse(RuleMatcher.decide(false, listOf(r), "10086", "日常问候").shouldForward)
    }

    @Test
    fun `any of multiple whitelist rules can match`() {
        val rules = listOf(rule(name = "a", content = "验证码"), rule(name = "b", sender = "95533"))
        val d = RuleMatcher.decide(false, rules, "95533", "账单提醒")
        assertTrue(d.shouldForward)
        assertEquals("b", d.matchedRule?.name)
    }

    @Test
    fun `regex matching is case insensitive`() {
        val r = rule(content = "ver[iFy]fy", regex = true)
        assertTrue(RuleMatcher.decide(false, listOf(r), "x", "please VERIFY your code").shouldForward)
        assertFalse(RuleMatcher.decide(false, listOf(r), "x", "hello world").shouldForward)
    }

    @Test
    fun `plain keyword is case insensitive contains`() {
        val r = rule(content = "code")
        assertTrue(RuleMatcher.decide(false, listOf(r), "x", "Your CODE is 42").shouldForward)
    }

    @Test
    fun `disabled rule is ignored`() {
        val d = RuleMatcher.decide(false, listOf(rule(enabled = false, content = "验证码")), "10086", "验证码 123")
        assertFalse(d.shouldForward)
    }

    @Test
    fun `invalid regex never matches instead of crashing`() {
        val r = rule(content = "[invalid", regex = true)
        assertFalse(RuleMatcher.decide(false, listOf(r), "x", "anything").shouldForward)
    }

    @Test
    fun `no rules and forwardAll off means nothing forwarded`() {
        val d = RuleMatcher.decide(false, emptyList(), "10086", "任意")
        assertFalse(d.shouldForward)
    }
}
