package com.plcoding.foldio.downloads.data

import com.plcoding.foldio.core.data.paging.DataErrorException
import com.plcoding.foldio.core.domain.util.DataError
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Pins the *streaming* ranged-fetch contract of
 * [DownloadApiService.fetchCiphertextRangeStreaming] (W5b / ADR-027) against
 * literal MockEngine responses for each status the resume loop branches on:
 * 206 append, 200 full-restart, 416 already-complete, 403/404/401 failure.
 * Asserts the `Range: bytes=$startByte-` header, the emitted [RangeEvent.Header]
 * flags, the streamed [RangeEvent.Chunk] bytes, and that HTTP errors are thrown
 * as [DataErrorException] rather than emitted.
 */
class DownloadApiServiceRangeTest {

    private val presignedUrl = "https://s3.example.com/bucket/envelope.bin?sig=abc"

    /** Drains the cold flow into the first [RangeEvent.Header] + concatenated chunk bytes. */
    private class Collected {
        var header: RangeEvent.Header? = null
        private val bytes = mutableListOf<Byte>()
        fun accept(event: RangeEvent) {
            when (event) {
                is RangeEvent.Header -> header = event
                is RangeEvent.Chunk -> bytes.addAll(event.bytes.asList())
            }
        }
        fun streamed(): ByteArray = bytes.toByteArray()
    }

    private suspend fun DownloadApiService.collectRange(startByte: Long): Collected {
        val collected = Collected()
        fetchCiphertextRangeStreaming(presignedUrl, startByte).collect { collected.accept(it) }
        return collected
    }

    @Test
    fun `206 streams the slice and emits an append header`() = runTest {
        val slice = byteArrayOf(4, 5, 6, 7)
        var sentRange: String? = null
        val service = serviceReturning(
            captureRange = { sentRange = it },
            status = HttpStatusCode.PartialContent,
            body = slice,
            headers = headersOf(HttpHeaders.ContentRange, "bytes 4-7/8"),
        )

        val collected = service.collectRange(startByte = 4)

        val header = assertNotNull(collected.header, "a Header must be emitted")
        assertFalse(header.isFullRestart)
        assertFalse(header.alreadyComplete)
        assertEquals(8L, header.totalLength)
        assertContentEquals(slice, collected.streamed())
        assertEquals("bytes=4-", sentRange)
    }

    @Test
    fun `200 emits a restart header then streams from zero`() = runTest {
        val whole = byteArrayOf(0, 1, 2, 3, 4, 5)
        val service = serviceReturning(
            captureRange = {},
            status = HttpStatusCode.OK,
            body = whole,
            headers = headersOf(HttpHeaders.ContentLength, "6"),
        )

        val collected = service.collectRange(startByte = 4)

        val header = assertNotNull(collected.header)
        assertTrue(header.isFullRestart, "200 must signal a from-zero restart")
        assertFalse(header.alreadyComplete)
        assertEquals(6L, header.totalLength)
        assertContentEquals(whole, collected.streamed())
    }

    @Test
    fun `416 emits an already-complete header and streams nothing`() = runTest {
        val service = serviceReturning(
            captureRange = {},
            status = HttpStatusCode.RequestedRangeNotSatisfiable,
            body = ByteArray(0),
            headers = headersOf(),
        )

        val collected = service.collectRange(startByte = 1024)

        val header = assertNotNull(collected.header)
        assertTrue(header.alreadyComplete)
        assertFalse(header.isFullRestart)
        assertEquals(1024L, header.totalLength)
        assertEquals(0, collected.streamed().size, "nothing streamed")
    }

    @Test
    fun `403 throws FORBIDDEN so caller refreshes the URL`() = runTest {
        assertThrowsStatus(HttpStatusCode.Forbidden, DataError.Remote.FORBIDDEN)
    }

    @Test
    fun `404 throws NOT_FOUND`() = runTest {
        assertThrowsStatus(HttpStatusCode.NotFound, DataError.Remote.NOT_FOUND)
    }

    @Test
    fun `401 throws UNAUTHORIZED`() = runTest {
        assertThrowsStatus(HttpStatusCode.Unauthorized, DataError.Remote.UNAUTHORIZED)
    }

    @Test
    fun `206 without Content-Range yields null totalLength`() = runTest {
        val slice = byteArrayOf(9, 9)
        val service = serviceReturning(
            captureRange = {},
            status = HttpStatusCode.PartialContent,
            body = slice,
            headers = headersOf(),
        )

        val collected = service.collectRange(startByte = 0)

        assertEquals(null, assertNotNull(collected.header).totalLength)
        assertContentEquals(slice, collected.streamed())
    }

    private suspend fun assertThrowsStatus(status: HttpStatusCode, expected: DataError.Remote) {
        val collected = Collected()
        val service = serviceReturning(
            captureRange = {},
            status = status,
            body = ByteArray(0),
            headers = headersOf(),
        )

        val thrown = assertFailsWith<DataErrorException> {
            service.fetchCiphertextRangeStreaming(presignedUrl, startByte = 0)
                .collect { collected.accept(it) }
        }
        assertEquals(expected, thrown.dataError)
        assertEquals(0, collected.streamed().size, "no bytes streamed on a failure")
        assertEquals(null, collected.header, "no header emitted on a failure")
    }

    private fun serviceReturning(
        captureRange: (String?) -> Unit,
        status: HttpStatusCode,
        body: ByteArray,
        headers: io.ktor.http.Headers,
    ): DownloadApiService {
        val engine = MockEngine { request ->
            captureRange(request.headers[HttpHeaders.Range])
            respond(
                content = ByteReadChannel(body),
                status = status,
                headers = headers,
            )
        }
        return DownloadApiService(HttpClient(engine))
    }
}
