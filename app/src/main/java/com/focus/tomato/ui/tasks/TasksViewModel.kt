package com.focus.tomato.ui.tasks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.focus.tomato.R
import com.focus.tomato.domain.Timer
import com.focus.tomato.domain.model.TaskItem
import com.focus.tomato.domain.repository.SettingsRepository
import com.focus.tomato.domain.repository.TaskRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 任务编辑草稿（新建时 [taskId] == null）。 */
data class TaskDraft(
    val taskId: Long? = null,
    val title: String = "",
    val note: String = "",
    val estimatedPomodoros: Int = 1,
    val showTitleError: Boolean = false,
) {
    val isEditing: Boolean get() = taskId != null
}

/** 任务页状态：列表 / 编辑草稿 / 删除确认 / 一次性提示。 */
class TasksViewModel(
    private val taskRepository: TaskRepository,
    settingsRepository: SettingsRepository,
    private val timer: Timer,
) : ViewModel() {

    val tasks: StateFlow<List<TaskItem>> = taskRepository.tasks.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList(),
    )

    val activeTaskId: StateFlow<Long?> = timer.state
        .map { it.activeTaskId }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = null,
        )

    val focusMinutes: StateFlow<Int> = settingsRepository.settings
        .map { it.focusMinutes }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = 25,
        )

    private val _draft = MutableStateFlow<TaskDraft?>(null)
    val draft: StateFlow<TaskDraft?> = _draft.asStateFlow()

    private val _pendingDelete = MutableStateFlow<TaskItem?>(null)
    val pendingDelete: StateFlow<TaskItem?> = _pendingDelete.asStateFlow()

    private val _messageRes = MutableStateFlow<Int?>(null)
    val messageRes: StateFlow<Int?> = _messageRes.asStateFlow()

    fun consumeMessage() {
        _messageRes.value = null
    }

    // ---------- 编辑器 ----------

    fun openNewTask() {
        _draft.value = TaskDraft()
    }

    fun openTaskEditor(task: TaskItem) {
        _draft.value = TaskDraft(
            taskId = task.id,
            title = task.title,
            note = task.note,
            estimatedPomodoros = task.estimatedPomodoros,
        )
    }

    fun dismissEditor() {
        _draft.value = null
    }

    fun updateTitle(value: String) {
        _draft.update { it?.copy(title = value.take(60), showTitleError = false) }
    }

    fun updateNote(value: String) {
        _draft.update { it?.copy(note = value.take(300)) }
    }

    fun updateEstimate(value: Int) {
        _draft.update { it?.copy(estimatedPomodoros = value.coerceIn(1, 20)) }
    }

    fun saveDraft() {
        val draft = _draft.value ?: return
        val title = draft.title.trim()
        if (title.isEmpty()) {
            _draft.value = draft.copy(showTitleError = true)
            return
        }
        val note = draft.note.trim()
        viewModelScope.launch {
            runCatching {
                val id = draft.taskId
                if (id == null) {
                    taskRepository.add(
                        title = title,
                        estimatedPomodoros = draft.estimatedPomodoros,
                        note = note,
                    )
                } else {
                    taskRepository.get(id)?.let { existing ->
                        taskRepository.update(
                            existing.copy(
                                title = title,
                                note = note,
                                estimatedPomodoros = draft.estimatedPomodoros,
                            ),
                        )
                    }
                }
            }.onSuccess {
                _draft.value = null
                _messageRes.value = R.string.ui_task_saved
            }.onFailure {
                _messageRes.value = R.string.ui_task_save_failed
            }
        }
    }

    // ---------- 列表操作 ----------

    fun toggleDone(task: TaskItem) {
        viewModelScope.launch {
            runCatching {
                val markDone = !task.isDone
                taskRepository.setDone(task.id, markDone)
                if (markDone && timer.state.value.activeTaskId == task.id) {
                    timer.setActiveTask(null, null)
                }
            }.onFailure {
                _messageRes.value = R.string.ui_task_save_failed
            }
        }
    }

    fun setActiveTask(task: TaskItem) {
        viewModelScope.launch {
            runCatching {
                if (task.isDone) {
                    taskRepository.setDone(task.id, false)
                }
                timer.setActiveTask(task.id, task.title)
            }.onSuccess {
                _messageRes.value = R.string.ui_task_activated
            }.onFailure {
                _messageRes.value = R.string.ui_task_save_failed
            }
        }
    }

    fun requestDelete(task: TaskItem) {
        _pendingDelete.value = task
    }

    fun dismissDelete() {
        _pendingDelete.value = null
    }

    fun confirmDelete() {
        val task = _pendingDelete.value ?: return
        _pendingDelete.value = null
        viewModelScope.launch {
            runCatching {
                taskRepository.delete(task.id)
                if (timer.state.value.activeTaskId == task.id) {
                    timer.setActiveTask(null, null)
                }
            }.onSuccess {
                _messageRes.value = R.string.ui_task_deleted
            }.onFailure {
                _messageRes.value = R.string.ui_task_delete_failed
            }
        }
    }
}