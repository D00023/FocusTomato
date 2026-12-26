package com.focus.tomato.data

import android.database.sqlite.SQLiteDatabase
import android.util.Log
import com.focus.tomato.data.db.DbSchema
import com.focus.tomato.data.db.FocusDatabase
import com.focus.tomato.data.db.taskExists
import com.focus.tomato.data.db.toContentValues
import com.focus.tomato.data.db.toFocusSession
import com.focus.tomato.domain.model.FocusSession
import com.focus.tomato.domain.model.Phase
import com.focus.tomato.domain.model.StatsSummary
import com.focus.tomato.domain.repository.SessionRepository
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * SQLite 计时记录 + 统计仓库。
 *
 * 线程模型：所有数据库读写都在 [Dispatchers.IO]；插入/清空后同步刷新
 * [recentSessions] 与 [stats] 两个快照，保证写入返回时消费端能读到最新值。
 * 统计只在记录变化时重算，其余时间保持当前值（[MutableStateFlow] 语义）。
 *
 * 统计口径由纯函数 [StatsCalculator] 定义；这里额外负责从 tasks 表统计
 * "今天完成的任务数"（按本地自然日过滤 completed_at），并与会话数据一起交给计算器。
 */
class SessionRepositoryImpl(
    private val database: FocusDatabase,
    private val tasks: TaskRepositoryImpl,
) : SessionRepository {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val recent = MutableStateFlow<List<FocusSession>>(emptyList())
    private val summary = MutableStateFlow(StatsSummary())

    override val recentSessions: Flow<List<FocusSession>> = recent.onStart { refreshRecentQuietly() }

    override val stats: Flow<StatsSummary> = summary.onStart { refreshStatsQuietly() }

    init {
        // 冷启动预加载：统计页/计时器首次订阅前就拿到真实快照。
        scope.launch {
            refreshRecentQuietly()
            refreshStatsQuietly()
        }
    }

    /**
     * 外部整体替换数据库后（如导入备份）同时刷新「最近记录」与「统计」两个快照。
     * 正常业务写入无需调用：insert/clearAll 内部已经 publish。
     */
    suspend fun reloadAll() {
        refreshRecentQuietly()
        refreshStatsQuietly()
    }

    private suspend fun <T> write(block: (SQLiteDatabase) -> T): T = withContext(Dispatchers.IO) {
        val db = database.writableDatabase
        db.beginTransaction()
        val result = try {
            block(db).also { db.setTransactionSuccessful() }
        } finally {
            db.endTransaction()
        }
        publish(db)
        tasks.reload()
        result
    }

    override suspend fun insert(session: FocusSession): Long = write { db ->
        // 相同 token 表示同一番茄的重试或超时追加。只允许延长，禁止重复增加任务进度。
        val token = session.trace.token
        if (token != null) {
            val existing = db.rawQuery(
                "SELECT id, duration_ms FROM sessions WHERE session_token = ?", arrayOf(token),
            ).use { if (it.moveToFirst()) it.getLong(0) to it.getLong(1) else null }
            if (existing != null) {
                if (session.durationMs > existing.second) {
                    val values = session.toContentValues(null).apply {
                        remove(DbSchema.COL_TASK_ID)
                        remove(DbSchema.COL_TASK_TITLE)
                    }
                    db.update(DbSchema.TABLE_SESSIONS, values, "session_token = ?", arrayOf(token))
                }
                return@write existing.first
            }
        }
        val taskId = session.taskId?.takeIf { db.taskExists(it) }
        val id = db.insertOrThrow(DbSchema.TABLE_SESSIONS, null, session.toContentValues(taskId))
        if (session.completed && session.phase == Phase.FOCUS) tasks.changeProgress(db, taskId, 1)
        id
    }

    override suspend fun updateManual(session: FocusSession): Boolean {
        if (!session.isManual || !session.completed) return false
        return changeManual(session.id, session)
    }

    override suspend fun deleteManual(id: Long): Boolean = changeManual(id, null)

    private suspend fun changeManual(id: Long, replacement: FocusSession?): Boolean = write { db ->
        val args = arrayOf(id.toString())
        val where = "id = ? AND planned_ms <= 0 AND phase = 'FOCUS' AND completed = 1"
        val oldTask = db.rawQuery("SELECT task_id FROM sessions WHERE $where", args).use {
            if (!it.moveToFirst()) return@write false
            if (it.isNull(0)) null else it.getLong(0)
        }
        val newTask = replacement?.taskId?.takeIf { db.taskExists(it) }
        if (replacement == null) {
            db.delete(DbSchema.TABLE_SESSIONS, where, args)
        } else {
            db.update(DbSchema.TABLE_SESSIONS, replacement.toContentValues(newTask), where, args)
        }
        if (oldTask != newTask) {
            tasks.changeProgress(db, oldTask, -1)
            tasks.changeProgress(db, newTask, 1)
        }
        true
    }

    override suspend fun todayPomodoroCount(): Int = withContext(Dispatchers.IO) {
        val zone = ZoneId.systemDefault()
        val window = StatsCalculator.dayWindow(System.currentTimeMillis(), zone)
        database.readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM ${DbSchema.TABLE_SESSIONS} " +
                "WHERE ${DbSchema.COL_PHASE} = ? AND ${DbSchema.COL_COMPLETED} = 1 " +
                "AND ${DbSchema.COL_STARTED_AT} >= ? AND ${DbSchema.COL_STARTED_AT} < ?",
            arrayOf(Phase.FOCUS.name, window.startInclusive.toString(), window.endExclusive.toString()),
        ).use { cursor ->
            if (cursor.moveToFirst()) cursor.getInt(0) else 0
        }
    }

    override suspend fun sessionsBetween(
        startInclusive: Long,
        endExclusive: Long,
    ): List<FocusSession> = withContext(Dispatchers.IO) {
        database.readableDatabase.rawQuery(
            "SELECT ${DbSchema.SESSION_COLUMNS} FROM ${DbSchema.TABLE_SESSIONS} " +
                "WHERE ${DbSchema.COL_STARTED_AT} >= ? AND ${DbSchema.COL_STARTED_AT} < ? " +
                "ORDER BY ${DbSchema.COL_STARTED_AT} ASC",
            arrayOf(startInclusive.toString(), endExclusive.toString()),
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(cursor.toFocusSession())
            }
        }
    }

    override suspend fun clearAll() {
        withContext(Dispatchers.IO) {
            val db = database.writableDatabase
            db.delete(DbSchema.TABLE_SESSIONS, null, null)
            publish(db)
        }
    }

    /** 记录变化后刷新两个快照；单独失败只记日志，避免统计页因脏数据整体崩溃。 */
    @Synchronized
    private fun publish(db: SQLiteDatabase) {
        runCatching {
            recent.value = queryRecent(db)
        }.onFailure { Log.e(TAG, "刷新最近记录失败", it) }
        runCatching {
            summary.value = computeStats(db, System.currentTimeMillis(), ZoneId.systemDefault())
        }.onFailure { Log.e(TAG, "刷新统计失败", it) }
    }

    private fun queryRecent(db: SQLiteDatabase): List<FocusSession> = db.rawQuery(
        "SELECT ${DbSchema.SESSION_COLUMNS} FROM ${DbSchema.TABLE_SESSIONS} " +
            "ORDER BY ${DbSchema.SESSION_ORDER_BY} LIMIT $RECENT_LIMIT",
        null,
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) add(cursor.toFocusSession())
        }
    }

    /** 今天完成的任务数：按 completed_at 落在本地自然日区间内统计。 */
    private fun countCompletedTasksToday(db: SQLiteDatabase, window: DayWindow): Int =
        db.rawQuery(
            "SELECT COUNT(*) FROM ${DbSchema.TABLE_TASKS} " +
                "WHERE ${DbSchema.COL_IS_DONE} = 1 AND ${DbSchema.COL_COMPLETED_AT} IS NOT NULL " +
                "AND ${DbSchema.COL_COMPLETED_AT} >= ? AND ${DbSchema.COL_COMPLETED_AT} < ?",
            arrayOf(window.startInclusive.toString(), window.endExclusive.toString()),
        ).use { cursor ->
            if (cursor.moveToFirst()) cursor.getInt(0) else 0
        }

    private fun computeStats(db: SQLiteDatabase, now: Long, zone: ZoneId): StatsSummary {
        val window = StatsCalculator.dayWindow(now, zone)
        return StatsCalculator.aggregate(now, zone, countCompletedTasksToday(db, window)) { add ->
            db.rawQuery(
                "SELECT started_at, duration_ms FROM sessions WHERE phase = 'FOCUS' AND completed = 1",
                null,
            ).use { cursor ->
                while (cursor.moveToNext()) add(cursor.getLong(0), cursor.getLong(1))
            }
        }
    }

    private suspend fun refreshRecentQuietly() {
        withContext(Dispatchers.IO) {
            runCatching {
                recent.value = queryRecent(database.readableDatabase)
            }.onFailure { Log.e(TAG, "预加载最近记录失败", it) }
        }
    }

    private suspend fun refreshStatsQuietly() {
        withContext(Dispatchers.IO) {
            runCatching {
                summary.value = computeStats(
                    db = database.readableDatabase,
                    now = System.currentTimeMillis(),
                    zone = ZoneId.systemDefault(),
                )
            }.onFailure { Log.e(TAG, "预加载统计失败", it) }
        }
    }

    private companion object {
        const val TAG = "SessionRepository"

        /** recentSessions 契约：最近 100 条。 */
        const val RECENT_LIMIT = 100
    }
}
