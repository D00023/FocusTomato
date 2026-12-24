package com.focus.tomato.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/*
 * 品牌色板。番茄红 + 暖米白 / 近黑，强调「温暖、克制、干净」。
 * 语义色（primary/tertiary/error）与 Material 3 角色一一对应，
 * 额外的设计 token 放在 [FocusTomatoColors] 里通过 CompositionLocal 下发。
 */

// ---- 浅色 ----
private val LightPrimary = Color(0xFFE8553E)
private val LightOnPrimary = Color(0xFFFFFFFF)
private val LightPrimaryContainer = Color(0xFFFFDAD1)
private val LightOnPrimaryContainer = Color(0xFF3B0B00)
private val LightInversePrimary = Color(0xFFFFB4A2)
private val LightSecondary = Color(0xFFA26253)
private val LightOnSecondary = Color(0xFFFFFFFF)
private val LightSecondaryContainer = Color(0xFFFFDBCF)
private val LightOnSecondaryContainer = Color(0xFF3D1006)
private val LightTertiary = Color(0xFF6B7C4F)
private val LightOnTertiary = Color(0xFFFFFFFF)
private val LightTertiaryContainer = Color(0xFFE4ECCB)
private val LightOnTertiaryContainer = Color(0xFF1E2A06)
private val LightBackground = Color(0xFFFFF8F4)
private val LightOnBackground = Color(0xFF241A16)
private val LightSurface = Color(0xFFFFF8F4)
private val LightOnSurface = Color(0xFF241A16)
private val LightSurfaceVariant = Color(0xFFF6E4DC)
private val LightOnSurfaceVariant = Color(0xFF7A635A)
private val LightSurfaceTint = LightPrimary
private val LightInverseSurface = Color(0xFF392F2B)
private val LightInverseOnSurface = Color(0xFFFFEDE6)
private val LightError = Color(0xFFBA1A1A)
private val LightOnError = Color(0xFFFFFFFF)
private val LightErrorContainer = Color(0xFFFFDAD6)
private val LightOnErrorContainer = Color(0xFF410002)
private val LightOutline = Color(0xFFC9B2A8)
private val LightOutlineVariant = Color(0xFFEDD9D0)
private val LightSurfaceBright = Color(0xFFFFF8F4)
private val LightSurfaceDim = Color(0xFFE9D8D0)
private val LightSurfaceContainerLowest = Color(0xFFFFFFFF)
private val LightSurfaceContainerLow = Color(0xFFFFF3ED)
private val LightSurfaceContainer = Color(0xFFFDF0E9)
private val LightSurfaceContainerHigh = Color(0xFFF8E9E2)
private val LightSurfaceContainerHighest = Color(0xFFF3E2DA)

// ---- 深色 ----
private val DarkPrimary = Color(0xFFFF7A5C)
private val DarkOnPrimary = Color(0xFF3B0B00)
private val DarkPrimaryContainer = Color(0xFF6B2317)
private val DarkOnPrimaryContainer = Color(0xFFFFDAD1)
private val DarkInversePrimary = LightPrimary
private val DarkSecondary = Color(0xFFE7BDB0)
private val DarkOnSecondary = Color(0xFF442A22)
private val DarkSecondaryContainer = Color(0xFF5C4038)
private val DarkOnSecondaryContainer = Color(0xFFFFDBCF)
private val DarkTertiary = Color(0xFFC3D3A0)
private val DarkOnTertiary = Color(0xFF2A3610)
private val DarkTertiaryContainer = Color(0xFF404D22)
private val DarkOnTertiaryContainer = Color(0xFFE4ECCB)
private val DarkBackground = Color(0xFF14100F)
private val DarkOnBackground = Color(0xFFF1E3DD)
private val DarkSurface = Color(0xFF14100F)
private val DarkOnSurface = Color(0xFFF1E3DD)
private val DarkSurfaceVariant = Color(0xFF2C2320)
private val DarkOnSurfaceVariant = Color(0xFFD5C2B9)
private val DarkSurfaceTint = DarkPrimary
private val DarkInverseSurface = Color(0xFFF1E3DD)
private val DarkInverseOnSurface = Color(0xFF241A16)
private val DarkError = Color(0xFFFFB4AB)
private val DarkOnError = Color(0xFF690005)
private val DarkErrorContainer = Color(0xFF93000A)
private val DarkOnErrorContainer = Color(0xFFFFDAD6)
private val DarkOutline = Color(0xFF9E857B)
private val DarkOutlineVariant = Color(0xFF4B3B34)
private val DarkSurfaceBright = Color(0xFF3A302C)
private val DarkSurfaceDim = Color(0xFF14100F)
private val DarkSurfaceContainerLowest = Color(0xFF0F0B0A)
private val DarkSurfaceContainerLow = Color(0xFF1A1513)
private val DarkSurfaceContainer = Color(0xFF1F1A18)
private val DarkSurfaceContainerHigh = Color(0xFF29221F)
private val DarkSurfaceContainerHighest = Color(0xFF342B27)

/** 品牌浅色方案。 */
val FocusLightColorScheme = lightColorScheme(
    primary = LightPrimary,
    onPrimary = LightOnPrimary,
    primaryContainer = LightPrimaryContainer,
    onPrimaryContainer = LightOnPrimaryContainer,
    inversePrimary = LightInversePrimary,
    secondary = LightSecondary,
    onSecondary = LightOnSecondary,
    secondaryContainer = LightSecondaryContainer,
    onSecondaryContainer = LightOnSecondaryContainer,
    tertiary = LightTertiary,
    onTertiary = LightOnTertiary,
    tertiaryContainer = LightTertiaryContainer,
    onTertiaryContainer = LightOnTertiaryContainer,
    background = LightBackground,
    onBackground = LightOnBackground,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceVariant,
    surfaceTint = LightSurfaceTint,
    inverseSurface = LightInverseSurface,
    inverseOnSurface = LightInverseOnSurface,
    error = LightError,
    onError = LightOnError,
    errorContainer = LightErrorContainer,
    onErrorContainer = LightOnErrorContainer,
    outline = LightOutline,
    outlineVariant = LightOutlineVariant,
    scrim = Color(0xFF000000),
    surfaceBright = LightSurfaceBright,
    surfaceDim = LightSurfaceDim,
    surfaceContainer = LightSurfaceContainer,
    surfaceContainerHigh = LightSurfaceContainerHigh,
    surfaceContainerHighest = LightSurfaceContainerHighest,
    surfaceContainerLow = LightSurfaceContainerLow,
    surfaceContainerLowest = LightSurfaceContainerLowest,
)

/** 品牌深色方案。 */
val FocusDarkColorScheme = darkColorScheme(
    primary = DarkPrimary,
    onPrimary = DarkOnPrimary,
    primaryContainer = DarkPrimaryContainer,
    onPrimaryContainer = DarkOnPrimaryContainer,
    inversePrimary = DarkInversePrimary,
    secondary = DarkSecondary,
    onSecondary = DarkOnSecondary,
    secondaryContainer = DarkSecondaryContainer,
    onSecondaryContainer = DarkOnSecondaryContainer,
    tertiary = DarkTertiary,
    onTertiary = DarkOnTertiary,
    tertiaryContainer = DarkTertiaryContainer,
    onTertiaryContainer = DarkOnTertiaryContainer,
    background = DarkBackground,
    onBackground = DarkOnBackground,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    surfaceTint = DarkSurfaceTint,
    inverseSurface = DarkInverseSurface,
    inverseOnSurface = DarkInverseOnSurface,
    error = DarkError,
    onError = DarkOnError,
    errorContainer = DarkErrorContainer,
    onErrorContainer = DarkOnErrorContainer,
    outline = DarkOutline,
    outlineVariant = DarkOutlineVariant,
    scrim = Color(0xFF000000),
    surfaceBright = DarkSurfaceBright,
    surfaceDim = DarkSurfaceDim,
    surfaceContainer = DarkSurfaceContainer,
    surfaceContainerHigh = DarkSurfaceContainerHigh,
    surfaceContainerHighest = DarkSurfaceContainerHighest,
    surfaceContainerLow = DarkSurfaceContainerLow,
    surfaceContainerLowest = DarkSurfaceContainerLowest,
)

/**
 * 语义色之外的品牌设计 token：卡片、环形轨道、分阶段渐变、图表与热力色阶。
 * 通过 [LocalFocusTomatoColors] 下发，避免在 UI 里到处硬编码颜色。
 */
@Immutable
data class FocusTomatoColors(
    val isDark: Boolean,
    /** 卡片底色（浅色纯白 / 深色暖黑）。 */
    val card: Color,
    /** 卡片描边，极轻。 */
    val cardBorder: Color,
    /** 环形进度轨道。 */
    val ringTrack: Color,
    /** 专注阶段渐变（起始 / 结束）。 */
    val focusStart: Color,
    val focusEnd: Color,
    /** 短休息阶段渐变。 */
    val shortBreakStart: Color,
    val shortBreakEnd: Color,
    /** 长休息阶段渐变。 */
    val longBreakStart: Color,
    val longBreakEnd: Color,
    /** 环形外发光。 */
    val ringGlow: Color,
    /** 柱状图主色 / 弱化色。 */
    val barStrong: Color,
    val barSoft: Color,
    /** 热力图 5 档色阶（含 0 值颜色，共 5 个，最后一档最深）。 */
    val heatLevels: List<Color>,
    /** 正计时 / 成功状态。 */
    val success: Color,
    val successContainer: Color,
    /** 非破坏性的强调底色（图标底板等）。 */
    val tintSurface: Color,
    /** 统计页「总专注时长」主卡渐变（起始 / 中间 / 结束）。 */
    val heroGradientStart: Color,
    val heroGradientMid: Color,
    val heroGradientEnd: Color,
    /** 主卡渐变上的前景色。 */
    val onHero: Color,
    /** 金杏色强调（专注分钟等指标）。 */
    val amber: Color,
    val amberContainer: Color,
    /** 页面背景的暖色 / 杏色光晕。 */
    val ambientGlowWarm: Color,
    val ambientGlowGold: Color,
)

/** 浅色品牌 token。 */
val LightFocusTomatoColors = FocusTomatoColors(
    isDark = false,
    card = Color(0xFFFFFFFF),
    cardBorder = Color(0xFFF2DED5),
    ringTrack = Color(0xFFF3E1D8),
    focusStart = Color(0xFFF26A4D),
    focusEnd = Color(0xFFFFA88F),
    shortBreakStart = Color(0xFF8FA96F),
    shortBreakEnd = Color(0xFFC2D6A2),
    longBreakStart = Color(0xFF7C8FD8),
    longBreakEnd = Color(0xFFB3C0F0),
    ringGlow = Color(0xFFE8553E),
    barStrong = Color(0xFFE8553E),
    barSoft = Color(0xFFFFD2C5),
    heatLevels = listOf(
        Color(0xFFF6E7E0),
        Color(0xFFFFD9CC),
        Color(0xFFFBA98F),
        Color(0xFFEC7A5B),
        Color(0xFFD24A2E),
    ),
    success = Color(0xFF3F8F63),
    successContainer = Color(0xFFD8EFE1),
    tintSurface = Color(0xFFFFEDE6),
    heroGradientStart = Color(0xFFE8553E),
    heroGradientMid = Color(0xFFF2704A),
    heroGradientEnd = Color(0xFFFF9C5E),
    onHero = Color(0xFFFFFFFF),
    amber = Color(0xFFB26A00),
    amberContainer = Color(0xFFFFEDC9),
    ambientGlowWarm = Color(0xFFFFD8C7),
    ambientGlowGold = Color(0xFFFFE3BF),
)

/** 深色品牌 token。 */
val DarkFocusTomatoColors = FocusTomatoColors(
    isDark = true,
    card = Color(0xFF1F1A18),
    cardBorder = Color(0xFF352B27),
    ringTrack = Color(0xFF332823),
    focusStart = Color(0xFFFF8A6E),
    focusEnd = Color(0xFFFFC0AC),
    shortBreakStart = Color(0xFFA8C083),
    shortBreakEnd = Color(0xFFD3E3AE),
    longBreakStart = Color(0xFF93A5E8),
    longBreakEnd = Color(0xFFC3CEF7),
    ringGlow = Color(0xFFFF7A5C),
    barStrong = Color(0xFFFF7A5C),
    barSoft = Color(0xFF5A2E22),
    heatLevels = listOf(
        Color(0xFF2A211D),
        Color(0xFF4E2B20),
        Color(0xFF7C3A26),
        Color(0xFFB4563A),
        Color(0xFFFF7A5C),
    ),
    success = Color(0xFF7FD1A0),
    successContainer = Color(0xFF1E3A2A),
    tintSurface = Color(0xFF2A211E),
    heroGradientStart = Color(0xFF8F3724),
    heroGradientMid = Color(0xFFB2482E),
    heroGradientEnd = Color(0xFFD4693C),
    onHero = Color(0xFFFFF3EC),
    amber = Color(0xFFFFC46B),
    amberContainer = Color(0xFF46311A),
    ambientGlowWarm = Color(0x33FF7A5C),
    ambientGlowGold = Color(0x14FFC46B),
)
