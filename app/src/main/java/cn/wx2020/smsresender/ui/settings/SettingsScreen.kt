package cn.wx2020.smsresender.ui.settings

import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SimCard
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import cn.wx2020.smsresender.data.ForwardSettings
import cn.wx2020.smsresender.ui.VmFactory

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
            apiBody = """{"sender":"{sender}","text":"{text}","receiver":"{receiver}","slot":"{simSlot}","model":"{model}","time":"{time}"}""",
        )
    },
    ApiPreset("GET查询") {
        it.copy(
            apiMethod = "GET",
            apiUrl = "https://your.server/api/sms?from={sender}&msg={text}&to={receiver}&slot={simSlot}&model={model}",
        )
    },
    ApiPreset("Bark(iOS推送)") {
        it.copy(
            apiMethod = "GET",
            apiUrl = "https://api.day.app/你的Key/{sender}/{text}?group={model}",
        )
    },
    ApiPreset("Server酱") {
        it.copy(
            apiMethod = "POST",
            apiUrl = "https://sctapi.ftqq.com/你的Key.send",
            apiBody = "title={sender}&desp=设备:{model} 接收卡槽:{simSlot}\n\n{text}",
        )
    },
    ApiPreset("钉钉机器人") {
        it.copy(
            apiMethod = "POST",
            apiUrl = "https://oapi.dingtalk.com/robot/send?access_token=你的Token",
            apiHeaders = "",
            apiBody = """{"msgtype":"text","text":{"content":"[{model}] {sender} (卡槽{simSlot}): {text}"}}""",
        )
    },
    ApiPreset("飞书机器人") {
        it.copy(
            apiMethod = "POST",
            apiUrl = "https://open.feishu.cn/open-apis/bot/v2/hook/你的Hook",
            apiHeaders = "",
            apiBody = """{"msg_type":"text","content":{"text":"[{model}] {sender} (卡槽{simSlot}): {text}"}}""",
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
    val deviceOverview by vm.deviceOverview.collectAsStateWithLifecycle()
    val dedupResult by vm.dedupResult.collectAsStateWithLifecycle()
    var showDedupConfirm by remember { mutableStateOf(false) }

    // 页面加载及切回前台时刷新设备与卡槽信息
    LaunchedEffect(Unit) {
        vm.loadDeviceOverview(context)
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                vm.loadDeviceOverview(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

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
            // 设备型号与卡槽信息卡片
            SettingsCard(title = "设备与卡槽信息") {
                val overview = deviceOverview
                if (overview != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "设备型号",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.outline,
                            )
                            Text(
                                text = overview.marketName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "${overview.manufacturer} · ${overview.androidVersion}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.outline,
                            )
                        }
                        IconButton(onClick = {
                            vm.loadDeviceOverview(context)
                            Toast.makeText(context, "已刷新设备与卡槽信息", Toast.LENGTH_SHORT).show()
                        }) {
                            Icon(Icons.Outlined.Refresh, contentDescription = "刷新")
                        }
                    }

                    Spacer(Modifier.height(4.dp))
                    Text(
                        "卡槽及对应手机号",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.outline,
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        overview.slots.forEach { slot ->
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                shape = RoundedCornerShape(8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Surface(
                                        color = if (slot.isPresent) {
                                             MaterialTheme.colorScheme.primaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surface
                                        },
                                        shape = RoundedCornerShape(6.dp),
                                        modifier = Modifier.padding(end = 10.dp),
                                    ) {
                                        Text(
                                            text = "SIM ${slot.slotIndex}",
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = if (slot.isPresent) {
                                                MaterialTheme.colorScheme.onPrimaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.outline
                                            },
                                        )
                                    }
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = slot.displayName,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                        )
                                        val phoneDesc = if (!slot.isPresent) {
                                            "未插卡"
                                        } else if (!slot.phoneNumber.isNullOrBlank()) {
                                            slot.phoneNumber
                                        } else {
                                            "手机号未写入 SIM 卡或未授权"
                                        }
                                        Text(
                                            text = phoneDesc,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (!slot.phoneNumber.isNullOrBlank()) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.outline
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("正在读取设备与卡槽信息…", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            SettingsCard(title = "转发模式") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "使用 goAsync 协程即时转发",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "开启：收到短信立即在广播协程中直接发起 HTTP 请求（息屏与后台即时推送）\n关闭：默认由系统 WorkManager 队列调度",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.outline,
                        )
                    }
                    Switch(
                        checked = s.directForward,
                        onCheckedChange = { update { v -> v.copy(directForward = it) } },
                    )
                }
            }

            SettingsCard(title = "回扫补发") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "回扫补发近 7 天未转发短信",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "开启：回扫补发近 7 天内未转发的短信（单次最多 20 条）\n关闭：回扫只归档历史，不补发",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.outline,
                        )
                    }
                    Switch(
                        checked = s.catchUpReplayEnabled,
                        onCheckedChange = { v -> update { it.copy(catchUpReplayEnabled = v) } },
                    )
                }
            }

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
                    label = { Text("URL（支持变量）") },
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
                        "GET 请求不含请求体，请在 URL 中使用 {sender} / {text} 等变量拼接查询参数",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.outline,
                    )
                }
                Text(
                    "可用变量：{sender} 发送者 · {text} 内容 · {receiver} 接收号码 · {simSlot} 卡槽 · {simName} 卡名 · {model} 设备型号 · {time} 时间 · {timestamp} 毫秒时间戳",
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

            SettingsCard(title = "历史记录维护") {
                Text(
                    "合并历史重复项：按系统短信 ID 分组，每组只保留最早一条；没有系统 ID 的历史记录不动，也不会清空记录。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline,
                )
                OutlinedButton(
                    onClick = { showDedupConfirm = true },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("去重历史记录") }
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
                            "2. 授予电话权限后，可自动识别接收卡槽（卡槽1/2）与本机号码\n" +
                            "3. 部分机型需在系统设置中允许本 App「后台自启动/无限制省电」，否则息屏后可能收不到广播\n" +
                            "4. 转发失败会按所选次数自动重试；也可在消息详情中手动重试",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(Modifier.padding(bottom = 16.dp))
        }
    }

    if (showDedupConfirm) {
        AlertDialog(
            onDismissRequest = { showDedupConfirm = false },
            title = { Text("确认去重历史记录？") },
            text = {
                Text(
                    "仅删除 systemSmsId 重复组的多余记录（每组保留最早一条）；" +
                        "没有系统 ID 的记录与其他数据不受影响，不会清空全部记录。此操作不可撤销。",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showDedupConfirm = false
                    vm.deduplicateMessages()
                }) { Text("确认去重") }
            },
            dismissButton = {
                TextButton(onClick = { showDedupConfirm = false }) { Text("取消") }
            },
        )
    }

    dedupResult?.let { n ->
        AlertDialog(
            onDismissRequest = { vm.consumeDedupResult() },
            title = { Text("去重完成") },
            text = { Text("已删除 $n 条重复记录；消息列表已自动刷新。") },
            confirmButton = {
                TextButton(onClick = { vm.consumeDedupResult() }) { Text("确定") }
            },
        )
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
