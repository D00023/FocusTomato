package com.focus.tomato.domain

import com.focus.tomato.domain.model.FocusSession
import com.focus.tomato.domain.model.Phase
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 手动补记规则单测：时长/开始时间边界、未来时间校验、时区换算、默认开始时间与 isManual 标记。
 */
class ManualFocusRulesTest {

    private val zone: ZoneId = ZoneId.of("Asia/Shanghai")
    private val today: LocalDate = LocalDate.of(2026, 12, 23)
    private val yesterday: LocalDate = LocalDate.of(2026, 12, 22)

    /** 2026-12-23 21:30:00（Asia/Shanghai）。 */
    private val now: Long = epoch(today, 21, 30)

    private fun epoch(date: LocalDate, hour: Int, minute: Int, sec: Int = 0): Long =
        date.atTime(hour, minute, sec).atZone(zone).toInstant().toEpochMilli()

    private fun validHours(minutes: Int): ManualFocusValidation.Valid =
        ManualFocusRules.validate(
            nowMs = now,
            zone = zone,
            date = today,
            startMinuteOfDay = 20 * 60,
            durationMinutes = minutes,
        ) as ManualFocusValidation.Valid

    private fun ManualFocusValidation.Valid.hours(): Double = durationMs / 3_600_000.0

    private fun invalidReason(result: ManualFocusValidation): ManualFocusError? =
        (result as? ManualFocusValidation.Invalid)?.reason

    @Test
    fun validTodayPastRecord_convertsLocalWallClockToEpoch() {
        val result = ManualFocusRules.validate(
            nowMs = now,
            zone = zone,
            date = today,
            startMinuteOfDay = 20 * 60,
            durationMinutes = 60,
        )
        val valid = result as ManualFocusValidation.Valid
        assertEquals(epoch(today, 20, 0), valid.startedAt)
        assertEquals(epoch(today, 21, 0), valid.endedAt)
        assertEquals(60 * 60_000L, valid.durationMs)
    }

    @Test
    fun validYesterdayEveningRecord_endCrossesMidnightIntoToday() {
        val result = ManualFocusRules.validate(
            nowMs = now,
            zone = zone,
            date = yesterday,
            startMinuteOfDay = 23 * 60 + 30,
            durationMinutes = 90,
        )
        val valid = result as ManualFocusValidation.Valid
        assertEquals(epoch(yesterday, 23, 30), valid.startedAt)
        assertEquals(epoch(today, 1, 0), valid.endedAt)
        assertEquals(90 * 60_000L, valid.durationMs)
    }

    @Test
    fun durationLowerBoundary_oneMinuteIsValid() {
        val result = ManualFocusRules.validate(
            nowMs = now,
            zone = zone,
            date = today,
            startMinuteOfDay = 21 * 60 + 29,
            durationMinutes = 1,
        )
        val valid = result as ManualFocusValidation.Valid
        assertEquals(60_000L, valid.durationMs)
        assertEquals(epoch(today, 21, 30), valid.endedAt)
    }

    @Test
    fun durationUpperBoundary_sixHundredMinutesIsValid() {
        val result = ManualFocusRules.validate(
            nowMs = now,
            zone = zone,
            date = yesterday,
            startMinuteOfDay = 8 * 60,
            durationMinutes = ManualFocusRules.MAX_MINUTES,
        )
        val valid = result as ManualFocusValidation.Valid
        assertEquals(600 * 60_000L, valid.durationMs)
        assertEquals(epoch(yesterday, 18, 0), valid.endedAt)
    }

    @Test
    fun durationZeroOrNegative_isRejected() {
        assertEquals(
            ManualFocusError.DURATION_OUT_OF_RANGE,
            invalidReason(ManualFocusRules.validate(now, zone, today, 20 * 60, 0)),
        )
        assertEquals(
            ManualFocusError.DURATION_OUT_OF_RANGE,
            invalidReason(ManualFocusRules.validate(now, zone, today, 20 * 60, -5)),
        )
    }

    @Test
    fun durationAboveMaximum_isRejected() {
        assertEquals(
            ManualFocusError.DURATION_OUT_OF_RANGE,
            invalidReason(ManualFocusRules.validate(now, zone, yesterday, 0, 601)),
        )
    }

    @Test
    fun startMinuteOutOfRange_isRejected() {
        assertEquals(
            ManualFocusError.START_OUT_OF_RANGE,
            invalidReason(ManualFocusRules.validate(now, zone, today, -1, 25)),
        )
        assertEquals(
            ManualFocusError.START_OUT_OF_RANGE,
            invalidReason(ManualFocusRules.validate(now, zone, today, 1440, 25)),
        )
    }

    @Test
    fun startMinuteLastOfDay_isAcceptedForYesterday() {
        val result = ManualFocusRules.validate(
            nowMs = now,
            zone = zone,
            date = yesterday,
            startMinuteOfDay = 1439,
            durationMinutes = 1,
        )
        val valid = result as ManualFocusValidation.Valid
        assertEquals(epoch(yesterday, 23, 59), valid.startedAt)
        assertEquals(epoch(today, 0, 0), valid.endedAt)
    }

    @Test
    fun futureDate_isRejectedEvenIfDurationWouldFit() {
        val tomorrow = today.plusDays(1)
        assertEquals(
            ManualFocusError.DATE_IN_FUTURE,
            invalidReason(ManualFocusRules.validate(now, zone, tomorrow, 0, 25)),
        )
    }

    @Test
    fun recordEndingInFuture_isRejected() {
        // 21:00 + 45 分钟 = 21:45，晚于现在 21:30（容差 1 分钟）。
        assertEquals(
            ManualFocusError.END_IN_FUTURE,
            invalidReason(ManualFocusRules.validate(now, zone, today, 21 * 60, 45)),
        )
    }

    @Test
    fun endWithinOneMinuteTolerance_isAccepted_boundaryExact() {
        // 20:30 + 61 分钟 = 21:31 = now + 60 秒，正好等于容差上限。
        val atTolerance = ManualFocusRules.validate(now, zone, today, 20 * 60 + 30, 61)
        assertTrue(atTolerance is ManualFocusValidation.Valid)
        assertEquals(epoch(today, 21, 31), (atTolerance as ManualFocusValidation.Valid).endedAt)
        // 再多一分钟就越过容差。
        assertEquals(
            ManualFocusError.END_IN_FUTURE,
            invalidReason(ManualFocusRules.validate(now, zone, today, 20 * 60 + 30, 62)),
        )
    }

    @Test
    fun startEqualToNow_isAcceptedOnlyForShortTolerance() {
        // 现在正好是 21:30:00，从 21:30 开始 1 分钟的记录允许保存（结束于 21:31，在容差内）。
        assertTrue(ManualFocusRules.validate(now, zone, today, 21 * 60 + 30, 1) is ManualFocusValidation.Valid)
        // 但现在已过 21:30:00 之后（同一 now），从 21:31 开始就不允许。
        assertEquals(
            ManualFocusError.END_IN_FUTURE,
            invalidReason(ManualFocusRules.validate(now, zone, today, 21 * 60 + 31, 1)),
        )
    }

    @Test
    fun buildManualSession_producesCompletedFocusWithPlanningMarkerZero() {
        val input = ManualFocusInput(
            date = today,
            startMinuteOfDay = 20 * 60,
            durationMinutes = 45,
            taskId = 7L,
            taskTitle = " 写周报 ",
        )
        val session = ManualFocusRules.buildManualSession(now, zone, input)
        requireNotNull(session)
        assertEquals(Phase.FOCUS, session.phase)
        assertTrue(session.completed)
        assertEquals(0L, session.plannedMs)
        assertTrue(session.isManual)
        assertEquals(45 * 60_000L, session.durationMs)
        assertEquals(epoch(today, 20, 0), session.startedAt)
        assertEquals(epoch(today, 20, 45), session.endedAt)
        assertEquals(7L, session.taskId)
        assertEquals("写周报", session.taskTitle)
        assertEquals(0L, session.id)
    }

    @Test
    fun buildManualSession_blankTitleBecomesNull_andNoTaskStaysNull() {
        val input = ManualFocusInput(
            date = yesterday,
            startMinuteOfDay = 9 * 60,
            durationMinutes = 25,
            taskId = null,
            taskTitle = "   ",
        )
        val session = requireNotNull(ManualFocusRules.buildManualSession(now, zone, input))
        assertNull(session.taskId)
        assertNull(session.taskTitle)
    }

    @Test
    fun buildManualSession_invalidInputReturnsNull() {
        val tooLong = ManualFocusInput(today, 20 * 60, 601)
        assertNull(ManualFocusRules.buildManualSession(now, zone, tooLong))
        val inFuture = ManualFocusInput(today, 21 * 60, 45)
        assertNull(ManualFocusRules.buildManualSession(now, zone, inFuture))
        val futureDate = ManualFocusInput(today.plusDays(1), 9 * 60, 25)
        assertNull(ManualFocusRules.buildManualSession(now, zone, futureDate))
    }

    @Test
    fun defaultStart_sameDay_whenNowMinusDurationDoesNotCrossMidnight() {
        val (date, minute) = ManualFocusRules.defaultStart(now, zone, 25)
        assertEquals(today, date)
        assertEquals(21 * 60 + 5, minute)
        // 默认值必须能通过校验。
        assertTrue(ManualFocusRules.validate(now, zone, date, minute, 25) is ManualFocusValidation.Valid)
    }

    @Test
    fun defaultStart_fallsBackToYesterday_whenNowMinusDurationCrossesMidnight() {
        val justAfterMidnight = epoch(today, 0, 10)
        val (date, minute) = ManualFocusRules.defaultStart(justAfterMidnight, zone, 25)
        assertEquals(yesterday, date)
        assertEquals(23 * 60 + 45, minute)
        assertTrue(
            ManualFocusRules.validate(justAfterMidnight, zone, date, minute, 25) is ManualFocusValidation.Valid,
        )
    }

    @Test
    fun defaultStart_appliesToEveryDurationAndNeverProducesInvalidDefault() {
        val instants = listOf(epoch(today, 0, 0), epoch(today, 0, 0, 30), now, epoch(today, 23, 59, 59))
        val durations = listOf(0, 1, 25, 60, 90, 600, 9999)
        for (instant in instants) {
            for (duration in durations) {
                val effective = duration.coerceIn(ManualFocusRules.MIN_MINUTES, ManualFocusRules.MAX_MINUTES)
                val (date, minute) = ManualFocusRules.defaultStart(instant, zone, duration)
                assertTrue(date == today || date == yesterday)
                assertTrue(minute in 0 until ManualFocusRules.MINUTES_PER_DAY)
                val validation = ManualFocusRules.validate(instant, zone, date, minute, effective)
                assertTrue(
                    "instant=$instant duration=$duration date=$date minute=$minute → $validation",
                    validation is ManualFocusValidation.Valid,
                )
            }
        }
    }

    @Test
    fun isManualFlag_onlyTrueForFocusWithZeroPlannedMs() {
        val manual = FocusSession(
            phase = Phase.FOCUS,
            startedAt = 1L,
            endedAt = 2L,
            durationMs = 1L,
            plannedMs = 0L,
            completed = true,
        )
        assertTrue(manual.isManual)

        val timed = manual.copy(plannedMs = 25 * 60_000L)
        assertFalse(timed.isManual)

        val breakWithZeroPlanned = manual.copy(phase = Phase.SHORT_BREAK)
        assertFalse(breakWithZeroPlanned.isManual)

        val negativePlanned = manual.copy(plannedMs = -1L)
        assertTrue(negativePlanned.isManual)
    }

    @Test
    fun validHours_helperSanity() {
        // 额外确认带小数的时长换算（辅助函数仅供本测试文件使用）。
        assertEquals(1.0, validHours(60).hours(), 0.0)
    }
}
