package com.focus.tomato.core

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.focus.tomato.TomatoApp
import com.focus.tomato.domain.Timer

/**
 * 通知栏动作接收器：把「暂停 / 继续 / 切换 / 跳过 / 停止」转交给 [TimerManager]。
 *
 * 只做转发，不持有任何状态；通知与前台服务会跟随 [Timer.state] 自动更新。
 */
class TimerActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val timer = resolveTimer(context)
        if (timer == null) {
            Log.w(TAG, "计时器不可用，忽略通知动作: $action")
            return
        }
        try {
            when (action) {
                ACTION_START -> timer.start()
                ACTION_TOGGLE -> timer.toggle()
                ACTION_PAUSE -> timer.pause()
                ACTION_RESUME -> timer.resume()
                ACTION_SKIP -> timer.skip()
                ACTION_STOP -> timer.stop()
                ACTION_OVERTIME -> timer.startOvertime()
                else -> Log.w(TAG, "未知通知动作: $action")
            }
        } catch (t: Throwable) {
            // 通知动作不能因任何异常崩溃（部分机型会直接弹「应用已停止」）。
            Log.e(TAG, "处理通知动作失败: $action", t)
        }
    }

    private fun resolveTimer(context: Context): Timer? = runCatching {
        (context.applicationContext as? TomatoApp)?.container?.timer
    }.getOrNull()

    companion object {
        private const val TAG = "TimerActionReceiver"

        const val ACTION_START = "com.focus.tomato.action.START"
        const val ACTION_TOGGLE = "com.focus.tomato.action.TOGGLE"
        const val ACTION_PAUSE = "com.focus.tomato.action.PAUSE"
        const val ACTION_RESUME = "com.focus.tomato.action.RESUME"
        const val ACTION_SKIP = "com.focus.tomato.action.SKIP"
        const val ACTION_OVERTIME = "com.focus.tomato.action.OVERTIME"
        const val ACTION_STOP = "com.focus.tomato.action.STOP"
    }
}
