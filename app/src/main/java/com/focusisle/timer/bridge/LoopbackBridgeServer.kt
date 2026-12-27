package com.focusisle.timer.bridge

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.Locale

/**
 * Minimal HTTP/1.1 loopback server for the Operit ToolPkg. It listens only on 127.0.0.1, requires
 * a bearer token for status and commands, accepts JSON POSTs only, has no CORS support, limits body
 * and header size and closes every connection after one response.
 */
class LoopbackBridgeServer(
    private val backend: BridgeBackend,
    private val requestedPort: Int,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val permits = Semaphore(MAX_CONNECTIONS)
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null

    @Volatile
    var boundPort: Int = -1
        private set

    @Volatile
    var boundAddress: String? = null
        private set

    @Synchronized
    fun start() {
        check(serverSocket == null) { "Bridge server already started" }
        val socket = ServerSocket()
        socket.reuseAddress = true
        socket.bind(InetSocketAddress(InetAddress.getByName(LOOPBACK), requestedPort), BACKLOG)
        serverSocket = socket
        boundPort = socket.localPort
        boundAddress = socket.inetAddress.hostAddress
        acceptJob = scope.launch { acceptLoop(socket) }
    }

    @Synchronized
    fun stop() {
        runCatching { serverSocket?.close() }
        serverSocket = null
        acceptJob?.cancel()
        acceptJob = null
        boundPort = -1
        boundAddress = null
        scope.cancel()
    }

    private suspend fun acceptLoop(socket: ServerSocket) {
        while (currentCoroutineContext().isActive) {
            val client = try {
                socket.accept()
            } catch (_: Exception) {
                break
            }
            if (!permits.tryAcquire()) {
                closeQuietly(client)
                continue
            }
            scope.launch {
                try {
                    handleConnection(client)
                } catch (_: Exception) {
                    // Never let one malformed connection affect the listener or other requests.
                } finally {
                    permits.release()
                    closeQuietly(client)
                }
            }
        }
    }

    private suspend fun handleConnection(socket: Socket) {
        socket.soTimeout = SOCKET_TIMEOUT_MS
        socket.tcpNoDelay = true
        val input = BufferedInputStream(socket.getInputStream())
        val output = BufferedOutputStream(socket.getOutputStream())
        val response = try {
            val request = readRequest(input)
            if (request == null) {
                send(output, errorResponse(400, "empty_request", "请求为空"))
                return
            }
            try {
                route(request)
            } catch (failure: HttpFailure) {
                errorResponse(failure.status, failure.code, failure.message ?: "请求失败")
            } catch (_: Exception) {
                errorResponse(500, "internal_error", "控制桥内部错误，请稍后重试")
            }
        } catch (failure: HttpFailure) {
            errorResponse(failure.status, failure.code, failure.message ?: "请求失败")
        } catch (_: Exception) {
            errorResponse(400, "bad_request", "无法读取 HTTP 请求")
        }
        runCatching { send(output, response) }
    }

    private suspend fun route(request: Request): Response {
        if (request.headers.containsKey("origin")) {
            throw HttpFailure(403, "forbidden_origin", "控制桥不接受来自浏览器的跨域请求")
        }
        val method = request.method.uppercase(Locale.ROOT)
        val path = request.path
        if (method == "OPTIONS") {
            throw HttpFailure(405, "method_not_allowed", "不支持跨域预检请求")
        }
        return when {
            path == "/v1/pair" && method == "POST" -> handlePair(request)
            path == "/v1/status" && method == "GET" -> {
                authorize(request)
                val status = backend.currentStatus()
                Response(200, encode(StatusEnvelope.serializer(), StatusEnvelope(data = status)))
            }

            path == "/v1/command" && method == "POST" -> handleCommand(request)
            path !in KNOWN_PATHS -> throw HttpFailure(404, "not_found", "接口不存在")
            else -> throw HttpFailure(405, "method_not_allowed", "不支持的请求方法")
        }
    }

    private suspend fun handlePair(request: Request): Response {
        requireJson(request)
        val parsed = decode(PairRequest.serializer(), request.body)
            ?: throw HttpFailure(400, "invalid_json", "请求 JSON 缺失或格式错误")
        return when (val result = backend.pair(parsed.code, parsed.clientName)) {
            is BridgePairResult.Success -> Response(
                200,
                encode(
                    PairEnvelope.serializer(),
                    PairEnvelope(
                        data = PairData(
                            token = result.token,
                            port = boundPort,
                            apiVersion = BRIDGE_API_VERSION,
                            appVersion = backend.appVersion,
                        ),
                    ),
                ),
            )

            is BridgePairResult.Failure -> {
                val httpStatus = if (result.code == "too_many_attempts") 429 else 400
                errorResponse(httpStatus, result.code, result.message)
            }
        }
    }

    private suspend fun handleCommand(request: Request): Response {
        authorize(request)
        requireJson(request)
        val parsed = decode(CommandRequest.serializer(), request.body)
            ?: throw HttpFailure(400, "invalid_json", "请求 JSON 缺失或格式错误")
        if (parsed.command.isBlank()) {
            throw HttpFailure(400, "invalid_argument", "command 不能为空")
        }
        return when (val result = backend.execute(parsed)) {
            is BridgeCommandOutcome.Success -> Response(
                200,
                encode(
                    CommandEnvelope.serializer(),
                    CommandEnvelope(
                        data = CommandData(message = result.message, status = result.status),
                    ),
                ),
            )

            is BridgeCommandOutcome.Failure -> Response(
                result.httpStatus,
                encode(
                    ErrorEnvelope.serializer(),
                    ErrorEnvelope(
                        error = ApiError(result.code, result.message),
                        data = result.status,
                    ),
                ),
            )
        }
    }

    private suspend fun authorize(request: Request) {
        val header = request.headers["authorization"]
        val token = if (header != null && header.startsWith("Bearer ", ignoreCase = true)) {
            header.substring(7).trim()
        } else {
            null
        }
        if (token.isNullOrEmpty() || !backend.isAuthorized(token)) {
            throw HttpFailure(
                401,
                "unauthorized",
                "配对令牌缺失或已失效，请在计时岛重新生成配对码并在 Operit 中配对",
            )
        }
    }

    private fun requireJson(request: Request) {
        val contentType = request.headers["content-type"].orEmpty().substringBefore(';').trim()
        if (!contentType.equals("application/json", ignoreCase = true)) {
            throw HttpFailure(415, "unsupported_media_type", "Content-Type 必须是 application/json")
        }
    }

    private fun errorResponse(status: Int, code: String, message: String): Response =
        Response(
            status,
            encode(ErrorEnvelope.serializer(), ErrorEnvelope(error = ApiError(code, message))),
        )

    private fun <T> encode(serializer: kotlinx.serialization.KSerializer<T>, value: T): String =
        json.encodeToString(serializer, value)

    private fun readRequest(input: InputStream): Request? {
        val requestLine = readLine(input, MAX_LINE_BYTES) ?: return null
        if (requestLine.isBlank()) throw HttpFailure(400, "bad_request", "请求行为空")
        val parts = requestLine.split(' ')
        if (parts.size != 3 || !parts[2].startsWith("HTTP/")) {
            throw HttpFailure(400, "bad_request", "HTTP 请求行格式错误")
        }
        val method = parts[0]
        val path = parts[1].substringBefore('?')
        if (!path.startsWith("/")) throw HttpFailure(400, "bad_request", "请求路径无效")
        val headers = linkedMapOf<String, String>()
        var headerCount = 0
        while (true) {
            val line = readLine(input, MAX_LINE_BYTES) ?: throw HttpFailure(400, "bad_request", "请求头不完整")
            if (line.isEmpty()) break
            headerCount += 1
            if (headerCount > MAX_HEADERS) {
                throw HttpFailure(431, "headers_too_large", "请求头数量过多")
            }
            val separator = line.indexOf(':')
            if (separator <= 0) throw HttpFailure(400, "bad_request", "请求头格式错误")
            val name = line.substring(0, separator).trim().lowercase(Locale.ROOT)
            val value = line.substring(separator + 1).trim()
            headers[name] = value
        }
        if (headers.containsKey("transfer-encoding")) {
            throw HttpFailure(501, "unsupported_transfer_encoding", "不支持分块传输编码")
        }
        val contentLength = headers["content-length"]?.let { raw ->
            raw.toIntOrNull() ?: throw HttpFailure(400, "bad_request", "Content-Length 无效")
        } ?: 0
        if (contentLength < 0) throw HttpFailure(400, "bad_request", "Content-Length 无效")
        if (contentLength > MAX_BODY_BYTES) {
            throw HttpFailure(413, "payload_too_large", "请求体超过 16 KiB 限制")
        }
        val body = ByteArray(contentLength)
        var offset = 0
        while (offset < contentLength) {
            val read = input.read(body, offset, contentLength - offset)
            if (read < 0) throw HttpFailure(400, "bad_request", "请求体不完整")
            offset += read
        }
        return Request(method, path, headers, body)
    }

    private fun readLine(input: InputStream, maxBytes: Int): String? {
        val buffer = ByteArrayOutputStream()
        while (true) {
            val byte = input.read()
            if (byte < 0) {
                if (buffer.size() == 0) return null
                throw HttpFailure(400, "bad_request", "请求行或请求头不完整")
            }
            if (byte == '\n'.code) {
                var bytes = buffer.toByteArray()
                if (bytes.isNotEmpty() && bytes.last() == '\r'.code.toByte()) {
                    bytes = bytes.copyOf(bytes.size - 1)
                }
                return String(bytes, StandardCharsets.UTF_8)
            }
            buffer.write(byte)
            if (buffer.size() > maxBytes) {
                throw HttpFailure(431, "headers_too_large", "请求行或请求头过长")
            }
        }
    }

    private suspend fun send(output: OutputStream, response: Response) {
        val body = response.body.toByteArray(StandardCharsets.UTF_8)
        val reason = REASONS[response.status] ?: "Error"
        val head = buildString {
            append("HTTP/1.1 ").append(response.status).append(' ').append(reason).append("\r\n")
            append("Content-Type: application/json; charset=utf-8\r\n")
            append("Content-Length: ").append(body.size).append("\r\n")
            append("Cache-Control: no-store\r\n")
            append("X-Content-Type-Options: nosniff\r\n")
            append("Connection: close\r\n")
            append("\r\n")
        }
        output.write(head.toByteArray(StandardCharsets.UTF_8))
        output.write(body)
        output.flush()
    }

    private fun <T> decode(serializer: kotlinx.serialization.KSerializer<T>, body: ByteArray): T? =
        try {
            json.decodeFromString(serializer, String(body, StandardCharsets.UTF_8))
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }

    private fun closeQuietly(socket: Socket) {
        runCatching { socket.close() }
    }

    private data class Request(
        val method: String,
        val path: String,
        val headers: Map<String, String>,
        val body: ByteArray,
    )

    private data class Response(val status: Int, val body: String)

    private class HttpFailure(val status: Int, val code: String, detail: String) : Exception(detail)

    companion object {
        private const val LOOPBACK = "127.0.0.1"
        private const val BACKLOG = 32
        private const val MAX_CONNECTIONS = 8
        private const val MAX_BODY_BYTES = 16 * 1024
        private const val MAX_LINE_BYTES = 8 * 1024
        private const val MAX_HEADERS = 64
        private const val SOCKET_TIMEOUT_MS = 5_000
        private val KNOWN_PATHS = setOf("/v1/pair", "/v1/status", "/v1/command")
        private val REASONS = mapOf(
            200 to "OK",
            400 to "Bad Request",
            401 to "Unauthorized",
            403 to "Forbidden",
            404 to "Not Found",
            405 to "Method Not Allowed",
            413 to "Payload Too Large",
            415 to "Unsupported Media Type",
            429 to "Too Many Requests",
            431 to "Request Header Fields Too Large",
            500 to "Internal Server Error",
            501 to "Not Implemented",
        )
    }
}
