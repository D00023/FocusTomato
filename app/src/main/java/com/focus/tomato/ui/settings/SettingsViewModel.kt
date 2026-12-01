package com.focus.tomato.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.focus.tomato.R
import com.focus.tomato.domain.model.AppSettings
import com.focus.tomato.domain.model.DailyGoalMode
import com.focus.tomato.domain.model.ThemeMode
import com.focus.tomato.domain.repository.SessionRepository
import com.focus.tomato.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** 设置页状态：全部修改即时写入 SettingsRepository，失败只提示不崩溃。 */
class SettingsViewModel(
    private val settingsRepository: SettingsRepository,
    private val sessionRepository: SessionRepository,
) : ViewModel() {

    val settings: StateFlow<AppSettings> = settingsRepository.settings
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = AppSettings(),
        )

    private val _messageRes = MutableStateFlow<Int?>(null)
    val messageRes: StateFlow<Int?> = _messageRes.asStateFlow()

    fun consumeMessage() {
        _messageRes.value = null
    }

    private fun update(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch {
            runCatching { settingsRepository.update(transform) }
                .onFailure { _messageRes.value = R.string.ui_settings_saved_failed }
        }
    }

    fun setFocusMinutes(value: Int) = update { it.copy(focusMinutes = value) }

    fun setShortBreakMinutes(value: Int) = update { it.copy(shortBreakMinutes = value) }

    fun setLongBreakMinutes(value: Int) = update { it.copy(longBreakMinutes = value) }

    fun setCyclesBeforeLongBreak(value: Int) = update { it.copy(cyclesBeforeLongBreak = value) }

    fun setAutoStartBreaks(value: Boolean) = update { it.copy(autoStartBreaks = value) }

    fun setAutoStartFocus(value: Boolean) = update { it.copy(autoStartFocus = value) }

    fun setSoundEnabled(value: Boolean) = update { it.copy(soundEnabled = value) }

    fun setSoundId(value: String) = update { it.copy(soundId = value) }

    fun setVibrationEnabled(value: Boolean) = update { it.copy(vibrationEnabled = value) }

    fun setKeepScreenOn(value: Boolean) = update { it.copy(keepScreenOn = value) }

    fun setDailyGoal(value: Int) = update { it.copy(dailyGoalPomodoros = value) }

    /** 每日目标：计量方式与对应目标值一起保存，避免「切到时间目标但分钟数没写」的中间态。 */
    fun setGoal(mode: DailyGoalMode, pomodoros: Int, minutes: Int) = update {
        it.copy(goalMode = mode, dailyGoalPomodoros = pomodoros, dailyGoalMinutes = minutes)
    }

    fun setThemeMode(value: ThemeMode) = update { it.copy(themeMode = value) }

    fun setDynamicColor(value: Boolean) = update { it.copy(dynamicColor = value) }

    fun clearStats() {
        viewModelScope.launch {
            runCatching { sessionRepository.clearAll() }
                .onSuccess { _messageRes.value = R.string.ui_settings_cleared }
                .onFailure { _messageRes.value = R.string.ui_settings_clear_failed }
        }
    }
}