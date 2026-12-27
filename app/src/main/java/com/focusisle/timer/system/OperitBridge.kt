package com.focusisle.timer.system

import android.content.Context
import com.focusisle.timer.BuildConfig
import com.focusisle.timer.bridge.BRIDGE_API_VERSION
import com.focusisle.timer.bridge.BridgeBackend
import com.focusisle.timer.bridge.BridgeCommandOutcome
import com.focusisle.timer.bridge.BridgePairResult
import com.focusisle.timer.bridge.CommandRequest
import com.focusisle.timer.bridge.LoopbackBridgeServer
import com.focusisle.timer.bridge.PairingManager
import com.focusisle.timer.bridge.StatusData
import com.focusisle.timer.core.CommandError
import com.focusisle.timer.core.TimerCommand
import com.focusisle.timer.core.TimerController
import com.focusisle.timer.data.PlanStep
import com.focusisle.timer.data.PomodoroPlan
import com.focusisle.timer.data.TimerMode
import com.focusisle.timer.data.TimerStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.longOrNull
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale

data class BridgeUiState(
    val serverRunning: Boolean = false,
    val boundPort: Int? = null,
    val error: String? = null,
    val hasToken: Boolean = false,
    val pairedClient: String? = null,
    val pairingCode: String? = null,
    val pairingExpiresAtMs: Long? = null,
)

/**
 * Owns the loopback HTTP control bridge for Operit. The server runs only while the user enables
 * the bridge and the foreground service is alive. Pairing tokens never leave the device except
 * as a response to a valid, short-lived pairing code on loopback.
 */
class OperitBridge(
    context: Context,
    private val controller: TimerController,
) : BridgeBackend {
    private val appContext = context.applicationContext
    private val tokenStore = KeystorePairingTokenStore(appContext)
    private val pairing = PairingManager(tokenStore)
    private val _uiState = MutableStateFlow(
        BridgeUiState(
            hasToken = runCatching { pairing.hasToken() }.getOrDefault(false),
            pairedClient = runCatching { pairing.pairedClient() }.getOrNull(),
        ),
    )
    val uiState: StateFlow<BridgeUiState> = _uiState.asStateFlow()

    @Volatile
    private var server: LoopbackBridgeServer? = null
    private var serverPort: Int = -1

    override val appVersion: String = BuildConfig.VERSION_NAME

    @Synchronized
    fun ensureServer(port: Int) {
        if (server != null && serverPort == port) return
        stopServerLocked()
        val candidate = LoopbackBridgeServer(this, port)
        try {
            candidate.start()
            server = candidate
            serverPort = port
            _uiState.update {
                it.copy(
                    serverRunning = true,
                    boundPort = candidate.boundPort,
                    error = null,
                )
            }
        } catch (_: Exception) {
            runCatching { candidate.stop() }
            server = null
            serverPort = -1
            _uiState.update {
                it.copy(
                    serverRunning = false,
                    boundPort = null,
                    error = "无法监听 127.0.0.1:$port，端口可能已被占用，请在设置中更换端口。",
                    pairingCode = null,
                    pairingExpiresAtMs = null,
                )
            }
        }
    }

    @Synchronized
    fun stopServer() {
        stopServerLocked()
    }

    private fun stopServerLocked() {
        runCatching { server?.stop() }
        server = null
        serverPort = -1
        pairing.invalidateCode()
        _uiState.update {
            it.copy(
                serverRunning = false,
                boundPort = null,
                error = null,
                pairingCode = null,
                pairingExpiresAtMs = null,
            )
        }
    }

    @Synchronized
    fun requestPairingCode(): Boolean {
        if (server == null) return false
        val code = pairing.generateCode()
        _uiState.update {
            it.copy(pairingCode = code.code, pairingExpiresAtMs = code.expiresAtMs)
        }
        return true
    }

    @Synchronized
    fun revokePairing() {
        pairing.revokeToken()
        _uiState.update {
            it.copy(
                hasToken = false,
                pairedClient = null,
                pairingCode = null,
                pairingExpiresAtMs = null,
            )
        }
    }

    override suspend fun pair(code: String, clientName: String): BridgePairResult =
        when (val result = pairing.exchange(code, clientName)) {
            is PairingManager.Exchange.Success -> {
                _uiState.update {
                    it.copy(
                        hasToken = true,
                        pairedClient = result.clientName,
                        pairingCode = null,
                        pairingExpiresAtMs = null,
                    )
                }
                BridgePairResult.Success(result.token, result.clientName)
            }

            is PairingManager.Exchange.Failure -> BridgePairResult.Failure(result.code, result.message)
        }

    override suspend fun isAuthorized(token: String?): Boolean {
        if (token.isNullOrEmpty()) return false
        val current = runCatching { tokenStore.token() }.getOrNull() ?: return false
        return MessageDigest.isEqual(
            current.toByteArray(StandardCharsets.UTF_8),
            token.toByteArray(StandardCharsets.UTF_8),
        )
    }

    override suspend fun currentStatus(): StatusData {
        controller.initialize()
        val state = controller.state.value
        val active = state.status != TimerStatus.IDLE
        val nowElapsed = AppClock.elapsedRealtime()
        val nowWall = AppClock.currentTimeMillis()
        val remaining = if (active) state.remainingAt(nowElapsed) else 0L
        val hasPlan = state.planSteps.isNotEmpty()
        val planActive = active && state.mode == TimerMode.PLAN && hasPlan
        val planCompleted = !active &&
            state.mode == TimerMode.PLAN &&
            hasPlan &&
            state.planIndex >= state.planSteps.size
        val stepsCompleted = when {
            planActive -> state.planIndex.coerceIn(0, state.planSteps.size)
            planCompleted -> state.planSteps.size
            else -> null
        }
        return StatusData(
            status = state.status.name.lowercase(Locale.ROOT),
            mode = when {
                !active -> "idle"
                state.mode == TimerMode.COUNTDOWN -> "countdown"
                state.mode == TimerMode.POMODORO -> "pomodoro"
                else -> "plan"
            },
            phase = if (active) state.phase.wire else "idle",
            label = if (active) state.label else "",
            remainingMs = remaining,
            totalMs = if (active) state.totalMs else 0L,
            endAtEpochMs = if (state.status == TimerStatus.RUNNING) nowWall + remaining else null,
            completedRound = state.focusCompletedTotal,
            cycleCompleted = state.cycleFocusCompleted,
            roundsBeforeLongBreak = if (active && state.mode == TimerMode.POMODORO) {
                state.plan.roundsBeforeLongBreak
            } else {
                0
            },
            workflowEnabled = state.workflowEnabled,
            preciseAlarmAvailable = AppPermissions.exactAlarmsAllowed(appContext),
            bridgeVersion = BRIDGE_API_VERSION,
            serverTimeEpochMs = nowWall,
            planLabel = if (hasPlan) state.planLabel else null,
            stepIndex = if (planActive) state.planIndex + 1 else null,
            stepTotal = if (hasPlan) state.planSteps.size else null,
            stepsCompleted = stepsCompleted,
            stepLabel = if (planActive) {
                state.planSteps.getOrNull(state.planIndex)?.label ?: state.label
            } else {
                null
            },
            nextStepIndex = if (planActive && state.planIndex + 1 < state.planSteps.size) {
                state.planIndex + 2
            } else {
                null
            },
            nextStepLabel = if (planActive) state.planSteps.getOrNull(state.planIndex + 1)?.label else null,
            autoAdvance = if (planActive) state.planAutoAdvance else null,
            planCompleted = planCompleted,
        )
    }

    override suspend fun execute(request: CommandRequest): BridgeCommandOutcome {
        controller.initialize()
        val settings = controller.settings.value
        val args = request.args
        val command = request.command.trim().lowercase(Locale.ROOT)
        val timerCommand: TimerCommand

        when (command) {
            "start_countdown" -> {
                val seconds = requiredLong(args, "duration_seconds")
                    ?: return invalidArgument("duration_seconds 必须是 1 到 86400 的整数")
                if (seconds !in 1L..86_400L) {
                    return invalidArgument("duration_seconds 必须是 1 到 86400 的整数")
                }
                val label = optionalString(args, "label", settings.countdownLabel)
                    ?: return invalidArgument("label 必须是字符串")
                val workflow = optionalBoolean(args, "trigger_workflow", true)
                    ?: return invalidArgument("trigger_workflow 必须是布尔值")
                timerCommand = TimerCommand.StartCountdown(
                    durationMs = seconds * 1000L,
                    label = label,
                    workflowEnabled = workflow,
                    replace = request.replace,
                )
            }

            "start_pomodoro" -> {
                val base = settings.pomodoroPlan
                val focusMinutes = optionalLong(args, "focus_minutes", base.focusMs / 60_000L)
                    ?: return invalidArgument("focus_minutes 必须是整数")
                val shortBreakMinutes = optionalLong(args, "short_break_minutes", base.shortBreakMs / 60_000L)
                    ?: return invalidArgument("short_break_minutes 必须是整数")
                val longBreakMinutes = optionalLong(args, "long_break_minutes", base.longBreakMs / 60_000L)
                    ?: return invalidArgument("long_break_minutes 必须是整数")
                val rounds = optionalLong(
                    args,
                    "rounds_before_long_break",
                    base.roundsBeforeLongBreak.toLong(),
                ) ?: return invalidArgument("rounds_before_long_break 必须是整数")
                if (focusMinutes !in 1L..180L || shortBreakMinutes !in 1L..180L || longBreakMinutes !in 1L..180L) {
                    return invalidArgument("专注、短休息、长休息都必须在 1 到 180 分钟之间")
                }
                if (rounds !in 1L..10L) return invalidArgument("rounds_before_long_break 必须在 1 到 10 之间")
                val autoStartBreaks = optionalBoolean(args, "auto_start_breaks", base.autoStartBreaks)
                    ?: return invalidArgument("auto_start_breaks 必须是布尔值")
                val autoStartFocus = optionalBoolean(args, "auto_start_focus", base.autoStartFocus)
                    ?: return invalidArgument("auto_start_focus 必须是布尔值")
                val label = optionalString(args, "label", settings.pomodoroLabel)
                    ?: return invalidArgument("label 必须是字符串")
                val workflow = optionalBoolean(args, "trigger_workflow", true)
                    ?: return invalidArgument("trigger_workflow 必须是布尔值")
                timerCommand = TimerCommand.StartPomodoro(
                    plan = PomodoroPlan(
                        focusMs = focusMinutes * 60_000L,
                        shortBreakMs = shortBreakMinutes * 60_000L,
                        longBreakMs = longBreakMinutes * 60_000L,
                        roundsBeforeLongBreak = rounds.toInt(),
                        autoStartBreaks = autoStartBreaks,
                        autoStartFocus = autoStartFocus,
                    ),
                    label = label,
                    workflowEnabled = workflow,
                    replace = request.replace,
                )
            }

            "start_plan" -> {
                val rawSteps = args["steps"] as? JsonArray
                    ?: return invalidArgument("steps 必填，必须是 JSON 数组，每个元素包含 duration_seconds 和可选 label")
                if (rawSteps.size !in 1..20) {
                    return invalidArgument("steps 必须包含 1 到 20 步")
                }
                val steps = ArrayList<PlanStep>(rawSteps.size)
                for ((index, element) in rawSteps.withIndex()) {
                    val stepObject = element as? JsonObject
                        ?: return invalidArgument("steps[${index + 1}] 必须是包含 label 和 duration_seconds 的对象")
                    val seconds = requiredLong(stepObject, "duration_seconds")
                        ?: return invalidArgument("steps[${index + 1}].duration_seconds 必须是 1 到 86400 的整数秒")
                    if (seconds !in 1L..86_400L) {
                        return invalidArgument("steps[${index + 1}].duration_seconds 必须是 1 到 86400 的整数秒")
                    }
                    val label = optionalString(stepObject, "label", "步骤 ${index + 1}")
                        ?: return invalidArgument("steps[${index + 1}].label 必须是字符串")
                    steps += PlanStep(label = label, durationMs = seconds * 1000L)
                }
                val planLabel = optionalString(args, "plan_label", "计划队列")
                    ?: return invalidArgument("plan_label 必须是字符串")
                val autoAdvance = optionalBoolean(args, "auto_advance", true)
                    ?: return invalidArgument("auto_advance 必须是布尔值")
                val workflow = optionalBoolean(args, "trigger_workflow", true)
                    ?: return invalidArgument("trigger_workflow 必须是布尔值")
                timerCommand = TimerCommand.StartPlan(
                    planLabel = planLabel,
                    steps = steps,
                    autoAdvance = autoAdvance,
                    workflowEnabled = workflow,
                    replace = request.replace,
                )
            }

            "pause" -> timerCommand = TimerCommand.Pause
            "resume" -> timerCommand = TimerCommand.Resume
            "skip" -> timerCommand = TimerCommand.Skip
            "stop" -> timerCommand = TimerCommand.Stop
            "stop_plan" -> timerCommand = TimerCommand.StopPlan
            else -> return failure(
                httpStatus = 400,
                code = "unknown_command",
                message = "未知命令：$command。支持 start_countdown、start_pomodoro、start_plan、pause、resume、skip、stop、stop_plan",
            )
        }

        val result = controller.execute(timerCommand)
        return if (result.ok) {
            BridgeCommandOutcome.Success(
                message = result.message.ifBlank { "完成" },
                status = currentStatus(),
            )
        } else {
            val status = runCatching { currentStatus() }.getOrNull()
            BridgeCommandOutcome.Failure(
                httpStatus = when (result.error) {
                    CommandError.BUSY, CommandError.INVALID_STATE -> 409
                    CommandError.INVALID_ARGUMENT, CommandError.UNSUPPORTED -> 400
                    CommandError.STORAGE, null -> 500
                },
                code = result.error?.code ?: "error",
                message = result.message,
                status = status,
            )
        }
    }

    private fun optionalLong(args: JsonObject, key: String, default: Long): Long? {
        if (!args.containsKey(key)) return default
        val element = args[key]
        if (element is JsonNull) return default
        val primitive = element as? JsonPrimitive ?: return null
        if (primitive.isString) return null
        return primitive.longOrNull
    }

    private fun requiredLong(args: JsonObject, key: String): Long? {
        if (!args.containsKey(key)) return null
        val element = args[key]
        if (element is JsonNull) return null
        val primitive = element as? JsonPrimitive ?: return null
        if (primitive.isString) return null
        return primitive.longOrNull
    }

    private fun optionalBoolean(args: JsonObject, key: String, default: Boolean): Boolean? {
        if (!args.containsKey(key)) return default
        val element = args[key]
        if (element is JsonNull) return default
        val primitive = element as? JsonPrimitive ?: return null
        if (primitive.isString) return null
        return primitive.booleanOrNull
    }

    private fun optionalString(args: JsonObject, key: String, default: String): String? {
        if (!args.containsKey(key)) return default
        val element = args[key]
        if (element is JsonNull) return default
        val primitive = element as? JsonPrimitive ?: return null
        return if (primitive.isString) primitive.content else null
    }

    private suspend fun invalidArgument(message: String): BridgeCommandOutcome.Failure =
        failure(400, "invalid_argument", message)

    private suspend fun failure(httpStatus: Int, code: String, message: String): BridgeCommandOutcome.Failure =
        BridgeCommandOutcome.Failure(
            httpStatus = httpStatus,
            code = code,
            message = message,
            status = runCatching { currentStatus() }.getOrNull(),
        )

    private object AppClock {
        fun elapsedRealtime(): Long = android.os.SystemClock.elapsedRealtime()
        fun currentTimeMillis(): Long = System.currentTimeMillis()
    }
}
