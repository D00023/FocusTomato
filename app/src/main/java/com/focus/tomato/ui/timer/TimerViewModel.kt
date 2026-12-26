package com.focus.tomato.ui.timer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.focus.tomato.domain.Timer
import com.focus.tomato.domain.model.AppSettings
import com.focus.tomato.domain.model.DailyGoalMode
import com.focus.tomato.domain.model.StatsSummary
import com.focus.tomato.domain.model.TaskItem
import com.focus.tomato.domain.model.TimerUiState
import com.focus.tomato.domain.repository.SessionRepository
import com.focus.tomato.domain.repository.SettingsRepository
import com.focus.tomato.domain.repository.TaskRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * 番茄钟页状态。计时逻辑全部在 [Timer]（domain/core）里，这里只做转发、任务列表筛选，
 * 以及首页的快捷设置写入（单次专注时长、每日目标）。
 */
class TimerViewModel(
    private val timer: Timer,
    taskRepository: TaskRepository,
    private val settingsRepository: SettingsRepository,
    sessionRepository: SessionRepository,
) : ViewModel() {

    val state: StateFlow<TimerUiState> = timer.state

    /** 今日统计：首页目标卡据此在「番茄数」与「专注分钟」两种目标间切换展示。 */
    val stats: StateFlow<StatsSummary> = sessionRepository.stats
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = StatsSummary(),
        )

    /** 任务选择面板里展示的未完成任务。 */
    val pendingTasks: StateFlow<List<TaskItem>> = taskRepository.tasks
        .map { tasks -> tasks.filter { !it.isDone } }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList(),
        )

    val settings: StateFlow<AppSettings> = settingsRepository.settings
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = AppSettings(),
        )

    fun start() = guard { timer.start() }

    fun startOvertime() = guard { timer.startOvertime() }

    fun pause() = guard { timer.pause() }

    fun resume() = guard { timer.resume() }

    fun toggle() = guard { timer.toggle() }

    fun skip() = guard { timer.skip() }

    fun stop() = guard { timer.stop() }

    fun resetPhase() = guard { timer.resetPhase() }

    fun setActiveTask(taskId: Long?, title: String?) = guard { timer.setActiveTask(taskId, title) }

    /**
     * 首页快捷修改单次专注时长。
     * 计时引擎的语义是「不追溯进行中的阶段」：IDLE 下立即刷新显示，RUNNING/PAUSED 下只影响下一次。
     */
    fun setFocusMinutes(value: Int) = updateSettings { it.copy(focusMinutes = value) }

    /** 首页/设置页快捷修改每日目标：计量方式与目标值一次性写入。 */
    fun setGoal(mode: DailyGoalMode, pomodoros: Int, minutes: Int) = updateSettings {
        it.copy(goalMode = mode, dailyGoalPomodoros = pomodoros, dailyGoalMinutes = minutes)
    }

    private fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch {
            // 设置写入失败不应影响计时；失败后设置页/首页会保持旧值，可重试。
            runCatching { settingsRepository.update(transform) }
        }
    }

    /** 任何计时器实现异常都不能让页面崩溃。 */
    private fun guard(block: () -> Unit) {
        runCatching { block() }
    }
}
