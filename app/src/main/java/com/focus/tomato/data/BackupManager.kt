package com.focus.tomato.data

import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.sqlite.SQLiteDatabase
import android.os.Build
import com.focus.tomato.data.db.DbSchema
import com.focus.tomato.data.db.FocusDatabase
import com.focus.tomato.data.db.toContentValues
import com.focus.tomato.data.db.toFocusSession
import com.focus.tomato.data.db.toTaskItem
import com.focus.tomato.domain.model.AppSettings
import com.focus.tomato.domain.model.DailyGoalMode
import com.focus.tomato.domain.model.FocusSession
import com.focus.tomato.domain.model.Phase
import com.focus.tomato.domain.model.TaskItem
import com.focus.tomato.domain.model.ThemeMode
import com.focus.tomato.domain.repository.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * 数据备份/恢复：把「设置 + 任务 + 全部专注记录」导出为一个 JSON 文件，或从该文件恢复。
 *
 * 背景：备份用于换设备、卸载重装、以及「升级后发现异常想回退旧版本」的场景。
 * Android 上安装低版本必须先卸载（versionCode 回退），卸载会清空应用数据，
 * 因此升级前先导出一份备份，回退安装后再导入，即可找回任务与历史记录。
 *
 * 设计要点：
 * - **纯本地文件**：导出/导入都通过系统文件选择器（SAF）完成，应用不需要存储/网络权限；
 * - **保留原始主键**：导入时按导出文件里的 id 原样写入，保证任务与历史会话的关联不变，
 *   统计结果与导出前完全一致；
 * - **事务写入**：清空旧数据与写入新数据在同一个 SQLite 事务里，失败不会留下半套数据；
 * - **容错**：设置字段逐个缺失回退默认值并统一过 [SettingsClamp]；单条任务/记录缺字段或
 *   时间非法时中止导入，避免无效备份覆盖完整历史。
 */
class BackupManager(
    context: Context,
    private val database: FocusDatabase,
    private val settingsRepository: SettingsRepository,
    private val taskRepository: TaskRepositoryImpl,
    private val sessionRepository: SessionRepositoryImpl,
) {

    private val appContext: Context = context.applicationContext

    /** 导出结果：调用方负责把字符串写进用户选定的文件。 */
    suspend fun exportJson(): String = withContext(Dispatchers.IO) {
        val settings = settingsRepository.current()
        val db = database.readableDatabase
        val tasks = queryAllTasks(db)
        val sessions = queryAllSessions(db)

        JSONObject().apply {
            put(FIELD_APP, APP_ID)
            put(FIELD_SCHEMA_VERSION, SCHEMA_VERSION)
            put(FIELD_APP_VERSION, appVersionName())
            put(FIELD_EXPORTED_AT, System.currentTimeMillis())
            put(FIELD_SETTINGS, settings.toJson())
            put(FIELD_TASKS, JSONArray().also { array -> tasks.forEach { array.put(it.toJson()) } })
            put(FIELD_SESSIONS, JSONArray().also { array -> sessions.forEach { array.put(it.toJson()) } })
        }.toString(2)
    }

    /**
     * 导入备份：先校验文件身份与格式版本，再在事务内整体替换本机数据，最后写入设置并刷新仓库快照。
     *
     * @throws BackupException 文件不是本应用备份、schema 版本不支持或 JSON 无法解析时抛出。
     */
    suspend fun importJson(raw: String): ImportSummary = withContext(Dispatchers.IO) {
        val root = try {
            JSONObject(raw)
        } catch (error: JSONException) {
            throw BackupException("备份文件不是有效的 JSON", error)
        }

        val app = root.optString(FIELD_APP)
        if (app != APP_ID) {
            throw BackupException("不是「番茄专注」的备份文件")
        }
        val schemaVersion = root.optInt(FIELD_SCHEMA_VERSION, -1)
        if (schemaVersion != SCHEMA_VERSION) {
            throw BackupException("备份文件格式版本不支持（$schemaVersion），请使用同版本或更新版本的 App 导入")
        }

        if (root.optJSONArray(FIELD_TASKS) == null || root.optJSONArray(FIELD_SESSIONS) == null) {
            throw BackupException("备份缺少任务或专注记录，已取消导入")
        }
        val settings = parseSettings(root.optJSONObject(FIELD_SETTINGS))
        val tasks = parseTasks(root.optJSONArray(FIELD_TASKS))
        val sessions = parseSessions(root.optJSONArray(FIELD_SESSIONS))
        val skipped = (tasks.skipped + sessions.skipped)

        if (skipped > 0) throw BackupException("备份中有 $skipped 条无效数据，已取消导入")
        val db = database.writableDatabase
        db.beginTransaction()
        try {
            db.delete(DbSchema.TABLE_SESSIONS, null, null)
            db.delete(DbSchema.TABLE_TASKS, null, null)
            val taskIds = insertTasks(db, tasks.items)
            insertSessions(db, sessions.items, taskIds)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }

        // 数据库已整体替换成功后才写设置，避免设置生效而数据写入失败。
        settingsRepository.save(settings)
        // 直接写库绕过了仓库层，这里手动刷新两个仓库的内存快照，界面立即能读到导入结果。
        taskRepository.reload()
        sessionRepository.reloadAll()

        ImportSummary(tasks = tasks.items.size, sessions = sessions.items.size, skipped = skipped)
    }

    // ---- 读取整表（导入导出都要求全量，不能用 recentSessions 的 100 条上限） ----

    private fun queryAllTasks(db: SQLiteDatabase): List<TaskItem> = db.rawQuery(
        "SELECT ${DbSchema.TASK_COLUMNS} FROM ${DbSchema.TABLE_TASKS} ORDER BY ${DbSchema.COL_ID} ASC",
        null,
    ).use { cursor ->
        buildList { while (cursor.moveToNext()) add(cursor.toTaskItem()) }
    }

    private fun queryAllSessions(db: SQLiteDatabase): List<FocusSession> = db.rawQuery(
        "SELECT ${DbSchema.SESSION_COLUMNS} FROM ${DbSchema.TABLE_SESSIONS} " +
            "ORDER BY ${DbSchema.COL_ID} ASC",
        null,
    ).use { cursor ->
        buildList { while (cursor.moveToNext()) add(cursor.toFocusSession()) }
    }

    // ---- 写入：显式指定 id，保证会话与任务关联、统计口径与导出前一致 ----

    private fun insertTasks(db: SQLiteDatabase, tasks: List<TaskItem>): Set<Long> {
        val ids = mutableSetOf<Long>()
        tasks.forEach { task ->
            val values: ContentValues = task.toContentValues()
            values.put(DbSchema.COL_ID, task.id)
            db.insertOrThrow(DbSchema.TABLE_TASKS, null, values)
            ids += task.id
        }
        return ids
    }

    private fun insertSessions(db: SQLiteDatabase, sessions: List<FocusSession>, taskIds: Set<Long>) {
        sessions.forEach { session ->
            // 关联任务若不在备份里（或写入失败），降级为「无关联任务」，保留历史记录。
            val resolvedTaskId = session.taskId?.takeIf { it in taskIds }
            val values = session.toContentValues(resolvedTaskId)
            values.put(DbSchema.COL_ID, session.id)
            db.insertOrThrow(DbSchema.TABLE_SESSIONS, null, values)
        }
    }

    // ---- JSON 解析（逐字段容错，缺省回退默认值） ----

    private fun parseSettings(json: JSONObject?): AppSettings {
        val defaults = AppSettings.DEFAULTS
        if (json == null) return defaults
        val settings = AppSettings(
            focusMinutes = json.optInt(KEY_FOCUS_MINUTES, defaults.focusMinutes),
            shortBreakMinutes = json.optInt(KEY_SHORT_BREAK_MINUTES, defaults.shortBreakMinutes),
            longBreakMinutes = json.optInt(KEY_LONG_BREAK_MINUTES, defaults.longBreakMinutes),
            cyclesBeforeLongBreak = json.optInt(
                KEY_CYCLES_BEFORE_LONG_BREAK,
                defaults.cyclesBeforeLongBreak,
            ),
            autoStartBreaks = json.optBoolean(KEY_AUTO_START_BREAKS, defaults.autoStartBreaks),
            autoStartFocus = json.optBoolean(KEY_AUTO_START_FOCUS, defaults.autoStartFocus),
            soundEnabled = json.optBoolean(KEY_SOUND_ENABLED, defaults.soundEnabled),
            soundId = json.optStringOrNull(KEY_SOUND_ID) ?: defaults.soundId,
            vibrationEnabled = json.optBoolean(KEY_VIBRATION_ENABLED, defaults.vibrationEnabled),
            keepScreenOn = json.optBoolean(KEY_KEEP_SCREEN_ON, defaults.keepScreenOn),
            dailyGoalPomodoros = json.optInt(KEY_DAILY_GOAL_POMODOROS, defaults.dailyGoalPomodoros),
            goalMode = parseGoalMode(json.optStringOrNull(KEY_GOAL_MODE)),
            dailyGoalMinutes = json.optInt(KEY_DAILY_GOAL_MINUTES, defaults.dailyGoalMinutes),
            themeMode = parseThemeMode(json.optStringOrNull(KEY_THEME_MODE)),
            dynamicColor = json.optBoolean(KEY_DYNAMIC_COLOR, defaults.dynamicColor),
            continuousFocus = json.optBoolean("continuousFocus", defaults.continuousFocus),
            milestoneAlert = json.optBoolean("milestoneAlert", defaults.milestoneAlert),
            proportionalBreak = json.optBoolean("proportionalBreak", defaults.proportionalBreak),
            breakLimitMinutes = json.optInt("breakLimitMinutes", defaults.breakLimitMinutes),
            breakWarningSeconds = json.optInt("breakWarningSeconds", defaults.breakWarningSeconds),
            floatingOrbEnabled = json.optBoolean(KEY_FLOATING_ORB_ENABLED, defaults.floatingOrbEnabled),
        )
        return SettingsClamp.apply(settings)
    }

    private fun parseTasks(json: JSONArray?): ParsedItems<TaskItem> {
        if (json == null) return ParsedItems(emptyList(), 0)
        val items = mutableListOf<TaskItem>()
        var skipped = 0
        for (index in 0 until json.length()) {
            val obj = json.optJSONObject(index)
            val title = obj?.optStringOrNull(KEY_TITLE)?.trim().orEmpty()
            if (obj == null || title.isEmpty()) {
                skipped++
                continue
            }
            val createdAt = obj.optLong(KEY_CREATED_AT, 0L)
            val id = obj.optLong(KEY_ID, -1L)
            if (id <= 0L) {
                skipped++
                continue
            }
            items += TaskItem(
                id = id,
                title = title,
                note = obj.optStringOrNull(KEY_NOTE) ?: "",
                estimatedPomodoros = obj.optInt(KEY_ESTIMATED_POMODOROS, 1),
                completedPomodoros = obj.optInt(KEY_COMPLETED_POMODOROS, 0),
                isDone = obj.optBoolean(KEY_IS_DONE, false),
                createdAt = if (createdAt > 0L) createdAt else System.currentTimeMillis(),
                completedAt = obj.optLongOrNull(KEY_COMPLETED_AT),
            )
        }
        return ParsedItems(items, skipped)
    }

    private fun parseSessions(json: JSONArray?): ParsedItems<FocusSession> {
        if (json == null) return ParsedItems(emptyList(), 0)
        val items = mutableListOf<FocusSession>()
        var skipped = 0
        for (index in 0 until json.length()) {
            val obj = json.optJSONObject(index)
            val id = obj?.optLong(KEY_ID, -1L) ?: -1L
            val startedAt = obj?.optLong(KEY_STARTED_AT, 0L) ?: 0L
            val endedAt = obj?.optLong(KEY_ENDED_AT, 0L) ?: 0L
            if (obj == null || id <= 0L || startedAt <= 0L || endedAt < startedAt) {
                skipped++
                continue
            }
            val rawPhase = obj.optStringOrNull(KEY_PHASE).orEmpty()
            items += FocusSession(
                id = id,
                taskId = obj.optLongOrNull(KEY_TASK_ID),
                taskTitle = obj.optStringOrNull(KEY_TASK_TITLE),
                phase = Phase.entries.firstOrNull { it.name == rawPhase } ?: Phase.FOCUS,
                startedAt = startedAt,
                endedAt = endedAt,
                durationMs = obj.optLong(KEY_DURATION_MS, endedAt - startedAt).coerceAtLeast(0L),
                plannedMs = obj.optLong(KEY_PLANNED_MS, 0L).coerceAtLeast(0L),
                trace = obj.optJSONObject("trace").readTrace(),
                completed = obj.optBoolean(KEY_COMPLETED, false),
            )
        }
        return ParsedItems(items, skipped)
    }

    private fun parseThemeMode(raw: String?): ThemeMode =
        ThemeMode.entries.firstOrNull { it.name == raw } ?: ThemeMode.SYSTEM

    private fun parseGoalMode(raw: String?): DailyGoalMode =
        DailyGoalMode.entries.firstOrNull { it.name == raw } ?: DailyGoalMode.POMODORO

    private fun appVersionName(): String = runCatching {
        val manager = appContext.packageManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            manager.getPackageInfo(appContext.packageName, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            manager.getPackageInfo(appContext.packageName, 0)
        }.versionName
    }.getOrNull().orEmpty()

    /** 导出/导入过程中可预期的格式问题，ViewModel 统一转成「导入失败」提示。 */
    class BackupException(message: String, cause: Throwable? = null) : Exception(message, cause)

    /** 一次导入的统计结果；[skipped] 是被跳过的无效条目数。 */
    data class ImportSummary(val tasks: Int, val sessions: Int, val skipped: Int)

    private data class ParsedItems<T>(val items: List<T>, val skipped: Int)

    private companion object {

        /** 备份文件身份标记，避免把别的 JSON 误导入。 */
        const val APP_ID = "focus_tomato"

        /** 备份格式版本；未来字段变化时递增，并在 [importJson] 里做兼容分支。 */
        const val SCHEMA_VERSION = 1

        const val FIELD_APP = "app"
        const val FIELD_SCHEMA_VERSION = "schemaVersion"
        const val FIELD_APP_VERSION = "appVersion"
        const val FIELD_EXPORTED_AT = "exportedAt"
        const val FIELD_SETTINGS = "settings"
        const val FIELD_TASKS = "tasks"
        const val FIELD_SESSIONS = "sessions"

        const val KEY_ID = "id"
        const val KEY_TITLE = "title"
        const val KEY_NOTE = "note"
        const val KEY_ESTIMATED_POMODOROS = "estimatedPomodoros"
        const val KEY_COMPLETED_POMODOROS = "completedPomodoros"
        const val KEY_IS_DONE = "isDone"
        const val KEY_CREATED_AT = "createdAt"
        const val KEY_COMPLETED_AT = "completedAt"
        const val KEY_TASK_ID = "taskId"
        const val KEY_TASK_TITLE = "taskTitle"
        const val KEY_PHASE = "phase"
        const val KEY_STARTED_AT = "startedAt"
        const val KEY_ENDED_AT = "endedAt"
        const val KEY_DURATION_MS = "durationMs"
        const val KEY_PLANNED_MS = "plannedMs"
        const val KEY_COMPLETED = "completed"
        const val KEY_FOCUS_MINUTES = "focusMinutes"
        const val KEY_SHORT_BREAK_MINUTES = "shortBreakMinutes"
        const val KEY_LONG_BREAK_MINUTES = "longBreakMinutes"
        const val KEY_CYCLES_BEFORE_LONG_BREAK = "cyclesBeforeLongBreak"
        const val KEY_AUTO_START_BREAKS = "autoStartBreaks"
        const val KEY_AUTO_START_FOCUS = "autoStartFocus"
        const val KEY_SOUND_ENABLED = "soundEnabled"
        const val KEY_SOUND_ID = "soundId"
        const val KEY_VIBRATION_ENABLED = "vibrationEnabled"
        const val KEY_KEEP_SCREEN_ON = "keepScreenOn"
        const val KEY_DAILY_GOAL_POMODOROS = "dailyGoalPomodoros"
        const val KEY_GOAL_MODE = "goalMode"
        const val KEY_DAILY_GOAL_MINUTES = "dailyGoalMinutes"
        const val KEY_THEME_MODE = "themeMode"
        const val KEY_DYNAMIC_COLOR = "dynamicColor"
        const val KEY_FLOATING_ORB_ENABLED = "floatingOrbEnabled"
    }
}

// ---- JSON 序列化辅助（导出用） ----

private fun AppSettings.toJson(): JSONObject = JSONObject().apply {
    put("focusMinutes", focusMinutes)
    put("shortBreakMinutes", shortBreakMinutes)
    put("longBreakMinutes", longBreakMinutes)
    put("cyclesBeforeLongBreak", cyclesBeforeLongBreak)
    put("autoStartBreaks", autoStartBreaks)
    put("autoStartFocus", autoStartFocus)
    put("soundEnabled", soundEnabled)
    put("soundId", soundId)
    put("vibrationEnabled", vibrationEnabled)
    put("keepScreenOn", keepScreenOn)
    put("dailyGoalPomodoros", dailyGoalPomodoros)
    put("goalMode", goalMode.name)
    put("dailyGoalMinutes", dailyGoalMinutes)
    put("themeMode", themeMode.name)
    put("dynamicColor", dynamicColor)
    put("continuousFocus", continuousFocus)
    put("milestoneAlert", milestoneAlert)
    put("proportionalBreak", proportionalBreak)
    put("breakLimitMinutes", breakLimitMinutes)
    put("breakWarningSeconds", breakWarningSeconds)
    put("floatingOrbEnabled", floatingOrbEnabled)
}

private fun TaskItem.toJson(): JSONObject = JSONObject().apply {
    put("id", id)
    put("title", title)
    put("note", note)
    put("estimatedPomodoros", estimatedPomodoros)
    put("completedPomodoros", completedPomodoros)
    put("isDone", isDone)
    put("createdAt", createdAt)
    put("completedAt", completedAt ?: JSONObject.NULL)
}

private fun FocusSession.toJson(): JSONObject = JSONObject().apply {
    put("id", id)
    put("taskId", taskId ?: JSONObject.NULL)
    put("taskTitle", taskTitle ?: JSONObject.NULL)
    put("phase", phase.name)
    put("startedAt", startedAt)
    put("endedAt", endedAt)
    put("durationMs", durationMs)
    put("plannedMs", plannedMs)
    put("trace", trace.toJson())
    put("completed", completed)
}

/** 读取可空 long：字段缺失或为 null 时返回 null（区别于 0）。 */
private fun JSONObject.optLongOrNull(key: String): Long? {
    if (!has(key) || isNull(key)) return null
    return optLong(key, 0L)
}

/**
 * 读取可空字符串：字段缺失、为 JSON null 或空串时返回 null。
 *
 * 不能用 `optString(key, fallback)` 处理可空字段：Android 的 org.json 会把
 * `JSONObject.NULL` 转成字面量字符串 "null"，导入后界面上就会出现名为 "null" 的任务。
 */
private fun JSONObject.optStringOrNull(key: String): String? {
    if (!has(key) || isNull(key)) return null
    return optString(key).takeIf { it.isNotEmpty() }
}
