package com.example.ytmlite.player

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.ContentMetadata
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

/** Network side of playback: resolves a watch URL and reads its audio in chunks. */
@OptIn(UnstableApi::class)
class YoutubeDataSource(
    private val client: OkHttpClient,
    private val caches: List<Cache>
) : BaseDataSource(true) {

    class Factory(private val client: OkHttpClient, private val caches: List<Cache>) : DataSource.Factory {
        override fun createDataSource(): DataSource = YoutubeDataSource(client, caches)
    }

    private var reader: ChunkedStreamReader? = null
    private var uri: Uri? = null

    override fun open(dataSpec: DataSpec): Long {
        val trackUrl = dataSpec.uri.toString()
        if (!StreamResolverPatterns.isWatchUrl(trackUrl)) throw IOException("Not a YouTube track")
        val quality = CacheKeys.qualityOf(dataSpec.key)
        uri = dataSpec.uri
        transferInitializing(dataSpec)

        val chunked = ChunkedStreamReader(
            transport = ::request,
            resolve = { StreamResolver.resolve(trackUrl, quality) },
            invalidate = { StreamResolver.invalidate(trackUrl, quality) },
            style = preferredStyle
        )
        val length = chunked.open(
            dataSpec.position,
            dataSpec.length.takeIf { it != C.LENGTH_UNSET.toLong() }
        )
        preferredStyle = chunked.workingStyle
        reader = chunked

        // A half-cached song must be completed with the same file it was started with
        val key = dataSpec.key
        val actual = chunked.totalLength
        if (key != null && actual != null) {
            for (cache in caches) {
                val cached = ContentMetadata.getContentLength(cache.getContentMetadata(key))
                if (cached != C.LENGTH_UNSET.toLong() && cached != actual) {
                    chunked.close()
                    cache.removeResource(key)
                    throw IOException("Cached audio was outdated, please play the track again")
                }
            }
        }

        transferStarted(dataSpec)
        return length ?: C.LENGTH_UNSET.toLong()
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        val n = reader?.read(buffer, offset, length) ?: -1
        if (n == -1) return C.RESULT_END_OF_INPUT
        bytesTransferred(n)
        return n
    }

    /** The watch URL, never the googlevideo one: the cache would remember it as a redirect. */
    override fun getUri(): Uri? = uri

    override fun close() {
        val wasOpen = reader != null
        reader?.close()
        reader = null
        uri = null
        if (wasOpen) transferEnded()
    }

    private fun request(
        url: String, userAgent: String, style: RequestStyle, start: Long, end: Long
    ): HttpReply {
        var target = url
        if (target.contains("/videoplayback") && !target.contains("&rn=")) {
            target += "&rn=${requestNumber.getAndIncrement()}"
        }
        val builder = Request.Builder()
            .header("User-Agent", userAgent)
            .header("Accept-Encoding", "identity")
            .header("TE", "trailers")
        when (style) {
            RequestStyle.POST_RANGE_PARAM -> builder
                .url("$target&range=$start-$end")
                .post(POST_BODY.toRequestBody(null))
            RequestStyle.GET_RANGE_HEADER -> builder
                .url(target)
                .header("Range", "bytes=$start-$end")
                .get()
        }
        val response = client.newCall(builder.build()).execute()
        return HttpReply(response.code, response.body?.byteStream()) { response.close() }
    }

    private companion object {
        val POST_BODY = byteArrayOf(0x78, 0)

        /** `rn` ("request number") query parameter googlevideo expects to see counting up. */
        val requestNumber = AtomicInteger(0)

        @Volatile
        var preferredStyle = RequestStyle.POST_RANGE_PARAM
    }
}
