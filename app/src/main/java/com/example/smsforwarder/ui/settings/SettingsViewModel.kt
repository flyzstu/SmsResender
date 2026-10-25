package com.example.smsforwarder.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.smsforwarder.core.HttpForwarder
import com.example.smsforwarder.data.ForwardSettings
import com.example.smsforwarder.di.AppContainer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(private val container: AppContainer) : ViewModel() {

    val settings: StateFlow<ForwardSettings> = container.settingsRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ForwardSettings())

    data class TestResult(val ok: Boolean, val text: String)

    private val _testResult = MutableStateFlow<TestResult?>(null)
    val testResult: StateFlow<TestResult?> = _testResult.asStateFlow()

    private val _testing = MutableStateFlow(false)
    val testing: StateFlow<Boolean> = _testing.asStateFlow()

    fun save(settings: ForwardSettings) {
        viewModelScope.launch { container.settingsRepository.save(settings) }
    }

    /** 用当前编辑中的配置（无需先保存）发送一条测试转发 */
    fun testForward(settings: ForwardSettings) {
        viewModelScope.launch {
            _testing.value = true
            val result = container.httpForwarder.send(
                settings,
                sender = "10086",
                body = "这是一条来自 SmsForwarder 的测试短信",
                receivedAt = System.currentTimeMillis(),
            )
            _testResult.value = when (result) {
                is HttpForwarder.Result.Success ->
                    TestResult(true, "✅ 测试成功（HTTP ${result.code}）\n\n服务端响应：\n${result.body.ifBlank { "(空)" }}")
                is HttpForwarder.Result.Failure ->
                    TestResult(false, "❌ 测试失败：${result.message}" + (result.body?.let { "\n\n服务端响应：\n$it" } ?: ""))
            }
            _testing.value = false
        }
    }

    fun consumeTestResult() {
        _testResult.value = null
    }
}
