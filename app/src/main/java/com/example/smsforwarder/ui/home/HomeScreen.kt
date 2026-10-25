package com.example.smsforwarder.ui.home

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.smsforwarder.data.db.MessageEntity
import com.example.smsforwarder.data.model.ForwardStatus
import com.example.smsforwarder.ui.VmFactory
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun hasSmsPermissions(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.RECEIVE_SMS) ==
        PackageManager.PERMISSION_GRANTED &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) ==
        PackageManager.PERMISSION_GRANTED

private fun formatTime(ts: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(ts))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(factory: VmFactory) {
    val vm: HomeViewModel = viewModel(factory = factory)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val messages by vm.messages.collectAsStateWithLifecycle()
    val counts by vm.counts.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()

    var permissionsGranted by remember {
        mutableStateOf(hasSmsPermissions(context))
    }
    var selectedId by remember { mutableStateOf<Long?>(null) }
    var showClearDialog by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { permissionsGranted = hasSmsPermissions(context) }

    // 从系统设置授予权限返回时刷新状态
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) permissionsGranted = hasSmsPermissions(context)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val selected = messages.firstOrNull { it.id == selectedId }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("消息") },
                actions = {
                    IconButton(onClick = {
                        if (permissionsGranted) {
                            scope.launch {
                                val imported = vm.importFromInbox()
                                Toast.makeText(
                                    context,
                                    if (imported > 0) "已导入 $imported 条（未转发过的新短信）" else "没有可导入的新短信",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                        } else {
                            permissionLauncher.launch(
                                buildList {
                                    add(Manifest.permission.RECEIVE_SMS)
                                    add(Manifest.permission.READ_SMS)
                                    if (android.os.Build.VERSION.SDK_INT >= 33) {
                                        add(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                }.toTypedArray(),
                            )
                        }
                    }) {
                        Icon(Icons.Outlined.Download, contentDescription = "导入系统短信")
                    }
                    IconButton(onClick = { showClearDialog = true }) {
                        Icon(Icons.Outlined.Delete, contentDescription = "清空记录")
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (!permissionsGranted) {
                PermissionBanner(
                    onGrant = {
                        permissionLauncher.launch(
                            buildList {
                                add(Manifest.permission.RECEIVE_SMS)
                                add(Manifest.permission.READ_SMS)
                                if (android.os.Build.VERSION.SDK_INT >= 33) {
                                    add(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            }.toTypedArray(),
                        )
                    },
                )
            }

            FilterRow(
                filter = filter,
                counts = counts,
                onSelect = { vm.setFilter(it) },
            )

            if (messages.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text(
                        if (permissionsGranted) "暂无短信记录\n收到新短信后会自动出现在这里"
                        else "请先授予短信权限，\n或点击右上角导入系统短信",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.outline,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(messages, key = { it.id }) { message ->
                        MessageCard(message = message, onClick = { selectedId = message.id })
                    }
                }
            }
        }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("清空全部消息记录？") },
            text = { Text("仅删除本 App 内的记录，不影响系统短信。") },
            confirmButton = {
                TextButton(onClick = {
                    vm.clearAll()
                    showClearDialog = false
                }) { Text("清空", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) { Text("取消") }
            },
        )
    }

    if (selected != null) {
        MessageDetailDialog(
            message = selected,
            onClose = { selectedId = null },
            onDelete = {
                vm.deleteMessage(selected)
                selectedId = null
            },
            onForward = {
                vm.forwardNow(selected)
                selectedId = null
                Toast.makeText(context, "已加入转发队列", Toast.LENGTH_SHORT).show()
            },
        )
    }
}

@Composable
private fun PermissionBanner(onGrant: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        colors = androidx.compose.material3.CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
        ),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("尚未授予短信权限", style = MaterialTheme.typography.titleSmall)
                Text(
                    "需要 RECEIVE_SMS / READ_SMS 才能接收与读取短信",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = onGrant) { Text("授予") }
        }
    }
}

@Composable
private fun FilterRow(
    filter: ForwardStatus?,
    counts: MessageCounts,
    onSelect: (ForwardStatus?) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilterChip(
            selected = filter == null,
            onClick = { onSelect(null) },
            label = { Text("全部 ${counts.total}") },
        )
        FilterChip(
            selected = filter == ForwardStatus.PENDING,
            onClick = { onSelect(ForwardStatus.PENDING) },
            label = { Text("待转发 ${counts.pending}") },
        )
        FilterChip(
            selected = filter == ForwardStatus.SUCCESS,
            onClick = { onSelect(ForwardStatus.SUCCESS) },
            label = { Text("已转发 ${counts.success}") },
        )
        FilterChip(
            selected = filter == ForwardStatus.FAILED,
            onClick = { onSelect(ForwardStatus.FAILED) },
            label = { Text("失败 ${counts.failed}") },
        )
        FilterChip(
            selected = filter == ForwardStatus.SKIPPED,
            onClick = { onSelect(ForwardStatus.SKIPPED) },
            label = { Text("未匹配 ${counts.skipped}") },
        )
    }
}

@Composable
private fun MessageCard(message: MessageEntity, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    message.sender,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                StatusBadge(message.status)
            }
            Spacer(Modifier.padding(2.dp))
            Text(
                message.body,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.padding(2.dp))
            Text(
                formatTime(message.receivedAt) +
                    (message.matchedRuleName?.let { " · 规则: $it" } ?: "") +
                    " · 尝试 ${message.attempts} 次",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
            )
        }
    }
}

@Composable
private fun StatusBadge(status: ForwardStatus) {
    val (label, color) = when (status) {
        ForwardStatus.PENDING -> "待转发" to MaterialTheme.colorScheme.tertiary
        ForwardStatus.SUCCESS -> "已转发" to Color(0xFF2E7D32)
        ForwardStatus.FAILED -> "转发失败" to MaterialTheme.colorScheme.error
        ForwardStatus.SKIPPED -> "未匹配" to MaterialTheme.colorScheme.outline
    }
    Surface(color = color.copy(alpha = 0.15f), shape = RoundedCornerShape(50)) {
        Text(
            label,
            color = color,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun MessageDetailDialog(
    message: MessageEntity,
    onClose: () -> Unit,
    onDelete: () -> Unit,
    onForward: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("短信详情") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()).heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                DetailRow("发送者", message.sender)
                DetailRow("时间", formatTime(message.receivedAt))
                DetailRow(
                    "状态",
                    when (message.status) {
                        ForwardStatus.PENDING -> "待转发"
                        ForwardStatus.SUCCESS -> "已转发"
                        ForwardStatus.FAILED -> "转发失败"
                        ForwardStatus.SKIPPED -> "未匹配（未转发）"
                    },
                )
                message.matchedRuleName?.let { DetailRow("命中规则", it) }
                DetailRow("尝试次数", "${message.attempts}")
                message.lastError?.let {
                    DetailRow("错误信息", it)
                }
                message.responsePreview?.let { DetailRow("服务端响应", it) }
                SelectionContainer {
                    Column {
                        Text("内容", style = MaterialTheme.typography.labelMedium)
                        Text(message.body, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = {
            Row {
                TextButton(onClick = onDelete) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
                if (message.status != ForwardStatus.PENDING) {
                    TextButton(onClick = onForward) {
                        Text(
                            when (message.status) {
                                ForwardStatus.FAILED -> "重试转发"
                                ForwardStatus.SKIPPED -> "手动转发"
                                else -> "重新转发"
                            },
                        )
                    }
                }
            }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("关闭") } },
    )
}

@Composable
private fun DetailRow(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.outline)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}
