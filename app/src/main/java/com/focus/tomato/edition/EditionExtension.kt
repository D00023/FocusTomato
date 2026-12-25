package com.focus.tomato.edition

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import com.focus.tomato.AppContainer
import com.focus.tomato.ui.timer.TimerRoute

/**
 * 构建期「专属版」扩展点。
 *
 * 公共正式版与私有专属版共用同一套数据、计时服务与页面代码；专属版只在下面这些插槽里
 * 注入自己的外观与资源。通过 product flavor 在构建时选择实现：
 *
 * - `official`：公共正式版，[EditionHooks] 使用本接口的默认实现，界面与公共版本完全一致。
 * - `custom`：专属版，由外部目录（Gradle 属性 `customEditionDir`）提供自己的
 *   `com.focus.tomato.edition.EditionHooks` 实现、资源与 assets；这些内容不进入公共仓库。
 *
 * 新增扩展点时请保持通用命名（不要出现任何具体专属版的主题/人物/日期），并在默认实现里
 * 返回「官方正式版行为」，确保正式版永远可以独立编译与发布。
 */
interface EditionExtension {

    /**
     * 首页（番茄钟 tab）的完整页面。
     *
     * 默认实现就是官方 [TimerRoute]：负责创建首页 ViewModel、展示计时环、任务选择与目标设置等。
     * 专属版可替换成自己的首页布局（例如换背景、问候语和主视觉），但仍应通过
     * [AppContainer.timer] / [AppContainer.settingsRepository] 等容器能力驱动同一套计时逻辑。
     */
    @Composable
    fun HomeRoute(container: AppContainer, onOpenSettings: () -> Unit) {
        TimerRoute(container = container, onOpenSettings = onOpenSettings)
    }

    /**
     * 统计页顶部是否有一个通栏的专属标题区域。
     *
     * 为 true 时：[StatsHeaderSlot] 会在统计列表最顶端（标题之前）渲染，列表顶部内边距改为
     * 0 dp（让标题区域可以从屏幕最顶端垂下），标题上方额外留出 8 dp 间距。
     */
    val statsHeaderEnabled: Boolean
        get() = false

    /**
     * 统计页最顶部的可选插槽（仅在 [statsHeaderEnabled] 为 true 时被调用）。
     * 例如可以悬挂一个纪念日/在一起天数的计时吊牌；官方版为空实现。
     */
    @Composable
    fun StatsHeaderSlot() = Unit

    /**
     * 当前路由的应用外框（Scaffold 与底部导航）皮肤。
     *
     * 返回 null 表示沿用官方默认外观；返回 [EditionAppChrome] 时只覆盖其中非 null 的字段。
     * 该钩子会在每次路由变化时重新计算，因此可以只对某个 tab（如首页）应用专属配色。
     */
    @Composable
    fun AppChrome(route: String): EditionAppChrome? = null
}

/**
 * 一处可选的专属版外框样式；所有字段默认 null，表示沿用官方正式版的 Material 配色/海拔。
 * 颜色与画刷由专属版实现提供，公共层只负责应用。
 */
@Immutable
data class EditionAppChrome(
    /** Scaffold 的整体底色；null 使用 `MaterialTheme.colorScheme.background`。 */
    val scaffoldContainerColor: Color? = null,
    /** true 时内容区不预留系统栏 inset（让专属首页背景铺到状态栏后面），由页面自行处理。 */
    val fullBleedContent: Boolean = false,
    /** 底部导航胶囊底色；null 使用官方随主题变化的值。 */
    val bottomBarColor: Color? = null,
    /** 底部导航 1dp 描边色。 */
    val bottomBarBorderColor: Color? = null,
    /** 底部导航海拔；0.dp 表示无阴影，null 使用官方规则（浅色 8dp / 深色 0dp）。 */
    val bottomBarElevation: Dp? = null,
    /** 选中项背景画刷（如金色渐变）；null 使用官方 `tintSurface`。 */
    val navSelectedBrush: Brush? = null,
    /** 选中项图标/文字色；null 使用官方 `colorScheme.primary`。 */
    val navSelectedContentColor: Color? = null,
    /** 未选中项图标/文字色；null 使用官方 `colorScheme.onSurfaceVariant`。 */
    val navUnselectedContentColor: Color? = null,
)

/** 供实现/调用方按需引用：无 inset 的窗口边距值，避免各专属实现重复构造。 */
internal val ZeroWindowInsets: WindowInsets = WindowInsets(0, 0, 0, 0)
