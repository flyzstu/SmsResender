package com.example.smsforwarder.ui.rules

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.smsforwarder.data.db.RuleEntity
import com.example.smsforwarder.data.model.RuleType
import com.example.smsforwarder.ui.VmFactory

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RulesScreen(factory: VmFactory) {
    val vm: RulesViewModel = viewModel(factory = factory)
    val rules by vm.rules.collectAsStateWithLifecycle()
    val forwardAll by vm.forwardAll.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<RuleEntity?>(null) }

    Scaffold(
        topBar = { TopAppBar(title = { Text("规则") }) },
        floatingActionButton = {
            FloatingActionButton(onClick = { editing = RuleEntity(name = "") }) {
                Icon(Icons.Filled.Add, contentDescription = "添加规则")
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            Card(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("转发全部短信", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "开启后所有短信都转发（黑名单仍生效）；关闭后仅转发命中白名单规则的短信",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.outline,
                        )
                    }
                    Switch(checked = forwardAll, onCheckedChange = { vm.setForwardAll(it) })
                }
            }

            if (rules.isEmpty()) {
                Column(
                    Modifier.fillMaxSize().padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        "还没有规则\n点击右下角 + 添加，或开启「转发全部短信」",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.outline,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(rules, key = { it.id }) { rule ->
                        RuleCard(
                            rule = rule,
                            onToggle = { vm.setEnabled(rule, it) },
                            onClick = { editing = rule },
                        )
                    }
                }
            }
        }
    }

    editing?.let { rule ->
        RuleEditorDialog(
            initial = rule,
            onDismiss = { editing = null },
            onSave = {
                vm.saveRule(it)
                editing = null
            },
            onDelete = {
                vm.deleteRule(rule)
                editing = null
            },
        )
    }
}

@Composable
private fun RuleCard(rule: RuleEntity, onToggle: (Boolean) -> Unit, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TypeChip(rule.type)
                Spacer(Modifier.padding(4.dp))
                Text(
                    rule.name,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                Switch(checked = rule.enabled, onCheckedChange = onToggle)
            }
            Spacer(Modifier.padding(2.dp))
            Text(
                buildString {
                    val parts = mutableListOf<String>()
                    if (rule.senderKeyword.isNotBlank()) parts.add("发送者: ${rule.senderKeyword}")
                    if (rule.contentKeyword.isNotBlank()) parts.add("内容: ${rule.contentKeyword}")
                    if (parts.isEmpty()) parts.add("无条件（命中即转发）")
                    append(parts.joinToString(" · "))
                    if (rule.useRegex) append(" · 正则")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.outline,
            )
        }
    }
}

@Composable
private fun TypeChip(type: RuleType) {
    val (label, color) = when (type) {
        RuleType.WHITELIST -> "白名单" to MaterialTheme.colorScheme.primary
        RuleType.BLACKLIST -> "黑名单" to MaterialTheme.colorScheme.error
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
private fun RuleEditorDialog(
    initial: RuleEntity,
    onDismiss: () -> Unit,
    onSave: (RuleEntity) -> Unit,
    onDelete: () -> Unit,
) {
    var name by remember { mutableStateOf(initial.name) }
    var type by remember { mutableStateOf(initial.type) }
    var senderKeyword by remember { mutableStateOf(initial.senderKeyword) }
    var contentKeyword by remember { mutableStateOf(initial.contentKeyword) }
    var useRegex by remember { mutableStateOf(initial.useRegex) }
    var enabled by remember { mutableStateOf(initial.enabled) }
    var error by remember { mutableStateOf<String?>(null) }

    fun validateAndSave() {
        if (name.isBlank()) {
            error = "请填写规则名称"
            return
        }
        if (useRegex) {
            (listOf("发送者" to senderKeyword, "内容" to contentKeyword)).forEach { (field, pattern) ->
                if (pattern.isNotBlank()) {
                    try {
                        Regex(pattern)
                    } catch (e: Exception) {
                        error = "$field 正则表达式无效: ${e.message}"
                        return
                    }
                }
            }
        }
        onSave(
            initial.copy(
                name = name.trim(),
                type = type,
                senderKeyword = senderKeyword.trim(),
                contentKeyword = contentKeyword.trim(),
                useRegex = useRegex,
                enabled = enabled,
            ),
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.id == 0L) "添加规则" else "编辑规则") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = type == RuleType.WHITELIST,
                        onClick = { type = RuleType.WHITELIST },
                        label = { Text("白名单") },
                    )
                    FilterChip(
                        selected = type == RuleType.BLACKLIST,
                        onClick = { type = RuleType.BLACKLIST },
                        label = { Text("黑名单") },
                    )
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("规则名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = senderKeyword,
                    onValueChange = { senderKeyword = it },
                    label = { Text("发送者关键词（留空=不限）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = contentKeyword,
                    onValueChange = { contentKeyword = it },
                    label = { Text("短信内容关键词（留空=不限）") },
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("使用正则表达式", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "忽略大小写",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.outline,
                        )
                    }
                    Switch(checked = useRegex, onCheckedChange = { useRegex = it })
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("启用", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Switch(checked = enabled, onCheckedChange = { enabled = it })
                }
                error?.let {
                    Text(it, color = Color.Red, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Row {
                if (initial.id != 0L) {
                    TextButton(onClick = onDelete) {
                        Text("删除", color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = { validateAndSave() }) { Text("保存") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
