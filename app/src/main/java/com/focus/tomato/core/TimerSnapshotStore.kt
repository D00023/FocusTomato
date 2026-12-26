package com.focus.tomato.core

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import com.focus.tomato.data.readTrace
import com.focus.tomato.data.toJson
import org.json.JSONObject
import com.focus.tomato.domain.model.Phase
import com.focus.tomato.domain.model.TimerStatus

/**
 * 计时器快照的本地持久化（SharedPreferences，文件名固定为 `focus_tomato_timer`）。
 *
 * 为什么快照里要同时存墙钟与 `elapsedRealtime`：
 * - 进程被系统回收（未重启）时单调时钟差值最准；
 * - 设备重启后单调时钟归零，只能回退墙钟差。
 * 两者都存下来，恢复时可选择更可靠的那个（见 [TimerEngine.restore]）。
 *
 * 「pendingCompletion」标记用于崩溃兜底：写库前先把待补录会话落盘，写完再清，
 * 这样即使进程在两步之间被杀，重启后也能补录且不重复（配合 [PhaseCompletion.sessionKey] 去重）。
 */
internal class TimerSnapshotStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** 读取状态快照；无存档或数据损坏时返回 null（调用方回退默认状态）。 */
    fun readSnapshot(): TimerSnapshot? {
        val phase = enumOrNull<Phase>(prefs.getString(KEY_PHASE, null)) ?: return null
        val status = enumOrNull<TimerStatus>(prefs.getString(KEY_STATUS, null)) ?: return null
        val phaseTotalMs = prefs.getLong(KEY_PHASE_TOTAL_MS, 0L)
        if (phaseTotalMs <= 0L) return null
        val taskId = prefs.getLong(KEY_TASK_ID, NO_ID).takeIf { it != NO_ID }
        val phaseStartedAt = prefs.getLong(KEY_PHASE_STARTED_AT, NO_ID).takeIf { it != NO_ID }
        val extra = JSONObject(prefs.getString("timing_details", null) ?: "{}")
        return TimerSnapshot(
            trace = extra.optJSONObject("trace").readTrace(),
            taskId = extra.optLong("taskId").takeIf { it > 0 },
            taskTitle = extra.optString("taskTitle").takeIf { it.isNotBlank() },
            blocks = extra.optInt("blocks"),
            learning = extra.optBoolean("learning", phase.isBreak),
            overtime = extra.optBoolean("overtime"),
            offer = extra.optJSONObject("offer")?.let {
                PhaseCompletion(
                    phase = Phase.FOCUS,
                    startedAtWallMs = it.getLong("start"),
                    endedAtWallMs = it.getLong("end"),
                    plannedMs = it.getLong("total"),
                    durationMs = it.getLong("total"),
                    taskId = it.optLong("taskId").takeIf { id -> id > 0 },
                    taskTitle = it.optString("taskTitle").takeIf { title -> title.isNotBlank() },
                    completed = true,
                    trace = it.optJSONObject("trace").readTrace(),
                )
            },
            offerMs = extra.optLong("offerMs"),
            pauseWall = extra.optLong("pauseWall").takeIf { it > 0 },
            pauseMs = extra.optLong("pauseMs"),
            warned = extra.optBoolean("warned"),
            fixedBreak = extra.optBoolean("fixedBreak"),
            overdueMs = extra.optLong("overdueMs"),
            phase = phase,
            status = status,
            remainingMs = prefs.getLong(KEY_REMAINING_MS, phaseTotalMs).coerceAtLeast(0L),
            phaseTotalMs = phaseTotalMs,
            cycleIndex = prefs.getInt(KEY_CYCLE_INDEX, 0).coerceAtLeast(0),
            cycleLength = prefs.getInt(KEY_CYCLE_LENGTH, DEFAULT_CYCLE_LENGTH).coerceIn(1, 12),
            activeTaskId = taskId,
            activeTaskTitle = prefs.getString(KEY_TASK_TITLE, null)?.takeIf { it.isNotEmpty() },
            phaseStartedAt = phaseStartedAt,
            activeElapsedMs = prefs.getLong(KEY_ACTIVE_ELAPSED_MS, 0L).coerceAtLeast(0L),
            savedWallMs = prefs.getLong(KEY_SAVED_WALL_MS, 0L),
            savedMonoMs = prefs.getLong(KEY_SAVED_MONO_MS, 0L),
        )
    }

    /** 读取上次崩溃时尚未落库的完成事件；没有则返回 null。 */
    fun readPending(): PhaseCompletion? {
        val phase = enumOrNull<Phase>(prefs.getString(KEY_PENDING_PHASE, null)) ?: return null
        val startedAt = prefs.getLong(KEY_PENDING_STARTED_AT, NO_ID).takeIf { it != NO_ID } ?: return null
        val taskId = prefs.getLong(KEY_PENDING_TASK_ID, NO_ID).takeIf { it != NO_ID }
        return PhaseCompletion(
            trace = JSONObject(prefs.getString("pending_trace", null) ?: "{}").readTrace(),
            extension = prefs.getBoolean("pending_extension", false),
            phase = phase,
            startedAtWallMs = startedAt,
            endedAtWallMs = prefs.getLong(KEY_PENDING_ENDED_AT, startedAt),
            durationMs = prefs.getLong(KEY_PENDING_DURATION_MS, 0L).coerceAtLeast(0L),
            plannedMs = prefs.getLong(KEY_PENDING_PLANNED_MS, 0L).coerceAtLeast(0L),
            taskId = taskId,
            taskTitle = prefs.getString(KEY_PENDING_TASK_TITLE, null)?.takeIf { it.isNotEmpty() },
            completed = prefs.getBoolean(KEY_PENDING_COMPLETED, false),
        )
    }

    /**
     * 写入快照与（可选的）待补录事件。
     * [blocking] 为 true 时用 commit（阶段切换等关键点，保证进程被杀也不丢）；
     * 周期性的 5 秒保存用 apply，避免在主线程上反复同步写盘。
     */
    @SuppressLint("ApplySharedPref") // 进程随时可能被杀，快照/待补录标记必须同步落盘，不能用异步 apply()。
    fun write(snapshot: TimerSnapshot, pending: PhaseCompletion?, blocking: Boolean) {
        val extra = with(snapshot) {
            JSONObject().apply {
                put("trace", trace.toJson())
                put("taskId", taskId)
                put("taskTitle", taskTitle)
                put("overtime", overtime)
                put("blocks", blocks)
                put("learning", learning)
                put("offerMs", offerMs)
                put("pauseWall", pauseWall)
                put("pauseMs", pauseMs)
                put("warned", warned)
                put("fixedBreak", fixedBreak)
                put("overdueMs", overdueMs)
                offer?.let { event ->
                    put("offer", JSONObject().apply {
                        put("start", event.startedAtWallMs)
                        put("end", event.endedAtWallMs)
                        put("total", event.plannedMs)
                        put("taskId", event.taskId)
                        put("taskTitle", event.taskTitle)
                        put("trace", event.trace.toJson())
                    })
                }
            }
        }
        val editor = prefs.edit()
            .putString("timing_details", extra.toString())
            .putString("pending_trace", pending?.trace?.toJson()?.toString())
            .putBoolean("pending_extension", pending?.extension == true)
            .putString(KEY_PHASE, snapshot.phase.name)
            .putString(KEY_STATUS, snapshot.status.name)
            .putLong(KEY_REMAINING_MS, snapshot.remainingMs)
            .putLong(KEY_PHASE_TOTAL_MS, snapshot.phaseTotalMs)
            .putInt(KEY_CYCLE_INDEX, snapshot.cycleIndex)
            .putInt(KEY_CYCLE_LENGTH, snapshot.cycleLength)
            .putLong(KEY_ACTIVE_ELAPSED_MS, snapshot.activeElapsedMs)
            .putLong(KEY_SAVED_WALL_MS, snapshot.savedWallMs)
            .putLong(KEY_SAVED_MONO_MS, snapshot.savedMonoMs)
            .putLong(KEY_TASK_ID, snapshot.activeTaskId ?: NO_ID)
            .putLong(KEY_PHASE_STARTED_AT, snapshot.phaseStartedAt ?: NO_ID)
            .putString(KEY_TASK_TITLE, snapshot.activeTaskTitle)
        if (pending != null) {
            editor
                .putString(KEY_PENDING_PHASE, pending.phase.name)
                .putLong(KEY_PENDING_STARTED_AT, pending.startedAtWallMs ?: NO_ID)
                .putLong(KEY_PENDING_ENDED_AT, pending.endedAtWallMs)
                .putLong(KEY_PENDING_DURATION_MS, pending.durationMs)
                .putLong(KEY_PENDING_PLANNED_MS, pending.plannedMs)
                .putLong(KEY_PENDING_TASK_ID, pending.taskId ?: NO_ID)
                .putString(KEY_PENDING_TASK_TITLE, pending.taskTitle)
                .putBoolean(KEY_PENDING_COMPLETED, pending.completed)
        } else {
            editor
                .remove(KEY_PENDING_PHASE)
                .remove(KEY_PENDING_STARTED_AT)
                .remove(KEY_PENDING_ENDED_AT)
                .remove(KEY_PENDING_DURATION_MS)
                .remove(KEY_PENDING_PLANNED_MS)
                .remove(KEY_PENDING_TASK_ID)
                .remove(KEY_PENDING_TASK_TITLE)
                .remove(KEY_PENDING_COMPLETED)
        }
        if (blocking) {
            check(editor.commit()) { "计时快照保存失败" }
        } else {
            editor.apply()
        }
    }

    private inline fun <reified T : Enum<T>> enumOrNull(name: String?): T? {
        if (name.isNullOrEmpty()) return null
        return try {
            enumValueOf<T>(name)
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private companion object {
        const val PREFS_NAME = "focus_tomato_timer"
        const val DEFAULT_CYCLE_LENGTH = 4

        /** Long 型可空字段的哨兵值（SharedPreferences 不能存 null）。 */
        const val NO_ID = Long.MIN_VALUE

        const val KEY_PHASE = "snapshot_phase"
        const val KEY_STATUS = "snapshot_status"
        const val KEY_REMAINING_MS = "snapshot_remaining_ms"
        const val KEY_PHASE_TOTAL_MS = "snapshot_phase_total_ms"
        const val KEY_CYCLE_INDEX = "snapshot_cycle_index"
        const val KEY_CYCLE_LENGTH = "snapshot_cycle_length"
        const val KEY_TASK_ID = "snapshot_task_id"
        const val KEY_TASK_TITLE = "snapshot_task_title"
        const val KEY_PHASE_STARTED_AT = "snapshot_phase_started_at"
        const val KEY_ACTIVE_ELAPSED_MS = "snapshot_active_elapsed_ms"
        const val KEY_SAVED_WALL_MS = "snapshot_saved_wall_ms"
        const val KEY_SAVED_MONO_MS = "snapshot_saved_mono_ms"

        const val KEY_PENDING_PHASE = "pending_phase"
        const val KEY_PENDING_STARTED_AT = "pending_started_at"
        const val KEY_PENDING_ENDED_AT = "pending_ended_at"
        const val KEY_PENDING_DURATION_MS = "pending_duration_ms"
        const val KEY_PENDING_PLANNED_MS = "pending_planned_ms"
        const val KEY_PENDING_TASK_ID = "pending_task_id"
        const val KEY_PENDING_TASK_TITLE = "pending_task_title"
        const val KEY_PENDING_COMPLETED = "pending_completed"
    }
}
