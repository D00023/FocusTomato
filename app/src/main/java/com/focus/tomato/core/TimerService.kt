package com.focus.tomato.core

import android.app.Service
import android.content.Intent
import android.os.IBinder

/**
 * 临时占位实现（Lead 骨架）。OWNER=core：实现前台服务（START_STICKY + 通知 + 计时驱动）。
 * AndroidManifest 已注册 `.core.TimerService`（foregroundServiceType=specialUse）。
 */
class TimerService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null
}