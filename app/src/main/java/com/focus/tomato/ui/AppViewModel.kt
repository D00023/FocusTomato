package com.focus.tomato.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.focus.tomato.domain.model.AppSettings
import com.focus.tomato.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

/**
 * 应用级状态：当前只负责主题（深浅色 / 动态取色）。
 * 用 Eagerly 保证首帧就能拿到用户设置，避免启动时闪一下默认主题。
 */
class AppViewModel(settingsRepository: SettingsRepository) : ViewModel() {
    val settings: StateFlow<AppSettings> = settingsRepository.settings
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = AppSettings(),
        )
}