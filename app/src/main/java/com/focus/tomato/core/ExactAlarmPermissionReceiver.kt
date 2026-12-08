package com.focus.tomato.core

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.focus.tomato.TomatoApp

/**
 * 监听「精确闹钟」权限变化（Android 12+）。
 *
 * 用户在系统设置里开启精确闹钟后，系统会发出
 * [AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED]。
 * 此时把之前用不精确闹钟排好的阶段结束闹钟升级为精确闹钟，避免提醒被系统推迟。
 */
class ExactAlarmPermissionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED) return
        val appContext = context.applicationContext
        Log.i(TAG, "精确闹钟权限状态变化：granted=${PhaseAlarmScheduler.canScheduleExactAlarms(appContext)}")
        // 权限被授予时，把已排的兜底闹钟按精确模式重排一遍；被撤销时系统会自行降级，
        // 后续任意一次状态刷新（回前台等）也会重新走 schedule 的降级分支。
        if (!PhaseAlarmScheduler.canScheduleExactAlarms(appContext)) return
        PhaseAlarmScheduler.reapply(appContext)
        (appContext as? TomatoApp)?.container?.timer?.refreshPhaseAlarm()
    }

    private companion object {
        const val TAG = "ExactAlarmPermission"
    }
}