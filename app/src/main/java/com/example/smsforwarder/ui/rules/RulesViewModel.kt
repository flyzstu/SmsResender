package com.example.smsforwarder.ui.rules

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.smsforwarder.data.db.RuleEntity
import com.example.smsforwarder.di.AppContainer
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class RulesViewModel(private val container: AppContainer) : ViewModel() {

    val rules: StateFlow<List<RuleEntity>> = container.ruleDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val forwardAll: StateFlow<Boolean> = container.settingsRepository.settingsFlow
        .map { it.forwardAll }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun setForwardAll(enabled: Boolean) {
        viewModelScope.launch {
            container.settingsRepository.save(
                container.settingsRepository.current().copy(forwardAll = enabled),
            )
        }
    }

    fun saveRule(rule: RuleEntity) {
        viewModelScope.launch {
            if (rule.id == 0L) container.ruleDao.insert(rule) else container.ruleDao.update(rule)
        }
    }

    fun deleteRule(rule: RuleEntity) {
        viewModelScope.launch { container.ruleDao.deleteById(rule.id) }
    }

    fun setEnabled(rule: RuleEntity, enabled: Boolean) {
        viewModelScope.launch { container.ruleDao.update(rule.copy(enabled = enabled)) }
    }
}
