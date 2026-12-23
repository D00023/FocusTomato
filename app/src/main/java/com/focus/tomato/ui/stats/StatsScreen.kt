package com.focus.tomato.ui.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LocalCafe
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.focus.tomato.AppContainer
import com.focus.tomato.R
import com.focus.tomato.domain.model.FocusSession
import com.focus.tomato.domain.model.Phase
import com.focus.tomato.domain.model.StatsSummary
import com.focus.tomato.ui.components.BrandCard
import com.focus.tomato.ui.components.ConfirmDialog
import com.focus.tomato.ui.components.EmptyState
import com.focus.tomato.ui.components.FocusScreenBackground
import com.focus.tomato.ui.components.PillBadge
import com.focus.tomato.ui.components.ScreenTitle
import com.focus.tomato.ui.components.SectionHeader
import com.focus.tomato.ui.components.StatBlock
import com.focus.tomato.ui.theme.FocusTheme
import com.focus.tomato.ui.util.formatDateLabel
import com.focus.tomato.ui.util.formatDateTimeLabel
import com.focus.tomato.ui.util.formatTimeLabel
import com.focus.tomato.ui.util.timestampToLocalDate
import com.focus.tomato.ui.util.viewModelFactory
import java.time.LocalDate

/** 统计页入口。 */
@Composable
fun StatsRoute(
    container: AppContainer,
    onStartFocus: () -> Unit,
) {
    val viewModel: StatsViewModel = viewModel(
        factory = viewModelFactory {
            StatsViewModel(
                sessionRepository = container.sessionRepository,
                taskRepository = container.taskRepository,
                settingsRepository = container.settingsRepository,
            )
        },
    )
    val context = LocalContext.current
    val stats by viewModel.stats.collectAsStateWithLifecycle()
    val recentSessions by viewModel.recentSessions.collectAsStateWithLifecycle()
    val detail by viewModel.detail.collectAsStateWithLifecycle()
    val tasks by viewModel.tasks.collectAsStateWithLifecycle()
    val defaultFocusMinutes by viewModel.defaultFocusMinutes.collectAsStateWithLifecycle()
    val messageRes by viewModel.messageRes.collectAsStateWithLifecycle()
    val savingManual by viewModel.savingManual.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var showManualSheet by rememberSaveable { mutableStateOf(false) }
    // 正在编辑的手动记录：null 表示当前打开的是「新增」表单。
    var editingSession by remember { mutableStateOf<FocusSession?>(null) }
    // 若从明细弹层进入编辑，记下原来的时间窗口，关闭表单后自动回到（已刷新的）明细。
    var returnWindow by remember { mutableStateOf<StatsDetailWindow?>(null) }
    // 等待二次确认删除的手动记录。
    var pendingDelete by remember { mutableStateOf<FocusSession?>(null) }

    val closeEditor: () -> Unit = {
        showManualSheet = false
        editingSession = null
        val window = returnWindow
        returnWindow = null
        when (window) {
            is StatsDetailWindow.Day -> viewModel.showDay(window.date)
            is StatsDetailWindow.Hour -> viewModel.showHour(window.hour)
            null -> Unit
        }
    }

    LaunchedEffect(messageRes) {
        val res = messageRes ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(context.getString(res))
        viewModel.consumeMessage()
    }

    StatsScreen(
        stats = stats,
        recentSessions = recentSessions,
        detail = detail,
        onStartFocus = onStartFocus,
        onDayClick = viewModel::showDay,
        onHourClick = viewModel::showHour,
        onDismissDetail = viewModel::dismissDetail,
        snackbarHostState = snackbarHostState,
        onManualAddRequested = {
            editingSession = null
            returnWindow = null
            showManualSheet = true
        },
        onManualEditRequested = { session, fromWindow ->
            editingSession = session
            returnWindow = fromWindow
            showManualSheet = true
            // 编辑表单与明细弹层不能叠在一起：先从明细返回，关闭表单后会重新打开它。
            if (fromWindow != null) viewModel.dismissDetail()
        },
    )

    if (showManualSheet) {
        val editing = editingSession
        // 以记录 id 为 key：切换编辑对象时表单状态（日期、时长、任务）会重新初始化。
        key(editing?.id) {
            ManualFocusSheet(
                defaultDurationMinutes = defaultFocusMinutes,
                tasks = tasks,
                saving = savingManual,
                editing = editing,
                onSubmit = { input, onDone ->
                    val current = editingSession
                    if (current != null) {
                        viewModel.submitManualEdit(current, input, onDone)
                    } else {
                        viewModel.submitManualRecord(input, onDone)
                    }
                },
                onDismiss = closeEditor,
                onDeleteRequested = if (editing != null) {
                    { pendingDelete = editing }
                } else {
                    null
                },
            )
        }
    }

    val deleting = pendingDelete
    if (deleting != null) {
        ConfirmDialog(
            title = stringResource(R.string.ui_manual_delete_confirm_title),
            message = stringResource(R.string.ui_manual_delete_confirm_message),
            confirmText = stringResource(R.string.ui_action_delete),
            onConfirm = {
                viewModel.deleteManualRecord(deleting) { ok ->
                    pendingDelete = null
                    if (ok) closeEditor()
                }
            },
            onDismiss = { pendingDelete = null },
        )
    }
}

@Composable
private fun StatsScreen(
    stats: StatsSummary,
    recentSessions: List<FocusSession>,
    detail: StatsDetail?,
    onStartFocus: () -> Unit,
    onDayClick: (LocalDate) -> Unit,
    onHourClick: (Int) -> Unit,
    onDismissDetail: () -> Unit,
    snackbarHostState: SnackbarHostState,
    onManualAddRequested: () -> Unit,
    onManualEditRequested: (FocusSession, StatsDetailWindow?) -> Unit,
) {
    val colors = FocusTheme.colors
    val hasData = stats.totalPomodoros > 0 ||
        stats.todayPomodoros > 0 ||
        recentSessions.isNotEmpty() ||
        stats.last7Days.any { it.focusMinutes > 0 }

    FocusScreenBackground(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 22.dp,
                end = 22.dp,
                top = 20.dp,
                bottom = 110.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(key = "stats-header") {
                ScreenTitle(
                    title = stringResource(R.string.ui_stats_title),
                    subtitle = stringResource(R.string.ui_stats_subtitle),
                    trailing = if (stats.currentStreakDays > 0) {
                        {
                            PillBadge(
                                text = stringResource(
                                    R.string.ui_stats_streak_badge,
                                    stats.currentStreakDays,
                                ),
                                containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                contentColor = MaterialTheme.colorScheme.primary,
                            )
                        }
                    } else {
                        null
                    },
                )
            }

            if (!hasData) {
                item(key = "stats-empty") {
                    BrandCard {
                        EmptyState(
                            icon = Icons.Rounded.Timer,
                            title = stringResource(R.string.ui_stats_empty_title),
                            message = stringResource(R.string.ui_stats_empty_message),
                            actionText = stringResource(R.string.ui_stats_empty_action),
                            onAction = onStartFocus,
                        )
                    }
                }
            } else {
                item(key = "today-overview") {
                    TodayOverviewCard(stats = stats)
                }

                item(key = "week-chart") {
                    BrandCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                SectionHeader(title = stringResource(R.string.ui_stats_week_title))
                            }
                            Text(
                                text = stringResource(
                                    R.string.ui_stats_week_total,
                                    stats.last7Days.sumOf { it.pomodoros },
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = stringResource(R.string.ui_stats_week_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(16.dp))
                        WeekBarChart(days = stats.last7Days, onDayClick = onDayClick)
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = stringResource(R.string.ui_stats_week_tap_hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                item(key = "heatmap") {
                    BrandCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                SectionHeader(title = stringResource(R.string.ui_stats_heat_title))
                            }
                            Text(
                                text = stringResource(
                                    R.string.ui_stats_month_total,
                                    stats.last30Days.sumOf { it.pomodoros },
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = stringResource(R.string.ui_stats_heat_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(16.dp))
                        MonthHeatmap(days = stats.last30Days, onDayClick = onDayClick)
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = stringResource(R.string.ui_stats_heat_tap_hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                item(key = "hour-chart") {
                    HourDistributionCard(stats = stats, onHourClick = onHourClick)
                }

                if (recentSessions.isNotEmpty()) {
                    val recent = recentSessions.take(10)
                    item(key = "recent-header") {
                        Column {
                            Spacer(Modifier.height(4.dp))
                            SectionHeader(
                                title = stringResource(R.string.ui_stats_recent_title),
                            )
                            if (recent.any { it.isManual }) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = stringResource(R.string.ui_stats_manual_edit_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    items(
                        items = recent,
                        key = { session -> session.id },
                    ) { session ->
                        RecentSessionRow(
                            session = session,
                            onEditManual = if (session.isManual) {
                                { onManualEditRequested(session, null) }
                            } else {
                                null
                            },
                        )
                    }
                }
            }
        }

        // 手动补记入口：无论是否有数据都常驻右下角，便于补录昨天或更早完成的专注。
        ExtendedFloatingActionButton(
            onClick = onManualAddRequested,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 22.dp, bottom = 20.dp),
            shape = RoundedCornerShape(22.dp),
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            elevation = FloatingActionButtonDefaults.elevation(
                defaultElevation = 6.dp,
                pressedElevation = 10.dp,
            ),
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.ui_manual_add),
                style = MaterialTheme.typography.labelLarge,
            )
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 104.dp),
        )
    }

    val currentDetail = detail
    if (currentDetail != null) {
        StatsDetailSheet(
            detail = currentDetail,
            onDismiss = onDismissDetail,
            onEditManual = { session -> onManualEditRequested(session, currentDetail.window) },
        )
    }
}

@Composable
private fun TodayOverviewCard(stats: StatsSummary) {
    val colors = FocusTheme.colors
    BrandCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.ui_stats_today_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            if (stats.currentStreakDays > 0) {
                Text(
                    text = stringResource(
                        R.string.ui_stats_streak_badge,
                        stats.currentStreakDays,
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatBlock(
                value = "${stats.todayPomodoros}",
                label = stringResource(R.string.ui_stats_today_pomodoros),
                modifier = Modifier.weight(1f),
                valueColor = MaterialTheme.colorScheme.primary,
            )
            StatBlock(
                value = "${stats.todayFocusMinutes}",
                label = stringResource(R.string.ui_stats_today_minutes),
                modifier = Modifier.weight(1f),
            )
            StatBlock(
                value = "${stats.todayCompletedTasks}",
                label = stringResource(R.string.ui_stats_today_tasks),
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(16.dp))
        HorizontalDivider(color = colors.cardBorder)
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Text(
                text = stringResource(
                    R.string.ui_stats_total_focus,
                    stats.totalFocusMinutes,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = stringResource(
                    R.string.ui_stats_avg_daily,
                    stats.averageDailyMinutes,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun HourDistributionCard(stats: StatsSummary, onHourClick: (Int) -> Unit) {
    val peak = stats.hourlyFocusMinutes.filter { it.focusMinutes > 0 }.maxByOrNull { it.focusMinutes }
    BrandCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                SectionHeader(title = stringResource(R.string.ui_stats_hour_title))
            }
            Text(
                text = if (peak != null) {
                    stringResource(R.string.ui_stats_hour_peak, "${peak.hour}:00")
                } else {
                    stringResource(R.string.ui_stats_hour_empty)
                },
                style = MaterialTheme.typography.labelMedium,
                color = if (peak != null) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = stringResource(R.string.ui_stats_hour_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))
        HourDistributionChart(hours = stats.hourlyFocusMinutes, onHourClick = onHourClick)
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.ui_stats_hour_tap_hint),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (stats.totalPomodoros > 0) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = stringResource(
                    R.string.ui_stats_total_pomodoros,
                    stats.totalPomodoros,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun RecentSessionRow(session: FocusSession, onEditManual: (() -> Unit)?) {
    val colors = FocusTheme.colors
    // 时长用 durationMs（真实专注时长）；跨天暂停过的会话用 wall 差会把暂停时间也算进去。
    val minutes = (session.durationMs / 60_000L).toInt().coerceAtLeast(1)
    val crossesDay = timestampToLocalDate(session.startedAt) != timestampToLocalDate(session.endedAt)
    val startLabel = if (crossesDay) {
        formatDateTimeLabel(session.startedAt)
    } else {
        formatTimeLabel(session.startedAt)
    }
    BrandCard(onClick = onEditManual, contentPadding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(
                        if (session.completed) {
                            colors.successContainer
                        } else {
                            colors.tintSurface
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (session.phase == Phase.FOCUS) {
                        Icons.Rounded.Timer
                    } else {
                        Icons.Rounded.LocalCafe
                    },
                    contentDescription = null,
                    tint = if (session.completed) {
                        colors.success
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    // v1.2.3 曾把 JSON null 读成字面量 "null"，这里一并按「未关联任务」展示。
                    text = session.taskTitle?.takeIf { it.isNotBlank() && it != "null" }
                        ?: stringResource(R.string.ui_stats_no_task),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = stringResource(
                        R.string.ui_stats_session_meta,
                        startLabel,
                        minutes,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(10.dp))
            PillBadge(
                text = stringResource(
                    when {
                        session.isManual -> R.string.ui_stats_session_manual
                        session.completed -> R.string.ui_stats_session_completed
                        else -> R.string.ui_stats_session_interrupted
                    },
                ),
                containerColor = if (session.completed && !session.isManual) {
                    colors.successContainer
                } else {
                    colors.tintSurface
                },
                contentColor = if (session.completed && !session.isManual) {
                    colors.success
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            if (onEditManual != null) {
                Spacer(Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.Rounded.Edit,
                    contentDescription = stringResource(R.string.ui_cd_edit_manual_record),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

/**
 * 统计明细弹层：点击柱状图 / 热力图 / 小时分布后展示该时间段的全部会话。
 * 显示具体日期、每条会话的起止时间、时长、任务与完成状态。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StatsDetailSheet(
    detail: StatsDetail,
    onDismiss: () -> Unit,
    onEditManual: (FocusSession) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                // 横屏时弹层可用高度很小，记录一多就看不到底部；必须让内容整体可滚动。
                .verticalScroll(rememberScrollState())
                .padding(start = 22.dp, end = 22.dp, bottom = 28.dp),
        ) {
            Text(
                text = stringResource(R.string.ui_stats_detail_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = detailTitle(detail),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(
                    R.string.ui_stats_detail_summary,
                    detail.focusMinutes,
                    detail.pomodoros,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
            if (detail.sessions.isEmpty()) {
                Text(
                    text = stringResource(R.string.ui_stats_detail_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                detail.sessions.forEach { session ->
                    DetailSessionRow(
                        session = session,
                        onEditManual = if (session.isManual) {
                            { onEditManual(session) }
                        } else {
                            null
                        },
                    )
                    Spacer(Modifier.height(8.dp))
                }
            }
            if (detail.sessions.any { it.isManual }) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.ui_stats_manual_edit_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) {
                    Text(text = stringResource(R.string.ui_stats_detail_close))
                }
            }
        }
    }
}

@Composable
private fun detailTitle(detail: StatsDetail): String = when (val window = detail.window) {
    is StatsDetailWindow.Day -> "${formatDateLabel(window.date)} · ${weekdayLabel(window.date)}"
    is StatsDetailWindow.Hour -> stringResource(
        R.string.ui_stats_detail_hour_title,
        window.hour,
        window.hour + 1,
    )
}

@Composable
private fun DetailSessionRow(session: FocusSession, onEditManual: (() -> Unit)?) {
    val colors = FocusTheme.colors
    val isFocus = session.phase == Phase.FOCUS
    val sessionEnd = session.endedAt.takeIf { it > session.startedAt } ?: session.startedAt
    // 时长用 durationMs（真实专注时长）；跨天暂停过的会话用 wall 差会把暂停时间也算进去。
    val minutes = (session.durationMs / 60_000L).toInt().coerceAtLeast(1)
    val crossesDay = timestampToLocalDate(session.startedAt) != timestampToLocalDate(session.endedAt)
    val startLabel = if (crossesDay) {
        formatDateTimeLabel(session.startedAt)
    } else {
        formatTimeLabel(session.startedAt)
    }
    val endLabel = if (crossesDay) formatDateTimeLabel(sessionEnd) else formatTimeLabel(sessionEnd)
    BrandCard(onClick = onEditManual, contentPadding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(if (isFocus) colors.successContainer else colors.tintSurface),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (isFocus) Icons.Rounded.Timer else Icons.Rounded.LocalCafe,
                    contentDescription = null,
                    tint = if (isFocus) colors.success else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = session.taskTitle?.takeIf { it.isNotBlank() && it != "null" }
                        ?: stringResource(R.string.ui_stats_no_task),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = stringResource(
                        R.string.ui_stats_detail_session_meta,
                        startLabel,
                        endLabel,
                        minutes,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(8.dp))
            PillBadge(
                text = stringResource(
                    when {
                        !isFocus -> R.string.ui_stats_detail_break
                        session.isManual -> R.string.ui_stats_session_manual
                        session.completed -> R.string.ui_stats_session_completed
                        else -> R.string.ui_stats_session_interrupted
                    },
                ),
                containerColor = if (isFocus && session.completed) {
                    colors.successContainer
                } else {
                    colors.tintSurface
                },
                contentColor = if (isFocus && session.completed) {
                    colors.success
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            if (onEditManual != null) {
                Spacer(Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.Rounded.Edit,
                    contentDescription = stringResource(R.string.ui_cd_edit_manual_record),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun weekdayLabel(date: LocalDate): String {
    val res = when (date.dayOfWeek.value) {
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
