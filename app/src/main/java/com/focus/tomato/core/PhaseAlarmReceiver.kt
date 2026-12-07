package com.focus.tomato.core

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.focus.tomato.MainActivity
import com.focus.tomato.R
import com.focus.tomato.domain.model.Phase

/**
 * 阶段结束兜底提醒的广播接收器（由 [PhaseAlarmScheduler] 的系统闹钟触发）。
 *
 * 只做一件事：在系统级频道上发一条高优先级「阶段结束」通知。即使应用进程此前被冻结/回收，
 * 这里也能被闹钟单独拉起，因此不再依赖 tick 循环是否在跑。
 *
 * 去重：
 * - 若 [TimerManager] 刚处理过完成事件（[PhaseAlarmScheduler.wasCompletionHandledRecently]），跳过；
 * - 若本提醒已经发过（[PhaseAlarmScheduler.wasReminderDeliveredRecently]），跳过。
 */
class PhaseAlarmReceiver : android.content.BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != PhaseAlarmScheduler.ACTION_PHASE_ALARM) return
        val appContext = context.applicationContext
        // 闹钟已被取消（阶段暂停/停止/已完成）时，残留的广播不应再发提醒。
        val phase = PhaseAlarmScheduler.readScheduledPhase(appContext)
        if (phase == null) {
            Log.i(TAG, "没有待处理的阶段闹钟（已取消），跳过兜底提醒")
            return
        }
        // 系统时间被回调等极端情况下可能提前送达，提前 3 秒以上不提醒。
        val triggerAt = PhaseAlarmScheduler.readScheduledTriggerAt(appContext)
        if (triggerAt > 0L && System.currentTimeMillis() < triggerAt - EARLY_TRIGGER_TOLERANCE_MS) {
            Log.i(TAG, "阶段闹钟提前触发，跳过兜底提醒：triggerAt=$triggerAt")
            return
        }
        if (PhaseAlarmScheduler.wasCompletionHandledRecently(appContext)) {
            Log.i(TAG, "应用已处理阶段完成，跳过兜底提醒")
            return
        }
        if (PhaseAlarmScheduler.wasReminderDeliveredRecently(appContext)) {
            Log.i(TAG, "兜底提醒已发送过，跳过重复提醒")
            return
        }
        val taskTitle = PhaseAlarmScheduler.readScheduledTaskTitle(appContext)
        runCatching { postReminder(appContext, phase, taskTitle) }
            .onSuccess { PhaseAlarmScheduler.markReminderDelivered(appContext) }
            .onFailure { Log.e(TAG, "发送阶段结束兜底提醒失败", it) }
    }

    private fun postReminder(context: Context, phase: Phase, taskTitle: String?) {
        val notificationManager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        if (notificationManager == null) {
            Log.w(TAG, "系统通知服务不可用，无法发送兜底提醒")
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            Log.w(TAG, "通知权限缺失，无法发送兜底提醒")
            return
        }
        ensureChannel(context, notificationManager)
        val isFocus = phase == Phase.FOCUS
        val title = context.getString(
            if (isFocus) R.string.notif_completion_focus_title else R.string.notif_completion_break_title,
        )
        val text = if (taskTitle != null) {
            context.getString(
                if (isFocus) {
                    R.string.notif_completion_focus_text_task
                } else {
                    R.string.notif_completion_break_text_task
                },
                taskTitle,
            )
        } else {
            context.getString(
                if (isFocus) R.string.notif_completion_focus_text else R.string.notif_completion_break_text,
            )
        }
        val contentIntent = PendingIntent.getActivity(
            context,
            CONTENT_REQUEST_CODE,
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID_COMPLETION)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()
        notificationManager.notify(NOTIFICATION_ID_COMPLETION, notification)
        Log.i(TAG, "阶段结束兜底提醒已发送：phase=$phase task=$taskTitle")
    }

    private fun ensureChannel(context: Context, notificationManager: NotificationManager) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val existing = notificationManager.getNotificationChannel(CHANNEL_ID_COMPLETION)
        if (existing != null) return
        val channel = NotificationChannel(
            CHANNEL_ID_COMPLETION,
            context.getString(R.string.notif_channel_completion_name),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = context.getString(R.string.notif_channel_completion_description)
            enableVibration(true)
            vibrationPattern = longArrayOf(0L, 350L, 200L, 350L)
            setSound(
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
        }
        notificationManager.createNotificationChannel(channel)
    }

    private companion object {
        const val TAG = "PhaseAlarmReceiver"
        const val CHANNEL_ID_COMPLETION = "timer_complete"
        const val NOTIFICATION_ID_COMPLETION = 2001
        const val CONTENT_REQUEST_CODE = 4101

        /** 允许的提前触发容差：早于预定结束时间 3 秒以上视为异常提前送达。 */
        const val EARLY_TRIGGER_TOLERANCE_MS = 3_000L
    }
}