package com.focus.tomato.ui.timer

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.focus.tomato.domain.model.Phase
import com.focus.tomato.domain.model.TimerStatus
import com.focus.tomato.ui.theme.FocusTheme
import kotlin.math.cos
import kotlin.math.sin

/** 阶段对应的环形渐变配色。 */
@Composable
fun phaseGradientColors(phase: Phase): Pair<Color, Color> {
    val colors = FocusTheme.colors
    return when (phase) {
        Phase.FOCUS -> colors.focusStart to colors.focusEnd
        Phase.SHORT_BREAK -> colors.shortBreakStart to colors.shortBreakEnd
        Phase.LONG_BREAK -> colors.longBreakStart to colors.longBreakEnd
    }
}

/**
 * 番茄钟主环：轨道 + 线性渐变进度弧 + 呼吸外发光 + 进度端点圆点。
 * 中央内容由调用方通过 [content] 提供（阶段名 / 剩余时间 / 周期圆点）。
 */
@Composable
fun FocusRing(
    progress: Float,
    phase: Phase,
    status: TimerStatus,
    modifier: Modifier = Modifier,
    ringSize: Dp = 286.dp,
    strokeWidth: Dp = 16.dp,
    content: @Composable () -> Unit,
) {
    val colors = FocusTheme.colors
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 900, easing = LinearEasing),
        label = "ringProgress",
    )
    val (startColor, endColor) = phaseGradientColors(phase)

    // 仅运行中做呼吸发光，静止时不耗电。
    val glowAlpha = if (status == TimerStatus.RUNNING) {
        val transition = rememberInfiniteTransition(label = "ringGlow")
        val pulse by transition.animateFloat(
            initialValue = 0.10f,
            targetValue = 0.30f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1400, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "glowPulse",
        )
        pulse
    } else {
        0.06f
    }

    Box(modifier = modifier.size(ringSize), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(ringSize)) {
            val stroke = strokeWidth.toPx()
            val glowExtra = 8.dp.toPx()
            val inset = (stroke + glowExtra) / 2f
            val arcTopLeft = Offset(inset, inset)
            val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
            val radius = arcSize.width / 2f

            // 轨道
            drawArc(
                color = colors.ringTrack,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )

            if (animatedProgress > 0.002f) {
                val sweep = 360f * animatedProgress
                // 外发光
                drawArc(
                    color = colors.ringGlow.copy(alpha = glowAlpha),
                    startAngle = -90f,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = Stroke(width = stroke + glowExtra * 2f, cap = StrokeCap.Round),
                )
                // 渐变进度
                drawArc(
                    brush = Brush.linearGradient(
                        colors = listOf(endColor, startColor),
                        start = Offset(size.width, 0f),
                        end = Offset(0f, size.height),
                    ),
                    startAngle = -90f,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
                // 端点圆点
                val angleRad = Math.toRadians(((-90f + sweep).toDouble()))
                val centerX = (size.width / 2f) + radius * cos(angleRad).toFloat()
                val centerY = (size.height / 2f) + radius * sin(angleRad).toFloat()
                val dotCenter = Offset(centerX, centerY)
                drawCircle(color = colors.card, radius = stroke * 0.62f, center = dotCenter)
                drawCircle(color = startColor, radius = stroke * 0.34f, center = dotCenter)
            }
        }
        content()
    }
}

/**
 * 番茄周期圆点：已完成实心、当前高亮带外环、未来空心。
 */
@Composable
fun CycleDots(
    cycleIndex: Int,
    cycleLength: Int,
    modifier: Modifier = Modifier,
) {
    if (cycleLength <= 0) return
    val colors = FocusTheme.colors
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (index in 0 until cycleLength) {
            val isDone = index < cycleIndex
            val isCurrent = index == cycleIndex
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .size(if (isCurrent) 18.dp else 10.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                isCurrent -> colors.ringGlow.copy(alpha = 0.18f)
                                isDone -> colors.ringGlow
                                else -> colors.ringTrack
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isCurrent) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(colors.ringGlow),
                        )
                    }
                }
            }
        }
    }
}

/**
 * 环形中央内容：阶段胶囊 + 剩余时间 + 状态文案 + 周期圆点。
 */
@Composable
fun RingCenterContent(
    phaseLabel: String,
    timeText: String,
    statusText: String,
    cycleIndex: Int,
    cycleLength: Int,
    phaseColor: Color,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = phaseLabel,
            style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
            color = phaseColor,
            modifier = Modifier
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(percent = 50))
                .background(phaseColor.copy(alpha = 0.12f))
                .border(1.dp, phaseColor.copy(alpha = 0.24f), androidx.compose.foundation.shape.RoundedCornerShape(percent = 50))
                .padding(horizontal = 14.dp, vertical = 5.dp),
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = timeText,
            style = androidx.compose.material3.MaterialTheme.typography.displayMedium,
            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = statusText,
            style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(14.dp))
        CycleDots(cycleIndex = cycleIndex, cycleLength = cycleLength)
    }
}