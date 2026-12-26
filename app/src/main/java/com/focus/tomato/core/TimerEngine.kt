package com.focus.tomato.core

import com.focus.tomato.domain.model.AppSettings
import com.focus.tomato.domain.model.Phase
import com.focus.tomato.domain.model.PauseSpan
import com.focus.tomato.domain.model.SessionTrace
import java.util.UUID
import com.focus.tomato.domain.model.TimerStatus
import com.focus.tomato.domain.model.TimerUiState

/**
 * 一次阶段结束产生的事件快照（自然到点，或用户跳过 / 中止）。
 *
 * 该类型不含任何 Android 依赖，由 [TimerEngine] 产出、[TimerManager] 消费并落库成
 * `FocusSession`。[startedAtWallMs] 为 null 表示该阶段从未真正开始（IDLE 状态被跳过），
 * 这种事件不应写入记录。
 */
data class PhaseCompletion(
    val phase: Phase,
    val startedAtWallMs: Long?,
    val endedAtWallMs: Long,
    /** 实际计时毫秒数（暂停时间不计），自然完成时等于计划时长。 */
    val durationMs: Long,
    val plannedMs: Long,
    val taskId: Long?,
    val taskTitle: String?,
    val completed: Boolean,
    val trace: SessionTrace = SessionTrace(),
    val extension: Boolean = false,
) {
    /**
     * 恢复补录时用于去重的稳定标识：阶段 + 开始墙钟时间 + 计划时长足以唯一确定一次会话，
     * 即使进程在写库与清标记之间被杀，重启后也不会重复插入。
     */
    val sessionKey: String
        get() = "${phase.name}|${startedAtWallMs ?: -1L}|$plannedMs|$completed"
}

/** [TimerEngine.tick] 的结果：是否需要重发状态、是否发生了阶段结束事件。 */
data class TimerTick(
    val stateChanged: Boolean,
    val completion: PhaseCompletion? = null,
)

/**
 * 计时器持久化快照。[savedWallMs] / [savedMonoMs] 用于进程重建后补算已流逝时间。
 */
data class TimerSnapshot(
    val phase: Phase = Phase.FOCUS,
    val status: TimerStatus = TimerStatus.IDLE,
    val remainingMs: Long = TimerUiState.DEFAULT_FOCUS_MS,
    val phaseTotalMs: Long = TimerUiState.DEFAULT_FOCUS_MS,
    val cycleIndex: Int = 0,
    val cycleLength: Int = 4,
    val activeTaskId: Long? = null,
    val activeTaskTitle: String? = null,
    val phaseStartedAt: Long? = null,
    val activeElapsedMs: Long = 0L,
    val savedWallMs: Long = 0L,
    val savedMonoMs: Long = 0L,
    val trace: SessionTrace = SessionTrace(),
    val taskId: Long? = null,
    val taskTitle: String? = null,
    val blocks: Int = 0,
    val learning: Boolean = false,
    val overtime: Boolean = false,
    val offer: PhaseCompletion? = null,
    val offerMs: Long = 0,
    val pauseWall: Long? = null,
    val pauseMs: Long = 0,
    val warned: Boolean = false,
    val fixedBreak: Boolean = false,
    val overdueMs: Long = 0,
)

/** [TimerEngine.restore] 的结果：若补算发现快照期间阶段已结束，则携带待补录的完成事件。 */
data class TimerRestore(val completion: PhaseCompletion? = null)

/**
 * 纯 Kotlin 番茄钟状态机，不依赖任何 Android API，可直接在 JVM 单元测试中驱动。
 *
 * 设计要点（为什么这样写）：
 * - 用「目标单调时刻」而不是每次 tick 累减来算剩余时间：`runTargetMono = resume 时刻 + remaining`，
 *   这样即使 tick 被主线程卡顿、间隔抖动，剩余时间仍然精确，不会产生累计误差。
 * - 只在这里维护周期语义（cycleIndex 表示本周期已完成的专注数，见
 *   `TimerUiState.pomodoroNumberInCycle`），UI / 服务都只消费不可变快照。
 * - 所有命令同步修改状态并返回「需要落库的事件」，不触碰数据库、不播放声音，
 *   保证单测可以完全确定性运行；副作用由 [TimerManager] 承担。
 *
 * @param initialSettings 启动时的用户设置；后续通过 [applySettings] 更新。
 * @param monotonicClock 单调时钟（毫秒），生产环境注入 `SystemClock.elapsedRealtime()`，单测注入假时钟。
 * @param wallClock 墙钟时间（epoch millis），只用于会话记录的开始/结束时间展示，不参与计时精度。
 */
class TimerEngine(
    initialSettings: AppSettings,
    private val monotonicClock: () -> Long = { System.nanoTime() / 1_000_000L },
    private val wallClock: () -> Long = { System.currentTimeMillis() },
) {

    private var settings = initialSettings
    private var trace = SessionTrace()
    private var phaseTaskId: Long? = null
    private var phaseTaskTitle: String? = null

    // 倒计时/连续模式为本段截止时刻，超时模式为超时起点。计时只读取单调时钟。
    private var boundary = 0L
    private var pauseWall: Long? = null
    private var pauseMono = 0L
    private var offer: PhaseCompletion? = null
    private var offerEnd = 0L
    private var warned = false
    private var fixedBreak = false

    var state = TimerUiState(
        remainingMs = settings.focusDurationMs(),
        phaseTotalMs = settings.focusDurationMs(),
        cycleLength = settings.cyclesBeforeLongBreak.coerceIn(1, 12),
        continuous = settings.continuousFocus,
    )
        private set

    private fun newTrace(continuous: Boolean = false) {
        trace = SessionTrace(UUID.randomUUID().toString(), continuous)
        phaseTaskId = state.activeTaskId
        phaseTaskTitle = state.activeTaskTitle
        pauseWall = null
        warned = false
    }

    fun start() {
        if (state.isPaused) return resume()
        if (!state.isIdle) return
        newTrace(state.continuous)
        state = state.copy(learning = true, status = TimerStatus.RUNNING, phaseStartedAt = wallClock())
        boundary = monotonicClock() + state.remainingMs
    }

    fun pause(): PhaseCompletion? {
        if (!state.isRunning) return null
        val now = monotonicClock()
        val result = tick(now)
        if (result.completion != null && !state.continuous) return result.completion
        pauseWall = wallClock()
        pauseMono = now
        state = state.copy(status = TimerStatus.PAUSED)
        return result.completion
    }

    private fun closePause() {
        val start = pauseWall ?: return
        if (state.phase == Phase.FOCUS) {
            val duration = (monotonicClock() - pauseMono).coerceAtLeast(0L)
            val pause = PauseSpan(start, wallClock(), state.activeElapsedMs, duration)
            trace = trace.copy(pauses = trace.pauses + pause)
        }
        pauseWall = null
    }

    fun resume() {
        if (!state.isPaused) return
        closePause()
        boundary = if (state.overtime) {
            monotonicClock() - (state.activeElapsedMs - state.phaseTotalMs)
        } else {
            monotonicClock() + state.remainingMs
        }
        state = state.copy(status = TimerStatus.RUNNING)
    }

    fun toggle(): PhaseCompletion? = when (state.status) {
        TimerStatus.RUNNING -> pause()
        TimerStatus.PAUSED -> { resume(); null }
        TimerStatus.IDLE -> { start(); null }
    }

    fun startOvertime() {
        val completed = offer ?: return
        val now = monotonicClock()
        if (!state.phase.isBreak || now >= offerEnd) {
            clearOffer()
            return
        }
        boundary = offerEnd - OFFER_MS
        trace = completed.trace
        phaseTaskId = completed.taskId
        phaseTaskTitle = completed.taskTitle
        pauseWall = null
        state = state.copy(
            phase = Phase.FOCUS,
            status = TimerStatus.RUNNING,
            phaseStartedAt = completed.startedAtWallMs,
            phaseTotalMs = completed.plannedMs,
            remainingMs = 0,
            activeElapsedMs = completed.plannedMs + now - boundary,
            overtime = true,
            cycleIndex = (state.cycleIndex - 1).coerceAtLeast(0),
        )
        clearOffer()
    }

    private fun clearOffer() {
        offer = null
        if (state.hasOffer) state = state.copy(offerSeconds = 0)
    }

    fun skip(): PhaseCompletion? {
        if (state.continuous || state.overtime) return stop()
        val now = monotonicClock()
        tick(now).completion?.let { return it }
        closePause()
        val result = completion(false, wallClock())
        if (state.phase == Phase.FOCUS) {
            enter(Phase.SHORT_BREAK, state.cycleIndex, !state.isIdle && settings.autoStartBreaks)
        } else {
            finishBreak(!state.isIdle && settings.autoStartFocus)
        }
        return result
    }

    /** 连续模式仅舍弃最后的零头。超时通过原 token 更新已入库的那一个番茄。 */
    fun stop(): PhaseCompletion? {
        val now = monotonicClock()
        val due = tick(now).completion
        if (due != null && !state.continuous) return due
        closePause()
        if (state.overtime) {
            val result = completion(true, wallClock()).copy(extension = true)
            finishFocus(result)
            return result
        }
        if (state.continuous && state.finishedBlocks > 0) {
            val longBreak = state.cycleIndex == 0
            startBreak(longBreak, state.finishedBlocks * state.phaseTotalMs)
            return due
        }
        val abandoned = if (!state.isIdle && !state.continuous) completion(false, wallClock()) else null
        enter(Phase.FOCUS, 0, false)
        state = state.copy(learning = false)
        return abandoned
    }

    fun resetPhase() {
        if (state.overtime || (state.continuous && state.finishedBlocks > 0)) return
        enter(state.phase, state.cycleIndex, false)
    }

    fun setActiveTask(taskId: Long?, title: String?) {
        state = state.copy(activeTaskId = taskId, activeTaskTitle = title)
    }

    fun applySettings(newSettings: AppSettings): Boolean {
        val before = state
        settings = newSettings
        val length = settings.cyclesBeforeLongBreak.coerceIn(1, 12)
        val index = if (state.phase == Phase.LONG_BREAK) length else state.cycleIndex.coerceAtMost(length - 1)
        state = state.copy(cycleLength = length, cycleIndex = index)
        if (state.isIdle && !fixedBreak) {
            val total = settings.durationMsFor(state.phase)
            state = state.copy(
                phaseTotalMs = total,
                remainingMs = total,
                continuous = state.phase == Phase.FOCUS && settings.continuousFocus,
            )
        }
        return before != state
    }

    fun setCompletedPomodorosToday(count: Int): Boolean {
        val safe = count.coerceAtLeast(0)
        if (safe == state.completedPomodorosToday) return false
        state = state.copy(completedPomodorosToday = safe)
        return true
    }

    fun takeBreakWarning(): Boolean {
        val lead = settings.breakWarningSeconds * 1000L
        if (warned || !state.phase.isBreak || !state.isRunning || lead >= state.phaseTotalMs ||
            state.remainingMs !in 1..lead) return false
        warned = true
        return true
    }

    /** 延迟唤醒时每次只产出一个完成事件，调用方逐个持久化，避免跨过多个边界时漏记。 */
    fun tick(nowMono: Long = monotonicClock()): TimerTick {
        val previous = state
        if (offer != null) {
            if (nowMono >= offerEnd) clearOffer()
            else state = state.copy(offerSeconds = ((offerEnd - nowMono + 999) / 1000).toInt())
        }
        if (!state.isRunning) return TimerTick(previous != state)
        val total = state.phaseTotalMs
        if (state.overtime) {
            state = state.copy(activeElapsedMs = total + (nowMono - boundary).coerceAtLeast(0))
            return TimerTick(previous != state)
        }
        val left = (boundary - nowMono).coerceIn(0L, total)
        state = state.copy(remainingMs = left, activeElapsedMs = total - left)
        if (left > 0L) return TimerTick(previous != state)
        val endWall = wallClock() - (nowMono - boundary)
        val result = completion(true, endWall)
        when {
            state.continuous -> {
                // 本次连续计时锁定单番茄时长；下一段沿用单调时间边界，消除回调延迟。
                boundary += total
                val remaining = (boundary - nowMono).coerceIn(0L, total)
                state = state.copy(
                    cycleIndex = (state.cycleIndex + 1) % state.cycleLength,
                    finishedBlocks = state.finishedBlocks + 1,
                    phaseStartedAt = endWall,
                    remainingMs = remaining,
                    activeElapsedMs = total - remaining,
                )
                newTrace(true)
            }
            state.phase == Phase.FOCUS -> {
                val deadline = boundary + OFFER_MS
                finishFocus(result)
                if (nowMono < deadline) {
                    offer = result
                    offerEnd = deadline
                    state = state.copy(offerSeconds = ((deadline - nowMono + 999) / 1000).toInt())
                    if (state.isRunning) {
                        val elapsed = nowMono - (deadline - OFFER_MS)
                        boundary = deadline - OFFER_MS + state.phaseTotalMs
                        state = state.copy(
                            phaseStartedAt = endWall,
                            remainingMs = state.phaseTotalMs - elapsed,
                            activeElapsedMs = elapsed,
                        )
                    }
                }
            }
            else -> finishBreak(settings.autoStartFocus)
        }
        return TimerTick(true, result)
    }

    private fun completion(completed: Boolean, end: Long) = PhaseCompletion(
        phase = state.phase,
        startedAtWallMs = state.phaseStartedAt,
        endedAtWallMs = end.coerceAtLeast(state.phaseStartedAt ?: 0),
        durationMs = state.activeElapsedMs,
        plannedMs = state.phaseTotalMs,
        taskId = phaseTaskId,
        taskTitle = phaseTaskTitle,
        completed = completed,
        trace = trace,
    )

    private fun finishBreak(autoStart: Boolean) {
        val index = if (state.phase == Phase.LONG_BREAK) 0 else state.cycleIndex
        enter(Phase.FOCUS, index, autoStart)
    }

    private fun finishFocus(completed: PhaseCompletion) {
        state = state.copy(cycleIndex = state.cycleIndex + 1)
        startBreak(state.cycleIndex >= state.cycleLength, completed.durationMs)
    }

    private fun startBreak(longBreak: Boolean, creditedMs: Long) {
        val phase = if (longBreak) Phase.LONG_BREAK else Phase.SHORT_BREAK
        val index = if (longBreak) state.cycleLength else state.cycleIndex
        val total = if (settings.proportionalBreak) {
            // 每个完整单位换取一次短休息，超时按相同比例延长；长休息至少取原设时长，再统一封顶。
            val scaled = creditedMs / 1000.0 * settings.shortBreakDurationMs() / state.phaseTotalMs
            val minimum = if (longBreak) settings.longBreakDurationMs() else 60_000L
            (scaled.toLong() * 1000).coerceAtLeast(minimum).coerceAtMost(settings.breakLimitMinutes * 60_000L)
        } else settings.durationMsFor(phase)
        enter(phase, index, settings.autoStartBreaks, total)
        fixedBreak = settings.proportionalBreak
    }

    private fun enter(phase: Phase, index: Int, auto: Boolean, total: Long = settings.durationMsFor(phase)) {
        clearOffer()
        fixedBreak = false
        warned = false
        pauseWall = null
        trace = SessionTrace()
        state = TimerUiState(
            learning = state.learning,
            phase = phase,
            phaseTotalMs = total,
            remainingMs = total,
            cycleIndex = index,
            cycleLength = state.cycleLength,
            activeTaskId = state.activeTaskId,
            activeTaskTitle = state.activeTaskTitle,
            completedPomodorosToday = state.completedPomodorosToday,
            continuous = phase == Phase.FOCUS && settings.continuousFocus,
        )
        if (auto) start()
    }

    fun snapshot(savedWallMs: Long, savedMonoMs: Long): TimerSnapshot {
        val total = state.phaseTotalMs
        val left = if (state.isRunning) (boundary - savedMonoMs).coerceIn(0L, total) else state.remainingMs
        val elapsed = when {
            !state.isRunning -> state.activeElapsedMs
            state.overtime -> total + savedMonoMs - boundary
            else -> total - left
        }
        return TimerSnapshot(
            phase = state.phase,
            status = state.status,
            remainingMs = left,
            phaseTotalMs = total,
            cycleIndex = state.cycleIndex,
            cycleLength = state.cycleLength,
            activeTaskId = state.activeTaskId,
            activeTaskTitle = state.activeTaskTitle,
            phaseStartedAt = state.phaseStartedAt,
            activeElapsedMs = elapsed,
            savedWallMs = savedWallMs,
            savedMonoMs = savedMonoMs,
            trace = trace,
            taskId = phaseTaskId,
            taskTitle = phaseTaskTitle,
            blocks = state.finishedBlocks,
            learning = state.learning,
            overtime = state.overtime,
            offer = offer,
            offerMs = if (offer == null) 0L else (offerEnd - savedMonoMs).coerceAtLeast(0L),
            pauseWall = pauseWall,
            pauseMs = if (pauseWall == null) 0L else savedMonoMs - pauseMono,
            warned = warned,
            fixedBreak = fixedBreak,
            overdueMs = if (state.isRunning && !state.overtime) (savedMonoMs - boundary).coerceAtLeast(0) else 0,
        )
    }

    fun restore(snapshot: TimerSnapshot, nowMono: Long, nowWall: Long): TimerRestore {
        val delta = nowMono - snapshot.savedMonoMs
        val offline = if (delta >= 0) delta else (nowWall - snapshot.savedWallMs).coerceAtLeast(0)
        val length = settings.cyclesBeforeLongBreak.coerceIn(1, 12)
        val total = snapshot.phaseTotalMs.coerceAtLeast(1)
        val idle = snapshot.status == TimerStatus.IDLE
        // 老版本运行中的番茄还没有 token。升级后首次结算前补齐，超时仍合并到同一条记录。
        trace = if (!idle && snapshot.trace.token == null) {
            snapshot.trace.copy(token = UUID.randomUUID().toString())
        } else snapshot.trace
        phaseTaskId = if (snapshot.trace.token == null) snapshot.activeTaskId else snapshot.taskId
        phaseTaskTitle = if (snapshot.trace.token == null) snapshot.activeTaskTitle else snapshot.taskTitle
        pauseWall = snapshot.pauseWall
        pauseMono = nowMono - snapshot.pauseMs - offline
        warned = snapshot.warned
        fixedBreak = snapshot.fixedBreak
        offerEnd = nowMono + snapshot.offerMs - offline
        offer = snapshot.offer.takeIf { offerEnd > nowMono }
        state = TimerUiState(
            phase = snapshot.phase,
            learning = snapshot.learning || !idle,
            status = snapshot.status,
            phaseTotalMs = total,
            remainingMs = snapshot.remainingMs.coerceIn(0L, total),
            cycleLength = length,
            cycleIndex = if (snapshot.phase == Phase.LONG_BREAK) length else snapshot.cycleIndex.coerceIn(0, length - 1),
            activeTaskId = snapshot.activeTaskId,
            activeTaskTitle = snapshot.activeTaskTitle,
            phaseStartedAt = snapshot.phaseStartedAt,
            activeElapsedMs = snapshot.activeElapsedMs,
            continuous = if (idle) snapshot.phase == Phase.FOCUS && settings.continuousFocus else trace.continuous,
            finishedBlocks = snapshot.blocks,
            overtime = snapshot.overtime,
        )
        if (idle) applySettings(settings)
        boundary = if (state.overtime) {
            nowMono - (state.activeElapsedMs - total) - offline
        } else {
            nowMono + state.remainingMs - offline - snapshot.overdueMs
        }
        return TimerRestore(tick(nowMono).completion)
    }

    private companion object {
        const val OFFER_MS = 30_000L
    }
}
