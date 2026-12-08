package com.focus.tomato.data

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.util.Log
import com.focus.tomato.data.db.DbSchema
import com.focus.tomato.data.db.FocusDatabase
import com.focus.tomato.data.db.taskExists
import com.focus.tomato.data.db.toContentValues
import com.focus.tomato.data.db.toTaskItem
import com.focus.tomato.domain.model.TaskItem
import com.focus.tomato.domain.repository.TaskRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * SQLite 任务仓库。
 *
 * 线程模型：所有数据库读写都在 [Dispatchers.IO] 上执行，**绝不在主线程查库**；
 * 写入完成后同步刷新 [MutableStateFlow] 快照，保证 `add/update/...` 返回时 [tasks] 已反映本次写入。
 * 冷启动用 [scope] 预加载一次，订阅端再通过 [onStart] 兜底刷新，避免首帧空列表闪烁。
 *
 * 排序由 SQL 直接完成，契约见 [DbSchema.TASK_ORDER_BY]：未完成在前（createdAt 倒序），
 * 已完成在后（completedAt 倒序）。
 */
class TaskRepositoryImpl(private val database: FocusDatabase) : TaskRepository {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val state = MutableStateFlow<List<TaskItem>>(emptyList())

    override val tasks: Flow<List<TaskItem>> = state.onStart { refreshQuietly() }

    init {
        // 冷启动预加载：让进程启动后即使还没有订阅者也持有真实快照。
        scope.launch { refreshQuietly() }
    }

    /**
     * 外部整体替换数据库后（如导入备份）刷新内存快照，让界面立即读到新数据。
     * 正常业务写入无需调用：add/update/delete 内部已经 publish。
     */
    suspend fun reload() {
        refreshQuietly()
    }

    override suspend fun add(title: String, estimatedPomodoros: Int, note: String): Long =
        withContext(Dispatchers.IO) {
            val db = database.writableDatabase
            val item = TaskItem(
                title = title,
                note = note,
                // 预计番茄数为负数没有业务含义，落库前兜底为 0（UI 正常不会传负值）。
                estimatedPomodoros = estimatedPomodoros.coerceAtLeast(0),
                createdAt = System.currentTimeMillis(),
            )
            val id = db.insertOrThrow(DbSchema.TABLE_TASKS, null, item.toContentValues())
            publish(db)
            id
        }

    override suspend fun update(task: TaskItem) {
        withContext(Dispatchers.IO) {
            val db = database.writableDatabase
            db.update(
                DbSchema.TABLE_TASKS,
                task.toContentValues(),
                "${DbSchema.COL_ID} = ?",
                arrayOf(task.id.toString()),
            )
            publish(db)
        }
    }

    override suspend fun delete(id: Long) {
        withContext(Dispatchers.IO) {
            val db = database.writableDatabase
            // 外键 ON DELETE SET NULL 会把历史会话的 task_id 置空，统计与记录不丢失。
            db.delete(DbSchema.TABLE_TASKS, "${DbSchema.COL_ID} = ?", arrayOf(id.toString()))
            publish(db)
        }
    }

    override suspend fun setDone(id: Long, done: Boolean) {
        withContext(Dispatchers.IO) {
            val db = database.writableDatabase
            val values = ContentValues().apply {
                put(DbSchema.COL_IS_DONE, if (done) 1 else 0)
                if (done) {
                    put(DbSchema.COL_COMPLETED_AT, System.currentTimeMillis())
                } else {
                    // 重新打开任务时清空完成时间，避免"已完成时间"残留影响排序与统计。
                    putNull(DbSchema.COL_COMPLETED_AT)
                }
            }
            db.update(
                DbSchema.TABLE_TASKS,
                values,
                "${DbSchema.COL_ID} = ?",
                arrayOf(id.toString()),
            )
            publish(db)
        }
    }

    override suspend fun incrementCompletedPomodoros(id: Long, delta: Int) {
        withContext(Dispatchers.IO) {
            val db = database.writableDatabase
            // MAX(0, ...) 防御：已完成番茄数不允许被减成负数。
            db.execSQL(
                "UPDATE ${DbSchema.TABLE_TASKS} " +
                    "SET ${DbSchema.COL_COMPLETED_POMODOROS} = " +
                    "MAX(0, ${DbSchema.COL_COMPLETED_POMODOROS} + ?) " +
                    "WHERE ${DbSchema.COL_ID} = ?",
                arrayOf<Any>(delta, id),
            )
            publish(db)
        }
    }

    override suspend fun get(id: Long): TaskItem? = withContext(Dispatchers.IO) {
        database.readableDatabase.rawQuery(
            "SELECT ${DbSchema.TASK_COLUMNS} FROM ${DbSchema.TABLE_TASKS} " +
                "WHERE ${DbSchema.COL_ID} = ? LIMIT 1",
            arrayOf(id.toString()),
        ).use { cursor ->
            if (cursor.moveToFirst()) cursor.toTaskItem() else null
        }
    }

    /** IO 线程内查询整表并发布快照；查询失败只记录日志，不影响已经完成的写入。 */
    private fun publish(db: SQLiteDatabase) {
        runCatching {
            state.value = db.rawQuery(
                "SELECT ${DbSchema.TASK_COLUMNS} FROM ${DbSchema.TABLE_TASKS} " +
                    "ORDER BY ${DbSchema.TASK_ORDER_BY}",
                null,
            ).use { cursor ->
                buildList {
                    while (cursor.moveToNext()) add(cursor.toTaskItem())
                }
            }
        }.onFailure { Log.e(TAG, "刷新任务列表失败", it) }
    }

    private suspend fun refreshQuietly() {
        withContext(Dispatchers.IO) {
            runCatching {
                state.value = database.readableDatabase.rawQuery(
                    "SELECT ${DbSchema.TASK_COLUMNS} FROM ${DbSchema.TABLE_TASKS} " +
                        "ORDER BY ${DbSchema.TASK_ORDER_BY}",
                    null,
                ).use { cursor ->
                    buildList {
                        while (cursor.moveToNext()) add(cursor.toTaskItem())
                    }
                }
            }.onFailure { Log.e(TAG, "预加载任务列表失败", it) }
        }
    }

    private companion object {
        const val TAG = "TaskRepository"
    }
}