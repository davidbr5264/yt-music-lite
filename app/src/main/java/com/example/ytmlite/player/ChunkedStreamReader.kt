package com.example.ytmlite.player

import java.io.IOException
import java.io.InputStream

/** How an audio byte range is asked for. */
enum class RequestStyle {
    /** What the NewPipe app sends: POST with a `range=` query parameter. */
    POST_RANGE_PARAM,

    /** A plain GET with a `Range` header, used when YouTube refuses the POST form. */
    GET_RANGE_HEADER
}

class HttpReply(val code: Int, val body: InputStream?, private val onClose: () -> Unit = {}) {
    fun close() = onClose()
}

fun interface StreamTransport {
    @Throws(IOException::class)
    fun request(url: String, userAgent: String, style: RequestStyle, start: Long, end: Long): HttpReply
}

/**
 * Reads a googlevideo stream as a series of small, bounded ranges (never one open-ended
 * request). On a refusal it tries the other request style, then a freshly resolved URL.
 *
 * Pure JVM code so it can be unit tested. Not thread safe: one instance per data source.
 */
class ChunkedStreamReader(
    private val transport: StreamTransport,
    private val resolve: () -> ResolvedStream,
    private val invalidate: () -> Unit,
    private var style: RequestStyle = RequestStyle.POST_RANGE_PARAM,
    private val chunkSize: Long = 512 * 1024L
) {
    private var stream: ResolvedStream? = null
    private var reply: HttpReply? = null
    private var position = 0L
    private var limit: Long? = null
    private var chunkRemaining = 0L
    private var chunkReceived = 0L
    private var finished = false

    /** Size of the whole file, when the URL says so. */
    var totalLength: Long? = null
        private set

    /** The style that last worked, so the next track can start with it. */
    val workingStyle: RequestStyle get() = style

    /** Returns how many bytes can be read from [start], or null if unknown. */
    fun open(start: Long, length: Long?): Long? {
        close()
        finished = false
        val resolved = resolve()
        stream = resolved
        totalLength = contentLength(resolved.url)
        position = start
        limit = listOfNotNull(length?.let { start + it }, totalLength).minOrNull()
        val end = limit
        if (end != null && position >= end) finished = true else nextChunk()
        return limit?.let { (it - start).coerceAtLeast(0) }
    }

    /** Same contract as InputStream.read: -1 at the end. */
    fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        while (true) {
            if (finished) return -1
            val body = reply?.body
            if (body != null && chunkRemaining > 0) {
                val n = body.read(buffer, offset, minOf(length.toLong(), chunkRemaining).toInt())
                if (n > 0) {
                    position += n
                    chunkRemaining -= n
                    chunkReceived += n
                    return n
                }
            }
            // This chunk is used up (or the server cut it short)
            val end = limit
            if (end != null && position >= end) {
                finished = true
            } else if (end == null && chunkRemaining > 0) {
                finished = true // unknown size: a short chunk is the last one
            } else {
                if (chunkReceived == 0L) throw IOException("YouTube sent an empty audio response")
                nextChunk()
            }
        }
    }

    fun close() {
        reply?.close()
        reply = null
        chunkRemaining = 0
        chunkReceived = 0
    }

    private fun nextChunk() {
        close()
        val last = minOf(position + chunkSize, limit ?: Long.MAX_VALUE) - 1
        var code = 0
        repeat(2) { attempt ->
            val current = stream ?: throw IOException("Stream is not open")
            for (candidate in listOf(style) + RequestStyle.values().filter { it != style }) {
                val r = transport.request(current.url, current.userAgent, candidate, position, last)
                code = r.code
                val ok = code == 206 ||
                    (code == 200 && (candidate == RequestStyle.POST_RANGE_PARAM || position == 0L))
                if (ok) {
                    style = candidate
                    reply = r
                    chunkRemaining = last - position + 1
                    return
                }
                r.close()
                if (code == 416 && limit == null) {
                    finished = true
                    return
                }
                if (code != 403 && code != 410) throw IOException("Audio request failed (HTTP $code)")
            }
            if (attempt == 0) refresh()
        }
        throw IOException("YouTube refused the audio stream (HTTP $code)")
    }

    private fun refresh() {
        invalidate()
        val fresh = resolve()
        // Never splice bytes of two different files together
        if (contentLength(fresh.url) != totalLength) {
            throw IOException("The audio stream changed, please play the track again")
        }
        stream = fresh
    }

    companion object {
        private val CLEN = Regex("[?&]clen=(\\d+)")

        fun contentLength(url: String): Long? = CLEN.find(url)?.groupValues?.get(1)?.toLongOrNull()
    }
}
