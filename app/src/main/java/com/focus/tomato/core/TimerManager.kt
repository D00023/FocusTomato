package com.focus.tomato.core

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import com.focus.tomato.TomatoApp
import com.focus.tomato.domain.Timer
import com.focus.tomato.domain.model.AppSettings
import com.focus.tomato.domain.model.FocusSession
import com.focus.tomato.domain.model.Phase
import com.focus.tomato.domain.model.TimerStatus
import com.focus.tomato.domain.model.TimerUiState
import com.focus.tomato.domain.repository.SessionRepository
import com.focus.tomato.domain.repository.SettingsRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.abs

/**
 * 计时器总控（单例，由 [com.focus.tomato.AppContainer] 持有）。
 *
 * 分层职责：
 * - [TimerEngine]：纯 Kotlin 状态机，负责所有计时/周期推进逻辑，可 JVM 单测；
 * - 本类：Android 侧编排 —— 收集设置与统计、驱动 tick、持久化/恢复快照、
 *   落库计时会话、提示音/振动、拉起前台服务、调度阶段结束兜底闹钟；
 * - [TimerService]：前台服务 + 通知 + 锁屏期间的唤醒锁；
 * - [PhaseAlarmScheduler]/[PhaseAlarmReceiver]：进程被系统冻结/回收时的结束提醒兜底。
 *
 * 线程模型：所有对 [TimerEngine] 的访问都在 [scope]（主线程）上串行化；
 * 数据库操作通过带 `suspend` 的仓库在 IO 上执行，绝不阻塞计时。
 * 对外命令（[start]/[pause]...）都是「投递到主线程协程 + 初始化屏障」，因此
 * 即使 UI 在初始化完成前就点了开始也不会丢命令。
 */
class TimerManager(
    context: Context,
    private val settingsRepository: SettingsRepository,
    private val sessionRepository: SessionRepository,
) : Timer {

    private val appContext: Context = context.applicationContext

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val engine = TimerEngine(
        initialSettings = AppSettings.DEFAULTS,
        monotonicClock = { SystemClock.elapsedRealtime() },
        wallClock = { System.currentTimeMillis() },
    )

    private val snapshotStore = TimerSnapshotStore(appContext)
    private val soundPlayer = SoundPlayer(appContext)

    private val _state = MutableStateFlow(engine.state)
    override val state: StateFlow<TimerUiState> = _state.asStateFlow()

    /** 初始化屏障：快照恢复 / 设置加载完成前，命令与前台服务都先等它。 */
    private val readyToken = CompletableDeferred<Unit>()

    /** 串行化「改引擎状态 + 落快照 + 落库」这组动作。 */
    private val commandMutex = Mutex()

    /** 串行化会话落库与崩溃补录，避免重复记录。 */
    private val recordMutex = Mutex()

    @Volatile
    private var currentSettings: AppSettings = AppSettings.DEFAULTS

    /** 已落快照但尚未完成落库的完成事件（崩溃后可补录）。 */
    @Volatile
    private var pendingCompletion: PhaseCompletion? = null

    @Volatile
    private var lastSnapshotMono = 0L

    /** 已向 AlarmManager 注册的阶段结束时刻（墙钟）；0 表示当前没有闹钟。 */
    private var scheduledAlarmAt = 0L

    init {
        scope.launch { initialize() }
    }

    // ------------------------------------------------------------ Timer 接口

    override fun start() = launchCommand(recordCompletion = true) {
        engine.start()
        null
    }

    override fun startOvertime() = launchCommand(recordCompletion = false) {
        engine.startOvertime()
        null
    }

    override fun pause() = launchCommand(recordCompletion = true) { engine.pause() }

    override fun resume() = launchCommand(recordCompletion = true) {
        engine.resume()
        null
    }

    override fun toggle() = launchCommand(recordCompletion = true) { engine.toggle() }

    override fun skip() = launchCommand(recordCompletion = true) { engine.skip() }

    override fun stop() = launchCommand(recordCompletion = false) { engine.stop() }

    override fun resetPhase() = launchCommand(recordCompletion = false) {
        engine.resetPhase()
        null
    }

    override fun setActiveTask(taskId: Long?, title: String?) = launchCommand(recordCompletion = false) {
        engine.setActiveTask(taskId, title)
        null
    }

    /** 前台服务在监听状态前等待初始化完成（避免恢复期间闪出错误通知）。 */
    internal suspend fun awaitReady() {
        readyToken.await()
    }

    // ------------------------------------------------------------ 命令执行

    /**
     * 统一命令通道：等初始化完成 → 串行执行 → 发布状态 → 落快照 → 处理完成事件 → 维护前台服务。
     * @param recordCompletion 阶段结束事件是否要落库（自然完成/暂停临界/跳过为 true，stop 为 false）。
     */
    private fun launchCommand(recordCompletion: Boolean, command: () -> PhaseCompletion?) {
        scope.launch {
            readyToken.await()
            commandMutex.withLock {
                if (engine.state.continuous && engine.state.isRunning) advanceTimer()
                val completion = try {
                    command()
                } catch (t: Throwable) {
                    Log.e(TAG, "计时命令执行失败", t)
                    null
                }
                publish()
                if (completion != null && (recordCompletion || completion.completed)) {
                    persistSnapshot(blocking = true, pending = completion)
                    handleCompletion(completion, dedupe = false)
                } else {
                    persistSnapshot(blocking = true, pending = null)
                }
                if (completion != null) {
                    // 自然完成后引擎可能已按 autoStart 规则自动开始下一阶段
                    syncForegroundService()
                } else if (needsService(engine.state)) {
                    // RUNNING / PAUSED 都保持计时前台服务（暂停时圆球仍可在后台显示与控制）。
                    syncForegroundService()
                }
            }
        }
    }

    private fun publish() {
        val state = engine.state
        _state.value = state
        syncPhaseAlarm(state)
    }

    /**
     * 阶段结束兜底闹钟：RUNNING 时按「当前墙钟 + 剩余时间」注册系统闹钟，
     * 暂停 / 空闲 / 阶段完成时取消。RUNNING 期间每次 publish 都会调用，但只有结束时刻
     * 变化超过容差（如暂停后恢复、设置变更、恢复快照）才会真正重排，避免频繁注册。
     */
    private fun syncPhaseAlarm(state: TimerUiState) {
        if (state.isRunning && state.remainingMs > 0L && !state.continuous) {
            val triggerAt = System.currentTimeMillis() + state.remainingMs
            if (abs(triggerAt - scheduledAlarmAt) > ALARM_RESCHEDULE_TOLERANCE_MS) {
                if (PhaseAlarmScheduler.schedule(appContext, triggerAt, state.phase, state.activeTaskTitle)) {
                    scheduledAlarmAt = triggerAt
                }
            }
        } else if (scheduledAlarmAt != 0L) {
            PhaseAlarmScheduler.cancel(appContext)
            scheduledAlarmAt = 0L
        }
    }

    // ------------------------------------------------------------ 初始化与恢复

    private suspend fun initialize() {
        try {
            // 1) 设置：决定各阶段时长与自动开始规则，必须先于快照恢复。
            val settings = runCatching { settingsRepository.current() }
                .onFailure { Log.w(TAG, "读取设置失败，使用默认设置", it) }
                .getOrDefault(AppSettings.DEFAULTS)
            currentSettings = settings
            engine.applySettings(settings)

            // 2) 上次崩溃留下的待补录事件（写库前落盘，用于崩溃兜底）。
            val pending = runCatching { snapshotStore.readPending() }
                .onFailure { Log.w(TAG, "读取待补录会话失败", it) }
                .getOrNull()

            // 3) 状态快照：RUNNING 时用单调/墙钟差补算离线期间流逝的时间。
            val snapshot = runCatching { snapshotStore.readSnapshot() }
                .onFailure { Log.w(TAG, "读取计时快照失败", it) }
                .getOrNull()
            var restoredCompletion: PhaseCompletion? = null
            if (snapshot != null) {
                restoredCompletion = runCatching {
                    engine.restore(snapshot, SystemClock.elapsedRealtime(), System.currentTimeMillis()).completion
                }.onFailure { Log.w(TAG, "恢复计时快照失败", it) }.getOrNull()
            }
            publish()
            Log.i(
                TAG,
                "计时器初始化：恢复=${snapshot != null} 阶段=${engine.state.phase} 状态=${engine.state.status} " +
                    "剩余=${engine.state.remainingMs}ms 补录=${pending != null} 离线完成=${restoredCompletion != null}",
            )

            // 4) 补录崩溃遗留事件；再补录「离线期间已结束」的完成事件（去重，避免重复写库）。
            if (pending != null) {
                handleCompletion(pending, dedupe = true, nextPending = restoredCompletion)
            }
            if (restoredCompletion != null) {
                persistSnapshot(blocking = true, pending = restoredCompletion)
                handleCompletion(restoredCompletion, dedupe = true)
            }

            // 5) 今日完成数种子（统计流稍后还会持续刷新）。
            runCatching { sessionRepository.todayPomodoroCount() }
                .onSuccess { if (engine.setCompletedPomodorosToday(it)) publish() }
                .onFailure { Log.w(TAG, "读取今日番茄数失败", it) }

            publish()
            persistSnapshot(blocking = true, pending = null)

            // 6) 恢复出来的 RUNNING / PAUSED 状态要重新拉起前台服务（由 Activity 冷启动时允许）。
            //    暂停也保持前台服务，这样待机圆球不会出现、暂停中的圆球也能在后台显示并继续。
            if (needsService(engine.state)) {
                syncForegroundService()
            }
        } catch (t: Throwable) {
            Log.e(TAG, "计时器初始化失败，回退默认状态", t)
        } finally {
            readyToken.complete(Unit)
        }
        startCollectors()
    }

    private fun startCollectors() {
        // 设置变化：时长变更对进行中的阶段不追溯（引擎内部处理），只影响下一次。
        scope.launch {
            settingsRepository.settings
                .catch { t -> Log.w(TAG, "设置流异常", t) }
                .collect { settings ->
                    commandMutex.withLock {
                        val changed = settings.floatingOrbEnabled != currentSettings.floatingOrbEnabled
                        currentSettings = settings
                        if (changed && engine.state.isIdle && engine.state.learning) syncForegroundService()
                        if (engine.applySettings(settings)) {
                            publish()
                            persistSnapshot(blocking = false, pending = pendingCompletion)
                        }
                    }
                }
        }
        // 统计变化：刷新今日完成番茄数（完成后仓库会立刻发布新统计）。
        scope.launch {
            sessionRepository.stats
                .catch { t -> Log.w(TAG, "统计流异常", t) }
                .collect { stats ->
                    if (engine.setCompletedPomodorosToday(stats.todayPomodoros)) {
                        publish()
                    }
                }
        }
        startTicking()
    }

    // ------------------------------------------------------------ tick 循环

    /** 待机或暂停期间挂起，30 秒选择窗口仍按真实时间推进。 */
    private fun startTicking() {
        scope.launch {
            while (true) {
                state.first { it.isRunning || it.hasOffer }
                delay(nextTickInterval())
                commandMutex.withLock { advanceTimer() }
            }
        }
    }

    private suspend fun advanceTimer() {
        do {
            val now = SystemClock.elapsedRealtime()
            val hadOffer = engine.state.hasOffer
            val tick = engine.tick(now)
            val event = tick.completion
            if (tick.stateChanged) publish()
            if (event != null) {
                persistSnapshot(blocking = true, pending = event)
                handleCompletion(event, dedupe = false)
                syncForegroundService()
            } else if (engine.takeBreakWarning()) {
                persistSnapshot(blocking = true, pending = null)
                if (currentSettings.soundEnabled) soundPlayer.play(currentSettings.soundId)
                if (currentSettings.vibrationEnabled) soundPlayer.vibrate(engine.state.phase)
            } else if ((hadOffer && !engine.state.hasOffer) ||
                now - lastSnapshotMono >= PERIODIC_SNAPSHOT_INTERVAL_MS) {
                persistSnapshot(blocking = false, pending = null)
            }
        } while (event != null && engine.state.continuous && engine.state.remainingMs == 0L)
    }

    // ------------------------------------------------------------ 会话落库

    /**
     * 处理一次阶段结束：
     * 1. 取消阶段结束兜底闹钟，并记录「已处理」（供闹钟接收器去重）；
     * 2. 插入 [FocusSession]（自然完成 completed=true，跳过 completed=false，时长取实际已进行时间）；
     * 3. 事务内更新关联任务，超时仅延长原记录；
     * 4. 自然完成时播放提示音/振动（尊重设置；若系统闹钟已提醒过则不重复响铃）；
     * 5. 刷新今日完成番茄数；
     * 6. 清除待补录标记并落快照，再为可能自动开始的下一阶段重新调度闹钟。
     *
     * @param dedupe 恢复/补录路径传 true：先查最近会话是否已存在（崩溃发生在写库前后之间）。
     */
    private suspend fun handleCompletion(completion: PhaseCompletion, dedupe: Boolean, nextPending: PhaseCompletion? = null) {
        val startedAt = completion.startedAtWallMs
        if (startedAt == null) {
            // 阶段从未真正开始（纯 IDLE 状态跳转），没有会话可记录。
            pendingCompletion = null
            persistSnapshot(blocking = true, pending = null)
            return
        }
        recordMutex.withLock {
            // 无论走正常路径还是补录路径，都先取消兜底闹钟并记录已处理，避免重复提醒。
            scheduledAlarmAt = 0L
            PhaseAlarmScheduler.cancel(appContext)
            PhaseAlarmScheduler.markCompletionHandled(appContext)

            if (dedupe && completion.trace.token == null && isAlreadyRecorded(completion, startedAt)) {
                Log.i(TAG, "会话已存在，跳过补录: ${completion.sessionKey}")
                persistSnapshot(blocking = true, pending = nextPending)
                syncPhaseAlarm(engine.state)
                return
            }
            // 结束提醒：前台只播应用内提示音；后台时发系统通知（否则用户切走后就「没有提醒」）；
            // 若系统兜底闹钟已经为这次结束发过提醒，则不再重复。
            val completionAgeMs = System.currentTimeMillis() - completion.endedAtWallMs
            if (completion.completed && !completion.extension &&
                completion.trace.continuous && currentSettings.milestoneAlert &&
                completionAgeMs in 0..2_000L) {
                playCompletionFeedback(Phase.FOCUS)
            }
            if (completion.completed && !completion.extension && !completion.trace.continuous &&
                completionAgeMs <= FRESH_COMPLETION_WINDOW_MS) {
                val reminderAlreadyDelivered =
                    PhaseAlarmScheduler.wasReminderDeliveredFor(appContext, completion.endedAtWallMs)
                if (!reminderAlreadyDelivered) {
                    val appInForeground = (appContext as? TomatoApp)?.isAppInForeground == true
                    if (appInForeground) {
                        playCompletionFeedback(completion.phase)
                    } else {
                        val withAlert = currentSettings.soundEnabled || currentSettings.vibrationEnabled
                        val posted = PhaseCompletionNotifier.post(
                            context = appContext,
                            phase = completion.phase,
                            taskTitle = completion.taskTitle,
                            withAlert = withAlert,
                        )
                        if (posted) {
                            PhaseAlarmScheduler.markReminderDelivered(appContext, completion.endedAtWallMs)
                        } else {
                            // 通知发不出去（权限关闭等）时仍尽量用应用内声音提醒。
                            playCompletionFeedback(completion.phase)
                        }
                    }
                }
            }
            val session = FocusSession(
                taskId = completion.taskId,
                taskTitle = completion.taskTitle,
                phase = completion.phase,
                startedAt = startedAt,
                endedAt = completion.endedAtWallMs.coerceAtLeast(startedAt),
                durationMs = completion.durationMs.coerceAtLeast(0L),
                plannedMs = completion.plannedMs.coerceAtLeast(0L),
                completed = completion.completed,
                trace = completion.trace,
            )
            // 完成成绩和任务进度由同一个数据库事务写入。失败时保留补录标记并退避重试。
            var retryMs = 1_000L
            while (true) {
                try {
                    sessionRepository.insert(session)
                    break
                } catch (e: android.database.sqlite.SQLiteException) {
                    Log.e(TAG, "保存失败，稍后重试", e)
                    delay(retryMs)
                    retryMs = (retryMs * 2).coerceAtMost(30_000L)
                }
            }
            refreshTodayPomodoros()
            persistSnapshot(blocking = true, pending = nextPending)
            // 完成后引擎可能已自动开始下一阶段（autoStartBreaks / autoStartFocus），补排下一阶段闹钟。
            syncPhaseAlarm(engine.state)
        }
    }

    private suspend fun isAlreadyRecorded(completion: PhaseCompletion, startedAt: Long): Boolean =
        runCatching {
            sessionRepository.recentSessions.first().any { session ->
                session.phase == completion.phase &&
                    session.startedAt == startedAt &&
                    session.plannedMs == completion.plannedMs &&
                    session.completed == completion.completed
            }
        }.onFailure { Log.w(TAG, "查询最近会话失败，按未记录处理", it) }
            .getOrDefault(false)

    private suspend fun refreshTodayPomodoros() {
        runCatching { sessionRepository.todayPomodoroCount() }
            .onSuccess { count ->
                if (engine.setCompletedPomodorosToday(count)) {
                    publish()
                }
            }
            .onFailure { Log.w(TAG, "刷新今日番茄数失败", it) }
    }

    private fun playCompletionFeedback(phase: Phase) {
        val settings = currentSettings
        if (settings.soundEnabled) {
            soundPlayer.play(settings.soundId)
        }
        if (settings.vibrationEnabled) {
            soundPlayer.vibrate(phase)
        }
    }

    // ------------------------------------------------------------ 快照持久化

    /**
     * 落盘当前状态快照。[pending] 非空时同时写入待补录标记（写库前调用），
     * 写完库后再以 null 调用一次清除。
     */
    private fun persistSnapshot(blocking: Boolean, pending: PhaseCompletion?) {
        try {
            val nowMono = SystemClock.elapsedRealtime()
            val nowWall = System.currentTimeMillis()
            // 没真正开始的阶段不产生补录事件，无需写 pending 键。
            val effectivePending = pending?.takeIf { it.startedAtWallMs != null }
            snapshotStore.write(engine.snapshot(nowWall, nowMono), effectivePending, blocking)
            pendingCompletion = effectivePending
            lastSnapshotMono = nowMono
        } catch (t: Throwable) {
            Log.w(TAG, "保存计时快照失败", t)
        }
    }

    // ------------------------------------------------------------ 前台服务

    /**
     * 计时会话活动（RUNNING / PAUSED）时确保计时前台服务存活：锁屏后计时继续、计时通知常驻，
     * 并且后台倒计时圆球也由该服务承载（v1.2.8 起不再单独启动浮窗服务）。IDLE 时返回，
     * 服务会在观察到 IDLE 后自行移除通知并停止。
     */
    internal fun needsService(state: TimerUiState): Boolean =
        !state.isIdle || state.hasOffer || (state.learning && currentSettings.floatingOrbEnabled &&
            android.provider.Settings.canDrawOverlays(appContext))

    private fun syncForegroundService() {
        if (!needsService(engine.state)) return
        val intent = Intent(appContext, TimerService::class.java)
        try {
            if (TimerService.isRunning) {
                // 服务已在运行：用普通 startService 刷新即可，规避后台启动 FGS 的限制。
                appContext.startService(intent)
            } else {
                ContextCompat.startForegroundService(appContext, intent)
            }
        } catch (t: Throwable) {
            // Android 12+ 后台启动前台服务受限时可能抛 ForegroundServiceStartNotAllowedException。
            // 计时逻辑本身不依赖服务存活，这里只记日志，绝不让用户操作崩溃。
            Log.w(TAG, "启动前台计时服务失败（后台启动限制/通知权限），计时仍基于单调时钟保持准确，仅通知暂不可见", t)
        }
    }

    /** RUNNING 用 200ms 保证精度；IDLE / PAUSED 不耗时间，放宽到 1s 省电。 */
    private fun nextTickInterval(): Long {
        val current = engine.state
        if (current.isRunning && (appContext as? TomatoApp)?.isAppInForeground == true) return TICK_INTERVAL_MS
        if (current.isRunning && !current.overtime) return current.remainingMs.coerceIn(1L, 1_000L)
        return 1_000L
    }

    /**
     * 强制重排阶段结束兜底闹钟。
     *
     * 用于「精确闹钟权限被用户打开」或应用回到前台时：系统可能在权限变化时清掉旧闹钟，
     * 此时需要按当前状态重新注册（权限未授予则自动退化为不精确闹钟）。
     */
    fun refreshPhaseAlarm() {
        scope.launch {
            readyToken.await()
            commandMutex.withLock {
                scheduledAlarmAt = 0L
                syncPhaseAlarm(engine.state)
                if (engine.state.isIdle && !TimerService.isRunning) syncForegroundService()
            }
        }
    }

    private companion object {
        const val TAG = "TimerManager"

        /** RUNNING 时 tick 间隔：200ms 足够 UI 平滑且到点精度高。 */
        const val TICK_INTERVAL_MS = 200L

        /** 状态切换会立即保存，连续运行仅做低频检查点。 */
        const val PERIODIC_SNAPSHOT_INTERVAL_MS = 60_000L

        /** 兜底闹钟重排容差：结束时刻变化超过该值才重新注册（避免每 200ms 重排）。 */
        const val ALARM_RESCHEDULE_TOLERANCE_MS = 1_500L

        /** 只有「刚结束」的完成事件才在应用内响铃；补录久远历史不打扰用户。 */
        const val FRESH_COMPLETION_WINDOW_MS = 2 * 60_000L
    }
}
