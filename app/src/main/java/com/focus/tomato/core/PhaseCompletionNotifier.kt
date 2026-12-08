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
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.focus.tomato.MainActivity
import com.focus.tomato.R
import com.focus.tomato.domain.model.Phase

/**
 * 阶段结束提醒的共享发送器。
 *
 * 有两条触发路径，但共用同一个通知渠道（[CHANNEL_ID_COMPLETION]）与通知 ID
 * （[NOTIFICATION_ID_COMPLETION]），因此用户最多只会看到一条「阶段结束」提醒：
 * - 应用进程存活、但界面不在前台时，由 [TimerManager] 在完成瞬间直接发送；
 * - 进程被系统冻结/回收时，由 [PhaseAlarmReceiver] 在系统闹钟到点时发送。
 *
 * 若传入 [withAlert] = false（用户在设置里同时关闭了提示音与振动），通知以静音方式
 * 展示，避免违背用户的声音偏好。
 */
object PhaseCompletionNotifier {

    /** 阶段结束提醒渠道（高优先级，不受「计时进行中」低优先级渠道影响）。 */
    const val CHANNEL_ID_COMPLETION = "timer_complete"

    /** 阶段结束提醒通知 ID；两条路径共用以保证不重复。 */
    const val NOTIFICATION_ID_COMPLETION = 2001

    private const val TAG = "PhaseCompletion"
    private const val CONTENT_REQUEST_CODE = 4101

    /** 当前是否具备发送通知的条件（POST_NOTIFICATIONS + 系统通知开关）。 */
    fun canPost(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        return runCatching { NotificationManagerCompat.from(context).areNotificationsEnabled() }
            .getOrDefault(false)
    }

    /**
     * 发送一条「阶段结束」提醒。
     *
     * @return true 表示已成功交给系统通知服务；false 表示没有权限或系统服务不可用。
     */
    fun post(
        context: Context,
        phase: Phase,
        taskTitle: String?,
        withAlert: Boolean = true,
    ): Boolean {
        return try {
            val notificationManager =
                context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            if (notificationManager == null) {
                Log.w(TAG, "系统通知服务不可用，无法发送阶段结束提醒")
                return false
            }
            if (!canPost(context)) {
                Log.w(TAG, "通知权限缺失，无法发送阶段结束提醒")
                return false
            }
            ensureChannel(context, notificationManager)
            val isFocus = phase == Phase.FOCUS
            val title = context.getString(
                if (isFocus) {
                    R.string.notif_completion_focus_title
                } else {
                    R.string.notif_completion_break_title
                },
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
                    if (isFocus) {
                        R.string.notif_completion_focus_text
                    } else {
                        R.string.notif_completion_break_text
                    },
                )
            }
            val contentIntent = PendingIntent.getActivity(
                context,
                CONTENT_REQUEST_CODE,
                Intent(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val builder = NotificationCompat.Builder(context, CHANNEL_ID_COMPLETION)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(contentIntent)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            if (!withAlert) {
                // 用户已关闭提示音与振动：通知只做视觉展示，不发声。
                builder.setSilent(true)
            }
            notificationManager.notify(NOTIFICATION_ID_COMPLETION, builder.build())
            Log.i(TAG, "阶段结束提醒已发送：phase=$phase task=$taskTitle alert=$withAlert")
            true
        } catch (t: Throwable) {
            Log.e(TAG, "发送阶段结束提醒失败", t)
            false
        }
    }

    /** 创建（或补建）阶段结束提醒渠道；渠道已存在时 keep 用户的系统级设置。 */
    private fun ensureChannel(context: Context, notificationManager: NotificationManager) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        if (notificationManager.getNotificationChannel(CHANNEL_ID_COMPLETION) != null) return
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
}