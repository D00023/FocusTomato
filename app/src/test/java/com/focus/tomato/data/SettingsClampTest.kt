package com.focus.tomato.data

import com.focus.tomato.domain.model.AppSettings
import com.focus.tomato.domain.model.DailyGoalMode
import com.focus.tomato.domain.model.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [SettingsClamp] 纯函数单元测试：验证设置读写两侧共用的 clamp 规则。
 * 不依赖 Android / DataStore，属于纯 JVM 测试。
 */
class SettingsClampTest {

    @Test
    fun defaultsAreAlreadyValid() {
        assertEquals(AppSettings.DEFAULTS, SettingsClamp.apply(AppSettings.DEFAULTS))
    }

    @Test
    fun tooSmallValuesAreClampedToMinimum() {
        val clamped = SettingsClamp.apply(
            AppSettings(
                focusMinutes = 0,
                shortBreakMinutes = -5,
                longBreakMinutes = 0,
                cyclesBeforeLongBreak = 0,
                dailyGoalPomodoros = -3,
            ),
        )

        assertEquals(SettingsClamp.FOCUS_MINUTES_MIN, clamped.focusMinutes)
        assertEquals(SettingsClamp.SHORT_BREAK_MINUTES_MIN, clamped.shortBreakMinutes)
        assertEquals(SettingsClamp.LONG_BREAK_MINUTES_MIN, clamped.longBreakMinutes)
        assertEquals(SettingsClamp.CYCLES_MIN, clamped.cyclesBeforeLongBreak)
        assertEquals(SettingsClamp.DAILY_GOAL_MIN, clamped.dailyGoalPomodoros)
    }

    @Test
    fun tooLargeValuesAreClampedToMaximum() {
        val clamped = SettingsClamp.apply(
            AppSettings(
                focusMinutes = 500,
                shortBreakMinutes = 999,
                longBreakMinutes = 999,
                cyclesBeforeLongBreak = 99,
                dailyGoalPomodoros = 999,
            ),
        )

        assertEquals(SettingsClamp.FOCUS_MINUTES_MAX, clamped.focusMinutes)
        assertEquals(SettingsClamp.SHORT_BREAK_MINUTES_MAX, clamped.shortBreakMinutes)
        assertEquals(SettingsClamp.LONG_BREAK_MINUTES_MAX, clamped.longBreakMinutes)
        assertEquals(SettingsClamp.CYCLES_MAX, clamped.cyclesBeforeLongBreak)
        assertEquals(SettingsClamp.DAILY_GOAL_MAX, clamped.dailyGoalPomodoros)
    }

    @Test
    fun legalInRangeValuesArePreserved() {
        val settings = AppSettings(
            focusMinutes = 50,
            shortBreakMinutes = 10,
            longBreakMinutes = 20,
            cyclesBeforeLongBreak = 6,
            dailyGoalPomodoros = 12,
            soundId = "wood",
        )
        assertEquals(settings, SettingsClamp.apply(settings))
    }

    @Test
    fun goalModeIsPreservedAndClampedToKnownValues() {
        assertEquals(
            DailyGoalMode.FOCUS_MINUTES,
            SettingsClamp.apply(AppSettings(goalMode = DailyGoalMode.FOCUS_MINUTES)).goalMode,
        )
        assertEquals(
            DailyGoalMode.POMODORO,
            SettingsClamp.apply(AppSettings(goalMode = DailyGoalMode.POMODORO)).goalMode,
        )
    }

    @Test
    fun dailyGoalMinutesIsClampedToTimeGoalRange() {
        assertEquals(15, SettingsClamp.apply(AppSettings(dailyGoalMinutes = 0)).dailyGoalMinutes)
        assertEquals(15, SettingsClamp.apply(AppSettings(dailyGoalMinutes = -30)).dailyGoalMinutes)
        assertEquals(600, SettingsClamp.apply(AppSettings(dailyGoalMinutes = 601)).dailyGoalMinutes)
        assertEquals(600, SettingsClamp.apply(AppSettings(dailyGoalMinutes = 9999)).dailyGoalMinutes)
        assertEquals(120, SettingsClamp.apply(AppSettings(dailyGoalMinutes = 120)).dailyGoalMinutes)
    }

    @Test
    fun unknownSoundIdFallsBackToDefault() {
        val clamped = SettingsClamp.apply(AppSettings(soundId = "laser"))
        assertEquals(AppSettings.DEFAULTS.soundId, clamped.soundId)
        assertEquals("bell", clamped.soundId)
    }

    @Test
    fun knownSoundIdsArePreserved() {
        AppSettings.SOUND_IDS.forEach { soundId ->
            assertEquals(soundId, SettingsClamp.apply(AppSettings(soundId = soundId)).soundId)
        }
    }

    @Test
    fun booleanAndThemeFieldsAreUntouched() {
        val settings = AppSettings(
            autoStartBreaks = false,
            autoStartFocus = true,
            soundEnabled = false,
            vibrationEnabled = false,
            keepScreenOn = true,
            themeMode = ThemeMode.DARK,
            dynamicColor = true,
        )
        val clamped = SettingsClamp.apply(settings)

        assertFalse(clamped.autoStartBreaks)
        assertTrue(clamped.autoStartFocus)
        assertFalse(clamped.soundEnabled)
        assertFalse(clamped.vibrationEnabled)
        assertTrue(clamped.keepScreenOn)
        assertEquals(ThemeMode.DARK, clamped.themeMode)
        assertTrue(clamped.dynamicColor)
    }
}