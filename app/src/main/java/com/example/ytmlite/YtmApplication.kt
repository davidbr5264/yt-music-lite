package com.example.ytmlite

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.example.ytmlite.network.OkHttpDownloader
import okhttp3.OkHttpClient
import okio.Path.Companion.toOkioPath
import org.schabi.newpipe.extractor.NewPipe
import java.util.concurrent.TimeUnit

class YtmApplication : Application(), SingletonImageLoader.Factory {

    companion object {
        /** One shared client (and connection pool) for extraction, streaming and thumbnails. */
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

    /**
     * Coil would otherwise create its own OkHttpClient and a 250 MB disk cache.
     * Reuse our client and keep the caches small for a "lite" app.
     */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { okHttpClient })) }
            .memoryCache {
                MemoryCache.Builder().maxSizePercent(context, 0.10).build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("thumbnails").toOkioPath())
                    .maxSizeBytes(32L * 1024 * 1024)
                    .build()
            }
            .build()
}
