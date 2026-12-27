package com.focusisle.timer

import com.focusisle.timer.bridge.PairingManager
import com.focusisle.timer.bridge.PairingTokenStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PairingManagerTest {
    private class FakeStore : PairingTokenStore {
        var token: String? = null
        var client: String? = null
        var saves = 0
        var clears = 0
        override fun token(): String? = token
        override fun saveToken(token: String, clientName: String) {
            this.token = token
            this.client = clientName
            saves += 1
        }

        override fun clearToken() {
            token = null
            client = null
            clears += 1
        }

        override fun clientName(): String? = client
    }

    @Test
    fun codeIsShortLivedOneTimeAndAcceptsOnlyTheMatchingCode() {
        val store = FakeStore()
        var now = 1_000L
        var tokenCounter = 0
        val manager = PairingManager(
            tokens = store,
            now = { now },
            codeFactory = { "abcd2345" },
            tokenFactory = { "token-${++tokenCounter}" },
        )
        val code = manager.generateCode()
        assertEquals("ABCD2345", code.code)
        assertEquals(now + PairingManager.CODE_TTL_MS, code.expiresAtMs)

        val wrong = manager.exchange("WXYZ9999", "Operit")
        assertTrue(wrong is PairingManager.Exchange.Failure)
        assertEquals("invalid_code", (wrong as PairingManager.Exchange.Failure).code)
        assertNull(store.token)

        val success = manager.exchange("  abcd2345  ", "  My   Operit ")
        assertTrue(success is PairingManager.Exchange.Success)
        assertEquals("token-1", (success as PairingManager.Exchange.Success).token)
        assertEquals("My Operit", success.clientName)
        assertEquals("token-1", store.token)
        assertEquals("My Operit", store.client)
        assertEquals(1, store.saves)

        val replay = manager.exchange("ABCD2345", "Operit")
        assertTrue(replay is PairingManager.Exchange.Failure)
        assertEquals("no_code", (replay as PairingManager.Exchange.Failure).code)
        assertEquals(1, store.saves)
    }

    @Test
    fun expiredCodeAndRepeatedFailuresInvalidateTheCode() {
        val store = FakeStore()
        var now = 100L
        val manager = PairingManager(
            tokens = store,
            now = { now },
            codeFactory = { "ABCD2345" },
            tokenFactory = { "token" },
        )
        manager.generateCode()
        now += PairingManager.CODE_TTL_MS
        val expired = manager.exchange("ABCD2345", "Operit")
        assertEquals("code_expired", (expired as PairingManager.Exchange.Failure).code)
        assertNull(store.token)

        manager.generateCode()
        repeat(PairingManager.MAX_FAILED_ATTEMPTS - 1) {
            assertEquals("invalid_code", (manager.exchange("WRONG234", "Operit") as PairingManager.Exchange.Failure).code)
        }
        val locked = manager.exchange("WRONG234", "Operit")
        assertEquals("too_many_attempts", (locked as PairingManager.Exchange.Failure).code)
        // Even the formerly correct code no longer works after the lockout.
        val afterLockout = manager.exchange("ABCD2345", "Operit")
        assertEquals("no_code", (afterLockout as PairingManager.Exchange.Failure).code)
        assertNull(store.token)
    }

    @Test
    fun newCodeReplacementAndRevokeHaveClearEffectsAndDefaultClientName() {
        val store = FakeStore()
        var codeNumber = 0
        val manager = PairingManager(
            tokens = store,
            now = { 42L },
            codeFactory = { if (++codeNumber == 1) "AAAA2222" else "BBBB3333" },
            tokenFactory = { "long-token" },
        )
        manager.generateCode()
        manager.generateCode()
        val oldCode = manager.exchange("AAAA2222", "Operit")
        assertEquals("invalid_code", (oldCode as PairingManager.Exchange.Failure).code)
        val success = manager.exchange("BBBB3333", "   ")
        assertTrue(success is PairingManager.Exchange.Success)
        assertEquals("Operit", (success as PairingManager.Exchange.Success).clientName)
        assertTrue(manager.hasToken())
        assertEquals("Operit", manager.pairedClient())

        manager.revokeToken()
        assertFalse(manager.hasToken())
        assertNull(manager.pairedClient())
        assertNull(store.token)
        assertEquals(1, store.clears)
        val afterRevoke = manager.exchange("BBBB3333", "Operit")
        assertEquals("no_code", (afterRevoke as PairingManager.Exchange.Failure).code)
    }

    @Test
    fun randomCodesAndTokensHaveExpectedShape() {
        val code = PairingManager.randomCode()
        assertEquals(PairingManager.CODE_LENGTH, code.length)
        assertTrue(code.all { it in "ABCDEFGHJKLMNPQRSTUVWXYZ23456789" })
        val token = PairingManager.randomToken()
        assertEquals(43, token.length)
        assertFalse(token.contains('='))
        assertFalse(token.contains('+'))
        assertFalse(token.contains('/'))
        assertTrue(PairingManager.randomToken() != token)
    }
}
