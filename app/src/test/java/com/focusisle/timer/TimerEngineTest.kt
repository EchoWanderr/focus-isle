package com.focusisle.timer

import com.focusisle.timer.data.PlanStep
import com.focusisle.timer.data.PomodoroPlan
import com.focusisle.timer.data.TimerMode
import com.focusisle.timer.data.TimerPhase
import com.focusisle.timer.data.TimerState
import com.focusisle.timer.data.TimerStatus
import com.focusisle.timer.data.TriggerEvents
import com.focusisle.timer.domain.TimerEngine
import com.focusisle.timer.domain.TimerIntent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TimerEngineTest {
    private var ids = 0
    private val engine = TimerEngine { "id-${++ids}" }

    private val plan = PomodoroPlan(
        focusMs = 25 * 60_000L,
        shortBreakMs = 5 * 60_000L,
        longBreakMs = 15 * 60_000L,
        roundsBeforeLongBreak = 4,
    )

    @Test
    fun countdownCountsDownAndCompletesOnce() {
        val start = engine.reduce(
            TimerState(),
            TimerIntent.StartCountdown(60_000L, "阅读", true),
            nowElapsedMs = 1_000L,
            nowWallMs = 50_000L,
        )
        val running = start.state
        assertEquals(TimerStatus.RUNNING, running.status)
        assertEquals(TimerMode.COUNTDOWN, running.mode)
        assertEquals("阅读", running.label)
        assertEquals(60_000L, running.remainingAt(1_000L))
        assertEquals(30_000L, running.remainingAt(31_000L))
        assertFalse(engine.reduce(running, TimerIntent.Reconcile, 60_999L, 109_999L).changed)

        val done = engine.reduce(running, TimerIntent.Reconcile, 61_000L, 110_000L)
        assertEquals(TimerStatus.IDLE, done.state.status)
        val event = requireNotNull(done.completion)
        assertEquals(TriggerEvents.COUNTDOWN_COMPLETED, event.event)
        assertEquals(TimerPhase.COUNTDOWN, event.phase)
        assertEquals(60_000L, event.durationMs)
        assertEquals(0L, event.lateMs)
        assertEquals(110_000L, event.finishedAtEpochMs)
        assertTrue(done.state.phaseId.isEmpty())

        val again = engine.reduce(done.state, TimerIntent.Reconcile, 999_000L, 1_000_000L)
        assertNull(again.completion)
        assertFalse(again.changed)
    }

    @Test
    fun pauseFreezesRemainingAndResumeReanchorsWithMonotonicClock() {
        val running = engine.reduce(
            TimerState(),
            TimerIntent.StartCountdown(60_000L, "测试", true),
            nowElapsedMs = 1_000L,
            nowWallMs = 50_000L,
        ).state
        val paused = engine.reduce(running, TimerIntent.Pause, 11_000L, 60_000L).state
        assertEquals(TimerStatus.PAUSED, paused.status)
        assertEquals(50_000L, paused.remainingAt(111_000L))
        assertEquals(0L, paused.endAtElapsedMs)
        assertNull(engine.reduce(paused, TimerIntent.Reconcile, 1_000_000L, 1_000_000L).completion)

        val resumed = engine.reduce(paused, TimerIntent.Resume, 211_000L, 260_000L).state
        assertEquals(TimerStatus.RUNNING, resumed.status)
        assertEquals(261_000L, resumed.endAtElapsedMs)
        assertEquals(50_000L, resumed.remainingAt(211_000L))
        assertEquals(0L, resumed.remainingAt(261_000L))
    }

    @Test
    fun pomodoroNaturalSequenceUsesShortBreakThenLongBreakEveryFourthFocus() {
        val autoPlan = plan.copy(autoStartBreaks = true, autoStartFocus = true)
        var state = engine.reduce(
            TimerState(),
            TimerIntent.StartPomodoro(autoPlan, "写作", true),
            nowElapsedMs = 0L,
            nowWallMs = 1_000_000L,
        ).state
        var nowElapsed = 0L
        var nowWall = 1_000_000L
        val completedPhases = mutableListOf<TimerPhase>()

        fun completeCurrent() {
            nowElapsed += state.totalMs
            nowWall += state.totalMs
            val result = engine.reduce(state, TimerIntent.Reconcile, nowElapsed, nowWall)
            val event = requireNotNull(result.completion)
            completedPhases += event.phase
            assertEquals(TriggerEvents.POMODORO_PHASE_COMPLETED, event.event)
            state = result.state
        }

        repeat(4) { round ->
            assertEquals(TimerPhase.FOCUS, state.phase)
            assertEquals(TimerStatus.RUNNING, state.status)
            completeCurrent()
            assertEquals(
                if (round == 3) TimerPhase.LONG_BREAK else TimerPhase.SHORT_BREAK,
                state.phase,
            )
            assertEquals(TimerStatus.RUNNING, state.status)
            assertEquals(round + 1, state.focusCompletedTotal)
            if (round == 3) {
                assertEquals(0, state.cycleFocusCompleted)
                assertEquals(15 * 60_000L, state.totalMs)
            }
            completeCurrent()
            assertEquals(TimerPhase.FOCUS, state.phase)
            assertEquals(TimerStatus.RUNNING, state.status)
        }
        assertEquals(
            listOf(
                TimerPhase.FOCUS, TimerPhase.SHORT_BREAK,
                TimerPhase.FOCUS, TimerPhase.SHORT_BREAK,
                TimerPhase.FOCUS, TimerPhase.SHORT_BREAK,
                TimerPhase.FOCUS, TimerPhase.LONG_BREAK,
            ),
            completedPhases,
        )
        assertEquals(4, state.focusCompletedTotal)
    }

    @Test
    fun noAutoStartLeavesNextPhaseReadyWithFullDuration() {
        var state = engine.reduce(
            TimerState(),
            TimerIntent.StartPomodoro(plan, "学习", true),
            nowElapsedMs = 0L,
            nowWallMs = 1_000L,
        ).state
        val result = engine.reduce(state, TimerIntent.Reconcile, 25 * 60_000L, 25 * 60_000L + 1_000L)
        state = result.state
        assertEquals(TimerStatus.READY, state.status)
        assertEquals(TimerPhase.SHORT_BREAK, state.phase)
        assertEquals(5 * 60_000L, state.remainingMs)
        assertEquals(0L, state.endAtElapsedMs)
        assertEquals(1, result.completion?.completedRound)
        assertFalse(engine.reduce(state, TimerIntent.Reconcile, 99_000_000L, 99_000_000L).changed)

        val resumed = engine.reduce(state, TimerIntent.Resume, 200_000L, 300_000L).state
        assertEquals(TimerStatus.RUNNING, resumed.status)
        assertEquals(200_000L + 5 * 60_000L, resumed.endAtElapsedMs)
    }

    @Test
    fun skipAdvancesWithoutCountingOrCompleting() {
        val running = engine.reduce(
            TimerState(),
            TimerIntent.StartPomodoro(plan, "学习", true),
            nowElapsedMs = 0L,
            nowWallMs = 1_000L,
        ).state
        val skippedFocus = engine.reduce(running, TimerIntent.Skip, 10_000L, 11_000L)
        assertNull(skippedFocus.completion)
        assertEquals(TimerStatus.READY, skippedFocus.state.status)
        assertEquals(TimerPhase.SHORT_BREAK, skippedFocus.state.phase)
        assertEquals(0, skippedFocus.state.focusCompletedTotal)
        assertEquals(0, skippedFocus.state.cycleFocusCompleted)
        assertTrue(skippedFocus.state.phaseId != running.phaseId)

        val skippedBreak = engine.reduce(skippedFocus.state, TimerIntent.Skip, 20_000L, 21_000L)
        assertNull(skippedBreak.completion)
        assertEquals(TimerPhase.FOCUS, skippedBreak.state.phase)
        assertEquals(TimerStatus.READY, skippedBreak.state.status)
        assertEquals(0, skippedBreak.state.focusCompletedTotal)
    }

    @Test
    fun stopIsSilentAndIdempotent() {
        val running = engine.reduce(
            TimerState(),
            TimerIntent.StartCountdown(60_000L, "测试", true),
            nowElapsedMs = 0L,
            nowWallMs = 1_000L,
        ).state
        val stopped = engine.reduce(running, TimerIntent.Stop, 2_000L, 3_000L)
        assertNull(stopped.completion)
        assertEquals(TimerStatus.IDLE, stopped.state.status)
        assertFalse(engine.reduce(stopped.state, TimerIntent.Stop, 3_000L, 4_000L).changed)
    }

    @Test
    fun rebootRecoveryKeepsRunningTimerOrCompletesItLate() {
        val running = engine.reduce(
            TimerState(),
            TimerIntent.StartCountdown(60_000L, "测试", true),
            nowElapsedMs = 5_000L,
            nowWallMs = 100_000L,
        ).state
        val stillRunning = engine.reduce(
            running,
            TimerIntent.RecoverAfterBoot,
            nowElapsedMs = 1_000L,
            nowWallMs = 130_000L,
        )
        assertNull(stillRunning.completion)
        assertEquals(TimerStatus.RUNNING, stillRunning.state.status)
        assertEquals(30_000L, stillRunning.state.remainingAt(1_000L))
        assertEquals(31_000L, stillRunning.state.endAtElapsedMs)

        val expired = engine.reduce(
            running,
            TimerIntent.RecoverAfterBoot,
            nowElapsedMs = 1_000L,
            nowWallMs = 170_000L,
        )
        val event = requireNotNull(expired.completion)
        assertEquals(10_000L, event.lateMs)
        assertEquals(170_000L, event.finishedAtEpochMs)
        assertEquals(TimerStatus.IDLE, expired.state.status)
    }

    @Test
    fun countdownSkipStopsWithoutTrigger() {
        val running = engine.reduce(
            TimerState(),
            TimerIntent.StartCountdown(60_000L, "测试", true),
            nowElapsedMs = 0L,
            nowWallMs = 1_000L,
        ).state
        val skipped = engine.reduce(running, TimerIntent.Skip, 1000L, 2000L)
        assertNull(skipped.completion)
        assertEquals(TimerStatus.IDLE, skipped.state.status)
    }

    @Test
    fun planRunsStepsBackToBackAndEmitsStepMetadata() {
        val steps = listOf(
            PlanStep("阅读", 10_000L),
            PlanStep("写作", 20_000L),
            PlanStep("复盘", 30_000L),
        )
        var state = engine.reduce(
            TimerState(),
            TimerIntent.StartPlan("今晚计划", steps, autoAdvance = true, workflowEnabled = true),
            nowElapsedMs = 0L,
            nowWallMs = 1_000L,
        ).state
        assertEquals(TimerStatus.RUNNING, state.status)
        assertEquals(TimerMode.PLAN, state.mode)
        assertEquals(TimerPhase.PLAN, state.phase)
        assertEquals("今晚计划", state.planLabel)
        assertEquals("阅读", state.label)
        assertEquals(0, state.planIndex)
        assertEquals(3, state.planSteps.size)

        val first = engine.reduce(state, TimerIntent.Reconcile, 10_000L, 11_000L)
        val firstEvent = requireNotNull(first.completion)
        assertEquals(TriggerEvents.PLAN_STEP_COMPLETED, firstEvent.event)
        assertEquals(TimerMode.PLAN, firstEvent.mode)
        assertEquals(TimerPhase.PLAN, firstEvent.phase)
        assertEquals("阅读", firstEvent.label)
        assertEquals(10_000L, firstEvent.durationMs)
        assertEquals("今晚计划", firstEvent.planLabel)
        assertEquals(1, firstEvent.planStepIndex)
        assertEquals(3, firstEvent.planStepTotal)
        assertEquals("阅读", firstEvent.planStepLabel)
        assertFalse(firstEvent.planFinished)
        state = first.state
        assertEquals(TimerStatus.RUNNING, state.status)
        assertEquals("写作", state.label)
        assertEquals(1, state.planIndex)
        assertEquals(20_000L, state.remainingAt(10_000L))
        assertTrue(state.phaseId != firstEvent.eventId)
        assertTrue(state.sessionId.isNotEmpty())

        val second = engine.reduce(state, TimerIntent.Reconcile, 30_000L, 31_000L)
        val secondEvent = requireNotNull(second.completion)
        assertEquals(2, secondEvent.planStepIndex)
        assertEquals("写作", secondEvent.planStepLabel)
        assertFalse(secondEvent.planFinished)
        state = second.state
        assertEquals(TimerStatus.RUNNING, state.status)
        assertEquals("复盘", state.label)
        assertEquals(2, state.planIndex)
        assertEquals(30_000L, state.remainingAt(30_000L))

        val last = engine.reduce(state, TimerIntent.Reconcile, 60_000L, 61_000L)
        val lastEvent = requireNotNull(last.completion)
        assertEquals(3, lastEvent.planStepIndex)
        assertEquals("复盘", lastEvent.planStepLabel)
        assertTrue(lastEvent.planFinished)
        assertEquals(TimerStatus.IDLE, last.state.status)
        assertEquals(3, last.state.planIndex)
        assertEquals("今晚计划", last.state.planLabel)
        assertEquals(3, last.state.planSteps.size)
        assertEquals("复盘", last.state.label)
        assertTrue(last.state.sessionId.isEmpty())
        assertFalse(engine.reduce(last.state, TimerIntent.Reconcile, 999_000L, 1_000_000L).changed)
    }

    @Test
    fun planCanHoldEachStepUntilResume() {
        val steps = listOf(PlanStep("第一格", 10_000L), PlanStep("第二格", 5_000L))
        var state = engine.reduce(
            TimerState(),
            TimerIntent.StartPlan("等待模式", steps, autoAdvance = false, workflowEnabled = true),
            nowElapsedMs = 0L,
            nowWallMs = 1_000L,
        ).state
        val first = engine.reduce(state, TimerIntent.Reconcile, 10_000L, 11_000L)
        assertNotNull(first.completion)
        state = first.state
        assertEquals(TimerStatus.READY, state.status)
        assertEquals(1, state.planIndex)
        assertEquals("第二格", state.label)
        assertEquals(5_000L, state.remainingMs)
        assertEquals(0L, state.endAtElapsedMs)
        assertFalse(engine.reduce(state, TimerIntent.Reconcile, 500_000L, 500_000L).changed)

        state = engine.reduce(state, TimerIntent.Resume, 100_000L, 101_000L).state
        assertEquals(TimerStatus.RUNNING, state.status)
        assertEquals(105_000L, state.endAtElapsedMs)
        val second = engine.reduce(state, TimerIntent.Reconcile, 105_000L, 106_000L)
        val event = requireNotNull(second.completion)
        assertEquals(2, event.planStepIndex)
        assertTrue(event.planFinished)
        assertEquals(TimerStatus.IDLE, second.state.status)
        assertEquals(2, second.state.planIndex)
    }

    @Test
    fun stopClearsPlanWhileNaturalFinishKeepsSummary() {
        val steps = listOf(PlanStep("A", 5_000L), PlanStep("B", 5_000L))
        val running = engine.reduce(
            TimerState(),
            TimerIntent.StartPlan("计划", steps, autoAdvance = true, workflowEnabled = true),
            nowElapsedMs = 0L,
            nowWallMs = 1_000L,
        ).state
        val stopped = engine.reduce(running, TimerIntent.Stop, 1_000L, 2_000L)
        assertNull(stopped.completion)
        assertEquals(TimerStatus.IDLE, stopped.state.status)
        assertTrue(stopped.state.planSteps.isEmpty())
        assertEquals("", stopped.state.planLabel)
        assertEquals(0, stopped.state.planIndex)

        val afterFirst = engine.reduce(running, TimerIntent.Reconcile, 5_000L, 6_000L).state
        assertEquals(TimerStatus.RUNNING, afterFirst.status)
        assertEquals(1, afterFirst.planIndex)
        val finishedState = engine.reduce(afterFirst, TimerIntent.Stop, 6_000L, 7_000L).state
        assertTrue(finishedState.planSteps.isEmpty())

        val completedSummary = engine.reduce(afterFirst, TimerIntent.Reconcile, 10_000L, 11_000L).state
        assertEquals(TimerStatus.IDLE, completedSummary.status)
        assertEquals(2, completedSummary.planSteps.size)
        val cleared = engine.reduce(completedSummary, TimerIntent.ClearPlanSummary, 20_000L, 21_000L)
        assertTrue(cleared.changed)
        assertTrue(cleared.state.planSteps.isEmpty())
        assertEquals(TimerStatus.IDLE, cleared.state.status)
        assertEquals("", cleared.state.planLabel)
    }
}
