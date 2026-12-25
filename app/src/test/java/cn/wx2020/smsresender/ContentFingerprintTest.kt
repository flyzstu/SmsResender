package cn.wx2020.smsresender

import cn.wx2020.smsresender.core.ContentFingerprint
import cn.wx2020.smsresender.core.SmsIdentity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 覆盖真机 bug：同一验证码短信被广播路径（NULL _id、PDU 时间）与回扫路径（有 _id、收件箱 date）
 * 各记一条并各转发一次。两条路径的时间可相差 36 秒。
 */
class ContentFingerprintTest {

    private val base = 1_700_000_000_000L
    private val sender = "10010"
    private val body = "您的验证码是 788248，5分钟内有效，请勿泄露。"

    @Test
    fun `两条路径相差36秒正文相同必须只发一次`() {
        val broadcast = SmsIdentity(
            systemSmsId = null, // 广播路径拿不到系统 _id
            fingerprint = ContentFingerprint.compute(sender, body),
            receivedAt = base, // PDU timestampMillis = 10:24:08
        )
        val inbox = SmsIdentity(
            systemSmsId = 2928L, // 回扫路径有系统 _id
            fingerprint = ContentFingerprint.compute(sender, body),
            receivedAt = base + 36_000L, // 收件箱 date = 10:24:44
        )
        assertTrue("广播与回扫的同一条短信必须判重（只发一次）", ContentFingerprint.isSameMessage(broadcast, inbox))
    }

    @Test
    fun `同号码同模板但验证码不同不得合并`() {
        val other = "您的验证码是 123456，5分钟内有效，请勿泄露。"
        val a = SmsIdentity(null, ContentFingerprint.compute(sender, body), base)
        val b = SmsIdentity(null, ContentFingerprint.compute(sender, other), base + 36_000L)
        assertFalse("验证码不同 ⇒ 正文指纹不同 ⇒ 不能合并", ContentFingerprint.isSameMessage(a, b))
    }

    @Test
    fun `同正文但间隔超过5分钟不得合并`() {
        val a = SmsIdentity(null, ContentFingerprint.compute(sender, body), base)
        val b = SmsIdentity(
            null,
            ContentFingerprint.compute(sender, body),
            base + ContentFingerprint.DEDUP_WINDOW_MS + 1,
        )
        assertFalse("超出 5 分钟窗不能判为同一条", ContentFingerprint.isSameMessage(a, b))
    }

    @Test
    fun `系统短信ID相同直接判为同一条`() {
        val a = SmsIdentity(2928L, "fingerprint-a", base)
        val b = SmsIdentity(2928L, "fingerprint-b", base + 10 * 60 * 1000L)
        assertTrue("系统 _id 是最强键，相同即同一条", ContentFingerprint.isSameMessage(a, b))
    }

    @Test
    fun `正文空白差异不改变指纹`() {
        val a = ContentFingerprint.compute(sender, body)
        val b = ContentFingerprint.compute(sender, "  您的验证码是  788248，5分钟内有效，请勿泄露。  ")
        assertEquals("规范化后空白差异不影响指纹", a, b)
    }
}
