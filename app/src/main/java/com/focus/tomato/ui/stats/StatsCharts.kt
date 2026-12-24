package com.focus.tomato.ui.stats

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.focus.tomato.R
import com.focus.tomato.domain.model.DayStat
import com.focus.tomato.domain.model.HourStat
import com.focus.tomato.ui.theme.FocusTheme
import com.focus.tomato.ui.theme.PillShape
import java.time.LocalDate

/**
 * 近 7 天柱状图：每天一个可点击的整列（数值 + 轨道柱 + 星期），
 * 今天用品牌色高亮，数值直接标在柱子上方，便于一眼读出每天专注了多少分钟。
 * 点击任意一列会回调对应日期（用于查看当天明细）。
 */
@Composable
fun WeekBarChart(
    days: List<DayStat>,
    modifier: Modifier = Modifier,
    onDayClick: (LocalDate) -> Unit = {},
) {
    val colors = FocusTheme.colors
    val data = remember(days) { days.takeLast(7) }
    val maxMinutes = remember(data) { data.maxOfOrNull { it.focusMinutes }?.coerceAtLeast(1) ?: 1 }
    val primary = MaterialTheme.colorScheme.primary
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        data.forEachIndexed { index, day ->
            val isToday = index == data.lastIndex
            val hasFocus = day.focusMinutes > 0
            val ratio = if (!hasFocus) 0f else (day.focusMinutes.toFloat() / maxMinutes).coerceIn(0.10f, 1f)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { onDayClick(day.date) },
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = day.focusMinutes.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = when {
                        isToday && hasFocus -> primary
                        hasFocus -> onSurfaceVariant
                        else -> onSurfaceVariant.copy(alpha = 0.45f)
                    },
                    maxLines = 1,
                )
                Spacer(Modifier.height(5.dp))
                Box(
                    modifier = Modifier
                        .height(118.dp)
                        .width(24.dp)
                        .clip(PillShape)
                        .background(colors.ringTrack),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    if (hasFocus) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .fillMaxHeight(ratio)
                                .clip(PillShape)
                                .background(Brush.verticalGradient(listOf(colors.barStrong, colors.barSoft))),
                        )
                    } else {
                        // 0 值：底部留一个小圆点，表示当天没有专注记录。
                        Box(
                            modifier = Modifier
                                .padding(bottom = 6.dp)
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(onSurfaceVariant.copy(alpha = 0.32f)),
                        )
                    }
                }
                Spacer(Modifier.height(7.dp))
                Text(
                    text = weekdayShortLabel(day.date.dayOfWeek.value),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isToday) primary else onSurfaceVariant,
                    fontWeight = if (isToday) FontWeight.Bold else FontWeight.Medium,
                )
            }
        }
    }
}

/**
 * 近 30 天热力矩阵：10 列 × 3 行圆角方格，颜色按当天专注分钟相对最大值分 4 档。
 * 今天的格子带品牌色描边；点击某一格会回调对应日期（用于查看当天明细）。
 */
@Composable
fun MonthHeatmap(
    days: List<DayStat>,
    modifier: Modifier = Modifier,
    onDayClick: (LocalDate) -> Unit = {},
) {
    val colors = FocusTheme.colors
    val data = remember(days) { days.takeLast(30) }
    val maxMinutes = remember(data) { data.maxOfOrNull { it.focusMinutes }?.coerceAtLeast(1) ?: 1 }
    val emptyColor = colors.ringTrack
    val shape = RoundedCornerShape(8.dp)
    val todayRing = MaterialTheme.colorScheme.primary.copy(alpha = 0.70f)

    Column(modifier = modifier.fillMaxWidth()) {
        val rows = remember(data) { data.chunked(10) }
        val lastIndex = data.lastIndex
        rows.forEachIndexed { rowIndex, row ->
            if (rowIndex > 0) Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                row.forEachIndexed { columnIndex, day ->
                    val level = heatLevelOf(day.focusMinutes, maxMinutes)
                    val cellColor = if (level == 0) emptyColor else colors.heatLevels[level]
                    val isToday = rowIndex * 10 + columnIndex == lastIndex
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(1f)
                            .clip(shape)
                            .background(cellColor)
                            .then(
                                if (isToday) {
                                    Modifier.border(1.5.dp, todayRing, shape)
                                } else {
                                    Modifier
                                },
                            )
                            .clickable { onDayClick(day.date) },
                    )
                }
                repeat(10 - row.size) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.ui_stats_heat_less),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                colors.heatLevels.forEach { color ->
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(color),
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.ui_stats_heat_more),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = stringResource(
                    R.string.ui_stats_date_range,
                    stringResource(R.string.ui_stats_date_30d_label),
                    stringResource(R.string.ui_stats_date_today_label),
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * 24 小时专注分布：24 根细柱，每 6 小时一个刻度标签。
 * 点击某一根柱子会回调对应小时（用于查看该小时明细）。
 */
@Composable
fun HourDistributionChart(
    hours: List<HourStat>,
    modifier: Modifier = Modifier,
    onHourClick: (Int) -> Unit = {},
) {
    val colors = FocusTheme.colors
    val data = remember(hours) {
        val byHour = hours.associateBy { it.hour }
        (0 until 24).map { hour ->
            byHour[hour] ?: HourStat(hour = hour, focusMinutes = 0)
        }
    }
    val maxMinutes = remember(data) { data.maxOfOrNull { it.focusMinutes }?.coerceAtLeast(1) ?: 1 }
    val strong = colors.barStrong
    val soft = colors.barSoft
    val track = colors.ringTrack

    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(96.dp)
                .pointerInput(data) {
                    detectTapGestures { offset ->
                        val slot = size.width / 24f
                        val hour = (offset.x / slot).toInt().coerceIn(0, 23)
                        onHourClick(hour)
                    }
                },
        ) {
            val slot = size.width / 24f
            val barWidth = slot * 0.52f
            data.forEachIndexed { index, hour ->
                val left = slot * index + (slot - barWidth) / 2f
                val radius = CornerRadius(barWidth / 2f, barWidth / 2f)
                val ratio = if (hour.focusMinutes == 0) {
                    0.05f
                } else {
                    (hour.focusMinutes.toFloat() / maxMinutes).coerceIn(0.12f, 1f)
                }
                val barHeight = size.height * ratio
                val top = size.height - barHeight
                if (hour.focusMinutes == 0) {
                    drawRoundRect(
                        color = track,
                        topLeft = Offset(left, top),
                        size = Size(barWidth, barHeight),
                        cornerRadius = radius,
                    )
                } else {
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(strong, soft),
                            startY = top,
                            endY = size.height,
                        ),
                        topLeft = Offset(left, top),
                        size = Size(barWidth, barHeight),
                        cornerRadius = radius,
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            listOf(
                R.string.ui_stats_hour_tick_0,
                R.string.ui_stats_hour_tick_1,
                R.string.ui_stats_hour_tick_2,
                R.string.ui_stats_hour_tick_3,
                R.string.ui_stats_hour_tick_4,
            ).forEach { res ->
                Text(
                    text = stringResource(res),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** 0..4 档热力等级（0 = 无专注）。 */
private fun heatLevelOf(minutes: Int, maxMinutes: Int): Int {
    if (minutes <= 0) return 0
    val level = (4 * minutes + maxMinutes - 1) / maxMinutes
    return level.coerceIn(1, 4)
}

@Composable
private fun weekdayShortLabel(dayOfWeek: Int): String {
    val res = when (dayOfWeek) {
        1 -> R.string.ui_weekday_short_1
        2 -> R.string.ui_weekday_short_2
        3 -> R.string.ui_weekday_short_3
        4 -> R.string.ui_weekday_short_4
        5 -> R.string.ui_weekday_short_5
        6 -> R.string.ui_weekday_short_6
        else -> R.string.ui_weekday_short_7
    }
    return stringResource(res)
}
