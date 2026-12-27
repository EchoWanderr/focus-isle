package com.focusisle.timer.domain

import com.focusisle.timer.data.CompletionEvent
import com.focusisle.timer.data.PlanStep
import com.focusisle.timer.data.PomodoroPlan
import com.focusisle.timer.data.TimerMode
import com.focusisle.timer.data.TimerPhase
import com.focusisle.timer.data.TimerState
import com.focusisle.timer.data.TimerStatus
import com.focusisle.timer.data.TriggerEvents
import java.util.UUID

sealed interface TimerIntent {
    data class StartCountdown(
        val durationMs: Long,
        val label: String,
        val workflowEnabled: Boolean,
    ) : TimerIntent

    data class StartPomodoro(
        val plan: PomodoroPlan,
        val label: String,
        val workflowEnabled: Boolean,
    ) : TimerIntent

    data class StartPlan(
        val planLabel: String,
        val steps: List<PlanStep>,
        val autoAdvance: Boolean,
        val workflowEnabled: Boolean,
    ) : TimerIntent

    data object Pause : TimerIntent
    data object Resume : TimerIntent
    data object Skip : TimerIntent
    data object Stop : TimerIntent
    data object Reconcile : TimerIntent
    data object RecoverAfterBoot : TimerIntent
    data object ClearPlanSummary : TimerIntent
}

data class TimerTransition(
    val state: TimerState,
    val completion: CompletionEvent? = null,
    val changed: Boolean = true,
)

/**
 * Pure timer state machine. All time values are supplied by the caller so every rule can be
 * tested with a fake clock. No Android imports.
 */
class TimerEngine(
    private val nextId: () -> String = { UUID.randomUUID().toString() },
) {
    fun reduce(
        state: TimerState,
        intent: TimerIntent,
        nowElapsedMs: Long,
        nowWallMs: Long,
    ): TimerTransition = when (intent) {
        is TimerIntent.StartCountdown -> startCountdown(intent, nowElapsedMs, nowWallMs)
        is TimerIntent.StartPomodoro -> startPomodoro(intent, nowElapsedMs, nowWallMs)
        is TimerIntent.StartPlan -> startPlan(intent, nowElapsedMs, nowWallMs)
        TimerIntent.Pause -> pause(state, nowElapsedMs)
        TimerIntent.Resume -> resume(state, nowElapsedMs, nowWallMs)
        TimerIntent.Skip -> skip(state, nowElapsedMs, nowWallMs)
        TimerIntent.Stop -> stop(state)
        TimerIntent.Reconcile -> reconcile(state, nowElapsedMs, nowWallMs)
        TimerIntent.RecoverAfterBoot -> recoverAfterBoot(state, nowElapsedMs, nowWallMs)
        TimerIntent.ClearPlanSummary -> clearPlanSummary(state)
    }

    private fun startCountdown(
        intent: TimerIntent.StartCountdown,
        nowElapsedMs: Long,
        nowWallMs: Long,
    ): TimerTransition {
        val state = TimerState(
            status = TimerStatus.RUNNING,
            mode = TimerMode.COUNTDOWN,
            phase = TimerPhase.COUNTDOWN,
            label = intent.label,
            workflowEnabled = intent.workflowEnabled,
            totalMs = intent.durationMs,
            remainingMs = intent.durationMs,
            endAtElapsedMs = nowElapsedMs + intent.durationMs,
            endAtWallMs = nowWallMs + intent.durationMs,
            sessionId = nextId(),
            phaseId = nextId(),
        )
        return TimerTransition(state)
    }

    private fun startPomodoro(
        intent: TimerIntent.StartPomodoro,
        nowElapsedMs: Long,
        nowWallMs: Long,
    ): TimerTransition {
        val duration = intent.plan.focusMs
        val state = TimerState(
            status = TimerStatus.RUNNING,
            mode = TimerMode.POMODORO,
            phase = TimerPhase.FOCUS,
            label = intent.label,
            plan = intent.plan,
            workflowEnabled = intent.workflowEnabled,
            totalMs = duration,
            remainingMs = duration,
            endAtElapsedMs = nowElapsedMs + duration,
            endAtWallMs = nowWallMs + duration,
            sessionId = nextId(),
            phaseId = nextId(),
        )
        return TimerTransition(state)
    }

    private fun startPlan(
        intent: TimerIntent.StartPlan,
        nowElapsedMs: Long,
        nowWallMs: Long,
    ): TimerTransition {
        val first = intent.steps.first()
        val state = TimerState(
            status = TimerStatus.RUNNING,
            mode = TimerMode.PLAN,
            phase = TimerPhase.PLAN,
            label = first.label,
            workflowEnabled = intent.workflowEnabled,
            totalMs = first.durationMs,
            remainingMs = first.durationMs,
            endAtElapsedMs = nowElapsedMs + first.durationMs,
            endAtWallMs = nowWallMs + first.durationMs,
            sessionId = nextId(),
            phaseId = nextId(),
            planSteps = intent.steps,
            planLabel = intent.planLabel,
            planIndex = 0,
            planAutoAdvance = intent.autoAdvance,
        )
        return TimerTransition(state)
    }

    private fun pause(state: TimerState, nowElapsedMs: Long): TimerTransition {
        if (state.status != TimerStatus.RUNNING) return TimerTransition(state, changed = false)
        val remaining = state.remainingAt(nowElapsedMs)
        if (remaining <= 0L) return TimerTransition(state, changed = false)
        return TimerTransition(
            state.copy(
                status = TimerStatus.PAUSED,
                remainingMs = remaining,
                endAtElapsedMs = 0L,
                endAtWallMs = 0L,
            ),
        )
    }

    private fun resume(state: TimerState, nowElapsedMs: Long, nowWallMs: Long): TimerTransition {
        if (state.status != TimerStatus.PAUSED && state.status != TimerStatus.READY) {
            return TimerTransition(state, changed = false)
        }
        val remaining = state.remainingMs.coerceAtLeast(0L)
        if (remaining == 0L) return TimerTransition(state, changed = false)
        return TimerTransition(
            state.copy(
                status = TimerStatus.RUNNING,
                remainingMs = remaining,
                endAtElapsedMs = nowElapsedMs + remaining,
                endAtWallMs = nowWallMs + remaining,
            ),
        )
    }

    private fun skip(state: TimerState, nowElapsedMs: Long, nowWallMs: Long): TimerTransition {
        if (state.status == TimerStatus.IDLE) return TimerTransition(state, changed = false)
        if (state.mode == TimerMode.COUNTDOWN) {
            return TimerTransition(idleAfter(state), changed = true)
        }
        if (state.mode != TimerMode.POMODORO) return TimerTransition(state, changed = false)
        val nextPhase = when (state.phase) {
            TimerPhase.FOCUS -> TimerPhase.SHORT_BREAK
            TimerPhase.SHORT_BREAK, TimerPhase.LONG_BREAK -> TimerPhase.FOCUS
            TimerPhase.COUNTDOWN -> TimerPhase.FOCUS
            TimerPhase.PLAN -> TimerPhase.FOCUS
        }
        val duration = state.plan.durationFor(nextPhase)
        val next = state.copy(
            status = TimerStatus.READY,
            phase = nextPhase,
            totalMs = duration,
            remainingMs = duration,
            endAtElapsedMs = 0L,
            endAtWallMs = 0L,
            phaseId = nextId(),
        )
        return TimerTransition(next)
    }

    private fun stop(state: TimerState): TimerTransition {
        if (state.status == TimerStatus.IDLE) return TimerTransition(state, changed = false)
        return TimerTransition(idleAfter(state))
    }

    private fun clearPlanSummary(state: TimerState): TimerTransition {
        if (state.status != TimerStatus.IDLE || state.planSteps.isEmpty()) {
            return TimerTransition(state, changed = false)
        }
        return TimerTransition(TimerState())
    }

    private fun idleAfter(state: TimerState): TimerState = state.copy(
        status = TimerStatus.IDLE,
        remainingMs = 0L,
        endAtElapsedMs = 0L,
        endAtWallMs = 0L,
        sessionId = "",
        phaseId = "",
        cycleFocusCompleted = 0,
        focusCompletedTotal = 0,
        planSteps = emptyList(),
        planLabel = "",
        planIndex = 0,
        planAutoAdvance = true,
    )

    private fun reconcile(state: TimerState, nowElapsedMs: Long, nowWallMs: Long): TimerTransition {
        if (state.status != TimerStatus.RUNNING) return TimerTransition(state, changed = false)
        if (nowElapsedMs < state.endAtElapsedMs) return TimerTransition(state, changed = false)
        val lateMs = (nowElapsedMs - state.endAtElapsedMs).coerceAtLeast(0L)
        return complete(state, nowElapsedMs, nowWallMs, lateMs)
    }

    private fun recoverAfterBoot(
        state: TimerState,
        nowElapsedMs: Long,
        nowWallMs: Long,
    ): TimerTransition {
        if (state.status != TimerStatus.RUNNING) return TimerTransition(state, changed = false)
        val remainingByWall = state.endAtWallMs - nowWallMs
        if (remainingByWall <= 0L) {
            return complete(state, nowElapsedMs, nowWallMs, -remainingByWall)
        }
        return TimerTransition(
            state.copy(endAtElapsedMs = nowElapsedMs + remainingByWall),
        )
    }

    private fun complete(
        state: TimerState,
        nowElapsedMs: Long,
        nowWallMs: Long,
        lateMs: Long,
    ): TimerTransition {
        val completedPhase = state.phase
        val completedPhaseId = state.phaseId
        val completedDuration = state.totalMs
        val next: TimerState
        val event: String
        val completedRound: Int
        var planLabel: String? = null
        var planStepIndex: Int? = null
        var planStepTotal: Int? = null
        var planStepLabel: String? = null
        var planFinished = false

        when (state.mode) {
            TimerMode.COUNTDOWN -> {
                event = TriggerEvents.COUNTDOWN_COMPLETED
                completedRound = 0
                next = idleAfter(state)
            }

            TimerMode.PLAN -> {
                event = TriggerEvents.PLAN_STEP_COMPLETED
                completedRound = 0
                val total = state.planSteps.size
                val completedIndex = state.planIndex.coerceIn(0, maxOf(total - 1, 0))
                val isLast = total == 0 || completedIndex + 1 >= total
                planLabel = state.planLabel
                planStepIndex = completedIndex + 1
                planStepTotal = total
                planStepLabel = state.planSteps.getOrNull(completedIndex)?.label ?: state.label
                planFinished = isLast
                next = if (isLast) {
                    completedPlanState(state)
                } else {
                    advancePlanStep(state, completedIndex, nowElapsedMs, nowWallMs)
                }
            }

            TimerMode.POMODORO -> {
                event = TriggerEvents.POMODORO_PHASE_COMPLETED
                when (completedPhase) {
                    TimerPhase.FOCUS -> {
                        completedRound = state.focusCompletedTotal + 1
                        val cycleAfter = state.cycleFocusCompleted + 1
                        val longBreakEarned = cycleAfter >= state.plan.roundsBeforeLongBreak
                        val nextPhase = if (longBreakEarned) TimerPhase.LONG_BREAK else TimerPhase.SHORT_BREAK
                        val nextCycle = if (longBreakEarned) 0 else cycleAfter
                        next = advanceAfterCompletion(
                            state = state,
                            nextPhase = nextPhase,
                            nextCycle = nextCycle,
                            completedRound = completedRound,
                            nowElapsedMs = nowElapsedMs,
                            nowWallMs = nowWallMs,
                        )
                    }

                    TimerPhase.SHORT_BREAK, TimerPhase.LONG_BREAK -> {
                        completedRound = state.focusCompletedTotal
                        next = advanceAfterCompletion(
                            state = state,
                            nextPhase = TimerPhase.FOCUS,
                            nextCycle = state.cycleFocusCompleted,
                            completedRound = completedRound,
                            nowElapsedMs = nowElapsedMs,
                            nowWallMs = nowWallMs,
                        )
                    }

                    TimerPhase.COUNTDOWN, TimerPhase.PLAN -> {
                        error("A non-pomodoro phase cannot use pomodoro completion")
                    }
                }
            }
        }

        val completion = CompletionEvent(
            eventId = completedPhaseId,
            sessionId = state.sessionId,
            event = event,
            mode = state.mode,
            phase = completedPhase,
            label = state.label,
            durationMs = completedDuration,
            completedRound = completedRound,
            finishedAtEpochMs = nowWallMs,
            lateMs = lateMs.coerceAtLeast(0L),
            workflowEnabled = state.workflowEnabled,
            planLabel = planLabel,
            planStepIndex = planStepIndex,
            planStepTotal = planStepTotal,
            planStepLabel = planStepLabel,
            planFinished = planFinished,
        )
        return TimerTransition(state = next, completion = completion, changed = true)
    }

    private fun advanceAfterCompletion(
        state: TimerState,
        nextPhase: TimerPhase,
        nextCycle: Int,
        completedRound: Int,
        nowElapsedMs: Long,
        nowWallMs: Long,
    ): TimerState {
        val duration = state.plan.durationFor(nextPhase)
        val autoStart = if (nextPhase.isBreak) state.plan.autoStartBreaks else state.plan.autoStartFocus
        val focusTotal = if (state.phase == TimerPhase.FOCUS) completedRound else state.focusCompletedTotal
        return state.copy(
            status = if (autoStart) TimerStatus.RUNNING else TimerStatus.READY,
            phase = nextPhase,
            totalMs = duration,
            remainingMs = duration,
            endAtElapsedMs = if (autoStart) nowElapsedMs + duration else 0L,
            endAtWallMs = if (autoStart) nowWallMs + duration else 0L,
            phaseId = nextId(),
            cycleFocusCompleted = nextCycle,
            focusCompletedTotal = focusTotal,
        )
    }

    private fun advancePlanStep(
        state: TimerState,
        completedIndex: Int,
        nowElapsedMs: Long,
        nowWallMs: Long,
    ): TimerState {
        val nextIndex = (completedIndex + 1).coerceAtMost(state.planSteps.lastIndex)
        val nextStep = state.planSteps[nextIndex]
        val autoStart = state.planAutoAdvance
        return state.copy(
            status = if (autoStart) TimerStatus.RUNNING else TimerStatus.READY,
            label = nextStep.label,
            totalMs = nextStep.durationMs,
            remainingMs = nextStep.durationMs,
            endAtElapsedMs = if (autoStart) nowElapsedMs + nextStep.durationMs else 0L,
            endAtWallMs = if (autoStart) nowWallMs + nextStep.durationMs else 0L,
            phaseId = nextId(),
            planIndex = nextIndex,
        )
    }

    private fun completedPlanState(state: TimerState): TimerState = state.copy(
        status = TimerStatus.IDLE,
        totalMs = 0L,
        remainingMs = 0L,
        endAtElapsedMs = 0L,
        endAtWallMs = 0L,
        sessionId = "",
        phaseId = "",
        cycleFocusCompleted = 0,
        focusCompletedTotal = 0,
        planIndex = state.planSteps.size,
    )
}
