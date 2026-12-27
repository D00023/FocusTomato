package com.focus.tomato.ui.timer

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import com.focus.tomato.domain.model.ThemeMode
import com.focus.tomato.domain.model.TimerUiState

/**
 * 首页（番茄钟 tab）的可选视觉皮肤。
 *
 * 这是「官方首页 + 专属皮肤」的协作约定：页面仍由唯一的 [TimerRoute] / [TimerScreen] 驱动，
 * 计时状态机、按钮行为、暂停 / 继续 / 跳过 / 停止、跳过休息、继续专注（见 [TimerUiState.hasOffer]）、
 * 连续专注 / 超时专注、任务选择、目标设置、时长调整、权限横幅及其全部对话框都属于官方页面；
 * 皮肤只负责换掉下面这些「看起来不同」的部件：
 *
 * - [HomeBackground]：整屏背景与氛围（可自绘，也可用 WebView 等原生扩展）；
 * - [Header]：顶部问候区；
 * - [TimerDisplay]：主计时显示（官方是大圆环；专属版可以是带装饰空间的玻璃计时台）；
 * - [PrimaryActionButton]：主操作按钮（开始 / 暂停 / 继续 / 继续专注 N 秒）。
 *
 * 这样公共正式版后续新增的首页逻辑（如 v1.3.0 的继续专注、连续专注、超时继续、结束学习）
 * 会自动出现在专属版里；专属版不需要再拷贝一份 [TimerScreen]，只需要实现这个接口。
 *
 * 实现 [TimerDisplay] 时请调用 [timerDisplayCopy] 获取官方按当前状态生成的阶段标签、时间与状态
 * 文案（例如「超时继续」「已连续 2 个番茄」等），不要自己重新拼措辞，这样官方新增状态时肤色
 * 计时台也能自动显示正确文案。官方默认外观由 `OfficialTimerHomeSkin` 提供，正式版不会加载任何
 * 专属皮肤代码。
 */
interface TimerHomeSkin {

    /**
     * 首页可见内容的背景容器。`content` 是官方页面已经排好版的列（含滚动）；皮肤在其周围绘制
     * 背景、遮罩或添加可交互装饰。[themeMode] 用于需要自行调整状态栏/导航栏图标明暗的深色背景。
     * 此容器**不包含**任何对话框 / 底部面板，它们由官方页面在主题外独立渲染，以便弹窗沿用应用
     * 原本的明暗主题。若专属首页使用 `fullBleedContent`（内容铺到状态栏后面），皮肤负责给
     * `content` 加上状态栏内边距（官方系统栏 inset 此时为 0）。
     */
    @Composable
    fun HomeBackground(themeMode: ThemeMode, content: @Composable BoxScope.() -> Unit)

    /** 顶部问候区；可自由调整问候语、昵称、日期与设置入口的实现。 */
    @Composable
    fun Header(onOpenSettings: () -> Unit)

    /**
     * 主计时显示。官方实现是居中的大 [FocusRing]；圣诞皮肤实现是（装饰空间 +）玻璃计时台。
     * 状态文案请用 [timerDisplayCopy]。
     */
    @Composable
    fun TimerDisplay(state: TimerUiState)

    /** 主操作按钮（开始专注 / 开始休息 / 暂停 / 继续 / 继续专注 N 秒）。 */
    @Composable
    fun PrimaryActionButton(
        text: String,
        onClick: () -> Unit,
        modifier: Modifier,
        icon: ImageVector?,
        height: Dp,
    )
}

/** 官方为当前计时状态准备好的三行显示文案；皮肤计时台只需摆放它们。 */
data class TimerDisplayCopy(
    val phaseLabel: String,
    val timeText: String,
    val statusText: String,
)
