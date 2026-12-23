package com.focus.tomato.domain

import com.focus.tomato.domain.model.FocusSession
import com.focus.tomato.domain.model.Phase
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** 手动补记校验失败的原因。 */
enum class ManualFocusError {
    /** 专注时长超出允许范围。 */
    DURATION_OUT_OF_RANGE,

    /** 开始分钟数不在当天 0..1439 内。 */
    START_OUT_OF_RANGE,

    /** 选择的日期晚于今天。 */
    DATE_IN_FUTURE,

    /** 结束时刻晚于当前时间（含 1 分钟容差）。 */
    END_IN_FUTURE,
}

/** 手动补记的校验结果。 */
sealed interface ManualFocusValidation {
    /** 合法：给出换算后的起止时间戳与毫秒时长。 */
    data class Valid(
        val startedAt: Long,
        val endedAt: Long,
        val durationMs: Long,
    ) : ManualFocusValidation

    /** 非法：给出原因。 */
    data class Invalid(val reason: ManualFocusError) : ManualFocusValidation
}

/** 用户在「手动添加专注记录」表单里填写的内容（尚未校验）。 */
data class ManualFocusInput(
    val date: LocalDate,
    /** 本地时间当天的第几分钟（0..1439），例如 20:30 → 1230。 */
    val startMinuteOfDay: Int,
    /** 专注分钟数（1..600）。 */
    val durationMinutes: Int,
    /** 关联任务；null 表示不关联。 */
    val taskId: Long? = null,
    val taskTitle: String? = null,
)

/**
 * 手动补记专注记录的纯规则（不依赖 Android，可直接 JVM 单测）。
 *
 * 生成的手动记录固定为：FOCUS + completed=true + plannedMs=0。
 * `plannedMs == 0` 是本应用约定「手动补记」的标记（计时产生的会话 plannedMs 恒大于 0），
 * 因此不需要修改数据库结构；旧版本也能照常读取、统计、导出与导入这些记录。
 */
object ManualFocusRules {

    /** 单条手动记录的最短专注时长（分钟）。 */
    const val MIN_MINUTES = 1

    /** 单条手动记录的最长专注时长（分钟），避免一次补记把统计撑得离谱。 */
    const val MAX_MINUTES = 600

    /** 结束时间允许比当前时间晚的容差（避免用户刚填完就被时钟走秒卡住）。 */
    const val END_TOLERANCE_MS = 60_000L

    /** 一天的分钟数。 */
    const val MINUTES_PER_DAY = 24 * 60

    private const val MS_PER_MINUTE = 60_000L

    /**
     * 校验表单。[zone] 决定「本地日期 / 本地几点」如何换算成时间戳；
     * [nowMs] 为当前墙钟时间（由调用方传入，便于测试）。
     */
    fun validate(
        nowMs: Long,
        zone: ZoneId,
        date: LocalDate,
        startMinuteOfDay: Int,
        durationMinutes: Int,
    ): ManualFocusValidation {
        if (durationMinutes !in MIN_MINUTES..MAX_MINUTES) {
            return ManualFocusValidation.Invalid(ManualFocusError.DURATION_OUT_OF_RANGE)
        }
        if (startMinuteOfDay !in 0 until MINUTES_PER_DAY) {
            return ManualFocusValidation.Invalid(ManualFocusError.START_OUT_OF_RANGE)
        }
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        if (date.isAfter(today)) {
            return ManualFocusValidation.Invalid(ManualFocusError.DATE_IN_FUTURE)
        }
        val startedAt = date.atTime(startMinuteOfDay / 60, startMinuteOfDay % 60)
            .atZone(zone)
            .toInstant()
            .toEpochMilli()
        val durationMs = durationMinutes * MS_PER_MINUTE
        val endedAt = startedAt + durationMs
        if (endedAt > nowMs + END_TOLERANCE_MS) {
            return ManualFocusValidation.Invalid(ManualFocusError.END_IN_FUTURE)
        }
        return ManualFocusValidation.Valid(
            startedAt = startedAt,
            endedAt = endedAt,
            durationMs = durationMs,
        )
    }

    /** 表单 → 待插入数据库的会话；校验不通过时返回 null。 */
    fun buildManualSession(
        nowMs: Long,
        zone: ZoneId,
        input: ManualFocusInput,
    ): FocusSession? {
        val valid = validate(
            nowMs = nowMs,
            zone = zone,
            date = input.date,
            startMinuteOfDay = input.startMinuteOfDay,
            durationMinutes = input.durationMinutes,
        ) as? ManualFocusValidation.Valid ?: return null
        return FocusSession(
            taskId = input.taskId,
            taskTitle = input.taskTitle?.trim()?.takeIf { it.isNotEmpty() },
            phase = Phase.FOCUS,
            startedAt = valid.startedAt,
            endedAt = valid.endedAt,
            durationMs = valid.durationMs,
            plannedMs = 0L,
            completed = true,
        )
    }

    /**
     * 已有手动记录 → 编辑表单的初始输入（日期 / 开始分钟 / 时长 / 关联任务），用于编辑时回填。
     *
     * 仅手动记录可编辑：非手动记录返回 null。
     * v1.2.3 曾把备份里的 JSON null 标题读成字面量 "null"，这里一并还原为「无标题」。
     */
    fun toInput(session: FocusSession, zone: ZoneId): ManualFocusInput? {
        if (!session.isManual) return null
        val zoned = Instant.ofEpochMilli(session.startedAt).atZone(zone)
        return ManualFocusInput(
            date = zoned.toLocalDate(),
            startMinuteOfDay = zoned.hour * 60 + zoned.minute,
            durationMinutes = (session.durationMs / MS_PER_MINUTE).toInt()
                .coerceIn(MIN_MINUTES, MAX_MINUTES),
            taskId = session.taskId,
            taskTitle = session.taskTitle?.trim()?.takeIf { it.isNotEmpty() && it != "null" },
        )
    }

    /**
     * 编辑已有手动记录：按 [input] 重新走一遍校验，生成「保留原 id」的新会话。
     *
     * 校验不通过、或 [original] 不是手动记录时返回 null（调用方不得写入）。
     * 结果仍是 FOCUS + completed=true + plannedMs=0，手动记录标记不会丢失。
     */
    fun buildEditedManualSession(
        nowMs: Long,
        zone: ZoneId,
        original: FocusSession,
        input: ManualFocusInput,
    ): FocusSession? {
        if (!original.isManual) return null
        return buildManualSession(nowMs, zone, input)?.copy(id = original.id)
    }

    /**
     * 表单默认的开始时间：从「现在」往前推 [durationMinutes] 分钟，向下取整到分钟。
     * 若推到昨天，则日期自动回退到昨天，保证默认值总是合法（结束时间不晚于现在）。
     */
    fun defaultStart(
        nowMs: Long,
        zone: ZoneId,
        durationMinutes: Int,
    ): Pair<LocalDate, Int> {
        val zoned = Instant.ofEpochMilli(nowMs).atZone(zone)
        val minutes = durationMinutes.coerceIn(MIN_MINUTES, MAX_MINUTES)
        val nowMinuteOfDay = zoned.hour * 60 + zoned.minute
        val start = nowMinuteOfDay - minutes
        return if (start >= 0) {
            zoned.toLocalDate() to start
        } else {
            zoned.toLocalDate().minusDays(1) to (start + MINUTES_PER_DAY)
        }
    }
}
