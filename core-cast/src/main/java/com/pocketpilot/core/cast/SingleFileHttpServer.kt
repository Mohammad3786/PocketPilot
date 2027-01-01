package com.pocketpilot.core.cast

import java.io.BufferedOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadFactory
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Abstraction for the single user-selected media stream served over LAN while casting.
 */
data class LocalMediaSource(
    val mimeType: String,
    val contentLength: Long?,
    val openStream: () -> InputStream,
    val openStreamAt: ((offset: Long) -> InputStream)? = null,
)

/**
 * Minimal, hardened single-file HTTP/1.1 server for Google Cast Default Media Receiver.
 *
 * Security invariants:
 * - Serves ONLY the single configured [mediaSource] at `/<token>/media.<ext>`.
 * - Token is generated from [SecureRandom] (24 bytes, Base64 URL-safe without padding).
 * - Token/path validation uses constant-time [MessageDigest.isEqual].
 * - Rejects path traversal, percent-encoding, backslashes, queries, and fragments with 404.
 * - Allows only GET and HEAD (405 otherwise).
 * - Blocks disallowed client IP addresses (403, defaults to site-local or loopback only).
 * - Never logs URLs, tokens, file names, or URIs.
 * - [stop] immediately closes the listening socket and all active client sockets.
 */
class SingleFileHttpServer(
    private val mediaSource: LocalMediaSource,
    safeExtension: String,
    private val allowClientAddress: (InetAddress) -> Boolean = ::isLanOrLoopbackAddress,
) {
    private val normalizedExtension = safeExtension
        .lowercase(Locale.ROOT)
        .filter { it in 'a'..'z' || it in '0'..'9' }
        .ifEmpty { "bin" }

    val token: String = generateSecureToken()
    val exactPath: String = "/$token/media.$normalizedExtension"
    private val exactPathBytes: ByteArray = exactPath.toByteArray(Charsets.US_ASCII)

    private val running = AtomicBoolean(false)
    private val activeSockets = ConcurrentHashMap.newKeySet<Socket>()
    private val threadCounter = AtomicInteger(0)

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var acceptThread: Thread? = null

    @Volatile
    private var workerPool: ThreadPoolExecutor? = null

    val port: Int
        get() = serverSocket?.localPort ?: -1

    val isRunning: Boolean
        get() = running.get()

    /**
     * Binds an ephemeral TCP port and begins serving requests on background daemon threads.
     * Returns the bound port number.
     */
    @Synchronized
    fun start(bindAddress: InetAddress? = null): Int {
        check(!running.get()) { "SingleFileHttpServer is already running." }

        val socket = ServerSocket(0, LISTEN_BACKLOG, bindAddress)
        serverSocket = socket

        val pool = ThreadPoolExecutor(
            0,
            MAX_CONCURRENT_CLIENTS,
            30L,
            TimeUnit.SECONDS,
            SynchronousQueue(),
            DaemonThreadFactory("pp-cast-http-worker", threadCounter),
        ) { rejected, _ ->
            // Reject excess concurrency silently without queuing unbounded memory.
            if (rejected is ClientTask) {
                rejected.closeQuietly()
            }
        }
        workerPool = pool
        running.set(true)

        val thread = Thread({ acceptLoop(socket, pool) }, "pp-cast-http-accept").apply {
            isDaemon = true
        }
        acceptThread = thread
        thread.start()

        return socket.localPort
    }

    /**
     * Builds the ephemeral Cast URL for the given LAN host IPv4 address.
     * Never log the returned string.
     */
    fun mediaUrl(hostAddress: String): String {
        val boundPort = port
        check(boundPort > 0) { "Server has not been started." }
        return "http://$hostAddress:$boundPort$exactPath"
    }

    /**
     * Immediately stops accepting connections and closes all active sockets and worker threads.
     * Safe to call multiple times.
     */
    fun stop() {
        if (!running.compareAndSet(true, false) && serverSocket == null) {
            return
        }

        val ss = serverSocket
        serverSocket = null
        closeQuietly(ss)

        val snapshot = activeSockets.toList()
        activeSockets.clear()
        for (client in snapshot) {
            closeQuietly(client)
        }

        workerPool?.shutdownNow()
        workerPool = null

        acceptThread?.interrupt()
        acceptThread = null
    }

    private fun acceptLoop(ss: ServerSocket, pool: ThreadPoolExecutor) {
        while (running.get() && !ss.isClosed) {
            val client = try {
                ss.accept()
            } catch (_: IOException) {
                break
            }

            if (!running.get()) {
                closeQuietly(client)
                break
            }

            activeSockets.add(client)
            try {
                pool.execute(ClientTask(client))
            } catch (_: RuntimeException) {
                activeSockets.remove(client)
                closeQuietly(client)
            }
        }
    }

    private inner class ClientTask(private val socket: Socket) : Runnable {

        fun closeQuietly() {
            activeSockets.remove(socket)
            closeQuietly(socket)
        }

        override fun run() {
            try {
                socket.soTimeout = CLIENT_TIMEOUT_MS
                socket.tcpNoDelay = true
                handleClient(socket)
            } catch (_: IOException) {
                // Client disconnected, timed out, or server stopped.
            } finally {
                activeSockets.remove(socket)
                closeQuietly(socket)
            }
        }
    }

    private fun handleClient(socket: Socket) {
        val output = BufferedOutputStream(socket.getOutputStream(), STREAM_BUFFER_SIZE)

        val remoteAddress = socket.inetAddress
        if (remoteAddress == null || !allowClientAddress(remoteAddress)) {
            writeStatusOnly(output, 403, "Forbidden")
            return
        }

        val input = socket.getInputStream()
        val requestLine = readAsciiLine(input, MAX_LINE_BYTES) ?: return
        if (requestLine.isEmpty()) return

        val headers = readHeaders(input) ?: run {
            writeStatusOnly(output, 400, "Bad Request")
            return
        }

        val parts = requestLine.split(' ')
        if (parts.size != 3 || !parts[2].startsWith("HTTP/1.")) {
            writeStatusOnly(output, 400, "Bad Request")
            return
        }

        val method = parts[0]
        val rawTarget = parts[1]

        if (method != "GET" && method != "HEAD") {
            writeStatusOnly(
                output = output,
                statusCode = 405,
                reasonPhrase = "Method Not Allowed",
                extraHeaders = listOf("Allow" to "GET, HEAD"),
            )
            return
        }

        if (!isAuthorizedExactPath(rawTarget)) {
            writeStatusOnly(output, 404, "Not Found")
            return
        }

        val totalLength = mediaSource.contentLength?.takeIf { it >= 0L }
        val rangeHeader = headers["range"]
        val rangeResult = HttpRangeParser.parse(rangeHeader, totalLength)

        when (rangeResult) {
            ByteRangeResult.Unsatisfiable -> {
                val contentRange = if (totalLength != null) "bytes */$totalLength" else "bytes */*"
                writeStatusOnly(
                    output = output,
                    statusCode = 416,
                    reasonPhrase = "Range Not Satisfiable",
                    extraHeaders = listOf("Content-Range" to contentRange),
                )
            }

            is ByteRangeResult.Partial -> {
                val resolvedTotal = totalLength ?: return writeStatusOnly(output, 416, "Range Not Satisfiable")
                servePartial(
                    output = output,
                    isHead = method == "HEAD",
                    start = rangeResult.start,
                    end = rangeResult.end,
                    totalLength = resolvedTotal,
                )
            }

            ByteRangeResult.Full -> {
                serveFull(
                    output = output,
                    isHead = method == "HEAD",
                    totalLength = totalLength,
                )
            }
        }
    }

    private fun isAuthorizedExactPath(rawTarget: String): Boolean {
        if (rawTarget.isEmpty() || !rawTarget.startsWith('/')) return false
        if (rawTarget.contains('?') ||
            rawTarget.contains('#') ||
            rawTarget.contains('\\') ||
            rawTarget.contains('%') ||
            rawTarget.contains("..") ||
            rawTarget.contains('\u0000')
        ) {
            return false
        }
        val candidateBytes = rawTarget.toByteArray(Charsets.US_ASCII)
        return MessageDigest.isEqual(candidateBytes, exactPathBytes)
    }

    private fun serveFull(
        output: BufferedOutputStream,
        isHead: Boolean,
        totalLength: Long?,
    ) {
        val headers = mutableListOf(
            "Content-Type" to mediaSource.mimeType,
            "Accept-Ranges" to "bytes",
        )
        if (totalLength != null) {
            headers.add("Content-Length" to totalLength.toString())
        }
        writeResponseHeaders(output, 200, "OK", headers)
        output.flush()

        if (isHead) return

        mediaSource.openStream().use { stream ->
            if (totalLength != null) {
                copyExactOrEof(stream, output, totalLength)
            } else {
                copyUntilEof(stream, output)
            }
        }
        output.flush()
    }

    private fun servePartial(
        output: BufferedOutputStream,
        isHead: Boolean,
        start: Long,
        end: Long,
        totalLength: Long,
    ) {
        val length = end - start + 1L
        val headers = listOf(
            "Content-Type" to mediaSource.mimeType,
            "Accept-Ranges" to "bytes",
            "Content-Range" to "bytes $start-$end/$totalLength",
            "Content-Length" to length.toString(),
        )
        writeResponseHeaders(output, 206, "Partial Content", headers)
        output.flush()

        if (isHead) return

        val stream = mediaSource.openStreamAt?.invoke(start)
            ?: mediaSource.openStream().also { opened ->
                try {
                    skipFully(opened, start)
                } catch (ex: Throwable) {
                    closeQuietly(opened)
                    throw ex
                }
            }
        stream.use { input ->
            copyExactOrEof(input, output, length)
        }
        output.flush()
    }

    private fun writeStatusOnly(
        output: BufferedOutputStream,
        statusCode: Int,
        reasonPhrase: String,
        extraHeaders: List<Pair<String, String>> = emptyList(),
    ) {
        val headers = extraHeaders + ("Content-Length" to "0")
        writeResponseHeaders(output, statusCode, reasonPhrase, headers)
        output.flush()
    }

    private fun writeResponseHeaders(
        output: OutputStream,
        statusCode: Int,
        reasonPhrase: String,
        headers: List<Pair<String, String>>,
    ) {
        val sb = StringBuilder(256)
        sb.append("HTTP/1.1 ").append(statusCode).append(' ').append(reasonPhrase).append("\r\n")
        for ((name, value) in headers) {
            sb.append(name).append(": ").append(value).append("\r\n")
        }
        sb.append("Cache-Control: no-store\r\n")
        sb.append("X-Content-Type-Options: nosniff\r\n")
        sb.append("Connection: close\r\n")
        sb.append("\r\n")
        output.write(sb.toString().toByteArray(Charsets.US_ASCII))
    }

    private fun readHeaders(input: InputStream): Map<String, String>? {
        val headers = HashMap<String, String>()
        var count = 0
        while (true) {
            val line = readAsciiLine(input, MAX_LINE_BYTES) ?: return null
            if (line.isEmpty()) break
            count++
            if (count > MAX_HEADER_COUNT) return null
            val colon = line.indexOf(':')
            if (colon <= 0) return null
            val key = line.substring(0, colon).trim().lowercase(Locale.ROOT)
            val value = line.substring(colon + 1).trim()
            headers[key] = value
        }
        return headers
    }

    private fun readAsciiLine(input: InputStream, maxBytes: Int): String? {
        val buffer = StringBuilder()
        var count = 0
        var sawCr = false
        while (true) {
            val b = input.read()
            if (b == -1) {
                return if (buffer.isEmpty()) null else buffer.toString()
            }
            if (b == '\n'.code) {
                return buffer.toString()
            }
            if (b == '\r'.code) {
                sawCr = true
                continue
            }
            if (sawCr) {
                // Unexpected bare CR inside line.
                return null
            }
            count++
            if (count > maxBytes) return null
            buffer.append(b.toChar())
        }
    }

    private fun copyExactOrEof(input: InputStream, output: OutputStream, byteCount: Long) {
        val buffer = ByteArray(STREAM_BUFFER_SIZE)
        var remaining = byteCount
        while (remaining > 0L && running.get()) {
            val toRead = minOf(buffer.size.toLong(), remaining).toInt()
            val read = input.read(buffer, 0, toRead)
            if (read == -1) break
            output.write(buffer, 0, read)
            remaining -= read
        }
    }

    private fun copyUntilEof(input: InputStream, output: OutputStream) {
        val buffer = ByteArray(STREAM_BUFFER_SIZE)
        while (running.get()) {
            val read = input.read(buffer)
            if (read == -1) break
            output.write(buffer, 0, read)
        }
    }

    private class DaemonThreadFactory(
        private val prefix: String,
        private val counter: AtomicInteger,
    ) : ThreadFactory {
        private val delegate = Executors.defaultThreadFactory()
        override fun newThread(runnable: Runnable): Thread {
            return delegate.newThread(runnable).apply {
                name = "$prefix-${counter.incrementAndGet()}"
                isDaemon = true
            }
        }
    }

    companion object {
        private const val TOKEN_BYTES = 24
        private const val LISTEN_BACKLOG = 16
        private const val MAX_CONCURRENT_CLIENTS = 16
        private const val MAX_LINE_BYTES = 4096
        private const val MAX_HEADER_COUNT = 64
        private const val CLIENT_TIMEOUT_MS = 10_000
        private const val STREAM_BUFFER_SIZE = 64 * 1024

        private val secureRandom = SecureRandom()

        fun generateSecureToken(): String {
            val bytes = ByteArray(TOKEN_BYTES)
            secureRandom.nextBytes(bytes)
            return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        }

        fun isLanOrLoopbackAddress(address: InetAddress): Boolean {
            return address.isLoopbackAddress || address.isSiteLocalAddress
        }

        fun skipFully(input: InputStream, bytesToSkip: Long) {
            var remaining = bytesToSkip
            val scratch = ByteArray(8192)
            while (remaining > 0L) {
                val skipped = input.skip(remaining)
                if (skipped > 0L) {
                    remaining -= skipped
                } else {
                    val toRead = minOf(scratch.size.toLong(), remaining).toInt()
                    val read = input.read(scratch, 0, toRead)
                    if (read == -1) {
                        throw EOFException("Stream ended before requested offset")
                    }
                    remaining -= read
                }
            }
        }

        /**
         * Resolves a non-loopback site-local IPv4 address for the phone on the local network.
         * Prefers Wi-Fi/Ethernet interfaces (`wlan*`, `eth*`, `ap*`).
         */
        fun resolveLanIpv4Address(): String? {
            return try {
                val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                val candidates = mutableListOf<Pair<Int, String>>()
                for (iface in interfaces) {
                    if (!iface.isUp || iface.isLoopback || iface.isVirtual) continue
                    val name = iface.name.orEmpty().lowercase(Locale.ROOT)
                    val priority = when {
                        name.startsWith("wlan") -> 0
                        name.startsWith("eth") -> 1
                        name.startsWith("ap") -> 2
                        else -> 3
                    }
                    for (addr in iface.inetAddresses) {
                        if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                            candidates.add(priority to addr.hostAddress.orEmpty())
                        }
                    }
                }
                candidates
                    .filter { it.second.isNotEmpty() }
                    .minByOrNull { it.first }
                    ?.second
            } catch (_: Exception) {
                null
            }
        }

        private fun closeQuietly(closeable: AutoCloseable?) {
            try {
                closeable?.close()
            } catch (_: Exception) {
                // Ignore close errors during cleanup.
            }
        }
    }
}
