package com.focus.tomato.overlay

import android.content.Context
import com.focus.tomato.domain.FloatingOrbPolicy

/**
 * 圆球上次停靠的位置（屏幕左上角为原点的 px 坐标）。
 *
 * 仅保存在本机 `floating_orb` SharedPreferences 中：位置属于设备相关偏好，不写入
 * AppSettings，也不进入 JSON 备份（换屏幕尺寸/换机后自动使用默认停靠点更合理）。
 */
internal class FloatingOrbPositionStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(
        FloatingOrbPolicy.PREFS_NAME,
        Context.MODE_PRIVATE,
    )

    /** 尚无保存位置（首次显示）时返回 null。 */
    fun restore(): Pair<Int, Int>? {
        if (!prefs.contains(KEY_X) || !prefs.contains(KEY_Y)) return null
        return prefs.getInt(KEY_X, 0) to prefs.getInt(KEY_Y, 0)
    }

    fun save(x: Int, y: Int) {
        prefs.edit().putInt(KEY_X, x).putInt(KEY_Y, y).apply()
    }

    private companion object {
        const val KEY_X = "anchor_x_px"
        const val KEY_Y = "anchor_y_px"
    }
}
