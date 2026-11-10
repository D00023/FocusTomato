package com.focus.tomato.core

import android.content.Context
import com.focus.tomato.domain.Timer
import com.focus.tomato.domain.model.TimerStatus
import com.focus.tomato.domain.model.TimerUiState
import com.focus.tomato.domain.repository.SessionRepository
import com.focus.tomato.domain.repository.SettingsRepository
import com.focus.tomato.domain.repository.TaskRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 临时占位实现（Lead 骨架）。OWNER=core：实现完整计时状态机 / 前台服务 / 通知 / 提示音，
 * 保持构造器
 * `TimerManager(context: Context, settingsRepository, taskRepository, sessionRepository)`
 * 与 [Timer] 接口不变。
 */
class TimerManager(
    @Suppress("UNUSED_PARAMETER") context: Context,
    @Suppress("UNUSED_PARAMETER") private val settingsRepository: SettingsRepository,
    @Suppress("UNUSED_PARAMETER") private val taskRepository: TaskRepository,
    @Suppress("UNUSED_PARAMETER") private val sessionRepository: SessionRepository,
) : Timer {

    private val _state = MutableStateFlow(TimerUiState())
    override val state: StateFlow<TimerUiState> = _state.asStateFlow()

    override fun start() {
        _state.value = _state.value.copy(status = TimerStatus.RUNNING)
    }

    override fun pause() {
        _state.value = _state.value.copy(status = TimerStatus.PAUSED)
    }

    override fun resume() {
        _state.value = _state.value.copy(status = TimerStatus.RUNNING)
    }

    override fun toggle() {
        when (_state.value.status) {
            TimerStatus.RUNNING -> pause()
            TimerStatus.PAUSED -> resume()
            TimerStatus.IDLE -> start()
        }
    }

    override fun skip() = Unit

    override fun stop() {
        _state.value = TimerUiState()
    }

    override fun resetPhase() {
        _state.value = _state.value.copy(
            status = TimerStatus.IDLE,
            remainingMs = _state.value.phaseTotalMs,
        )
    }

    override fun setActiveTask(taskId: Long?, title: String?) {
        _state.value = _state.value.copy(activeTaskId = taskId, activeTaskTitle = title)
    }
}