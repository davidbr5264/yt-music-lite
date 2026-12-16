package com.example.ytmlite.network

import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import java.util.concurrent.TimeUnit

class OkHttpDownloader(
    client: OkHttpClient
) : Downloader() {

    // Same pool/dispatcher as the player's client, plus a hard cap per extractor request.
    // (A call timeout must NOT be on the shared client: it would also cut off long audio streams.)
    private val client: OkHttpClient = client.newBuilder()
        .callTimeout(60, TimeUnit.SECONDS)
        .build()

    companion object {
        /** Same desktop UA the extractor's own reference downloader uses. */
        const val WEB_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:153.0) Gecko/20100101 Firefox/153.0"
    }

    override fun execute(request: Request): Response {
        val httpMethod = request.httpMethod()
        val dataToSend = request.dataToSend()

        val requestBody = when {
            dataToSend != null -> dataToSend.toRequestBody(null)
            httpMethod.equals("POST", ignoreCase = true) ||
                httpMethod.equals("PUT", ignoreCase = true) -> ByteArray(0).toRequestBody(null)
            else -> null
        }

        val builder = okhttp3.Request.Builder()
            .method(httpMethod, requestBody)
            .url(request.url())
            .header("User-Agent", WEB_USER_AGENT) // default; extractor headers below may override

        request.headers().forEach { (name, values) ->
            builder.removeHeader(name)
            values.forEach { builder.addHeader(name, it) }
        }

        client.newCall(builder.build()).execute().use { response ->
            // 403 with an HTML body is Google's block page, not a broken request
            val blockPage = response.code == 403 &&
                response.header("Content-Type").orEmpty().startsWith("text/html")
            if (response.code == 429 || blockPage) {
                throw ReCaptchaException("reCaptcha Challenge requested", request.url())
            }
            return Response(
                response.code,
                response.message,
                response.headers.toMultimap(),
                response.body?.string(),
                response.request.url.toString()
            )
        }
    }
}
