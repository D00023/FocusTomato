package com.focus.tomato.domain.repository

import com.focus.tomato.domain.model.AppSettings
import com.focus.tomato.domain.model.FocusSession
import com.focus.tomato.domain.model.StatsSummary
import com.focus.tomato.domain.model.TaskItem
import kotlinx.coroutines.flow.Flow

/**
 * 偏好设置仓库（DataStore 实现）。
 * 约定：update 内部完成读写；实现方负责把非法值 clamp 到合法范围。
 */
interface SettingsRepository {
    val settings: Flow<AppSettings>

    suspend fun current(): AppSettings

    /** 原子地读取-变换-保存。 */
    suspend fun update(transform: (AppSettings) -> AppSettings)

    suspend fun save(settings: AppSettings)

    suspend fun resetToDefaults()
}

/**
 * 任务仓库（SQLite 实现）。
 *
 * [tasks] 排序约定：未完成任务在前（按 createdAt 降序），已完成任务在后（按 completedAt 降序）。
 */
interface TaskRepository {
    val tasks: Flow<List<TaskItem>>

    suspend fun add(title: String, estimatedPomodoros: Int, note: String = ""): Long

    suspend fun update(task: TaskItem)

    suspend fun delete(id: Long)

    suspend fun setDone(id: Long, done: Boolean)

    /** 完成一个番茄时调用，把任务的已完成番茄数加 [delta]。 */
    suspend fun incrementCompletedPomodoros(id: Long, delta: Int = 1)

    suspend fun get(id: Long): TaskItem?
}

/**
 * 计时记录 + 统计仓库（SQLite 实现）。
 *
 * [stats] 是冷流：每当记录变化（insert/clearAll）时重新计算并发射。
 */
interface SessionRepository {
    /** 最近 100 条记录，按 startedAt 降序。 */
    val recentSessions: Flow<List<FocusSession>>

    /** 汇总统计，聚焦最近 30 天与今天的分布。 */
    val stats: Flow<StatsSummary>

    suspend fun insert(session: FocusSession): Long

    /** 今天自然完成的番茄数。 */
    suspend fun todayPomodoroCount(): Int

    /**
     * 查询 [startInclusive, endExclusive) 内开始的全部会话（含休息记录），按开始时间升序。
     * 供统计页「点击某天 / 某小时查看明细」使用。
     */
    suspend fun sessionsBetween(startInclusive: Long, endExclusive: Long): List<FocusSession>

    suspend fun clearAll()
}