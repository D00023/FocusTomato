package com.focus.tomato.overlay

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
import android.os.IBinder
import android.util.Log
import android.view.Gravity
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.focus.tomato.MainActivity
import com.focus.tomato.R
import com.focus.tomato.TomatoApp
import com.focus.tomato.domain.FloatingOrbPolicy
import com.focus.tomato.domain.model.Phase
import com.focus.tomato.domain.model.TimerStatus
import com.focus.tomato.domain.model.TimerUiState
import com.focus.tomato.domain.model.formatClock
import com.focus.tomato.domain.repository.SettingsRepository
import com.focus.tomato.domain.Timer
import com.focus.tomato.ui.util.hasOverlayPermission
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 常驻倒计时圆球浮窗服务（v1.2.7）。
 *
 * 职责：
 * - 只要用户打开「常驻倒计时圆球」并授予悬浮窗权限，就作为前台服务保持运行（一条低打扰的
 *   常驻通知告知用户浮窗正在运行，通知里可一键关闭浮窗）；
 * - App 退到后台时用 TYPE_APPLICATION_OVERLAY 显示 [FloatingTimerOrbView] 自绘圆球，
 *   回到 App 时移除圆球；开关关闭 / 权限被撤销时自动停止服务；
 * - 收集 [Timer] 状态每秒刷新圆球与通知；把圆球上的按钮映射到 [Timer] 的
 *   start / pause / resume / skip / stop；
 * - 圆球可拖动，松手后吸附到最近的左右边缘并保存位置。
 *
 * 圆球只显示在其它 App / 桌面之上，不会出现在 App 自己的界面上。所有交互在主线程完成。
 */
class FloatingOrbService : Service(), OrbListener {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var initialized = false
    private lateinit var app: TomatoApp
    private lateinit var timer: Timer
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var windowManager: WindowManager
    private lateinit var positionStore: FloatingOrbPositionStore

    private var observing = false
    private var orbView: FloatingTimerOrbView? = null
    private var orbParams: WindowManager.LayoutParams? = null
    private var latestState: TimerUiState? = null

    /** 收起态圆球停靠位置（px，屏幕左上角原点）；展开时圆球卡片围绕它居中。 */
    private var anchorX = 0
    private var anchorY = 0
    private var anchorInitialized = false
    private var expanded = false

    private var dragging = false
    private var dragBaseX = 0
    private var dragBaseY = 0
    private var dragAccumX = 0f
    private var dragAccumY = 0f

    override fun onCreate() {
        super.onCreate()
        val host = application as? TomatoApp
        if (host == null) {
            Log.w(TAG, "Application 不是 TomatoApp，浮窗服务退出")
            stopSelf()
            return
        }
        app = host
        val container = host.container
        timer = container.timer
        settingsRepository = container.settingsRepository
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        positionStore = FloatingOrbPositionStore(this)
        latestState = timer.state.value
        createNotificationChannel()
        initialized = true
        isRunning = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!initialized) {
            stopSelf()
            return START_NOT_STICKY
        }
        when (intent?.action) {
            ACTION_STOP -> {
                stopOrbSelf()
                return START_NOT_STICKY
            }
            ACTION_DISABLE -> {
                // 用户在通知里点「关闭浮窗」：同时把设置里的开关关掉，避免再次被拉起。
                serviceScope.launch {
                    runCatching {
                        settingsRepository.update { it.copy(floatingOrbEnabled = false) }
                    }.onFailure { Log.w(TAG, "写入浮窗开关失败", it) }
                    stopOrbSelf()
                }
                return START_NOT_STICKY
            }
        }

        val notification = buildNotification(latestState)
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        val foregrounded = runCatching {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
            true
        }.getOrElse { error ->
            Log.w(TAG, "startForeground 失败，浮窗服务退出", error)
            false
        }
        if (!foregrounded) {
            stopOrbSelf()
            return START_NOT_STICKY
        }
        startObserving()
        return START_STICKY
    }

    override fun onDestroy() {
        isRunning = false
        removeOrbView()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    // ---------------------------------------------------------------------------------------
    // 状态汇合：计时状态 × 应用前后台 × 浮窗开关
    // ---------------------------------------------------------------------------------------

    private data class OrbSnapshot(
        val state: TimerUiState,
        val appInForeground: Boolean,
        val enabled: Boolean,
    )

    private fun startObserving() {
        if (observing) return
        observing = true
        serviceScope.launch {
            combine(
                timer.state,
                app.appInForeground,
                settingsRepository.settings,
            ) { state, foreground, settings ->
                OrbSnapshot(state = state, appInForeground = foreground, enabled = settings.floatingOrbEnabled)
            }
                .distinctUntilChanged()
                .collect { snapshot -> onSnapshot(snapshot) }
        }
    }

    private fun onSnapshot(snapshot: OrbSnapshot) {
        latestState = snapshot.state
        val granted = runCatching { hasOverlayPermission() }.getOrDefault(false)
        if (!FloatingOrbPolicy.shouldKeepServiceAlive(snapshot.enabled, granted)) {
            // 开关关闭或权限被撤销：移除圆球并停止服务。
            stopOrbSelf()
            return
        }
        updateNotification(snapshot.state)

        val shouldShow = FloatingOrbPolicy.shouldShowOverlay(
            enabled = snapshot.enabled,
            overlayGranted = granted,
            appInForeground = snapshot.appInForeground,
        )
        if (shouldShow) {
            ensureOrbView()
            orbView?.setState(snapshot.state.toOrbState())
            if (!expanded) clampAnchorToBounds()
        } else {
            removeOrbView()
        }
    }

    // ---------------------------------------------------------------------------------------
    // 悬浮窗管理
    // ---------------------------------------------------------------------------------------

    private fun ensureOrbView() {
        if (orbView != null) return
        if (!hasOverlayPermission()) return
        val view = FloatingTimerOrbView(this)
        view.setListener(this)
        val bounds = screenBounds()
        val (collapsedW, collapsedH) = orbSizePx(expanded = false)
        initializeAnchorIfNeeded(bounds, collapsedW, collapsedH)
        expanded = false
        val params = WindowManager.LayoutParams(
            collapsedW,
            collapsedH,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = anchorX
            y = anchorY
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            setTitle(TAG)
        }
        val added = runCatching { windowManager.addView(view, params) }.isSuccess
        if (!added) {
            Log.w(TAG, "添加悬浮窗失败（可能权限已被撤销）")
            view.setListener(null)
            return
        }
        orbView = view
        orbParams = params
        view.setState((latestState ?: timer.state.value).toOrbState())
    }

    private fun removeOrbView() {
        val view = orbView ?: return
        orbView = null
        orbParams = null
        expanded = false
        dragging = false
        runCatching {
            view.setListener(null)
            windowManager.removeViewImmediate(view)
        }.onFailure { Log.w(TAG, "移除悬浮窗失败", it) }
    }

    private fun initializeAnchorIfNeeded(bounds: Rect, width: Int, height: Int) {
        if (!anchorInitialized) {
            anchorInitialized = true
            val saved = positionStore.restore()
            if (saved != null) {
                anchorX = saved.first
                anchorY = saved.second
            } else {
                // 默认停靠在右侧、屏幕高度约 1/3 处。
                anchorX = (bounds.width() - width).coerceAtLeast(0)
                anchorY = ((bounds.height() - height) * 0.32f).roundToInt()
            }
        }
        val maxX = (bounds.width() - width).coerceAtLeast(0)
        val maxY = (bounds.height() - height).coerceAtLeast(0)
        anchorX = anchorX.coerceIn(0, maxX)
        anchorY = anchorY.coerceIn(0, maxY)
    }

    private fun clampAnchorToBounds() {
        val view = orbView ?: return
        val params = orbParams ?: return
        val bounds = screenBounds()
        val (width, height) = orbSizePx(expanded = false)
        val maxX = (bounds.width() - width).coerceAtLeast(0)
        val maxY = (bounds.height() - height).coerceAtLeast(0)
        anchorX = anchorX.coerceIn(0, maxX)
        anchorY = anchorY.coerceIn(0, maxY)
        if (!expanded && (params.x != anchorX || params.y != anchorY)) {
            params.x = anchorX
            params.y = anchorY
            runCatching { windowManager.updateViewLayout(view, params) }
                .onFailure { Log.w(TAG, "更新悬浮窗位置失败", it) }
        }
    }

    private fun orbSizePx(expanded: Boolean): Pair<Int, Int> {
        val density = resources.displayMetrics.density
        return if (expanded) {
            (FloatingTimerOrbView.EXPANDED_WIDTH_DP * density).roundToInt() to
                (FloatingTimerOrbView.EXPANDED_HEIGHT_DP * density).roundToInt()
        } else {
            (FloatingTimerOrbView.COLLAPSED_SIZE_DP * density).roundToInt() to
                (FloatingTimerOrbView.COLLAPSED_SIZE_DP * density).roundToInt()
        }
    }

    private fun screenBounds(): Rect =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            windowManager.currentWindowMetrics.bounds
        } else {
            val metrics = resources.displayMetrics
            Rect(0, 0, metrics.widthPixels, metrics.heightPixels)
        }

    // ---------------------------------------------------------------------------------------
    // OrbListener：拖动 / 展开 / 操作按钮
    // ---------------------------------------------------------------------------------------

    override fun onOrbDragBy(dx: Float, dy: Float) {
        val view = orbView ?: return
        val params = orbParams ?: return
        if (expanded) return
        if (!dragging) {
            dragging = true
            dragBaseX = params.x
            dragBaseY = params.y
            dragAccumX = 0f
            dragAccumY = 0f
        }
        dragAccumX += dx
        dragAccumY += dy
        val bounds = screenBounds()
        val (width, height) = orbSizePx(expanded = false)
        val maxX = (bounds.width() - width).coerceAtLeast(0)
        val maxY = (bounds.height() - height).coerceAtLeast(0)
        anchorX = (dragBaseX + dragAccumX).roundToInt().coerceIn(0, maxX)
        anchorY = (dragBaseY + dragAccumY).roundToInt().coerceIn(0, maxY)
        if (params.x != anchorX || params.y != anchorY) {
            params.x = anchorX
            params.y = anchorY
            runCatching { windowManager.updateViewLayout(view, params) }
                .onFailure { Log.w(TAG, "拖动悬浮窗失败", it) }
        }
    }

    override fun onOrbDragEnd() {
        if (!dragging) return
        dragging = false
        val bounds = screenBounds()
        val (width, height) = orbSizePx(expanded = false)
        val maxX = (bounds.width() - width).coerceAtLeast(0)
        val maxY = (bounds.height() - height).coerceAtLeast(0)
        // 水平吸附到最近的左/右边缘，垂直方向保留用户放置的高度。
        anchorX = if (anchorX <= maxX / 2) 0 else maxX
        anchorY = anchorY.coerceIn(0, maxY)
        val view = orbView
        val params = orbParams
        if (view != null && params != null && !expanded) {
            params.x = anchorX
            params.y = anchorY
            runCatching { windowManager.updateViewLayout(view, params) }
                .onFailure { Log.w(TAG, "吸附悬浮窗失败", it) }
        }
        positionStore.save(anchorX, anchorY)
    }

    override fun onOrbExpandedChanged(expanded: Boolean) {
        val view = orbView ?: return
        val params = orbParams ?: return
        if (expanded == this.expanded) return
        val bounds = screenBounds()
        if (expanded) {
            val (collapsedW, collapsedH) = orbSizePx(expanded = false)
            val (expandedW, expandedH) = orbSizePx(expanded = true)
            val centerX = anchorX + collapsedW / 2f
            val centerY = anchorY + collapsedH / 2f
            val maxX = (bounds.width() - expandedW).coerceAtLeast(0)
            val maxY = (bounds.height() - expandedH).coerceAtLeast(0)
            this.expanded = true
            view.setExpanded(true)
            params.width = expandedW
            params.height = expandedH
            params.x = (centerX - expandedW / 2f).roundToInt().coerceIn(0, maxX)
            params.y = (centerY - expandedH / 2f).roundToInt().coerceIn(0, maxY)
        } else {
            val (collapsedW, collapsedH) = orbSizePx(expanded = false)
            this.expanded = false
            view.setExpanded(false)
            params.width = collapsedW
            params.height = collapsedH
            params.x = anchorX.coerceIn(0, (bounds.width() - collapsedW).coerceAtLeast(0))
            params.y = anchorY.coerceIn(0, (bounds.height() - collapsedH).coerceAtLeast(0))
        }
        runCatching { windowManager.updateViewLayout(view, params) }
            .onFailure { Log.w(TAG, "切换悬浮窗形态失败", it) }
    }

    override fun onOrbAction(action: OrbAction) {
        when (action) {
            OrbAction.TOGGLE_PAUSE -> when (timer.state.value.status) {
                TimerStatus.IDLE -> timer.start()
                TimerStatus.RUNNING -> timer.pause()
                TimerStatus.PAUSED -> timer.resume()
            }
            OrbAction.SKIP -> timer.skip()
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

    // ---------------------------------------------------------------------------------------
    // TimerUiState → OrbState
    // ---------------------------------------------------------------------------------------

    private fun TimerUiState.toOrbState(): OrbState {
        val orbPhase = when (phase) {
            Phase.FOCUS -> OrbPhase.FOCUS
            Phase.SHORT_BREAK -> OrbPhase.SHORT_BREAK
            Phase.LONG_BREAK -> OrbPhase.LONG_BREAK
        }
        val orbStatus = when (status) {
            TimerStatus.IDLE -> OrbStatus.IDLE
            TimerStatus.RUNNING -> OrbStatus.RUNNING
            TimerStatus.PAUSED -> OrbStatus.PAUSED
        }
        val statusText = when {
            status == TimerStatus.IDLE -> "准备开始"
            phase == Phase.FOCUS -> if (status == TimerStatus.PAUSED) "已暂停" else "专注中"
            else -> if (status == TimerStatus.PAUSED) "休息已暂停" else "休息中"
        }
        val (primaryLabel, showsResume) = when (status) {
            TimerStatus.IDLE -> "开始" to true
            TimerStatus.RUNNING -> "暂停" to false
            TimerStatus.PAUSED -> "继续" to true
        }
        return OrbState(
            phase = orbPhase,
            status = orbStatus,
            progress = progress.coerceIn(0f, 1f),
            remainingText = formatClock(remainingMs),
            phaseLabel = phase.label,
            statusText = statusText,
            taskTitle = activeTaskTitle?.takeIf { it.isNotBlank() && it != "null" },
            primaryActionLabel = primaryLabel,
            primaryActionShowsResume = showsResume,
            cycleIndex = cycleIndex,
            cycleLength = cycleLength,
        )
    }

    // ---------------------------------------------------------------------------------------
    // 前台服务通知
    // ---------------------------------------------------------------------------------------

    private fun createNotificationChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.ui_floating_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.ui_floating_channel_desc)
            setShowBadge(false)
            enableLights(false)
            enableVibration(false)
            setSound(null, null)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(state: TimerUiState?): android.app.Notification {
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            packageManager.getLaunchIntentForPackage(packageName)
                ?: Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val closeIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, FloatingOrbService::class.java).setAction(ACTION_DISABLE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(ContextCompat.getColor(this, R.color.ic_launcher_background))
            .setContentTitle(getString(R.string.ui_floating_notification_title))
            .setContentText(notificationText(state))
            .setStyle(NotificationCompat.BigTextStyle().bigText(notificationText(state)))
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(0, getString(R.string.ui_floating_notification_close), closeIntent)
            .build()
    }

    private fun notificationText(state: TimerUiState?): String {
        if (state == null || state.status == TimerStatus.IDLE) {
            return getString(R.string.ui_floating_notification_idle)
        }
        val clock = formatClock(state.remainingMs)
        val isBreak = state.phase != Phase.FOCUS
        val res = when {
            state.status == TimerStatus.PAUSED && isBreak -> R.string.ui_floating_notification_break_paused
            state.status == TimerStatus.PAUSED -> R.string.ui_floating_notification_focus_paused
            isBreak -> R.string.ui_floating_notification_break_running
            else -> R.string.ui_floating_notification_focus_running
        }
        return getString(res, clock)
    }

    private fun updateNotification(state: TimerUiState) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        runCatching { manager.notify(NOTIFICATION_ID, buildNotification(state)) }
            .onFailure { Log.w(TAG, "更新浮窗通知失败", it) }
    }

    /** 停止前台、移除圆球并结束服务（保留用户的开关设置；开关关闭场景除外）。 */
    private fun stopOrbSelf() {
        observing = false
        removeOrbView()
        isRunning = false
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        serviceScope.cancel()
        stopSelf()
    }

    companion object {
        private const val TAG = "FloatingOrbService"

        /** 与计时服务（1001）分开的通知 id；同一应用的两条前台通知各自独立。 */
        const val NOTIFICATION_ID = 1002
        const val CHANNEL_ID = "floating_orb"
        const val ACTION_START = "com.focus.tomato.overlay.action.START"
        const val ACTION_STOP = "com.focus.tomato.overlay.action.STOP"
        const val ACTION_DISABLE = "com.focus.tomato.overlay.action.DISABLE"

        /** 当前进程里浮窗服务是否存活；[FloatingOrbManager] 据此避免重复启动。 */
        @Volatile
        var isRunning: Boolean = false
            private set
    }
}
