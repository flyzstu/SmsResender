package cn.wx2020.smsresender.core

import cn.wx2020.smsresender.data.ForwardSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** 通用 HTTP API 转发器：渲染模板 → 发送请求 → 归一化结果 */
class HttpForwarder(private val client: OkHttpClient) {

    sealed class Result {
        data class Success(val code: Int, val body: String) : Result()
        data class Failure(val message: String, val code: Int? = null, val body: String? = null) : Result()
    }

    suspend fun send(
        settings: ForwardSettings,
        sender: String,
        body: String,
        receivedAt: Long,
        receiver: String? = null,
        simSlot: Int? = null,
        simName: String? = null,
        deviceModel: String? = null,
    ): Result = withContext(Dispatchers.IO) {
        if (settings.apiUrl.isBlank()) return@withContext Result.Failure("转发 URL 未配置")
        try {
            val url = TemplateRenderer.render(
                template = settings.apiUrl,
                sender = sender,
                body = body,
                receivedAt = receivedAt,
                receiver = receiver,
                simSlot = simSlot,
                simName = simName,
                deviceModel = deviceModel,
                mode = TemplateRenderer.RenderMode.URL,
            )
            val headers = parseHeaders(settings.apiHeaders)
            val builder = Request.Builder()

            when (settings.apiMethod.uppercase()) {
                "GET" -> builder.url(url).get()
                "PUT" -> {
                    val payload = renderBody(settings, sender, body, receivedAt, receiver, simSlot, simName, deviceModel, headers)
                    builder.url(url).put(payload.toRequestBody(guessMediaType(payload, headers)))
                }
                "POST" -> {
                    val payload = renderBody(settings, sender, body, receivedAt, receiver, simSlot, simName, deviceModel, headers)
                    builder.url(url).post(payload.toRequestBody(guessMediaType(payload, headers)))
                }
                else -> return@withContext Result.Failure("不支持的 HTTP 方法: ${settings.apiMethod}")
            }

            headers.forEach { (k, v) -> builder.header(k, v) }

            client.newCall(builder.build()).execute().use { response ->
                val respBody = response.body?.string().orEmpty().take(2000)
                if (response.isSuccessful) Result.Success(response.code, respBody)
                else Result.Failure("HTTP ${response.code}", response.code, respBody)
            }
        } catch (e: Exception) {
            Result.Failure(e.message ?: e.javaClass.simpleName)
        }
    }

    private fun renderBody(
        settings: ForwardSettings,
        sender: String,
        body: String,
        receivedAt: Long,
        receiver: String?,
        simSlot: Int?,
        simName: String?,
        deviceModel: String?,
        headers: List<Pair<String, String>>,
    ): String {
        val template = settings.apiBody.ifBlank { ForwardSettings.DEFAULT_BODY }
        val isJsonHeader = headers.any {
            it.first.equals("Content-Type", ignoreCase = true) && it.second.contains("json", ignoreCase = true)
        }
        val mode = if (isJsonHeader) TemplateRenderer.RenderMode.JSON else TemplateRenderer.RenderMode.AUTO
        return TemplateRenderer.render(
            template = template,
            sender = sender,
            body = body,
            receivedAt = receivedAt,
            receiver = receiver,
            simSlot = simSlot,
            simName = simName,
            deviceModel = deviceModel,
            mode = mode,
        )
    }

    private fun parseHeaders(raw: String): List<Pair<String, String>> =
        raw.lines()
            .mapNotNull { line ->
                val idx = line.indexOf(':')
                if (idx <= 0) null
                else line.substring(0, idx).trim() to line.substring(idx + 1).trim()
            }
            .filter { it.first.isNotBlank() }

    private fun guessMediaType(payload: String, headers: List<Pair<String, String>>): okhttp3.MediaType {
        headers.firstOrNull { it.first.equals("Content-Type", ignoreCase = true) }
            ?.let { return it.second.toMediaType() }
        return if (payload.trimStart().startsWith("{") || payload.trimStart().startsWith("[")) {
            "application/json; charset=utf-8".toMediaType()
        } else {
            "application/x-www-form-urlencoded".toMediaType()
        }
    }
}
