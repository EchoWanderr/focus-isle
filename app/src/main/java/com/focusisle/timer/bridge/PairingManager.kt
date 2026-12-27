package com.focusisle.timer.bridge

import java.security.SecureRandom
import java.util.Base64

/**
 * Generates short-lived one-time pairing codes and exchanges them for a long random bearer token.
 * The plain token is handed to the token store, which persists it protected by the Android
 * Keystore on device. A successful exchange overwrites any previous token and invalidates the code.
 */
class PairingManager(
    private val tokens: PairingTokenStore,
    private val now: () -> Long = System::currentTimeMillis,
    private val codeFactory: () -> String = { randomCode() },
    private val tokenFactory: () -> String = { randomToken() },
) {
    data class Code(val code: String, val expiresAtMs: Long)

    sealed interface Exchange {
        data class Success(val token: String, val clientName: String) : Exchange
        data class Failure(val code: String, val message: String) : Exchange
    }

    private var activeCode: String? = null
    private var expiresAtMs: Long = 0L
    private var failedAttempts: Int = 0

    @Synchronized
    fun generateCode(): Code {
        val code = codeFactory().trim().uppercase()
        activeCode = code
        expiresAtMs = now() + CODE_TTL_MS
        failedAttempts = 0
        return Code(code, expiresAtMs)
    }

    @Synchronized
    fun exchange(rawCode: String, rawClientName: String): Exchange {
        val active = activeCode ?: return Exchange.Failure(
            "no_code",
            "没有可用的配对码，请先在计时岛生成新的配对码",
        )
        if (now() >= expiresAtMs) {
            activeCode = null
            failedAttempts = 0
            return Exchange.Failure("code_expired", "配对码已过期，请在计时岛重新生成")
        }
        val candidate = rawCode.trim().uppercase()
        if (candidate != active) {
            failedAttempts += 1
            if (failedAttempts >= MAX_FAILED_ATTEMPTS) {
                activeCode = null
                failedAttempts = 0
                return Exchange.Failure(
                    "too_many_attempts",
                    "配对码错误次数过多，已在计时岛作废，请重新生成",
                )
            }
            return Exchange.Failure("invalid_code", "配对码不正确，请核对后重试")
        }
        val client = rawClientName.replace(Regex("\\s+"), " ").trim().ifEmpty { "Operit" }.take(40)
        val token = tokenFactory()
        tokens.saveToken(token, client)
        activeCode = null
        failedAttempts = 0
        return Exchange.Success(token, client)
    }

    @Synchronized
    fun invalidateCode() {
        activeCode = null
        expiresAtMs = 0L
        failedAttempts = 0
    }

    @Synchronized
    fun revokeToken() {
        invalidateCode()
        tokens.clearToken()
    }

    fun hasToken(): Boolean = tokens.token() != null

    fun pairedClient(): String? = tokens.clientName()

    companion object {
        const val CODE_TTL_MS = 5 * 60_000L
        const val MAX_FAILED_ATTEMPTS = 5
        const val CODE_LENGTH = 8
        private const val CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

        fun randomCode(random: SecureRandom = SecureRandom()): String = buildString(CODE_LENGTH) {
            repeat(CODE_LENGTH) {
                append(CODE_ALPHABET[random.nextInt(CODE_ALPHABET.length)])
            }
        }

        fun randomToken(random: SecureRandom = SecureRandom()): String {
            val bytes = ByteArray(32)
            random.nextBytes(bytes)
            return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        }
    }
}
