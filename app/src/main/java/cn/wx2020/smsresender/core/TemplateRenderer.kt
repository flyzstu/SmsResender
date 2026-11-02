package cn.wx2020.smsresender.core

import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 模板渲染器。
 * 严格支持 8 个标准变量（无别名、无后缀变体）：
 *  - {sender}      发信人号码
 *  - {text}        短信正文
 *  - {receiver}    接收短信的本机卡槽手机号码
 *  - {simSlot}     接收短信的卡槽编号（1 或 2）
 *  - {simName}     接收短信的卡槽运营商/显示名称
 *  - {model}       本机设备型号
 *  - {time}        接收时间（yyyy-MM-dd HH:mm:ss）
 *  - {timestamp}   接收时间毫秒时间戳
 *
 * 渲染模式：
 *  - AUTO（默认）：自动侦测。URL 模板执行 URL 编码；JSON 模板执行 JSON 字符串转义并处理内联换行；其它为纯文本。
 *  - JSON：JSON 转义（引号、换行、反斜杠等转义，支持模板多行字符串物理换行转 \n）。
 *  - URL：URL 编码（空格转 %20，保留字转义）。
 *  - PLAIN：原样替换。
 */
object TemplateRenderer {

    enum class RenderMode {
        AUTO,
        JSON,
        URL,
        PLAIN,
    }

    private data class FormattedVars(
        val sender: String,
        val text: String,
        val receiver: String,
        val simSlot: String,
        val simName: String,
        val model: String,
        val time: String,
    )

    fun render(
        template: String,
        sender: String,
        body: String,
        receivedAt: Long,
        receiver: String? = null,
        simSlot: Int? = null,
        simName: String? = null,
        model: String? = null,
        deviceModel: String? = null,
        mode: RenderMode = RenderMode.AUTO,
    ): String {
        val targetMode = if (mode == RenderMode.AUTO) detectMode(template) else mode

        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(receivedAt))
        val safeReceiver = receiver.orEmpty()
        val safeSimSlot = simSlot?.toString().orEmpty()
        val safeSimName = simName.orEmpty()
        val rawModel = model ?: deviceModel
        val safeModel = rawModel
            ?: try { android.os.Build.MODEL } catch (_: Throwable) { "" }
            ?: ""

        val vars = when (targetMode) {
            RenderMode.JSON -> FormattedVars(
                sender = jsonEscape(sender),
                text = jsonEscape(body),
                receiver = jsonEscape(safeReceiver),
                simSlot = safeSimSlot,
                simName = jsonEscape(safeSimName),
                model = jsonEscape(safeModel),
                time = jsonEscape(time),
            )
            RenderMode.URL -> FormattedVars(
                sender = urlEncode(sender),
                text = urlEncode(body),
                receiver = urlEncode(safeReceiver),
                simSlot = urlEncode(safeSimSlot),
                simName = urlEncode(safeSimName),
                model = urlEncode(safeModel),
                time = urlEncode(time),
            )
            else -> FormattedVars(
                sender = sender,
                text = body,
                receiver = safeReceiver,
                simSlot = safeSimSlot,
                simName = safeSimName,
                model = safeModel,
                time = time,
            )
        }

        val rendered = template
            .replace("{sender}", vars.sender)
            .replace("{text}", vars.text)
            .replace("{receiver}", vars.receiver)
            .replace("{simSlot}", vars.simSlot)
            .replace("{simName}", vars.simName)
            .replace("{model}", vars.model)
            .replace("{time}", vars.time)
            .replace("{timestamp}", receivedAt.toString())

        return if (targetMode == RenderMode.JSON) {
            escapeNewlinesInJsonStrings(rendered)
        } else {
            rendered
        }
    }

    /**
     * 自动侦测模板模式：URL / JSON / PLAIN
     */
    fun detectMode(template: String): RenderMode {
        val trimmed = template.trim()
        if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
            return RenderMode.URL
        }
        if (isJsonStructure(trimmed)) {
            return RenderMode.JSON
        }
        return RenderMode.PLAIN
    }

    private fun isJsonStructure(trimmed: String): Boolean {
        if (trimmed.startsWith("[") && trimmed.endsWith("]")) return true
        if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
            if (trimmed == "{}") return true
            val inner = trimmed.substring(1, trimmed.length - 1).trimStart()
            if (inner.startsWith("\"")) return true
            return Regex("""^"[^"]+"\s*:""").containsMatchIn(inner)
        }
        return false
    }

    /**
     * 若模板是 JSON 结构（以 { 或 [ 开头），自动将双引号字符串值内部的直接物理换行转义为 \n，
     * 允许用户在设置输入框中直接按 Enter 键换行编辑，而不会破坏服务端 JSON 解析。
     */
    fun escapeNewlinesInJsonStrings(raw: String): String {
        val trimmed = raw.trimStart()
        if (!trimmed.startsWith("{") && !trimmed.startsWith("[")) {
            return raw
        }
        val sb = StringBuilder(raw.length + 16)
        var inString = false
        var escaped = false
        var i = 0
        while (i < raw.length) {
            val c = raw[i]
            when {
                c == '\\' && inString -> {
                    sb.append(c)
                    escaped = !escaped
                }
                c == '"' && !escaped -> {
                    inString = !inString
                    sb.append(c)
                }
                inString && (c == '\r' || c == '\n') -> {
                    if (c == '\r' && i + 1 < raw.length && raw[i + 1] == '\n') {
                        i++
                    }
                    sb.append("\\n")
                    escaped = false
                }
                else -> {
                    sb.append(c)
                    escaped = false
                }
            }
            i++
        }
        return sb.toString()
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
