package com.focus.tomato.domain

/**
 * 总专注时长的「小时 + 分钟」拆分结果。
 *
 * 例如 129 分钟 → [hours] = 2、[minutes] = 9，界面据此展示为「2 小时 9 分钟」。
 */
data class FocusDurationBreakdown(
    val hours: Int,
    val minutes: Int,
) {
    /** 还原为总分钟数（用于测试与校验）。 */
    val totalMinutes: Int get() = hours * 60 + minutes
}

/**
 * 总专注时长的展示换算规则：纯 Kotlin 逻辑、不依赖 Android，可直接 JVM 单测。
 *
 * 输入与 [com.focus.tomato.domain.model.StatsSummary.totalFocusMinutes] 口径一致：
 * 已经向下取整到整分钟的累计专注分钟数。负数（脏数据）统一按 0 处理。
 */
object FocusDurationFormat {
    /** 把总专注分钟数拆成小时与分钟；小于 1 小时时 [FocusDurationBreakdown.hours] 为 0。 */
    fun split(totalMinutes: Int): FocusDurationBreakdown {
        val safe = totalMinutes.coerceAtLeast(0)
        return FocusDurationBreakdown(hours = safe / 60, minutes = safe % 60)
    }
}
