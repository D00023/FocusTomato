package com.focus.tomato.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.sin

/** 浮窗当前所处的番茄钟阶段。 */
enum class OrbPhase { FOCUS, SHORT_BREAK, LONG_BREAK }

/** 浮窗当前所处的计时状态。 */
enum class OrbStatus { IDLE, RUNNING, PAUSED }

/**
 * 浮窗绘制所需的完整界面状态快照，由宿主（悬浮窗服务）组装后通过
 * [FloatingTimerOrbView.setState] 传入。View 自身不持有任何计时逻辑。
 */
data class OrbState(
    val phase: OrbPhase,
    val status: OrbStatus,
    /** 当前阶段进度，0f..1f，View 内会再次裁剪。 */
    val progress: Float,
    /** 已格式化的剩余时间，例如 "24:59"、"00:59"、"25:00"。 */
    val remainingText: String,
    /** 已本地化的阶段名："专注" / "短休息" / "长休息"。 */
    val phaseLabel: String,
    /** 状态说明："准备开始" / "专注中" / "已暂停" / "休息中" / "休息已暂停"。 */
    val statusText: String,
    /** 当前关联任务；为 null 或空白时显示 "未关联任务"。 */
    val taskTitle: String? = null,
    /** 主按钮文字："暂停" 或 "继续"。 */
    val primaryActionLabel: String = "暂停",
    /** true 时主按钮绘制播放三角，否则绘制暂停双竖条。 */
    val primaryActionShowsResume: Boolean = false,
    /** 当前周期索引（0 基）：小于它的点视为已完成，等于它的点高亮。 */
    val cycleIndex: Int = 0,
    /** 周期总长度；<= 0 时不绘制周期圆点。 */
    val cycleLength: Int = 0,
    val extensionLabel: String? = null,
    val canSkip: Boolean = true,
)

/** 展开面板底部四个操作按钮对应的动作。 */
enum class OrbAction { TOGGLE_PAUSE, SKIP, STOP, OPEN_APP, OVERTIME }

/** 浮窗与宿主之间的事件回调；所有回调都在主线程触发。 */
interface OrbListener {
    /** 收起态下发生拖动：主 agent 按 dx/dy（像素）移动悬浮窗位置。 */
    fun onOrbDragBy(dx: Float, dy: Float)

    /** 手指抬起，拖动结束；主 agent 可此时做边缘吸附/位置保存。 */
    fun onOrbDragEnd()

    /** 点击主按钮（暂停/继续）。 */
    fun onOrbAction(action: OrbAction)

    /** 内部逻辑请求展开(true)/收起(false)：点圆球 → true；点展开面板的 X → false。 */
    fun onOrbExpandedChanged(expanded: Boolean)
}

/**
 * 自绘的常驻倒计时浮窗：
 * - 收起态：一颗 68dp 的渐变番茄球，外沿进度环 + 球心剩余时间，区分运行 / 暂停 / 待机；
 * - 展开态：292dp 宽 × 308dp 高的暖色奶油卡片，含阶段胶囊、大号倒计时、进度条、任务与
 *   周期圆点、四个等距圆形按钮。
 *
 * 绘制完全自包含（不依赖 Compose、XML 或 R 资源），适合放进
 * `TYPE_APPLICATION_OVERLAY` 透明窗口。View 不创建定时器或属性动画：运行态的轻微呼吸光晕
 * 只在宿主调用 [setState] 触发重绘时按系统时钟重新计算，按压反馈由触摸事件触发重绘。
 *
 * 宿主注意：窗口边长请使用伴生常量（已含透明阴影留白）。收起窗口为 88dp 正方形；展开窗口为
 * 312dp × 328dp，其中四周各 10dp 透明给模拟阴影，实际卡片为 292dp × 308dp。
 */
class FloatingTimerOrbView(context: Context) : View(context) {

    companion object {
        /** 收起态窗口边长(dp)，含 10dp 透明阴影/光晕留白。 */
        const val COLLAPSED_SIZE_DP = 88

        /** 圆球本体实际直径(dp)，不含外侧进度环；落在 88dp 窗口内。 */
        const val BALL_DIAMETER_DP = 68

        /** 展开态窗口宽(dp)，含左右各 10dp 透明阴影留白；实际卡片宽 292dp。 */
        const val EXPANDED_WIDTH_DP = 312

        /** 展开态窗口高(dp)，含上下各 10dp 透明阴影留白；实际卡片高 308dp。 */
        const val EXPANDED_HEIGHT_DP = 328
    }

    // ---------------------------------------------------------------------------------------------
    // 状态与基础几何
    // ---------------------------------------------------------------------------------------------

    private var state = OrbState(
        phase = OrbPhase.FOCUS,
        status = OrbStatus.IDLE,
        progress = 0f,
        remainingText = "25:00",
        phaseLabel = "专注",
        statusText = "准备开始",
    )
    private var listener: OrbListener? = null
    private var expanded = false

    /** 展示用任务文案：空白时落到 "未关联任务"，在 setState 中缓存，onDraw 不再做字符串处理。 */
    private var taskText: String = TASK_EMPTY
    private var taskIsPlaceholder: Boolean = true

    private val density = resources.displayMetrics.density
    private val touchSlopPx = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private val touchSlopSq = touchSlopPx * touchSlopPx

    private var palette: PhasePalette = FOCUS_PALETTE

    // 收起态
    private var collapsedCx = 0f
    private var collapsedCy = 0f
    private var ballRadius = 0f
    private var ringRadius = 0f
    private var haloRadius = 0f
    private var ballShadowRadius = 0f
    private var ballShadowOffsetY = 0f
    private var pausedPillW = 0f
    private var pausedPillH = 0f

    // 展开态
    private val cardRect = RectF()
    private val cardShadowRects = Array(SHADOW_LAYER_COUNT) { RectF() }
    private var cardRadius = 0f
    private var contentLeft = 0f
    private var contentRight = 0f
    private var contentW = 0f
    private var contentCenterX = 0f
    private var cardTop = 0f
    private var cardBottom = 0f
    private var topRowCenterY = 0f
    private var closeCx = 0f
    private var closeRadius = 0f
    private var expTimeCenterY = 0f
    private var statusCenterY = 0f
    private var barTop = 0f
    private var barHeight = 0f
    private var taskCenterY = 0f
    private var buttonCenterY = 0f
    private var labelCenterY = 0f
    private var buttonRadius = 0f
    private var buttonCellW = 0f
    private val closeHotRect = RectF()
    private val phasePillRect = RectF()
    private val progressTrackRect = RectF()
    private val progressFillRect = RectF()
    private var actions = ACTION_ORDER
    private val actionHotRects = Array(ACTION_COUNT) { RectF() }

    // 周期圆点布局（在尺寸或 cycleLength 变化时计算，onDraw 只读）
    private var dotCount = 0
    private var dotDia = 0f
    private var dotGap = 0f
    private var dotTotalW = 0f
    private var dotStartX = 0f

    // ---------------------------------------------------------------------------------------------
    // 画笔与缓存对象（全部为成员，onDraw 内不新建对象）
    // ---------------------------------------------------------------------------------------------

    private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        isDither = true
    }
    private val ballShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        isDither = true
    }
    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        isDither = true
    }
    private val pausedScrimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = 0xFFFFFFFF.toInt()
    }
    private val specPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFFFFFFFF.toInt()
    }
    private val pressOverlayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFFFFFFFF.toInt()
    }
    private val ringTrackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dpf(2.4f)
    }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dpf(3.0f)
        strokeCap = Paint.Cap.ROUND
    }
    private val ringGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dpf(6.0f)
        strokeCap = Paint.Cap.ROUND
    }
    private val ballTimePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif", Typeface.BOLD)
        color = BALL_TEXT
        letterSpacing = 0f
        fontFeatureSettings = "tnum"
        isSubpixelText = true
        textSize = dpf(18f)
    }
    private val ballTimeShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif", Typeface.BOLD)
        color = BALL_TEXT_SHADOW
        fontFeatureSettings = "tnum"
        isSubpixelText = true
        textSize = dpf(18f)
    }
    private val ballLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        color = BALL_TEXT
        letterSpacing = 0.05f
        textSize = dpf(9.5f)
    }
    private val ballLabelShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        color = BALL_TEXT_SHADOW
        letterSpacing = 0.05f
        textSize = dpf(9.5f)
    }
    private val pausedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        color = BALL_TEXT
        letterSpacing = 0.04f
        textSize = dpf(8.5f)
    }
    private val pausedPillBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val cardShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val cardBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        isDither = true
    }
    private val cardBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dpf(1f)
        color = CARD_BORDER
    }
    private val phasePillBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val phasePillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        letterSpacing = 0.03f
        textSize = dpf(12f)
    }
    private val closeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val closeBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dpf(1f)
    }
    private val crossPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dpf(1.8f)
        strokeCap = Paint.Cap.ROUND
        color = CLOSE_ICON
    }
    private val expTimePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif", Typeface.BOLD)
        color = TEXT_DARK
        letterSpacing = -0.01f
        fontFeatureSettings = "tnum"
        isSubpixelText = true
        textSize = dpf(44f)
    }
    private val statusPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        textAlign = Paint.Align.LEFT
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        color = TEXT_MUTED
        letterSpacing = 0.02f
        textSize = dpf(12.5f)
    }
    private val statusDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val barTrackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = TRACK
    }
    private val barFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        isDither = true
    }
    private val taskBulletPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val taskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        textAlign = Paint.Align.LEFT
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        textSize = dpf(11.5f)
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val secondaryFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val secondaryStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dpf(1.2f)
    }
    private val secondaryIconFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val secondaryIconStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val primaryFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        isDither = true
    }
    private val primaryGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        isDither = true
    }
    private val primaryIconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = PRIMARY_ICON
    }
    private val playPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL_AND_STROKE
        strokeWidth = dpf(2.2f)
        strokeJoin = Paint.Join.ROUND
        color = PRIMARY_ICON
    }
    private val buttonPressOverlayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0x261F0F0B.toInt()
    }
    private val buttonLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        color = TEXT_TASK
        textSize = dpf(10f)
    }
    private val primaryLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        textSize = dpf(10f)
    }

    private val ringOval = RectF()
    private val highlightOval = RectF()
    private val iconRect = RectF()
    private val ballPillRect = RectF()
    private val iconPath = Path()

    // 文本度量：在 setState / 尺寸变化时刷新，onDraw 内只读，避免每次绘制分配 FontMetrics。
    private var ballTimeFm = Paint.FontMetrics()
    private var ballLabelFm = Paint.FontMetrics()
    private var pausedFm = Paint.FontMetrics()
    private var phasePillFm = Paint.FontMetrics()
    private var expTimeFm = Paint.FontMetrics()
    private var statusFm = Paint.FontMetrics()
    private var taskFm = Paint.FontMetrics()
    private var buttonLabelFm = Paint.FontMetrics()
    private var primaryLabelFm = Paint.FontMetrics()

    // ---------------------------------------------------------------------------------------------
    // 触摸状态
    // ---------------------------------------------------------------------------------------------

    private var downRawX = 0f
    private var downRawY = 0f
    private var lastRawX = 0f
    private var lastRawY = 0f
    /** 收起态：已超过拖动阈值。 */
    private var dragging = false
    /** 收起态：本次手势确实从 ACTION_DOWN 开始（防止窗口形态切换后把残留事件当拖动）。 */
    private var collapsedGestureActive = false
    private var collapsedPressed = false
    /** 展开态：X 按钮处于按下态。 */
    private var closePressed = false
    /** 展开态：当前被按下的主按钮动作；null 表示没有按钮处于按下态。 */
    private var pressedAction: OrbAction? = null

    init {
        setWillNotDraw(false)
        isClickable = true
        isFocusable = false
        isLongClickable = false
    }

    // ---------------------------------------------------------------------------------------------
    // 公开 API
    // ---------------------------------------------------------------------------------------------

    /** 主线程调用，每秒一次或状态变化时调用；更新数据并重绘。 */
    fun setState(state: OrbState) {
        val previous = this.state
        this.state = state
        val nextActions = when {
            state.extensionLabel != null -> OFFER_ACTIONS
            !state.canSkip -> FOCUS_ACTIONS
            else -> ACTION_ORDER
        }
        if (nextActions !== actions) {
            pressedAction = null
            actions = nextActions
            layoutActions()
        }

        val title = state.taskTitle
        if (title.isNullOrBlank()) {
            taskText = TASK_EMPTY
            taskIsPlaceholder = true
        } else {
            taskText = title
            taskIsPlaceholder = false
        }

        val phaseChanged = previous.phase != state.phase
        if (phaseChanged) {
            palette = paletteFor(state.phase)
            rebuildShaders()
        }
        if (previous.cycleLength != state.cycleLength) {
            layoutDots()
        }
        if (previous.phaseLabel != state.phaseLabel) {
            layoutPhasePill()
        }
        updateCollapsedTextMetrics()
        updateExpandedTextMetrics()
        invalidate()
    }

    /**
     * 宿主在调整窗口尺寸后调用，切换形态并清除所有按压/拖动中间态。
     * 本方法只切换绘制模式，不修改窗口尺寸，也不触发任何回调。
     */
    fun setExpanded(expanded: Boolean) {
        this.expanded = expanded
        resetInteraction(notifyDragEnd = false)
        invalidate()
    }

    /** 当前是否处于展开态。 */
    val isExpanded: Boolean
        get() = expanded

    /** 设置事件监听；传 null 会清掉当前按压/拖动中间态并停止后续回调。 */
    fun setListener(listener: OrbListener?) {
        this.listener = listener
        if (listener == null) {
            resetInteraction(notifyDragEnd = false)
        }
    }

    // ---------------------------------------------------------------------------------------------
    // View 生命周期与触摸
    // ---------------------------------------------------------------------------------------------

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateGeometry(w, h)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        // 没有定时器/属性动画需要注销；这里只清掉按下、拖动等瞬态，避免旧手势在重新挂载后继续生效。
        resetInteraction(notifyDragEnd = false)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        return if (expanded) handleExpandedTouch(event) else handleCollapsedTouch(event)
    }

    /**
     * 收起态手势：
     * - 按下后，位移超过 scaledTouchSlop 才进入拖动；进入拖动后的每一段位移通过
     *   [OrbListener.onOrbDragBy] 增量上报；首次跨越阈值时把按下以来的累计位移一并上报，避免丢位移。
     * - 阈值内抬起视为点击 → [OrbListener.onOrbExpandedChanged]`(true)`。
     * - 拖动结束（UP/CANCEL）回调一次 [OrbListener.onOrbDragEnd]。
     * View 自身不移动窗口，位置更新由宿主完成。
     */
    private fun handleCollapsedTouch(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                collapsedGestureActive = true
                downRawX = event.rawX
                downRawY = event.rawY
                lastRawX = downRawX
                lastRawY = downRawY
                dragging = false
                collapsedPressed = true
                invalidate()
            }

            MotionEvent.ACTION_MOVE -> {
                if (!collapsedGestureActive) return true
                if (!dragging) {
                    val totalDx = event.rawX - downRawX
                    val totalDy = event.rawY - downRawY
                    if (totalDx * totalDx + totalDy * totalDy > touchSlopSq) {
                        dragging = true
                        collapsedPressed = false
                        val stepX = event.rawX - lastRawX
                        val stepY = event.rawY - lastRawY
                        lastRawX = event.rawX
                        lastRawY = event.rawY
                        invalidate()
                        if (stepX != 0f || stepY != 0f) {
                            listener?.onOrbDragBy(stepX, stepY)
                        }
                    }
                } else {
                    val stepX = event.rawX - lastRawX
                    val stepY = event.rawY - lastRawY
                    lastRawX = event.rawX
                    lastRawY = event.rawY
                    if (stepX != 0f || stepY != 0f) {
                        listener?.onOrbDragBy(stepX, stepY)
                    }
                }
            }

            MotionEvent.ACTION_UP -> {
                if (!collapsedGestureActive) return true
                val wasDragging = dragging
                val wasPressed = collapsedPressed
                collapsedGestureActive = false
                dragging = false
                collapsedPressed = false
                invalidate()
                if (wasDragging) {
                    listener?.onOrbDragEnd()
                } else if (wasPressed) {
                    // 阈值内抬起 → 点击展开；宿主收到后调整窗口并调用 setExpanded(true)。
                    listener?.onOrbExpandedChanged(true)
                }
            }

            MotionEvent.ACTION_CANCEL -> {
                if (!collapsedGestureActive) return true
                val wasDragging = dragging
                collapsedGestureActive = false
                dragging = false
                collapsedPressed = false
                invalidate()
                if (wasDragging) {
                    listener?.onOrbDragEnd()
                }
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                // 只响应单指：额外手指按下直接吞掉，不改变当前手势状态。
                return true
            }

            MotionEvent.ACTION_POINTER_UP -> {
                // 多指场景按取消处理，避免 pointer 切换导致浮窗位置跳变。
                if (collapsedGestureActive) {
                    val wasDragging = dragging
                    collapsedGestureActive = false
                    dragging = false
                    collapsedPressed = false
                    invalidate()
                    if (wasDragging) listener?.onOrbDragEnd()
                }
                return true
            }
        }
        return true
    }

    /**
     * 展开态手势：只处理 X 与四个操作按钮；面板空白处与拖动都只消耗事件、不做任何操作。
     * 按下即在对应热区内给按压反馈；移动出热区会取消按压态；只有在原热区内抬起才触发回调。
     */
    private fun handleExpandedTouch(event: MotionEvent): Boolean {
        val x = event.x
        val y = event.y
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                closePressed = false
                pressedAction = null
                if (closeHotRect.contains(x, y)) {
                    closePressed = true
                } else {
                    for (i in actions.indices) {
                        if (actionHotRects[i].contains(x, y)) {
                            pressedAction = actions[i]
                            break
                        }
                    }
                }
                if (closePressed || pressedAction != null) invalidate()
            }

            MotionEvent.ACTION_MOVE -> {
                var changed = false
                if (closePressed && !closeHotRect.contains(x, y)) {
                    closePressed = false
                    changed = true
                }
                val action = pressedAction
                if (action != null) {
                    val index = actionIndex(action)
                    if (!actionHotRects[index].contains(x, y)) {
                        pressedAction = null
                        changed = true
                    }
                }
                if (changed) invalidate()
            }

            MotionEvent.ACTION_UP -> {
                val wasClose = closePressed
                val wasAction = pressedAction
                closePressed = false
                pressedAction = null
                if (wasClose || wasAction != null) invalidate()
                if (wasClose && closeHotRect.contains(x, y)) {
                    // X 只请求收起；宿主收到后调整窗口并调用 setExpanded(false)。
                    listener?.onOrbExpandedChanged(false)
                } else if (wasAction != null) {
                    val index = actionIndex(wasAction)
                    if (actionHotRects[index].contains(x, y)) {
                        listener?.onOrbAction(wasAction)
                    }
                }
            }

            MotionEvent.ACTION_CANCEL -> {
                if (closePressed || pressedAction != null) {
                    closePressed = false
                    pressedAction = null
                    invalidate()
                }
            }
        }
        // 展开态下所有事件都消耗：点空白、拖动都不产生任何业务操作。
        return true
    }

    private fun resetInteraction(notifyDragEnd: Boolean) {
        val wasDragging = dragging && collapsedGestureActive
        collapsedGestureActive = false
        dragging = false
        collapsedPressed = false
        closePressed = false
        pressedAction = null
        if (notifyDragEnd && wasDragging) listener?.onOrbDragEnd()
        invalidate()
    }

    private fun actionIndex(action: OrbAction): Int = actions.indexOf(action)

    // ---------------------------------------------------------------------------------------------
    // 绘制入口
    // ---------------------------------------------------------------------------------------------

    override fun onDraw(canvas: Canvas) {
        if (width <= 0 || height <= 0) return
        if (expanded) drawExpanded(canvas) else drawCollapsed(canvas)
    }

    // ---------------------------------------------------------------------------------------------
    // 收起态绘制
    // ---------------------------------------------------------------------------------------------

    private fun drawCollapsed(canvas: Canvas) {
        val r = ballRadius
        if (r <= 0f) return
        val cx = collapsedCx
        val cy = collapsedCy
        val status = state.status

        // 1. 柔和投影
        canvas.drawCircle(cx, cy + ballShadowOffsetY, ballShadowRadius, ballShadowPaint)

        // 2. 运行态的轻微呼吸光晕：仅在宿主 setState 重绘时按当前时刻重新取相位，无常驻动画。
        if (status == OrbStatus.RUNNING) {
            val phase = (SystemClock.uptimeMillis() % HALO_PERIOD_MS).toFloat() / HALO_PERIOD_MS.toFloat()
            val wave = 0.5f + 0.5f * sin(phase * TWO_PI)
            haloPaint.alpha = (64f + 56f * wave).toInt()
            canvas.drawCircle(cx, cy, haloRadius, haloPaint)
            haloPaint.alpha = 255
        }

        // 3. 球体径向渐变
        canvas.drawCircle(cx, cy, r, bodyPaint)

        // 4. 暂停态：压暗球体（文字仍绘制在后层之上，保持可读）
        if (status == OrbStatus.PAUSED) {
            pausedScrimPaint.color = PAUSED_SCRIM
            canvas.drawCircle(cx, cy, r, pausedScrimPaint)
        }

        // 5. 白色高光弧 + 小高光点，让球面有轻微玻璃质感
        highlightPaint.alpha = when (status) {
            OrbStatus.RUNNING -> 132
            OrbStatus.IDLE -> 92
            OrbStatus.PAUSED -> 48
        }
        highlightPaint.strokeWidth = r * 0.068f
        canvas.drawArc(highlightOval, 203f, 45f, false, highlightPaint)
        specPaint.alpha = when (status) {
            OrbStatus.RUNNING -> 66
            OrbStatus.IDLE -> 44
            OrbStatus.PAUSED -> 22
        }
        canvas.drawCircle(cx - r * 0.36f, cy - r * 0.45f, r * 0.07f, specPaint)

        // 6. 轻按反馈（尚未越过拖动阈值时显示一层极淡的白色蒙层）
        if (collapsedPressed && !dragging) {
            pressOverlayPaint.alpha = 26
            canvas.drawCircle(cx, cy, r, pressOverlayPaint)
            pressOverlayPaint.alpha = 255
        }

        // 7. 外沿进度环：底环 + 阶段色进度弧
        ringTrackPaint.color = 0xFFFFFFFF.toInt()
        ringTrackPaint.alpha = when (status) {
            OrbStatus.RUNNING -> 82
            OrbStatus.PAUSED -> 66
            OrbStatus.IDLE -> 46
        }
        canvas.drawCircle(cx, cy, ringRadius, ringTrackPaint)

        val progress = clampProgress(state.progress)
        if (progress > 0.0005f) {
            ringOval.set(cx - ringRadius, cy - ringRadius, cx + ringRadius, cy + ringRadius)
            val sweep = 360f * progress
            if (status == OrbStatus.RUNNING) {
                ringGlowPaint.color = palette.ring
                ringGlowPaint.alpha = 58
                canvas.drawArc(ringOval, -90f, sweep, false, ringGlowPaint)
                ringGlowPaint.alpha = 255
            }
            ringPaint.color = palette.ring
            ringPaint.alpha = when (status) {
                OrbStatus.RUNNING -> 255
                OrbStatus.PAUSED -> 170
                OrbStatus.IDLE -> 120
            }
            canvas.drawArc(ringOval, -90f, sweep, false, ringPaint)
            ringPaint.alpha = 255
        }

        // 8. 文字：待机/运行显示「阶段小字 + 时间」，暂停显示「时间 + 暂停胶囊」
        if (status == OrbStatus.PAUSED) {
            val timeCy = cy - r * 0.14f
            ballTimePaint.alpha = 238
            drawBallTime(canvas, cx, timeCy)
            ballTimePaint.alpha = 255

            val pillCy = cy + r * 0.50f
            ballPillRect.set(cx - pausedPillW * 0.5f, pillCy - pausedPillH * 0.5f, cx + pausedPillW * 0.5f, pillCy + pausedPillH * 0.5f)
            pausedPillBgPaint.color = PAUSED_PILL_BG
            canvas.drawRoundRect(ballPillRect, pausedPillH * 0.5f, pausedPillH * 0.5f, pausedPillBgPaint)
            val pausedBaseline = pillCy - (pausedFm.ascent + pausedFm.descent) * 0.5f
            canvas.drawText(LABEL_PAUSED, cx, pausedBaseline, pausedPaint)
        } else {
            val labelCy = cy - r * 0.42f
            val labelBaseline = labelCy - (ballLabelFm.ascent + ballLabelFm.descent) * 0.5f
            ballLabelShadowPaint.alpha = if (status == OrbStatus.IDLE) 70 else 105
            canvas.drawText(state.phaseLabel, cx, labelBaseline + dpf(0.55f), ballLabelShadowPaint)
            ballLabelShadowPaint.alpha = 255
            ballLabelPaint.alpha = if (status == OrbStatus.IDLE) 220 else 245
            canvas.drawText(state.phaseLabel, cx, labelBaseline, ballLabelPaint)
            ballLabelPaint.alpha = 255

            val timeCy = cy + r * 0.20f
            ballTimePaint.alpha = 255
            drawBallTime(canvas, cx, timeCy)
        }
    }

    private fun drawBallTime(canvas: Canvas, centerX: Float, centerY: Float) {
        val baseline = centerY - (ballTimeFm.ascent + ballTimeFm.descent) * 0.5f
        canvas.drawText(state.remainingText, centerX, baseline + dpf(0.85f), ballTimeShadowPaint)
        canvas.drawText(state.remainingText, centerX, baseline, ballTimePaint)
    }

    // ---------------------------------------------------------------------------------------------
    // 展开态绘制
    // ---------------------------------------------------------------------------------------------

    private fun drawExpanded(canvas: Canvas) {
        if (cardRect.width() <= 0f || cardRect.height() <= 0f) return

        // 1. 多层模拟阴影（不依赖 setShadowLayer，硬件加速透明窗口里同样稳定）
        for (i in 0 until SHADOW_LAYER_COUNT) {
            cardShadowPaint.color = CARD_SHADOW_COLOR
            cardShadowPaint.alpha = SHADOW_ALPHA[i]
            val radius = cardRadius + SHADOW_GROW_DP[i] * density
            canvas.drawRoundRect(cardShadowRects[i], radius, radius, cardShadowPaint)
        }
        cardShadowPaint.alpha = 255

        // 2. 奶油色卡片底 + 暖色细描边
        canvas.drawRoundRect(cardRect, cardRadius, cardRadius, cardBgPaint)
        canvas.drawRoundRect(cardRect, cardRadius, cardRadius, cardBorderPaint)

        // 3. 顶行左侧：阶段胶囊
        phasePillBgPaint.color = palette.tint
        canvas.drawRoundRect(phasePillRect, phasePillRect.height() * 0.5f, phasePillRect.height() * 0.5f, phasePillBgPaint)
        phasePillPaint.color = palette.accent
        val pillBaseline = (phasePillRect.top + phasePillRect.bottom) * 0.5f - (phasePillFm.ascent + phasePillFm.descent) * 0.5f
        canvas.drawText(state.phaseLabel, (phasePillRect.left + phasePillRect.right) * 0.5f, pillBaseline, phasePillPaint)

        // 4. 顶行右侧：圆形 X 收起按钮
        closeBgPaint.color = if (closePressed) CLOSE_BG_PRESSED else CLOSE_BG
        canvas.drawCircle(closeCx, topRowCenterY, closeRadius, closeBgPaint)
        closeBorderPaint.color = CLOSE_BORDER
        canvas.drawCircle(closeCx, topRowCenterY, closeRadius - closeBorderPaint.strokeWidth * 0.5f, closeBorderPaint)
        crossPaint.color = if (closePressed) palette.accent else CLOSE_ICON
        val arm = closeRadius * 0.30f
        canvas.drawLine(closeCx - arm, topRowCenterY - arm, closeCx + arm, topRowCenterY + arm, crossPaint)
        canvas.drawLine(closeCx + arm, topRowCenterY - arm, closeCx - arm, topRowCenterY + arm, crossPaint)

        // 5. 中部大号倒计时
        val timeBaseline = expTimeCenterY - (expTimeFm.ascent + expTimeFm.descent) * 0.5f
        canvas.drawText(state.remainingText, contentCenterX, timeBaseline, expTimePaint)

        // 6. 状态行：状态色小圆点 + statusText
        val statusTextW = statusPaint.measureText(state.statusText)
        val dotR = dpf(2.6f)
        val dotGap = dpf(6.5f)
        val groupW = dotR * 2f + dotGap + statusTextW
        val groupStart = contentCenterX - groupW * 0.5f
        statusDotPaint.color = when (state.status) {
            OrbStatus.RUNNING -> palette.accent
            OrbStatus.PAUSED -> STATUS_PAUSED_DOT
            OrbStatus.IDLE -> STATUS_IDLE_DOT
        }
        canvas.drawCircle(groupStart + dotR, statusCenterY, dotR, statusDotPaint)
        val statusBaseline = statusCenterY - (statusFm.ascent + statusFm.descent) * 0.5f
        canvas.drawText(state.statusText, groupStart + dotR * 2f + dotGap, statusBaseline, statusPaint)

        // 7. 细进度条：轨道 + 阶段色渐变填充
        canvas.drawRoundRect(progressTrackRect, barHeight * 0.5f, barHeight * 0.5f, barTrackPaint)
        val progress = clampProgress(state.progress)
        if (progress > 0.0005f) {
            val fillW = maxOf(barHeight, contentW * progress).coerceAtMost(contentW)
            progressFillRect.set(contentLeft, barTop, contentLeft + fillW, barTop + barHeight)
            canvas.drawRoundRect(progressFillRect, barHeight * 0.5f, barHeight * 0.5f, barFillPaint)
        }

        // 8. 任务行：阶段色小圆点 + 单行省略号任务名 + 右侧周期圆点
        taskBulletPaint.color = if (taskIsPlaceholder) withAlpha(TEXT_TASK_EMPTY, 150) else palette.accent
        canvas.drawCircle(contentLeft + dpf(2.6f), taskCenterY, dpf(2.6f), taskBulletPaint)

        val taskTextX = contentLeft + dpf(11.5f)
        val dotsReserve = if (dotCount > 0) contentRight - dotStartX + dpf(10f) else 0f
        val taskMaxW = (contentRight - dotsReserve - taskTextX).coerceAtLeast(dpf(12f))
        taskPaint.color = if (taskIsPlaceholder) TEXT_TASK_EMPTY else TEXT_TASK
        val taskBaseline = taskCenterY - (taskFm.ascent + taskFm.descent) * 0.5f
        val fullTaskW = taskPaint.measureText(taskText)
        if (fullTaskW <= taskMaxW) {
            canvas.drawText(taskText, taskTextX, taskBaseline, taskPaint)
        } else {
            // 用 breakText 做单行省略：前缀与 "…" 分开绘制，onDraw 内不产生 substring 分配。
            val ellipsisW = taskPaint.measureText(ELLIPSIS)
            val available = taskMaxW - ellipsisW
            if (available <= 0f) {
                canvas.drawText(ELLIPSIS, taskTextX, taskBaseline, taskPaint)
            } else {
                val count = taskPaint.breakText(taskText, true, available, null)
                if (count > 0) {
                    canvas.drawText(taskText, 0, count, taskTextX, taskBaseline, taskPaint)
                }
                val prefixW = if (count > 0) taskPaint.measureText(taskText, 0, count) else 0f
                canvas.drawText(ELLIPSIS, taskTextX + prefixW, taskBaseline, taskPaint)
            }
        }

        if (dotCount > 0) {
            val rDot = dotDia * 0.5f
            val currentColor = palette.accent
            val doneColor = withAlpha(palette.accent, 0x70)
            for (i in 0 until dotCount) {
                val dx = dotStartX + i * (dotDia + dotGap) + rDot
                dotPaint.color = when {
                    i == state.cycleIndex -> currentColor
                    i < state.cycleIndex -> doneColor
                    else -> DOT_FUTURE
                }
                canvas.drawCircle(dx, taskCenterY, rDot, dotPaint)
            }
        }

        // 9. 底部四枚等距操作按钮
        drawActionButtons(canvas)
    }

    private fun drawActionButtons(canvas: Canvas) {
        val cellW = buttonCellW
        val cy = buttonCenterY
        val r = buttonRadius

        for (i in actions.indices) {
            val action = actions[i]
            val cx = contentLeft + cellW * (i + 0.5f)
            val pressed = pressedAction == action

            if (action == OrbAction.TOGGLE_PAUSE) {
                // 主按钮：阶段色柔和投影 + 渐变填充圆
                canvas.drawCircle(cx, cy + dpf(1.2f), r + dpf(5.5f), primaryGlowPaint)
                canvas.drawCircle(cx, cy, r, primaryFillPaint)
                if (pressed) {
                    canvas.drawCircle(cx, cy, r, buttonPressOverlayPaint)
                }
                if (state.primaryActionShowsResume) {
                    // 播放三角：FILL_AND_STROKE + ROUND join 让尖角略带圆润
                    iconPath.reset()
                    iconPath.moveTo(cx - dpf(4.0f), cy - dpf(5.6f))
                    iconPath.lineTo(cx + dpf(5.4f), cy)
                    iconPath.lineTo(cx - dpf(4.0f), cy + dpf(5.6f))
                    iconPath.close()
                    canvas.drawPath(iconPath, playPaint)
                } else {
                    // 暂停双竖条
                    val barW = dpf(4.2f)
                    val barH = dpf(14f)
                    val gap = dpf(4.6f)
                    val totalW = barW * 2f + gap
                    val left = cx - totalW * 0.5f
                    val top = cy - barH * 0.5f
                    val corner = barW * 0.45f
                    iconRect.set(left, top, left + barW, top + barH)
                    canvas.drawRoundRect(iconRect, corner, corner, primaryIconPaint)
                    iconRect.set(left + barW + gap, top, left + totalW, top + barH)
                    canvas.drawRoundRect(iconRect, corner, corner, primaryIconPaint)
                }
            } else {
                // 次级按钮：浅色描边圆 + 暖棕图标；按下时换成阶段色浅底/描边/图标
                secondaryFillPaint.color = if (pressed) palette.pressedTint else BUTTON_FILL
                canvas.drawCircle(cx, cy, r, secondaryFillPaint)
                secondaryStrokePaint.color = if (pressed) withAlpha(palette.accent, 0xB0) else BUTTON_OUTLINE
                canvas.drawCircle(cx, cy, r - secondaryStrokePaint.strokeWidth * 0.5f, secondaryStrokePaint)
                val iconColor = if (pressed) palette.accent else TEXT_SECONDARY_ICON

                when (action) {
                    OrbAction.OVERTIME -> {
                        secondaryIconStrokePaint.color = iconColor
                        val arm = dpf(6f)
                        canvas.drawLine(cx - arm, cy, cx + arm, cy, secondaryIconStrokePaint)
                        canvas.drawLine(cx, cy - arm, cx, cy + arm, secondaryIconStrokePaint)
                    }
                    OrbAction.SKIP -> {
                        // 跳过：右指三角 + 竖条
                        iconPath.reset()
                        iconPath.moveTo(cx - dpf(5.2f), cy - dpf(5.0f))
                        iconPath.lineTo(cx + dpf(1.8f), cy)
                        iconPath.lineTo(cx - dpf(5.2f), cy + dpf(5.0f))
                        iconPath.close()
                        secondaryIconFillPaint.color = iconColor
                        canvas.drawPath(iconPath, secondaryIconFillPaint)
                        secondaryIconStrokePaint.color = iconColor
                        secondaryIconStrokePaint.strokeWidth = dpf(2.1f)
                        canvas.drawLine(cx + dpf(5.0f), cy - dpf(5.0f), cx + dpf(5.0f), cy + dpf(5.0f), secondaryIconStrokePaint)
                    }

                    OrbAction.STOP -> {
                        // 停止：圆角实心方块
                        secondaryIconFillPaint.color = iconColor
                        iconRect.set(cx - dpf(5.2f), cy - dpf(5.2f), cx + dpf(5.2f), cy + dpf(5.2f))
                        canvas.drawRoundRect(iconRect, dpf(2.0f), dpf(2.0f), secondaryIconFillPaint)
                    }

                    OrbAction.OPEN_APP -> {
                        // 打开番茄钟：窗口轮廓 + 指向右上方的箭头（外跳图标）
                        secondaryIconStrokePaint.color = iconColor
                        secondaryIconStrokePaint.strokeWidth = dpf(1.7f)
                        iconPath.reset()
                        iconPath.moveTo(cx - dpf(1.6f), cy - dpf(2.2f))
                        iconPath.lineTo(cx - dpf(5.4f), cy - dpf(2.2f))
                        iconPath.lineTo(cx - dpf(5.4f), cy + dpf(5.4f))
                        iconPath.lineTo(cx + dpf(2.2f), cy + dpf(5.4f))
                        iconPath.lineTo(cx + dpf(2.2f), cy + dpf(1.6f))
                        iconPath.moveTo(cx - dpf(1.0f), cy + dpf(1.2f))
                        iconPath.lineTo(cx + dpf(5.2f), cy - dpf(5.0f))
                        iconPath.moveTo(cx + dpf(0.2f), cy - dpf(5.0f))
                        iconPath.lineTo(cx + dpf(5.2f), cy - dpf(5.0f))
                        iconPath.lineTo(cx + dpf(5.2f), cy)
                        canvas.drawPath(iconPath, secondaryIconStrokePaint)
                    }

                    OrbAction.TOGGLE_PAUSE -> Unit
                }
            }
        }

        // 按钮下方标签：主按钮文字由 state.primaryActionLabel 传入，其余三个固定
        val secondaryBaseline = labelCenterY - (buttonLabelFm.ascent + buttonLabelFm.descent) * 0.5f
        val primaryBaseline = labelCenterY - (primaryLabelFm.ascent + primaryLabelFm.descent) * 0.5f
        primaryLabelPaint.color = palette.accent
        for (i in actions.indices) {
            val cx = contentLeft + cellW * (i + 0.5f)
            when (actions[i]) {
                OrbAction.TOGGLE_PAUSE -> canvas.drawText(state.primaryActionLabel, cx, primaryBaseline, primaryLabelPaint)
                OrbAction.SKIP -> canvas.drawText(LABEL_SKIP, cx, secondaryBaseline, buttonLabelPaint)
                OrbAction.OVERTIME -> canvas.drawText(state.extensionLabel.orEmpty(), cx, secondaryBaseline, buttonLabelPaint)
                OrbAction.STOP -> canvas.drawText(if (state.status == OrbStatus.IDLE) "结束学习" else LABEL_STOP, cx, secondaryBaseline, buttonLabelPaint)
                OrbAction.OPEN_APP -> canvas.drawText(LABEL_OPEN, cx, secondaryBaseline, buttonLabelPaint)
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // 几何 / 文本度量 / 渐变缓存
    // ---------------------------------------------------------------------------------------------

    private fun updateGeometry(w: Int, h: Int) {
        if (w <= 0 || h <= 0) return
        val wf = w.toFloat()
        val hf = h.toFloat()

        // ---- 收起态：球体居中，球径不超过窗口可容纳尺寸（保留外环/光晕空间） ----
        collapsedCx = wf * 0.5f
        collapsedCy = hf * 0.5f
        val desiredRadius = dpf(BALL_DIAMETER_DP * 0.5f)
        val minSide = minOf(wf, hf)
        val maxRadius = minSide * 0.5f - dpf(7.2f)
        ballRadius = if (maxRadius > dpf(12f)) minOf(desiredRadius, maxRadius) else maxOf(minSide * 0.36f, 1f)
        ringRadius = ballRadius + dpf(2.3f)
        haloRadius = ringRadius + dpf(4.8f)
        ballShadowRadius = ballRadius + dpf(5.6f)
        ballShadowOffsetY = dpf(2.6f)
        highlightOval.set(
            collapsedCx - ballRadius * 0.71f,
            collapsedCy - ballRadius * 0.71f,
            collapsedCx + ballRadius * 0.71f,
            collapsedCy + ballRadius * 0.71f,
        )

        // ---- 展开态：四周留出阴影留白，内部位置随视图实际宽高自适应 ----
        val inset = minOf(dpf(10f), wf * 0.08f, hf * 0.08f)
        cardRect.set(inset, inset, wf - inset, hf - inset)
        cardRadius = minOf(dpf(28f), cardRect.width() * 0.25f, cardRect.height() * 0.25f)

        for (i in 0 until SHADOW_LAYER_COUNT) {
            val grow = SHADOW_GROW_DP[i] * density
            val offsetY = SHADOW_OFFSET_DP[i] * density
            cardShadowRects[i].set(
                cardRect.left - grow,
                cardRect.top - grow + offsetY,
                cardRect.right + grow,
                cardRect.bottom + grow + offsetY,
            )
        }

        val padH = minOf(dpf(20f), cardRect.width() * 0.08f)
        contentLeft = cardRect.left + padH
        contentRight = cardRect.right - padH
        contentW = maxOf(1f, contentRight - contentLeft)
        contentCenterX = (contentLeft + contentRight) * 0.5f
        cardTop = cardRect.top
        cardBottom = cardRect.bottom

        // 顶部行：左侧胶囊、右侧 X。垂直位置相对卡片顶部；其余内容相对卡片底部锚定，
        // 这样窗口高度在合理范围内变化时底部按钮组与标签仍贴近卡片底边。
        topRowCenterY = cardTop + minOf(dpf(15f), cardRect.height() * 0.05f) + dpf(16f)
        closeRadius = minOf(dpf(16f), maxOf(1f, contentW * 0.065f))
        closeCx = contentRight - closeRadius
        closeHotRect.set(
            closeCx - dpf(22f),
            topRowCenterY - dpf(22f),
            closeCx + dpf(22f),
            topRowCenterY + dpf(22f),
        )

        expTimeCenterY = cardBottom - dpf(210f)
        statusCenterY = cardBottom - dpf(174f)
        barTop = cardBottom - dpf(148f)
        barHeight = dpf(6f)
        progressTrackRect.set(contentLeft, barTop, contentRight, barTop + barHeight)
        taskCenterY = cardBottom - dpf(116f)
        buttonCenterY = cardBottom - dpf(60f)
        labelCenterY = cardBottom - dpf(26f)
        buttonRadius = dpf(24f)
        layoutActions()
        layoutPhasePill()
        layoutDots()
        updateCollapsedTextMetrics()
        updateExpandedTextMetrics()
        rebuildShaders()
        invalidate()
    }

    private fun layoutActions() {
        buttonCellW = contentW / actions.size.toFloat()

        for (i in actions.indices) {
            val left = contentLeft + buttonCellW * i
            actionHotRects[i].set(
                left,
                buttonCenterY - dpf(26f),
                left + buttonCellW,
                labelCenterY + dpf(14f),
            )
        }
    }

    /** 阶段胶囊宽度随阶段文字变化；限制最大宽度不侵入右侧 X 的视觉区域。 */
    private fun layoutPhasePill() {
        if (contentW <= 0f || closeCx <= 0f) return
        val padH = dpf(13f)
        val maxPillW = maxOf(1f, closeCx - closeRadius - dpf(10f) - contentLeft)
        val maxTextW = maxOf(1f, maxPillW - padH * 2f)
        phasePillPaint.textSize = fitTextSize(phasePillPaint, state.phaseLabel, dpf(12f), maxTextW, dpf(7f))
        val textW = phasePillPaint.measureText(state.phaseLabel)
        val pillW = minOf(maxPillW, textW + padH * 2f)
        phasePillRect.set(contentLeft, topRowCenterY - dpf(14f), contentLeft + pillW, topRowCenterY + dpf(14f))
        phasePillFm = phasePillPaint.fontMetrics
    }

    /**
     * 周期圆点布局：优先 5dp 点 + 4dp 间距；数量较多时等比缩小以留在右侧区域。
     * 为防异常大的 cycleLength 拖慢绘制，最多绘制 [MAX_DOTS] 个；<= 0 时不绘制。
     */
    private fun layoutDots() {
        val raw = state.cycleLength
        if (raw <= 0 || contentW <= 0f) {
            dotCount = 0
            dotDia = 0f
            dotGap = 0f
            dotTotalW = 0f
            dotStartX = contentRight
            return
        }
        val count = raw.coerceAtMost(MAX_DOTS)
        val preferredDia = dpf(5f)
        val preferredGap = dpf(4f)
        val preferredW = count * preferredDia + (count - 1) * preferredGap
        val maxW = minOf(contentW * 0.42f, dpf(118f))
        val scale = if (preferredW > maxW && preferredW > 0f) maxW / preferredW else 1f
        dotCount = count
        dotDia = (preferredDia * scale).coerceAtLeast(dpf(1.5f))
        dotGap = preferredGap * scale
        dotTotalW = dotCount * dotDia + (dotCount - 1) * dotGap
        dotStartX = contentRight - dotTotalW
    }

    private fun updateCollapsedTextMetrics() {
        val baseTime = dpf(18f)
        val maxTimeW = if (ballRadius > 0f) ballRadius * 1.42f else baseTime * 5f
        ballTimePaint.textSize = fitTextSize(ballTimePaint, state.remainingText, baseTime, maxTimeW, dpf(10f))
        ballTimeShadowPaint.textSize = ballTimePaint.textSize
        ballTimeFm = ballTimePaint.fontMetrics

        val baseLabel = dpf(9.5f)
        val maxLabelW = if (ballRadius > 0f) ballRadius * 1.30f else baseLabel * 4f
        ballLabelPaint.textSize = fitTextSize(ballLabelPaint, state.phaseLabel, baseLabel, maxLabelW, dpf(7f))
        ballLabelShadowPaint.textSize = ballLabelPaint.textSize
        ballLabelFm = ballLabelPaint.fontMetrics

        pausedPaint.textSize = dpf(8.5f)
        pausedFm = pausedPaint.fontMetrics
        pausedPillW = pausedPaint.measureText(LABEL_PAUSED) + dpf(12f)
        pausedPillH = dpf(16f)
    }

    private fun updateExpandedTextMetrics() {
        val baseTime = dpf(44f)
        val maxTimeW = if (contentW > 0f) contentW * 0.94f else baseTime * 5f
        expTimePaint.textSize = fitTextSize(expTimePaint, state.remainingText, baseTime, maxTimeW, dpf(22f))
        expTimeFm = expTimePaint.fontMetrics

        val baseStatus = dpf(12.5f)
        val maxStatusW = if (contentW > 0f) contentW - dpf(20f) else baseStatus * 10f
        statusPaint.textSize = fitTextSize(statusPaint, state.statusText, baseStatus, maxStatusW, dpf(8f))
        statusFm = statusPaint.fontMetrics

        taskPaint.textSize = dpf(11.5f)
        taskFm = taskPaint.fontMetrics

        val maxLabelW = if (buttonCellW > 0f) buttonCellW - dpf(4f) else dpf(50f)
        // 次级按钮文字共享一支画笔：以最长的「打开番茄钟」为基准适配，窄窗口下也不会溢出。
        buttonLabelPaint.textSize = fitTextSize(buttonLabelPaint, LABEL_OPEN, dpf(10f), maxLabelW, dpf(7f))
        buttonLabelFm = buttonLabelPaint.fontMetrics
        primaryLabelPaint.textSize = fitTextSize(primaryLabelPaint, state.primaryActionLabel, dpf(10f), maxLabelW, dpf(7f))
        primaryLabelFm = primaryLabelPaint.fontMetrics
    }

    /**
     * 渐变/着色器只在尺寸或阶段变化时重建，onDraw 只做绘制，不产生新对象。
     */
    private fun rebuildShaders() {
        if (ballRadius > 0f) {
            val r = ballRadius
            bodyPaint.shader = RadialGradient(
                collapsedCx - r * 0.28f,
                collapsedCy - r * 0.36f,
                r * 1.50f,
                intArrayOf(palette.ballLight, palette.ballMid, palette.ballDark),
                floatArrayOf(0f, 0.30f, 1f),
                Shader.TileMode.CLAMP,
            )
            haloPaint.shader = RadialGradient(
                collapsedCx,
                collapsedCy,
                haloRadius,
                intArrayOf(withAlpha(palette.halo, 180), withAlpha(palette.halo, 130), withAlpha(palette.halo, 0)),
                floatArrayOf(0f, 0.74f, 1f),
                Shader.TileMode.CLAMP,
            )
            ballShadowPaint.shader = RadialGradient(
                collapsedCx,
                collapsedCy + ballShadowOffsetY,
                ballShadowRadius,
                intArrayOf(0x3D2A1510, 0x242A1510, 0x002A1510),
                floatArrayOf(0f, 0.68f, 1f),
                Shader.TileMode.CLAMP,
            )
        }

        if (cardRect.width() > 0f && cardRect.height() > 0f && contentW > 0f) {
            cardBgPaint.shader = LinearGradient(
                0f,
                cardRect.top,
                0f,
                cardRect.bottom,
                CARD_BG_TOP,
                CARD_BG_BOTTOM,
                Shader.TileMode.CLAMP,
            )
            barFillPaint.shader = LinearGradient(
                contentLeft,
                0f,
                contentRight,
                0f,
                palette.barStart,
                palette.barEnd,
                Shader.TileMode.CLAMP,
            )
            val primaryCx = contentLeft + buttonCellW * 0.5f
            primaryFillPaint.shader = LinearGradient(
                primaryCx - buttonRadius,
                buttonCenterY - buttonRadius,
                primaryCx + buttonRadius,
                buttonCenterY + buttonRadius,
                palette.buttonStart,
                palette.buttonEnd,
                Shader.TileMode.CLAMP,
            )
            primaryGlowPaint.shader = RadialGradient(
                primaryCx,
                buttonCenterY + dpf(1.2f),
                buttonRadius + dpf(5.5f),
                intArrayOf(
                    withAlpha(palette.buttonEnd, 110),
                    withAlpha(palette.buttonEnd, 45),
                    withAlpha(palette.buttonEnd, 0),
                ),
                floatArrayOf(0f, 0.82f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
    }

    // ---------------------------------------------------------------------------------------------
    // 小工具
    // ---------------------------------------------------------------------------------------------

    private fun dpf(value: Float): Float = value * density

    private fun clampProgress(progress: Float): Float {
        return if (progress.isNaN()) 0f else progress.coerceIn(0f, 1f)
    }

    /** 以 preferredSize 为优先字号；测量宽度超过 maxWidth 时按比例缩小，不低于 minSize。 */
    private fun fitTextSize(paint: Paint, text: String, preferredSize: Float, maxWidth: Float, minSize: Float): Float {
        if (preferredSize <= 0f) return 0f
        paint.textSize = preferredSize
        if (maxWidth <= 0f || text.isEmpty()) return preferredSize
        val measured = paint.measureText(text)
        if (measured <= maxWidth || measured <= 0f) return preferredSize
        return maxOf(minSize, preferredSize * maxWidth / measured)
    }

    private fun paletteFor(phase: OrbPhase): PhasePalette = when (phase) {
        OrbPhase.FOCUS -> FOCUS_PALETTE
        OrbPhase.SHORT_BREAK -> SHORT_BREAK_PALETTE
        OrbPhase.LONG_BREAK -> LONG_BREAK_PALETTE
    }
}

// -------------------------------------------------------------------------------------------------
// 文件内私有常量与调色板
// -------------------------------------------------------------------------------------------------

private const val ACTION_COUNT = 4
private const val SHADOW_LAYER_COUNT = 5
private const val MAX_DOTS = 24
private const val HALO_PERIOD_MS = 2600L
private const val TWO_PI = 6.2831855f

private const val TASK_EMPTY = "未关联任务"
private const val LABEL_PAUSED = "暂停"
private const val LABEL_SKIP = "跳过"
private const val LABEL_STOP = "停止"
private const val LABEL_OPEN = "打开应用"
private const val ELLIPSIS = "…"

private val OFFER_ACTIONS = arrayOf(OrbAction.TOGGLE_PAUSE, OrbAction.OVERTIME, OrbAction.STOP, OrbAction.OPEN_APP)
private val FOCUS_ACTIONS = arrayOf(OrbAction.TOGGLE_PAUSE, OrbAction.STOP, OrbAction.OPEN_APP)
private val ACTION_ORDER = arrayOf(
    OrbAction.TOGGLE_PAUSE,
    OrbAction.SKIP,
    OrbAction.STOP,
    OrbAction.OPEN_APP,
)

// 展开卡片（暖色奶油白，自包含，保证盖在任意应用上都有足够对比度）
private val CARD_BG_TOP = 0xFFFFFCF8.toInt()
private val CARD_BG_BOTTOM = 0xFFFFF5ED.toInt()
private val CARD_BORDER = 0xFFF0D6C8.toInt()
private val CARD_SHADOW_COLOR = 0xFF2B1A15.toInt()
private val TEXT_DARK = 0xFF2B1A15.toInt()
private val TEXT_MUTED = 0xFF8A6A5E.toInt()
private val TEXT_TASK = 0xFF6B4A3F.toInt()
private val TEXT_TASK_EMPTY = 0xFFA58C81.toInt()
private val TEXT_SECONDARY_ICON = 0xFF64463C.toInt()
private val TRACK = 0xFFF3E1D8.toInt()
private val DOT_FUTURE = 0xFFEAD6CB.toInt()
private val BUTTON_FILL = 0xFFFFFCF9.toInt()
private val BUTTON_OUTLINE = 0xFFEDD8CD.toInt()
private val CLOSE_BG = 0xFFFAEEE7.toInt()
private val CLOSE_BG_PRESSED = 0xFFF3DED3.toInt()
private val CLOSE_BORDER = 0xFFF0D9CD.toInt()
private val CLOSE_ICON = 0xFF7D5C50.toInt()
private val PRIMARY_ICON = 0xFFFFFCF8.toInt()
private val STATUS_PAUSED_DOT = 0xFFC28A2C.toInt()
private val STATUS_IDLE_DOT = 0xFFBBA69B.toInt()

// 圆球上的奶油色文字、深色投影与暂停蒙层
private val BALL_TEXT = 0xFFFFFBF5.toInt()
private val BALL_TEXT_SHADOW = 0x821F0D09.toInt()
private val PAUSED_SCRIM = 0x5C2A1510.toInt()
private val PAUSED_PILL_BG = 0x66291510.toInt()

private val SHADOW_GROW_DP = floatArrayOf(3.6f, 2.8f, 2.0f, 1.2f, 0.5f)
private val SHADOW_OFFSET_DP = floatArrayOf(2.6f, 2.2f, 1.8f, 1.5f, 1.2f)
private val SHADOW_ALPHA = intArrayOf(7, 9, 11, 14, 17)

/**
 * 各阶段调色板：
 * - FOCUS：番茄珊瑚红球 + 暖金/奶油进度环 + 番茄红按钮；
 * - SHORT_BREAK：薄荷绿球 + 薄荷奶油环；
 * - LONG_BREAK：薰衣草靛蓝球 + 淡紫环。
 */
private class PhasePalette(
    val ballLight: Int,
    val ballMid: Int,
    val ballDark: Int,
    val barStart: Int,
    val barEnd: Int,
    val buttonStart: Int,
    val buttonEnd: Int,
    val accent: Int,
    val tint: Int,
    val pressedTint: Int,
    val ring: Int,
    val halo: Int,
)

private val FOCUS_PALETTE = PhasePalette(
    ballLight = 0xFFFFB199.toInt(),
    ballMid = 0xFFF06A4D.toInt(),
    ballDark = 0xFFDC4A32.toInt(),
    barStart = 0xFFFF8A6B.toInt(),
    barEnd = 0xFFE8553E.toInt(),
    buttonStart = 0xFFF26B4E.toInt(),
    buttonEnd = 0xFFDA4832.toInt(),
    accent = 0xFFC2412B.toInt(),
    tint = 0xFFFFE8E0.toInt(),
    pressedTint = 0xFFFCEAE3.toInt(),
    ring = 0xFFFFE4AE.toInt(),
    halo = 0xFFFF9B7D.toInt(),
)

private val SHORT_BREAK_PALETTE = PhasePalette(
    ballLight = 0xFF9ADFCB.toInt(),
    ballMid = 0xFF44A58A.toInt(),
    ballDark = 0xFF2B8770.toInt(),
    barStart = 0xFF8ED8C0.toInt(),
    barEnd = 0xFF4FAE92.toInt(),
    buttonStart = 0xFF58B89C.toInt(),
    buttonEnd = 0xFF338F75.toInt(),
    accent = 0xFF267A63.toInt(),
    tint = 0xFFE1F3EB.toInt(),
    pressedTint = 0xFFE7F4EF.toInt(),
    ring = 0xFFE4FFF3.toInt(),
    halo = 0xFF6FC9AE.toInt(),
)

private val LONG_BREAK_PALETTE = PhasePalette(
    ballLight = 0xFFC0C4FA.toInt(),
    ballMid = 0xFF8089E2.toInt(),
    ballDark = 0xFF5D66C8.toInt(),
    barStart = 0xFFA7AEF0.toInt(),
    barEnd = 0xFF7B84DC.toInt(),
    buttonStart = 0xFF8A93E6.toInt(),
    buttonEnd = 0xFF5F6ACD.toInt(),
    accent = 0xFF5260BD.toInt(),
    tint = 0xFFE9ECFC.toInt(),
    pressedTint = 0xFFEBEEFB.toInt(),
    ring = 0xFFEFE9FF.toInt(),
    halo = 0xFFA5ABF5.toInt(),
)

private fun withAlpha(color: Int, alpha: Int): Int {
    return (color and 0x00FFFFFF) or ((alpha.coerceIn(0, 255)) shl 24)
}
