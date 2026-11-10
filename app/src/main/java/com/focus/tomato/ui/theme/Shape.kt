package com.focus.tomato.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/*
 * 圆角规范：小控件 12dp、输入 16dp、卡片 20-24dp、弹层 28dp、胶囊 999dp。
 */
val FocusShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/** 卡片圆角（列表卡片 / 概览卡）。 */
val CardShape = RoundedCornerShape(24.dp)

/** 小型卡片、指标块。 */
val SmallCardShape = RoundedCornerShape(20.dp)

/** 胶囊按钮 / 徽章。 */
val PillShape = RoundedCornerShape(percent = 50)

/** 底部弹层顶部圆角。 */
val SheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

/** 对话框。 */
val DialogShape = RoundedCornerShape(28.dp)