package com.example.smsforwarder.data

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
 * 转发配置。Body/URL/Headers 中可使用占位符：
 * {sender} {senderJson} {senderUrl} {content} {contentJson} {contentUrl} {time} {timestamp}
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
) {
    val configured: Boolean get() = apiUrl.isNotBlank()

    companion object {
        const val DEFAULT_BODY: String =
            """{"sender": "{sender}", "content": "{contentJson}", "time": "{time}"}"""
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
    }

    val settingsFlow: Flow<ForwardSettings> = context.dataStore.data.map { p ->
        ForwardSettings(
            forwardAll = p[Keys.FORWARD_ALL] ?: false,
            apiUrl = p[Keys.API_URL] ?: "",
            apiMethod = p[Keys.API_METHOD] ?: "POST",
            apiHeaders = p[Keys.API_HEADERS] ?: "",
            apiBody = p[Keys.API_BODY] ?: ForwardSettings.DEFAULT_BODY,
            maxAttempts = p[Keys.MAX_ATTEMPTS] ?: 3,
            notifyOnFailure = p[Keys.NOTIFY_FAILURE] ?: true,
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
        }
    }
}
