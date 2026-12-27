package com.focusisle.timer

import com.focusisle.timer.core.CommandError
import com.focusisle.timer.core.TimeSource
import com.focusisle.timer.core.TimerCommand
import com.focusisle.timer.core.TimerController
import com.focusisle.timer.core.TimerEffects
import com.focusisle.timer.core.TriggerDispatch
import com.focusisle.timer.core.TriggerDispatchResult
import com.focusisle.timer.data.AppSettings
import com.focusisle.timer.data.AppSnapshot
import com.focusisle.timer.data.CompletionEvent
import com.focusisle.timer.data.InMemorySnapshotStorage
import com.focusisle.timer.data.PlanStep
import com.focusisle.timer.data.PomodoroPlan
import com.focusisle.timer.data.TimerMode
import com.focusisle.timer.data.TimerPhase
import com.focusisle.timer.data.TimerState
import com.focusisle.timer.data.TimerStatus
import com.focusisle.timer.data.TriggerEvents
import com.focusisle.timer.data.TriggerStatus
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class TimerControllerTest {
    private class FakeTime : TimeSource {
        var elapsed = 1_000L
        var wall = 1_700_000_000_000L
        var boot = 1
        override fun elapsedRealtime(): Long = elapsed
        override fun currentTimeMillis(): Long = wall
        override fun bootMarker(): Int = boot
        override fun zoneId(): ZoneId = ZoneId.of("UTC")
    }

    private class FakeEffects : TimerEffects {
        val dispatches = mutableListOf<TriggerDispatch>()
        val completions = mutableListOf<CompletionEvent>()
        val stateChanges = mutableListOf<Pair<TimerState, TimerState>>()
        var nextDispatchResult = TriggerDispatchResult(TriggerStatus.SENT, "test receiver accepted")

        override fun onStateChanged(previous: TimerState, next: TimerState, settings: AppSettings) {
            stateChanges += previous to next
        }

        override fun onSettingsChanged(settings: AppSettings) = Unit

        override fun onCompletion(event: CompletionEvent, settings: AppSettings) {
            completions += event
        }

        override suspend fun dispatchOperit(
            settings: AppSettings,
            dispatch: TriggerDispatch,
        ): TriggerDispatchResult {
            dispatches += dispatch
            return nextDispatchResult
        }
    }

    private fun controller(
        storage: InMemorySnapshotStorage = InMemorySnapshotStorage(),
        time: FakeTime = FakeTime(),
        effects: FakeEffects = FakeEffects(),
    ): Triple<TimerController, InMemorySnapshotStorage, FakeEffects> {
        var id = 0
        val c = TimerController(
            storage = storage,
            effects = effects,
            time = time,
            idFactory = { "generated-${++id}" },
        )
        return Triple(c, storage, effects)
    }

    @Test
    fun countdownCompletesExactlyOnceAndTriggersOnce() = runTest {
        val time = FakeTime()
        val (c, storage, effects) = controller(time = time)
        c.initialize()
        val started = c.execute(TimerCommand.StartCountdown(60_000L, "阅读"))
        assertTrue(started.ok)
        assertEquals(TimerStatus.RUNNING, c.state.value.status)
        assertEquals(60_000L, c.state.value.remainingAt(time.elapsed))

        time.elapsed += 60_000L
        time.wall += 60_000L
        assertTrue(c.reconcileNow().ok)
        assertEquals(TimerStatus.IDLE, c.state.value.status)
        assertEquals(1, effects.completions.size)
        assertEquals(1, effects.dispatches.size)
        val dispatch = effects.dispatches.single()
        assertEquals("com.ai.assistance.operit", dispatch.packageName)
        assertEquals(
            "com.ai.assistance.operit.integrations.tasker.WorkflowTaskerReceiver",
            dispatch.receiverClass,
        )
        assertEquals(AppSettings.DEFAULT_TRIGGER_ACTION, dispatch.action)
        assertEquals(TriggerEvents.COUNTDOWN_COMPLETED, dispatch.extras["event"])
        assertEquals("countdown", dispatch.extras["mode"])
        assertEquals("阅读", dispatch.extras["label"])
        assertEquals(60, dispatch.extras["duration_seconds"]?.toInt())
        assertEquals(TriggerStatus.SENT, c.triggerLog.value.first().status)
        assertEquals(1, c.stats.value.countdownsCompletedToday)
        assertEquals(1, c.stats.value.countdownsCompletedLifetime)

        c.reconcileNow()
        c.reconcileNow()
        assertEquals(1, effects.completions.size)
        assertEquals(1, effects.dispatches.size)

        // A cold controller reading the same snapshot must not finish or trigger again.
        val (cold, _, coldEffects) = controller(storage = storage, time = time)
        cold.initialize()
        assertEquals(TimerStatus.IDLE, cold.state.value.status)
        assertTrue(coldEffects.dispatches.isEmpty())
    }

    @Test
    fun startWhileActiveConflictsUnlessReplaceIsExplicit() = runTest {
        val (c, _, effects) = controller()
        c.initialize()
        assertTrue(c.execute(TimerCommand.StartCountdown(120_000L, "旧任务")).ok)
        val busy = c.execute(TimerCommand.StartCountdown(60_000L, "新任务"))
        assertFalse(busy.ok)
        assertEquals(CommandError.BUSY, busy.error)
        assertEquals("旧任务", c.state.value.label)

        val replaced = c.execute(TimerCommand.StartCountdown(60_000L, "新任务", replace = true))
        assertTrue(replaced.ok)
        assertEquals("新任务", c.state.value.label)
        assertEquals(60_000L, c.state.value.totalMs)
        assertTrue(effects.dispatches.isEmpty())
        assertTrue(effects.completions.isEmpty())
    }

    @Test
    fun pomodoroTransitionsAndWorkflowEventsFollowEngineRules() = runTest {
        val time = FakeTime()
        val (c, _, effects) = controller(time = time)
        c.initialize()
        val plan = PomodoroPlan(
            focusMs = 60_000L,
            shortBreakMs = 60_000L,
            longBreakMs = 120_000L,
            roundsBeforeLongBreak = 2,
            autoStartBreaks = false,
            autoStartFocus = false,
        )
        assertTrue(c.execute(TimerCommand.StartPomodoro(plan, "写方案")).ok)
        fun advance(ms: Long) {
            time.elapsed += ms
            time.wall += ms
        }
        advance(60_000L)
        c.reconcileNow()
        assertEquals(TimerPhase.SHORT_BREAK, c.state.value.phase)
        assertEquals(TimerStatus.READY, c.state.value.status)
        assertEquals(1, effects.dispatches.size)
        assertEquals("focus", effects.dispatches.last().extras["phase"])
        assertEquals("1", effects.dispatches.last().extras["completed_round"])
        assertEquals(1, c.stats.value.focusRoundsCompletedToday)
        assertEquals(60L, c.stats.value.focusSecondsToday)

        // A ready phase is not running, so time alone must not complete or trigger it.
        advance(600_000L)
        c.reconcileNow()
        assertEquals(1, effects.dispatches.size)
        assertEquals(TimerStatus.READY, c.state.value.status)

        assertTrue(c.execute(TimerCommand.Resume).ok)
        assertEquals(TimerStatus.RUNNING, c.state.value.status)
        advance(60_000L)
        c.reconcileNow()
        assertEquals(TimerStatus.READY, c.state.value.status)
        assertEquals(TimerPhase.FOCUS, c.state.value.phase)
        assertEquals(2, effects.dispatches.size)
        assertEquals("short_break", effects.dispatches.last().extras["phase"])
        assertTrue(c.execute(TimerCommand.Resume).ok)
        advance(60_000L)
        c.reconcileNow()
        assertEquals(TimerPhase.LONG_BREAK, c.state.value.phase)
        assertEquals(TimerStatus.READY, c.state.value.status)
        assertEquals("long_break", c.state.value.phase.wire)
        assertEquals(3, effects.dispatches.size)
        assertTrue(c.execute(TimerCommand.Skip).ok)
        assertEquals(TimerPhase.FOCUS, c.state.value.phase)
        assertEquals(TimerStatus.READY, c.state.value.status)
        assertEquals(3, effects.dispatches.size)
        assertTrue(c.execute(TimerCommand.Stop).ok)
        assertEquals(TimerStatus.IDLE, c.state.value.status)
        assertEquals(3, effects.dispatches.size)
    }

    @Test
    fun globalAndPerSessionSwitchesSuppressOnlyTheWorkflowDispatch() = runTest {
        val time = FakeTime()
        val (c, _, effects) = controller(time = time)
        c.initialize()
        assertTrue(c.updateSettings { it.copy(operitTriggerEnabled = false) }.ok)
        c.execute(TimerCommand.StartCountdown(10_000L, "静默"))
        time.elapsed += 10_000L
        time.wall += 10_000L
        c.reconcileNow()
        assertTrue(effects.dispatches.isEmpty())
        assertEquals(1, effects.completions.size)
        assertTrue(c.triggerLog.value.isEmpty())

        assertTrue(c.updateSettings { it.copy(operitTriggerEnabled = true) }.ok)
        c.execute(TimerCommand.StartCountdown(10_000L, "不触发", workflowEnabled = false))
        time.elapsed += 10_000L
        time.wall += 10_000L
        c.reconcileNow()
        assertTrue(effects.dispatches.isEmpty())
        assertEquals(2, effects.completions.size)
    }

    @Test
    fun missingOperitIsRecordedWithoutBreakingCompletion() = runTest {
        val time = FakeTime()
        val (c, _, effects) = controller(time = time)
        effects.nextDispatchResult = TriggerDispatchResult(TriggerStatus.SKIPPED_NOT_INSTALLED, "")
        c.initialize()
        c.execute(TimerCommand.StartCountdown(10_000L, "阅读"))
        time.elapsed += 10_000L
        time.wall += 10_000L
        val result = c.reconcileNow()
        assertTrue(result.ok)
        assertEquals(TimerStatus.IDLE, c.state.value.status)
        assertEquals(1, effects.dispatches.size)
        assertEquals(TriggerStatus.SKIPPED_NOT_INSTALLED, c.triggerLog.value.first().status)
        assertEquals("未安装 Operit，本次未发送", c.triggerLog.value.first().detail)
    }

    @Test
    fun runningTimerSurvivesProcessRestartWithoutTriggeringEarly() = runTest {
        val time = FakeTime()
        val storage = InMemorySnapshotStorage()
        val first = TimerController(storage, FakeEffects(), time)
        first.initialize()
        first.execute(TimerCommand.StartCountdown(30_000L, "保留"))
        time.elapsed += 10_000L
        time.wall += 10_000L

        val effects2 = FakeEffects()
        val second = TimerController(storage, effects2, time)
        second.initialize()
        assertEquals(TimerStatus.RUNNING, second.state.value.status)
        assertEquals("保留", second.state.value.label)
        assertEquals(20_000L, second.state.value.remainingAt(time.elapsed))
        assertTrue(effects2.dispatches.isEmpty())

        time.elapsed += 20_000L
        time.wall += 20_000L
        second.reconcileNow()
        assertEquals(1, effects2.dispatches.size)
        assertEquals("保留", effects2.dispatches.single().extras["label"])
    }

    @Test
    fun timerThatExpiresWhilePoweredOffCompletesOnceOnBoot() = runTest {
        val time = FakeTime()
        val storage = InMemorySnapshotStorage()
        val first = TimerController(storage, FakeEffects(), time)
        first.initialize()
        first.execute(TimerCommand.StartCountdown(60_000L, "跨重启"))

        // New boot: elapsedRealtime resets, wall clock moved past the stored deadline.
        time.boot = 2
        time.elapsed = 500L
        time.wall += 75_000L
        val bootEffects = FakeEffects()
        val booted = TimerController(storage, bootEffects, time)
        booted.initialize()
        assertEquals(TimerStatus.IDLE, booted.state.value.status)
        assertEquals(1, bootEffects.dispatches.size)
        assertEquals("15000", bootEffects.dispatches.single().extras["late_ms"])
        assertEquals(1, booted.stats.value.countdownsCompletedToday)
        val marker = storage.read()?.lastBootMarker
        assertEquals(2, marker)

        val another = TimerController(storage, FakeEffects(), time)
        another.initialize()
        assertTrue(booted.triggerLog.value.first().status == TriggerStatus.SENT)
    }

    @Test
    fun rebootReanchorsMonotonicDeadlineWhenTimeRemains() = runTest {
        val time = FakeTime()
        val storage = InMemorySnapshotStorage()
        val first = TimerController(storage, FakeEffects(), time)
        first.initialize()
        first.execute(TimerCommand.StartCountdown(60_000L, "重启继续"))
        time.boot = 3
        time.elapsed = 1_000L
        time.wall += 40_000L
        val effects = FakeEffects()
        val booted = TimerController(storage, effects, time)
        booted.initialize()
        assertEquals(TimerStatus.RUNNING, booted.state.value.status)
        assertEquals(20_000L, booted.state.value.remainingAt(1_000L))
        assertEquals(21_000L, booted.state.value.endAtElapsedMs)
        assertTrue(effects.dispatches.isEmpty())
    }

    @Test
    fun invalidSettingsAndCommandsAreRejected() = runTest {
        val (c, _, _) = controller()
        c.initialize()
        val badPort = c.updateSettings { it.copy(bridgePort = 80) }
        assertFalse(badPort.ok)
        assertEquals(CommandError.INVALID_ARGUMENT, badPort.error)
        val badPlan = c.execute(TimerCommand.StartPomodoro(PomodoroPlan(focusMs = 30_000L), "坏计划"))
        assertFalse(badPlan.ok)
        assertEquals(CommandError.INVALID_ARGUMENT, badPlan.error)
        val tooLong = c.execute(TimerCommand.StartCountdown(86_401_000L, "太久"))
        assertFalse(tooLong.ok)
        assertEquals(CommandError.INVALID_ARGUMENT, tooLong.error)
        val pauseIdle = c.execute(TimerCommand.Pause)
        assertEquals(CommandError.INVALID_STATE, pauseIdle.error)
        assertTrue(c.execute(TimerCommand.Stop).ok)
        assertEquals(TimerStatus.IDLE, c.state.value.status)
        assertNotNull(c.state.value)
        assertNull(c.triggerLog.value.firstOrNull())
    }

    @Test
    fun testTriggerBypassesEventSwitchesAndLogsResult() = runTest {
        val (c, _, effects) = controller()
        c.initialize()
        c.updateSettings { it.copy(operitTriggerEnabled = false, triggerOnCountdown = false) }
        val result = c.sendTestTrigger()
        assertTrue(result.ok)
        assertEquals(1, effects.dispatches.size)
        assertEquals("test", effects.dispatches.single().extras["event"])
        assertEquals(TriggerStatus.SENT, c.triggerLog.value.first().status)
        assertEquals(TriggerEvents.TEST, c.triggerLog.value.first().event)
        assertNotNull(result.message)
    }

    @Test
    fun planAutoAdvancesDispatchesEachStepOnceAndPersistsSummary() = runTest {
        val time = FakeTime()
        val (c, storage, effects) = controller(time = time)
        c.initialize()
        val result = c.execute(
            TimerCommand.StartPlan(
                planLabel = "今晚计划",
                steps = listOf(PlanStep("阅读", 10_000L), PlanStep("写作", 20_000L)),
                autoAdvance = true,
            ),
        )
        assertTrue(result.ok)
        assertEquals(TimerMode.PLAN, c.state.value.mode)
        assertEquals(TimerPhase.PLAN, c.state.value.phase)
        assertEquals("阅读", c.state.value.label)
        assertEquals("今晚计划", c.state.value.planLabel)
        assertEquals(0, c.state.value.planIndex)
        assertEquals(2, c.state.value.planSteps.size)
        assertEquals(TimerStatus.RUNNING, c.state.value.status)

        time.elapsed += 10_000L
        time.wall += 10_000L
        assertTrue(c.reconcileNow().ok)
        assertEquals(TimerStatus.RUNNING, c.state.value.status)
        assertEquals("写作", c.state.value.label)
        assertEquals(1, c.state.value.planIndex)
        assertEquals(20_000L, c.state.value.totalMs)
        assertEquals(1, effects.dispatches.size)
        val first = effects.dispatches.single()
        assertEquals("plan_step_completed", first.extras["event"])
        assertEquals("plan", first.extras["mode"])
        assertEquals("plan", first.extras["phase"])
        assertEquals("阅读", first.extras["label"])
        assertEquals("10", first.extras["duration_seconds"])
        assertEquals("0", first.extras["completed_round"])
        assertEquals("阅读", first.extras["step_label"])
        assertEquals("1", first.extras["step_index"])
        assertEquals("2", first.extras["step_total"])
        assertEquals("今晚计划", first.extras["plan_label"])
        assertEquals("false", first.extras["plan_finished"])
        assertEquals(1, effects.completions.size)
        assertEquals(TimerPhase.PLAN, effects.completions.single().phase)
        assertEquals(0, c.stats.value.countdownsCompletedToday)
        assertEquals(0, c.stats.value.focusRoundsCompletedToday)

        c.reconcileNow()
        assertEquals(1, effects.dispatches.size)

        time.elapsed += 20_000L
        time.wall += 20_000L
        assertTrue(c.reconcileNow().ok)
        assertEquals(TimerStatus.IDLE, c.state.value.status)
        assertEquals("今晚计划", c.state.value.planLabel)
        assertEquals(2, c.state.value.planIndex)
        assertEquals(2, c.state.value.planSteps.size)
        assertTrue(c.state.value.sessionId.isEmpty())
        assertEquals(2, effects.dispatches.size)
        val last = effects.dispatches.last()
        assertEquals("2", last.extras["step_index"])
        assertEquals("写作", last.extras["step_label"])
        assertEquals("true", last.extras["plan_finished"])
        assertEquals("20", last.extras["duration_seconds"])
        assertEquals(2, effects.completions.size)

        val (cold, _, coldEffects) = controller(storage = storage, time = time)
        cold.initialize()
        assertEquals(TimerStatus.IDLE, cold.state.value.status)
        assertEquals(2, cold.state.value.planIndex)
        assertTrue(coldEffects.dispatches.isEmpty())
    }

    @Test
    fun planCanHoldBetweenStepsAndStopPlanClearsItWithoutTrigger() = runTest {
        val time = FakeTime()
        val (c, _, effects) = controller(time = time)
        c.initialize()
        assertTrue(
            c.execute(
                TimerCommand.StartPlan(
                    planLabel = "等待模式",
                    steps = listOf(PlanStep("A", 10_000L), PlanStep("B", 5_000L)),
                    autoAdvance = false,
                ),
            ).ok,
        )
        time.elapsed += 10_000L
        time.wall += 10_000L
        c.reconcileNow()
        assertEquals(TimerStatus.READY, c.state.value.status)
        assertEquals(1, c.state.value.planIndex)
        assertEquals("B", c.state.value.label)
        assertEquals(5_000L, c.state.value.remainingMs)
        assertEquals(1, effects.dispatches.size)
        assertEquals("false", effects.dispatches.single().extras["plan_finished"])

        time.elapsed += 100_000L
        time.wall += 100_000L
        c.reconcileNow()
        assertEquals(TimerStatus.READY, c.state.value.status)
        assertEquals(1, effects.dispatches.size)

        assertTrue(c.execute(TimerCommand.Resume).ok)
        assertEquals(TimerStatus.RUNNING, c.state.value.status)
        assertEquals(5_000L, c.state.value.remainingMs)
        time.elapsed += 5_000L
        time.wall += 5_000L
        c.reconcileNow()
        assertEquals(TimerStatus.IDLE, c.state.value.status)
        assertEquals(2, c.state.value.planIndex)
        assertEquals(2, effects.dispatches.size)
        assertEquals("true", effects.dispatches.last().extras["plan_finished"])
        assertEquals("5", effects.dispatches.last().extras["duration_seconds"])

        assertTrue(c.execute(TimerCommand.StopPlan).ok)
        assertTrue(c.state.value.planSteps.isEmpty())
        assertEquals(TimerStatus.IDLE, c.state.value.status)
        assertEquals(2, effects.dispatches.size)

        // stop_plan on an active plan clears the whole queue without an event.
        assertTrue(
            c.execute(
                TimerCommand.StartPlan(
                    planLabel = "Active hold",
                    steps = listOf(PlanStep("X", 30_000L), PlanStep("Y", 30_000L)),
                    autoAdvance = true,
                ),
            ).ok,
        )
        val stopped = c.execute(TimerCommand.StopPlan)
        assertTrue(stopped.ok)
        assertEquals(TimerStatus.IDLE, c.state.value.status)
        assertTrue(c.state.value.planSteps.isEmpty())
        assertEquals(2, effects.dispatches.size)
        assertEquals(2, effects.completions.size)

        // stop is idempotent when nothing is running and does not stop a non-plan timer via stop_plan.
        assertTrue(c.execute(TimerCommand.StopPlan).ok)
        assertTrue(c.execute(TimerCommand.StartCountdown(60_000L, "普通倒计时")).ok)
        val wrongPlanStop = c.execute(TimerCommand.StopPlan)
        assertFalse(wrongPlanStop.ok)
        assertEquals(CommandError.INVALID_STATE, wrongPlanStop.error)
        assertEquals(TimerMode.COUNTDOWN, c.state.value.mode)
        assertEquals(TimerStatus.RUNNING, c.state.value.status)
    }

    @Test
    fun startPlanValidatesStepsConflictsAndSanitizesLabels() = runTest {
        val time = FakeTime()
        val (c, _, _) = controller(time = time)
        c.initialize()
        val empty = c.execute(TimerCommand.StartPlan("Empty", emptyList()))
        assertEquals(CommandError.INVALID_ARGUMENT, empty.error)
        val tooMany = c.execute(
            TimerCommand.StartPlan("Too many", (1..21).map { PlanStep("S$it", 1_000L) }),
        )
        assertEquals(CommandError.INVALID_ARGUMENT, tooMany.error)
        val tooShort = c.execute(TimerCommand.StartPlan("Short", listOf(PlanStep("A", 500L))))
        assertEquals(CommandError.INVALID_ARGUMENT, tooShort.error)
        val tooLong = c.execute(
            TimerCommand.StartPlan("Long", listOf(PlanStep("A", 86_401_000L))),
        )
        assertEquals(CommandError.INVALID_ARGUMENT, tooLong.error)
        val notWholeSecond = c.execute(TimerCommand.StartPlan("Fraction", listOf(PlanStep("A", 1_500L))))
        assertEquals(CommandError.INVALID_ARGUMENT, notWholeSecond.error)

        assertTrue(c.execute(TimerCommand.StartCountdown(60_000L, "先来的")).ok)
        val busy = c.execute(TimerCommand.StartPlan("Plan", listOf(PlanStep("A", 5_000L))))
        assertEquals(CommandError.BUSY, busy.error)
        val replaced = c.execute(
            TimerCommand.StartPlan(
                planLabel = "   ",
                steps = listOf(PlanStep("   ", 5_000L), PlanStep("  第二   步  ", 6_000L)),
                autoAdvance = true,
                replace = true,
            ),
        )
        assertTrue(replaced.ok)
        assertEquals("计划队列", c.state.value.planLabel)
        assertEquals("步骤 1", c.state.value.planSteps[0].label)
        assertEquals("第二 步", c.state.value.planSteps[1].label)
        assertEquals("步骤 1", c.state.value.label)
        assertEquals(TimerMode.PLAN, c.state.value.mode)
        // READY/PAUSED/RUNNING all count as active for replacement protection.
        time.elapsed += 5_000L
        time.wall += 5_000L
        c.reconcileNow()
        assertEquals(TimerStatus.RUNNING, c.state.value.status)
        val busyPlan = c.execute(TimerCommand.StartPlan("Another", listOf(PlanStep("B", 5_000L))))
        assertEquals(CommandError.BUSY, busyPlan.error)
    }
}
