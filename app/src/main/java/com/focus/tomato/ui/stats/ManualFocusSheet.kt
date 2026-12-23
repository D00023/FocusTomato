@file:OptIn(ExperimentalMaterial3Api::class)

package com.focus.tomato.ui.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.Timelapse
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.focus.tomato.R
import com.focus.tomato.domain.ManualFocusError
import com.focus.tomato.domain.ManualFocusInput
import com.focus.tomato.domain.ManualFocusRules
import com.focus.tomato.domain.ManualFocusValidation
import com.focus.tomato.domain.model.FocusSession
import com.focus.tomato.domain.model.TaskItem
import com.focus.tomato.ui.components.BrandCard
import com.focus.tomato.ui.components.NumberStepperDialog
import com.focus.tomato.ui.components.PrimaryPillButton
import com.focus.tomato.ui.components.StepperButton
import com.focus.tomato.ui.theme.FocusTheme
import com.focus.tomato.ui.theme.SheetShape
import com.focus.tomato.ui.util.formatDateLabel
import com.focus.tomato.ui.util.formatTimeLabel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.delay

/**
 * 「手动添加专注记录」底部表单；传入 [editing] 时复用为「编辑专注记录」表单。
 *
 * 用户补记一段已经完成的专注：选择日期、开始时间、时长与可选任务。
 * 默认值是从「现在」往前推一个「单次专注」时长，打开即可直接保存。
 * 表单每秒用当前时间重新校验一次（不能填未来时间），校验不通过时展示原因并禁用保存按钮。
 *
 * 编辑模式（[editing] 非空，仅手动添加的记录可进入）：
 * - 初始值由 [ManualFocusRules.toInput] 回填；
 * - 保存仍走同一套校验，成功后保留原记录 id；
 * - 传入 [onDeleteRequested] 时，底部额外显示「删除这条记录」入口，由调用方弹确认框后再删除。
 */
@Composable
fun ManualFocusSheet(
    defaultDurationMinutes: Int,
    tasks: List<TaskItem>,
    saving: Boolean,
    onSubmit: (ManualFocusInput, (Boolean) -> Unit) -> Unit,
    onDismiss: () -> Unit,
    editing: FocusSession? = null,
    onDeleteRequested: (() -> Unit)? = null,
) {
    val colors = FocusTheme.colors
    val zone = remember { ZoneId.systemDefault() }
    val nowAtOpen = remember { System.currentTimeMillis() }
    val isEditing = editing != null
    val editingInput = remember { editing?.let { ManualFocusRules.toInput(it, zone) } }
    val initialDuration = (editingInput?.durationMinutes ?: defaultDurationMinutes).coerceIn(
        ManualFocusRules.MIN_MINUTES,
        ManualFocusRules.MAX_MINUTES,
    )
    val (initialDate, initialStartMinute) = remember {
        if (editingInput != null) {
            editingInput.date to editingInput.startMinuteOfDay
        } else {
            ManualFocusRules.defaultStart(nowAtOpen, zone, initialDuration)
        }
    }

    var dateEpochDay by rememberSaveable { mutableStateOf(initialDate.toEpochDay()) }
    var startMinute by rememberSaveable { mutableStateOf(initialStartMinute) }
    var durationMinutes by rememberSaveable { mutableStateOf(initialDuration) }
    var taskId by rememberSaveable { mutableStateOf(editingInput?.taskId) }
    var taskTitle by rememberSaveable { mutableStateOf(editingInput?.taskTitle) }

    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var showDurationPicker by remember { mutableStateOf(false) }
    var showTaskPicker by remember { mutableStateOf(false) }

    // 每秒刷新一次的「当前时间」：实时校验不能填未来时间，并让「今天/昨天」标签跨午夜后依然正确。
    var nowMs by remember { mutableStateOf(nowAtOpen) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000L)
            nowMs = System.currentTimeMillis()
        }
    }

    val date = LocalDate.ofEpochDay(dateEpochDay)
    val today = remember(nowMs, zone) { Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate() }

    val validation = ManualFocusRules.validate(nowMs, zone, date, startMinute, durationMinutes)
    val errorRes: Int? = when ((validation as? ManualFocusValidation.Invalid)?.reason) {
        ManualFocusError.DURATION_OUT_OF_RANGE -> R.string.ui_manual_error_duration
        ManualFocusError.START_OUT_OF_RANGE -> R.string.ui_manual_error_start
        ManualFocusError.DATE_IN_FUTURE -> R.string.ui_manual_error_future_date
        ManualFocusError.END_IN_FUTURE -> R.string.ui_manual_error_end_future
        null -> null
    }

    val startClock = "%02d:%02d".format(startMinute / 60, startMinute % 60)
    val startedAt = date.atTime(startMinute / 60, startMinute % 60).atZone(zone).toInstant().toEpochMilli()
    val endedAt = startedAt + durationMinutes * 60_000L
    val endDate = Instant.ofEpochMilli(endedAt).atZone(zone).toLocalDate()
    val endText = if (endDate != date) {
        "${formatDateLabel(endDate)} ${formatTimeLabel(endedAt)}"
    } else {
        formatTimeLabel(endedAt)
    }
    val summary = stringResource(
        if (isEditing) R.string.ui_manual_edit_summary else R.string.ui_manual_summary,
        formatDateLabel(date),
        startClock,
        endText,
        durationMinutes,
    )

    val dateLabel = when (date) {
        today -> "${stringResource(R.string.ui_manual_date_today)} · ${formatDateLabel(date)}"
        today.minusDays(1) -> "${stringResource(R.string.ui_manual_date_yesterday)} · ${formatDateLabel(date)}"
        else -> "${formatDateLabel(date)} · ${weekdayShortLabel(date)}"
    }
    val taskLabel = taskTitle?.takeIf { it.isNotBlank() }
        ?: stringResource(R.string.ui_manual_task_none)

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = { if (!saving) onDismiss() },
        sheetState = sheetState,
        shape = SheetShape,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 22.dp)
                .padding(bottom = 28.dp),
        ) {
            Text(
                text = stringResource(
                    if (isEditing) R.string.ui_manual_edit_title else R.string.ui_manual_title,
                ),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(
                    if (isEditing) R.string.ui_manual_edit_subtitle else R.string.ui_manual_subtitle,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(18.dp))

            ManualFieldRow(
                label = stringResource(R.string.ui_manual_field_date),
                value = dateLabel,
                icon = Icons.Rounded.CalendarMonth,
                onClick = { showDatePicker = true },
            )
            Spacer(Modifier.height(10.dp))
            ManualFieldRow(
                label = stringResource(R.string.ui_manual_field_start),
                value = startClock,
                icon = Icons.Rounded.Schedule,
                onClick = { showTimePicker = true },
            )
            Spacer(Modifier.height(10.dp))
            ManualFieldRow(
                label = stringResource(R.string.ui_manual_field_duration),
                value = stringResource(R.string.ui_manual_duration_value, durationMinutes),
                icon = Icons.Rounded.Timelapse,
                onClick = { showDurationPicker = true },
            )
            Spacer(Modifier.height(10.dp))
            ManualFieldRow(
                label = stringResource(R.string.ui_manual_field_task),
                value = taskLabel,
                icon = Icons.Rounded.TaskAlt,
                onClick = { showTaskPicker = true },
            )

            Spacer(Modifier.height(14.dp))
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = colors.tintSurface,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = if (errorRes != null) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .size(18.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = summary,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (errorRes != null) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = stringResource(errorRes),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            PrimaryPillButton(
                text = stringResource(
                    when {
                        saving -> R.string.ui_manual_saving
                        isEditing -> R.string.ui_manual_update
                        else -> R.string.ui_manual_save
                    },
                ),
                onClick = {
                    val current = validation
                    if (current is ManualFocusValidation.Valid && !saving) {
                        onSubmit(
                            ManualFocusInput(
                                date = date,
                                startMinuteOfDay = startMinute,
                                durationMinutes = durationMinutes,
                                taskId = taskId,
                                taskTitle = taskTitle,
                            ),
                        ) { ok -> if (ok) onDismiss() }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = validation is ManualFocusValidation.Valid && !saving,
                icon = Icons.Rounded.Check,
            )
            if (isEditing && onDeleteRequested != null) {
                Spacer(Modifier.height(6.dp))
                TextButton(
                    onClick = onDeleteRequested,
                    enabled = !saving,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                        disabledContentColor = MaterialTheme.colorScheme.error.copy(alpha = 0.38f),
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(text = stringResource(R.string.ui_manual_delete))
                }
            }
        }
    }

    if (showDatePicker) {
        ManualDatePickerDialog(
            initial = date,
            today = today,
            onConfirm = { picked ->
                dateEpochDay = picked.toEpochDay()
                showDatePicker = false
            },
            onDismiss = { showDatePicker = false },
        )
    }
    if (showTimePicker) {
        TimeStepperDialog(
            initialMinuteOfDay = startMinute,
            onConfirm = { minuteOfDay ->
                startMinute = minuteOfDay
                showTimePicker = false
            },
            onDismiss = { showTimePicker = false },
        )
    }
    if (showDurationPicker) {
        NumberStepperDialog(
            title = stringResource(R.string.ui_manual_field_duration),
            value = durationMinutes,
            range = ManualFocusRules.MIN_MINUTES..ManualFocusRules.MAX_MINUTES,
            step = 1,
            unit = stringResource(R.string.ui_picker_minutes_unit),
            presets = listOf(15, 25, 45, 60, 90),
            onConfirm = { picked ->
                durationMinutes = picked
                showDurationPicker = false
            },
            onDismiss = { showDurationPicker = false },
        )
    }
    if (showTaskPicker) {
        ManualTaskPickerDialog(
            tasks = tasks,
            selectedId = taskId,
            onSelect = { task ->
                taskId = task?.id
                taskTitle = task?.title
                showTaskPicker = false
            },
            onDismiss = { showTaskPicker = false },
        )
    }
}

@Composable
private fun ManualFieldRow(
    label: String,
    value: String,
    icon: ImageVector,
    onClick: () -> Unit,
) {
    val colors = FocusTheme.colors
    BrandCard(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        onClick = onClick,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(colors.tintSurface),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** 日期选择：只允许选择今天及更早的日期（未来日期由表单校验拦截，这里直接置灰）。 */
@Composable
private fun ManualDatePickerDialog(
    initial: LocalDate,
    today: LocalDate,
    onConfirm: (LocalDate) -> Unit,
    onDismiss: () -> Unit,
) {
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean =
                utcToLocalDate(utcTimeMillis) <= today

            override fun isSelectableYear(year: Int): Boolean = year <= today.year
        },
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    val picked = state.selectedDateMillis
                    if (picked != null) {
                        onConfirm(utcToLocalDate(picked))
                    } else {
                        onDismiss()
                    }
                },
            ) {
                Text(text = stringResource(R.string.ui_action_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.ui_action_cancel))
            }
        },
    ) {
        DatePicker(state = state)
    }
}

/** Material3 DatePicker 回调的 UTC 毫秒 → 本地日期（只取年月日，不做时区换算）。 */
private fun utcToLocalDate(utcTimeMillis: Long): LocalDate =
    Instant.ofEpochMilli(utcTimeMillis).atZone(ZoneOffset.UTC).toLocalDate()

/**
 * 开始时间步进对话框：时 / 分两列，各自用「+ / −」按钮调整（24 小时制，循环进位）。
 * 不依赖 Material3 TimePicker 的时钟表盘，横屏、窄屏下都不会被裁切。
 */
@Composable
private fun TimeStepperDialog(
    initialMinuteOfDay: Int,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var hour by remember { mutableStateOf(initialMinuteOfDay / 60) }
    var minute by remember { mutableStateOf(initialMinuteOfDay % 60) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.ui_manual_time_title),
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    TimeUnitColumn(
                        value = hour,
                        onIncrease = { hour = (hour + 1) % 24 },
                        onDecrease = { hour = (hour + 23) % 24 },
                        increaseDescription = stringResource(R.string.ui_cd_time_hour_up),
                        decreaseDescription = stringResource(R.string.ui_cd_time_hour_down),
                    )
                    Text(
                        text = ":",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 6.dp),
                    )
                    TimeUnitColumn(
                        value = minute,
                        onIncrease = { minute = (minute + 1) % 60 },
                        onDecrease = { minute = (minute + 59) % 60 },
                        increaseDescription = stringResource(R.string.ui_cd_time_minute_up),
                        decreaseDescription = stringResource(R.string.ui_cd_time_minute_down),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.ui_manual_time_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(hour * 60 + minute) }) {
                Text(text = stringResource(R.string.ui_action_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.ui_action_cancel))
            }
        },
    )
}

@Composable
private fun TimeUnitColumn(
    value: Int,
    onIncrease: () -> Unit,
    onDecrease: () -> Unit,
    increaseDescription: String,
    decreaseDescription: String,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        StepperButton(
            symbol = "+",
            contentDescription = increaseDescription,
            enabled = true,
            onClick = onIncrease,
        )
        Text(
            text = "%02d".format(value),
            style = MaterialTheme.typography.displaySmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(vertical = 4.dp),
        )
        StepperButton(
            symbol = "−",
            contentDescription = decreaseDescription,
            enabled = true,
            onClick = onDecrease,
        )
    }
}

/** 选择关联任务（可选）：用可滚动的对话框，横屏 / 任务较多时也能看到全部选项。 */
@Composable
private fun ManualTaskPickerDialog(
    tasks: List<TaskItem>,
    selectedId: Long?,
    onSelect: (TaskItem?) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.ui_manual_task_picker_title),
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    text = stringResource(R.string.ui_manual_task_picker_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                TaskChoiceRow(
                    title = stringResource(R.string.ui_manual_task_none),
                    subtitle = null,
                    selected = selectedId == null,
                    onClick = { onSelect(null) },
                )
                if (tasks.isEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.ui_manual_task_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                } else {
                    tasks.forEach { task ->
                        key(task.id) {
                            TaskChoiceRow(
                                title = task.title,
                                subtitle = stringResource(
                                    R.string.ui_task_progress_value,
                                    task.completedPomodoros,
                                    task.estimatedPomodoros,
                                ),
                                selected = task.id == selectedId,
                                onClick = { onSelect(task) },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.ui_action_close))
            }
        },
    )
}

@Composable
private fun TaskChoiceRow(
    title: String,
    subtitle: String?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = FocusTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (selected) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
                } else {
                    Color.Transparent
                },
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(colors.tintSurface),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.TaskAlt,
                contentDescription = null,
                tint = if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (selected) {
            Spacer(Modifier.width(8.dp))
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** 日期对应的星期简称（与统计页一致：一 / 二 / … / 日）。 */
@Composable
private fun weekdayShortLabel(date: LocalDate): String = stringResource(
    when (date.dayOfWeek.value) {
        1 -> R.string.ui_weekday_short_1
        2 -> R.string.ui_weekday_short_2
        3 -> R.string.ui_weekday_short_3
        4 -> R.string.ui_weekday_short_4
        5 -> R.string.ui_weekday_short_5
        6 -> R.string.ui_weekday_short_6
        else -> R.string.ui_weekday_short_7
    },
)
