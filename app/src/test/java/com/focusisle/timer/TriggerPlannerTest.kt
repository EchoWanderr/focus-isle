package com.focusisle.timer

import com.focusisle.timer.core.TriggerPlanner
import com.focusisle.timer.data.AppSettings
import com.focusisle.timer.data.CompletionEvent
import com.focusisle.timer.data.TimerMode
import com.focusisle.timer.data.TimerPhase
import com.focusisle.timer.data.TriggerEvents
import com.focusisle.timer.domain.TimeFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TriggerPlannerTest {
    private val event = CompletionEvent(
        eventId = "phase-1",
        sessionId = "session-1",
        event = TriggerEvents.POMODORO_PHASE_COMPLETED,
        mode = TimerMode.POMODORO,
        phase = TimerPhase.SHORT_BREAK,
        label = "写方案",
        durationMs = 5 * 60_000L,
        completedRound = 2,
        finishedAtEpochMs = 1_700_000_000_000L,
        lateMs = 321L,
        workflowEnabled = true,
    )

    @Test
    fun extrasUseStringsAndDocumentedNames() {
        val extras = TriggerPlanner.buildExtras(event, "request-9")
        assertEquals(
            mapOf(
                "event" to "pomodoro_phase_completed",
                "mode" to "pomodoro",
                "phase" to "short_break",
                "label" to "写方案",
                "duration_seconds" to "300",
                "completed_round" to "2",
                "finished_at_epoch_ms" to "1700000000000",
                "late_ms" to "321",
                "request_id" to "request-9",
            ),
            extras,
        )
    }

    @Test
    fun dispatchRespectsSessionAndGlobalToggles() {
        assertTrue(TriggerPlanner.shouldDispatch(event, AppSettings()))
        assertFalse(TriggerPlanner.shouldDispatch(event.copy(workflowEnabled = false), AppSettings()))
        assertFalse(TriggerPlanner.shouldDispatch(event, AppSettings(operitTriggerEnabled = false)))
        assertFalse(TriggerPlanner.shouldDispatch(event, AppSettings(triggerOnPomodoro = false)))
        assertFalse(TriggerPlanner.shouldDispatch(event, AppSettings(triggerOnCountdown = true, operitTriggerEnabled = true).copy(triggerOnPomodoro = false)))
    }

    @Test
    fun receiverNameNormalizationHandlesRelativeAndFullNames() {
        val pkg = "com.ai.assistance.operit"
        assertEquals(
            "com.ai.assistance.operit.integrations.tasker.WorkflowTaskerReceiver",
            TriggerPlanner.normalizeReceiver(pkg, ".integrations.tasker.WorkflowTaskerReceiver"),
        )
        assertEquals(
            "com.focusisle.timer.CustomReceiver",
            TriggerPlanner.normalizeReceiver(pkg, "com.focusisle.timer.CustomReceiver"),
        )
    }

    @Test
    fun timeFormatRoundsUpAndHandlesHours() {
        assertEquals("25:00", TimeFormat.clock(25 * 60_000L))
        assertEquals("00:01", TimeFormat.clock(1L))
        assertEquals("00:00", TimeFormat.clock(0L))
        assertEquals("1:05:01", TimeFormat.clock(3_901_000L))
        assertEquals("5 分钟", TimeFormat.shortMinutes(241_000L))
    }

    @Test
    fun planStepEventCarriesQueueContextAndRespectsPlanSwitch() {
        val planEvent = CompletionEvent(
            eventId = "step-phase-2",
            sessionId = "plan-session-1",
            event = TriggerEvents.PLAN_STEP_COMPLETED,
            mode = TimerMode.PLAN,
            phase = TimerPhase.PLAN,
            label = "写作",
            durationMs = 20 * 60_000L,
            completedRound = 0,
            finishedAtEpochMs = 1_700_000_100_000L,
            lateMs = 0L,
            workflowEnabled = true,
            planLabel = "今晚计划",
            planStepIndex = 2,
            planStepTotal = 4,
            planStepLabel = "写作",
            planFinished = false,
        )
        val extras = TriggerPlanner.buildExtras(planEvent, "req-plan-2")
        assertEquals("plan_step_completed", extras["event"])
        assertEquals("plan", extras["mode"])
        assertEquals("plan", extras["phase"])
        assertEquals("写作", extras["label"])
        assertEquals("1200", extras["duration_seconds"])
        assertEquals("今晚计划", extras["plan_label"])
        assertEquals("2", extras["step_index"])
        assertEquals("4", extras["step_total"])
        assertEquals("写作", extras["step_label"])
        assertEquals("false", extras["plan_finished"])
        assertEquals("req-plan-2", extras["request_id"])
        assertEquals("plan_step_completed", TriggerEvents.PLAN_STEP_COMPLETED)

        assertTrue(TriggerPlanner.shouldDispatch(planEvent, AppSettings()))
        assertFalse(TriggerPlanner.shouldDispatch(planEvent, AppSettings(triggerOnPlan = false)))
        assertFalse(TriggerPlanner.shouldDispatch(planEvent.copy(workflowEnabled = false), AppSettings()))
        assertFalse(TriggerPlanner.shouldDispatch(planEvent, AppSettings(operitTriggerEnabled = false)))
        assertTrue(TriggerPlanner.completionSummary(planEvent).contains("今晚计划"))
        assertTrue(TriggerPlanner.completionSummary(planEvent).contains("2/4"))
    }
}
