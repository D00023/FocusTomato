package com.focus.tomato.data

import com.focus.tomato.domain.model.AppSettings

/**
 * 设置值合法区间与 clamp 规则（纯函数，可 JVM 单测）。
 *
 * 合法区间（产品约定，与持久化实现无关）：
 * - [AppSettings.focusMinutes] 1..180
 * - [AppSettings.shortBreakMinutes] 1..60
 * - [AppSettings.longBreakMinutes] 1..120
 * - [AppSettings.cyclesBeforeLongBreak] 2..12
 * - [AppSettings.dailyGoalPomodoros] 1..48
 * - [AppSettings.dailyGoalMinutes] 15..600（时间目标，单位分钟）
 * - [AppSettings.soundId] 必须属于 [AppSettings.SOUND_IDS]，否则回退 "bell"
 *
 * 为什么读取也要 clamp：历史版本或异常写入可能留下越界值，若直接参与计时会让
 * 阶段时长/周期/目标全部跑飞；读取时就地纠正，写入前同样过一遍 [apply]，防止非法值再次落盘。
 */
object SettingsClamp {

    const val FOCUS_MINUTES_MIN = 1
    const val FOCUS_MINUTES_MAX = 180

    const val SHORT_BREAK_MINUTES_MIN = 1
    const val SHORT_BREAK_MINUTES_MAX = 60

    const val LONG_BREAK_MINUTES_MIN = 1
    const val LONG_BREAK_MINUTES_MAX = 120

    const val CYCLES_MIN = 2
    const val CYCLES_MAX = 12

    const val DAILY_GOAL_MIN = 1
    const val DAILY_GOAL_MAX = 48

    const val DAILY_GOAL_MINUTES_MIN = 15
    const val DAILY_GOAL_MINUTES_MAX = 600

    /** 对全部数值字段做区间收窄，并校验音效标识；布尔/主题枚举本身类型安全，原样保留。 */
    fun apply(settings: AppSettings): AppSettings = settings.copy(
        focusMinutes = settings.focusMinutes.coerceIn(FOCUS_MINUTES_MIN, FOCUS_MINUTES_MAX),
        shortBreakMinutes = settings.shortBreakMinutes.coerceIn(
            SHORT_BREAK_MINUTES_MIN,
            SHORT_BREAK_MINUTES_MAX,
        ),
        longBreakMinutes = settings.longBreakMinutes.coerceIn(
            LONG_BREAK_MINUTES_MIN,
            LONG_BREAK_MINUTES_MAX,
        ),
        cyclesBeforeLongBreak = settings.cyclesBeforeLongBreak.coerceIn(CYCLES_MIN, CYCLES_MAX),
        dailyGoalPomodoros = settings.dailyGoalPomodoros.coerceIn(DAILY_GOAL_MIN, DAILY_GOAL_MAX),
        dailyGoalMinutes = settings.dailyGoalMinutes.coerceIn(
            DAILY_GOAL_MINUTES_MIN,
            DAILY_GOAL_MINUTES_MAX,
        ),
        breakLimitMinutes = settings.breakLimitMinutes.coerceIn(1, 120),
        breakWarningSeconds = settings.breakWarningSeconds.coerceIn(0, 600),
        soundId = if (settings.soundId in AppSettings.SOUND_IDS) {
            settings.soundId
        } else {
            AppSettings.DEFAULTS.soundId
        },
    )
}
