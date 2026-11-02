package cn.wx2020.smsresender

import cn.wx2020.smsresender.core.TemplateRenderer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TemplateRendererTest {

    private val ts = 1735689600000L // 2025-01-01 08:00:00 (UTC+8)

    @Test
    fun `plain text template replaces canonical variables raw`() {
        val out = TemplateRenderer.render(
            template = "{sender} -> {text} (slot:{simSlot}, model:{model})",
            sender = "10086",
            body = "he said \"hi\" & hello",
            receivedAt = ts,
            simSlot = 1,
            model = "Pixel 7",
        )
        // 普通文本原样替换，不做 JSON 转义，也不做 URL 编码
        assertEquals("10086 -> he said \"hi\" & hello (slot:1, model:Pixel 7)", out)
    }

    @Test
    fun `json template automatically escapes quotes, backslashes and newlines`() {
        val out = TemplateRenderer.render(
            template = """{"sender":"{sender}","text":"{text}"}""",
            sender = "10086",
            body = "he said \"hi\"\nline2\\test",
            receivedAt = ts,
        )
        // 自动按 JSON 格式转义正文中的双引号、换行、反斜杠
        assertEquals("""{"sender":"10086","text":"he said \"hi\"\nline2\\test"}""", out)
    }

    @Test
    fun `url template automatically encodes special characters`() {
        val out = TemplateRenderer.render(
            template = "https://api.example.com/sms?from={sender}&msg={text}&device={model}",
            sender = "+86 10086",
            body = "a b&c=d+e",
            receivedAt = ts,
            model = "Pixel 7 Pro",
        )
        // 自动 URL 编码：空格转 %20，& 转 %26，+ 转 %2B
        assertEquals("https://api.example.com/sms?from=%2B86%2010086&msg=a%20b%26c%3Dd%2Be&device=Pixel%207%20Pro", out)
    }

    @Test
    fun `time and timestamp placeholders formatted correctly`() {
        val out = TemplateRenderer.render("t={time} ts={timestamp}", "x", "y", ts)
        assertTrue(Regex("""t=\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2} ts=1735689600000""").containsMatchIn(out))
    }

    @Test
    fun `all 8 canonical variables rendered in json template`() {
        val template = """{"from":"{sender}","body":"{text}","to":"{receiver}","slot":"{simSlot}","carrier":"{simName}","device":"{model}","time":"{time}","ts":{timestamp}}"""
        val out = TemplateRenderer.render(
            template = template,
            sender = "10086",
            body = "您的验证码是 1234",
            receivedAt = ts,
            receiver = "+8613800000000",
            simSlot = 2,
            simName = "中国联通",
            model = "Pixel 7",
        )
        assertTrue(out.contains(""""from":"10086""""))
        assertTrue(out.contains(""""body":"您的验证码是 1234""""))
        assertTrue(out.contains(""""to":"+8613800000000""""))
        assertTrue(out.contains(""""slot":"2""""))
        assertTrue(out.contains(""""carrier":"中国联通""""))
        assertTrue(out.contains(""""device":"Pixel 7""""))
        assertTrue(out.contains(""""ts":1735689600000"""))
    }

    @Test
    fun `multiline json template with physical newlines correctly escaped`() {
        val template = """{"text": "来自 {sender} 的信息: {text}
接受自 {model}上的卡槽 {simSlot} {receiver}
接收时间: {time}"}"""

        val out = TemplateRenderer.render(
            template = template,
            sender = "10086",
            body = "您的验证码是 8888\n请勿泄露",
            receivedAt = ts,
            receiver = "13800138000",
            simSlot = 1,
            model = "Pixel 7",
        )

        // 验证模板中的物理换行以及正文中的换行均被合规转义为 \n，成为合法单行/解析标准的 JSON 字符串
        assertTrue(out.startsWith("""{"text": "来自 10086 的信息: 您的验证码是 8888\n请勿泄露\n接受自 Pixel 7上的卡槽 1 13800138000\n接收时间:"""))
        assertTrue(out.endsWith("\"}"))
        // 确保结果中不存在未转义的真实物理换行符
        assertFalse(out.contains("\n"))
        assertFalse(out.contains("\r"))
    }

    @Test
    fun `old aliases and suffixes are not parsed`() {
        // 严格移除别名与后缀，仅保留 8 个标准变量
        val template = "{content}|{deviceModel}|{contentJson}|{textJson}|{senderUrl}|{textUrl}"
        val out = TemplateRenderer.render(
            template = template,
            sender = "10086",
            body = "hello",
            receivedAt = ts,
            model = "Pixel 7",
        )
        // 未定义的旧别名和后缀占位符保持原样不被替换
        assertEquals("{content}|{deviceModel}|{contentJson}|{textJson}|{senderUrl}|{textUrl}", out)
    }

    @Test
    fun `legacy placeholders are migrated to canonical variables across upgrade`() {
        val legacy = """{"sender":"{senderJson}","content":"{contentJson}","model":"{deviceModel}","msg":"{content}"}"""
        val migrated = cn.wx2020.smsresender.data.ForwardSettings.migrateLegacyPlaceholders(legacy)
        assertEquals("""{"sender":"{sender}","content":"{text}","model":"{model}","msg":"{text}"}""", migrated)
    }
}
