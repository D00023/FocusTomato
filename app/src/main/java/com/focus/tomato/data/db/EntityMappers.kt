package com.focus.tomato.data.db

import android.content.ContentValues
import android.database.Cursor
import com.focus.tomato.data.readTrace
import com.focus.tomato.data.toJson
import org.json.JSONObject
import android.database.sqlite.SQLiteDatabase
import com.focus.tomato.domain.model.FocusSession
import com.focus.tomato.domain.model.Phase
import com.focus.tomato.domain.model.TaskItem

/**
 * Cursor ↔ domain model 的映射与少量通用 SQL 辅助。
 *
 * 约定：所有模型的 `id` 列由 SQLite AUTOINCREMENT 生成，写入时**不**带 id；
 * 这里返回的 [ContentValues] 因此不含 id 列。
 */

/** 读取可空的 INTEGER 列（如 completed_at / task_id）。 */
private fun Cursor.getNullableLong(column: String): Long? {
    val index = getColumnIndexOrThrow(column)
    return if (isNull(index)) null else getLong(index)
}

/** Cursor 当前行 → [TaskItem]。投影必须来自 [DbSchema.TASK_COLUMNS]。 */
internal fun Cursor.toTaskItem(): TaskItem = TaskItem(
    id = getLong(getColumnIndexOrThrow(DbSchema.COL_ID)),
    title = getString(getColumnIndexOrThrow(DbSchema.COL_TITLE)).orEmpty(),
    note = getString(getColumnIndexOrThrow(DbSchema.COL_NOTE)).orEmpty(),
    estimatedPomodoros = getInt(getColumnIndexOrThrow(DbSchema.COL_ESTIMATED_POMODOROS)),
    completedPomodoros = getInt(getColumnIndexOrThrow(DbSchema.COL_COMPLETED_POMODOROS)),
    isDone = getInt(getColumnIndexOrThrow(DbSchema.COL_IS_DONE)) != 0,
    createdAt = getLong(getColumnIndexOrThrow(DbSchema.COL_CREATED_AT)),
    completedAt = getNullableLong(DbSchema.COL_COMPLETED_AT),
)

/**
 * Cursor 当前行 → [FocusSession]。
 *
 * `task_title` 列是 NOT NULL，因此"无关联任务"落库为空串；读取时再还原成 null，
 * 保证 domain 层语义（taskTitle == null ⇔ 没有关联任务）。
 */
internal fun Cursor.toFocusSession(): FocusSession = FocusSession(
    id = getLong(getColumnIndexOrThrow(DbSchema.COL_ID)),
    taskId = getNullableLong(DbSchema.COL_TASK_ID),
    taskTitle = getString(getColumnIndexOrThrow(DbSchema.COL_TASK_TITLE))
        .orEmpty()
        .takeIf { it.isNotEmpty() },
    phase = parsePhase(getString(getColumnIndexOrThrow(DbSchema.COL_PHASE))),
    startedAt = getLong(getColumnIndexOrThrow(DbSchema.COL_STARTED_AT)),
    endedAt = getLong(getColumnIndexOrThrow(DbSchema.COL_ENDED_AT)),
    durationMs = getLong(getColumnIndexOrThrow(DbSchema.COL_DURATION_MS)),
    plannedMs = getLong(getColumnIndexOrThrow(DbSchema.COL_PLANNED_MS)),
    trace = getString(getColumnIndexOrThrow(DbSchema.COL_TRACE))?.let { JSONObject(it) }.readTrace(),
    completed = getInt(getColumnIndexOrThrow(DbSchema.COL_COMPLETED)) != 0,
)

/** [TaskItem] → tasks 表行（不含 id）。 */
internal fun TaskItem.toContentValues(): ContentValues = ContentValues().apply {
    put(DbSchema.COL_TITLE, title)
    put(DbSchema.COL_NOTE, note)
    put(DbSchema.COL_ESTIMATED_POMODOROS, estimatedPomodoros)
    put(DbSchema.COL_COMPLETED_POMODOROS, completedPomodoros)
    put(DbSchema.COL_IS_DONE, if (isDone) 1 else 0)
    put(DbSchema.COL_CREATED_AT, createdAt)
    if (completedAt == null) {
        putNull(DbSchema.COL_COMPLETED_AT)
    } else {
        put(DbSchema.COL_COMPLETED_AT, completedAt)
    }
}

/**
 * [FocusSession] → sessions 表行（不含 id）。
 *
 * @param resolvedTaskId 已经过存在性校验的任务 id；关联任务已不存在时传 null，
 *   避免打开外键约束后触发约束失败。
 */
internal fun FocusSession.toContentValues(resolvedTaskId: Long?): ContentValues = ContentValues().apply {
    if (resolvedTaskId == null) {
        putNull(DbSchema.COL_TASK_ID)
    } else {
        put(DbSchema.COL_TASK_ID, resolvedTaskId)
    }
    put(DbSchema.COL_TASK_TITLE, taskTitle.orEmpty())
    put(DbSchema.COL_TOKEN, trace.token)
    put(DbSchema.COL_TRACE, trace.toJson().toString())
    put(DbSchema.COL_PHASE, phase.name)
    put(DbSchema.COL_STARTED_AT, startedAt)
    put(DbSchema.COL_ENDED_AT, endedAt)
    put(DbSchema.COL_DURATION_MS, durationMs)
    put(DbSchema.COL_PLANNED_MS, plannedMs)
    put(DbSchema.COL_COMPLETED, if (completed) 1 else 0)
}

/** 阶段持久化解析：未知字符串（历史脏数据）回退 FOCUS，保证统计页不崩溃。 */
internal fun parsePhase(raw: String?): Phase =
    Phase.entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: Phase.FOCUS

/** 判断任务是否存在，用于写入会话前校验外键。 */
internal fun SQLiteDatabase.taskExists(taskId: Long): Boolean =
    rawQuery(
        "SELECT 1 FROM ${DbSchema.TABLE_TASKS} WHERE ${DbSchema.COL_ID} = ? LIMIT 1",
        arrayOf(taskId.toString()),
    ).use { cursor -> cursor.moveToFirst() }
