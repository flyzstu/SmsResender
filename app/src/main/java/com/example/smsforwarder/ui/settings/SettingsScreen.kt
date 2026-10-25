package com.example.smsforwarder.ui.settings

import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.smsforwarder.data.ForwardSettings
import com.example.smsforwarder.ui.VmFactory

private data class ApiPreset(
    val name: String,
    val apply: (ForwardSettings) -> ForwardSettings,
)

private val presets = listOf(
    ApiPreset("通用JSON") {
        it.copy(
            apiMethod = "POST",
            apiUrl = "https://your.server/webhook/sms",
            apiHeaders = "",
            apiBody = ForwardSettings.DEFAULT_BODY,
        )
    },
    ApiPreset("GET查询") {
        it.copy(
            apiMethod = "GET",
            apiUrl = "https://your.server/api/sms?from={senderUrl}&msg={contentUrl}",
        )
    },
    ApiPreset("Bark(iOS推送)") {
        it.copy(
            apiMethod = "GET",
            apiUrl = "https://api.day.app/你的Key/{senderUrl}/{contentUrl}",
        )
    },
    ApiPreset("Server酱") {
        it.copy(
            apiMethod = "POST",
            apiUrl = "https://sctapi.ftqq.com/你的Key.send",
            apiBody = "title={sender}&desp={content}",
        )
    },
    ApiPreset("钉钉机器人") {
        it.copy(
            apiMethod = "POST",
            apiUrl = "https://oapi.dingtalk.com/robot/send?access_token=你的Token",
            apiHeaders = "",
            apiBody = """{"msgtype":"text","text":{"content":"{sender}: {contentJson}"}}""",
        )
    },
    ApiPreset("飞书机器人") {
        it.copy(
            apiMethod = "POST",
            apiUrl = "https://open.feishu.cn/open-apis/bot/v2/hook/你的Hook",
            apiHeaders = "",
            apiBody = """{"msg_type":"text","content":{"text":"{sender}: {contentJson}"}}""",
        )
    },
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(factory: VmFactory) {
    val vm: SettingsViewModel = viewModel(factory = factory)
    val context = LocalContext.current

    val saved by vm.settings.collectAsStateWithLifecycle()
    val testing by vm.testing.collectAsStateWithLifecycle()
    val testResult by vm.testResult.collectAsStateWithLifecycle()

    // 用户未修改前跟随已保存配置；一旦修改以本地草稿为准
    var draft by remember { mutableStateOf<ForwardSettings?>(null) }
    val s = draft ?: saved

    fun update(transform: (ForwardSettings) -> ForwardSettings) {
        draft = transform(s)
    }

    Scaffold(topBar = { TopAppBar(title = { Text("设置") }) }) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SettingsCard(title = "转发 API") {
                Text("请求方法", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("POST", "GET", "PUT").forEach { method ->
                        FilterChip(
                            selected = s.apiMethod.equals(method, ignoreCase = true),
                            onClick = { update { it.copy(apiMethod = method) } },
                            label = { Text(method) },
                        )
                    }
                }
                OutlinedTextField(
                    value = s.apiUrl,
                    onValueChange = { update { v -> v.copy(apiUrl = it) } },
                    label = { Text("URL（支持占位符）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = s.apiHeaders,
                    onValueChange = { update { v -> v.copy(apiHeaders = it) } },
                    label = { Text("请求头（每行一条 Key: Value，可留空）") },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp),
                )
                if (!s.apiMethod.equals("GET", ignoreCase = true)) {
                    OutlinedTextField(
                        value = s.apiBody,
                        onValueChange = { update { v -> v.copy(apiBody = it) } },
                        label = { Text("请求体模板") },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp),
                    )
                } else {
                    Text(
                        "GET 请求不含请求体，请在 URL 中使用 {senderUrl} / {contentUrl} 占位符拼接查询参数",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.outline,
                    )
                }
                Text(
                    "占位符：{sender} 发送者 · {content} 内容 · {senderJson}/{contentJson} JSON转义 · {senderUrl}/{contentUrl} URL编码 · {time} 时间 · {timestamp} 毫秒时间戳",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline,
                )
            }

            SettingsCard(title = "常用预设（点击填入）") {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    presets.forEach { preset ->
                        AssistChip(
                            onClick = {
                                update(preset.apply)
                                Toast.makeText(context, "已填入「${preset.name}」预设，请替换其中的 Key/Token", Toast.LENGTH_SHORT).show()
                            },
                            label = { Text(preset.name) },
                        )
                    }
                }
            }

            SettingsCard(title = "重试与通知") {
                Text("失败自动重试次数", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1, 2, 3, 5, 8).forEach { n ->
                        FilterChip(
                            selected = s.maxAttempts == n,
                            onClick = { update { it.copy(maxAttempts = n) } },
                            label = { Text("$n 次") },
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("转发失败时系统通知", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "重试耗尽后提醒（需通知权限）",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.outline,
                        )
                    }
                    Switch(
                        checked = s.notifyOnFailure,
                        onCheckedChange = { update { v -> v.copy(notifyOnFailure = it) } },
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        vm.save(s)
                        Toast.makeText(context, "设置已保存", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f),
                ) { Text("保存设置") }
                OutlinedButton(
                    onClick = { vm.testForward(s) },
                    enabled = !testing && s.apiUrl.isNotBlank(),
                    modifier = Modifier.weight(1f),
                ) {
                    if (testing) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(if (testing) "发送中…" else "发送测试")
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("使用说明", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "1. 授予短信权限后，收到短信会自动按规则转发（App 需成功启动过一次）\n" +
                            "2. 部分机型需在系统设置中允许本 App「后台自启动/无限制省电」，否则息屏后可能收不到广播\n" +
                            "3. 转发失败会按所选次数自动重试；也可在消息详情中手动重试",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(Modifier.padding(bottom = 16.dp))
        }
    }

    testResult?.let { result ->
        AlertDialog(
            onDismissRequest = { vm.consumeTestResult() },
            title = { Text(if (result.ok) "测试成功" else "测试失败") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()).heightIn(max = 360.dp)) {
                    Text(result.text)
                }
            },
            confirmButton = {
                TextButton(onClick = { vm.consumeTestResult() }) { Text("确定") }
            },
        )
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}
