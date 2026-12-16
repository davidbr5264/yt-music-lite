package com.example.ytmlite

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.example.ytmlite.network.OkHttpDownloader
import okhttp3.Dns
import okhttp3.OkHttpClient
import okio.Path.Companion.toOkioPath
import org.schabi.newpipe.extractor.NewPipe
import java.net.Inet4Address
import java.net.InetAddress
import java.util.concurrent.TimeUnit

class YtmApplication : Application(), SingletonImageLoader.Factory {

    companion object {
        /**
         * googlevideo URLs are signed for the IP that resolved them, and YouTube's bot check is
         * often applied per address family (mobile IPv6 ranges get flagged first). Using IPv4
         * whenever available keeps extraction and streaming on the same address.
         */
        private object Ipv4PreferredDns : Dns {
            override fun lookup(hostname: String): List<InetAddress> {
                val all = Dns.SYSTEM.lookup(hostname)
                return all.filterIsInstance<Inet4Address>().ifEmpty { all }
            }
        }

        /** One shared client (and connection pool) for extraction, streaming and thumbnails. */
        val okHttpClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .dns(Ipv4PreferredDns)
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
