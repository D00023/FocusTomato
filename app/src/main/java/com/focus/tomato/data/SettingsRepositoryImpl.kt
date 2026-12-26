package com.focus.tomato.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.focus.tomato.domain.model.AppSettings
import com.focus.tomato.domain.model.DailyGoalMode
import com.focus.tomato.domain.model.ThemeMode
import com.focus.tomato.domain.repository.SettingsRepository
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * 单例 DataStore。
 *
 * 注意：同一个文件在进程内只能有一个 `DataStore` 实例，否则会抛
 * "There are multiple DataStores active for the same file"。因此必须声明为文件级扩展属性，
 * 所有 [SettingsRepositoryImpl] 实例共用同一个 delegate。
 *
 * 本设置存储只承载用户偏好；计时快照（进行中的阶段/剩余时间）由 core 模块另行持久化，
 * 两者互不影响。
 */
private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/**
 * 持久化 key。全部字段都显式命名，方便以后做版本迁移或跨端导出。
 * 启用 DataStore 而不使用 SharedPreferences：异步、事务性、无 commit/apply 阻塞。
 */
private object SettingsKeys {
    val CONTINUOUS_FOCUS = booleanPreferencesKey("continuous_focus")
    val MILESTONE_ALERT = booleanPreferencesKey("milestone_alert")
    val PROPORTIONAL_BREAK = booleanPreferencesKey("proportional_break")
    val BREAK_LIMIT_MINUTES = intPreferencesKey("break_limit_minutes")
    val BREAK_WARNING_SECONDS = intPreferencesKey("break_warning_seconds")
    val FOCUS_MINUTES = intPreferencesKey("focus_minutes")
    val SHORT_BREAK_MINUTES = intPreferencesKey("short_break_minutes")
    val LONG_BREAK_MINUTES = intPreferencesKey("long_break_minutes")
    val CYCLES_BEFORE_LONG_BREAK = intPreferencesKey("cycles_before_long_break")
    val AUTO_START_BREAKS = booleanPreferencesKey("auto_start_breaks")
    val AUTO_START_FOCUS = booleanPreferencesKey("auto_start_focus")
    val SOUND_ENABLED = booleanPreferencesKey("sound_enabled")
    val SOUND_ID = stringPreferencesKey("sound_id")
    val VIBRATION_ENABLED = booleanPreferencesKey("vibration_enabled")
    val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
    val DAILY_GOAL_POMODOROS = intPreferencesKey("daily_goal_pomodoros")
    val GOAL_MODE = stringPreferencesKey("goal_mode")
    val DAILY_GOAL_MINUTES = intPreferencesKey("daily_goal_minutes")
    val THEME_MODE = stringPreferencesKey("theme_mode")
    val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
    val FLOATING_ORB_ENABLED = booleanPreferencesKey("floating_orb_enabled")
}

/**
 * DataStore Preferences 设置仓库。
 *
 * 契约：
 * - [settings] 每次持久化变化都会发射最新值；读取时统一走 [SettingsClamp]，非法值不会漏给下游；
 * - [update] 在 `edit` 事务内"读当前 → 变换 → 写回全部字段"，原子且不会丢字段；
 * - [resetToDefaults] 清空 Preferences 后由映射层自然回落到 [AppSettings.DEFAULTS]。
 */
class SettingsRepositoryImpl(context: Context) : SettingsRepository {

    private val appContext: Context = context.applicationContext

    override val settings: Flow<AppSettings> = appContext.settingsDataStore.data
        .catch { throwable ->
            // 磁盘 IO 异常/文件损坏时降级为默认设置，设置页不能因读失败而崩溃。
            if (throwable is IOException) emit(emptyPreferences()) else throw throwable
        }
        .map { preferences -> preferences.toAppSettings() }

    override suspend fun current(): AppSettings = settings.first()

    override suspend fun update(transform: (AppSettings) -> AppSettings) {
        appContext.settingsDataStore.edit { preferences ->
            // edit 的 lambda 里只用同步操作：先把手头 prefs 映射成 AppSettings，变换后再写回全部字段。
            val next = SettingsClamp.apply(transform(preferences.toAppSettings()))
            preferences.writeAll(next)
        }
    }

    override suspend fun save(settings: AppSettings) {
        val snapshot = settings
        update { snapshot }
    }

    override suspend fun resetToDefaults() {
        appContext.settingsDataStore.edit { preferences -> preferences.clear() }
    }
}

/** Preferences → AppSettings：缺失字段回退默认值，未知枚举值回退 SYSTEM，最后统一 clamp。 */
private fun Preferences.toAppSettings(): AppSettings {
    val defaults = AppSettings.DEFAULTS
    return SettingsClamp.apply(
        AppSettings(
            focusMinutes = this[SettingsKeys.FOCUS_MINUTES] ?: defaults.focusMinutes,
            shortBreakMinutes = this[SettingsKeys.SHORT_BREAK_MINUTES]
                ?: defaults.shortBreakMinutes,
            longBreakMinutes = this[SettingsKeys.LONG_BREAK_MINUTES] ?: defaults.longBreakMinutes,
            cyclesBeforeLongBreak = this[SettingsKeys.CYCLES_BEFORE_LONG_BREAK]
                ?: defaults.cyclesBeforeLongBreak,
            autoStartBreaks = this[SettingsKeys.AUTO_START_BREAKS] ?: defaults.autoStartBreaks,
            autoStartFocus = this[SettingsKeys.AUTO_START_FOCUS] ?: defaults.autoStartFocus,
            soundEnabled = this[SettingsKeys.SOUND_ENABLED] ?: defaults.soundEnabled,
            soundId = this[SettingsKeys.SOUND_ID] ?: defaults.soundId,
            vibrationEnabled = this[SettingsKeys.VIBRATION_ENABLED] ?: defaults.vibrationEnabled,
            keepScreenOn = this[SettingsKeys.KEEP_SCREEN_ON] ?: defaults.keepScreenOn,
            dailyGoalPomodoros = this[SettingsKeys.DAILY_GOAL_POMODOROS]
                ?: defaults.dailyGoalPomodoros,
            goalMode = parseGoalMode(this[SettingsKeys.GOAL_MODE]),
            dailyGoalMinutes = this[SettingsKeys.DAILY_GOAL_MINUTES]
                ?: defaults.dailyGoalMinutes,
            themeMode = parseThemeMode(this[SettingsKeys.THEME_MODE]),
            dynamicColor = this[SettingsKeys.DYNAMIC_COLOR] ?: defaults.dynamicColor,
            continuousFocus = this[SettingsKeys.CONTINUOUS_FOCUS] ?: defaults.continuousFocus,
            milestoneAlert = this[SettingsKeys.MILESTONE_ALERT] ?: defaults.milestoneAlert,
            proportionalBreak = this[SettingsKeys.PROPORTIONAL_BREAK] ?: defaults.proportionalBreak,
            breakLimitMinutes = this[SettingsKeys.BREAK_LIMIT_MINUTES] ?: defaults.breakLimitMinutes,
            breakWarningSeconds = this[SettingsKeys.BREAK_WARNING_SECONDS] ?: defaults.breakWarningSeconds,
            floatingOrbEnabled = this[SettingsKeys.FLOATING_ORB_ENABLED] ?: defaults.floatingOrbEnabled,
        ),
    )
}

/** 枚举按 name 持久化；未知值（版本降级、手写坏数据）回退 SYSTEM，绝不崩溃。 */
private fun parseThemeMode(raw: String?): ThemeMode =
    ThemeMode.entries.firstOrNull { it.name == raw } ?: ThemeMode.SYSTEM

/** 目标计量方式同样按 name 持久化，未知值回退到默认的「按番茄数」。 */
private fun parseGoalMode(raw: String?): DailyGoalMode =
    DailyGoalMode.entries.firstOrNull { it.name == raw } ?: DailyGoalMode.POMODORO

/** AppSettings → 全量写回 Preferences，保证不会残留旧字段值。 */
private fun MutablePreferences.writeAll(settings: AppSettings) {
    this[SettingsKeys.FOCUS_MINUTES] = settings.focusMinutes
    this[SettingsKeys.SHORT_BREAK_MINUTES] = settings.shortBreakMinutes
    this[SettingsKeys.LONG_BREAK_MINUTES] = settings.longBreakMinutes
    this[SettingsKeys.CYCLES_BEFORE_LONG_BREAK] = settings.cyclesBeforeLongBreak
    this[SettingsKeys.AUTO_START_BREAKS] = settings.autoStartBreaks
    this[SettingsKeys.AUTO_START_FOCUS] = settings.autoStartFocus
    this[SettingsKeys.SOUND_ENABLED] = settings.soundEnabled
    this[SettingsKeys.SOUND_ID] = settings.soundId
    this[SettingsKeys.VIBRATION_ENABLED] = settings.vibrationEnabled
    this[SettingsKeys.KEEP_SCREEN_ON] = settings.keepScreenOn
    this[SettingsKeys.DAILY_GOAL_POMODOROS] = settings.dailyGoalPomodoros
    this[SettingsKeys.GOAL_MODE] = settings.goalMode.name
    this[SettingsKeys.DAILY_GOAL_MINUTES] = settings.dailyGoalMinutes
    this[SettingsKeys.THEME_MODE] = settings.themeMode.name
    this[SettingsKeys.DYNAMIC_COLOR] = settings.dynamicColor
    this[SettingsKeys.CONTINUOUS_FOCUS] = settings.continuousFocus
    this[SettingsKeys.MILESTONE_ALERT] = settings.milestoneAlert
    this[SettingsKeys.PROPORTIONAL_BREAK] = settings.proportionalBreak
    this[SettingsKeys.BREAK_LIMIT_MINUTES] = settings.breakLimitMinutes
    this[SettingsKeys.BREAK_WARNING_SECONDS] = settings.breakWarningSeconds
    this[SettingsKeys.FLOATING_ORB_ENABLED] = settings.floatingOrbEnabled
}
