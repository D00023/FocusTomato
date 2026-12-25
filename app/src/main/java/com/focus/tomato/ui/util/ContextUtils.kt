package com.focus.tomato.ui.util

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import android.Manifest

/** 从任意 Context 向上找到 Activity。 */
tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * 是否已获得「可弹出通知」的能力：
 * API 33+ 需要 POST_NOTIFICATIONS 运行时权限；所有版本还要系统通知开关打开。
 */
fun Context.hasNotificationPermission(): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) return false
    }
    return runCatching { NotificationManagerCompat.from(this).areNotificationsEnabled() }
        .getOrDefault(false)
}

/** 打开本应用的通知设置页（系统无该页面时回退到应用详情）。 */
fun Context.openNotificationSettings() {
    val intents = listOf(
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
            .setData(Uri.fromParts("package", packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )
    for (intent in intents) {
        val opened = runCatching { startActivity(intent) }.isSuccess
        if (opened) return
    }
}

/** ViewModel 工厂：避免引入额外依赖，直接用 lambda 构造。 */
fun viewModelFactory(create: () -> ViewModel): ViewModelProvider.Factory =
    object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            val viewModel = create()
            require(modelClass.isInstance(viewModel)) {
                "ViewModel type mismatch: expected ${modelClass.name}"
            }
            return viewModel as T
        }
    }

/** 应用版本名（用于关于页），读取失败时回退 "1.0.0"。 */
fun Context.appVersionName(): String = runCatching {
    @Suppress("DEPRECATION")
    packageManager.getPackageInfo(packageName, 0).versionName
}.getOrNull().orEmpty().ifEmpty { "1.0.0" }

private val datePattern = DateTimeFormatter.ofPattern("M月d日")
private val timePattern = DateTimeFormatter.ofPattern("HH:mm")
private val dateTimePattern = DateTimeFormatter.ofPattern("M月d日 HH:mm")

/** 当天日期：11月10日。 */
fun formatDateLabel(date: LocalDate = LocalDate.now()): String =
    runCatching { date.format(datePattern) }.getOrDefault("")

/** 时间戳 → 本地 HH:mm。 */
fun formatTimeLabel(timestamp: Long): String = runCatching {
    // 注意：java.time.LocalTime.ofInstant 是 API 31 才有的方法，minSdk 26 必须用 atZone().toLocalTime()。
    java.time.Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault()).toLocalTime()
        .format(timePattern)
}.getOrDefault("")

/** 时间戳 → 本地日期。 */
fun timestampToLocalDate(timestamp: Long): LocalDate = runCatching {
    java.time.Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault()).toLocalDate()
}.getOrDefault(LocalDate.now())

/** 时间戳 → 本地「11月10日 20:00」（跨天会话展示起止时间时带上日期）。 */
fun formatDateTimeLabel(timestamp: Long): String = runCatching {
    java.time.Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault()).toLocalDateTime()
        .format(dateTimePattern)
}.getOrDefault("")

/**
 * 当前是否被系统允许使用精确闹钟（Android 12+ 需用户授权）：
 * 未授权时阶段结束的兜底闹钟会退化为不精确闹钟，Doze / 省电模式下可能延迟。
 * Android 12 以下默认允许。
 */
fun Context.canScheduleExactAlarms(): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
    val alarmManager = getSystemService(Context.ALARM_SERVICE) as? android.app.AlarmManager
        ?: return false
    return runCatching { alarmManager.canScheduleExactAlarms() }.getOrDefault(false)
}

/** 打开本应用「精确闹钟」授权页（Android 12+；不支持时回退到应用详情页）。 */
fun Context.openExactAlarmSettings() {
    val intents = buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            add(
                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                    .setData(Uri.fromParts("package", packageName, null))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
        add(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                .setData(Uri.fromParts("package", packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
    for (intent in intents) {
        val opened = runCatching { startActivity(intent) }.isSuccess
        if (opened) return
    }
}

/**
 * 是否已获得「显示在其他应用上层」（悬浮窗）权限。
 *
 * 常驻倒计时圆球依赖 TYPE_APPLICATION_OVERLAY 窗口；只有用户在系统设置中明确允许后
 * 才能显示在其它应用之上。Android 6.0 以下默认允许，本项目 minSdk 26。
 */
fun Context.hasOverlayPermission(): Boolean = runCatching {
    Settings.canDrawOverlays(this)
}.getOrDefault(false)

/**
 * 打开本应用的「显示在其他应用上层」授权页；部分系统没有该入口时回退到应用详情页。
 * 返回后由调用方在 ON_RESUME 中重新检查权限，不在后台偷偷拉起页面。
 */
fun Context.openOverlaySettings() {
    val intents = buildList {
        add(
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
                .setData(Uri.fromParts("package", packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        add(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                .setData(Uri.fromParts("package", packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
    for (intent in intents) {
        val opened = runCatching { startActivity(intent) }.isSuccess
        if (opened) return
    }
}
