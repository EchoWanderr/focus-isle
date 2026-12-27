package com.focusisle.timer.bridge

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

const val BRIDGE_API_VERSION = 1
const val DEFAULT_BRIDGE_PORT = 48621

@Serializable
data class PairRequest(
    val code: String,
    @SerialName("client_name") val clientName: String = "Operit",
)

@Serializable
data class PairData(
    val token: String,
    val port: Int,
    @SerialName("api_version") val apiVersion: Int = BRIDGE_API_VERSION,
    @SerialName("app_version") val appVersion: String,
)

@Serializable
data class StatusData(
    val status: String,
    val mode: String,
    val phase: String,
    val label: String,
    @SerialName("remaining_ms") val remainingMs: Long,
    @SerialName("total_ms") val totalMs: Long,
    @SerialName("end_at_epoch_ms") val endAtEpochMs: Long? = null,
    @SerialName("completed_round") val completedRound: Int = 0,
    @SerialName("cycle_completed") val cycleCompleted: Int = 0,
    @SerialName("rounds_before_long_break") val roundsBeforeLongBreak: Int = 0,
    @SerialName("workflow_enabled") val workflowEnabled: Boolean = true,
    @SerialName("precise_alarm_available") val preciseAlarmAvailable: Boolean = false,
    @SerialName("bridge_version") val bridgeVersion: Int = BRIDGE_API_VERSION,
    @SerialName("server_time_epoch_ms") val serverTimeEpochMs: Long,
    @SerialName("plan_label") val planLabel: String? = null,
    @SerialName("step_index") val stepIndex: Int? = null,
    @SerialName("step_total") val stepTotal: Int? = null,
    @SerialName("steps_completed") val stepsCompleted: Int? = null,
    @SerialName("step_label") val stepLabel: String? = null,
    @SerialName("next_step_index") val nextStepIndex: Int? = null,
    @SerialName("next_step_label") val nextStepLabel: String? = null,
    @SerialName("auto_advance") val autoAdvance: Boolean? = null,
    @SerialName("plan_completed") val planCompleted: Boolean = false,
)

@Serializable
data class CommandRequest(
    val command: String,
    val replace: Boolean = false,
    val args: JsonObject = JsonObject(emptyMap()),
)

@Serializable
data class CommandData(
    val message: String,
    val status: StatusData,
)

@Serializable
data class StatusEnvelope(
    val ok: Boolean = true,
    val data: StatusData,
)

@Serializable
data class CommandEnvelope(
    val ok: Boolean = true,
    val data: CommandData,
)

@Serializable
data class PairEnvelope(
    val ok: Boolean = true,
    val data: PairData,
)

@Serializable
data class ApiError(
    val code: String,
    val message: String,
)

@Serializable
data class ErrorEnvelope(
    val ok: Boolean = false,
    val error: ApiError,
    val data: StatusData? = null,
)

sealed interface BridgePairResult {
    data class Success(val token: String, val clientName: String) : BridgePairResult
    data class Failure(val code: String, val message: String) : BridgePairResult
}

sealed interface BridgeCommandOutcome {
    data class Success(val message: String, val status: StatusData) : BridgeCommandOutcome
    data class Failure(
        val httpStatus: Int,
        val code: String,
        val message: String,
        val status: StatusData? = null,
    ) : BridgeCommandOutcome
}

interface BridgeBackend {
    val appVersion: String
    suspend fun pair(code: String, clientName: String): BridgePairResult
    suspend fun isAuthorized(token: String?): Boolean
    suspend fun currentStatus(): StatusData
    suspend fun execute(request: CommandRequest): BridgeCommandOutcome
}

interface PairingTokenStore {
    fun token(): String?
    fun saveToken(token: String, clientName: String)
    fun clearToken()
    fun clientName(): String?
}
