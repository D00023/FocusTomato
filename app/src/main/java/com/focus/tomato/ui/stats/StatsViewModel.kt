package com.focus.tomato.ui.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.focus.tomato.domain.model.FocusSession
import com.focus.tomato.domain.model.Phase
import com.focus.tomato.domain.model.StatsSummary
import com.focus.tomato.domain.repository.SessionRepository
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** 统计明细的时间窗口：某一天，或今天的某一个小时。 */
sealed interface StatsDetailWindow {
    val date: LocalDate

    data class Day(override val date: LocalDate) : StatsDetailWindow

    data class Hour(override val date: LocalDate, val hour: Int) : StatsDetailWindow
}

/**
 * 某天 / 某小时的会话明细。
 * [sessions] 含休息记录；[focusMinutes] 与 [pomodoros] 只统计专注会话（与统计页口径一致）。
 */
data class StatsDetail(
    val window: StatsDetailWindow,
    val focusMinutes: Int,
    val pomodoros: Int,
    val sessions: List<FocusSession>,
)

/** 统计页状态。 */
class StatsViewModel(private val sessionRepository: SessionRepository) : ViewModel() {

    val stats: StateFlow<StatsSummary> = sessionRepository.stats.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = StatsSummary(),
    )

    val recentSessions: StateFlow<List<FocusSession>> = sessionRepository.recentSessions.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList(),
    )

    private val _detail = MutableStateFlow<StatsDetail?>(null)

    /** 当前打开的明细弹层；null 表示未打开。 */
    val detail: StateFlow<StatsDetail?> = _detail.asStateFlow()

    private var detailJob: Job? = null

    /** 查看某一天的专注明细（点击近 7 天柱状图 / 近 30 天热力图）。 */
    fun showDay(date: LocalDate) {
        loadDetail(StatsDetailWindow.Day(date))
    }

    /** 查看今天某一小时的专注明细（点击 24 小时分布图）。 */
    fun showHour(hour: Int) {
        if (hour !in 0..23) return
        loadDetail(StatsDetailWindow.Hour(LocalDate.now(), hour))
    }

    fun dismissDetail() {
        detailJob?.cancel()
        _detail.value = null
    }

    private fun loadDetail(window: StatsDetailWindow) {
        detailJob?.cancel()
        detailJob = viewModelScope.launch {
            val zone = ZoneId.systemDefault()
            val sessions = runCatching {
                sessionRepository.sessionsBetween(
                    startInclusive = windowStart(window, zone),
                    endExclusive = windowEnd(window, zone),
                )
            }.getOrDefault(emptyList())
            val focusSessions = sessions.filter { it.phase == Phase.FOCUS }
            _detail.value = StatsDetail(
                window = window,
                focusMinutes = (focusSessions.sumOf { it.durationMs } / 60_000L).toInt(),
                pomodoros = focusSessions.count { it.completed },
                sessions = sessions,
            )
        }
    }

    private fun windowStart(window: StatsDetailWindow, zone: ZoneId): Long = when (window) {
        is StatsDetailWindow.Day -> window.date.atStartOfDay(zone).toInstant().toEpochMilli()
        is StatsDetailWindow.Hour ->
            window.date.atTime(window.hour, 0).atZone(zone).toInstant().toEpochMilli()
    }

    private fun windowEnd(window: StatsDetailWindow, zone: ZoneId): Long = when (window) {
        is StatsDetailWindow.Day ->
            window.date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        is StatsDetailWindow.Hour ->
            window.date.atTime(window.hour, 0).plusHours(1).atZone(zone).toInstant().toEpochMilli()
    }
}