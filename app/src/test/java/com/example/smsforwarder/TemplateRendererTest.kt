package com.example.smsforwarder

import com.example.smsforwarder.core.TemplateRenderer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TemplateRendererTest {

    private val ts = 1735689600000L // 2025-01-01 08:00:00 (UTC+8)

    @Test
    fun `plain placeholders replaced`() {
        val out = TemplateRenderer.render(
            "{sender} -> {content}",
            "10086",
            "hello",
            ts,
        )
        assertEquals("10086 -> hello", out)
    }

    @Test
    fun `json placeholder escapes quotes and newlines`() {
        val out = TemplateRenderer.render(
            """{"body":"{contentJson}"}""",
            "x",
            "he said \"hi\"\nline2",
            ts,
        )
        assertEquals("""{"body":"he said \"hi\"\nline2"}""", out)
    }

    @Test
    fun `json placeholder escapes backslash`() {
        val out = TemplateRenderer.render("{contentJson}", "x", "a\\b", ts)
        assertEquals("a\\\\b", out)
    }

    @Test
    fun `url placeholder encodes special chars`() {
        val out = TemplateRenderer.render("https://a.com?m={contentUrl}", "x", "a b&c=d", ts)
        assertEquals("https://a.com?m=a%20b%26c%3Dd", out)
    }

    @Test
    fun `time placeholder uses yyyy-MM-dd HH mm ss`() {
        val out = TemplateRenderer.render("t={time} ts={timestamp}", "x", "y", ts)
        // 与时区无关：只校验格式与时间戳占位符
        assertTrue(Regex("""t=\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2} ts=1735689600000""").containsMatchIn(out))
    }

    @Test
    fun `suffixed placeholders are not corrupted by base placeholder`() {
        // {content} 必须不能把 {contentJson}/{contentUrl} 里的文字吞掉
        val out = TemplateRenderer.render("{contentUrl}|{contentJson}|{content}", "x", "v", ts)
        assertFalse(out.contains("{content"))
        assertTrue(out.contains("|v"))
    }

    @Test
    fun `sender placeholders independent`() {
        val out = TemplateRenderer.render(
            "{sender}|{senderJson}|{senderUrl}",
            "1\"8",
            "v",
            ts,
        )
        assertEquals("""1"8|1\"8|1%228""", out)
    }
}
