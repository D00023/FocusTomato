@file:OptIn(ExperimentalMaterial3Api::class)

package com.focus.tomato.ui.tasks

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.focus.tomato.AppContainer
import com.focus.tomato.R
import com.focus.tomato.domain.model.TaskItem
import com.focus.tomato.ui.components.BrandCard
import com.focus.tomato.ui.components.ConfirmDialog
import com.focus.tomato.ui.components.EmptyState
import com.focus.tomato.ui.components.FocusScreenBackground
import com.focus.tomato.ui.components.MiniProgressBar
import com.focus.tomato.ui.components.PillBadge
import com.focus.tomato.ui.components.PrimaryPillButton
import com.focus.tomato.ui.components.ScreenTitle
import com.focus.tomato.ui.components.SectionHeader
import com.focus.tomato.ui.components.StepperButton
import com.focus.tomato.ui.theme.FocusTheme
import com.focus.tomato.ui.theme.SheetShape
import com.focus.tomato.ui.util.viewModelFactory
import androidx.compose.ui.platform.LocalContext

/** 任务页入口。 */
@Composable
fun TasksRoute(container: AppContainer) {
    val viewModel: TasksViewModel = viewModel(
        factory = viewModelFactory {
            TasksViewModel(
                taskRepository = container.taskRepository,
                settingsRepository = container.settingsRepository,
                timer = container.timer,
            )
        },
    )
    val tasks by viewModel.tasks.collectAsStateWithLifecycle()
    val activeTaskId by viewModel.activeTaskId.collectAsStateWithLifecycle()
    val draft by viewModel.draft.collectAsStateWithLifecycle()
    val pendingDelete by viewModel.pendingDelete.collectAsStateWithLifecycle()
    val messageRes by viewModel.messageRes.collectAsStateWithLifecycle()
    val focusMinutes by viewModel.focusMinutes.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(messageRes) {
        val res = messageRes ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(context.getString(res))
        viewModel.consumeMessage()
    }

    TasksScreen(
        tasks = tasks,
        activeTaskId = activeTaskId,
        snackbarHostState = snackbarHostState,
        onAddTask = viewModel::openNewTask,
        onEditTask = viewModel::openTaskEditor,
        onToggleDone = viewModel::toggleDone,
        onSetActive = viewModel::setActiveTask,
        onRequestDelete = viewModel::requestDelete,
    )

    draft?.let { currentDraft ->
        TaskEditorSheet(
            draft = currentDraft,
            focusMinutes = focusMinutes,
            onTitleChange = viewModel::updateTitle,
            onNoteChange = viewModel::updateNote,
            onEstimateChange = viewModel::updateEstimate,
            onSave = viewModel::saveDraft,
            onDismiss = viewModel::dismissEditor,
        )
    }

    pendingDelete?.let { task ->
        ConfirmDialog(
            title = stringResource(R.string.ui_task_delete_title),
            message = stringResource(R.string.ui_task_delete_message, task.title),
            confirmText = stringResource(R.string.ui_action_delete),
            onConfirm = viewModel::confirmDelete,
            onDismiss = viewModel::dismissDelete,
        )
    }
}

@Composable
private fun TasksScreen(
    tasks: List<TaskItem>,
    activeTaskId: Long?,
    snackbarHostState: SnackbarHostState,
    onAddTask: () -> Unit,
    onEditTask: (TaskItem) -> Unit,
    onToggleDone: (TaskItem) -> Unit,
    onSetActive: (TaskItem) -> Unit,
    onRequestDelete: (TaskItem) -> Unit,
) {
    val activeTasks = tasks.filter { !it.isDone }
    val doneTasks = tasks.filter { it.isDone }
    val subtitle = when {
        tasks.isEmpty() -> stringResource(R.string.ui_tasks_subtitle_empty)
        doneTasks.isEmpty() -> stringResource(R.string.ui_tasks_subtitle_active, activeTasks.size)
        else -> stringResource(
            R.string.ui_tasks_subtitle_active_done,
            activeTasks.size,
            doneTasks.size,
        )
    }

    FocusScreenBackground(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            ScreenTitle(
                title = stringResource(R.string.ui_tasks_title),
                subtitle = subtitle,
                modifier = Modifier
                    .padding(horizontal = 22.dp)
                    .padding(top = 20.dp, bottom = 16.dp),
            )

            if (tasks.isEmpty()) {
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    EmptyState(
                        icon = Icons.Rounded.TaskAlt,
                        title = stringResource(R.string.ui_task_empty_title),
                        message = stringResource(R.string.ui_task_empty_message),
                        actionText = stringResource(R.string.ui_task_empty_action),
                        onAction = onAddTask,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 22.dp,
                        end = 22.dp,
                        top = 2.dp,
                        bottom = 120.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(items = activeTasks, key = { it.id }) { task ->
                        TaskCard(
                            task = task,
                            isActive = task.id == activeTaskId,
                            onOpen = { onEditTask(task) },
                            onToggleDone = { onToggleDone(task) },
                            onSetActive = { onSetActive(task) },
                            onDelete = { onRequestDelete(task) },
                        )
                    }
                    if (doneTasks.isNotEmpty()) {
                        item(key = "done-section-header") {
                            Column {
                                Spacer(Modifier.height(10.dp))
                                SectionHeader(
                                    title = stringResource(
                                        R.string.ui_tasks_section_done,
                                        doneTasks.size,
                                    ),
                                )
                                Spacer(Modifier.height(2.dp))
                            }
                        }
                        items(items = doneTasks, key = { "done-${it.id}" }) { task ->
                            TaskCard(
                                task = task,
                                isActive = task.id == activeTaskId,
                                onOpen = { onEditTask(task) },
                                onToggleDone = { onToggleDone(task) },
                                onSetActive = { onSetActive(task) },
                                onDelete = { onRequestDelete(task) },
                            )
                        }
                    }
                }
            }
        }

        ExtendedFloatingActionButton(
            onClick = onAddTask,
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
                text = stringResource(R.string.ui_task_add),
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
}

@Composable
private fun TaskCard(
    task: TaskItem,
    isActive: Boolean,
    onOpen: () -> Unit,
    onToggleDone: () -> Unit,
    onSetActive: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = FocusTheme.colors
    val done = task.isDone
    BrandCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onOpen,
        containerColor = if (done) {
            MaterialTheme.colorScheme.surfaceContainerLow
        } else {
            colors.card
        },
        contentPadding = PaddingValues(16.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onToggleDone),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (done) {
                        Icons.Rounded.CheckCircle
                    } else {
                        Icons.Rounded.RadioButtonUnchecked
                    },
                    contentDescription = stringResource(R.string.ui_cd_task_done),
                    tint = if (done) colors.success else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(23.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = task.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = if (done) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        textDecoration = if (done) TextDecoration.LineThrough else null,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (isActive) {
                        Spacer(Modifier.width(8.dp))
                        PillBadge(
                            text = stringResource(R.string.ui_task_active_badge),
                            containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                            contentColor = MaterialTheme.colorScheme.primary,
                        )
                    }
                    TaskMenu(
                        task = task,
                        isActive = isActive,
                        onSetActive = onSetActive,
                        onToggleDone = onToggleDone,
                        onDelete = onDelete,
                    )
                }
                if (task.note.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = task.note,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MiniProgressBar(
                        progress = task.progress,
                        modifier = Modifier.weight(1f),
                        color = if (done) colors.success else MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = stringResource(
                            R.string.ui_task_progress_value,
                            task.completedPomodoros,
                            task.estimatedPomodoros,
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun TaskMenu(
    task: TaskItem,
    isActive: Boolean,
    onSetActive: () -> Unit,
    onToggleDone: () -> Unit,
    onDelete: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(
            onClick = { expanded = true },
            modifier = Modifier.size(36.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.MoreHoriz,
                contentDescription = stringResource(R.string.ui_action_more),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.ui_task_action_set_active)) },
                leadingIcon = { Icon(Icons.Rounded.Bolt, contentDescription = null) },
                enabled = !isActive,
                onClick = {
                    expanded = false
                    onSetActive()
                },
            )
            DropdownMenuItem(
                text = {
                    Text(
                        stringResource(
                            if (task.isDone) {
                                R.string.ui_task_action_reopen
                            } else {
                                R.string.ui_task_action_mark_done
                            },
                        ),
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = if (task.isDone) {
                            Icons.Rounded.EditNote
                        } else {
                            Icons.Rounded.CheckCircle
                        },
                        contentDescription = null,
                    )
                },
                onClick = {
                    expanded = false
                    onToggleDone()
                },
            )
            DropdownMenuItem(
                text = {
                    Text(
                        text = stringResource(R.string.ui_task_delete_action),
                        color = MaterialTheme.colorScheme.error,
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                    )
                },
                onClick = {
                    expanded = false
                    onDelete()
                },
            )
        }
    }
}

@Composable
private fun TaskEditorSheet(
    draft: TaskDraft,
    focusMinutes: Int,
    onTitleChange: (String) -> Unit,
    onNoteChange: (String) -> Unit,
    onEstimateChange: (Int) -> Unit,
    onSave: () -> Unit,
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
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 22.dp)
                .padding(bottom = 28.dp),
        ) {
            Text(
                text = stringResource(
                    if (draft.isEditing) {
                        R.string.ui_task_editor_edit_title
                    } else {
                        R.string.ui_task_editor_new_title
                    },
                ),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(18.dp))

            OutlinedTextField(
                value = draft.title,
                onValueChange = onTitleChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.ui_task_field_title)) },
                placeholder = { Text(stringResource(R.string.ui_task_field_title_placeholder)) },
                singleLine = true,
                isError = draft.showTitleError,
                supportingText = if (draft.showTitleError) {
                    { Text(stringResource(R.string.ui_task_field_title_error)) }
                } else {
                    null
                },
                shape = RoundedCornerShape(16.dp),
                textStyle = MaterialTheme.typography.bodyLarge,
            )
            Spacer(Modifier.height(16.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.ui_task_field_estimate),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = stringResource(R.string.ui_task_estimate_hint, focusMinutes),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                StepperButton(
                    symbol = "−",
                    contentDescription = null,
                    enabled = draft.estimatedPomodoros > 1,
                    onClick = { onEstimateChange(draft.estimatedPomodoros - 1) },
                )
                Text(
                    text = "${draft.estimatedPomodoros}",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                StepperButton(
                    symbol = "+",
                    contentDescription = null,
                    enabled = draft.estimatedPomodoros < 20,
                    onClick = { onEstimateChange(draft.estimatedPomodoros + 1) },
                )
            }
            Spacer(Modifier.height(16.dp))

            OutlinedTextField(
                value = draft.note,
                onValueChange = onNoteChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.ui_task_field_note)) },
                placeholder = { Text(stringResource(R.string.ui_task_field_note_placeholder)) },
                minLines = 3,
                maxLines = 5,
                shape = RoundedCornerShape(16.dp),
                textStyle = MaterialTheme.typography.bodyLarge,
            )
            Spacer(Modifier.height(22.dp))

            PrimaryPillButton(
                text = stringResource(R.string.ui_action_save),
                onClick = onSave,
                modifier = Modifier.fillMaxWidth(),
                icon = Icons.Rounded.CheckCircle,
            )
        }
    }
}