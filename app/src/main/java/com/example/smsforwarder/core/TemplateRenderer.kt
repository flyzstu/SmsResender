package com.example.smsforwarder.core

import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 模板渲染器。支持占位符：
 *  - {sender}      发送者原文
 *  - {content}     内容原文
 *  - {senderJson}  JSON 字符串转义后的发送者
 *  - {contentJson} JSON 字符串转义后的内容（推荐用于 JSON Body）
 *  - {senderUrl}   URL 编码后的发送者（推荐用于 GET 查询串）
 *  - {contentUrl}  URL 编码后的内容
 *  - {time}        yyyy-MM-dd HH:mm:ss
 *  - {timestamp}   毫秒时间戳
 */
object TemplateRenderer {

    fun render(
        template: String,
        sender: String,
        body: String,
        receivedAt: Long,
    ): String {
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(receivedAt))
        // 注意顺序：带后缀的占位符必须先替换，避免 {content} 提前吞掉 {contentJson}
        return template
            .replace("{senderUrl}", urlEncode(sender))
            .replace("{contentUrl}", urlEncode(body))
            .replace("{senderJson}", jsonEscape(sender))
            .replace("{contentJson}", jsonEscape(body))
            .replace("{sender}", sender)
            .replace("{content}", body)
            .replace("{time}", time)
            .replace("{timestamp}", receivedAt.toString())
    }

    private fun urlEncode(value: String): String = try {
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")
    } catch (_: Exception) {
        value
    }

    private fun jsonEscape(value: String): String {
        val sb = StringBuilder(value.length + 16)
        for (ch in value) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (ch < ' ') sb.append("\\u%04x".format(ch.code)) else sb.append(ch)
            }
        }
        return sb.toString()
    }
}
