package com.focus.tomato.domain

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 总专注时长展示换算的 JVM 单测：
 * 覆盖 0、不足 1 小时、整小时、小时+分钟、极大值与负数等边界。
 */
class FocusDurationFormatTest {

    @Test
    fun zeroMinutes_splitsToZeroHoursAndZeroMinutes() {
        val result = FocusDurationFormat.split(0)
        assertEquals(FocusDurationBreakdown(hours = 0, minutes = 0), result)
    }

    @Test
    fun belowOneHour_keepsZeroHours() {
        assertEquals(FocusDurationBreakdown(hours = 0, minutes = 1), FocusDurationFormat.split(1))
        assertEquals(FocusDurationBreakdown(hours = 0, minutes = 59), FocusDurationFormat.split(59))
    }

    @Test
    fun exactHours_haveZeroMinuteRemainder() {
        assertEquals(FocusDurationBreakdown(hours = 1, minutes = 0), FocusDurationFormat.split(60))
        assertEquals(FocusDurationBreakdown(hours = 2, minutes = 0), FocusDurationFormat.split(120))
        assertEquals(FocusDurationBreakdown(hours = 24, minutes = 0), FocusDurationFormat.split(1440))
    }

    @Test
    fun hoursAndMinutes_areCombined() {
        assertEquals(FocusDurationBreakdown(hours = 1, minutes = 1), FocusDurationFormat.split(61))
        assertEquals(FocusDurationBreakdown(hours = 2, minutes = 9), FocusDurationFormat.split(129))
        assertEquals(FocusDurationBreakdown(hours = 99, minutes = 59), FocusDurationFormat.split(5999))
    }

    @Test
    fun oneMinuteShortOfNextHour_staysInPreviousHourBucket() {
        assertEquals(FocusDurationBreakdown(hours = 1, minutes = 59), FocusDurationFormat.split(119))
        assertEquals(FocusDurationBreakdown(hours = 2, minutes = 0), FocusDurationFormat.split(120))
    }

    @Test
    fun largeValue_doesNotOverflow() {
        val result = FocusDurationFormat.split(Int.MAX_VALUE)
        assertEquals(Int.MAX_VALUE / 60, result.hours)
        assertEquals(Int.MAX_VALUE % 60, result.minutes)
        assertEquals(Int.MAX_VALUE, result.totalMinutes)
    }

    @Test
    fun negativeMinutes_areTreatedAsZero() {
        assertEquals(FocusDurationBreakdown(hours = 0, minutes = 0), FocusDurationFormat.split(-1))
        assertEquals(FocusDurationBreakdown(hours = 0, minutes = 0), FocusDurationFormat.split(-600))
        assertEquals(FocusDurationBreakdown(hours = 0, minutes = 0), FocusDurationFormat.split(Int.MIN_VALUE))
    }

    @Test
    fun totalMinutes_reconstructsEverySplitResult() {
        val samples = listOf(0, 1, 7, 59, 60, 61, 129, 599, 600, 601, 1439, 1440, 5999, 100_000)
        for (minutes in samples) {
            val breakdown = FocusDurationFormat.split(minutes)
            assertEquals(minutes, breakdown.totalMinutes)
            assertEquals(true, breakdown.hours >= 0)
            assertEquals(true, breakdown.minutes in 0..59)
        }
    }
}
