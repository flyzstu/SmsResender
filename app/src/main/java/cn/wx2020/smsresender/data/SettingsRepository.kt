package cn.wx2020.smsresender.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

// corruptionHandler：配置文件损坏时回退到默认值并重建，而不是让 App 崩溃
private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(
    name = "settings",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

/**
 * 转发配置。Body/URL/Headers 中可使用 8 个标准变量：
 * {sender} {text} {receiver} {simSlot} {simName} {model} {time} {timestamp}
 */
data class ForwardSettings(
    /** 总开关：转发全部短信（黑名单仍然生效） */
    val forwardAll: Boolean = false,
    val apiUrl: String = "",
    val apiMethod: String = "POST",
    /** 每行一条 `Key: Value` */
    val apiHeaders: String = "",
    /** 请求体模板；GET 请求忽略 */
    val apiBody: String = DEFAULT_BODY,
    /** 转发失败自动重试总次数 */
    val maxAttempts: Int = 3,
    /** 最终失败时发系统通知 */
    val notifyOnFailure: Boolean = true,
    /** 是否使用 goAsync 协程就地即时转发；关闭则默认交由系统 WorkManager 队列调度 */
    val directForward: Boolean = false,
    /** 回扫是否补发近 7 天未转发短信；关闭则回扫只归档历史 */
    val catchUpReplayEnabled: Boolean = true,
) {
    val configured: Boolean get() = apiUrl.isNotBlank()

    companion object {
        const val DEFAULT_BODY: String =
            """{"sender": "{sender}", "text": "{text}", "time": "{time}", "model": "{model}", "simSlot": "{simSlot}"}"""

        /**
         * 版本平滑升级：将旧版占位符（如 {contentJson}、{deviceModel} 等别名与后缀）自动迁移为 8 个标准变量
         */
        fun migrateLegacyPlaceholders(template: String): String {
            if (template.isBlank()) return template
            return template
                .replace("{contentJson}", "{text}")
                .replace("{contentUrl}", "{text}")
                .replace("{content}", "{text}")
                .replace("{textJson}", "{text}")
                .replace("{textUrl}", "{text}")
                .replace("{deviceModelJson}", "{model}")
                .replace("{deviceModelUrl}", "{model}")
                .replace("{deviceModel}", "{model}")
                .replace("{senderJson}", "{sender}")
                .replace("{senderUrl}", "{sender}")
                .replace("{receiverJson}", "{receiver}")
                .replace("{receiverUrl}", "{receiver}")
        }
    }
}

class SettingsRepository(private val context: Context) {

    private object Keys {
        val FORWARD_ALL = booleanPreferencesKey("forward_all")
        val API_URL = stringPreferencesKey("api_url")
        val API_METHOD = stringPreferencesKey("api_method")
        val API_HEADERS = stringPreferencesKey("api_headers")
        val API_BODY = stringPreferencesKey("api_body")
        val MAX_ATTEMPTS = intPreferencesKey("max_attempts")
        val NOTIFY_FAILURE = booleanPreferencesKey("notify_failure")
        val DIRECT_FORWARD = booleanPreferencesKey("direct_forward")
        val CATCH_UP_REPLAY = booleanPreferencesKey("catch_up_replay")
    }

    val settingsFlow: Flow<ForwardSettings> = context.dataStore.data.map { p ->
        val rawUrl = p[Keys.API_URL] ?: ""
        val rawBody = p[Keys.API_BODY] ?: ForwardSettings.DEFAULT_BODY
        ForwardSettings(
            forwardAll = p[Keys.FORWARD_ALL] ?: false,
            apiUrl = ForwardSettings.migrateLegacyPlaceholders(rawUrl),
            apiMethod = p[Keys.API_METHOD] ?: "POST",
            apiHeaders = p[Keys.API_HEADERS] ?: "",
            apiBody = ForwardSettings.migrateLegacyPlaceholders(rawBody),
            maxAttempts = p[Keys.MAX_ATTEMPTS] ?: 3,
            notifyOnFailure = p[Keys.NOTIFY_FAILURE] ?: true,
            directForward = p[Keys.DIRECT_FORWARD] ?: false,
            catchUpReplayEnabled = p[Keys.CATCH_UP_REPLAY] ?: true,
        )
    }

    suspend fun current(): ForwardSettings = settingsFlow.first()

    suspend fun save(settings: ForwardSettings) {
        context.dataStore.edit { p ->
            p[Keys.FORWARD_ALL] = settings.forwardAll
            p[Keys.API_URL] = settings.apiUrl
            p[Keys.API_METHOD] = settings.apiMethod
            p[Keys.API_HEADERS] = settings.apiHeaders
            p[Keys.API_BODY] = settings.apiBody
            p[Keys.MAX_ATTEMPTS] = settings.maxAttempts
            p[Keys.NOTIFY_FAILURE] = settings.notifyOnFailure
            p[Keys.DIRECT_FORWARD] = settings.directForward
            p[Keys.CATCH_UP_REPLAY] = settings.catchUpReplayEnabled
        }
    }
}