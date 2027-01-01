package com.pocketpilot.core.cast

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.net.InetAddress
import java.net.Socket

class SingleFileHttpServerTest {

    private lateinit var tempFile: File
    private lateinit var payload: ByteArray
    private var server: SingleFileHttpServer? = null

    @Before
    fun setUp() {
        payload = ByteArray(1024) { idx -> (idx % 251).toByte() }
        tempFile = File.createTempFile("pp-cast-test-", ".mp4")
        tempFile.writeBytes(payload)
    }

    @After
    fun tearDown() {
        server?.stop()
        server = null
        tempFile.delete()
    }

    private fun startServer(
        allowClientAddress: (InetAddress) -> Boolean = SingleFileHttpServer::isLanOrLoopbackAddress,
        useSeekableStream: Boolean = true,
    ): SingleFileHttpServer {
        val source = LocalMediaSource(
            mimeType = "video/mp4",
            contentLength = payload.size.toLong(),
            openStream = { FileInputStream(tempFile) },
            openStreamAt = if (useSeekableStream) {
                { offset ->
                    val fis = FileInputStream(tempFile)
                    fis.channel.position(offset)
                    fis
                }
            } else {
                null
            },
        )
        return SingleFileHttpServer(
            mediaSource = source,
            safeExtension = "mp4",
            allowClientAddress = allowClientAddress,
        ).also {
            it.start(InetAddress.getLoopbackAddress())
            server = it
        }
    }

    @Test
    fun getReturnsFullFileWithHardenedHeaders() {
        val srv = startServer()
        assertTrue(srv.token.length >= 32)
        assertTrue(srv.exactPath.matches(Regex("^/[A-Za-z0-9_-]{32,}/media\\.mp4$")))

        val response = sendRawRequest(srv.port, "GET", srv.exactPath)

        assertEquals(200, response.statusCode)
        assertEquals("video/mp4", response.headers["content-type"])
        assertEquals(payload.size.toString(), response.headers["content-length"])
        assertEquals("bytes", response.headers["accept-ranges"])
        assertEquals("no-store", response.headers["cache-control"])
        assertEquals("nosniff", response.headers["x-content-type-options"])
        assertEquals("close", response.headers["connection"])
        assertArrayEquals(payload, response.body)
    }

    @Test
    fun headReturnsHeadersWithZeroBodyBytes() {
        val srv = startServer()
        val response = sendRawRequest(srv.port, "HEAD", srv.exactPath)

        assertEquals(200, response.statusCode)
        assertEquals(payload.size.toString(), response.headers["content-length"])
        assertEquals("no-store", response.headers["cache-control"])
        assertEquals("nosniff", response.headers["x-content-type-options"])
        assertEquals(0, response.body.size)
    }

    @Test
    fun getWithByteRangeReturns206PartialContent() {
        val srv = startServer(useSeekableStream = true)
        val response = sendRawRequest(
            port = srv.port,
            method = "GET",
            target = srv.exactPath,
            headers = mapOf("Range" to "bytes=100-249"),
        )

        assertEquals(206, response.statusCode)
        assertEquals("bytes 100-249/1024", response.headers["content-range"])
        assertEquals("150", response.headers["content-length"])
        assertEquals("no-store", response.headers["cache-control"])
        assertEquals("nosniff", response.headers["x-content-type-options"])
        assertArrayEquals(payload.copyOfRange(100, 250), response.body)
    }

    @Test
    fun getWithSuffixRangeUsingFallbackSkipReturns206() {
        val srv = startServer(useSeekableStream = false)
        val response = sendRawRequest(
            port = srv.port,
            method = "GET",
            target = srv.exactPath,
            headers = mapOf("Range" to "bytes=-64"),
        )

        assertEquals(206, response.statusCode)
        assertEquals("bytes 960-1023/1024", response.headers["content-range"])
        assertEquals("64", response.headers["content-length"])
        assertArrayEquals(payload.copyOfRange(960, 1024), response.body)
    }

    @Test
    fun getWithOutOfRangeHeaderReturns416() {
        val srv = startServer()
        val response = sendRawRequest(
            port = srv.port,
            method = "GET",
            target = srv.exactPath,
            headers = mapOf("Range" to "bytes=5000-6000"),
        )

        assertEquals(416, response.statusCode)
        assertEquals("bytes */1024", response.headers["content-range"])
        assertEquals(0, response.body.size)
    }

    @Test
    fun wrongTokenAndTraversalAndQueryPathsReturn404() {
        val srv = startServer()
        val badTargets = listOf(
            "/",
            "/wrongtoken/media.mp4",
            "${srv.exactPath}extra",
            "${srv.exactPath}?download=1",
            "${srv.exactPath}#frag",
            "/${srv.token}/../media.mp4",
            "/${srv.token}/%2e%2e/media.mp4",
            "/${srv.token}/%2E%2E/secret",
            "/${srv.token}\\media.mp4",
            "/etc/passwd",
        )
        for (target in badTargets) {
            val response = sendRawRequest(srv.port, "GET", target)
            assertEquals("Expected 404 for '$target'", 404, response.statusCode)
            assertEquals("no-store", response.headers["cache-control"])
            assertEquals("nosniff", response.headers["x-content-type-options"])
            assertEquals(0, response.body.size)
        }
    }

    @Test
    fun nonGetOrHeadMethodsReturn405() {
        val srv = startServer()
        for (method in listOf("POST", "PUT", "DELETE", "OPTIONS")) {
            val response = sendRawRequest(srv.port, method, srv.exactPath)
            assertEquals("Expected 405 for $method", 405, response.statusCode)
            assertEquals("GET, HEAD", response.headers["allow"])
            assertEquals(0, response.body.size)
        }
    }

    @Test
    fun disallowedClientAddressReturns403() {
        val srv = startServer(allowClientAddress = { false })
        val response = sendRawRequest(srv.port, "GET", srv.exactPath)

        assertEquals(403, response.statusCode)
        assertEquals("no-store", response.headers["cache-control"])
        assertEquals("nosniff", response.headers["x-content-type-options"])
        assertEquals(0, response.body.size)
    }

    @Test
    fun stopClosesListeningSocketAndRefusesNewConnections() {
        val srv = startServer()
        val boundPort = srv.port
        assertTrue(srv.isRunning)

        srv.stop()
        assertFalse(srv.isRunning)
        // Idempotent second stop
        srv.stop()

        val connectedAfterStop = try {
            Socket(InetAddress.getLoopbackAddress(), boundPort).use { true }
        } catch (_: IOException) {
            false
        }
        assertFalse("Server socket must refuse connections after stop()", connectedAfterStop)
    }

    private data class HttpResponse(
        val statusCode: Int,
        val headers: Map<String, String>,
        val body: ByteArray,
    )

    private fun sendRawRequest(
        port: Int,
        method: String,
        target: String,
        headers: Map<String, String> = emptyMap(),
    ): HttpResponse {
        Socket(InetAddress.getLoopbackAddress(), port).use { socket ->
            socket.soTimeout = 5_000
            val req = buildString {
                append("$method $target HTTP/1.1\r\n")
                append("Host: 127.0.0.1:$port\r\n")
                for ((k, v) in headers) {
                    append("$k: $v\r\n")
                }
                append("\r\n")
            }
            val out = socket.getOutputStream()
            out.write(req.toByteArray(Charsets.US_ASCII))
            out.flush()

            val raw = ByteArrayOutputStream()
            val input = socket.getInputStream()
            val buf = ByteArray(4096)
            while (true) {
                val read = input.read(buf)
                if (read == -1) break
                raw.write(buf, 0, read)
            }
            val allBytes = raw.toByteArray()
            val delimiter = "\r\n\r\n".toByteArray(Charsets.US_ASCII)
            val headerEnd = indexOf(allBytes, delimiter)
            assertTrue("Missing HTTP header terminator", headerEnd >= 0)

            val headerText = String(allBytes, 0, headerEnd, Charsets.US_ASCII)
            val lines = headerText.split("\r\n")
            val statusCode = lines.first().split(' ')[1].toInt()
            val parsedHeaders = lines.drop(1).associate { line ->
                val colon = line.indexOf(':')
                line.substring(0, colon).trim().lowercase() to line.substring(colon + 1).trim()
            }
            val bodyBytes = allBytes.copyOfRange(headerEnd + delimiter.size, allBytes.size)
            return HttpResponse(statusCode, parsedHeaders, bodyBytes)
        }
    }

    private fun indexOf(haystack: ByteArray, needle: ByteArray): Int {
        outer@ for (i in 0..(haystack.size - needle.size)) {
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) continue@outer
            }
            return i
        }
        return -1
    }
}
