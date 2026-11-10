package com.focus.tomato.data

import com.focus.tomato.domain.model.DayStat
import com.focus.tomato.domain.model.FocusSession
import com.focus.tomato.domain.model.Phase
import com.focus.tomato.domain.model.StatsSummary
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [StatsCalculator] 的纯 JVM 单元测试（不依赖 Robolectric / 数据库）。
 *
 * 所有用例都显式传入固定 `now` 与固定时区 [ZONE]，不读取 `ZoneId.systemDefault()`，
 * 因此测试结果与运行机器所在时区、当前真实时间无关。
 */
class StatsCalculatorTest {

    @Test
    fun emptyData_returnsAllZeroAndCorrectWindows() {
        val stats = compute(now = "2026-03-10T12:00:00", sessions = emptyList())

        assertEquals(0, stats.todayPomodoros)
        assertEquals(0, stats.todayFocusMinutes)
        assertEquals(0, stats.todayCompletedTasks)
        assertEquals(0, stats.weekFocusMinutes)
        assertEquals(0, stats.weekPomodoros)
        assertEquals(0, stats.totalPomodoros)
        assertEquals(0, stats.totalFocusMinutes)
        assertEquals(0, stats.currentStreakDays)
        assertEquals(0, stats.bestStreakDays)
        assertEquals(0, stats.averageDailyMinutes)
        assertEquals(0, stats.activeDays)

        // 近 7 天：长度 7，升序，最后一个是今天
        assertEquals(StatsCalculator.RECENT_DAYS, stats.last7Days.size)
        assertEquals(LocalDate.of(2026, 3, 4), stats.last7Days.first().date)
        assertEquals(LocalDate.of(2026, 3, 10), stats.last7Days.last().date)
        assertTrue(stats.last7Days.zipWithNext().all { (a, b) -> a.date.plusDays(1) == b.date })
        assertTrue(stats.last7Days.all { it.focusMinutes == 0 && it.pomodoros == 0 })

        // 近 30 天：长度 30，升序，最后一个是今天
        assertEquals(StatsCalculator.EXTENDED_DAYS, stats.last30Days.size)
        assertEquals(LocalDate.of(2026, 2, 9), stats.last30Days.first().date)
        assertEquals(LocalDate.of(2026, 3, 10), stats.last30Days.last().date)
        assertTrue(stats.last30Days.all { it.focusMinutes == 0 && it.pomodoros == 0 })

        // 小时分布固定 24 项，空数据全 0
        assertEquals(StatsCalculator.HOURS_PER_DAY, stats.hourlyFocusMinutes.size)
        assertTrue(stats.hourlyFocusMinutes.all { it.focusMinutes == 0 })
    }

    @Test
    fun todayAndHistory_countsOnlyCompletedFocusSessions() {
        val sessions = listOf(
            focusSession("2026-03-10T09:00:00", 25),
            focusSession("2026-03-10T10:00:00", 15),
            focusSession("2026-03-10T11:00:00", 30, completed = false), // 用户中止，不计
            focusSession("2026-03-10T12:00:00", 30, phase = Phase.SHORT_BREAK), // 休息不计
            focusSession("2026-03-09T09:00:00", 25),
        )
        val stats = compute("2026-03-10T20:00:00", sessions, completedTasksToday = 3)

        assertEquals(2, stats.todayPomodoros)
        assertEquals(40, stats.todayFocusMinutes)
        assertEquals(3, stats.todayCompletedTasks)

        assertEquals(3, stats.weekPomodoros)
        assertEquals(65, stats.weekFocusMinutes)
        assertEquals(3, stats.totalPomodoros)
        assertEquals(65, stats.totalFocusMinutes)

        assertEquals(2, stats.activeDays)
        assertEquals(32, stats.averageDailyMinutes) // 65 / 2 向下取整
        assertEquals(2, stats.currentStreakDays)
        assertEquals(2, stats.bestStreakDays)

        assertDayStat(stats.last7Days, "2026-03-10", focusMinutes = 40, pomodoros = 2)
        assertDayStat(stats.last7Days, "2026-03-09", focusMinutes = 25, pomodoros = 1)
    }

    @Test
    fun crossDayBoundary_2359SessionBelongsToPreviousDay() {
        val stats = compute(
            now = "2026-03-10T00:01:00",
            sessions = listOf(focusSession("2026-03-09T23:59:00", 25)),
        )

        // 23:59 的会话属于 3 月 9 日，不属于今天
        assertEquals(0, stats.todayPomodoros)
        assertEquals(0, stats.todayFocusMinutes)
        assertEquals(1, stats.totalPomodoros)
        // 今天还没开始专注（不算断签），连续天数从昨天延续
        assertEquals(1, stats.currentStreakDays)
        assertDayStat(stats.last7Days, "2026-03-09", focusMinutes = 25, pomodoros = 1)
    }

    @Test
    fun crossDayBoundary_0001SessionBelongsToNewDay() {
        val stats = compute(
            now = "2026-03-10T00:01:00",
            sessions = listOf(focusSession("2026-03-10T00:01:00", 25)),
        )

        assertEquals(1, stats.todayPomodoros)
        assertEquals(25, stats.todayFocusMinutes)
        assertEquals(1, stats.currentStreakDays)
        assertDayStat(stats.last7Days, "2026-03-10", focusMinutes = 25, pomodoros = 1)
    }

    @Test
    fun last7DaysWindow_startsAtSixDaysAgo() {
        val sessions = listOf(
            focusSession("2026-03-04T23:59:00", 25), // 6 天前：窗口内第一天
            focusSession("2026-03-03T23:59:00", 25), // 7 天前：窗口外
        )
        val stats = compute("2026-03-10T12:00:00", sessions)

        assertEquals(StatsCalculator.RECENT_DAYS, stats.last7Days.size)
        assertEquals(LocalDate.of(2026, 3, 4), stats.last7Days.first().date)
        assertDayStat(stats.last7Days, "2026-03-04", focusMinutes = 25, pomodoros = 1)
        assertEquals(1, stats.weekPomodoros)
        assertEquals(25, stats.weekFocusMinutes)

        // 窗口外的历史记录仍计入总计
        assertEquals(2, stats.totalPomodoros)
        assertEquals(50, stats.totalFocusMinutes)
        assertEquals(2, stats.activeDays)
    }

    @Test
    fun last30DaysWindow_startsAtTwentyNineDaysAgo() {
        val sessions = listOf(
            focusSession("2026-02-09T10:00:00", 25), // 29 天前：窗口内
            focusSession("2026-02-08T10:00:00", 25), // 30 天前：窗口外
        )
        val stats = compute("2026-03-10T12:00:00", sessions)

        assertEquals(StatsCalculator.EXTENDED_DAYS, stats.last30Days.size)
        assertEquals(LocalDate.of(2026, 2, 9), stats.last30Days.first().date)
        assertEquals(LocalDate.of(2026, 3, 10), stats.last30Days.last().date)
        assertDayStat(stats.last30Days, "2026-02-09", focusMinutes = 25, pomodoros = 1)
        assertEquals(1, stats.last30Days.sumOf { it.pomodoros })

        // 两条都不在近 7 天窗口内，但都计入总计
        assertEquals(0, stats.weekPomodoros)
        assertEquals(2, stats.totalPomodoros)
    }

    @Test
    fun currentStreak_countsTodayBackwards() {
        val sessions = listOf(
            focusSession("2026-03-10T09:00:00", 25),
            focusSession("2026-03-09T09:00:00", 25),
            focusSession("2026-03-08T09:00:00", 25),
        )
        assertEquals(3, compute("2026-03-10T12:00:00", sessions).currentStreakDays)
    }

    @Test
    fun currentStreak_continuesFromYesterdayWhenTodayNotStarted() {
        val sessions = listOf(
            focusSession("2026-03-09T09:00:00", 25),
            focusSession("2026-03-08T09:00:00", 25),
        )
        val stats = compute("2026-03-10T08:00:00", sessions)

        assertEquals(0, stats.todayPomodoros)
        assertEquals(2, stats.currentStreakDays)
    }

    @Test
    fun currentStreak_resetsWhenYesterdayMissed() {
        val sessions = listOf(
            focusSession("2026-03-10T09:00:00", 25),
            focusSession("2026-03-08T09:00:00", 25), // 昨天（3-9）断签
        )
        val stats = compute("2026-03-10T12:00:00", sessions)

        assertEquals(1, stats.currentStreakDays)
        assertEquals(1, stats.bestStreakDays)
    }

    @Test
    fun currentStreak_zeroWhenNeitherTodayNorYesterdayHasPomodoro() {
        val stats = compute(
            now = "2026-03-10T12:00:00",
            sessions = listOf(focusSession("2026-03-07T09:00:00", 25)),
        )

        assertEquals(0, stats.currentStreakDays)
        assertEquals(1, stats.bestStreakDays)
    }

    @Test
    fun bestStreak_isLongestHistoricalRun() {
        val sessions = listOf(
            // 2 月连续 4 天
            focusSession("2026-02-01T09:00:00", 25),
            focusSession("2026-02-02T09:00:00", 25),
            focusSession("2026-02-03T09:00:00", 25),
            focusSession("2026-02-04T09:00:00", 25),
            // 最近连续 2 天
            focusSession("2026-03-09T09:00:00", 25),
            focusSession("2026-03-10T09:00:00", 25),
        )
        val stats = compute("2026-03-10T12:00:00", sessions)

        assertEquals(4, stats.bestStreakDays)
        assertEquals(2, stats.currentStreakDays)
    }

    @Test
    fun hourlyFocusMinutes_usesLocalHourOfTodayOnly() {
        val sessions = listOf(
            focusSession("2026-03-10T09:10:00", 20),
            focusSession("2026-03-10T09:40:00", 10), // 同一小时，累加
            focusSession("2026-03-10T14:00:00", 50),
            focusSession("2026-03-09T09:00:00", 25), // 昨天，不计入小时分布
        )
        val stats = compute("2026-03-10T23:00:00", sessions)

        assertEquals(StatsCalculator.HOURS_PER_DAY, stats.hourlyFocusMinutes.size)
        assertEquals(9, stats.hourlyFocusMinutes[9].hour)
        assertEquals(30, stats.hourlyFocusMinutes[9].focusMinutes)
        assertEquals(50, stats.hourlyFocusMinutes[14].focusMinutes)
        assertEquals(0, stats.hourlyFocusMinutes[10].focusMinutes)
        // 小时分布与今日总分钟数一致
        assertEquals(80, stats.todayFocusMinutes)
        assertEquals(stats.todayFocusMinutes, stats.hourlyFocusMinutes.sumOf { it.focusMinutes })
    }

    @Test
    fun averageDailyMinutes_dividesByActiveDaysAndHandlesZero() {
        val sessions = listOf(
            focusSession("2026-03-10T09:00:00", 10),
            focusSession("2026-03-09T09:00:00", 10),
            focusSession("2026-03-08T09:00:00", 10),
        )
        val stats = compute("2026-03-10T12:00:00", sessions)

        assertEquals(3, stats.activeDays)
        assertEquals(30, stats.totalFocusMinutes)
        assertEquals(10, stats.averageDailyMinutes)

        // 没有任何专注记录时安全返回 0（除零保护）
        assertEquals(0, compute("2026-03-10T12:00:00", emptyList()).averageDailyMinutes)
    }

    @Test
    fun incompleteSessionsAreIgnored() {
        val sessions = listOf(
            focusSession("2026-03-10T09:00:00", 25, completed = false),
            focusSession("2026-03-09T09:00:00", 25, completed = false),
        )
        val stats = compute("2026-03-10T12:00:00", sessions)

        assertEquals(0, stats.todayPomodoros)
        assertEquals(0, stats.todayFocusMinutes)
        assertEquals(0, stats.totalPomodoros)
        assertEquals(0, stats.totalFocusMinutes)
        assertEquals(0, stats.activeDays)
        assertEquals(0, stats.bestStreakDays)
        assertTrue(stats.last30Days.all { it.pomodoros == 0 && it.focusMinutes == 0 })
    }

    @Test
    fun breakSessionsAreIgnored() {
        val sessions = listOf(
            focusSession("2026-03-10T09:00:00", 5, phase = Phase.SHORT_BREAK),
            focusSession("2026-03-10T10:00:00", 15, phase = Phase.LONG_BREAK),
        )
        val stats = compute("2026-03-10T12:00:00", sessions)

        assertEquals(0, stats.todayPomodoros)
        assertEquals(0, stats.weekFocusMinutes)
        assertEquals(0, stats.totalFocusMinutes)
        assertEquals(0, stats.hourlyFocusMinutes.sumOf { it.focusMinutes })
        assertEquals(0, stats.currentStreakDays)
    }

    @Test
    fun dayWindow_usesLocalMidnight() {
        val window = StatsCalculator.dayWindow(millis("2026-03-10T00:01:00"), ZONE)
        assertEquals(millis("2026-03-10T00:00:00"), window.startInclusive)
        assertEquals(millis("2026-03-11T00:00:00"), window.endExclusive)
    }

    // ---- helpers ----

    private fun millis(localDateTime: String): Long =
        LocalDateTime.parse(localDateTime).atZone(ZONE).toInstant().toEpochMilli()

    private fun compute(
        now: String,
        sessions: List<FocusSession>,
        completedTasksToday: Int = 0,
    ): StatsSummary = StatsCalculator.compute(
        now = millis(now),
        zone = ZONE,
        sessions = sessions,
        completedTasksToday = completedTasksToday,
    )

    private fun focusSession(
        startedAt: String,
        durationMinutes: Int,
        phase: Phase = Phase.FOCUS,
        completed: Boolean = true,
    ): FocusSession {
        val start = millis(startedAt)
        val durationMs = durationMinutes * 60_000L
        return FocusSession(
            taskId = null,
            taskTitle = "任务",
            phase = phase,
            startedAt = start,
            endedAt = start + durationMs,
            durationMs = durationMs,
            plannedMs = 25 * 60_000L,
            completed = completed,
        )
    }

    private fun assertDayStat(
        stats: List<DayStat>,
        date: String,
        focusMinutes: Int,
        pomodoros: Int,
    ) {
        val expectedDate = LocalDate.parse(date)
        val day = stats.firstOrNull { it.date == expectedDate }
            ?: throw AssertionError("DayStat 中缺少 $date")
        assertEquals("$date 的 focusMinutes", focusMinutes, day.focusMinutes)
        assertEquals("$date 的 pomodoros", pomodoros, day.pomodoros)
    }

    private companion object {
        /** 固定时区：避免测试机器时区不同导致"今天"漂移。 */
        val ZONE: ZoneId = ZoneId.of("Asia/Shanghai")
    }
}