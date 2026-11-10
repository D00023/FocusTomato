package com.focus.tomato.core

import android.app.Notification
import android.content.Context
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import com.focus.tomato.R
import com.focus.tomato.domain.model.Phase
import com.focus.tomato.domain.model.TimerStatus
import com.focus.tomato.domain.model.TimerUiState
import com.focus.tomato.domain.model.formatClock
import kotlin.math.ceil

/**
 * 小米超级岛 / 焦点通知（Xiaomi HyperOS 2 / 3）适配。
 *
 * 本类按照小米开放平台《小米超级岛 - 开发指南》的「**客户端实现**」路径实现：
 * 应用只需构造普通原生通知，把岛参数 JSON 写入通知 extras 的 `miui.focus.param`，
 * 并把图标（`miui.focus.pics`）与按钮（`miui.focus.actions`）以 Bundle 形式挂到 extras 上，
 * 支持该能力的小米设备会自动把这条通知渲染成焦点通知（HyperOS 2）或超级岛（HyperOS 3）。
 *
 * 关键事实与约束：
 * 1. 客户端方案**不需要网络权限、不需要集成 MiPush SDK**，计时期间前台服务保证进程存活，
 *    因此可以完全本地创建 / 更新 / 结束岛通知，符合本应用「无 INTERNET 权限、纯本地」的设计。
 * 2. 设备需满足：焦点通知协议版本 >= 2（OS2/OS3）且用户已开启应用的「焦点通知」权限。
 *    查询方式见 [detect]：读取系统设置 `notification_focus_protocol`，并通过
 *    `content://miui.statusbar.notification.public` 的 `canShowFocus` 查询权限。
 * 3. 正式上线前还需要在小米开放平台开通「小米超级岛」服务、提交场景方案、配置
 *    `com.xiaomi.xms.APP_ID`（见 AndroidManifest）并申请设备白名单联调；
 *    未开通/open 权益时真机通常仍以普通通知展示，本类会自动降级，不影响计时。
 * 4. 参数 JSON 有 3072 字节上限（官方文档），[IslandContent] 内文案长度均已收敛；
 *    [buildParamJson] 为纯函数，便于 JVM 单测。
 *
 * 参考：https://dev.mi.com/xiaomihyperos/documentation/detail?pId=2131
 */
internal object XiaomiIsland {

    private const val TAG = "XiaomiIsland"

    /** 岛参数 JSON 写入通知 extras 的 key。 */
    const val EXTRA_FOCUS_PARAM = "miui.focus.param"

    /** 岛图标 Bundle 的 key（值为 [Bundle]，内含 `miui.focus.pic_xxx` → [Icon]）。 */
    const val EXTRA_FOCUS_PICS = "miui.focus.pics"

    /** 岛按钮 Bundle 的 key（值为 [Bundle]，内含 `miui.focus.action_xxx` → [Notification.Action]）。 */
    const val EXTRA_FOCUS_ACTIONS = "miui.focus.actions"

    const val ACTION_PAUSE = "miui.focus.action_pause"
    const val ACTION_RESUME = "miui.focus.action_resume"
    const val ACTION_SKIP = "miui.focus.action_skip"

    private const val PIC_TIMER = "miui.focus.pic_timer"
    private const val PROP_ISLAND_SUPPORT = "persist.sys.feature.island"
    private const val SETTING_FOCUS_PROTOCOL = "notification_focus_protocol"
    private const val PROVIDER_URI = "content://miui.statusbar.notification.public"
    private const val METHOD_CAN_SHOW_FOCUS = "canShowFocus"
    private const val PROTOCOL_OS2 = 2
    private const val PROTOCOL_OS3 = 3
    private const val MAX_PARAM_BYTES = 3072
    private const val BUSINESS = "timer"
    private const val CACHE_TTL_MS = 60_000L

    /** 当前设备的焦点通知 / 超级岛能力。 */
    data class Capability(
        /** 焦点通知协议版本：1=OS1，2=OS2，3=OS3（0 表示未知/不支持）。 */
        val protocolVersion: Int = 0,
        /** 系统是否开启超级岛特性（`persist.sys.feature.island`）。 */
        val islandSupported: Boolean = false,
        /** 用户是否为本应用开启「焦点通知」权限。 */
        val focusPermissionGranted: Boolean = false,
    ) {
        /** 是否可以用焦点通知形式展示（OS2 起）。 */
        val supported: Boolean get() = protocolVersion >= PROTOCOL_OS2 && focusPermissionGranted

        /** 是否可以展示成超级岛（OS3 且系统开启岛特性）。 */
        val islandAvailable: Boolean
            get() = supported && protocolVersion >= PROTOCOL_OS3 && islandSupported
    }

    internal data class IslandContent(
        val protocol: Int,
        val ticker: String,
        val aodTitle: String,
        val baseTitle: String,
        val baseContent: String,
        val colorTitle: String,
        val islandFrontTitle: String,
        val islandTitle: String,
        val islandContent: String,
        val timeoutMinutes: Int,
        val islandTimeoutSeconds: Int,
        val actions: List<String>,
        val picKey: String = PIC_TIMER,
        val business: String = BUSINESS,
    )

    @Volatile
    private var cachedCapability: Capability? = null

    @Volatile
    private var cachedAt: Long = 0L

    /**
     * 探测设备能力。结果缓存 60 秒，避免每次刷新通知都做跨进程查询。
     * 任何一步失败都安全降级为「不支持」，绝不抛出异常。
     */
    fun detect(context: Context): Capability {
        val now = System.currentTimeMillis()
        cachedCapability?.let { if (now - cachedAt <= CACHE_TTL_MS) return it }
        val capability = runCatching {
            val protocol = runCatching {
                Settings.System.getInt(context.contentResolver, SETTING_FOCUS_PROTOCOL, 0)
            }.getOrDefault(0)
            val island = runCatching { systemPropertyBoolean(PROP_ISLAND_SUPPORT) }.getOrDefault(false)
            val permission = runCatching { hasFocusPermission(context) }.getOrDefault(false)
            Capability(protocolVersion = protocol, islandSupported = island, focusPermissionGranted = permission)
        }.getOrDefault(Capability())
        cachedCapability = capability
        cachedAt = now
        Log.i(TAG, "小米超级岛能力探测：$capability")
        return capability
    }

    /** 当前设备能否以焦点通知/超级岛形式展示（供服务日志与降级判断）。 */
    fun isActive(context: Context): Boolean = detect(context).supported

    /**
     * 给已经构建好的通知附加小米岛参数。
     *
     * 非小米设备 / 未授权 / 旧系统上直接返回，通知保持原生形态（零副作用）。
     */
    fun decorate(
        context: Context,
        notification: Notification,
        state: TimerUiState,
        actions: List<Pair<String, Notification.Action>>,
    ) {
        val capability = detect(context)
        if (!capability.supported) return
        try {
            val content = buildContent(context, state, capability.protocolVersion, actions.map { it.first })
            val extras = notification.extras ?: Bundle()
            extras.putString(EXTRA_FOCUS_PARAM, buildParamJson(content))

            val pics = Bundle().apply {
                putParcelable(PIC_TIMER, Icon.createWithResource(context, R.drawable.ic_island_timer))
            }
            extras.putBundle(EXTRA_FOCUS_PICS, pics)

            if (actions.isNotEmpty()) {
                val actionBundle = Bundle().apply {
                    actions.forEach { (key, action) -> putParcelable(key, action) }
                }
                extras.putBundle(EXTRA_FOCUS_ACTIONS, actionBundle)
            }
            // 部分系统版本下 extras 可能是副本，写回一次确保生效。
            notification.extras = extras
            Log.i(
                TAG,
                "已附加小米超级岛参数 protocol=${capability.protocolVersion} " +
                    "island=${capability.islandAvailable} actions=${actions.size}",
            )
        } catch (t: Throwable) {
            // 岛参数只是「增强展示」，任何失败都不允许影响常驻通知与计时。
            Log.w(TAG, "附加小米超级岛参数失败，降级为普通通知", t)
        }
    }

    /** 根据计时状态与协议版本组装岛文案。 */
    private fun buildContent(
        context: Context,
        state: TimerUiState,
        protocol: Int,
        actionKeys: List<String>,
    ): IslandContent {
        val clock = formatClock(state.remainingMs)
        val phaseName = context.getString(phaseTitleRes(state.phase))
        val paused = state.status == TimerStatus.PAUSED
        val baseTitle = if (paused) context.getString(R.string.notif_title_paused) else phaseName
        val baseContent = when {
            state.phase == Phase.FOCUS -> context.getString(
                R.string.notif_cycle_progress,
                state.pomodoroNumberInCycle,
                state.cycleLength,
            )

            else -> context.getString(R.string.notif_island_break_content)
        }
        val ticker = if (paused) {
            context.getString(R.string.notif_island_ticker_paused, clock)
        } else {
            context.getString(R.string.notif_island_ticker, phaseName, clock)
        }
        val frontTitle = context.getString(phaseFrontTitleRes(state.phase))
        val islandTitle = if (paused) context.getString(R.string.notif_island_title_paused) else clock
        val islandContent = when {
            paused -> context.getString(R.string.notif_island_title_paused)
            state.phase == Phase.FOCUS -> context.getString(
                R.string.notif_cycle_progress,
                state.pomodoroNumberInCycle,
                state.cycleLength,
            )

            else -> context.getString(R.string.notif_island_break_content)
        }
        val remainingSeconds = (state.remainingMs.coerceAtLeast(0L) + 999L) / 1000L
        return IslandContent(
            protocol = protocol,
            ticker = ticker.take(24),
            aodTitle = ticker.take(24),
            baseTitle = baseTitle.take(20),
            baseContent = baseContent.take(40),
            colorTitle = "#FFE8553E",
            islandFrontTitle = frontTitle.take(4),
            islandTitle = islandTitle.take(8),
            islandContent = islandContent.take(18),
            timeoutMinutes = ceil(remainingSeconds / 60.0).toInt().coerceIn(1, 720),
            islandTimeoutSeconds = (remainingSeconds + 60L).coerceIn(60L, 21_600L).toInt(),
            actions = if (protocol >= PROTOCOL_OS3) actionKeys else emptyList(),
        )
    }

    // ------------------------------------------------------------ JSON 构建（纯函数）

    /**
     * 构建 `param_v2` JSON（供 `miui.focus.param` 使用）。
     *
     * OS2 只需焦点通知数据（ticker / AOD / baseInfo），OS3 额外携带 `param_island`
     * 与动作按钮。文案中的引号、换行等会做 JSON 转义。纯函数，可 JVM 单测。
     */
    internal fun buildParamJson(content: IslandContent): String {
        val sb = StringBuilder(1024)
        sb.append("{\"param_v2\":{")
        sb.append("\"protocol\":1,")
        sb.append("\"business\":\"").append(jsonEscape(content.business)).append("\",")
        sb.append("\"islandFirstFloat\":false,")
        sb.append("\"enableFloat\":false,")
        sb.append("\"updatable\":true,")
        sb.append("\"timeout\":").append(content.timeoutMinutes).append(',')
        sb.append("\"filterWhenNoPermission\":false,")
        sb.append("\"ticker\":\"").append(jsonEscape(content.ticker)).append("\",")
        sb.append("\"tickerPic\":\"").append(jsonEscape(content.picKey)).append("\",")
        sb.append("\"aodTitle\":\"").append(jsonEscape(content.aodTitle)).append("\",")
        sb.append("\"aodPic\":\"").append(jsonEscape(content.picKey)).append("\",")
        if (content.protocol >= PROTOCOL_OS3) {
            sb.append("\"param_island\":{")
            sb.append("\"islandProperty\":1,")
            sb.append("\"islandTimeout\":").append(content.islandTimeoutSeconds).append(',')
            sb.append("\"bigIslandArea\":{")
            sb.append("\"imageTextInfoLeft\":{")
            sb.append("\"type\":1,")
            sb.append("\"picInfo\":{\"type\":1,\"pic\":\"").append(jsonEscape(content.picKey)).append("\"},")
            sb.append("\"miui.focus.paramtextInfo\":{")
            sb.append("\"frontTitle\":\"").append(jsonEscape(content.islandFrontTitle)).append("\",")
            sb.append("\"title\":\"").append(jsonEscape(content.islandTitle)).append("\",")
            sb.append("\"content\":\"").append(jsonEscape(content.islandContent)).append("\",")
            sb.append("\"useHighLight\":true")
            sb.append("}},")
            sb.append("\"picInfo\":{\"type\":1,\"pic\":\"").append(jsonEscape(content.picKey)).append("\"}")
            sb.append("},")
            sb.append("\"smallIslandArea\":{")
            sb.append("\"picInfo\":{\"type\":1,\"pic\":\"").append(jsonEscape(content.picKey)).append("\"}")
            sb.append("}")
            sb.append("},")
            if (content.actions.isNotEmpty()) {
                sb.append("\"actions\":[")
                content.actions.forEachIndexed { index, key ->
                    if (index > 0) sb.append(',')
                    sb.append("{\"action\":\"").append(jsonEscape(key)).append("\"}")
                }
                sb.append(']').append(',')
            }
        }
        sb.append("\"baseInfo\":{")
        sb.append("\"title\":\"").append(jsonEscape(content.baseTitle)).append("\",")
        sb.append("\"content\":\"").append(jsonEscape(content.baseContent)).append("\",")
        sb.append("\"colorTitle\":\"").append(jsonEscape(content.colorTitle)).append("\",")
        sb.append("\"type\":2")
        sb.append("}}}")
        return sb.toString()
    }

    /** JSON 字符串转义（只处理必要字符，保持体积可控）。 */
    internal fun jsonEscape(raw: String): String {
        val sb = StringBuilder(raw.length + 8)
        for (ch in raw) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (ch < ' ') {
                    sb.append("\\u").append(ch.code.toString(16).padStart(4, '0'))
                } else {
                    sb.append(ch)
                }
            }
        }
        return sb.toString()
    }

    /** 供测试/诊断用：参数 JSON 的 UTF-8 字节数（上限 3072）。 */
    internal fun paramBytes(content: IslandContent): Int = buildParamJson(content).toByteArray(Charsets.UTF_8).size

    internal fun maxParamBytes(): Int = MAX_PARAM_BYTES

    // ------------------------------------------------------------ 系统查询

    private fun phaseTitleRes(phase: Phase): Int = when (phase) {
        Phase.FOCUS -> R.string.notif_title_focus
        Phase.SHORT_BREAK -> R.string.notif_title_short_break
        Phase.LONG_BREAK -> R.string.notif_title_long_break
    }

    private fun phaseFrontTitleRes(phase: Phase): Int = when (phase) {
        Phase.FOCUS -> R.string.notif_island_front_focus
        Phase.SHORT_BREAK -> R.string.notif_island_front_short_break
        Phase.LONG_BREAK -> R.string.notif_island_front_long_break
    }

    /** 通过反射读取 `android.os.SystemProperties.getBoolean(key, default)`。 */
    private fun systemPropertyBoolean(key: String): Boolean {
        return runCatching {
            val clazz = Class.forName("android.os.SystemProperties")
            val method = clazz.getMethod("getBoolean", String::class.java, Boolean::class.javaPrimitiveType)
            method.invoke(null, key, false) as? Boolean ?: false
        }.getOrDefault(false)
    }

    /** 查询「焦点通知」权限（小米 SystemUI 提供的 ContentProvider 接口）。 */
    private fun hasFocusPermission(context: Context): Boolean {
        return runCatching {
            val uri = Uri.parse(PROVIDER_URI)
            val extras = Bundle().apply { putString("package", context.packageName) }
            val bundle = context.contentResolver.call(uri, METHOD_CAN_SHOW_FOCUS, null, extras)
            bundle?.getBoolean("canShowFocus", false) ?: false
        }.getOrDefault(false)
    }
}