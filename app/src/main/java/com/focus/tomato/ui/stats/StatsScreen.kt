package com.focus.tomato.ui.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.HourglassBottom
import androidx.compose.material.icons.rounded.LocalCafe
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.focus.tomato.AppContainer
import com.focus.tomato.R
import com.focus.tomato.domain.FocusDurationFormat
import com.focus.tomato.edition.EditionHooks
import com.focus.tomato.domain.model.FocusSession
import com.focus.tomato.domain.model.formatClock
import com.focus.tomato.domain.model.Phase
import com.focus.tomato.domain.model.StatsSummary
import com.focus.tomato.ui.components.BrandCard
import com.focus.tomato.ui.components.ConfirmDialog
import com.focus.tomato.ui.components.EmptyState
import com.focus.tomato.ui.components.FocusScreenBackground
import com.focus.tomato.ui.components.PillBadge
import com.focus.tomato.ui.components.ScreenTitle
import com.focus.tomato.ui.components.SectionHeader
import com.focus.tomato.ui.theme.FocusTheme
import com.focus.tomato.ui.theme.PillShape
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
    // 专属版可选插槽：在统计页最顶部（标题之前）悬挂通栏的专属计时牌；正式版为空。
    val editionStatsHeader = EditionHooks.statsHeaderEnabled
    val hasData = stats.totalPomodoros > 0 ||
        stats.todayPomodoros > 0 ||
        recentSessions.isNotEmpty() ||
        stats.last7Days.any { it.focusMinutes > 0 }
    val recent = recentSessions.take(10)

    FocusScreenBackground(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 22.dp,
                end = 22.dp,
                top = if (editionStatsHeader) 0.dp else 20.dp,
                bottom = 110.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (editionStatsHeader) {
                item(key = "edition-stats-header") {
                    EditionHooks.StatsHeaderSlot()
                }
            }

            item(key = "stats-header") {
                ScreenTitle(
                    title = stringResource(R.string.ui_stats_title),
                    subtitle = stringResource(R.string.ui_stats_subtitle),
                    modifier = Modifier.padding(top = if (editionStatsHeader) 8.dp else 0.dp),
                    trailing = if (stats.currentStreakDays > 0) {
                        { StreakBadge(days = stats.currentStreakDays) }
                    } else {
                        null
                    },
                )
            }

            // 总专注时长主卡：无论有没有记录都显示，空数据时是「0 分钟」。
            item(key = "total-focus") {
                TotalFocusCard(stats = stats)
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
                    StatsChartCard(
                        icon = Icons.Rounded.BarChart,
                        iconTint = MaterialTheme.colorScheme.primary,
                        iconContainer = FocusTheme.colors.tintSurface,
                        title = stringResource(R.string.ui_stats_week_title),
                        subtitle = stringResource(R.string.ui_stats_week_subtitle),
                        badgeText = stringResource(
                            R.string.ui_stats_week_total,
                            stats.last7Days.sumOf { it.pomodoros },
                        ),
                    ) {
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
                    StatsChartCard(
                        icon = Icons.Rounded.CalendarMonth,
                        iconTint = FocusTheme.colors.amber,
                        iconContainer = FocusTheme.colors.amberContainer,
                        title = stringResource(R.string.ui_stats_heat_title),
                        subtitle = stringResource(R.string.ui_stats_heat_subtitle),
                        badgeText = stringResource(
                            R.string.ui_stats_month_total,
                            stats.last30Days.sumOf { it.pomodoros },
                        ),
                    ) {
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

                if (recent.isNotEmpty()) {
                    item(key = "recent-header") {
                        Column {
                            Spacer(Modifier.height(4.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(RoundedCornerShape(11.dp))
                                        .background(FocusTheme.colors.tintSurface),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.History,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(17.dp),
                                    )
                                }
                                Spacer(Modifier.width(10.dp))
                                SectionHeader(
                                    title = stringResource(R.string.ui_stats_recent_title),
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (recent.any { it.isManual }) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = stringResource(R.string.ui_stats_manual_edit_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    // 留出右下角「手动添加」悬浮按钮的宽度，避免提示文字被遮挡。
                                    modifier = Modifier.padding(end = 118.dp),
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

/** 页头的连续专注天数胶囊：小火苗图标 + 文案。 */
@Composable
private fun StreakBadge(days: Int) {
    Surface(
        shape = PillShape,
        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
        contentColor = MaterialTheme.colorScheme.primary,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.LocalFireDepartment,
                contentDescription = null,
                modifier = Modifier.size(15.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = stringResource(R.string.ui_stats_streak_badge, days),
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

/**
 * 统计页主视觉卡：把「累计专注了多久」换算成小时 + 分钟友好格式（如 2 小时 9 分钟），
 * 副文案同时给出精确总分钟、累计番茄数与有专注记录的天数。
 */
@Composable
private fun TotalFocusCard(stats: StatsSummary, modifier: Modifier = Modifier) {
    val colors = FocusTheme.colors
    val totalMinutes = stats.totalFocusMinutes.coerceAtLeast(0)
    val time = FocusDurationFormat.split(totalMinutes)
    val valueText = when {
        time.hours > 0 && time.minutes > 0 -> stringResource(
            R.string.ui_stats_total_focus_hours_minutes,
            time.hours,
            time.minutes,
        )
        time.hours > 0 -> stringResource(R.string.ui_stats_total_focus_hours, time.hours)
        else -> stringResource(R.string.ui_stats_total_focus_minutes, time.minutes)
    }
    val valueStyle = if (valueText.length > 10) {
        MaterialTheme.typography.headlineLarge
    } else {
        MaterialTheme.typography.headlineLarge.copy(fontSize = 38.sp, lineHeight = 46.sp)
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        colors.heroGradientStart,
                        colors.heroGradientMid,
                        colors.heroGradientEnd,
                    ),
                ),
            )
            .drawBehind {
                // 右上角大光斑 + 右下小光斑 + 一道细光环，让主卡更有层次。
                drawCircle(
                    color = colors.onHero.copy(alpha = 0.12f),
                    radius = size.width * 0.42f,
                    center = Offset(size.width * 0.96f, size.height * 0.02f),
                )
                drawCircle(
                    color = colors.onHero.copy(alpha = 0.08f),
                    radius = size.width * 0.26f,
                    center = Offset(size.width * 0.88f, size.height * 0.96f),
                )
                drawCircle(
                    color = colors.onHero.copy(alpha = 0.10f),
                    radius = size.width * 0.30f,
                    center = Offset(size.width * 0.99f, size.height * 0.48f),
                    style = Stroke(width = 1.5.dp.toPx()),
                )
            },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.onHero.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.HourglassBottom,
                        contentDescription = null,
                        tint = colors.onHero,
                        modifier = Modifier.size(19.dp),
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.ui_stats_total_focus_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.onHero,
                    modifier = Modifier.weight(1f),
                )
                Surface(
                    shape = PillShape,
                    color = colors.onHero.copy(alpha = 0.16f),
                    contentColor = colors.onHero,
                ) {
                    Text(
                        text = stringResource(R.string.ui_stats_total_focus_all_time),
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = valueText,
                style = valueStyle,
                color = colors.onHero,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (totalMinutes == 0) {
                    stringResource(R.string.ui_stats_total_focus_empty_hint)
                } else {
                    stringResource(
                        R.string.ui_stats_total_focus_breakdown,
                        totalMinutes,
                        stats.totalPomodoros,
                        stats.activeDays,
                    )
                },
                style = MaterialTheme.typography.bodySmall,
                color = colors.onHero.copy(alpha = 0.88f),
            )
        }
    }
}

@Composable
private fun TodayOverviewCard(stats: StatsSummary) {
    val colors = FocusTheme.colors
    val today = LocalDate.now()
    BrandCard(contentPadding = PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(colors.tintSurface),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Today,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(17.dp),
                )
            }
            Spacer(Modifier.width(10.dp))
            Text(
                text = stringResource(R.string.ui_stats_today_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "${formatDateLabel(today)} · ${weekdayLabel(today)}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TodayMetricTile(
                value = "${stats.todayPomodoros}",
                label = stringResource(R.string.ui_stats_today_pomodoros),
                icon = Icons.Rounded.Timer,
                accent = MaterialTheme.colorScheme.primary,
                container = colors.tintSurface,
                modifier = Modifier.weight(1f),
            )
            TodayMetricTile(
                value = "${stats.todayFocusMinutes}",
                label = stringResource(R.string.ui_stats_today_minutes),
                icon = Icons.Rounded.Schedule,
                accent = colors.amber,
                container = colors.amberContainer,
                modifier = Modifier.weight(1f),
            )
            TodayMetricTile(
                value = "${stats.todayCompletedTasks}",
                label = stringResource(R.string.ui_stats_today_tasks),
                icon = Icons.Rounded.TaskAlt,
                accent = colors.success,
                container = colors.successContainer,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(12.dp))
        HorizontalDivider(color = colors.cardBorder)
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.TrendingUp,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(15.dp),
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = stringResource(R.string.ui_stats_avg_daily, stats.averageDailyMinutes),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.weight(1f))
            Icon(
                imageVector = Icons.Rounded.LocalFireDepartment,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                modifier = Modifier.size(15.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = stringResource(R.string.ui_stats_best_streak, stats.bestStreakDays),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 今日概览里的单个指标块：浅色底 + 图标 + 大数字 + 标签。 */
@Composable
private fun TodayMetricTile(
    value: String,
    label: String,
    icon: ImageVector,
    accent: Color,
    container: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(container)
            .padding(vertical = 10.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.headlineSmall,
            color = accent,
            maxLines = 1,
        )
        Spacer(Modifier.height(1.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

/**
 * 图表卡片统一头部：圆角图标底板 + 标题 + 胶囊摘要，下面是指标说明与图表内容。
 */
@Composable
private fun StatsChartCard(
    icon: ImageVector,
    iconTint: Color,
    iconContainer: Color,
    title: String,
    subtitle: String,
    badgeText: String,
    badgeContainer: Color = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f),
    badgeContent: Color = MaterialTheme.colorScheme.primary,
    content: @Composable ColumnScope.() -> Unit,
) {
    BrandCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(iconContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(8.dp))
            PillBadge(
                text = badgeText,
                containerColor = badgeContainer,
                contentColor = badgeContent,
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))
        content()
    }
}

@Composable
private fun HourDistributionCard(stats: StatsSummary, onHourClick: (Int) -> Unit) {
    val colors = FocusTheme.colors
    val peak = stats.hourlyFocusMinutes.filter { it.focusMinutes > 0 }.maxByOrNull { it.focusMinutes }
    StatsChartCard(
        icon = Icons.Rounded.Schedule,
        iconTint = colors.success,
        iconContainer = colors.successContainer,
        title = stringResource(R.string.ui_stats_hour_title),
        subtitle = stringResource(R.string.ui_stats_hour_subtitle),
        badgeText = if (peak != null) {
            stringResource(R.string.ui_stats_hour_peak, "${peak.hour}:00")
        } else {
            stringResource(R.string.ui_stats_hour_empty)
        },
        badgeContainer = if (peak != null) colors.success.copy(alpha = 0.12f) else colors.tintSurface,
        badgeContent = if (peak != null) colors.success else MaterialTheme.colorScheme.onSurfaceVariant,
    ) {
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
    val iconContainer = when {
        session.isManual -> colors.tintSurface
        session.completed -> colors.successContainer
        else -> colors.tintSurface
    }
    val iconTint = when {
        session.isManual -> MaterialTheme.colorScheme.primary
        session.completed -> colors.success
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    BrandCard(onClick = onEditManual, contentPadding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(iconContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (session.phase == Phase.FOCUS) {
                        Icons.Rounded.Timer
                    } else {
                        Icons.Rounded.LocalCafe
                    },
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(19.dp),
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
                    .size(36.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (isFocus) colors.successContainer else colors.tintSurface),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (isFocus) Icons.Rounded.Timer else Icons.Rounded.LocalCafe,
                    contentDescription = null,
                    tint = if (isFocus) colors.success else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(17.dp),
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
                if (isFocus && session.trace.token != null) {
                    SessionTimingDetail(session)
                }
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
private fun SessionTimingDetail(session: FocusSession) {
    val pauses = session.trace.pauses
    val text = buildList {
        if (session.trace.continuous) add(stringResource(R.string.timing_continuous))
        if (session.durationMs > session.plannedMs) {
            add(stringResource(R.string.timing_extra, formatClock(session.durationMs - session.plannedMs)))
        }
        if (pauses.isNotEmpty()) {
            add(stringResource(
                R.string.timing_summary, pauses.size,
                formatClock(pauses.sumOf { it.durationMs }),
                formatClock(pauses.maxOf { it.durationMs }),
                formatClock(session.trace.longestRun(session.durationMs)),
            ))
            for (pause in pauses) {
                add(stringResource(
                    R.string.timing_pause_interval, formatDateTimeLabel(pause.start),
                    formatDateTimeLabel(pause.end), formatClock(pause.durationMs),
                ))
            }
        }
    }
    if (text.isNotEmpty()) {
        Text(
            text = text.joinToString("\n"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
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
