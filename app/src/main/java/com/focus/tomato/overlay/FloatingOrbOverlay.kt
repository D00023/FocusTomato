package com.focus.tomato.overlay

import android.content.Context
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
import android.util.Log
import android.view.Gravity
import android.view.WindowManager
import com.focus.tomato.domain.model.Phase
import com.focus.tomato.domain.model.TimerStatus
import com.focus.tomato.domain.model.TimerUiState
import com.focus.tomato.R
import com.focus.tomato.ui.util.hasOverlayPermission
import kotlin.math.roundToInt

/**
 * 倒计时圆球悬浮窗的视图控制器（v1.2.8 从独立浮窗服务中抽出）。
 *
 * 它只负责「窗口」本身：用 `TYPE_APPLICATION_OVERLAY` 添加/移除 [FloatingTimerOrbView]、
 * 拖动与左右吸附、位置保存、展开/收起时调整窗口尺寸，并把圆球上的点击转成 [OrbAction]。
 * 何时显示、是否刷新、按钮对应哪些计时操作以及前台通知，全部由现有的
 * [com.focus.tomato.core.TimerService] 决定；因此不再需要单独的前台服务或第二条通知。
 *
 * 所有方法都应在主线程调用（[TimerService] 的收集协程运行在 Main.immediate）。
 */
internal class FloatingOrbOverlay(
    context: Context,
    private val onAction: (OrbAction) -> Unit,
) : OrbListener {

    private val appContext: Context = context.applicationContext
    private val windowManager: WindowManager =
        appContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val positionStore = FloatingOrbPositionStore(appContext)

    private var orbView: FloatingTimerOrbView? = null
    private var orbParams: WindowManager.LayoutParams? = null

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

    /**
     * 显示圆球并渲染 [state]。如果悬浮窗权限在调用瞬间失效或 addView 失败则返回 false，
     * 调用方可据此在下一轮状态到来时重试（不会误以为已经显示）。
     */
    fun show(state: TimerUiState): Boolean {
        if (orbView != null) {
            orbView?.setState(state.toOrbState())
            return true
        }
        if (!appContext.hasOverlayPermission()) return false
        val view = FloatingTimerOrbView(appContext)
        view.setListener(this)
        val bounds = screenBounds()
        val (collapsedW, collapsedH) = orbSizePx(expanded = false)
        initializeAnchorIfNeeded(bounds, collapsedW, collapsedH)
        expanded = false
        dragging = false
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
            return false
        }
        orbView = view
        orbParams = params
        view.setState(state.toOrbState())
        return true
    }

    /** 仅当圆球已显示时刷新它的状态；显示/隐藏的时机由调用方决定。 */
    fun updateState(state: TimerUiState) {
        orbView?.setState(state.toOrbState())
    }

    /** 移除圆球窗口（回到 App 前台、暂停/停止后回到待机、开关关闭或权限被撤销时）。 */
    fun hide() {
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

    /** 服务销毁时释放窗口并丢弃对 View 的引用。 */
    fun release() {
        hide()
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
        onAction(action)
    }

    // ---------------------------------------------------------------------------------------
    // 位置、尺寸与窗口边界
    // ---------------------------------------------------------------------------------------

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

    private fun orbSizePx(expanded: Boolean): Pair<Int, Int> {
        val density = appContext.resources.displayMetrics.density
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
            val metrics = appContext.resources.displayMetrics
            Rect(0, 0, metrics.widthPixels, metrics.heightPixels)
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
            hasOffer -> appContext.getString(R.string.timing_offer, offerSeconds)
            continuous && isRunning -> appContext.getString(R.string.timing_saved, finishedBlocks)
            status == TimerStatus.IDLE -> appContext.getString(if (phase.isBreak) R.string.timing_break_wait else R.string.timing_focus_wait)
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
            remainingText = clockText,
            extensionLabel = if (hasOffer) appContext.getString(R.string.timing_extend) else null,
            canSkip = !overtime && !continuous && (!isIdle || phase.isBreak),
            phaseLabel = when {
                overtime -> appContext.getString(R.string.timing_overtime)
                continuous -> appContext.getString(R.string.timing_continuous)
                else -> phase.label
            },
            statusText = statusText,
            taskTitle = activeTaskTitle?.takeIf { it.isNotBlank() && it != "null" },
            primaryActionLabel = primaryLabel,
            primaryActionShowsResume = showsResume,
            cycleIndex = cycleIndex,
            cycleLength = cycleLength,
        )
    }

    private companion object {
        const val TAG = "FloatingOrbOverlay"
    }
}
