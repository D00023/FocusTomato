package com.focus.tomato.ui.stats

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.focus.tomato.R
import com.focus.tomato.domain.ManualFocusInput
import com.focus.tomato.domain.ManualFocusRules
import com.focus.tomato.domain.model.FocusSession
import com.focus.tomato.domain.model.Phase
import com.focus.tomato.domain.model.StatsSummary
import com.focus.tomato.domain.model.TaskItem
import com.focus.tomato.domain.repository.SessionRepository
import com.focus.tomato.domain.repository.SettingsRepository
import com.focus.tomato.domain.repository.TaskRepository
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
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

/** 统计页状态（含手动补记专注记录）。 */
class StatsViewModel(
    private val sessionRepository: SessionRepository,
    private val taskRepository: TaskRepository,
    settingsRepository: SettingsRepository,
) : ViewModel() {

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

    /** 全部任务，供手动补记时选择关联任务。 */
    val tasks: StateFlow<List<TaskItem>> = taskRepository.tasks.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList(),
    )

    /** 手动补记的默认专注时长：跟随「单次专注」设置，并限制在补记允许的范围内。 */
    val defaultFocusMinutes: StateFlow<Int> = settingsRepository.settings
        .map { it.focusMinutes.coerceIn(ManualFocusRules.MIN_MINUTES, ManualFocusRules.MAX_MINUTES) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = 25,
        )

    private val _detail = MutableStateFlow<StatsDetail?>(null)

    /** 当前打开的明细弹层；null 表示未打开。 */
    val detail: StateFlow<StatsDetail?> = _detail.asStateFlow()

    private var detailJob: Job? = null

    private val _messageRes = MutableStateFlow<Int?>(null)

    /** 一次性提示（手动记录保存成功 / 失败），由界面用 Snackbar 展示后调用 [consumeMessage]。 */
    val messageRes: StateFlow<Int?> = _messageRes.asStateFlow()

    private val _savingManual = MutableStateFlow(false)

    /** 是否正在保存手动记录（用于禁用按钮，避免连点重复写入）。 */
    val savingManual: StateFlow<Boolean> = _savingManual.asStateFlow()

    fun consumeMessage() {
        _messageRes.value = null
    }

    // ---------- 查看明细 ----------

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

    // ---------- 手动补记 ----------

    /**
     * 保存一条手动补记的专注记录。
     *
     * - 规则校验不通过：不写库，提示失败并回调 onDone(false)；
     * - 写入成功后若关联了任务，把该任务的已完成番茄数 +1；
     * - 无论成功失败，结束时在主线程回调 [onDone]（true 表示已成功写入）。
     */
    fun submitManualRecord(input: ManualFocusInput, onDone: (Boolean) -> Unit) {
        if (_savingManual.value) return
        val now = System.currentTimeMillis()
        val session = ManualFocusRules.buildManualSession(now, ZoneId.systemDefault(), input)
        if (session == null) {
            // 正常情况下界面已实时校验并禁用保存按钮；走到这里说明时钟/输入在提交瞬间变得非法。
            _messageRes.value = R.string.ui_manual_save_failed
            onDone(false)
            return
        }
        _savingManual.value = true
        viewModelScope.launch {
            val inserted = runCatching { sessionRepository.insert(session) }
            if (inserted.isSuccess) {
                val taskId = session.taskId
                if (taskId != null) {
                    runCatching { taskRepository.incrementCompletedPomodoros(taskId, 1) }
                        .onFailure { Log.w(TAG, "手动记录关联任务番茄数 +1 失败: taskId=$taskId", it) }
                }
                _messageRes.value = R.string.ui_manual_saved
                _savingManual.value = false
                onDone(true)
            } else {
                Log.w(TAG, "保存手动专注记录失败", inserted.exceptionOrNull())
                _messageRes.value = R.string.ui_manual_save_failed
                _savingManual.value = false
                onDone(false)
            }
        }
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

    private companion object {
        const val TAG = "StatsViewModel"
    }
}
