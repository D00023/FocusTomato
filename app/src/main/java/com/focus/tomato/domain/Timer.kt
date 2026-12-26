package com.focus.tomato.domain

import com.focus.tomato.domain.model.TimerUiState
import kotlinx.coroutines.flow.StateFlow

/**
 * 番茄钟控制器。实现方为 `com.focus.tomato.core.TimerManager`（单例，由 AppContainer 持有）。
 *
 * 行为约定：
 * - [start] 在当前阶段（IDLE 状态）开始倒计时；若已 PAUSED 则等同 [resume]。
 * - [pause] 仅在 RUNNING 时生效；[resume] 仅在 PAUSED 时生效。
 * - [toggle] = RUNNING ? pause : (PAUSED ? resume : start)。
 * - 阶段自然结束时：记录一条 FocusSession(completed = true)，播提示音/振动，
 *   FOCUS 结束时把关联任务的已完成番茄数 +1，并按设置自动切换到下一阶段
 *   （短休息/长休息由 cycleIndex 与 cyclesBeforeLongBreak 决定；到长休息说明一个周期结束）。
 * - [skip] 跳过当前阶段：记录一条 completed = false 的记录（若已开始），
 *   跳到下一阶段但**不计入**周期番茄数；若当前是 IDLE 的休息阶段则直接回到专注。
 * - [stop] 结束整个计时并回到全新的 FOCUS/IDLE 状态（不重置今日统计）。
 * - [resetPhase] 把当前阶段重置为完整时长并停在 IDLE（保留周期进度与关联任务）。
 * - [setActiveTask] 绑定/解绑当前任务；之后开始的专注会话都会关联该任务。
 */
interface Timer {
    val state: StateFlow<TimerUiState>

    fun start()
    /** 仅在当前番茄完成后的 30 秒选择窗口内有效。 */
    fun startOvertime()
    fun pause()
    fun resume()
    fun toggle()
    fun skip()
    fun stop()
    fun resetPhase()
    fun setActiveTask(taskId: Long?, title: String?)
}
