package com.focus.tomato.data.db

/**
 * 数据库结构的单一事实来源：表名、列名、建表语句与排序契约集中在此，
 * 供 [FocusDatabase] 与各仓库共享，避免字符串在多处漂移。
 *
 * 设计约定：
 * - 所有时间列都是 Unix 毫秒（epoch millis），与 domain 层模型保持一致；
 * - SQLite 没有布尔类型，`is_done` / `completed` 用 INTEGER 0/1 存储；
 * - `sessions.task_id` 是外键，指向 `tasks.id`，任务被删除时置 NULL
 *   （会话里已有 `task_title` 快照），这样删任务不会连带丢失历史统计。
 */
internal object DbSchema {

    const val TABLE_TASKS = "tasks"
    const val TABLE_SESSIONS = "sessions"

    // ---- 公共列 ----
    const val COL_ID = "id"

    // ---- tasks 列 ----
    const val COL_TITLE = "title"
    const val COL_NOTE = "note"
    const val COL_ESTIMATED_POMODOROS = "estimated_pomodoros"
    const val COL_COMPLETED_POMODOROS = "completed_pomodoros"
    const val COL_IS_DONE = "is_done"
    const val COL_CREATED_AT = "created_at"
    const val COL_COMPLETED_AT = "completed_at"

    // ---- sessions 列 ----
    const val COL_TASK_ID = "task_id"
    const val COL_TASK_TITLE = "task_title"
    const val COL_PHASE = "phase"
    const val COL_STARTED_AT = "started_at"
    const val COL_ENDED_AT = "ended_at"
    const val COL_DURATION_MS = "duration_ms"
    const val COL_PLANNED_MS = "planned_ms"
    const val COL_TOKEN = "session_token"
    const val COL_TRACE = "session_trace"
    const val COL_COMPLETED = "completed"

    /** 查询/映射统一使用的列顺序，Cursor 映射与 SQL 投影都引用它。 */
    val TASK_COLUMNS: String = "$COL_ID, $COL_TITLE, $COL_NOTE, $COL_ESTIMATED_POMODOROS, " +
        "$COL_COMPLETED_POMODOROS, $COL_IS_DONE, $COL_CREATED_AT, $COL_COMPLETED_AT"

    val SESSION_COLUMNS: String = "$COL_ID, $COL_TASK_ID, $COL_TASK_TITLE, $COL_PHASE, $COL_STARTED_AT, " +
        "$COL_ENDED_AT, $COL_DURATION_MS, $COL_PLANNED_MS, $COL_COMPLETED, $COL_TOKEN, $COL_TRACE"

    /**
     * 任务列表排序契约：未完成在前（createdAt 倒序），已完成在后（completedAt 倒序）。
     * 对历史脏数据（is_done = 1 但 completed_at 为 NULL）用 created_at 兜底，避免排序抖动；
     * 末尾再按 id 倒序，保证同一毫秒创建的记录顺序稳定。
     */
    val TASK_ORDER_BY: String = "$COL_IS_DONE ASC, " +
        "CASE WHEN $COL_IS_DONE = 0 THEN $COL_CREATED_AT " +
        "ELSE COALESCE($COL_COMPLETED_AT, $COL_CREATED_AT) END DESC, " +
        "$COL_ID DESC"

    /** 会话按开始时间倒序，id 兜底保证顺序稳定。 */
    val SESSION_ORDER_BY: String = "$COL_STARTED_AT DESC, $COL_ID DESC"

    val CREATE_STATEMENTS: List<String> = listOf(
        """
        CREATE TABLE IF NOT EXISTS $TABLE_TASKS (
            $COL_ID INTEGER PRIMARY KEY AUTOINCREMENT,
            $COL_TITLE TEXT NOT NULL,
            $COL_NOTE TEXT NOT NULL,
            $COL_ESTIMATED_POMODOROS INTEGER NOT NULL,
            $COL_COMPLETED_POMODOROS INTEGER NOT NULL,
            $COL_IS_DONE INTEGER NOT NULL,
            $COL_CREATED_AT INTEGER NOT NULL,
            $COL_COMPLETED_AT INTEGER
        )
        """.trimIndent(),
        """
        CREATE TABLE IF NOT EXISTS $TABLE_SESSIONS (
            $COL_ID INTEGER PRIMARY KEY AUTOINCREMENT,
            $COL_TASK_ID INTEGER,
            $COL_TASK_TITLE TEXT NOT NULL,
            $COL_PHASE TEXT NOT NULL,
            $COL_STARTED_AT INTEGER NOT NULL,
            $COL_ENDED_AT INTEGER NOT NULL,
            $COL_DURATION_MS INTEGER NOT NULL,
            $COL_PLANNED_MS INTEGER NOT NULL,
            $COL_COMPLETED INTEGER NOT NULL,
            $COL_TOKEN TEXT,
            $COL_TRACE TEXT,
            FOREIGN KEY ($COL_TASK_ID) REFERENCES $TABLE_TASKS($COL_ID) ON DELETE SET NULL
        )
        """.trimIndent(),
    )

    val CREATE_INDEX_STATEMENTS: List<String> = listOf(
        "CREATE UNIQUE INDEX IF NOT EXISTS idx_session_token ON $TABLE_SESSIONS($COL_TOKEN)",
        "CREATE INDEX IF NOT EXISTS idx_sessions_started_at ON $TABLE_SESSIONS($COL_STARTED_AT)",
        "CREATE INDEX IF NOT EXISTS idx_sessions_phase ON $TABLE_SESSIONS($COL_PHASE)",
        "CREATE INDEX IF NOT EXISTS idx_tasks_is_done ON $TABLE_TASKS($COL_IS_DONE)",
    )

}
