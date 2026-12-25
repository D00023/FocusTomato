package com.focus.tomato

import android.app.Activity
import android.app.Application
import android.os.Bundle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 应用入口。
 *
 * 除了持有依赖容器，还通过 [ActivityLifecycleCallbacks] 维护「应用是否在前台」：
 * 计时阶段在后台结束时，[com.focus.tomato.core.TimerManager] 据此决定是只播应用内
 * 提示音（前台），还是额外发一条高优先级系统通知（后台）——否则用户切到后台后
 * 完成提醒会变成「无声」。
 */
class TomatoApp : Application(), Application.ActivityLifecycleCallbacks {

    lateinit var container: AppContainer
        private set

    /** 是否有 Activity 处于 started 状态（界面可见/交互中）。 */
    @Volatile
    var isAppInForeground: Boolean = false
        private set

    private val _appInForeground = MutableStateFlow(false)

    /**
     * 应用前后台状态的只读数据流（v1.2.7 起供常驻倒计时圆球浮窗观察）。
     *
     * 与 [isAppInForeground] 同步更新：圆球在 App 退到后台时显示、回到 App 时自动收起。
     */
    val appInForeground: StateFlow<Boolean> = _appInForeground.asStateFlow()

    private var startedActivityCount = 0
    private val countLock = Any()

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        registerActivityLifecycleCallbacks(this)
    }

    override fun onActivityStarted(activity: Activity) {
        synchronized(countLock) {
            startedActivityCount++
            isAppInForeground = startedActivityCount > 0
            _appInForeground.value = isAppInForeground
        }
    }

    override fun onActivityStopped(activity: Activity) {
        synchronized(countLock) {
            startedActivityCount = (startedActivityCount - 1).coerceAtLeast(0)
            isAppInForeground = startedActivityCount > 0
            _appInForeground.value = isAppInForeground
        }
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit

    override fun onActivityResumed(activity: Activity) = Unit

    override fun onActivityPaused(activity: Activity) = Unit

    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

    override fun onActivityDestroyed(activity: Activity) = Unit
}
