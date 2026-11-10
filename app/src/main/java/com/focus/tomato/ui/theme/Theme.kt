package com.focus.tomato.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.focus.tomato.domain.model.ThemeMode

/**
 * 品牌设计 token 的 CompositionLocal。
 * 页面里通过 `FocusTheme.colors` 读取（见 [FocusTomatoTheme] 文件底部扩展），
 * 不直接硬编码颜色。
 */
val LocalFocusTomatoColors = staticCompositionLocalOf { LightFocusTomatoColors }

/** 主题入口：品牌配色 + Material3 + 可选的动态取色。 */
@Composable
fun FocusTomatoTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val context = LocalContext.current
    val supportsDynamic = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val colorScheme = when {
        dynamicColor && supportsDynamic ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        darkTheme -> FocusDarkColorScheme
        else -> FocusLightColorScheme
    }
    val brandColors = if (darkTheme) DarkFocusTomatoColors else LightFocusTomatoColors

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = view.context.findActivity()?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !darkTheme
            controller.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    CompositionLocalProvider(LocalFocusTomatoColors provides brandColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = FocusTypography,
            shapes = FocusShapes,
            content = content,
        )
    }
}

/** 兼容旧占位签名（darkTheme 直接指定深浅）。 */
@Composable
fun FocusTomatoTheme(
    darkTheme: Boolean,
    content: @Composable () -> Unit,
) {
    FocusTomatoTheme(
        themeMode = if (darkTheme) ThemeMode.DARK else ThemeMode.LIGHT,
        content = content,
    )
}

/** 品牌 token 读取入口。 */
object FocusTheme {
    val colors: FocusTomatoColors
        @Composable get() = LocalFocusTomatoColors.current
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}