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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LocalCafe
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.focus.tomato.ui.components.EmptyState
import com.focus.tomato.ui.components.FocusScreenBackground
import com.focus.tomato.ui.components.PillBadge
import com.focus.tomato.ui.components.ScreenTitle
import com.focus.tomato.ui.components.SectionHeader
import com.focus.tomato.ui.components.StatBlock
import com.focus.tomato.ui.theme.FocusTheme
import com.focus.tomato.ui.util.formatTimeLabel
import com.focus.tomato.ui.util.viewModelFactory

/** 统计页入口。 */
@Composable
fun StatsRoute(
    container: AppContainer,
    onStartFocus: () -> Unit,
) {
    val viewModel: StatsViewModel = viewModel(
        factory = viewModelFactory { StatsViewModel(container.sessionRepository) },
    )
    val stats by viewModel.stats.collectAsStateWithLifecycle()
    val recentSessions by viewModel.recentSessions.collectAsStateWithLifecycle()

    StatsScreen(
        stats = stats,
        recentSessions = recentSessions,
        onStartFocus = onStartFocus,
    )
}

@Composable
private fun StatsScreen(
    stats: StatsSummary,
    recentSessions: List<FocusSession>,
    onStartFocus: () -> Unit,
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
                        WeekBarChart(days = stats.last7Days)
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
                        MonthHeatmap(days = stats.last30Days)
                    }
                }

                item(key = "hour-chart") {
                    HourDistributionCard(stats = stats)
                }

                if (recentSessions.isNotEmpty()) {
                    item(key = "recent-header") {
                        Column {
                            Spacer(Modifier.height(4.dp))
                            SectionHeader(
                                title = stringResource(R.string.ui_stats_recent_title),
                            )
                        }
                    }
                    items(
                        items = recentSessions.take(10),
                        key = { session -> session.id },
                    ) { session ->
                        RecentSessionRow(session = session)
                    }
                }
            }
        }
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
private fun HourDistributionCard(stats: StatsSummary) {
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
        HourDistributionChart(hours = stats.hourlyFocusMinutes)
        if (stats.totalPomodoros > 0) {
            Spacer(Modifier.height(12.dp))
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
private fun RecentSessionRow(session: FocusSession) {
    val colors = FocusTheme.colors
    val sessionEnd = session.endedAt.takeIf { it > session.startedAt } ?: session.startedAt
    val minutes = ((sessionEnd - session.startedAt) / 60_000L).toInt().coerceAtLeast(1)
    BrandCard(contentPadding = PaddingValues(14.dp)) {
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
                    text = session.taskTitle?.takeIf { it.isNotBlank() }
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
                        formatTimeLabel(session.startedAt),
                        minutes,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(10.dp))
            PillBadge(
                text = stringResource(
                    if (session.completed) {
                        R.string.ui_stats_session_completed
                    } else {
                        R.string.ui_stats_session_interrupted
                    },
                ),
                containerColor = if (session.completed) {
                    colors.successContainer
                } else {
                    colors.tintSurface
                },
                contentColor = if (session.completed) {
                    colors.success
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}