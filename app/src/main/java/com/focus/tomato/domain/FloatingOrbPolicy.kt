package com.focus.tomato.domain

import com.focus.tomato.domain.model.TimerStatus
import com.focus.tomato.domain.model.TimerUiState

/** 倒计时圆球展开面板上的主按钮要执行的动作。 */
enum class OrbPrimaryAction { START, PAUSE, RESUME }

/**
 * 学习会话从首次开始到主动结束，包含阶段间的等待。
 *
 * 纯待机没有浮窗。学习期间的 IDLE 表示等待用户启动下一阶段。
 */
object FloatingOrbPolicy {

    /** 「浮窗」偏好文件（位置等本机状态，不随备份迁移）。 */
    const val PREFS_NAME = "floating_orb"

    /** 当前是否处于计时会话中（只有 RUNNING / PAUSED 保持计时前台服务并允许显示圆球）。 */
    fun isSessionActive(status: TimerStatus): Boolean = status != TimerStatus.IDLE

    /** 已授权、已开启并退到后台时，活动计时和阶段间等待都可显示。 */
    fun shouldShowOverlay(
        enabled: Boolean,
        overlayGranted: Boolean,
        appInForeground: Boolean,
        status: TimerStatus,
        learning: Boolean = false,
    ): Boolean = enabled && overlayGranted && !appInForeground && (learning || isSessionActive(status))

    /**
     * 圆球渲染的秒级签名：同一秒内的多次 RUNNING 状态更新得到相同 key，可用于跳过重复的
     * `setState` / 重绘；秒数、阶段、状态、任务、周期或阶段总时长变化时 key 变化，需要刷新。
     * 圆球上显示的倒计时取整规则与计时通知一致（向上取整到秒）。
     */
    fun orbRenderKey(state: TimerUiState): String {
        val seconds = (state.displayMs.coerceAtLeast(0L) + 999L) / 1000L
        return "${state.offerSeconds}|${state.overtime}|${state.continuous}|${state.phase}|${state.status}|$seconds|${state.phaseTotalMs}|" +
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
