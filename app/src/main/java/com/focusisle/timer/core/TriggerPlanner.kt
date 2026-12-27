package com.focusisle.timer.core

import com.focusisle.timer.data.AppSettings
import com.focusisle.timer.data.CompletionEvent
import com.focusisle.timer.data.TimerMode
import com.focusisle.timer.data.TriggerEvents
import com.focusisle.timer.data.TriggerStatus

object TriggerPlanner {
    fun shouldDispatch(event: CompletionEvent, settings: AppSettings): Boolean {
        if (!event.workflowEnabled || !settings.operitTriggerEnabled) return false
        return when (event.event) {
            TriggerEvents.COUNTDOWN_COMPLETED -> settings.triggerOnCountdown
            TriggerEvents.POMODORO_PHASE_COMPLETED -> settings.triggerOnPomodoro
            TriggerEvents.PLAN_STEP_COMPLETED -> settings.triggerOnPlan
            else -> false
        }
    }

    fun buildExtras(event: CompletionEvent, requestId: String): Map<String, String> {
        val extras = linkedMapOf(
            "event" to event.event,
            "mode" to when (event.mode) {
                TimerMode.COUNTDOWN -> "countdown"
                TimerMode.POMODORO -> "pomodoro"
                TimerMode.PLAN -> "plan"
            },
            "phase" to event.phase.wire,
            "label" to event.label,
            "duration_seconds" to (event.durationMs / 1000L).toString(),
            "completed_round" to event.completedRound.toString(),
            "finished_at_epoch_ms" to event.finishedAtEpochMs.toString(),
            "late_ms" to event.lateMs.toString(),
            "request_id" to requestId,
        )
        if (event.event == TriggerEvents.PLAN_STEP_COMPLETED) {
            extras["plan_label"] = event.planLabel.orEmpty()
            extras["step_index"] = (event.planStepIndex ?: 0).toString()
            extras["step_total"] = (event.planStepTotal ?: 0).toString()
            extras["step_label"] = event.planStepLabel ?: event.label
            extras["plan_finished"] = if (event.planFinished) "true" else "false"
        }
        return extras
    }

    fun testExtras(requestId: String, nowWallMs: Long): Map<String, String> = mapOf(
        "event" to TriggerEvents.TEST,
        "mode" to "test",
        "phase" to "test",
        "label" to "计时岛测试事件",
        "duration_seconds" to "0",
        "completed_round" to "0",
        "finished_at_epoch_ms" to nowWallMs.toString(),
        "late_ms" to "0",
        "request_id" to requestId,
    )

    fun completionSummary(event: CompletionEvent): String = when (event.event) {
        TriggerEvents.COUNTDOWN_COMPLETED -> "倒计时完成 · ${event.label}"
        TriggerEvents.POMODORO_PHASE_COMPLETED -> "番茄钟 · ${event.phase.displayName}完成"
        TriggerEvents.PLAN_STEP_COMPLETED -> {
            val plan = event.planLabel.orEmpty().ifBlank { "计划队列" }
            "计划「$plan」· 第 ${event.planStepIndex}/${event.planStepTotal} 格 ${event.planStepLabel ?: event.label} 完成"
        }
        else -> event.event
    }

    fun testSummary(): String = "测试事件"

    fun normalizeReceiver(packageName: String, receiver: String): String {
        val trimmed = receiver.trim()
        return when {
            trimmed.startsWith(".") -> packageName.trim() + trimmed
            trimmed.contains('.') -> trimmed
            else -> packageName.trim() + "." + trimmed
        }
    }

    fun sendingDetail(): String = "正在发送显式广播"

    fun finalDetail(result: TriggerDispatchResult): String = result.detail.ifBlank {
        when (result.status) {
            TriggerStatus.SENT -> "已交给 Operit 的工作流接收器"
            TriggerStatus.SKIPPED_NOT_INSTALLED -> "未安装 Operit，本次未发送"
            TriggerStatus.SKIPPED_RECEIVER_MISSING -> "Operit 中未找到工作流接收器"
            TriggerStatus.FAILED -> "系统拒绝发送广播"
            else -> result.status
        }
    }
}
