package com.focus.tomato.overlay

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import com.focus.tomato.domain.FloatingOrbPolicy
import com.focus.tomato.domain.repository.SettingsRepository
import com.focus.tomato.ui.util.hasOverlayPermission
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * 常驻倒计时圆球浮窗的「对账器」（应用进程内单例，由 AppContainer 持有）。
 *
 * 监听设置（浮窗开关）与前后台状态，决定 [FloatingOrbService] 应该运行还是停止：
 *
 * - 开关打开且已授予悬浮窗权限 → 保持前台服务运行（圆球是否可见由服务按前后台决定）；
 * - 开关关闭 / 权限被撤销 → 停止服务并移除圆球；
 * - 只在应用处于前台时调用 startForegroundService（Android 12+ 不允许从后台启动前台服务）。
 *   因此开关首次打开、授权后返回、以及应用启动时都会在前台完成启动；之后切到后台圆球立即可见。
 *
 * 服务自身也会重新核对设置/权限（例如从系统设置中撤销权限、通知栏「关闭浮窗」），
 * 两个入口最终都汇到 [FloatingOrbPolicy]，不会各说各话。
 */
class FloatingOrbManager(
    context: Context,
    private val settingsRepository: SettingsRepository,
    appInForeground: StateFlow<Boolean>,
) {
    private val appContext: Context = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    init {
        scope.launch {
            combine(settingsRepository.settings, appInForeground) { settings, foreground ->
                settings.floatingOrbEnabled to foreground
            }
                .distinctUntilChanged()
                .collect { (enabled, foreground) -> reconcile(enabled = enabled, foreground = foreground) }
        }
    }

    private fun reconcile(enabled: Boolean, foreground: Boolean) {
        val granted = runCatching { appContext.hasOverlayPermission() }.getOrDefault(false)
        val keepAlive = FloatingOrbPolicy.shouldKeepServiceAlive(enabled, granted)

        if (!keepAlive) {
            if (FloatingOrbService.isRunning) {
                runCatching {
                    appContext.startService(
                        Intent(appContext, FloatingOrbService::class.java)
                            .setAction(FloatingOrbService.ACTION_STOP),
                    )
                }.onFailure { Log.w(TAG, "无法停止浮窗服务", it) }
            }
            return
        }

        if (FloatingOrbService.isRunning) return

        if (foreground) {
            runCatching {
                ContextCompat.startForegroundService(
                    appContext,
                    Intent(appContext, FloatingOrbService::class.java)
                        .setAction(FloatingOrbService.ACTION_START),
                )
            }.onFailure { Log.w(TAG, "无法启动浮窗服务", it) }
        }
    }

    private companion object {
        const val TAG = "FloatingOrbManager"
    }
}
