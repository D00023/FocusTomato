package com.focus.tomato.core

import com.focus.tomato.domain.model.AppSettings
import com.focus.tomato.domain.model.Phase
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

    private var settings: AppSettings = initialSettings

    /** 当前阶段真正开始时绑定的任务（阶段开始时从用户选择的任务快照而来）。 */
    private var phaseTaskId: Long? = null
    private var phaseTaskTitle: String? = null

    /** RUNNING 状态下剩余时间归零对应的单调时刻；仅 RUNNING 时有效。 */
    private var runTargetMono: Long = 0L

    /** 对 UI / 通知可见的唯一状态快照。 */
    var state: TimerUiState = TimerUiState(
        phase = Phase.FOCUS,
        status = TimerStatus.IDLE,
        remainingMs = initialSettings.focusDurationMs(),
        phaseTotalMs = initialSettings.focusDurationMs(),
        cycleIndex = 0,
        cycleLength = initialSettings.cyclesBeforeLongBreak.coerceIn(1, 10),
        completedPomodorosToday = 0,
        phaseStartedAt = null,
        activeElapsedMs = 0L,
    )
        private set

    // ---------------------------------------------------------------- 命令

    /**
     * 开始当前阶段。已在 PAUSED 时等同 [resume]（接口契约如此约定），已在 RUNNING 时忽略。
     */
    fun start() {
        when (state.status) {
            TimerStatus.RUNNING -> Unit
            TimerStatus.PAUSED -> resume()
            TimerStatus.IDLE -> {
                val nowMono = monotonicClock()
                val nowWall = wallClock()
                val total = settings.durationMsFor(state.phase)
                val remaining = if (state.remainingMs in 1..total) state.remainingMs else total
                phaseTaskId = state.activeTaskId
                phaseTaskTitle = state.activeTaskTitle
                state = state.copy(
                    status = TimerStatus.RUNNING,
                    remainingMs = remaining,
                    phaseTotalMs = total,
                    phaseStartedAt = nowWall,
                    activeElapsedMs = 0L,
                )
                runTargetMono = nowMono + remaining
            }
        }
    }

    /**
     * 暂停。返回非空表示「暂停的瞬间恰好到点」，已按自然完成处理，调用方需要落库。
     */
    fun pause(): PhaseCompletion? {
        if (state.status != TimerStatus.RUNNING) return null
        val nowMono = monotonicClock()
        val remaining = refreshRemaining(nowMono)
        if (remaining <= 0L) return completeRunningPhase(nowMono)
        state = state.copy(status = TimerStatus.PAUSED)
        return null
    }

    /** 继续暂停中的阶段。非 PAUSED 状态忽略。 */
    fun resume() {
        if (state.status != TimerStatus.PAUSED) return
        val remaining = state.remainingMs.coerceAtLeast(1L)
        if (state.phaseStartedAt == null) state = state.copy(phaseStartedAt = wallClock())
        state = state.copy(status = TimerStatus.RUNNING)
        runTargetMono = monotonicClock() + remaining
    }

    /** RUNNING 暂停、PAUSED 继续、IDLE 开始。返回非空含义同 [pause]。 */
    fun toggle(): PhaseCompletion? = when (state.status) {
        TimerStatus.RUNNING -> pause()
        TimerStatus.PAUSED -> {
            resume()
            null
        }

        TimerStatus.IDLE -> {
            start()
            null
        }
    }

    /**
     * 跳过当前阶段并推进到下一阶段，**不计入**周期番茄数。
     * 返回本次被跳过阶段的事件；若该阶段从未开始（IDLE）则 startedAtWallMs 为 null。
     * IDLE 状态下的跳过只切换阶段、不会自动开始下一阶段（用户没有开始过计时）。
     */
    fun skip(): PhaseCompletion? {
        val nowMono = monotonicClock()
        val nowWall = wallClock()
        val wasRunning = state.status == TimerStatus.RUNNING
        val wasPaused = state.status == TimerStatus.PAUSED
        if (wasRunning) {
            val remaining = refreshRemaining(nowMono)
            // 恰好在跳过瞬间到点：按自然完成处理，避免吞掉一个完整番茄。
            if (remaining <= 0L) return completeRunningPhase(nowMono)
        }
        val completion = buildCompletion(completed = false, endedAtWallMs = nowWall)
        transitionAfterEnd(
            completed = false,
            nowMono = nowMono,
            nowWall = nowWall,
            forceIdle = !wasRunning && !wasPaused,
        )
        return completion
    }

    /**
     * 结束整个计时，回到全新的 FOCUS / IDLE 状态。周期进度清零，任务绑定保留（用户下次继续用）。
     * 返回未开始的阶段（IDLE 直接 stop）返回 null。
     */
    fun stop(): PhaseCompletion? {
        val nowMono = monotonicClock()
        val nowWall = wallClock()
        if (state.status == TimerStatus.RUNNING) refreshRemaining(nowMono)
        val completion = buildCompletion(completed = false, endedAtWallMs = nowWall)
        phaseTaskId = null
        phaseTaskTitle = null
        val focusTotal = settings.durationMsFor(Phase.FOCUS)
        state = state.copy(
            phase = Phase.FOCUS,
            status = TimerStatus.IDLE,
            remainingMs = focusTotal,
            phaseTotalMs = focusTotal,
            cycleIndex = 0,
            phaseStartedAt = null,
            activeElapsedMs = 0L,
        )
        return completion.takeIf { it.startedAtWallMs != null }
    }

    /** 把当前阶段重置为完整时长并停在 IDLE；保留周期进度与关联任务。 */
    fun resetPhase() {
        val total = settings.durationMsFor(state.phase)
        phaseTaskId = null
        phaseTaskTitle = null
        state = state.copy(
            status = TimerStatus.IDLE,
            remainingMs = total,
            phaseTotalMs = total,
            phaseStartedAt = null,
            activeElapsedMs = 0L,
        )
    }

    /** 绑定 / 解绑任务。只影响之后开始的阶段，进行中的阶段沿用开始时绑定的任务。 */
    fun setActiveTask(taskId: Long?, title: String?) {
        state = state.copy(activeTaskId = taskId, activeTaskTitle = title)
    }

    /**
     * 应用新的用户设置。返回状态是否发生变化（调用方据此决定是否重发 / 落快照）。
     *
     * 时长变更对「进行中 / 已暂停 / 已开始过的阶段」**不追溯**，只影响下一次进入该阶段；
     * 停在 IDLE 且从未开始的阶段则立即展示新时长（用户改完设置马上能看到）。
     */
    fun applySettings(newSettings: AppSettings): Boolean {
        val previous = state
        settings = newSettings
        val length = newSettings.cyclesBeforeLongBreak.coerceIn(1, 10)
        val maxCycleIndex = if (state.phase == Phase.LONG_BREAK) length else (length - 1).coerceAtLeast(0)
        var next = state.copy(
            cycleLength = length,
            cycleIndex = state.cycleIndex.coerceIn(0, maxCycleIndex),
        )
        val notStartedYet = next.status == TimerStatus.IDLE &&
            next.phaseStartedAt == null &&
            next.activeElapsedMs == 0L
        if (notStartedYet) {
            val total = newSettings.durationMsFor(next.phase)
            next = next.copy(phaseTotalMs = total, remainingMs = total)
        }
        state = next
        return state != previous
    }

    /** 更新「今日已完成番茄数」，数据源为 [com.focus.tomato.domain.repository.SessionRepository]。 */
    fun setCompletedPomodorosToday(count: Int): Boolean {
        val safeCount = count.coerceAtLeast(0)
        if (state.completedPomodorosToday == safeCount) return false
        state = state.copy(completedPomodorosToday = safeCount)
        return true
    }

    // ---------------------------------------------------------------- 推进

    /**
     * 时间推进。返回是否需要重发状态；到点时会推进阶段并返回 [PhaseCompletion]。
     * 注入 [nowMono] 便于测试与统一时钟源（生产环境传 `SystemClock.elapsedRealtime()`）。
     */
    fun tick(nowMono: Long = monotonicClock()): TimerTick {
        if (state.status != TimerStatus.RUNNING) return TimerTick(stateChanged = false)
        if (nowMono < runTargetMono) {
            val previousRemaining = state.remainingMs
            val remaining = runTargetMono - nowMono
            if (remaining == previousRemaining) return TimerTick(stateChanged = false)
            val consumed = (previousRemaining - remaining).coerceAtLeast(0L)
            state = state.copy(
                remainingMs = remaining,
                activeElapsedMs = state.activeElapsedMs + consumed,
            )
            return TimerTick(stateChanged = true)
        }
        return TimerTick(stateChanged = true, completion = completeRunningPhase(nowMono))
    }

    /** 把 RUNNING 状态按目标时刻重算到当前时刻，返回重算后的剩余毫秒。 */
    private fun refreshRemaining(nowMono: Long): Long {
        val remaining = (runTargetMono - nowMono).coerceAtLeast(0L)
        if (remaining != state.remainingMs) {
            val consumed = (state.remainingMs - remaining).coerceAtLeast(0L)
            state = state.copy(
                remainingMs = remaining,
                activeElapsedMs = state.activeElapsedMs + consumed,
            )
        }
        return remaining
    }

    /** 自然到点：补齐实际专注时长，产出完成事件并推进到下一阶段。 */
    private fun completeRunningPhase(nowMono: Long): PhaseCompletion {
        val nowWall = wallClock()
        val total = state.phaseTotalMs.coerceAtLeast(1L)
        state = state.copy(remainingMs = 0L, activeElapsedMs = total)
        val completion = buildCompletion(completed = true, endedAtWallMs = nowWall)
        transitionAfterEnd(completed = true, nowMono = nowMono, nowWall = nowWall)
        return completion
    }

    private fun buildCompletion(completed: Boolean, endedAtWallMs: Long): PhaseCompletion =
        PhaseCompletion(
            phase = state.phase,
            startedAtWallMs = state.phaseStartedAt,
            endedAtWallMs = endedAtWallMs,
            durationMs = state.activeElapsedMs.coerceIn(0L, state.phaseTotalMs.coerceAtLeast(0L)),
            plannedMs = state.phaseTotalMs.coerceAtLeast(0L),
            taskId = phaseTaskId,
            taskTitle = phaseTaskTitle,
            completed = completed,
        )

    /**
     * 阶段结束后的推进规则：
     * - FOCUS 自然完成：cycleIndex + 1；达到 cycleLength → LONG_BREAK（一个完整周期结束），
     *   否则 SHORT_BREAK。跳过的 FOCUS 不计周期，进入 SHORT_BREAK。
     * - SHORT_BREAK 结束：回到 FOCUS，周期进度不变。
     * - LONG_BREAK 结束：回到 FOCUS，并开启新周期（cycleIndex 归零）。
     * 下一阶段是否自动开始由 autoStartBreaks / autoStartFocus 决定。
     */
    private fun transitionAfterEnd(
        completed: Boolean,
        nowMono: Long,
        nowWall: Long,
        forceIdle: Boolean = false,
    ) {
        val length = state.cycleLength.coerceAtLeast(1)
        var nextPhase: Phase
        var nextCycleIndex: Int
        when (state.phase) {
            Phase.FOCUS -> {
                if (completed) {
                    val completedCount = state.cycleIndex + 1
                    if (completedCount >= length) {
                        nextPhase = Phase.LONG_BREAK
                        nextCycleIndex = length
                    } else {
                        nextPhase = Phase.SHORT_BREAK
                        nextCycleIndex = completedCount
                    }
                } else {
                    nextPhase = Phase.SHORT_BREAK
                    nextCycleIndex = state.cycleIndex.coerceIn(0, (length - 1).coerceAtLeast(0))
                }
            }

            Phase.SHORT_BREAK -> {
                nextPhase = Phase.FOCUS
                nextCycleIndex = state.cycleIndex.coerceIn(0, (length - 1).coerceAtLeast(0))
            }

            Phase.LONG_BREAK -> {
                nextPhase = Phase.FOCUS
                nextCycleIndex = 0
            }
        }
        val autoStart = !forceIdle &&
            if (nextPhase.isBreak) settings.autoStartBreaks else settings.autoStartFocus
        beginPhase(nextPhase, nextCycleIndex, autoStart, nowMono, nowWall)
    }

    /** 进入一个新阶段；autoStart 为真时立即开始倒计时。 */
    private fun beginPhase(
        phase: Phase,
        cycleIndex: Int,
        autoStart: Boolean,
        nowMono: Long,
        nowWall: Long,
    ) {
        val total = settings.durationMsFor(phase)
        phaseTaskId = state.activeTaskId
        phaseTaskTitle = state.activeTaskTitle
        state = state.copy(
            phase = phase,
            status = if (autoStart) TimerStatus.RUNNING else TimerStatus.IDLE,
            remainingMs = total,
            phaseTotalMs = total,
            cycleIndex = cycleIndex,
            phaseStartedAt = if (autoStart) nowWall else null,
            activeElapsedMs = 0L,
        )
        if (autoStart) runTargetMono = nowMono + total
    }

    // ---------------------------------------------------------------- 恢复

    /**
     * 生成当前状态的可持久化快照（[savedWallMs] / [savedMonoMs] 由调用方给出保存时刻）。
     *
     * RUNNING 时按调用方给的单调时刻现算剩余时间，而不是直接抄 [state]：
     * state 里的 remainingMs 最多会有 200ms 的 tick 延迟，直接用会让恢复后的时间偏多。
     * 同时反推 activeElapsed，保证「remaining + activeElapsed = phaseTotal」这个不变量，
     * 恢复时再加上保存至今的流逝即可精确还原。
     */
    fun snapshot(savedWallMs: Long, savedMonoMs: Long): TimerSnapshot {
        val running = state.status == TimerStatus.RUNNING
        val total = state.phaseTotalMs.coerceAtLeast(0L)
        val remaining = if (running) (runTargetMono - savedMonoMs).coerceAtLeast(0L) else state.remainingMs
        val activeElapsed = if (running) (total - remaining).coerceIn(0L, total) else state.activeElapsedMs
        return TimerSnapshot(
            phase = state.phase,
            status = state.status,
            remainingMs = remaining,
            phaseTotalMs = state.phaseTotalMs,
            cycleIndex = state.cycleIndex,
            cycleLength = state.cycleLength,
            activeTaskId = state.activeTaskId,
            activeTaskTitle = state.activeTaskTitle,
            phaseStartedAt = state.phaseStartedAt,
            activeElapsedMs = activeElapsed,
            savedWallMs = savedWallMs,
            savedMonoMs = savedMonoMs,
        )
    }

    /**
     * 从快照恢复（进程被杀 / 设备重启后打开 App）。
     *
     * 若快照为 RUNNING，先补算「保存时刻到现在的已流逝时间」：
     * - 优先用 `elapsedRealtime` 差值：它是单调时钟且包含深睡时间，进程被回收（未重启）时最准确；
     * - 若差值为负（设备重启过，单调时钟归零），回退到墙钟差值。
     * 若剩余时间被耗尽，说明期间已经结束：按自然完成处理（调用方据返回事件补录会话并推进阶段）。
     */
    fun restore(
        snapshot: TimerSnapshot,
        nowMono: Long = monotonicClock(),
        nowWall: Long = wallClock(),
    ): TimerRestore {
        val length = settings.cyclesBeforeLongBreak.coerceIn(1, 10)
        val cycleIndex = normalizedCycleIndex(snapshot.phase, snapshot.cycleIndex, length)
        return when (snapshot.status) {
            TimerStatus.IDLE -> {
                phaseTaskId = null
                phaseTaskTitle = null
                val total = settings.durationMsFor(snapshot.phase)
                state = state.copy(
                    phase = snapshot.phase,
                    status = TimerStatus.IDLE,
                    remainingMs = total,
                    phaseTotalMs = total,
                    cycleIndex = cycleIndex,
                    cycleLength = length,
                    activeTaskId = snapshot.activeTaskId,
                    activeTaskTitle = snapshot.activeTaskTitle,
                    phaseStartedAt = null,
                    activeElapsedMs = 0L,
                )
                TimerRestore()
            }

            TimerStatus.PAUSED -> {
                phaseTaskId = snapshot.activeTaskId
                phaseTaskTitle = snapshot.activeTaskTitle
                state = state.copy(
                    phase = snapshot.phase,
                    status = TimerStatus.PAUSED,
                    remainingMs = snapshot.remainingMs.coerceAtLeast(0L),
                    phaseTotalMs = snapshot.phaseTotalMs.coerceAtLeast(1L),
                    cycleIndex = cycleIndex,
                    cycleLength = length,
                    activeTaskId = snapshot.activeTaskId,
                    activeTaskTitle = snapshot.activeTaskTitle,
                    phaseStartedAt = snapshot.phaseStartedAt,
                    activeElapsedMs = snapshot.activeElapsedMs.coerceAtLeast(0L),
                )
                TimerRestore()
            }

            TimerStatus.RUNNING -> restoreRunning(snapshot, cycleIndex, length, nowMono, nowWall)
        }
    }

    private fun restoreRunning(
        snapshot: TimerSnapshot,
        cycleIndex: Int,
        length: Int,
        nowMono: Long,
        nowWall: Long,
    ): TimerRestore {
        val elapsed = elapsedSinceSnapshot(snapshot, nowMono, nowWall)
        val remaining = snapshot.remainingMs - elapsed
        if (remaining > 0L) {
            val startedAt = snapshot.phaseStartedAt
                ?: (nowWall - snapshot.activeElapsedMs - elapsed).coerceAtLeast(0L)
            phaseTaskId = snapshot.activeTaskId
            phaseTaskTitle = snapshot.activeTaskTitle
            state = state.copy(
                phase = snapshot.phase,
                status = TimerStatus.RUNNING,
                remainingMs = remaining,
                phaseTotalMs = snapshot.phaseTotalMs.coerceAtLeast(1L),
                cycleIndex = cycleIndex,
                cycleLength = length,
                activeTaskId = snapshot.activeTaskId,
                activeTaskTitle = snapshot.activeTaskTitle,
                phaseStartedAt = startedAt,
                activeElapsedMs = (snapshot.activeElapsedMs + elapsed)
                    .coerceIn(0L, snapshot.phaseTotalMs.coerceAtLeast(1L)),
            )
            runTargetMono = nowMono + remaining
            return TimerRestore()
        }
        // 离线期间已经到点：按自然完成处理，并推进到现在（用户回来即看到下一阶段）。
        val startedAt = snapshot.phaseStartedAt
            ?: (snapshot.savedWallMs - snapshot.activeElapsedMs - snapshot.remainingMs).coerceAtLeast(0L)
        val endedAt = (snapshot.savedWallMs + snapshot.remainingMs).coerceAtLeast(startedAt)
        val planned = snapshot.phaseTotalMs.coerceAtLeast(1L)
        val fullDuration = (snapshot.activeElapsedMs + snapshot.remainingMs).coerceIn(0L, planned)
        phaseTaskId = snapshot.activeTaskId
        phaseTaskTitle = snapshot.activeTaskTitle
        state = state.copy(
            phase = snapshot.phase,
            status = TimerStatus.RUNNING,
            remainingMs = 0L,
            phaseTotalMs = planned,
            cycleIndex = cycleIndex,
            cycleLength = length,
            activeTaskId = snapshot.activeTaskId,
            activeTaskTitle = snapshot.activeTaskTitle,
            phaseStartedAt = startedAt,
            activeElapsedMs = fullDuration,
        )
        val completion = PhaseCompletion(
            phase = snapshot.phase,
            startedAtWallMs = startedAt,
            endedAtWallMs = endedAt,
            durationMs = fullDuration,
            plannedMs = planned,
            taskId = snapshot.activeTaskId,
            taskTitle = snapshot.activeTaskTitle,
            completed = true,
        )
        transitionAfterEnd(completed = true, nowMono = nowMono, nowWall = nowWall)
        return TimerRestore(completion)
    }

    /**
     * 快照保存至今的流逝毫秒。elapsedRealtime 含深睡且单调，未重启的进程重建最准；
     * 设备重启后它归零甚至比保存值小，此时回退到墙钟差（墙钟被用户改动时只能近似，属可接受折中）。
     */
    private fun elapsedSinceSnapshot(snapshot: TimerSnapshot, nowMono: Long, nowWall: Long): Long {
        val monoDelta = nowMono - snapshot.savedMonoMs
        if (monoDelta >= 0L) return monoDelta
        return (nowWall - snapshot.savedWallMs).coerceAtLeast(0L)
    }

    private fun normalizedCycleIndex(phase: Phase, raw: Int, length: Int): Int =
        if (phase == Phase.LONG_BREAK) raw.coerceIn(0, length) else raw.coerceIn(0, (length - 1).coerceAtLeast(0))
}