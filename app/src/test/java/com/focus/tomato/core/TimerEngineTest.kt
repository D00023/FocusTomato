package com.focus.tomato.core

import com.focus.tomato.domain.model.AppSettings
import com.focus.tomato.domain.model.Phase
import com.focus.tomato.domain.model.TimerStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [TimerEngine] 的纯 JVM 单元测试。
 *
 * 通过 [FakeClock] 注入可控单调时钟 / 墙钟，逐毫秒验证状态机行为，覆盖：
 * 初始状态、开始/暂停/继续、暂停时间不计入专注时长、自然完成、短/长休息切换、
 * autoStart 开关、skip / stop / resetPhase、任务绑定、设置变更不追溯（只影响下次）、
 * 快照保存与进程被杀后恢复（含恢复时已过期 → 补一次完成事件）、单调时钟归零回退墙钟。
 */
class TimerEngineTest {

    @Test
    fun learningSurvivesBothWaitsAndRestoreUntilStop() {
        val clock = FakeClock()
        val settings = AppSettings(autoStartBreaks = false, autoStartFocus = false)
        val engine = newEngine(clock, settings)
        assertFalse(engine.state.learning)
        runFocusToCompletion(engine, clock)
        assertTrue(engine.state.hasOffer)
        clock.advance(30_000)
        engine.tick()
        assertTrue(engine.state.isIdle && engine.state.learning)
        assertFalse(engine.state.hasOffer)
        engine.startOvertime()
        assertTrue(engine.state.phase.isBreak)
        val restored = newEngine(clock, settings)
        restored.restore(engine.snapshot(clock.wall, clock.mono), clock.mono, clock.wall)
        assertTrue(restored.state.learning)
        restored.start()
        clock.advance(shortMs)
        restored.tick()
        assertEquals(Phase.FOCUS, restored.state.phase)
        assertTrue(restored.state.isIdle && restored.state.learning)
        assertFalse(restored.tick().stateChanged)
        restored.stop()
        assertFalse(restored.state.learning)
    }

    @Test
    fun overtimeReusesOriginalSessionAndCountsFromDeadline() {
        val clock = FakeClock()
        val engine = newEngine(clock, AppSettings(proportionalBreak = true))
        val first = runFocusToCompletion(engine, clock)
        clock.advance(20_000L)
        engine.startOvertime()
        assertEquals("+00:20", engine.state.clockText)
        clock.advance(280_000L)
        val extra = engine.stop()!!
        assertEquals(first.trace.token, extra.trace.token)
        assertTrue(extra.extension)
        assertEquals(1_800_000L, extra.durationMs)
        assertEquals(360_000L, engine.state.remainingMs)
        assertEquals(1, engine.state.cycleIndex)
        assertFalse(engine.state.hasOffer)
    }

    @Test
    fun continuousRestoresAcrossMultipleBoundariesAndDiscardsRemainder() {
        val clock = FakeClock()
        val settings = AppSettings(continuousFocus = true, proportionalBreak = true)
        val original = newEngine(clock, settings)
        original.start()
        val saved = original.snapshot(clock.wall, clock.mono)
        clock.advance(68 * 60_000L)
        val engine = newEngine(clock, settings)
        val first = engine.restore(saved, clock.mono, clock.wall).completion!!
        val second = engine.tick().completion!!
        assertTrue(first.trace.token != second.trace.token)
        assertEquals(first.endedAtWallMs, second.startedAtWallMs)
        assertEquals("68:00", engine.state.clockText)
        assertEquals(2, engine.state.finishedBlocks)
        assertNull(engine.stop())
        assertEquals(600_000L, engine.state.remainingMs)
    }

    @Test
    fun earlyStopGetsNoCredit() {
        val clock = FakeClock()
        val engine = newEngine(clock, AppSettings(continuousFocus = true))
        engine.start()
        clock.advance(300_000L)
        assertNull(engine.stop())
        assertFalse(engine.state.learning)
    }

    @Test
    fun pausedRecoveryPreservesActualDurationAndWarningIsOnceOnly() {
        val clock = FakeClock()
        val settings = AppSettings(breakWarningSeconds = 30)
        val engine = newEngine(clock, settings)
        engine.start()
        clock.advance(60_000L)
        engine.pause()
        val saved = engine.snapshot(clock.wall, clock.mono)
        clock.advance(50_000L)
        val restored = newEngine(clock, settings)
        restored.restore(saved, clock.mono, clock.wall)
        restored.resume()
        clock.advance(focusMs - 60_000L)
        val event = restored.tick().completion!!
        assertEquals(50_000L, event.trace.pauses.single().durationMs)
        assertEquals(focusMs - 60_000L, event.trace.longestRun(focusMs))
        assertFalse(restored.takeBreakWarning())
        clock.advance(shortMs - 30_000L)
        restored.tick()
        assertTrue(restored.takeBreakWarning())
        assertFalse(restored.takeBreakWarning())
    }

    private val focusMs = AppSettings.DEFAULTS.focusDurationMs()
    private val shortMs = AppSettings.DEFAULTS.shortBreakDurationMs()
    private val longMs = AppSettings.DEFAULTS.longBreakDurationMs()

    /** 可控时钟：mono 模拟 elapsedRealtime（单调），wall 模拟 currentTimeMillis（墙钟）。 */
    private class FakeClock(
        var mono: Long = 1_000L,
        var wall: Long = 1_700_000_000_000L,
    ) {
        fun advance(ms: Long) {
            mono += ms
            wall += ms
        }
    }

    private fun newEngine(
        clock: FakeClock,
        settings: AppSettings = AppSettings.DEFAULTS,
    ): TimerEngine = TimerEngine(settings, { clock.mono }, { clock.wall })

    /** 从 IDLE 开始一个专注阶段，并把时钟推进到自然完成点。 */
    private fun runFocusToCompletion(engine: TimerEngine, clock: FakeClock): PhaseCompletion {
        engine.start()
        clock.advance(engine.state.remainingMs)
        val completion = engine.tick(clock.mono).completion
        assertNotNull("自然完成必须产生 PhaseCompletion", completion)
        return completion!!
    }

    // ------------------------------------------------------------------ 初始状态

    @Test
    fun initialState_isIdleFocusWithDefaultDuration() {
        val engine = newEngine(FakeClock())

        assertEquals(Phase.FOCUS, engine.state.phase)
        assertEquals(TimerStatus.IDLE, engine.state.status)
        assertEquals(focusMs, engine.state.remainingMs)
        assertEquals(focusMs, engine.state.phaseTotalMs)
        assertEquals(0, engine.state.cycleIndex)
        assertEquals(4, engine.state.cycleLength)
        assertEquals(0, engine.state.completedPomodorosToday)
        assertNull(engine.state.phaseStartedAt)
        assertEquals(0L, engine.state.activeElapsedMs)
        assertTrue(engine.state.isIdle)
    }

    // ------------------------------------------------------------------ 开始 / 暂停 / 继续

    @Test
    fun start_thenTick_decreasesRemainingExactly() {
        val clock = FakeClock()
        val engine = newEngine(clock)

        engine.start()
        assertEquals(TimerStatus.RUNNING, engine.state.status)
        assertEquals(clock.wall, engine.state.phaseStartedAt)

        clock.advance(60_000L)
        val tick = engine.tick(clock.mono)

        assertTrue(tick.stateChanged)
        assertNull(tick.completion)
        assertEquals(focusMs - 60_000L, engine.state.remainingMs)
        assertEquals(60_000L, engine.state.activeElapsedMs)
        assertEquals(TimerStatus.RUNNING, engine.state.status)
    }

    @Test
    fun pause_freezesRemaining_resumeKeepsPausedTimeOutOfElapsed() {
        val clock = FakeClock()
        val engine = newEngine(clock)

        engine.start()
        clock.advance(60_000L)
        engine.tick(clock.mono)

        // 暂停：剩余时间冻结
        engine.pause()
        assertEquals(TimerStatus.PAUSED, engine.state.status)
        assertEquals(focusMs - 60_000L, engine.state.remainingMs)

        // 暂停期间时钟继续走，但计时不能消耗
        clock.advance(600_000L)
        assertFalse(engine.tick(clock.mono).stateChanged)
        assertEquals(focusMs - 60_000L, engine.state.remainingMs)

        engine.resume()
        assertEquals(TimerStatus.RUNNING, engine.state.status)
        assertEquals(focusMs - 60_000L, engine.state.remainingMs)

        clock.advance(30_000L)
        engine.tick(clock.mono)
        // 只累计真正运行的时间：60s + 30s
        assertEquals(focusMs - 90_000L, engine.state.remainingMs)
        assertEquals(90_000L, engine.state.activeElapsedMs)
    }

    // ------------------------------------------------------------------ 自然完成与阶段切换

    @Test
    fun focusCompletion_producesCompletedSessionAndShortBreak() {
        val clock = FakeClock()
        val engine = newEngine(clock)

        val startWall = clock.wall
        engine.start()
        clock.advance(focusMs)
        val completion = engine.tick(clock.mono).completion

        assertNotNull(completion)
        completion!!
        assertEquals(Phase.FOCUS, completion.phase)
        assertEquals(startWall, completion.startedAtWallMs)
        assertEquals(clock.wall, completion.endedAtWallMs)
        assertEquals(focusMs, completion.durationMs)
        assertEquals(focusMs, completion.plannedMs)
        assertTrue(completion.completed)

        // autoStartBreaks 默认 true：短休息自动开始
        assertEquals(Phase.SHORT_BREAK, engine.state.phase)
        assertEquals(TimerStatus.RUNNING, engine.state.status)
        assertEquals(1, engine.state.cycleIndex)
        assertEquals(shortMs, engine.state.remainingMs)
        assertEquals(shortMs, engine.state.phaseTotalMs)
    }

    @Test
    fun pauseAtExactCompletion_isTreatedAsNaturalCompletion() {
        val clock = FakeClock()
        val engine = newEngine(clock)

        engine.start()
        clock.advance(focusMs)
        val completion = engine.pause()

        assertNotNull(completion)
        completion!!
        assertTrue(completion.completed)
        assertEquals(focusMs, completion.durationMs)
        assertEquals(Phase.SHORT_BREAK, engine.state.phase)
    }

    @Test
    fun fourthPomodoro_switchesToLongBreak_andLongBreakResetsCycle() {
        val clock = FakeClock()
        val engine = newEngine(clock)

        repeat(4) { index ->
            val focus = runFocusToCompletion(engine, clock)
            assertTrue(focus.completed)
            assertEquals(index + 1, engine.state.cycleIndex)

            if (index < 3) {
                assertEquals(Phase.SHORT_BREAK, engine.state.phase)
                assertEquals(TimerStatus.RUNNING, engine.state.status)

                // 休息自然结束 → 回到 IDLE 的专注（autoStartFocus 默认 false）
                clock.advance(engine.state.remainingMs)
                val breakCompletion = engine.tick(clock.mono).completion
                assertNotNull(breakCompletion)
                assertTrue(breakCompletion!!.completed)
                assertEquals(Phase.FOCUS, engine.state.phase)
                assertEquals(TimerStatus.IDLE, engine.state.status)
                assertEquals(index + 1, engine.state.cycleIndex)
            } else {
                assertEquals("第 4 个番茄后进长休息", Phase.LONG_BREAK, engine.state.phase)
                assertEquals(4, engine.state.cycleIndex)
                assertEquals(longMs, engine.state.remainingMs)
            }
        }

        // 长休息结束 → 新周期从 FOCUS / IDLE 开始
        clock.advance(engine.state.remainingMs)
        val longBreakDone = engine.tick(clock.mono).completion
        assertNotNull(longBreakDone)
        assertEquals(Phase.LONG_BREAK, longBreakDone!!.phase)
        assertEquals(Phase.FOCUS, engine.state.phase)
        assertEquals(TimerStatus.IDLE, engine.state.status)
        assertEquals(0, engine.state.cycleIndex)
    }

    @Test
    fun skippedFocus_doesNotCountCycle_andGoesToShortBreak() {
        val clock = FakeClock()
        val engine = newEngine(clock)

        engine.start()
        clock.advance(120_000L)
        val completion = engine.skip()

        assertNotNull(completion)
        completion!!
        assertFalse(completion.completed)
        assertEquals(Phase.FOCUS, completion.phase)
        assertEquals(120_000L, completion.durationMs)
        assertEquals(focusMs, completion.plannedMs)

        assertEquals(Phase.SHORT_BREAK, engine.state.phase)
        assertEquals(0, engine.state.cycleIndex)
    }

    @Test
    fun threeSkippedFocuses_doNotForceLongBreak() {
        val clock = FakeClock()
        val engine = newEngine(clock)

        repeat(3) {
            engine.start()
            clock.advance(60_000L)
            engine.skip()
            clock.advance(engine.state.remainingMs)
            engine.tick(clock.mono) // 结束休息，回专注
            engine.stop() // 回到全新专注，避免 autoStart 的影响
        }

        assertTrue(engine.state.cycleIndex < 4)
        assertEquals(Phase.FOCUS, engine.state.phase)
    }

    // ------------------------------------------------------------------ 自动开始开关

    @Test
    fun autoStartBreaksFalse_leavesBreakIdle() {
        val clock = FakeClock()
        val engine = newEngine(clock, AppSettings.DEFAULTS.copy(autoStartBreaks = false))

        val focus = runFocusToCompletion(engine, clock)
        assertTrue(focus.completed)
        assertEquals(Phase.SHORT_BREAK, engine.state.phase)
        assertEquals(TimerStatus.IDLE, engine.state.status)
        assertEquals(shortMs, engine.state.remainingMs)

        // 手动开始休息，结束后仍是 IDLE 的专注
        engine.start()
        clock.advance(shortMs)
        engine.tick(clock.mono)
        assertEquals(Phase.FOCUS, engine.state.phase)
        assertEquals(TimerStatus.IDLE, engine.state.status)
    }

    @Test
    fun autoStartFocusTrue_startsNextFocusAutomatically() {
        val clock = FakeClock()
        val engine = newEngine(
            clock,
            AppSettings.DEFAULTS.copy(autoStartBreaks = false, autoStartFocus = true),
        )

        runFocusToCompletion(engine, clock)
        assertEquals(Phase.SHORT_BREAK, engine.state.phase)
        assertEquals(TimerStatus.IDLE, engine.state.status)

        engine.start()
        clock.advance(shortMs)
        val breakDone = engine.tick(clock.mono).completion
        assertNotNull(breakDone)

        assertEquals(Phase.FOCUS, engine.state.phase)
        assertEquals(TimerStatus.RUNNING, engine.state.status)
        assertEquals(focusMs, engine.state.remainingMs)
    }

    // ------------------------------------------------------------------ skip / stop / resetPhase

    @Test
    fun skipWhileIdleBreak_returnsToIdleFocus() {
        val clock = FakeClock()
        val engine = newEngine(clock, AppSettings.DEFAULTS.copy(autoStartBreaks = false))

        runFocusToCompletion(engine, clock)
        assertEquals(Phase.SHORT_BREAK, engine.state.phase)
        assertEquals(TimerStatus.IDLE, engine.state.status)

        val completion = engine.skip()
        assertNotNull(completion)
        assertNull("IDLE 阶段跳过没有真实的开始时间", completion!!.startedAtWallMs)
        assertFalse(completion.completed)

        assertEquals(Phase.FOCUS, engine.state.phase)
        assertEquals(TimerStatus.IDLE, engine.state.status)
        // 跳过的休息不产生番茄，但刚完成的那个番茄仍留在周期进度里（cycleIndex=1）
        assertEquals(1, engine.state.cycleIndex)
    }

    @Test
    fun stop_returnsToFreshFocusAndKeepsActiveTask() {
        val clock = FakeClock()
        val engine = newEngine(clock)

        engine.setActiveTask(9L, "写报告")
        engine.start()
        clock.advance(300_000L)

        val completion = engine.stop()
        assertNotNull(completion)
        completion!!
        assertFalse(completion.completed)
        assertEquals(300_000L, completion.durationMs)
        assertEquals(9L, completion.taskId)
        assertEquals("写报告", completion.taskTitle)

        assertEquals(Phase.FOCUS, engine.state.phase)
        assertEquals(TimerStatus.IDLE, engine.state.status)
        assertEquals(focusMs, engine.state.remainingMs)
        assertEquals(0, engine.state.cycleIndex)
        assertNull(engine.state.phaseStartedAt)
        assertEquals(0L, engine.state.activeElapsedMs)
        assertEquals(9L, engine.state.activeTaskId)
    }

    @Test
    fun resetPhase_restoresFullDurationAndKeepsCycleAndTask() {
        val clock = FakeClock()
        val engine = newEngine(clock)

        engine.setActiveTask(5L, "复习")
        runFocusToCompletion(engine, clock)
        assertEquals(Phase.SHORT_BREAK, engine.state.phase)
        assertEquals(TimerStatus.RUNNING, engine.state.status)
        assertEquals(1, engine.state.cycleIndex)

        engine.resetPhase()
        assertEquals(Phase.SHORT_BREAK, engine.state.phase)
        assertEquals(TimerStatus.IDLE, engine.state.status)
        assertEquals(shortMs, engine.state.remainingMs)
        assertEquals(shortMs, engine.state.phaseTotalMs)
        assertEquals(1, engine.state.cycleIndex)
        assertEquals(5L, engine.state.activeTaskId)
        assertEquals("复习", engine.state.activeTaskTitle)
        assertNull(engine.state.phaseStartedAt)
    }

    // ------------------------------------------------------------------ 任务绑定

    @Test
    fun activeTask_isBoundIntoCompletionAndNextPhase() {
        val clock = FakeClock()
        val engine = newEngine(clock)

        engine.setActiveTask(42L, "写架构")
        // setActiveTask 不影响尚未开始的阶段快照，开始后才固化
        val focus = runFocusToCompletion(engine, clock)

        assertEquals(42L, focus.taskId)
        assertEquals("写架构", focus.taskTitle)
        assertEquals(42L, engine.state.activeTaskId)

        // 短休息自动开始，任务仍然绑定
        assertEquals(42L, engine.state.activeTaskId)
        clock.advance(engine.state.remainingMs)
        engine.tick(clock.mono)
        assertEquals(Phase.FOCUS, engine.state.phase)
        assertEquals(42L, engine.state.activeTaskId)
        assertEquals("写架构", engine.state.activeTaskTitle)
    }

    // ------------------------------------------------------------------ 设置变更

    @Test
    fun settingsChange_doesNotRetroactivelyAffectRunningPhase() {
        val clock = FakeClock()
        val engine = newEngine(clock)

        engine.start()
        clock.advance(60_000L)
        engine.tick(clock.mono)
        val remainingBefore = engine.state.remainingMs
        val totalBefore = engine.state.phaseTotalMs

        engine.applySettings(AppSettings.DEFAULTS.copy(focusMinutes = 50))
        assertEquals(remainingBefore, engine.state.remainingMs)
        assertEquals(totalBefore, engine.state.phaseTotalMs)
        assertEquals(TimerStatus.RUNNING, engine.state.status)

        // 下一次该阶段开始时才采用新时长
        engine.resetPhase()
        assertEquals(50 * 60_000L, engine.state.remainingMs)
        assertEquals(50 * 60_000L, engine.state.phaseTotalMs)
    }

    @Test
    fun settingsChange_appliesImmediatelyWhenPhaseNotStarted() {
        val clock = FakeClock()
        val engine = newEngine(clock)

        val changed = engine.applySettings(AppSettings.DEFAULTS.copy(focusMinutes = 10))
        assertTrue(changed)
        assertEquals(10 * 60_000L, engine.state.remainingMs)
        assertEquals(10 * 60_000L, engine.state.phaseTotalMs)

        // 同一设置重复应用不应产生变化
        assertFalse(engine.applySettings(AppSettings.DEFAULTS.copy(focusMinutes = 10)))
    }

    @Test
    fun cycleLengthChange_normalizesCycleIndex() {
        val clock = FakeClock()
        val engine = newEngine(clock)

        // 完成 1 个专注 → 短休息，cycleIndex=1
        runFocusToCompletion(engine, clock)
        assertEquals(1, engine.state.cycleIndex)

        engine.applySettings(AppSettings.DEFAULTS.copy(cyclesBeforeLongBreak = 1))
        assertEquals(1, engine.state.cycleLength)
        // 短休息阶段 cycleIndex 上限为 length-1 = 0
        assertEquals(0, engine.state.cycleIndex)
    }

    // ------------------------------------------------------------------ 完成事件只产生一次

    @Test
    fun naturalCompletion_isEmittedOnlyOnce() {
        val clock = FakeClock()
        val engine = newEngine(clock)

        engine.start()
        clock.advance(focusMs)

        val first = engine.tick(clock.mono)
        assertNotNull(first.completion)
        assertTrue(first.stateChanged)

        val second = engine.tick(clock.mono)
        assertNull(second.completion)
        assertFalse(second.stateChanged)
    }

    // ------------------------------------------------------------------ 快照 / 恢复

    @Test
    fun snapshotOfRunningPhase_isPreciseAndRestoreCompletesRemainingTime() {
        val clock = FakeClock()
        val engine = newEngine(clock)
        val startWall = clock.wall

        engine.start()
        clock.advance(300_000L) // 已专注 5 分钟
        val snapshot = engine.snapshot(clock.wall, clock.mono)

        assertEquals(TimerStatus.RUNNING, snapshot.status)
        assertEquals(focusMs - 300_000L, snapshot.remainingMs)
        assertEquals(300_000L, snapshot.activeElapsedMs)

        // 模拟进程被杀 5 分钟后重建（elapsedRealtime 单调，墙钟同步前进）
        val later = FakeClock(mono = clock.mono + 300_000L, wall = clock.wall + 300_000L)
        val restored = newEngine(later)
        val result = restored.restore(snapshot, later.mono, later.wall)

        assertNull("剩余时间仍大于 0，不应产生完成事件", result.completion)
        assertEquals(TimerStatus.RUNNING, restored.state.status)
        assertEquals(focusMs - 600_000L, restored.state.remainingMs)
        assertEquals(600_000L, restored.state.activeElapsedMs)
        assertEquals(startWall, restored.state.phaseStartedAt)

        // 恢复后继续计时仍然准确
        later.advance(60_000L)
        restored.tick(later.mono)
        assertEquals(focusMs - 660_000L, restored.state.remainingMs)
    }

    @Test
    fun restoreExpiredRunningPhase_emitsCompletionAndAdvances() {
        val clock = FakeClock()
        val engine = newEngine(clock)

        engine.start()
        clock.advance(600_000L) // 已专注 10 分钟，剩 15 分钟
        val snapshot = engine.snapshot(clock.wall, clock.mono)
        assertEquals(focusMs - 600_000L, snapshot.remainingMs)

        // 进程被杀 20 分钟后才重新打开：早已到点
        val later = FakeClock(mono = clock.mono + 1_200_000L, wall = clock.wall + 1_200_000L)
        val restored = newEngine(later)
        val result = restored.restore(snapshot, later.mono, later.wall)

        val completion = result.completion
        assertNotNull("过期恢复必须补一次自然完成事件", completion)
        completion!!
        assertTrue(completion.completed)
        assertEquals(Phase.FOCUS, completion.phase)
        assertEquals(focusMs, completion.durationMs)
        assertEquals(focusMs, completion.plannedMs)
        // 结束时刻 = 保存时刻 + 保存时剩余，而不是重新打开的时刻
        assertEquals(snapshot.savedWallMs + snapshot.remainingMs, completion.endedAtWallMs)

        // 按自然完成规则推进：短休息自动开始
        assertEquals(Phase.SHORT_BREAK, restored.state.phase)
        assertEquals(TimerStatus.RUNNING, restored.state.status)
        assertEquals(1, restored.state.cycleIndex)
        assertEquals(shortMs, restored.state.remainingMs)
    }

    @Test
    fun restoreAfterReboot_fallsBackToWallClockDifference() {
        val clock = FakeClock()
        val engine = newEngine(clock)

        engine.start()
        clock.advance(60_000L) // 已专注 1 分钟
        val snapshot = engine.snapshot(clock.wall, clock.mono)

        // 设备重启后 elapsedRealtime 归零：单调时钟差为负，回退到墙钟差
        val rebooted = FakeClock(mono = 1_000L, wall = clock.wall + 120_000L)
        val restored = newEngine(rebooted)
        val result = restored.restore(snapshot, rebooted.mono, rebooted.wall)

        assertNull(result.completion)
        assertEquals(TimerStatus.RUNNING, restored.state.status)
        assertEquals(focusMs - 60_000L - 120_000L, restored.state.remainingMs)
        assertEquals(180_000L, restored.state.activeElapsedMs)
    }

    // ------------------------------------------------------------------ 今日番茄数

    @Test
    fun completedPomodorosToday_onlyUpdatesOnChange() {
        val engine = newEngine(FakeClock())

        assertTrue(engine.setCompletedPomodorosToday(3))
        assertEquals(3, engine.state.completedPomodorosToday)
        assertFalse(engine.setCompletedPomodorosToday(3))

        assertTrue(engine.setCompletedPomodorosToday(-5))
        assertEquals(0, engine.state.completedPomodorosToday)
    }
}