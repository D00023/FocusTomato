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
 * 只允许有明确迁移路径的升级，异常由 SQLiteOpenHelper 回滚，保留历史记录。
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
        check(oldVersion == 1 && newVersion == 2)
        db.execSQL("ALTER TABLE sessions ADD COLUMN session_token TEXT")
        db.execSQL("ALTER TABLE sessions ADD COLUMN session_trace TEXT")
        DbSchema.CREATE_INDEX_STATEMENTS.forEach(db::execSQL)
    }

    companion object {
        const val DB_NAME = "focus_tomato.db"
        const val DB_VERSION = 2
    }
}
