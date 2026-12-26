package com.focus.tomato.core

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import com.focus.tomato.MainActivity
import com.focus.tomato.R
import com.focus.tomato.TomatoApp
import com.focus.tomato.domain.FloatingOrbPolicy
import com.focus.tomato.domain.Timer
import com.focus.tomato.domain.model.Phase
import com.focus.tomato.domain.model.TimerStatus
import com.focus.tomato.domain.model.TimerUiState
import com.focus.tomato.overlay.FloatingOrbOverlay
import com.focus.tomato.overlay.OrbAction
import com.focus.tomato.ui.util.hasOverlayPermission
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * 前台计时服务：让计时在后台/锁屏时持续运行，并提供常驻通知栏控制。
 *
 * 关键点：
 * - `START_STICKY`：进程被系统回收后由系统重启服务，重启时 `Application.onCreate`
 *   会重新构建 [TimerManager]，快照恢复后计时继续；
 * - 锁屏计时：RUNNING 期间持有 `PARTIAL_WAKE_LOCK`（带超时，最多 6 小时），PAUSED/IDLE 释放；
 * - 通知：低优先级常驻 + 进度条 + 暂停/继续/跳过/停止动作，前台服务类型在 API 34+ 必须是
 *   specialUse（Manifest 已声明并附 subtype 说明）；
 * - 通知权限被拒（Android 13+）或厂商限制时只降级、不崩溃。
 * - 倒计时圆球（v1.2.8）：圆球不再使用独立的前台服务，而是由本服务在「计时进行中
 *   （RUNNING / PAUSED）、App 在后台、用户开启开关且已授予悬浮窗权限」时显示；
 *   阶段间等待保留同一服务和静态浮窗，结束学习时一并退出。
 *   圆球和通知都只按秒刷新：RUNNING 时 200ms 的 tick 不会造成 5 次/秒的重复更新。
 */
class TimerService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var observeJob: Job? = null
    private var orbJob: Job? = null
    private var observing = false
    private var foregroundStarted = false
    private var lastSignature: String? = null

    private var orbOverlay: FloatingOrbOverlay? = null
    private var orbShown = false
    private var lastOrbRenderKey: String? = null

    private var wakeLock: PowerManager.WakeLock? = null
    private var wakeLockPhase: Phase? = null
    private var wakeLockRemainingMs = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // 必须在 5 秒内进入前台，否则系统会 ANR/杀进程；这里同步完成，不等初始化。
        enterForeground(resolveTimerState() ?: TimerUiState())
        startObserving()
        return START_STICKY
    }

    override fun onDestroy() {
        isRunning = false
        observing = false
        observeJob?.cancel()
        observeJob = null
        orbJob?.cancel()
        orbJob = null
        hideOrb()
        orbOverlay = null
        releaseWakeLock()
        foregroundStarted = false
        scope.cancel()
        super.onDestroy()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // 用户从最近任务划掉 App 时不停服务：计时继续，通知栏仍可控。
        super.onTaskRemoved(rootIntent)
    }

    // ------------------------------------------------------------ 状态观察

    private fun resolveTimer(): Timer? =
        runCatching { (applicationContext as? com.focus.tomato.TomatoApp)?.container?.timer }.getOrNull()

    private fun resolveTimerState(): TimerUiState? =
        runCatching { resolveTimer()?.state?.value }.getOrNull()

    private fun startObserving() {
        if (observing) return
        val timer = resolveTimer()
        if (timer == null) {
            Log.w(TAG, "计时器容器不可用，停止前台服务")
            stopSelf()
            return
        }
        observing = true
        observeJob = scope.launch {
            (timer as? TimerManager)?.awaitReady()
            timer.state.collect { state -> onTimerState(state) }
        }
        val app = application as? TomatoApp ?: return
        orbJob = scope.launch {
            (timer as? TimerManager)?.awaitReady()
            combine(
                timer.state,
                app.appInForeground,
                app.container.settingsRepository.settings,
            ) { state, appInForeground, settings ->
                OrbUiSnapshot(
                    state = state,
                    appInForeground = appInForeground,
                    enabled = settings.floatingOrbEnabled,
                )
            }
                .distinctUntilChanged()
                .collect { snapshot -> onOrbSnapshot(snapshot) }
        }
    }

    private fun onTimerState(state: TimerUiState) {
        if (state.isIdle && (resolveTimer() as? TimerManager)?.needsService(state) != true) {
            releaseWakeLock()
            hideOrb()
            stopSelfSafely()
            return
        }
        syncWakeLock(state)
        val signature = signatureOf(state)
        if (foregroundStarted) {
            if (signature == lastSignature) return
            lastSignature = signature
            updateNotification(state)
        } else {
            lastSignature = signature
            enterForeground(state)
        }
    }

    // ------------------------------------------------------------ 倒计时圆球（v1.2.8）

    private data class OrbUiSnapshot(
        val state: TimerUiState,
        val appInForeground: Boolean,
        val enabled: Boolean,
    )

    /**
     * 圆球显示判定与节流刷新。
     *
     * 只在计时会话活动（RUNNING / PAUSED）、App 在后台、用户开启开关且已授权时显示；
     * 其余情况（包括学习会话结束、回到 App 前台、关闭开关、撤销权限）立即移除窗口。
     * 运行中计时状态每 200ms 更新一次，但只有秒级签名 [FloatingOrbPolicy.orbRenderKey]
     * 变化时才调用 `updateState`，因此圆球最多每秒刷新一次。
     */
    private fun onOrbSnapshot(snapshot: OrbUiSnapshot) {
        val granted = runCatching { hasOverlayPermission() }.getOrDefault(false)
        if (snapshot.state.isIdle && !snapshot.state.hasOffer && (!granted || !snapshot.enabled)) {
            hideOrb()
            stopSelfSafely()
            return
        }
        val shouldShow = FloatingOrbPolicy.shouldShowOverlay(
            enabled = snapshot.enabled,
            overlayGranted = granted,
            appInForeground = snapshot.appInForeground,
            status = snapshot.state.status,
            learning = snapshot.state.learning,
        )
        if (!shouldShow) {
            hideOrb()
            return
        }
        val overlay = orbOverlay ?: FloatingOrbOverlay(this) { action -> handleOrbAction(action) }
            .also { orbOverlay = it }
        val key = FloatingOrbPolicy.orbRenderKey(snapshot.state)
        if (!orbShown) {
            if (overlay.show(snapshot.state)) {
                orbShown = true
                lastOrbRenderKey = key
            }
        } else if (key != lastOrbRenderKey) {
            lastOrbRenderKey = key
            overlay.updateState(snapshot.state)
        }
    }

    private fun hideOrb() {
        orbOverlay?.hide()
        orbShown = false
        lastOrbRenderKey = null
    }

    private fun handleOrbAction(action: OrbAction) {
        val timer = resolveTimer() ?: return
        when (action) {
            OrbAction.TOGGLE_PAUSE -> when (timer.state.value.status) {
                TimerStatus.IDLE -> timer.start()
                TimerStatus.RUNNING -> timer.pause()
                TimerStatus.PAUSED -> timer.resume()
            }

            OrbAction.SKIP -> timer.skip()
            OrbAction.OVERTIME -> timer.startOvertime()
            OrbAction.STOP -> timer.stop()
            OrbAction.OPEN_APP -> openApp()
        }
    }

    private fun openApp() {
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
            ?: Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { startActivity(launchIntent) }
            .onFailure { Log.w(TAG, "从浮窗打开 App 失败", it) }
    }

    /** 秒级签名：只有秒数/阶段/状态/任务/周期变化才重发通知，避免每 200ms 刷新。 */
    private fun signatureOf(state: TimerUiState): String {
        return FloatingOrbPolicy.orbRenderKey(state) + "|" + state.completedPomodorosToday
    }

    // ------------------------------------------------------------ 前台通知

    private fun createNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID_TIMER,
            getString(R.string.notif_channel_timer_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.notif_channel_timer_description)
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannel(channel)
        // v1.2.8：v1.2.7 曾为独立的浮窗前台服务创建过单独的「倒计时圆球」通知频道；
        // 圆球并入本服务后不再需要它，升级时顺手清理，避免设置里留下一个永不使用的通知类别。
        runCatching { manager.deleteNotificationChannel(LEGACY_FLOATING_CHANNEL_ID) }
    }

    private fun enterForeground(state: TimerUiState) {
        val notification = buildNotification(state)
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
            foregroundStarted = true
        } catch (t: Throwable) {
            // 通知权限被拒（Android 13+）或厂商限制时降级：计时继续，只是通知不可见。
            Log.w(TAG, "startForeground 失败，降级为后台服务", t)
            foregroundStarted = false
        }
    }

    // POST_NOTIFICATIONS 被拒（Android 13+）时 notify() 不会抛异常，只会静默丢弃通知；
    // 这里仍有 try-catch 兜底，因此抑制 lint 的 MissingPermission（权限已在 Manifest 声明）。
    @SuppressLint("MissingPermission")
    private fun updateNotification(state: TimerUiState) {
        try {
            NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, buildNotification(state))
        } catch (t: Throwable) {
            Log.w(TAG, "更新计时通知失败", t)
        }
    }

    private fun stopSelfSafely() {
        try {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } catch (t: Throwable) {
            Log.w(TAG, "停止前台通知失败", t)
        }
        foregroundStarted = false
        lastSignature = null
        try {
            stopSelf()
        } catch (t: Throwable) {
            Log.w(TAG, "停止前台服务失败", t)
        }
    }

    private fun buildNotification(state: TimerUiState): Notification {
        val title = when (state.status) {
            TimerStatus.RUNNING -> getString(
                R.string.notif_format_running,
                when {
                    state.continuous -> getString(R.string.timing_continuous)
                    state.overtime -> getString(R.string.timing_overtime)
                    else -> phaseTitle(state.phase)
                },
                state.clockText,
            )

            TimerStatus.PAUSED -> getString(
                R.string.notif_format_running,
                getString(R.string.notif_title_paused),
                state.clockText,
            )

            TimerStatus.IDLE -> getString(R.string.notif_format_running, state.phase.label, state.clockText)
        }
        val builder = NotificationCompat.Builder(this, CHANNEL_ID_TIMER)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(contentText(state))
            .setContentIntent(mainActivityIntent())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setSilent(true)
            .setAutoCancel(false)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)

        if (state.phaseTotalMs > 0L) {
            val percent = (state.progress * 100f).roundToInt().coerceIn(0, 100)
            builder.setProgress(100, percent, false)
        }

        when (state.status) {
            TimerStatus.RUNNING -> builder.addAction(
                action(android.R.drawable.ic_media_pause, R.string.notif_action_pause, TimerActionReceiver.ACTION_PAUSE),
            )
            TimerStatus.PAUSED -> builder.addAction(
                action(android.R.drawable.ic_media_play, R.string.notif_action_resume, TimerActionReceiver.ACTION_RESUME),
            )
            TimerStatus.IDLE -> if (state.learning) builder.addAction(
                action(android.R.drawable.ic_media_play,
                    if (state.phase.isBreak) R.string.ui_action_start_break else R.string.ui_action_start_focus,
                    TimerActionReceiver.ACTION_START),
            )
        }
        if (state.hasOffer) {
            builder.addAction(action(android.R.drawable.ic_media_play, R.string.timing_extend, TimerActionReceiver.ACTION_OVERTIME))
        } else if ((state.phase.isBreak || !state.isIdle) && !state.continuous && !state.overtime) {
            builder.addAction(action(android.R.drawable.ic_media_next, R.string.notif_action_skip, TimerActionReceiver.ACTION_SKIP))
        }
        if (!state.isIdle || state.learning) {
            builder.addAction(action(android.R.drawable.ic_menu_close_clear_cancel, if (state.isIdle) R.string.timing_end else R.string.notif_action_stop, TimerActionReceiver.ACTION_STOP))
        }
        return builder.build()
    }

    private fun phaseTitle(phase: Phase): String = when (phase) {
        Phase.FOCUS -> getString(R.string.notif_title_focus)
        Phase.SHORT_BREAK -> getString(R.string.notif_title_short_break)
        Phase.LONG_BREAK -> getString(R.string.notif_title_long_break)
    }

    private fun contentText(state: TimerUiState): String {
        if (state.hasOffer) return getString(R.string.timing_offer, state.offerSeconds)
        if (state.isIdle) return getString(if (state.phase.isBreak) R.string.timing_break_wait else R.string.timing_focus_wait)
        if (state.continuous) return getString(R.string.timing_saved, state.finishedBlocks)
        val taskTitle = state.activeTaskTitle?.takeIf { it.isNotBlank() }
        return when {
            state.phase == Phase.FOCUS && taskTitle != null -> getString(
                R.string.notif_content_task_cycle,
                taskTitle,
                state.pomodoroNumberInCycle,
                state.cycleLength,
            )

            state.phase == Phase.FOCUS -> getString(
                R.string.notif_cycle_progress,
                state.pomodoroNumberInCycle,
                state.cycleLength,
            )

            taskTitle != null -> getString(R.string.notif_task_prefix, taskTitle)
            else -> getString(R.string.notif_break_hint)
        }
    }

    private fun action(icon: Int, titleRes: Int, action: String): NotificationCompat.Action =
        NotificationCompat.Action(icon, getString(titleRes), actionIntent(action))

    private fun actionIntent(action: String): PendingIntent {
        val intent = Intent(this, TimerActionReceiver::class.java).apply {
            this.action = action
            `package` = packageName
        }
        return PendingIntent.getBroadcast(
            this,
            action.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun mainActivityIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP,
            )
        }
        return PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    // ------------------------------------------------------------ 唤醒锁

    /**
     * RUNNING 时持有 PARTIAL_WAKE_LOCK，保证 CPU 在锁屏/熄屏时仍能跑 tick 与到点提醒。
     * 超时取「剩余时间 + 120 秒」，上限 6 小时；阶段切换或剩余时间变大时重新持锁。
     */
    private fun syncWakeLock(state: TimerUiState) {
        if (state.status != TimerStatus.RUNNING || state.overtime) {
            releaseWakeLock()
            return
        }
        val lock = ensureWakeLock() ?: return
        val needsRenew = !lock.isHeld ||
            state.phase != wakeLockPhase ||
            state.remainingMs > wakeLockRemainingMs + WAKE_LOCK_RENEW_TOLERANCE_MS
        if (!needsRenew) {
            wakeLockRemainingMs = state.remainingMs
            return
        }
        try {
            if (lock.isHeld) lock.release()
            val timeout = (state.remainingMs + WAKE_LOCK_GRACE_MS).coerceIn(1_000L, WAKE_LOCK_MAX_MS)
            lock.acquire(timeout)
            wakeLockPhase = state.phase
            wakeLockRemainingMs = state.remainingMs
        } catch (t: Throwable) {
            Log.w(TAG, "获取唤醒锁失败", t)
        }
    }

    private fun ensureWakeLock(): PowerManager.WakeLock? {
        wakeLock?.let { return it }
        return try {
            val powerManager = getSystemService(PowerManager::class.java) ?: return null
            powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG)
                .apply { setReferenceCounted(false) }
                .also { wakeLock = it }
        } catch (t: Throwable) {
            Log.w(TAG, "创建唤醒锁失败", t)
            null
        }
    }

    private fun releaseWakeLock() {
        val lock = wakeLock ?: return
        try {
            if (lock.isHeld) lock.release()
        } catch (t: Throwable) {
            Log.w(TAG, "释放唤醒锁失败", t)
        }
        wakeLockPhase = null
        wakeLockRemainingMs = 0L
    }

    companion object {
        private const val TAG = "TimerService"

        const val CHANNEL_ID_TIMER = "timer_ongoing"
        const val NOTIFICATION_ID = 1001
        private const val LEGACY_FLOATING_CHANNEL_ID = "floating_orb"

        private const val WAKE_LOCK_TAG = "FocusTomato::PomodoroTimer"
        private const val WAKE_LOCK_GRACE_MS = 120_000L
        private const val WAKE_LOCK_MAX_MS = 6 * 60 * 60 * 1000L
        private const val WAKE_LOCK_RENEW_TOLERANCE_MS = 1_000L

        /** 服务是否存活：TimerManager 据此选择 startService / startForegroundService。 */
        @Volatile
        var isRunning: Boolean = false
            private set
    }
}
