package com.focus.tomato.domain

import com.focus.tomato.domain.model.TimerStatus
import com.focus.tomato.domain.model.TimerUiState

/** 倒计时圆球展开面板上的主按钮要执行的动作。 */
enum class OrbPrimaryAction { START, PAUSE, RESUME }

/**
 * 倒计时圆球浮窗的纯决策规则（v1.2.8 起为「仅计时期间显示」口径）。
 *
 * 与 Android 视图/服务解耦，方便 JVM 单测：
 * - 圆球只在**计时会话进行中**（RUNNING 专注/休息，或 PAUSED 暂停）且用户开启开关、已授予悬浮窗
 *   权限、App 在后台时显示；待机（IDLE）时绝不显示，也不需要任何浮窗前台服务或通知；
 * - 圆球并入原有的计时前台服务 [com.focus.tomato.core.TimerService]：该服务本来就在
 *   RUNNING/PAUSED 时存活、IDLE 时自行停止，所以不会为了浮窗多常驻一个服务或重复通知；
 * - 运行中计时状态每 200ms 变一次，但圆球只显示到秒。用 [orbRenderKey] 做「秒级签名」去重，
 *   相同签名的状态不再重绘，让圆球最多每秒刷新一次。
 */
object FloatingOrbPolicy {

    /** 「浮窗」偏好文件（位置等本机状态，不随备份迁移）。 */
    const val PREFS_NAME = "floating_orb"

    /** 当前是否处于计时会话中（只有 RUNNING / PAUSED 保持计时前台服务并允许显示圆球）。 */
    fun isSessionActive(status: TimerStatus): Boolean = status != TimerStatus.IDLE

    /**
     * 当前是否应把圆球窗口显示在其他应用上层。
     *
     * 四个条件缺一不可：开关开启、悬浮窗已授权、App 不在前台、计时会话处于活动状态
     * （RUNNING 或 PAUSED）。IDLE 时无论开关是否开启都不显示。
     */
    fun shouldShowOverlay(
        enabled: Boolean,
        overlayGranted: Boolean,
        appInForeground: Boolean,
        status: TimerStatus,
    ): Boolean = enabled && overlayGranted && !appInForeground && isSessionActive(status)

    /**
     * 圆球渲染的秒级签名：同一秒内的多次 RUNNING 状态更新得到相同 key，可用于跳过重复的
     * `setState` / 重绘；秒数、阶段、状态、任务、周期或阶段总时长变化时 key 变化，需要刷新。
     * 圆球上显示的倒计时取整规则与计时通知一致（向上取整到秒）。
     */
    fun orbRenderKey(state: TimerUiState): String {
        val seconds = (state.remainingMs.coerceAtLeast(0L) + 999L) / 1000L
        return "${state.phase}|${state.status}|$seconds|${state.phaseTotalMs}|" +
            "${state.activeTaskId}|${state.activeTaskTitle}|${state.cycleIndex}|${state.cycleLength}"
    }

    /** 根据计时状态决定主按钮动作：待机→开始，运行→暂停，暂停→继续。 */
    fun primaryAction(status: TimerStatus): OrbPrimaryAction = when (status) {
        TimerStatus.IDLE -> OrbPrimaryAction.START
        TimerStatus.RUNNING -> OrbPrimaryAction.PAUSE
        TimerStatus.PAUSED -> OrbPrimaryAction.RESUME
    }

    /** 运行中或已暂停时，才允许跳过当前阶段 / 停止本次计时。 */
    fun canSkipOrStop(status: TimerStatus): Boolean = isSessionActive(status)

    /** 展开面板上的次要操作是否可用（同一规则的语义化别名）。 */
    fun canUseSecondaryActions(status: TimerStatus): Boolean = canSkipOrStop(status)
}
