package com.focus.tomato.domain

import com.focus.tomato.domain.model.Phase
import com.focus.tomato.domain.model.TimerStatus
import com.focus.tomato.domain.model.TimerUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 倒计时圆球浮窗的显隐 / 按钮 / 秒级节流决策纯逻辑回归（v1.2.8）。
 *
 * 关键口径：圆球只在计时会话活动（RUNNING / PAUSED）、App 在后台、开关开启且已授权时显示；
 * 待机（IDLE）绝不显示；圆球并入计时前台服务后不再有独立的「浮窗服务是否存活」开关。
 */
class FloatingOrbPolicyTest {
    @Test
    fun betweenPhasesRequiresAnActiveLearningSession() {
        for (learning in listOf(true, false)) {
            for (enabled in listOf(true, false)) {
                for (granted in listOf(true, false)) {
                    for (foreground in listOf(true, false)) {
                        assertEquals(
                            learning && enabled && granted && !foreground,
                            FloatingOrbPolicy.shouldShowOverlay(enabled, granted, foreground, TimerStatus.IDLE, learning),
                        )
                    }
                }
            }
        }
    }


    private fun runningState(
        phase: Phase = Phase.FOCUS,
        remainingMs: Long = 25 * 60_000L,
        phaseTotalMs: Long = 25 * 60_000L,
        cycleIndex: Int = 0,
        cycleLength: Int = 4,
        activeTaskId: Long? = null,
        activeTaskTitle: String? = null,
    ) = TimerUiState(
        phase = phase,
        status = TimerStatus.RUNNING,
        remainingMs = remainingMs,
        phaseTotalMs = phaseTotalMs,
        cycleIndex = cycleIndex,
        cycleLength = cycleLength,
        activeTaskId = activeTaskId,
        activeTaskTitle = activeTaskTitle,
    )

    @Test
    fun sessionActive_onlyWhileRunningOrPaused() {
        assertFalse(FloatingOrbPolicy.isSessionActive(TimerStatus.IDLE))
        assertTrue(FloatingOrbPolicy.isSessionActive(TimerStatus.RUNNING))
        assertTrue(FloatingOrbPolicy.isSessionActive(TimerStatus.PAUSED))
    }

    @Test
    fun overlayShows_onlyWhileTimerIsActiveAndAppInBackground() {
        assertTrue(
            FloatingOrbPolicy.shouldShowOverlay(
                enabled = true,
                overlayGranted = true,
                appInForeground = false,
                status = TimerStatus.RUNNING,
            ),
        )
        assertTrue(
            FloatingOrbPolicy.shouldShowOverlay(
                enabled = true,
                overlayGranted = true,
                appInForeground = false,
                status = TimerStatus.PAUSED,
            ),
        )
    }

    @Test
    fun overlayHidden_whileTimerIsIdle_evenIfEnabledGrantedAndInBackground() {
        assertFalse(
            FloatingOrbPolicy.shouldShowOverlay(
                enabled = true,
                overlayGranted = true,
                appInForeground = false,
                status = TimerStatus.IDLE,
            ),
        )
    }

    @Test
    fun overlayHidden_whileAppIsInForeground() {
        for (status in listOf(TimerStatus.RUNNING, TimerStatus.PAUSED, TimerStatus.IDLE)) {
            assertFalse(
                "前台时不应显示（status=$status）",
                FloatingOrbPolicy.shouldShowOverlay(
                    enabled = true,
                    overlayGranted = true,
                    appInForeground = true,
                    status = status,
                ),
            )
        }
    }

    @Test
    fun overlayHidden_whenDisabledOrPermissionRevoked() {
        for (status in listOf(TimerStatus.RUNNING, TimerStatus.PAUSED)) {
            assertFalse(
                FloatingOrbPolicy.shouldShowOverlay(
                    enabled = false,
                    overlayGranted = true,
                    appInForeground = false,
                    status = status,
                ),
            )
            assertFalse(
                FloatingOrbPolicy.shouldShowOverlay(
                    enabled = true,
                    overlayGranted = false,
                    appInForeground = false,
                    status = status,
                ),
            )
            assertFalse(
                FloatingOrbPolicy.shouldShowOverlay(
                    enabled = false,
                    overlayGranted = false,
                    appInForeground = false,
                    status = status,
                ),
            )
        }
    }

    @Test
    fun primaryAction_mapsIdleToStart() {
        assertEquals(OrbPrimaryAction.START, FloatingOrbPolicy.primaryAction(TimerStatus.IDLE))
    }

    @Test
    fun primaryAction_mapsRunningToPause() {
        assertEquals(OrbPrimaryAction.PAUSE, FloatingOrbPolicy.primaryAction(TimerStatus.RUNNING))
    }

    @Test
    fun primaryAction_mapsPausedToResume() {
        assertEquals(OrbPrimaryAction.RESUME, FloatingOrbPolicy.primaryAction(TimerStatus.PAUSED))
    }

    @Test
    fun secondaryActions_onlyAvailableWhileTimerIsActive() {
        assertFalse(FloatingOrbPolicy.canSkipOrStop(TimerStatus.IDLE))
        assertTrue(FloatingOrbPolicy.canSkipOrStop(TimerStatus.RUNNING))
        assertTrue(FloatingOrbPolicy.canSkipOrStop(TimerStatus.PAUSED))
        assertFalse(FloatingOrbPolicy.canUseSecondaryActions(TimerStatus.IDLE))
        assertTrue(FloatingOrbPolicy.canUseSecondaryActions(TimerStatus.RUNNING))
        assertTrue(FloatingOrbPolicy.canUseSecondaryActions(TimerStatus.PAUSED))
    }

    @Test
    fun preferencesFileName_isStable() {
        assertEquals("floating_orb", FloatingOrbPolicy.PREFS_NAME)
    }

    // ---------------------------------------------------------------- 秒级节流：orbRenderKey

    @Test
    fun renderKey_staysSameWithinTheSameDisplayedSecond() {
        // TimerManager 每 200ms 发布一次；119_600 / 119_400 / 119_200ms 都显示为 02:00。
        val a = runningState(remainingMs = 119_600L)
        val b = runningState(remainingMs = 119_400L)
        val c = runningState(remainingMs = 119_200L)
        assertEquals(FloatingOrbPolicy.orbRenderKey(a), FloatingOrbPolicy.orbRenderKey(b))
        assertEquals(FloatingOrbPolicy.orbRenderKey(b), FloatingOrbPolicy.orbRenderKey(c))
    }

    @Test
    fun renderKey_changesWhenDisplayedSecondChanges() {
        val before = runningState(remainingMs = 119_600L)
        val after = runningState(remainingMs = 119_000L)
        assertNotEquals(FloatingOrbPolicy.orbRenderKey(before), FloatingOrbPolicy.orbRenderKey(after))
    }

    @Test
    fun renderKey_changesOnStatusPhaseOrTotalDurationChange() {
        val running = runningState(remainingMs = 60_000L, phaseTotalMs = 25 * 60_000L)
        val paused = running.copy(status = TimerStatus.PAUSED)
        val shortBreak = running.copy(phase = Phase.SHORT_BREAK)
        val resizedPhase = running.copy(phaseTotalMs = 30 * 60_000L)
        val keys = listOf(running, paused, shortBreak, resizedPhase).map(FloatingOrbPolicy::orbRenderKey)
        assertEquals("四个不同状态应得到四个不同签名", 4, keys.toSet().size)
    }

    @Test
    fun renderKey_changesOnTaskOrCycleChange() {
        val base = runningState(remainingMs = 60_000L)
        val withTask = base.copy(activeTaskId = 7L, activeTaskTitle = "Focus QA Task")
        val renamed = withTask.copy(activeTaskTitle = "Second Task")
        val nextCycle = base.copy(cycleIndex = 1, cycleLength = 4)
        assertNotEquals(FloatingOrbPolicy.orbRenderKey(base), FloatingOrbPolicy.orbRenderKey(withTask))
        assertNotEquals(FloatingOrbPolicy.orbRenderKey(withTask), FloatingOrbPolicy.orbRenderKey(renamed))
        assertNotEquals(FloatingOrbPolicy.orbRenderKey(base), FloatingOrbPolicy.orbRenderKey(nextCycle))
    }

    @Test
    fun renderKey_neverChangesMoreThanOncePerSecondAcrossATickSequence() {
        // 25 分钟（1_500_000ms）内每 200ms 一次 tick：7_500 次状态里只应出现 1_500 个不同签名。
        val keys = HashSet<String>()
        var remaining = 25 * 60_000L
        while (remaining > 0L) {
            keys += FloatingOrbPolicy.orbRenderKey(runningState(remainingMs = remaining))
            remaining -= 200L
        }
        assertEquals(1_500, keys.size)
    }
}
