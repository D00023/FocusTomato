package com.focus.tomato.domain

import com.focus.tomato.domain.model.TimerStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 倒计时圆球浮窗的显隐/服务/按钮决策纯逻辑回归（v1.2.7）。 */
class FloatingOrbPolicyTest {

    @Test
    fun serviceStaysAlive_onlyWhenEnabledAndPermissionGranted() {
        assertTrue(FloatingOrbPolicy.shouldKeepServiceAlive(enabled = true, overlayGranted = true))
        assertFalse(FloatingOrbPolicy.shouldKeepServiceAlive(enabled = false, overlayGranted = true))
        assertFalse(FloatingOrbPolicy.shouldKeepServiceAlive(enabled = true, overlayGranted = false))
        assertFalse(FloatingOrbPolicy.shouldKeepServiceAlive(enabled = false, overlayGranted = false))
    }

    @Test
    fun overlayShows_onlyWhenEnabledGrantedAndAppInBackground() {
        assertTrue(
            FloatingOrbPolicy.shouldShowOverlay(
                enabled = true,
                overlayGranted = true,
                appInForeground = false,
            ),
        )
    }

    @Test
    fun overlayHidden_whileAppIsInForeground() {
        assertFalse(
            FloatingOrbPolicy.shouldShowOverlay(
                enabled = true,
                overlayGranted = true,
                appInForeground = true,
            ),
        )
    }

    @Test
    fun overlayHidden_whenDisabledOrPermissionRevoked() {
        assertFalse(
            FloatingOrbPolicy.shouldShowOverlay(
                enabled = false,
                overlayGranted = true,
                appInForeground = false,
            ),
        )
        assertFalse(
            FloatingOrbPolicy.shouldShowOverlay(
                enabled = true,
                overlayGranted = false,
                appInForeground = false,
            ),
        )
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
}
