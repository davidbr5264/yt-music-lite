package com.example.ytmlite

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.example.ytmlite.data.LibraryRepository
import com.example.ytmlite.network.OkHttpDownloader
import okhttp3.OkHttpClient
import okio.Path.Companion.toOkioPath
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.localization.Localization
import java.util.Locale
import java.util.concurrent.TimeUnit

class YtmApplication : Application(), SingletonImageLoader.Factory {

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

    /** One library for the whole process: the screens and the download sync share it. */
    val library: LibraryRepository by lazy { LibraryRepository(this) }

    override fun onCreate() {
        super.onCreate()
        // Device locale -> correct language/country for search results
        NewPipe.init(OkHttpDownloader(okHttpClient), Localization.fromLocale(Locale.getDefault()))
    }

    /**
     * Album art: reuses the shared connection pool, keeps a bounded memory cache and a small
     * disk cache, so scrolling a list a second time costs no network.
     */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { okHttpClient })) }
            .memoryCache { MemoryCache.Builder().maxSizePercent(context, 0.15).build() }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("images").toOkioPath())
                    .maxSizeBytes(48L * 1024 * 1024)
                    .build()
            }
            .crossfade(true)
            .build()
}
