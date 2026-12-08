package com.example.rollcall

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

// ============================================================
// Settings, for the screen that edits them
// ============================================================
// A thin layer over SettingsRepository so the screen never needs a Context.

class SettingsViewModel : ViewModel() {

    private val _settings = MutableStateFlow(AppSettings())
    val settings = _settings.asStateFlow()

    init {
        viewModelScope.launch {
            SettingsRepository.settings().collect { _settings.value = it }
        }
    }

    fun setShakeSensitivity(v: ShakeSensitivity) = viewModelScope.launch {
        SettingsRepository.setShakeSensitivity(v)
    }

    fun setHaptics(v: Boolean) = viewModelScope.launch { SettingsRepository.setHaptics(v) }

    fun setDefaultDie(v: Int) = viewModelScope.launch { SettingsRepository.setDefaultDie(v) }

    fun setCritRule(v: CritRule) = viewModelScope.launch { SettingsRepository.setCritRule(v) }

    fun setTheme(v: ThemeChoice) = viewModelScope.launch { SettingsRepository.setTheme(v) }
}
