package com.focus.tomato.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.focus.tomato.R
import com.focus.tomato.domain.model.DailyGoalMode
import kotlin.math.roundToInt

private val POMODORO_GOAL_RANGE = 1..48
private val MINUTES_GOAL_RANGE = 15..600
private const val POMODORO_GOAL_STEP = 1
private const val MINUTES_GOAL_STEP = 15
private val POMODORO_PRESETS = listOf(4, 6, 8, 12, 16)
private val MINUTES_PRESETS = listOf(60, 90, 120, 180, 240)

/**
 * 每日目标编辑对话框（首页与设置页共用）。
 *
 * 支持两种计量方式：
 * - 按番茄数（1..48，步长 1）；
 * - 按专注时长 / 时间目标（15..600 分钟，步长 15）。
 *
 * 确认时把「类型 + 两种目标值」一次性回调给调用方，避免只切换类型却漏存数值。
 */
@Composable
fun GoalSettingsDialog(
    mode: DailyGoalMode,
    pomodoros: Int,
    minutes: Int,
    onConfirm: (DailyGoalMode, Int, Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedMode by remember { mutableStateOf(mode) }
    var pomodoroValue by remember { mutableIntStateOf(pomodoros.coerceIn(POMODORO_GOAL_RANGE)) }
    var minutesValue by remember { mutableIntStateOf(minutes.coerceIn(MINUTES_GOAL_RANGE)) }

    val isMinutes = selectedMode == DailyGoalMode.FOCUS_MINUTES
    val value = if (isMinutes) minutesValue else pomodoroValue
    val range = if (isMinutes) MINUTES_GOAL_RANGE else POMODORO_GOAL_RANGE
    val step = if (isMinutes) MINUTES_GOAL_STEP else POMODORO_GOAL_STEP
    val unit = stringResource(
        if (isMinutes) R.string.ui_picker_minutes_unit else R.string.ui_picker_cycles_unit,
    )

    fun setValue(next: Int) {
        if (isMinutes) minutesValue = next else pomodoroValue = next
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.ui_goal_dialog_title),
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PresetChip(
                        text = stringResource(R.string.ui_goal_mode_pomodoro),
                        selected = !isMinutes,
                        onClick = { selectedMode = DailyGoalMode.POMODORO },
                        modifier = Modifier.weight(1f),
                    )
                    PresetChip(
                        text = stringResource(R.string.ui_goal_mode_minutes),
                        selected = isMinutes,
                        onClick = { selectedMode = DailyGoalMode.FOCUS_MINUTES },
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(18.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = "$value",
                        style = MaterialTheme.typography.displaySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = unit,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StepperButton(
                        symbol = "−",
                        contentDescription = null,
                        enabled = value > range.first,
                        onClick = { setValue((value - step).coerceIn(range.first, range.last)) },
                    )
                    Slider(
                        value = value.toFloat(),
                        onValueChange = { raw ->
                            val snapped = ((raw / step).roundToInt() * step)
                                .coerceIn(range.first, range.last)
                            setValue(snapped)
                        },
                        valueRange = range.first.toFloat()..range.last.toFloat(),
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                    )
                    StepperButton(
                        symbol = "+",
                        contentDescription = null,
                        enabled = value < range.last,
                        onClick = { setValue((value + step).coerceIn(range.first, range.last)) },
                    )
                }
                Spacer(Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val presets = if (isMinutes) MINUTES_PRESETS else POMODORO_PRESETS
                    presets.forEach { preset ->
                        PresetChip(
                            text = "$preset",
                            selected = value == preset,
                            modifier = Modifier.weight(1f),
                            onClick = { setValue(preset) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onConfirm(selectedMode, pomodoroValue, minutesValue)
                },
            ) {
                Text(text = stringResource(R.string.ui_action_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(text = stringResource(R.string.ui_action_cancel)) }
        },
    )
}