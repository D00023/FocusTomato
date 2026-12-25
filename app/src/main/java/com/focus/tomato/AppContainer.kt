package com.focus.tomato

import android.content.Context
import com.focus.tomato.core.TimerManager
import com.focus.tomato.data.BackupManager
import com.focus.tomato.data.SettingsRepositoryImpl
import com.focus.tomato.data.SessionRepositoryImpl
import com.focus.tomato.data.TaskRepositoryImpl
import com.focus.tomato.data.db.FocusDatabase
import com.focus.tomato.domain.repository.SettingsRepository

/**
 * 手写依赖容器（无 DI 框架）。由 [TomatoApp] 创建并持有，单例。
 *
 * 各实现类的构造器签名是与各模块的集成契约，**请勿单方面修改**：
 * - `FocusDatabase(context: Context)`
 * - `SettingsRepositoryImpl(context: Context)`
 * - `TaskRepositoryImpl(database: FocusDatabase)`
 * - `SessionRepositoryImpl(database: FocusDatabase)`
 * - `TimerManager(context: Context, settingsRepository, taskRepository, sessionRepository)`
 */
class AppContainer(context: Context) {

    private val appContext: Context = context.applicationContext

    val database: FocusDatabase = FocusDatabase(appContext)

    val settingsRepository: SettingsRepository = SettingsRepositoryImpl(appContext)

    val taskRepository: TaskRepositoryImpl = TaskRepositoryImpl(database)

    val sessionRepository: SessionRepositoryImpl = SessionRepositoryImpl(database)

    /** 备份/恢复（设置 + 任务 + 全部专注记录）；导出与导入都经系统文件选择器完成。 */
    val backupManager: BackupManager = BackupManager(
        context = appContext,
        database = database,
        settingsRepository = settingsRepository,
        taskRepository = taskRepository,
        sessionRepository = sessionRepository,
    )

    /** 具体类型而非 [Timer] 接口：Activity 需要在回到前台时调 [TimerManager.refreshPhaseAlarm]。 */
    val timer: TimerManager = TimerManager(
        context = appContext,
        settingsRepository = settingsRepository,
        taskRepository = taskRepository,
        sessionRepository = sessionRepository,
    )
}
