package com.example.ytmlite

import android.app.Application
import com.example.ytmlite.network.OkHttpDownloader
import okhttp3.OkHttpClient
import org.schabi.newpipe.extractor.NewPipe
import java.util.concurrent.TimeUnit

class YtmApplication : Application() {

    companion object {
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
        NewPipe.init(OkHttpDownloader(okHttpClient))
    }
}
