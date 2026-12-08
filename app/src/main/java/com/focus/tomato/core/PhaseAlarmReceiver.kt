package com.focus.tomato.core

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.focus.tomato.domain.model.Phase

/**
 * 阶段结束兜底提醒的广播接收器（由 [PhaseAlarmScheduler] 的系统闹钟触发）。
 *
 * 只做一件事：在系统级频道上发一条高优先级「阶段结束」通知。即使应用进程此前被冻结/回收，
 * 这里也能被闹钟单独拉起，因此不再依赖 tick 循环是否在跑。
 *
 * 去重（见 [PhaseAlarmScheduler]）：
 * - 闹钟已被取消（暂停/停止/已完成）时跳过；
 * - 系统提前 3 秒以上送达时跳过；
 * - [TimerManager] 刚处理过完成事件时跳过（应用内已处理）；
 * - 已为「同一个结束时刻」发过提醒时跳过（不会吞掉下一次短休息/长休息的结束提醒）。
 */
class PhaseAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != PhaseAlarmScheduler.ACTION_PHASE_ALARM) return
        val appContext = context.applicationContext
        // 闹钟已被取消（阶段暂停/停止/已完成）时，残留的广播不应再发提醒。
        val phase = PhaseAlarmScheduler.readScheduledPhase(appContext)
        if (phase == null) {
            Log.i(TAG, "没有待处理的阶段闹钟（已取消），跳过兜底提醒")
            return
        }
        // 系统时间被回调等极端情况下可能提前送达，提前 3 秒以上不提醒。
        val triggerAt = PhaseAlarmScheduler.readScheduledTriggerAt(appContext)
        if (triggerAt > 0L && System.currentTimeMillis() < triggerAt - EARLY_TRIGGER_TOLERANCE_MS) {
            Log.i(TAG, "阶段闹钟提前触发，跳过兜底提醒：triggerAt=$triggerAt")
            return
        }
        if (PhaseAlarmScheduler.wasCompletionHandledRecently(appContext)) {
            Log.i(TAG, "应用已处理阶段完成，跳过兜底提醒")
            return
        }
        if (PhaseAlarmScheduler.wasReminderDeliveredFor(appContext, triggerAt)) {
            Log.i(TAG, "本次阶段结束的提醒已发送过，跳过重复提醒：triggerAt=$triggerAt")
            return
        }
        // 应用在前台时由 TimerManager 走应用内提醒（声音/振动），不再额外发系统通知；
        // 精确闹钟可能与进程内 tick 同时到达，若这里抢先发通知会让前台用户无端收到系统通知。
        val app = appContext as? com.focus.tomato.TomatoApp
        if (app?.isAppInForeground == true) {
            Log.i(TAG, "应用在前台，跳过兜底提醒，由进程内完成流程提醒")
            return
        }
        val taskTitle = PhaseAlarmScheduler.readScheduledTaskTitle(appContext)
        val posted = PhaseCompletionNotifier.post(appContext, phase, taskTitle)
        if (posted) {
            PhaseAlarmScheduler.markReminderDelivered(appContext, triggerAt)
        } else {
            Log.w(TAG, "阶段结束兜底提醒未能发出（通知权限/系统服务不可用）")
        }
    }

    private companion object {
        const val TAG = "PhaseAlarmReceiver"

        /** 允许的提前触发容差：早于预定结束时间 3 秒以上视为异常提前送达。 */
        const val EARLY_TRIGGER_TOLERANCE_MS = 3_000L
    }
}