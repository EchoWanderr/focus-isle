package com.focusisle.timer.core

import com.focusisle.timer.data.AppSettings
import com.focusisle.timer.data.AppSnapshot
import com.focusisle.timer.data.CompletionEvent
import com.focusisle.timer.data.PlanStep
import com.focusisle.timer.data.PomodoroPlan
import com.focusisle.timer.data.SnapshotStorage
import com.focusisle.timer.data.TimerMode
import com.focusisle.timer.data.TimerPhase
import com.focusisle.timer.data.TimerState
import com.focusisle.timer.data.TimerStatus
import com.focusisle.timer.data.TriggerEvents
import com.focusisle.timer.data.TriggerLogEntry
import com.focusisle.timer.data.TriggerStatus
import com.focusisle.timer.data.UsageStats
import com.focusisle.timer.domain.TimerEngine
import com.focusisle.timer.domain.TimerIntent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.util.UUID

/**
 * Single command gateway for the UI, notification actions, alarms and the Operit loopback bridge.
 * Every mutation is serialized and persisted before notifications or broadcasts are sent.
 */
class TimerController(
    private val storage: SnapshotStorage,
    private val effects: TimerEffects,
    private val time: TimeSource,
    private val engine: TimerEngine = TimerEngine(),
    private val idFactory: () -> String = { UUID.randomUUID().toString() },
) {
    private val mutex = Mutex()
    private var initialized = false
    private var snapshot = AppSnapshot()

    private val _state = MutableStateFlow(TimerState())
    val state: StateFlow<TimerState> = _state.asStateFlow()

    private val _settings = MutableStateFlow(AppSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private val _stats = MutableStateFlow(UsageStats())
    val stats: StateFlow<UsageStats> = _stats.asStateFlow()

    private val _triggerLog = MutableStateFlow<List<TriggerLogEntry>>(emptyList())
    val triggerLog: StateFlow<List<TriggerLogEntry>> = _triggerLog.asStateFlow()

    private val _ready = MutableStateFlow(false)
    val ready: StateFlow<Boolean> = _ready.asStateFlow()

    suspend fun initialize() {
        mutex.withLock { ensureInitializedLocked() }
    }

    suspend fun execute(command: TimerCommand): CommandResult = mutex.withLock {
        try {
            ensureInitializedLocked()
            reconcileDueLocked()
            executeCommandLocked(command)
        } catch (failure: Exception) {
            CommandResult.failure(CommandError.STORAGE, "保存计时状态失败：${failure.message ?: "未知错误"}", snapshot.state)
        }
    }

    /** Called by the exact alarm receiver and when the app returns to the foreground. */
    suspend fun reconcileNow(): CommandResult = mutex.withLock {
        try {
            ensureInitializedLocked()
            reconcileDueLocked()
            CommandResult.success(snapshot.state)
        } catch (failure: Exception) {
            CommandResult.failure(CommandError.STORAGE, "结算计时失败：${failure.message ?: "未知错误"}", snapshot.state)
        }
    }

    /** Re-synchronizes alarm, notification service and bridge after boot or package replacement. */
    suspend fun refreshSystemBindings(): CommandResult = mutex.withLock {
        try {
            ensureInitializedLocked()
            reconcileDueLocked()
            effects.onSettingsChanged(snapshot.settings)
            effects.onStateChanged(snapshot.state, snapshot.state, snapshot.settings)
            CommandResult.success(snapshot.state)
        } catch (failure: Exception) {
            CommandResult.failure(CommandError.STORAGE, "同步系统状态失败：${failure.message ?: "未知错误"}", snapshot.state)
        }
    }

    suspend fun updateSettings(transform: (AppSettings) -> AppSettings): CommandResult = mutex.withLock {
        try {
            ensureInitializedLocked()
            val candidate = transform(snapshot.settings)
            val error = validateSettings(candidate)
            if (error != null) {
                return@withLock CommandResult.failure(CommandError.INVALID_ARGUMENT, error, snapshot.state)
            }
            val sanitized = candidate.copy(
                countdownLabel = cleanLabel(candidate.countdownLabel, AppSettings().countdownLabel),
                pomodoroLabel = cleanLabel(candidate.pomodoroLabel, AppSettings().pomodoroLabel),
                operitPackage = candidate.operitPackage.trim(),
                operitReceiver = candidate.operitReceiver.trim(),
                triggerAction = candidate.triggerAction.trim(),
            )
            if (sanitized == snapshot.settings) {
                return@withLock CommandResult.success(snapshot.state, "设置未变化")
            }
            val next = snapshot.copy(settings = sanitized)
            storage.write(next)
            applySnapshot(next)
            effects.onSettingsChanged(sanitized)
            effects.onStateChanged(snapshot.state, snapshot.state, sanitized)
            CommandResult.success(snapshot.state, "设置已保存")
        } catch (failure: Exception) {
            CommandResult.failure(CommandError.STORAGE, "保存设置失败：${failure.message ?: "未知错误"}", snapshot.state)
        }
    }

    suspend fun sendTestTrigger(): CommandResult = mutex.withLock {
        try {
            ensureInitializedLocked()
            val now = time.currentTimeMillis()
            val logId = idFactory()
            val extras = TriggerPlanner.testExtras(logId, now)
            val entry = TriggerLogEntry(
                id = logId,
                timestampMs = now,
                event = TriggerEvents.TEST,
                action = snapshot.settings.triggerAction.trim(),
                targetPackage = snapshot.settings.operitPackage.trim(),
                requestId = logId,
                summary = TriggerPlanner.testSummary(),
                status = TriggerStatus.SENDING,
                detail = TriggerPlanner.sendingDetail(),
            )
            val pending = snapshot.copy(triggerLog = (listOf(entry) + snapshot.triggerLog).take(MAX_LOG_ENTRIES))
            storage.write(pending)
            applySnapshot(pending)
            val result = dispatchSafely(snapshot.settings, buildDispatch(snapshot.settings, logId, extras))
            finalizeTriggerLog(logId, result)
            val label = when (result.status) {
                TriggerStatus.SENT -> "测试事件已发送"
                TriggerStatus.SKIPPED_NOT_INSTALLED -> "未安装 Operit，测试事件未发送"
                TriggerStatus.SKIPPED_RECEIVER_MISSING -> "未找到 Operit 工作流接收器"
                else -> "测试事件发送失败"
            }
            CommandResult.success(snapshot.state, "$label · ${TriggerPlanner.finalDetail(result)}")
        } catch (failure: Exception) {
            CommandResult.failure(CommandError.STORAGE, "发送测试事件失败：${failure.message ?: "未知错误"}", snapshot.state)
        }
    }

    private suspend fun ensureInitializedLocked() {
        if (initialized) return
        val stored = runCatching { storage.read() }.getOrNull()
        val nowBoot = time.bootMarker()
        val nowElapsed = time.elapsedRealtime()
        val nowWall = time.currentTimeMillis()
        if (stored == null) {
            val fresh = AppSnapshot(lastBootMarker = nowBoot)
            storage.write(fresh)
            applySnapshot(fresh)
        } else {
            val base = stored.copy(lastBootMarker = nowBoot)
            val bootChanged = stored.lastBootMarker != 0 && stored.lastBootMarker != nowBoot
            val intent = if (bootChanged) TimerIntent.RecoverAfterBoot else TimerIntent.Reconcile
            val transition = engine.reduce(base.state, intent, nowElapsed, nowWall)
            if (transition.completion != null) {
                finishCompletionLocked(base, transition.state, transition.completion, base.settings)
            } else if (transition.state != stored.state || base != stored) {
                val next = base.copy(state = transition.state)
                storage.write(next)
                applySnapshot(next)
            } else {
                applySnapshot(base)
            }
        }
        initialized = true
        _ready.value = true
        effects.onSettingsChanged(snapshot.settings)
        effects.onStateChanged(snapshot.state, snapshot.state, snapshot.settings)
    }

    private suspend fun reconcileDueLocked() {
        val transition = engine.reduce(
            snapshot.state,
            TimerIntent.Reconcile,
            time.elapsedRealtime(),
            time.currentTimeMillis(),
        )
        if (transition.completion != null) {
            finishCompletionLocked(snapshot, transition.state, transition.completion, snapshot.settings)
        }
    }

    private suspend fun executeCommandLocked(command: TimerCommand): CommandResult {
        val current = snapshot.state

        if (command is TimerCommand.StartCountdown ||
            command is TimerCommand.StartPomodoro ||
            command is TimerCommand.StartPlan
        ) {
            if (current.status != TimerStatus.IDLE) {
                val replace = when (command) {
                    is TimerCommand.StartCountdown -> command.replace
                    is TimerCommand.StartPomodoro -> command.replace
                    is TimerCommand.StartPlan -> command.replace
                    else -> false
                }
                if (!replace) {
                    return CommandResult.failure(CommandError.BUSY, "已有计时正在进行", current)
                }
            }
        }

        val intent: TimerIntent = when (command) {
            is TimerCommand.StartCountdown -> {
                if (command.durationMs < 1000L || command.durationMs > MAX_COUNTDOWN_MS) {
                    return CommandResult.failure(CommandError.INVALID_ARGUMENT, "倒计时时长必须在 1 秒到 24 小时之间", current)
                }
                if (command.durationMs % 1000L != 0L) {
                    return CommandResult.failure(CommandError.INVALID_ARGUMENT, "倒计时时长必须是整秒", current)
                }
                TimerIntent.StartCountdown(
                    durationMs = command.durationMs,
                    label = cleanLabel(command.label, snapshot.settings.countdownLabel),
                    workflowEnabled = command.workflowEnabled,
                )
            }

            is TimerCommand.StartPomodoro -> {
                validatePlan(command.plan)?.let {
                    return CommandResult.failure(CommandError.INVALID_ARGUMENT, it, current)
                }
                TimerIntent.StartPomodoro(
                    plan = command.plan,
                    label = cleanLabel(command.label, snapshot.settings.pomodoroLabel),
                    workflowEnabled = command.workflowEnabled,
                )
            }

            is TimerCommand.StartPlan -> {
                if (command.steps.isEmpty() || command.steps.size > MAX_PLAN_STEPS) {
                    return CommandResult.failure(
                        CommandError.INVALID_ARGUMENT,
                        "计划队列必须包含 1 到 $MAX_PLAN_STEPS 步",
                        current,
                    )
                }
                val cleanedSteps = ArrayList<PlanStep>(command.steps.size)
                command.steps.forEachIndexed { index, step ->
                    if (step.durationMs < 1000L ||
                        step.durationMs > MAX_COUNTDOWN_MS ||
                        step.durationMs % 1000L != 0L
                    ) {
                        return CommandResult.failure(
                            CommandError.INVALID_ARGUMENT,
                            "第 ${index + 1} 步的时长必须在 1 秒到 24 小时之间，且为整秒数",
                            current,
                        )
                    }
                    cleanedSteps += PlanStep(
                        label = cleanLabel(step.label, "步骤 ${index + 1}"),
                        durationMs = step.durationMs,
                    )
                }
                TimerIntent.StartPlan(
                    planLabel = cleanLabel(command.planLabel, "计划队列"),
                    steps = cleanedSteps,
                    autoAdvance = command.autoAdvance,
                    workflowEnabled = command.workflowEnabled,
                )
            }

            TimerCommand.Pause -> TimerIntent.Pause
            TimerCommand.Resume -> TimerIntent.Resume
            TimerCommand.Skip -> {
                if (current.status == TimerStatus.IDLE) {
                    return CommandResult.failure(CommandError.INVALID_STATE, "当前没有进行中的番茄钟", current)
                }
                if (current.mode != TimerMode.POMODORO) {
                    return CommandResult.failure(CommandError.UNSUPPORTED, "只有番茄钟支持跳过阶段", current)
                }
                TimerIntent.Skip
            }

            TimerCommand.Stop -> TimerIntent.Stop
            TimerCommand.StopPlan -> when {
                current.status == TimerStatus.IDLE && current.planSteps.isNotEmpty() -> TimerIntent.ClearPlanSummary
                current.status == TimerStatus.IDLE -> {
                    return CommandResult.success(current, "当前没有进行中的计划")
                }
                current.mode == TimerMode.PLAN -> TimerIntent.Stop
                else -> {
                    return CommandResult.failure(
                        CommandError.INVALID_STATE,
                        "当前进行的是${current.mode.displayName}，不是计划队列",
                        current,
                    )
                }
            }
        }

        val transition = engine.reduce(current, intent, time.elapsedRealtime(), time.currentTimeMillis())
        if (!transition.changed) {
            return when (command) {
                TimerCommand.Pause -> if (current.status == TimerStatus.PAUSED) {
                    CommandResult.success(current, "计时已经暂停")
                } else {
                    CommandResult.failure(CommandError.INVALID_STATE, "当前状态不能暂停", current)
                }

                TimerCommand.Resume -> if (current.status == TimerStatus.RUNNING) {
                    CommandResult.success(current, "计时已在运行")
                } else {
                    CommandResult.failure(CommandError.INVALID_STATE, "当前没有可继续的计时", current)
                }

                TimerCommand.Stop -> CommandResult.success(current, "计时已经停止")
                TimerCommand.StopPlan -> CommandResult.success(current, "当前没有进行中的计划")
                else -> CommandResult.failure(CommandError.INVALID_STATE, "当前状态不允许这个操作", current)
            }
        }

        val next = snapshot.copy(state = transition.state)
        storage.write(next)
        applySnapshot(next)
        effects.onStateChanged(current, snapshot.state, snapshot.settings)
        return CommandResult.success(snapshot.state, commandSuccessMessage(command))
    }

    private suspend fun finishCompletionLocked(
        base: AppSnapshot,
        nextState: TimerState,
        event: CompletionEvent,
        settings: AppSettings,
    ) {
        var next = base.copy(
            state = nextState,
            stats = updateStats(base.stats, event),
        )
        var dispatch: TriggerDispatch? = null
        if (TriggerPlanner.shouldDispatch(event, settings)) {
            val logId = idFactory()
            val extras = TriggerPlanner.buildExtras(event, logId)
            dispatch = buildDispatch(settings, logId, extras)
            val entry = TriggerLogEntry(
                id = logId,
                timestampMs = event.finishedAtEpochMs,
                event = event.event,
                action = dispatch.action,
                targetPackage = dispatch.packageName,
                requestId = logId,
                summary = TriggerPlanner.completionSummary(event),
                status = TriggerStatus.SENDING,
                detail = TriggerPlanner.sendingDetail(),
            )
            next = next.copy(triggerLog = (listOf(entry) + base.triggerLog).take(MAX_LOG_ENTRIES))
        }
        storage.write(next)
        applySnapshot(next)
        effects.onStateChanged(base.state, nextState, settings)
        effects.onCompletion(event, settings)
        if (dispatch != null) {
            val result = dispatchSafely(settings, dispatch)
            finalizeTriggerLog(dispatch.logId, result)
        }
    }

    private fun buildDispatch(
        settings: AppSettings,
        logId: String,
        extras: Map<String, String>,
    ): TriggerDispatch {
        val packageName = settings.operitPackage.trim()
        return TriggerDispatch(
            logId = logId,
            packageName = packageName,
            receiverClass = TriggerPlanner.normalizeReceiver(packageName, settings.operitReceiver),
            action = settings.triggerAction.trim(),
            extras = extras,
        )
    }

    private suspend fun dispatchSafely(settings: AppSettings, dispatch: TriggerDispatch): TriggerDispatchResult =
        runCatching { effects.dispatchOperit(settings, dispatch) }.getOrElse { failure ->
            TriggerDispatchResult(TriggerStatus.FAILED, failure.message?.take(160) ?: "派发广播时发生异常")
        }

    private suspend fun finalizeTriggerLog(logId: String, result: TriggerDispatchResult) {
        val current = snapshot
        val index = current.triggerLog.indexOfFirst { it.id == logId }
        if (index < 0) return
        val updatedLog = current.triggerLog.mapIndexed { i, entry ->
            if (i == index) {
                entry.copy(
                    status = result.status,
                    detail = TriggerPlanner.finalDetail(result),
                )
            } else {
                entry
            }
        }
        val updated = current.copy(triggerLog = updatedLog)
        runCatching { storage.write(updated) }
        snapshot = updated
        _triggerLog.value = updatedLog
    }

    private fun updateStats(base: UsageStats, event: CompletionEvent): UsageStats {
        val day = Instant.ofEpochMilli(event.finishedAtEpochMs).atZone(time.zoneId()).toLocalDate().toString()
        val today = if (base.dayKey == day) {
            base
        } else {
            base.copy(
                dayKey = day,
                countdownsCompletedToday = 0,
                focusRoundsCompletedToday = 0,
                focusSecondsToday = 0L,
            )
        }
        return when (event.event) {
            TriggerEvents.COUNTDOWN_COMPLETED -> today.copy(
                countdownsCompletedToday = today.countdownsCompletedToday + 1,
                countdownsCompletedLifetime = today.countdownsCompletedLifetime + 1,
            )

            TriggerEvents.POMODORO_PHASE_COMPLETED -> if (event.phase == TimerPhase.FOCUS) {
                val seconds = event.durationMs / 1000L
                today.copy(
                    focusRoundsCompletedToday = today.focusRoundsCompletedToday + 1,
                    focusSecondsToday = today.focusSecondsToday + seconds,
                    focusRoundsCompletedLifetime = today.focusRoundsCompletedLifetime + 1,
                    focusSecondsLifetime = today.focusSecondsLifetime + seconds,
                )
            } else {
                today
            }

            else -> today
        }
    }

    private fun validateSettings(settings: AppSettings): String? {
        if (settings.countdownSeconds !in 1..MAX_COUNTDOWN_SECONDS) return "默认倒计时时长必须在 1 秒到 24 小时之间"
        validatePlan(settings.pomodoroPlan)?.let { return it }
        if (settings.bridgePort !in 1024..65535) return "控制桥端口必须在 1024 到 65535 之间"
        if (!PACKAGE_REGEX.matches(settings.operitPackage.trim())) return "Operit 包名格式不正确"
        if (settings.operitReceiver.isBlank() || settings.operitReceiver.length > 240) return "工作流接收器类名不能为空"
        if (settings.triggerAction.isBlank() || settings.triggerAction.length > 200 || settings.triggerAction.any { it.isWhitespace() }) {
            return "触发 action 不能为空且不能包含空白"
        }
        return null
    }

    private fun validatePlan(plan: PomodoroPlan): String? {
        val ranges = listOf(
            "专注时长" to plan.focusMs,
            "短休息时长" to plan.shortBreakMs,
            "长休息时长" to plan.longBreakMs,
        )
        for ((name, ms) in ranges) {
            if (ms < 60_000L || ms > 180 * 60_000L || ms % 60_000L != 0L) {
                return "${name}必须是 1 到 180 分钟的整分钟数"
            }
        }
        if (plan.roundsBeforeLongBreak !in 1..10) return "长休息前专注轮数必须在 1 到 10 之间"
        return null
    }

    private fun cleanLabel(raw: String, default: String): String {
        val collapsed = raw.replace(Regex("\\s+"), " ").trim()
        return (collapsed.ifEmpty { default }).take(MAX_LABEL_LENGTH)
    }

    private fun commandSuccessMessage(command: TimerCommand): String = when (command) {
        is TimerCommand.StartCountdown -> "倒计时已开始"
        is TimerCommand.StartPomodoro -> "番茄钟已开始"
        is TimerCommand.StartPlan -> "计划队列已开始"
        TimerCommand.Pause -> "已暂停"
        TimerCommand.Resume -> "已继续"
        TimerCommand.Skip -> "已跳过当前阶段"
        TimerCommand.Stop -> "计时已停止"
        TimerCommand.StopPlan -> "计划队列已结束"
    }

    private fun applySnapshot(next: AppSnapshot) {
        snapshot = next
        _state.value = next.state
        _settings.value = next.settings
        _stats.value = next.stats
        _triggerLog.value = next.triggerLog
    }

    companion object {
        const val MAX_LOG_ENTRIES = 12
        const val MAX_LABEL_LENGTH = 60
        const val MAX_COUNTDOWN_SECONDS = 86_400
        const val MAX_COUNTDOWN_MS = MAX_COUNTDOWN_SECONDS * 1000L
        const val MAX_PLAN_STEPS = 20
        private val PACKAGE_REGEX = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+")
    }
}
