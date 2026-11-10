package com.focus.tomato.data.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * 应用数据库（tasks / sessions 两张表）。由 [com.focus.tomato.data.TaskRepositoryImpl] 与
 * [com.focus.tomato.data.SessionRepositoryImpl] 共享，进程内单例（由 AppContainer 持有）。
 *
 * 契约：构造器必须是 `FocusDatabase(context: Context)`。
 *
 * 访问约定：仓库层只通过继承自 [SQLiteOpenHelper] 的 [readableDatabase] / [writableDatabase]
 * 拿连接，**不要**在外部用 `SQLiteDatabase.openDatabase` 另开连接，避免绕过建表/迁移逻辑。
 *
 * 迁移策略：每新增一个 [DB_VERSION] 就在 [onUpgrade] 里追加"从当前版本到下一版本"的增量分支；
 * 若发现没有可用的迁移路径，则 drop + recreate 兜底（宁可清空历史，也不能让老用户升级后崩溃）。
 */
class FocusDatabase(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        // 显式打开外键约束：删除任务时 sessions.task_id 置 NULL，历史会话不会变成悬空引用。
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        DbSchema.CREATE_STATEMENTS.forEach(db::execSQL)
        DbSchema.CREATE_INDEX_STATEMENTS.forEach(db::execSQL)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        var version = oldVersion
        // ---- 版本迁移框架：每个分支只做一步增量迁移，并更新 version ----
        // if (version < 2) {
        //     db.execSQL("ALTER TABLE ${DbSchema.TABLE_TASKS} ADD COLUMN sort_order INTEGER NOT NULL DEFAULT 0")
        //     version = 2
        // }
        if (version != newVersion) {
            // 兜底：没有覆盖到目标版本的迁移路径时直接重建。数据库版本号由 SQLiteOpenHelper 负责提交。
            recreateAll(db)
        }
    }

    override fun onDowngrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // 用户安装旧版本（版本号回退）时，旧代码不认识新表结构；重建兜底保证可启动。
        recreateAll(db)
    }

    /** 清空并重建全部表结构，供迁移兜底/降级使用。 */
    private fun recreateAll(db: SQLiteDatabase) {
        DbSchema.DROP_STATEMENTS.forEach(db::execSQL)
        onCreate(db)
    }

    companion object {
        const val DB_NAME = "focus_tomato.db"
        const val DB_VERSION = 1
    }
}