package com.focus.tomato.data

import android.database.sqlite.SQLiteConstraintException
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
class SessionRepositoryImpl(private val database: FocusDatabase) : SessionRepository {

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

    override suspend fun insert(session: FocusSession): Long = withContext(Dispatchers.IO) {
        val db = database.writableDatabase
        val id = insertSession(db, session)
        publish(db)
        id
    }

    /**
     * 仅更新手动补记的专注记录。
     *
     * WHERE 里带上 `planned_ms <= 0 AND phase = 'FOCUS'`，即使上层误传了自动计时产生的
     * 会话 id，也不会改动自动记录（返回 false）。任务已被删除时安全降级为无关联任务，
     * 与插入路径同样兜底外键约束。更新后立即刷新最近记录与统计快照。
     */
    override suspend fun updateManual(session: FocusSession): Boolean = withContext(Dispatchers.IO) {
        if (!session.isManual || session.id <= 0L) return@withContext false
        val db = database.writableDatabase
        val where = "${DbSchema.COL_ID} = ? AND ${DbSchema.COL_PLANNED_MS} <= 0 AND ${DbSchema.COL_PHASE} = ?"
        val args = arrayOf(session.id.toString(), Phase.FOCUS.name)
        val resolvedTaskId = session.taskId?.takeIf { db.taskExists(it) }
        val rows = try {
            db.update(DbSchema.TABLE_SESSIONS, session.toContentValues(resolvedTaskId), where, args)
        } catch (_: SQLiteConstraintException) {
            db.update(DbSchema.TABLE_SESSIONS, session.toContentValues(null), where, args)
        }
        if (rows > 0) publish(db)
        rows > 0
    }

    /**
     * 仅删除手动补记的专注记录（同样用 `planned_ms <= 0 AND phase = 'FOCUS'` 守卫）。
     * 自动计时产生的会话不受影响；删除成功后立即刷新最近记录与统计快照。
     */
    override suspend fun deleteManual(id: Long): Boolean = withContext(Dispatchers.IO) {
        if (id <= 0L) return@withContext false
        val db = database.writableDatabase
        val rows = db.delete(
            DbSchema.TABLE_SESSIONS,
            "${DbSchema.COL_ID} = ? AND ${DbSchema.COL_PLANNED_MS} <= 0 AND ${DbSchema.COL_PHASE} = ?",
            arrayOf(id.toString(), Phase.FOCUS.name),
        )
        if (rows > 0) publish(db)
        rows > 0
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

    /**
     * 写入一条会话。
     *
     * 外键已开启：若关联任务在插入前被删除，先做存在性校验把它降级为"无关联任务"；
     * 极端的竞态（校验后、插入前被删）再兜底重试一次，保证记录统计这个动作永不崩溃。
     */
    private fun insertSession(db: SQLiteDatabase, session: FocusSession): Long {
        val resolvedTaskId = session.taskId?.takeIf { db.taskExists(it) }
        return try {
            db.insertOrThrow(DbSchema.TABLE_SESSIONS, null, session.toContentValues(resolvedTaskId))
        } catch (_: SQLiteConstraintException) {
            db.insertOrThrow(DbSchema.TABLE_SESSIONS, null, session.toContentValues(null))
        }
    }

    /** 记录变化后刷新两个快照；单独失败只记日志，避免统计页因脏数据整体崩溃。 */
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

    /** 一次性取出全历史 completed FOCUS 会话，交给 [StatsCalculator] 聚合。 */
    private fun queryCompletedFocusSessions(db: SQLiteDatabase): List<FocusSession> = db.rawQuery(
        "SELECT ${DbSchema.SESSION_COLUMNS} FROM ${DbSchema.TABLE_SESSIONS} " +
            "WHERE ${DbSchema.COL_PHASE} = ? AND ${DbSchema.COL_COMPLETED} = 1",
        arrayOf(Phase.FOCUS.name),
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
        return StatsCalculator.compute(
            now = now,
            zone = zone,
            sessions = queryCompletedFocusSessions(db),
            completedTasksToday = countCompletedTasksToday(db, window),
        )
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
