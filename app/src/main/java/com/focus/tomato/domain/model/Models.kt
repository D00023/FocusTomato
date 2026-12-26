package com.focus.tomato.domain.model

import java.time.LocalDate

/** 番茄钟的三个阶段。 */
enum class Phase {
    FOCUS,
    SHORT_BREAK,
    LONG_BREAK;

    val isBreak: Boolean
        get() = this != FOCUS

    /** 兜底中文名；UI 优先使用 string 资源。 */
    val label: String
        get() = when (this) {
            FOCUS -> "专注"
            SHORT_BREAK -> "短休息"
            LONG_BREAK -> "长休息"
        }
}

/** 计时器运行状态。 */
enum class TimerStatus { IDLE, RUNNING, PAUSED }

/**
 * 计时器对外暴露的唯一状态快照。UI 通过 [com.focus.tomato.domain.Timer.state] 订阅，
 * 通知栏 / 前台服务同样以它为数据源。
 *
 * 时间语义：所有剩余时间基于 [android.os.SystemClock.elapsedRealtime]（单调时钟），
 * 不受系统时间修改影响，设备休眠时也不会丢失。
 */
data class TimerUiState(
    val phase: Phase = Phase.FOCUS,
    val status: TimerStatus = TimerStatus.IDLE,
    /** 当前阶段剩余毫秒数。IDLE 时等于 [phaseTotalMs]。 */
    val remainingMs: Long = DEFAULT_FOCUS_MS,
    /** 当前阶段的总时长（毫秒）。 */
    val phaseTotalMs: Long = DEFAULT_FOCUS_MS,
    /** 当前周期内已完成的专注次数（从 0 开始）。正在进行的第 N 个番茄 = cycleIndex + 1。 */
    val cycleIndex: Int = 0,
    /** 一个完整周期包含的专注次数（来自设置，默认 4），达到后进入长休息。 */
    val cycleLength: Int = 4,
    /** 今天已完成的番茄数（由 SessionRepository 统计，只增不减）。 */
    val completedPomodorosToday: Int = 0,
    /** 当前关联的任务 id / 标题，可为空。 */
    val activeTaskId: Long? = null,
    val activeTaskTitle: String? = null,
    /** 当前阶段真正开始的墙钟时间（epoch millis），未开始/IDLE 时为 null。 */
    val phaseStartedAt: Long? = null,
    /** 当前阶段实际专注的毫秒数（暂停时间不计入）。 */
    val activeElapsedMs: Long = 0L,
    val continuous: Boolean = false,
    val finishedBlocks: Int = 0,
    val overtime: Boolean = false,
    val offerSeconds: Int = 0,
    val learning: Boolean = false,
) {
    val hasOffer: Boolean get() = offerSeconds > 0
    val displayMs: Long
        get() = when {
            continuous -> (finishedBlocks * phaseTotalMs + activeElapsedMs) / 1000 * 1000
            overtime -> (activeElapsedMs - phaseTotalMs).coerceAtLeast(0L) / 1000 * 1000
            else -> remainingMs
        }

    val clockText: String get() = (if (overtime) "+" else "") + formatClock(displayMs)

    val progress: Float
        get() = if (phaseTotalMs <= 0L) {
            0f
        } else {
            ((phaseTotalMs - remainingMs).toDouble() / phaseTotalMs.toDouble())
                .toFloat()
                .coerceIn(0f, 1f)
        }

    val isRunning: Boolean get() = status == TimerStatus.RUNNING
    val isPaused: Boolean get() = status == TimerStatus.PAUSED
    val isIdle: Boolean get() = status == TimerStatus.IDLE

    /** 本次专注是当前周期的第几个（1 起）。 */
    val pomodoroNumberInCycle: Int get() = cycleIndex + 1

    companion object {
        const val DEFAULT_FOCUS_MS = 25 * 60_000L
    }
}

/** 主题模式（跟随系统 / 浅色 / 深色）。 */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

/**
 * 每日目标的计量方式。
 *
 * - [POMODORO]：按「完成的番茄个数」计；
 * - [FOCUS_MINUTES]：按「累计专注分钟数」计（时间目标），番茄数与时长都会照常记录。
 */
enum class DailyGoalMode { POMODORO, FOCUS_MINUTES }

/**
 * 用户偏好设置。
 *
 * 所有数值均为「分钟」（内部换算为毫秒），取值范围：
 * focus 1..180，shortBreak 1..60，longBreak 1..120，cycles 2..12，
 * dailyGoalPomodoros 1..48，dailyGoalMinutes 15..600。
 */
data class AppSettings(
    val focusMinutes: Int = 25,
    val shortBreakMinutes: Int = 5,
    val longBreakMinutes: Int = 15,
    val cyclesBeforeLongBreak: Int = 4,
    val autoStartBreaks: Boolean = true,
    val autoStartFocus: Boolean = false,
    val soundEnabled: Boolean = true,
    /** 内置提示音标识：bell / chime / wood / digital */
    val soundId: String = "bell",
    val vibrationEnabled: Boolean = true,
    val keepScreenOn: Boolean = false,
    val dailyGoalPomodoros: Int = 8,
    /** 每日目标的计量方式：番茄个数（默认）或专注分钟数。 */
    val goalMode: DailyGoalMode = DailyGoalMode.POMODORO,
    /** 时间目标：每日累计专注分钟数，仅在 [goalMode] = [DailyGoalMode.FOCUS_MINUTES] 时生效。 */
    val dailyGoalMinutes: Int = 120,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    /** Android 12+ 动态取色（Material You）。 */
    val dynamicColor: Boolean = false,
    /**
     * 常驻倒计时圆球浮窗（v1.2.7）。
     *
     * 开启后，当 App 退到后台时在屏幕上显示一个倒计时圆球（学习期间含暂停和阶段间等待），
     * 回到 App 自动收起。需要系统「显示在其他应用上层」（悬浮窗）权限；默认关闭。
     * 浮窗本身的位置等偏好保存在独立的小型 SharedPreferences 中，不随设置备份迁移。
     */
    val floatingOrbEnabled: Boolean = false,
    val continuousFocus: Boolean = false,
    val milestoneAlert: Boolean = false,
    val proportionalBreak: Boolean = false,
    val breakLimitMinutes: Int = 30,
    val breakWarningSeconds: Int = 0,
) {
    fun focusDurationMs(): Long = focusMinutes.coerceIn(1, 180) * 60_000L
    fun shortBreakDurationMs(): Long = shortBreakMinutes.coerceIn(1, 60) * 60_000L
    fun longBreakDurationMs(): Long = longBreakMinutes.coerceIn(1, 120) * 60_000L

    fun durationMsFor(phase: Phase): Long = when (phase) {
        Phase.FOCUS -> focusDurationMs()
        Phase.SHORT_BREAK -> shortBreakDurationMs()
        Phase.LONG_BREAK -> longBreakDurationMs()
    }

    companion object {
        val DEFAULTS = AppSettings()
        val SOUND_IDS = listOf("bell", "chime", "wood", "digital")
    }
}

/** 任务条目。完成一个番茄会自动把 [completedPomodoros] 加一。 */
data class TaskItem(
    val id: Long = 0L,
    val title: String,
    val note: String = "",
    val estimatedPomodoros: Int = 1,
    val completedPomodoros: Int = 0,
    val isDone: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val completedAt: Long? = null,
) {
    val progress: Float
        get() = if (estimatedPomodoros <= 0) 0f
        else (completedPomodoros.toFloat() / estimatedPomodoros.toFloat()).coerceIn(0f, 1f)
}

/** activeMs 为暂停瞬间本番茄已累计的有效时长。墙钟只用于展示起止时间。 */
data class PauseSpan(val start: Long, val end: Long, val activeMs: Long, val durationMs: Long)

data class SessionTrace(
    val token: String? = null,
    val continuous: Boolean = false,
    val pauses: List<PauseSpan> = emptyList(),
) {
    fun longestRun(durationMs: Long): Long {
        var previous = 0L
        var longest = 0L
        for (pause in pauses) {
            longest = maxOf(longest, pause.activeMs - previous)
            previous = pause.activeMs
        }
        return maxOf(longest, durationMs - previous)
    }
}

/** 一段计时记录。自然结束 completed=true；用户跳过/中止 completed=false。 */
data class FocusSession(
    val id: Long = 0L,
    val taskId: Long? = null,
    val taskTitle: String? = null,
    val phase: Phase,
    val startedAt: Long,
    val endedAt: Long,
    /** 实际专注毫秒数（暂停时间不计）。 */
    val durationMs: Long,
    /** 计划时长。手动补记的专注记录没有计划时长，约定为 0。 */
    val plannedMs: Long,
    val completed: Boolean,
    val trace: SessionTrace = SessionTrace(),
) {
    /**
     * 是否为「手动添加」的专注记录。
     *
     * 手动记录固定为 FOCUS + completed=true，并用 `plannedMs == 0` 作为标记
     * （计时产生的会话 plannedMs 恒大于 0）。这样无需修改数据库结构，
     * 旧版本也能照常读取、统计、导出与导入这些记录。
     */
    val isManual: Boolean
        get() = phase == Phase.FOCUS && plannedMs <= 0L
}

/** 单日统计。 */
data class DayStat(
    val date: LocalDate,
    val focusMinutes: Int,
    val pomodoros: Int,
)

/** 24 小时专注分布中的一格。 */
data class HourStat(
    val hour: Int,
    val focusMinutes: Int,
)

/**
 * 统计汇总，供统计页一次性消费。
 * 说明：番茄数只统计「自然完成的专注会话」，专注分钟数统计所有专注会话的实际时长；
 * 连续天数按「当天至少完成 1 个番茄」计算。
 */
data class StatsSummary(
    val todayPomodoros: Int = 0,
    val todayFocusMinutes: Int = 0,
    val todayCompletedTasks: Int = 0,
    val weekFocusMinutes: Int = 0,
    val weekPomodoros: Int = 0,
    val totalPomodoros: Int = 0,
    val totalFocusMinutes: Int = 0,
    val currentStreakDays: Int = 0,
    val bestStreakDays: Int = 0,
    val averageDailyMinutes: Int = 0,
    val activeDays: Int = 0,
    /** 最近 7 天，按日期升序（第 1 个是 6 天前，最后一个今天）。 */
    val last7Days: List<DayStat> = emptyList(),
    /** 最近 30 天，按日期升序，最后一个是今天。 */
    val last30Days: List<DayStat> = emptyList(),
    /** 今天 24 小时的专注分钟分布，长度固定 24。 */
    val hourlyFocusMinutes: List<HourStat> = emptyList(),
)

/** 把毫秒格式化成 mm:ss（向上取整，1ms 也显示 00:01）。 */
fun formatClock(totalMs: Long): String {
    val totalSeconds = (totalMs.coerceAtLeast(0L) + 999L) / 1000L
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return "%02d:%02d".format(minutes, seconds)
}
