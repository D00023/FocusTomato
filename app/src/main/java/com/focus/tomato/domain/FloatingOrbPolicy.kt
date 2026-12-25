package com.focus.tomato.domain

import com.focus.tomato.domain.model.TimerStatus

/** 倒计时圆球展开面板上的主按钮要执行的动作。 */
enum class OrbPrimaryAction { START, PAUSE, RESUME }

/**
 * 常驻倒计时圆球浮窗（v1.2.7）的纯决策规则。
 *
 * 与 Android 视图/服务解耦，方便 JVM 单测：
 * - 只要用户开启了开关且已授予悬浮窗权限，常驻前台服务就应保持运行（这样切到其它 App 时
 *   圆球立即可见，不依赖在后台启动前台服务）；
 * - 应用处于前台时不显示圆球（此时 App 内已有完整计时页），回到后台才显示；
 * - 开关关闭或权限被撤销时，既不保留服务也不显示圆球。
 */
object FloatingOrbPolicy {

    /** 「浮窗」偏好文件（位置等本机状态，不随备份迁移）。 */
    const val PREFS_NAME = "floating_orb"

    /** 是否保持 [com.focus.tomato.core.FloatingOrbService] 前台运行。 */
    fun shouldKeepServiceAlive(enabled: Boolean, overlayGranted: Boolean): Boolean =
        enabled && overlayGranted

    /** 当前是否应把圆球窗口显示在其他应用上层。 */
    fun shouldShowOverlay(
        enabled: Boolean,
        overlayGranted: Boolean,
        appInForeground: Boolean,
    ): Boolean = enabled && overlayGranted && !appInForeground

    /** 根据计时状态决定主按钮动作：待机→开始，运行→暂停，暂停→继续。 */
    fun primaryAction(status: TimerStatus): OrbPrimaryAction = when (status) {
        TimerStatus.IDLE -> OrbPrimaryAction.START
        TimerStatus.RUNNING -> OrbPrimaryAction.PAUSE
        TimerStatus.PAUSED -> OrbPrimaryAction.RESUME
    }

    /** 运行中或已暂停时，才允许跳过当前阶段 / 停止本次计时。 */
    fun canSkipOrStop(status: TimerStatus): Boolean = status != TimerStatus.IDLE

    /** 展开面板上的次要操作是否可用（同一规则的语义化别名）。 */
    fun canUseSecondaryActions(status: TimerStatus): Boolean = canSkipOrStop(status)
}
