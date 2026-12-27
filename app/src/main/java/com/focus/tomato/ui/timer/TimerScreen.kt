@file:OptIn(ExperimentalMaterial3Api::class)

package com.focus.tomato.ui.timer

import android.Manifest
import android.os.Build
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.focus.tomato.AppContainer
import com.focus.tomato.R
import com.focus.tomato.edition.EditionHooks
import com.focus.tomato.domain.model.AppSettings
import com.focus.tomato.domain.model.DailyGoalMode
import com.focus.tomato.domain.model.Phase
import com.focus.tomato.domain.model.StatsSummary
import com.focus.tomato.domain.model.TaskItem
import com.focus.tomato.domain.model.ThemeMode
import com.focus.tomato.domain.model.TimerStatus
import com.focus.tomato.domain.model.TimerUiState
import com.focus.tomato.domain.model.formatClock
import com.focus.tomato.ui.components.BrandCard
import com.focus.tomato.ui.components.ConfirmDialog
import com.focus.tomato.ui.components.FocusIconButton
import com.focus.tomato.ui.components.FocusScreenBackground
import com.focus.tomato.ui.components.GoalSettingsDialog
import com.focus.tomato.ui.components.MiniProgressBar
import com.focus.tomato.ui.components.NumberStepperDialog
import com.focus.tomato.ui.components.PrimaryPillButton
import com.focus.tomato.ui.theme.FocusTheme
import com.focus.tomato.ui.theme.SheetShape
import com.focus.tomato.ui.util.canScheduleExactAlarms
import com.focus.tomato.ui.util.findActivity
import com.focus.tomato.ui.util.formatDateLabel
import com.focus.tomato.ui.util.hasNotificationPermission
import com.focus.tomato.ui.util.openExactAlarmSettings
import com.focus.tomato.ui.util.openNotificationSettings
import com.focus.tomato.ui.util.viewModelFactory
import java.time.LocalDate
import java.time.LocalTime

/** 番茄钟页入口：负责 ViewModel 与页面级副作用（屏幕常亮）。 */
@Composable
fun TimerRoute(
    container: AppContainer,
    onOpenSettings: () -> Unit,
) {
    val viewModel: TimerViewModel = viewModel(
        factory = viewModelFactory {
            TimerViewModel(
                timer = container.timer,
                taskRepository = container.taskRepository,
                settingsRepository = container.settingsRepository,
                sessionRepository = container.sessionRepository,
            )
        },
    )
    val state by viewModel.state.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val pendingTasks by viewModel.pendingTasks.collectAsStateWithLifecycle()
    val stats by viewModel.stats.collectAsStateWithLifecycle()

    KeepScreenOnEffect(enabled = settings.keepScreenOn)

    TimerScreen(
        state = state,
        settings = settings,
        stats = stats,
        pendingTasks = pendingTasks,
        viewModel = viewModel,
        onOpenSettings = onOpenSettings,
    )
}

@Composable
private fun TimerScreen(
    state: TimerUiState,
    settings: AppSettings,
    stats: StatsSummary,
    pendingTasks: List<TaskItem>,
    viewModel: TimerViewModel,
    onOpenSettings: () -> Unit,
) {
    var showTaskPicker by rememberSaveable { mutableStateOf(false) }
    var showStopDialog by rememberSaveable(state.phase, state.overtime, state.learning) { mutableStateOf(false) }
    var showGoalEditor by rememberSaveable { mutableStateOf(false) }
    var showFocusDurationEditor by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val skin: TimerHomeSkin = EditionHooks.timerHomeSkin() ?: OfficialTimerHomeSkin

    skin.HomeBackground(themeMode = settings.themeMode) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp),
        ) {
            Spacer(Modifier.height(14.dp))
            skin.Header(onOpenSettings = onOpenSettings)
            Spacer(Modifier.height(14.dp))
            NotificationPermissionBanner()
            Spacer(Modifier.height(10.dp))
            ExactAlarmReminderBanner()
            Spacer(Modifier.height(10.dp))

            skin.TimerDisplay(state)

            Spacer(Modifier.height(18.dp))
            if (state.hasOffer) {
                skin.PrimaryActionButton(
                    text = stringResource(R.string.timing_offer, state.offerSeconds),
                    onClick = viewModel::startOvertime,
                    icon = Icons.Rounded.PlayArrow,
                    modifier = Modifier.fillMaxWidth(),
                    height = 48.dp,
                )
                Spacer(Modifier.height(10.dp))
            }
            TimerControls(
                state = state,
                skin = skin,
                onStart = viewModel::start,
                onPause = viewModel::pause,
                onResume = viewModel::resume,
                onSkip = viewModel::skip,
                onReset = viewModel::resetPhase,
                onStopRequested = { showStopDialog = true },
            )
            if (state.learning && state.isIdle) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    if (state.phase.isBreak) {
                        TextButton(onClick = viewModel::skip) { Text(stringResource(R.string.ui_action_skip_break)) }
                    }
                    TextButton(onClick = { showStopDialog = true }) { Text(stringResource(R.string.timing_end)) }
                }
            }
            Spacer(Modifier.height(14.dp))
            FocusDurationQuickRow(
                minutes = settings.focusMinutes,
                onClick = { showFocusDurationEditor = true },
            )
            Spacer(Modifier.height(12.dp))
            GoalCard(
                mode = settings.goalMode,
                completedPomodoros = state.completedPomodorosToday,
                goalPomodoros = settings.dailyGoalPomodoros,
                todayFocusMinutes = stats.todayFocusMinutes,
                goalMinutes = settings.dailyGoalMinutes,
                onClick = { showGoalEditor = true },
            )
            Spacer(Modifier.height(12.dp))
            ActiveTaskCard(
                activeTaskTitle = state.activeTaskTitle,
                onClick = { showTaskPicker = true },
            )
            Spacer(Modifier.height(28.dp))
        }
    }

    if (showTaskPicker) {
        TaskPickerSheet(
            tasks = pendingTasks,
            activeTaskId = state.activeTaskId,
            onSelect = { taskId, title ->
                viewModel.setActiveTask(taskId, title)
                showTaskPicker = false
            },
            onDismiss = { showTaskPicker = false },
        )
    }

    if (showStopDialog && state.learning) {
        ConfirmDialog(
            title = stringResource(R.string.ui_stop_dialog_title),
            message = when {
                state.isIdle -> stringResource(R.string.timing_end_confirm)
                state.overtime -> stringResource(R.string.timing_stop_overtime)
                state.continuous -> stringResource(
                    R.string.timing_stop_continuous,
                    state.finishedBlocks,
                    formatClock(state.activeElapsedMs / 1000 * 1000),
                    formatClock(state.remainingMs),
                )
                else -> stringResource(R.string.ui_stop_dialog_message)
            },
            confirmText = stringResource(R.string.ui_stop_dialog_confirm),
            onConfirm = {
                viewModel.stop()
                showStopDialog = false
            },
            onDismiss = { showStopDialog = false },
        )
    }

    if (showFocusDurationEditor) {
        NumberStepperDialog(
            title = stringResource(R.string.ui_focus_duration_title),
            value = settings.focusMinutes,
            range = 1..180,
            step = 5,
            unit = stringResource(R.string.ui_picker_minutes_unit),
            presets = listOf(15, 25, 45, 60),
            onConfirm = { minutes ->
                showFocusDurationEditor = false
                viewModel.setFocusMinutes(minutes)
                Toast.makeText(context, R.string.ui_focus_duration_changed, Toast.LENGTH_SHORT).show()
            },
            onDismiss = { showFocusDurationEditor = false },
        )
    }

    if (showGoalEditor) {
        GoalSettingsDialog(
            mode = settings.goalMode,
            pomodoros = settings.dailyGoalPomodoros,
            minutes = settings.dailyGoalMinutes,
            onConfirm = { mode, pomodoros, minutes ->
                showGoalEditor = false
                viewModel.setGoal(mode, pomodoros, minutes)
            },
            onDismiss = { showGoalEditor = false },
        )
    }
}

@Composable
private fun TimerHeader(onOpenSettings: () -> Unit) {
    // 每次重组都取当前时间，跨天或长时间停留时问候语与日期也能保持准确。
    val now = LocalTime.now()
    val hour = now.hour
    val today = LocalDate.now()
    val weekday = stringResource(weekdayRes(today.dayOfWeek.value))
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(greetingRes(hour)),
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.ui_date_with_weekday, today.monthValue, today.dayOfMonth, weekday),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        FocusIconButton(
            icon = Icons.Rounded.Settings,
            contentDescription = stringResource(R.string.ui_cd_settings),
            onClick = onOpenSettings,
        )
    }
}

/** API 33+ 未授权或系统通知关闭时展示；拒绝后按钮改为「去设置」，可反复尝试。 */
@Composable
private fun NotificationPermissionBanner() {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(context.hasNotificationPermission()) }
    var deniedOnce by rememberSaveable { mutableStateOf(false) }
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                granted = context.hasNotificationPermission()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { result ->
        granted = result && context.hasNotificationPermission()
        if (!result) deniedOnce = true
    }

    if (granted) return

    val canRequest = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !deniedOnce
    BrandCard(contentPadding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.NotificationsActive,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.ui_notif_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(if (deniedOnce) R.string.ui_notif_denied else R.string.ui_notif_message),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(6.dp))
            TextButton(
                onClick = {
                    if (canRequest) {
                        launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        context.openNotificationSettings()
                    }
                },
            ) {
                Text(
                    text = stringResource(
                        if (canRequest) R.string.ui_notif_enable else R.string.ui_notif_open_settings,
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

/**
 * Android 12+ 精确闹钟未授权时展示。
 * 未授权时阶段结束的兜底闹钟会退化为不精确闹钟，后台结束提醒可能被系统延迟。
 */
@Composable
private fun ExactAlarmReminderBanner() {
    val context = LocalContext.current
    var canScheduleExact by remember { mutableStateOf(context.canScheduleExactAlarms()) }
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                canScheduleExact = context.canScheduleExactAlarms()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // 没有通知权限时，上方的通知横幅更重要；等通知授权后再提示精确闹钟。
    if (canScheduleExact || !context.hasNotificationPermission()) return

    BrandCard(contentPadding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Alarm,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.ui_exact_alarm_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.ui_exact_alarm_message),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(6.dp))
            TextButton(onClick = { context.openExactAlarmSettings() }) {
                Text(
                    text = stringResource(R.string.ui_exact_alarm_enable),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

/** 中央控制区：按 IDLE / RUNNING / PAUSED 呈现不同主次操作。 */
@Composable
private fun TimerControls(
    state: TimerUiState,
    skin: TimerHomeSkin,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onSkip: () -> Unit,
    onReset: () -> Unit,
    onStopRequested: () -> Unit,
) {
    val colors = FocusTheme.colors
    when (state.status) {
        TimerStatus.IDLE -> {
            skin.PrimaryActionButton(
                text = stringResource(
                    if (state.phase == Phase.FOCUS) R.string.ui_action_start_focus else R.string.ui_action_start_break,
                ),
                onClick = onStart,
                icon = Icons.Rounded.PlayArrow,
                modifier = Modifier.fillMaxWidth(),
                height = 60.dp,
            )
        }

        TimerStatus.RUNNING -> {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                skin.PrimaryActionButton(
                    text = stringResource(R.string.ui_action_pause),
                    onClick = onPause,
                    icon = Icons.Rounded.Pause,
                    modifier = Modifier.weight(1f),
                    height = 60.dp,
                )
                if (!state.continuous && !state.overtime) {
                    FocusIconButton(
                        icon = Icons.Rounded.SkipNext,
                        contentDescription = stringResource(R.string.ui_cd_skip),
                        onClick = onSkip,
                        size = 60.dp,
                        containerColor = colors.tintSurface,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    )
                }
                FocusIconButton(
                    icon = Icons.Rounded.Stop,
                    contentDescription = stringResource(R.string.ui_cd_stop),
                    onClick = onStopRequested,
                    size = 60.dp,
                    containerColor = colors.tintSurface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        TimerStatus.PAUSED -> {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                skin.PrimaryActionButton(
                    text = stringResource(R.string.ui_action_resume),
                    onClick = onResume,
                    icon = Icons.Rounded.PlayArrow,
                    modifier = Modifier.weight(1f),
                    height = 60.dp,
                )
                val finish = state.overtime || state.continuous
                FocusIconButton(
                    icon = if (finish) Icons.Rounded.Stop else Icons.Rounded.Refresh,
                    contentDescription = stringResource(if (finish) R.string.ui_cd_stop else R.string.ui_cd_reset),
                    onClick = if (finish) onStopRequested else onReset,
                    size = 60.dp,
                    containerColor = colors.tintSurface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

/** 今日目标卡：按「番茄数」或「专注分钟」展示进度，点按卡片可修改目标。 */
@Composable
private fun GoalCard(
    mode: DailyGoalMode,
    completedPomodoros: Int,
    goalPomodoros: Int,
    todayFocusMinutes: Int,
    goalMinutes: Int,
    onClick: () -> Unit,
) {
    val isMinutes = mode == DailyGoalMode.FOCUS_MINUTES
    val completed = if (isMinutes) todayFocusMinutes else completedPomodoros
    val goal = (if (isMinutes) goalMinutes else goalPomodoros).coerceAtLeast(1)
    val progress = (completed.toFloat() / goal.toFloat()).coerceIn(0f, 1f)
    val reached = completed >= goal
    val unitText = stringResource(
        if (isMinutes) R.string.ui_goal_value_minutes else R.string.ui_goal_value_count,
        goal,
    )
    BrandCard(onClick = onClick) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.ui_goal_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = "$completed",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = " / $unitText",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 3.dp),
                )
            }
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = stringResource(R.string.ui_cd_edit_goal),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(Modifier.height(12.dp))
        MiniProgressBar(progress = progress, height = 8.dp)
        Spacer(Modifier.height(10.dp))
        Text(
            text = if (reached) {
                stringResource(R.string.ui_goal_reached)
            } else if (isMinutes) {
                stringResource(R.string.ui_goal_hint_minutes, goal - completed)
            } else {
                stringResource(R.string.ui_goal_hint, goal - completed)
            },
            style = MaterialTheme.typography.bodySmall,
            color = if (reached) FocusTheme.colors.success else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 首页快捷行：点按即可修改下一次专注的时长（设置页也保留同一个入口）。 */
@Composable
private fun FocusDurationQuickRow(minutes: Int, onClick: () -> Unit) {
    BrandCard(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.ui_focus_duration_quick, minutes),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = stringResource(R.string.ui_action_change),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = stringResource(R.string.ui_cd_focus_duration),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/** 关联任务卡：点击打开任务选择面板。 */
@Composable
private fun ActiveTaskCard(activeTaskTitle: String?, onClick: () -> Unit) {
    val bound = !activeTaskTitle.isNullOrBlank()
    BrandCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (bound) Icons.Rounded.TaskAlt else Icons.Rounded.LinkOff,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.ui_active_task_title),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = activeTaskTitle ?: stringResource(R.string.ui_active_task_none),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!bound) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = stringResource(R.string.ui_active_task_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(if (bound) R.string.ui_action_change else R.string.ui_action_add),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/** 任务选择底部面板。 */
@Composable
private fun TaskPickerSheet(
    tasks: List<TaskItem>,
    activeTaskId: Long?,
    onSelect: (Long?, String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = SheetShape,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            Text(
                text = stringResource(R.string.ui_task_picker_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.ui_task_picker_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            PickerRow(
                title = stringResource(R.string.ui_task_picker_none),
                subtitle = null,
                icon = Icons.Rounded.LinkOff,
                selected = activeTaskId == null,
                onClick = { onSelect(null, null) },
            )
            if (tasks.isEmpty()) {
                Spacer(Modifier.height(8.dp))
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = stringResource(R.string.ui_task_picker_empty),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.ui_task_picker_empty_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            } else {
                LazyColumn(modifier = Modifier.heightIn(max = 380.dp)) {
                    items(items = tasks, key = { it.id }) { task ->
                        PickerRow(
                            title = task.title,
                            subtitle = stringResource(
                                R.string.ui_task_progress_value,
                                task.completedPomodoros,
                                task.estimatedPomodoros,
                            ),
                            icon = Icons.Rounded.TaskAlt,
                            selected = task.id == activeTaskId,
                            onClick = { onSelect(task.id, task.title) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PickerRow(
    title: String,
    subtitle: String?,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = FocusTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(
                if (selected) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
                } else {
                    Color.Transparent
                },
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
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
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** 设置开启且停留在本页时保持屏幕常亮，离开页面自动清除。 */
@Composable
private fun KeepScreenOnEffect(enabled: Boolean) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    DisposableEffect(activity, enabled) {
        if (activity != null && enabled) {
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }
}

private fun phaseLabelRes(phase: Phase): Int = when (phase) {
    Phase.FOCUS -> R.string.ui_phase_focus
    Phase.SHORT_BREAK -> R.string.ui_phase_short_break
    Phase.LONG_BREAK -> R.string.ui_phase_long_break
}

@Composable
private fun statusText(state: TimerUiState): String = when (state.status) {
    TimerStatus.RUNNING -> stringResource(
        if (state.phase == Phase.FOCUS) R.string.ui_status_focusing else R.string.ui_status_resting,
    )
    TimerStatus.PAUSED -> stringResource(R.string.ui_status_paused)
    TimerStatus.IDLE -> stringResource(R.string.ui_status_idle_ready)
}

private fun greetingRes(hour: Int): Int = when {
    hour < 5 -> R.string.ui_greeting_dawn
    hour < 9 -> R.string.ui_greeting_morning
    hour < 12 -> R.string.ui_greeting_forenoon
    hour < 14 -> R.string.ui_greeting_noon
    hour < 18 -> R.string.ui_greeting_afternoon
    else -> R.string.ui_greeting_evening
}

private fun weekdayRes(dayOfWeek: Int): Int = when (dayOfWeek) {
    1 -> R.string.ui_weekday_1
    2 -> R.string.ui_weekday_2
    3 -> R.string.ui_weekday_3
    4 -> R.string.ui_weekday_4
    5 -> R.string.ui_weekday_5
    6 -> R.string.ui_weekday_6
    else -> R.string.ui_weekday_7
}

/**
 * 官方为当前计时状态生成的显示文案（阶段标签 / 时间 / 状态）。
 *
 * 普通皮肤（例如圣诞版的玻璃计时台）直接使用它们，就能随着正式版自动继承
 * 「超时继续」「连续专注」「已连续 N 个番茄」「已超时总计」等新状态与措辞。
 */
@Composable
internal fun timerDisplayCopy(state: TimerUiState): TimerDisplayCopy = TimerDisplayCopy(
    phaseLabel = stringResource(
        when {
            state.overtime -> R.string.timing_overtime
            state.continuous -> R.string.timing_continuous
            else -> phaseLabelRes(state.phase)
        },
    ),
    timeText = state.clockText,
    statusText = when {
        state.isRunning && state.continuous -> stringResource(
            R.string.timing_blocks, state.finishedBlocks, formatClock(state.remainingMs),
        )
        state.isRunning && state.overtime -> stringResource(
            R.string.timing_extension_total, formatClock(state.activeElapsedMs),
        )
        else -> statusText(state)
    },
)

/**
 * 官方正式版首页皮肤：与原 appearance 完全一致。
 * 仅正式版 flavor 使用；专属版的 [TimerHomeSkin] 由外部 `customEditionDir` 提供。
 */
internal object OfficialTimerHomeSkin : TimerHomeSkin {
    @Composable
    override fun HomeBackground(themeMode: ThemeMode, content: @Composable BoxScope.() -> Unit) {
        FocusScreenBackground(content = content)
    }

    @Composable
    override fun Header(onOpenSettings: () -> Unit) {
        TimerHeader(onOpenSettings = onOpenSettings)
    }

    @Composable
    override fun TimerDisplay(state: TimerUiState) {
        val (phaseStart, _) = phaseGradientColors(state.phase)
        val copy = timerDisplayCopy(state)
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            FocusRing(
                progress = state.progress,
                phase = state.phase,
                status = state.status,
            ) {
                RingCenterContent(
                    phaseLabel = copy.phaseLabel,
                    timeText = copy.timeText,
                    statusText = copy.statusText,
                    cycleIndex = state.cycleIndex,
                    cycleLength = state.cycleLength,
                    phaseColor = phaseStart,
                )
            }
        }
    }

    @Composable
    override fun PrimaryActionButton(
        text: String,
        onClick: () -> Unit,
        modifier: Modifier,
        icon: ImageVector?,
        height: Dp,
    ) {
        PrimaryPillButton(
            text = text,
            onClick = onClick,
            modifier = modifier,
            icon = icon,
            height = height,
        )
    }
}
