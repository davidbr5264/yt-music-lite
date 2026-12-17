package com.example.ytmlite

import android.app.Application
import com.example.ytmlite.network.OkHttpDownloader
import okhttp3.OkHttpClient
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.localization.Localization
import java.util.Locale
import java.util.concurrent.TimeUnit

class YtmApplication : Application() {

    companion object {
        /** Shared by the extractor and the player (one connection pool, HTTP/2 reuse). */
        val okHttpClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .followRedirects(true)
                .build()
        }
    }

    override fun onCreate() {
        super.onCreate()
        // Device locale -> correct language/country for search results
        NewPipe.init(OkHttpDownloader(okHttpClient), Localization.fromLocale(Locale.getDefault()))
    }
}
