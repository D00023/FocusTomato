package com.focus.tomato.ui.stats

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.focus.tomato.R
import com.focus.tomato.domain.model.DayStat
import com.focus.tomato.domain.model.HourStat
import com.focus.tomato.ui.theme.FocusTheme
import java.time.LocalDate

/**
 * 近 7 天柱状图：Canvas 画柱体（渐变 + 轨道），星期标签用 Compose 排版。
 * 点击某一根柱子会回调对应日期的 [onDayClick]（用于查看当天明细）。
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
    val strong = colors.barStrong
    val soft = colors.barSoft
    val track = colors.ringTrack

    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(132.dp)
                .pointerInput(data) {
                    detectTapGestures { offset ->
                        if (data.isNotEmpty()) {
                            val slot = size.width / data.size.toFloat()
                            val index = (offset.x / slot).toInt().coerceIn(0, data.lastIndex)
                            onDayClick(data[index].date)
                        }
                    }
                },
        ) {
            if (data.isEmpty()) return@Canvas
            val slot = size.width / data.size
            val barWidth = slot * 0.46f
            data.forEachIndexed { index, day ->
                val left = slot * index + (slot - barWidth) / 2f
                val radius = CornerRadius(barWidth / 2f, barWidth / 2f)
                drawRoundRect(
                    color = track,
                    topLeft = Offset(left, 0f),
                    size = Size(barWidth, size.height),
                    cornerRadius = radius,
                )
                if (day.focusMinutes > 0) {
                    val ratio = (day.focusMinutes.toFloat() / maxMinutes).coerceIn(0.08f, 1f)
                    val barHeight = size.height * ratio
                    val top = size.height - barHeight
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
                } else {
                    // 0 值：底部留一个空心提示点
                    drawCircle(
                        color = track,
                        radius = barWidth * 0.3f,
                        center = Offset(left + barWidth / 2f, size.height - barWidth * 0.3f),
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            data.forEach { day ->
                Text(
                    text = weekdayShortLabel(day.date.dayOfWeek.value),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/**
 * 近 30 天热力矩阵：10 列 × 3 行方格，颜色按当天专注分钟相对最大值分 4 档。
 * 点击某一格会回调对应日期（用于查看当天明细）。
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

    Column(modifier = modifier.fillMaxWidth()) {
        data.chunked(10).forEachIndexed { rowIndex, row ->
            if (rowIndex > 0) Spacer(Modifier.height(5.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                row.forEach { day ->
                    val level = heatLevelOf(day.focusMinutes, maxMinutes)
                    val cellColor = if (level == 0) emptyColor else colors.heatLevels[level]
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(6.dp))
                            .background(cellColor)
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
                            .clip(RoundedCornerShape(4.dp))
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
                .height(84.dp)
                .pointerInput(data) {
                    detectTapGestures { offset ->
                        val slot = size.width / 24f
                        val hour = (offset.x / slot).toInt().coerceIn(0, 23)
                        onHourClick(hour)
                    }
                },
        ) {
            val slot = size.width / 24f
            val barWidth = slot * 0.56f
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

