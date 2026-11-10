package com.focus.tomato.core

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * 临时占位实现（Lead 骨架）。OWNER=core：处理通知栏按钮广播
 * （PAUSE / RESUME / TOGGLE / SKIP / STOP），转交给 [TimerManager]。
 * AndroidManifest 已注册 `.core.TimerActionReceiver`。
 */
class TimerActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        // OWNER=core
    }
}