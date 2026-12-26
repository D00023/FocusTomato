package com.focus.tomato.data

import com.focus.tomato.domain.model.DayStat
import com.focus.tomato.domain.model.FocusSession
import com.focus.tomato.domain.model.HourStat
import com.focus.tomato.domain.model.Phase
import com.focus.tomato.domain.model.StatsSummary
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * 一个"本地自然日"的时间区间（epoch millis，左闭右开）。
 * 用 [StatsCalculator.dayWindow] 计算，供 SQL 按天过滤（如今日完成任务数）。
 */
data class DayWindow(
    val startInclusive: Long,
    val endExclusive: Long,
)

/**
 * 统计数据计算器：纯函数、不依赖 Android，可直接 JVM 单元测试。
 *
 * ## 统计口径（与 UI / 产品约定一致）
 * 1. 只有 `phase == FOCUS` 且 `completed == true` 的会话参与统计；休息阶段、用户跳过/中止的会话一律忽略。
 * 2. 番茄数 = 符合条件的会话条数；专注分钟数 = 符合条件的会话 `durationMs` 求和后整除以 60_000（向下取整分钟）。
 * 3. 日期归属：用会话 `startedAt` 换算到 [compute] 传入的时区得到 [LocalDate]；"今天" = `now` 在该时区的日期。
 *    跨天暂停、次日继续做完的番茄仍归属开始的当天（界面会显示跨天起止时间与真实专注时长）。
 * 4. `last7Days` / `last30Days`：含今天在内、按日期升序，最后一项是今天；没有记录的日期补 0。
 * 5. `weekFocusMinutes` / `weekPomodoros` = `last7Days` 求和。
 * 6. `currentStreakDays`：从今天往前连续有番茄的天数；今天还没有番茄时从昨天起算
 *    （当天尚未开始不算断签）。`bestStreakDays`：全部历史中最长的连续天数。
 * 7. `averageDailyMinutes` = `totalFocusMinutes / activeDays`（整数除法）；`activeDays` = 有专注记录的本地日期数，
 *    为 0 时安全返回 0。
 * 8. `hourlyFocusMinutes`：固定 24 项，只统计今天的会话；按 `startedAt` 的本地小时累加毫秒后整除以 60_000。
 * 9. `todayCompletedTasks` 由调用方（[SessionRepositoryImpl]）查库后传入，本计算器只负责透传并做非负保护。
 *
 * 时间换算一律显式使用传入的 [ZoneId]，不隐式依赖 JVM 默认时区，保证测试与线上行为一致。
 */
object StatsCalculator {

    /** 近 7 天窗口长度。 */
    const val RECENT_DAYS = 7

    /** 近 30 天窗口长度。 */
    const val EXTENDED_DAYS = 30

    /** 小时分布固定 24 项。 */
    const val HOURS_PER_DAY = 24

    private const val MS_PER_MINUTE = 60_000L

    /**
     * 计算一份完整统计快照。
     *
     * @param now 计算基准的墙钟时间（epoch millis），"今天"由它决定。
     * @param zone 本地时区，日期归属与小时归属都基于它。
     * @param sessions 全量会话（可含休息/未完成记录，内部会过滤）。
     * @param completedTasksToday 今天完成的任务数，由数据库侧统计后传入。
     */
    fun compute(
        now: Long,
        zone: ZoneId,
        sessions: List<FocusSession>,
        completedTasksToday: Int,
    ): StatsSummary = aggregate(now, zone, completedTasksToday) { add ->
        for (session in sessions) {
            if (session.phase == Phase.FOCUS && session.completed) add(session.startedAt, session.durationMs)
        }
    }

    private class DayTotals(var count: Int = 0, var millis: Long = 0)

    /** 流式读取起点和时长，内存随活跃天数增长，无需构造全历史会话对象。 */
    internal fun aggregate(
        now: Long,
        zone: ZoneId,
        completedTasksToday: Int,
        read: (add: (Long, Long) -> Unit) -> Unit,
    ): StatsSummary {
        val today = localDate(now, zone)
        val days = HashMap<LocalDate, DayTotals>()
        val hours = LongArray(HOURS_PER_DAY)
        var count = 0
        var total = 0L
        read { start, duration ->
            val time = Instant.ofEpochMilli(start).atZone(zone)
            val date = time.toLocalDate()
            val day = days.getOrPut(date) { DayTotals() }
            val millis = duration.coerceAtLeast(0)
            day.count++
            day.millis += millis
            count++
            total += millis
            if (date == today) hours[time.hour] += millis
        }
        val last30Days = List(EXTENDED_DAYS) { index ->
            val date = today.minusDays((EXTENDED_DAYS - 1 - index).toLong())
            val day = days[date] ?: DayTotals()
            DayStat(date, (day.millis / MS_PER_MINUTE).toInt(), day.count)
        }
        val last7Days = last30Days.takeLast(RECENT_DAYS)
        val totalFocusMinutes = (total / MS_PER_MINUTE).toInt()
        val activeDays = days.size

        return StatsSummary(
            todayPomodoros = last30Days.last().pomodoros,
            todayFocusMinutes = last30Days.last().focusMinutes,
            todayCompletedTasks = completedTasksToday.coerceAtLeast(0),
            weekFocusMinutes = last7Days.sumOf { it.focusMinutes },
            weekPomodoros = last7Days.sumOf { it.pomodoros },
            totalPomodoros = count,
            totalFocusMinutes = totalFocusMinutes,
            currentStreakDays = currentStreakDays(today, days.keys),
            bestStreakDays = bestStreakDays(days.keys),
            averageDailyMinutes = if (activeDays == 0) 0 else totalFocusMinutes / activeDays,
            activeDays = activeDays,
            last7Days = last7Days,
            last30Days = last30Days,
            hourlyFocusMinutes = hours.mapIndexed { hour, ms -> HourStat(hour, (ms / MS_PER_MINUTE).toInt()) },
        )
    }

    /** epoch millis → 指定时区的本地日期。 */
    fun localDate(epochMillis: Long, zone: ZoneId): LocalDate =
        Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate()

    /**
     * 计算 [now] 所在本地自然日的毫秒区间（左闭右开）。
     *
     * 用 [LocalDate.atStartOfDay] 而不是"当天 0 点 + 86400000"，以正确处理夏令时切换日。
     */
    fun dayWindow(now: Long, zone: ZoneId): DayWindow {
        val date = localDate(now, zone)
        return DayWindow(
            startInclusive = date.atStartOfDay(zone).toInstant().toEpochMilli(),
            endExclusive = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(),
        )
    }

    private fun currentStreakDays(today: LocalDate, activeDates: Set<LocalDate>): Int {
        var cursor = if (today in activeDates) today else today.minusDays(1)
        var streak = 0
        while (cursor in activeDates) {
            streak++
            cursor = cursor.minusDays(1)
        }
        return streak
    }

    /** 历史最长连续天数：日期去重排序后求最长连续段。 */
    private fun bestStreakDays(activeDates: Collection<LocalDate>): Int {
        if (activeDates.isEmpty()) return 0
        var best = 0
        var run = 0
        var previous: LocalDate? = null
        for (date in activeDates.toSortedSet()) {
            run = if (previous != null && previous.plusDays(1) == date) run + 1 else 1
            if (run > best) best = run
            previous = date
        }
        return best
    }
}
