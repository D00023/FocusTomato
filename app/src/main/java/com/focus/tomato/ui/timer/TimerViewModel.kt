package com.focus.tomato.ui.timer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.focus.tomato.domain.Timer
import com.focus.tomato.domain.model.AppSettings
import com.focus.tomato.domain.model.TaskItem
import com.focus.tomato.domain.model.TimerUiState
import com.focus.tomato.domain.repository.SettingsRepository
import com.focus.tomato.domain.repository.TaskRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/**
 * 番茄钟页状态。计时逻辑全部在 [Timer]（domain/core）里，这里只做转发与任务列表筛选。
 */
class TimerViewModel(
    private val timer: Timer,
    taskRepository: TaskRepository,
    settingsRepository: SettingsRepository,
) : ViewModel() {

    val state: StateFlow<TimerUiState> = timer.state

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

    fun pause() = guard { timer.pause() }

    fun resume() = guard { timer.resume() }

    fun toggle() = guard { timer.toggle() }

    fun skip() = guard { timer.skip() }

    fun stop() = guard { timer.stop() }

    fun resetPhase() = guard { timer.resetPhase() }

    fun setActiveTask(taskId: Long?, title: String?) = guard { timer.setActiveTask(taskId, title) }

    /** 任何计时器实现异常都不能让页面崩溃。 */
    private fun guard(block: () -> Unit) {
        runCatching { block() }
    }
}