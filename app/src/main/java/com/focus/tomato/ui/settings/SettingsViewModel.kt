package com.focus.tomato.ui.settings

import android.content.ContentResolver
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.focus.tomato.R
import com.focus.tomato.data.BackupManager
import com.focus.tomato.domain.model.AppSettings
import com.focus.tomato.domain.model.DailyGoalMode
import com.focus.tomato.domain.model.ThemeMode
import com.focus.tomato.domain.repository.SessionRepository
import com.focus.tomato.domain.repository.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 设置页状态：全部修改即时写入 SettingsRepository，失败只提示不崩溃。 */
class SettingsViewModel(
    private val settingsRepository: SettingsRepository,
    private val sessionRepository: SessionRepository,
    private val backupManager: BackupManager,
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

    fun setContinuousFocus(value: Boolean) = update { it.copy(continuousFocus = value) }

    fun setMilestoneAlert(value: Boolean) = update { it.copy(milestoneAlert = value) }

    fun setProportionalBreak(value: Boolean) = update { it.copy(proportionalBreak = value) }

    fun setBreakLimitMinutes(value: Int) = update { it.copy(breakLimitMinutes = value) }

    fun setBreakWarningSeconds(value: Int) = update { it.copy(breakWarningSeconds = value) }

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

    /** 常驻倒计时圆球浮窗开关；真正的显隐由 FloatingOrbController 根据开关/权限/前后台统一决定。 */
    fun setFloatingOrbEnabled(value: Boolean) = update { it.copy(floatingOrbEnabled = value) }

    /** 用户从悬浮窗授权页返回但未授权时，通过现有 snackbar 给出提示。 */
    fun showFloatingPermissionNeeded() {
        _messageRes.value = R.string.ui_settings_floating_permission_needed
    }

    fun clearStats() {
        viewModelScope.launch {
            runCatching { sessionRepository.clearAll() }
                .onSuccess { _messageRes.value = R.string.ui_settings_cleared }
                .onFailure { _messageRes.value = R.string.ui_settings_clear_failed }
        }
    }

    /**
     * 导出全部数据到用户通过系统文件选择器指定的 [uri]。
     * 文件写入在 IO 线程完成；失败只提示，不影响应用内数据。
     */
    fun exportTo(resolver: ContentResolver, uri: Uri) {
        viewModelScope.launch {
            runCatching {
                val json = backupManager.exportJson()
                withContext(Dispatchers.IO) {
                    val output = resolver.openOutputStream(uri, "wt")
                        ?: error("无法打开导出文件")
                    output.use { stream -> stream.write(json.toByteArray(Charsets.UTF_8)) }
                }
            }.onSuccess {
                _messageRes.value = R.string.ui_settings_export_success
            }.onFailure { error ->
                Log.e(TAG, "导出数据失败", error)
                _messageRes.value = R.string.ui_settings_export_failed
            }
        }
    }

    /**
     * 从用户选择的 [uri] 导入备份。导入会整体覆盖本机数据（调用方需先二次确认）。
     * 失败时数据库保持原样（[BackupManager] 内部使用事务）。
     */
    fun importFrom(resolver: ContentResolver, uri: Uri) {
        viewModelScope.launch {
            runCatching {
                val raw = withContext(Dispatchers.IO) {
                    val input = resolver.openInputStream(uri) ?: error("无法打开备份文件")
                    input.use { stream -> stream.bufferedReader(Charsets.UTF_8).readText() }
                }
                backupManager.importJson(raw)
            }.onSuccess { summary ->
                Log.i(TAG, "导入完成：tasks=${summary.tasks} sessions=${summary.sessions} skipped=${summary.skipped}")
                _messageRes.value = R.string.ui_settings_import_success
            }.onFailure { error ->
                Log.e(TAG, "导入数据失败", error)
                _messageRes.value = R.string.ui_settings_import_failed
            }
        }
    }

    private companion object {
        const val TAG = "SettingsViewModel"
    }
}
