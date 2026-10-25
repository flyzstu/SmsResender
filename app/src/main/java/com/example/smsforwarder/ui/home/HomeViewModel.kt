package com.example.smsforwarder.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.smsforwarder.data.db.MessageEntity
import com.example.smsforwarder.data.model.ForwardStatus
import com.example.smsforwarder.di.AppContainer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class MessageCounts(
    val total: Int = 0,
    val pending: Int = 0,
    val success: Int = 0,
    val failed: Int = 0,
    val skipped: Int = 0,
)

class HomeViewModel(private val container: AppContainer) : ViewModel() {

    private val filterFlow = MutableStateFlow<ForwardStatus?>(null)
    val filter: StateFlow<ForwardStatus?> = filterFlow.asStateFlow()

    val messages: StateFlow<List<MessageEntity>> =
        combine(container.messageDao.observeAll(), filterFlow) { list, filter ->
            if (filter == null) list else list.filter { it.status == filter }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val counts: StateFlow<MessageCounts> = container.messageDao.observeAll()
        .map { list ->
            MessageCounts(
                total = list.size,
                pending = list.count { it.status == ForwardStatus.PENDING },
                success = list.count { it.status == ForwardStatus.SUCCESS },
                failed = list.count { it.status == ForwardStatus.FAILED },
                skipped = list.count { it.status == ForwardStatus.SKIPPED },
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MessageCounts())

    fun setFilter(status: ForwardStatus?) {
        filterFlow.value = status
    }

    /** 失败重试 / 未匹配短信手动转发（忽略规则） */
    fun forwardNow(message: MessageEntity) {
        viewModelScope.launch {
            container.messageDao.update(
                message.copy(
                    status = ForwardStatus.PENDING,
                    attempts = 0,
                    lastError = null,
                    responsePreview = null,
                ),
            )
            container.enqueueForward(message.id)
        }
    }

    fun deleteMessage(message: MessageEntity) {
        viewModelScope.launch { container.messageDao.delete(message) }
    }

    fun clearAll() {
        viewModelScope.launch { container.messageDao.clearAll() }
    }

    /** 导入系统收件箱最近短信（去重），返回导入条数，-1 表示无 READ_SMS 权限 */
    suspend fun importFromInbox(): Int = container.importFromInbox()
}
