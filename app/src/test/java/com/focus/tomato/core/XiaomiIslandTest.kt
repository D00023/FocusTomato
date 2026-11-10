package com.focus.tomato.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 小米超级岛参数构建的纯 JVM 单测（不依赖 Android 运行时）。
 *
 * 覆盖：
 * - OS3（超级岛）与 OS2（仅焦点通知）参数结构差异；
 * - JSON 转义与关键字段存在性；
 * - 官方 3072 字节上限；
 * - 能力判定（协议版本 + 焦点通知权限 + 岛特性开关）的组合逻辑。
 */
class XiaomiIslandTest {

    private fun content(
        protocol: Int = 3,
        ticker: String = "专注中 24:59",
        aodTitle: String = "专注中 24:59",
        baseTitle: String = "专注中",
        baseContent: String = "第 1/4 个番茄",
        islandFrontTitle: String = "专注",
        islandTitle: String = "24:59",
        islandContent: String = "第 1/4 个番茄",
        timeoutMinutes: Int = 26,
        islandTimeoutSeconds: Int = 1800,
        actions: List<String> = listOf(XiaomiIsland.ACTION_PAUSE, XiaomiIsland.ACTION_SKIP),
    ): XiaomiIsland.IslandContent = XiaomiIsland.IslandContent(
        protocol = protocol,
        ticker = ticker,
        aodTitle = aodTitle,
        baseTitle = baseTitle,
        baseContent = baseContent,
        colorTitle = "#FFE8553E",
        islandFrontTitle = islandFrontTitle,
        islandTitle = islandTitle,
        islandContent = islandContent,
        timeoutMinutes = timeoutMinutes,
        islandTimeoutSeconds = islandTimeoutSeconds,
        actions = actions,
    )

    @Test
    fun os3JsonContainsIslandExpandedStructure() {
        val json = XiaomiIsland.buildParamJson(content(protocol = 3))

        assertTrue("缺少 param_v2 根节点", json.startsWith("{\"param_v2\":{"))
        assertTrue("缺少 param_island", json.contains("\"param_island\":{"))
        assertTrue("缺少大岛 A 区", json.contains("\"bigIslandArea\":{"))
        assertTrue("缺少大岛 B 区图片", json.contains("\"imageTextInfoLeft\":{"))
        assertTrue("缺少小岛", json.contains("\"smallIslandArea\":{"))
        assertTrue("缺少岛超时字段", json.contains("\"islandTimeout\":1800"))
        assertTrue("缺少 ticker", json.contains("\"ticker\":\"专注中 24:59\""))
        assertTrue("缺少 AOD 文案", json.contains("\"aodTitle\":\"专注中 24:59\""))
        assertTrue("缺少 baseInfo", json.contains("\"baseInfo\":{"))
        assertTrue("缺少动作按钮", json.contains("\"actions\":[{\"action\":\"${XiaomiIsland.ACTION_PAUSE}\"}"))
        // 官方示例中字段名就是这种拼接形式，保持不变
        assertTrue(json.contains("\"miui.focus.paramtextInfo\":{"))
        assertTrue(json.contains("\"useHighLight\":true"))
    }

    @Test
    fun os2JsonKeepsFocusNotificationOnly() {
        val json = XiaomiIsland.buildParamJson(content(protocol = 2))

        assertFalse("OS2 不应携带岛结构", json.contains("\"param_island\":"))
        assertFalse("OS2 不应携带岛动作", json.contains("\"actions\":["))
        assertTrue("OS2 仍需 ticker 供状态栏展示", json.contains("\"ticker\":\"专注中 24:59\""))
        assertTrue("OS2 仍需 baseInfo", json.contains("\"baseInfo\":{"))
    }

    @Test
    fun pausedContentUsesPausedCopy() {
        val json = XiaomiIsland.buildParamJson(
            content(
                baseTitle = "已暂停",
                islandTitle = "已暂停",
                islandContent = "已暂停",
                actions = listOf(XiaomiIsland.ACTION_RESUME, XiaomiIsland.ACTION_SKIP),
            ),
        )
        assertTrue(json.contains("\"baseTitle\"") || json.contains("\"title\":\"已暂停\""))
        assertTrue(json.contains("\"action\":\"${XiaomiIsland.ACTION_RESUME}\""))
    }

    @Test
    fun jsonEscapesQuotesBackslashesAndControls() {
        assertEquals("a\\\"b", XiaomiIsland.jsonEscape("a\"b"))
        assertEquals("a\\\\b", XiaomiIsland.jsonEscape("a\\b"))
        assertEquals("a\\nb", XiaomiIsland.jsonEscape("a\nb"))
        assertEquals("a\\tb", XiaomiIsland.jsonEscape("a\tb"))

        val json = XiaomiIsland.buildParamJson(
            content(baseContent = "任务：写\"周报\"\\第2个"),
        )
        assertTrue(json.contains("写\\\"周报\\\""))
        assertTrue(json.contains("\\\\第2个"))
    }

    @Test
    fun paramPayloadStaysUnderOfficialLimit() {
        // 用各组字段的最大长度构造（中文按 UTF-8 每字 3 字节）
        val json = XiaomiIsland.buildParamJson(
            content(
                ticker = "长休息时间 14:59:59",
                aodTitle = "长休息时间 14:59:59",
                baseTitle = "长休息时间已暂停",
                baseContent = "任务：一个特别特别特别特别长的任务名称 · 第 10/10 个番茄",
                islandFrontTitle = "长休",
                islandTitle = "14:59",
                islandContent = "任务：一个特别长的任务名",
            ),
        )
        val bytes = json.toByteArray(Charsets.UTF_8).size
        assertTrue("参数 JSON 超过 3072 字节：$bytes", bytes <= XiaomiIsland.maxParamBytes())
    }

    @Test
    fun capabilityRequiresProtocolAndPermission() {
        val none = XiaomiIsland.Capability()
        assertFalse(none.supported)
        assertFalse(none.islandAvailable)

        // OS2 且已授权：可发焦点通知，但不是超级岛
        val os2 = XiaomiIsland.Capability(
            protocolVersion = 2,
            islandSupported = false,
            focusPermissionGranted = true,
        )
        assertTrue(os2.supported)
        assertFalse(os2.islandAvailable)

        // 未授权：即使 OS3 + 岛特性也不展示
        val noPermission = XiaomiIsland.Capability(
            protocolVersion = 3,
            islandSupported = true,
            focusPermissionGranted = false,
        )
        assertFalse(noPermission.supported)
        assertFalse(noPermission.islandAvailable)
    }

    @Test
    fun capabilityIslandNeedsOs3AndFeatureFlag() {
        val os3Ready = XiaomiIsland.Capability(
            protocolVersion = 3,
            islandSupported = true,
            focusPermissionGranted = true,
        )
        assertTrue(os3Ready.supported)
        assertTrue(os3Ready.islandAvailable)

        // OS3 但系统未开启岛特性（focus notification only）
        val os3NoIsland = os3Ready.copy(islandSupported = false)
        assertTrue(os3NoIsland.supported)
        assertFalse(os3NoIsland.islandAvailable)

        // OS2 + 岛特性开关（理论不存在，但不应把 OS2 当岛）
        val os2WithFlag = os3Ready.copy(protocolVersion = 2)
        assertTrue(os2WithFlag.supported)
        assertFalse(os2WithFlag.islandAvailable)
    }
}