package cn.wx2020.smsresender.ui.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cn.wx2020.smsresender.core.DeviceSimOverview
import cn.wx2020.smsresender.core.HttpForwarder
import cn.wx2020.smsresender.core.SimHelper
import cn.wx2020.smsresender.data.ForwardSettings
import cn.wx2020.smsresender.di.AppContainer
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

    private val _deviceOverview = MutableStateFlow<DeviceSimOverview?>(null)
    val deviceOverview: StateFlow<DeviceSimOverview?> = _deviceOverview.asStateFlow()

    /** 「去重历史记录」结果：删除的重复行数 */
    private val _dedupResult = MutableStateFlow<Int?>(null)
    val dedupResult: StateFlow<Int?> = _dedupResult.asStateFlow()

    fun loadDeviceOverview(context: Context) {
        _deviceOverview.value = SimHelper.getDeviceOverview(context)
    }

    fun save(settings: ForwardSettings) {
        viewModelScope.launch { container.settingsRepository.save(settings) }
    }

    /** 用当前编辑中的配置（无需先保存）发送一条测试转发 */
    fun testForward(settings: ForwardSettings) {
        viewModelScope.launch {
            _testing.value = true
            val result = container.httpForwarder.send(
                settings = settings,
                sender = "10086",
                body = "这是一条来自 SmsResender 的测试短信",
                receivedAt = System.currentTimeMillis(),
                receiver = "13800138000",
                simSlot = 1,
                simName = "中国移动",
                deviceModel = android.os.Build.MODEL,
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

    /** 按 systemSmsId 合并重复历史（每组保留 MIN(id)），结果供 UI 提示 */
    fun deduplicateMessages() {
        viewModelScope.launch {
            _dedupResult.value = container.deduplicateMessages()
        }
    }

    fun consumeDedupResult() {
        _dedupResult.value = null
    }
}
