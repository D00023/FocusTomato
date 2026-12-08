package com.focus.tomato.core

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import android.util.Log
import com.focus.tomato.domain.model.Phase

/**
 * 阶段结束兜底闹钟（AlarmManager）。
 *
 * 为什么需要它：计时提醒原本完全依赖应用进程内的 tick 循环。系统在内存紧张或省电策略下
 * 可能冻结/回收后台进程（即使有前台服务，部分厂商 ROM 也会这么做），此时 tick 不再执行，
 * 阶段到点后就没有任何提醒，直到用户重新打开应用才通过快照补算。这里在阶段开始时向
 * AlarmManager 注册一个到点唤醒的闹钟，由系统在到点时唤醒应用并交给
 * [PhaseAlarmReceiver] 发一条高优先级提醒通知，保证「即使应用长时间不在前台，结束也能收到提醒」。
 *
 * 注意：
 * - 精确闹钟在 Android 12+ 需要用户/系统授权，未获准时回退到 [AlarmManager.setAndAllowWhileIdle]
 *   （可能在到点后延迟一小段时间，但一定会唤醒）；
 * - 闹钟只是兜底：应用进程存活时 [TimerManager] 会正常处理完成事件，并在处理时取消闹钟，
 *   同时写入「已处理时间」供接收器去重，避免重复提醒。
 */
object PhaseAlarmScheduler {

    const val ACTION_PHASE_ALARM = "com.focus.tomato.action.PHASE_ALARM"

    private const val TAG = "PhaseAlarm"

    /** 固定 requestCode：同一时间只存在一个阶段结束闹钟。 */
    private const val REQUEST_CODE = 4100

    private const val PREFS_NAME = "focus_tomato_phase_alarm"
    private const val KEY_TRIGGER_AT = "trigger_at"
    private const val KEY_PHASE = "phase"
    private const val KEY_TASK_TITLE = "task_title"
    private const val KEY_COMPLETION_HANDLED_AT = "completion_handled_at"
    private const val KEY_REMINDER_DELIVERED_AT = "reminder_delivered_at"
    private const val KEY_REMINDER_DELIVERED_FOR_END_AT = "reminder_delivered_for_end_at"

    /** 应用内已处理完成事件后，接收器在该时间窗内不再重复提醒。 */
    const val COMPLETION_DEDUPE_WINDOW_MS = 20_000L

    /** 闹钟提醒发出后，应用内恢复完成事件时在该时间窗内不再重复响铃。 */
    const val REMINDER_DEDUPE_WINDOW_MS = 10 * 60_000L

    /** 判断「这条提醒是否就是本次阶段结束」时允许的时间误差（结束时刻按 ms 计算）。 */
    private const val REMINDER_MATCH_TOLERANCE_MS = 5_000L

    /** 已发出的提醒超过该时长后不再参与去重（避免很久以前的提醒挡住新的结束事件）。 */
    private const val REMINDER_MAX_AGE_MS = 30 * 60_000L

    /** 调度阶段结束闹钟；[triggerAtMillis] 为阶段结束的墙钟时间。 */
    fun schedule(
        context: Context,
        triggerAtMillis: Long,
        phase: Phase,
        taskTitle: String?,
    ): Boolean {
        val appContext = context.applicationContext
        return runCatching {
            prefs(appContext).edit()
                .putLong(KEY_TRIGGER_AT, triggerAtMillis)
                .putString(KEY_PHASE, phase.name)
                .putString(KEY_TASK_TITLE, taskTitle)
                .apply()
            val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
                ?: return false
            val operation = pendingIntent(appContext)
            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    alarmManager.canScheduleExactAlarms() -> {
                    alarmManager.setExactAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        triggerAtMillis,
                        operation,
                    )
                }

                Build.VERSION.SDK_INT >= Build.VERSION_CODES.M -> {
                    // 精确闹钟未授权时退化为「允许待机唤醒」的不精确闹钟：一定唤醒，可能略晚。
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        Log.w(TAG, "精确闹钟权限未授予，使用不精确闹钟（Doze/省电模式下可能延迟）")
                    }
                    alarmManager.setAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        triggerAtMillis,
                        operation,
                    )
                }

                else -> alarmManager.set(AlarmManager.RTC_WAKEUP, triggerAtMillis, operation)
            }
            Log.i(TAG, "阶段结束闹钟已调度：phase=$phase triggerAt=$triggerAtMillis title=$taskTitle")
            true
        }.onFailure { Log.w(TAG, "调度阶段结束闹钟失败", it) }.getOrDefault(false)
    }

    /** 取消阶段结束闹钟（暂停、停止、阶段完成时调用）。 */
    fun cancel(context: Context) {
        val appContext = context.applicationContext
        runCatching {
            val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
                ?: return
            alarmManager.cancel(pendingIntent(appContext))
            prefs(appContext).edit()
                .remove(KEY_TRIGGER_AT)
                .remove(KEY_PHASE)
                .remove(KEY_TASK_TITLE)
                .apply()
        }.onFailure { Log.w(TAG, "取消阶段结束闹钟失败", it) }
    }

    /** 应用内已处理的完成事件时间（接收器据此判断是否还要补提醒）。 */
    fun markCompletionHandled(context: Context) {
        prefs(context.applicationContext).edit()
            .putLong(KEY_COMPLETION_HANDLED_AT, System.currentTimeMillis())
            .apply()
    }

    fun wasCompletionHandledRecently(context: Context): Boolean {
        val handledAt = prefs(context.applicationContext).getLong(KEY_COMPLETION_HANDLED_AT, 0L)
        return handledAt > 0L &&
            System.currentTimeMillis() - handledAt <= COMPLETION_DEDUPE_WINDOW_MS
    }

    /** 兜底闹钟已发出提醒；同时记录提醒对应的阶段结束时刻，供精确去重使用。 */
    fun markReminderDelivered(context: Context, endAtMillis: Long) {
        prefs(context.applicationContext).edit()
            .putLong(KEY_REMINDER_DELIVERED_AT, System.currentTimeMillis())
            .putLong(KEY_REMINDER_DELIVERED_FOR_END_AT, endAtMillis)
            .apply()
    }

    fun wasReminderDeliveredRecently(context: Context): Boolean {
        val deliveredAt = prefs(context.applicationContext).getLong(KEY_REMINDER_DELIVERED_AT, 0L)
        return deliveredAt > 0L &&
            System.currentTimeMillis() - deliveredAt <= REMINDER_DEDUPE_WINDOW_MS
    }

    /**
     * 是否已经为「结束时刻 = [endAtMillis]」的这次阶段结束发过提醒。
     *
     * 不能只用「最近 10 分钟内发过提醒」判断：番茄钟的专注（默认 25 分钟）与短休息
     * （默认 5 分钟）间隔可能小于该窗口，会导致下一次结束提醒被误吞。这里按结束时刻精确匹配。
     */
    fun wasReminderDeliveredFor(context: Context, endAtMillis: Long): Boolean {
        if (endAtMillis <= 0L) return wasReminderDeliveredRecently(context)
        val p = prefs(context.applicationContext)
        val deliveredAt = p.getLong(KEY_REMINDER_DELIVERED_AT, 0L)
        val deliveredFor = p.getLong(KEY_REMINDER_DELIVERED_FOR_END_AT, 0L)
        if (deliveredAt <= 0L || deliveredFor <= 0L) return false
        if (System.currentTimeMillis() - deliveredAt > REMINDER_MAX_AGE_MS) return false
        return kotlin.math.abs(deliveredFor - endAtMillis) <= REMINDER_MATCH_TOLERANCE_MS
    }

    /** 当前是否被系统允许使用精确闹钟（Android 12 以下默认允许）。 */
    fun canScheduleExactAlarms(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val alarmManager = context.applicationContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
            ?: return false
        return runCatching { alarmManager.canScheduleExactAlarms() }.getOrDefault(false)
    }

    /**
     * 按已保存的闹钟信息重新调度（精确闹钟权限刚被授予时调用）。
     * 只处理仍处于未来的闹钟；暂停/停止/完成时 trigger 信息会被 [cancel] 清除，因此这里天然安全。
     */
    fun reapply(context: Context) {
        val appContext = context.applicationContext
        val triggerAt = readScheduledTriggerAt(appContext)
        val phase = readScheduledPhase(appContext) ?: return
        if (triggerAt <= System.currentTimeMillis()) return
        schedule(appContext, triggerAt, phase, readScheduledTaskTitle(appContext))
    }

    /** 闹钟对应的阶段（用于提醒文案）；读取失败返回 null。 */
    fun readScheduledPhase(context: Context): Phase? {
        val name = prefs(context.applicationContext).getString(KEY_PHASE, null) ?: return null
        return runCatching { Phase.valueOf(name) }.getOrNull()
    }

    /** 闹钟对应的任务标题（用于提醒文案）。 */
    fun readScheduledTaskTitle(context: Context): String? =
        prefs(context.applicationContext).getString(KEY_TASK_TITLE, null)?.takeIf { it.isNotBlank() }

    /** 闹钟预定触发时间（墙钟毫秒）；无已调度闹钟时返回 0。 */
    fun readScheduledTriggerAt(context: Context): Long =
        prefs(context.applicationContext).getLong(KEY_TRIGGER_AT, 0L)

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun pendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, PhaseAlarmReceiver::class.java).setAction(ACTION_PHASE_ALARM)
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}