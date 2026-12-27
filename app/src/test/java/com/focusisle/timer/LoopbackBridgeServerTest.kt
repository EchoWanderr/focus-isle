package com.focusisle.timer

import com.focusisle.timer.bridge.BridgeBackend
import com.focusisle.timer.bridge.BridgeCommandOutcome
import com.focusisle.timer.bridge.BridgePairResult
import com.focusisle.timer.bridge.CommandRequest
import com.focusisle.timer.bridge.LoopbackBridgeServer
import com.focusisle.timer.bridge.StatusData
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.InputStream
import java.net.Socket
import java.nio.charset.StandardCharsets

class LoopbackBridgeServerTest {
    private class FakeBackend : BridgeBackend {
        override val appVersion: String = "0.1.0-test"
        var authorizedToken: String = "secret-token"
        var status = StatusData(
            status = "running",
            mode = "countdown",
            phase = "countdown",
            label = "阅读",
            remainingMs = 60_000,
            totalMs = 300_000,
            endAtEpochMs = 1_700_000_060_000,
            completedRound = 0,
            cycleCompleted = 0,
            roundsBeforeLongBreak = 4,
            workflowEnabled = true,
            preciseAlarmAvailable = true,
            serverTimeEpochMs = 1_700_000_000_000,
        )
        val commands = mutableListOf<CommandRequest>()
        var nextOutcome: BridgeCommandOutcome? = null

        override suspend fun pair(code: String, clientName: String): BridgePairResult =
            if (code == "ABCD2345") BridgePairResult.Success("issued-token", clientName)
            else BridgePairResult.Failure("invalid_code", "配对码不正确")

        override suspend fun isAuthorized(token: String?): Boolean = token == authorizedToken

        override suspend fun currentStatus(): StatusData = status

        override suspend fun execute(request: CommandRequest): BridgeCommandOutcome {
            commands += request
            return nextOutcome ?: BridgeCommandOutcome.Success("已暂停", status)
        }
    }

    private data class RawResponse(val status: Int, val head: String, val body: String)

    private fun rawRequest(port: Int, raw: String): RawResponse {
        Socket("127.0.0.1", port).use { socket ->
            socket.soTimeout = 4_000
            socket.getOutputStream().write(raw.toByteArray(StandardCharsets.UTF_8))
            socket.getOutputStream().flush()
            val bytes: ByteArray = socket.getInputStream().readAllBytesCompat()
            val text = String(bytes, StandardCharsets.UTF_8)
            val split = text.indexOf("\r\n\r\n")
            assertTrue("missing HTTP header terminator: $text", split >= 0)
            val head = text.substring(0, split)
            val status = head.lineSequence().first().split(' ')[1].toInt()
            return RawResponse(status, head, text.substring(split + 4))
        }
    }

    private fun InputStream.readAllBytesCompat(): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(4096)
        while (true) {
            val count = read(buffer)
            if (count < 0) break
            out.write(buffer, 0, count)
        }
        return out.toByteArray()
    }

    private fun request(
        port: Int,
        method: String,
        path: String,
        body: String? = null,
        contentType: String? = "application/json",
        headers: Map<String, String> = emptyMap(),
    ): RawResponse {
        val bytes = body?.toByteArray(StandardCharsets.UTF_8)
        val builder = StringBuilder()
        builder.append("$method $path HTTP/1.1\r\n")
        builder.append("Host: 127.0.0.1:$port\r\n")
        builder.append("Connection: close\r\n")
        if (contentType != null && method == "POST") builder.append("Content-Type: $contentType\r\n")
        headers.forEach { (name, value) -> builder.append("$name: $value\r\n") }
        if (bytes != null) builder.append("Content-Length: ${bytes.size}\r\n")
        builder.append("\r\n")
        val raw = builder.toString() + (body ?: "")
        return rawRequest(port, raw)
    }

    @Test
    fun statusAndCommandRequireBearerAndJsonPost() = runBlocking {
        val backend = FakeBackend()
        val server = LoopbackBridgeServer(backend, 0)
        server.start()
        try {
            assertEquals("127.0.0.1", server.boundAddress)
            assertTrue(server.boundPort > 0)
            val port = server.boundPort

            val noAuth = request(port, "GET", "/v1/status")
            assertEquals(401, noAuth.status)
            assertTrue(noAuth.body.contains("\"code\":\"unauthorized\""))
            assertFalse(noAuth.body.contains("secret-token"))

            val wrongAuth = request(
                port,
                "GET",
                "/v1/status",
                headers = mapOf("Authorization" to "Bearer wrong"),
            )
            assertEquals(401, wrongAuth.status)

            val status = request(
                port,
                "GET",
                "/v1/status",
                headers = mapOf("Authorization" to "Bearer secret-token"),
            )
            assertEquals(200, status.status)
            assertTrue(status.body.contains("\"ok\":true"))
            assertTrue(status.body.contains("\"remaining_ms\":60000"))
            assertTrue(status.body.contains("\"label\":\"阅读\""))

            val commandNoAuth = request(port, "POST", "/v1/command", body = """{"command":"pause"}""")
            assertEquals(401, commandNoAuth.status)
            assertTrue(backend.commands.isEmpty())

            val commandWrongType = request(
                port,
                "POST",
                "/v1/command",
                body = """{"command":"pause"}""",
                contentType = "text/plain",
                headers = mapOf("Authorization" to "Bearer secret-token"),
            )
            assertEquals(415, commandWrongType.status)
            assertTrue(backend.commands.isEmpty())

            val command = request(
                port,
                "POST",
                "/v1/command",
                body = """{"command":"pause","args":{"unused":1}}""",
                headers = mapOf("Authorization" to "Bearer secret-token"),
            )
            assertEquals(200, command.status)
            assertTrue(command.body.contains("\"message\":\"已暂停\""))
            assertEquals(1, backend.commands.size)
            assertEquals("pause", backend.commands.single().command)
            assertEquals(false, backend.commands.single().replace)
        } finally {
            server.stop()
        }
    }

    @Test
    fun pairExchangeReturnsPortAndFailureIsJsonError() = runBlocking {
        val backend = FakeBackend()
        val server = LoopbackBridgeServer(backend, 0)
        server.start()
        try {
            val port = server.boundPort
            val success = request(
                port,
                "POST",
                "/v1/pair",
                body = """{"code":"ABCD2345","client_name":"My Operit"}""",
            )
            assertEquals(200, success.status)
            assertTrue(success.body.contains("\"ok\":true"))
            assertTrue(success.body.contains("\"token\":\"issued-token\""))
            assertTrue(success.body.contains("\"port\":$port"))
            assertTrue(success.body.contains("\"api_version\":1"))
            assertTrue(success.body.contains("\"app_version\":\"0.1.0-test\""))

            val wrong = request(
                port,
                "POST",
                "/v1/pair",
                body = """{"code":"WRONG234"}""",
            )
            assertEquals(400, wrong.status)
            assertTrue(wrong.body.contains("\"ok\":false"))
            assertTrue(wrong.body.contains("\"code\":\"invalid_code\""))
        } finally {
            server.stop()
        }
    }

    @Test
    fun commandFailureReturnsStatusAndConflictWithoutLeakingToken() = runBlocking {
        val backend = FakeBackend()
        backend.nextOutcome = BridgeCommandOutcome.Failure(
            httpStatus = 409,
            code = "busy",
            message = "已有计时正在进行",
            status = backend.status,
        )
        val server = LoopbackBridgeServer(backend, 0)
        server.start()
        try {
            val response = request(
                server.boundPort,
                "POST",
                "/v1/command",
                body = """{"command":"start_countdown","args":{"duration_seconds":30}}""",
                headers = mapOf("Authorization" to "Bearer secret-token"),
            )
            assertEquals(409, response.status)
            assertTrue(response.body.contains("\"ok\":false"))
            assertTrue(response.body.contains("\"code\":\"busy\""))
            assertTrue(response.body.contains("\"status\":\"running\""))
            assertTrue(response.body.contains("\"remaining_ms\":60000"))
            assertFalse(response.body.contains("secret-token"))
        } finally {
            server.stop()
        }
    }

    @Test
    fun rejectsBrowserOriginsBadRoutesBadMethodsAndOversizedBodies() = runBlocking {
        val backend = FakeBackend()
        val server = LoopbackBridgeServer(backend, 0)
        server.start()
        try {
            val port = server.boundPort
            val origin = request(
                port,
                "GET",
                "/v1/status",
                headers = mapOf(
                    "Authorization" to "Bearer secret-token",
                    "Origin" to "https://evil.example",
                ),
            )
            assertEquals(403, origin.status)
            assertTrue(origin.body.contains("forbidden_origin"))

            val options = request(port, "OPTIONS", "/v1/status")
            assertEquals(405, options.status)
            assertFalse(options.head.contains("Access-Control-Allow-Origin", ignoreCase = true))

            val unknown = request(port, "GET", "/v1/nope")
            assertEquals(404, unknown.status)
            assertTrue(unknown.body.contains("not_found"))

            val wrongMethod = request(port, "GET", "/v1/command")
            assertEquals(405, wrongMethod.status)
            assertTrue(wrongMethod.body.contains("method_not_allowed"))

            val tooLarge = rawRequest(
                port,
                "POST /v1/command HTTP/1.1\r\n" +
                    "Host: 127.0.0.1:$port\r\n" +
                    "Content-Type: application/json\r\n" +
                    "Content-Length: 20000\r\n" +
                    "Connection: close\r\n\r\n",
            )
            assertEquals(413, tooLarge.status)
            assertTrue(tooLarge.body.contains("payload_too_large"))

            val badJson = request(
                port,
                "POST",
                "/v1/command",
                body = "{not-json}",
                headers = mapOf("Authorization" to "Bearer secret-token"),
            )
            assertEquals(400, badJson.status)
            assertTrue(badJson.body.contains("invalid_json"))
        } finally {
            server.stop()
        }
    }
}
