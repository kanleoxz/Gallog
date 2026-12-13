package com.gallog.app

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.gallog.app.data.installAndroidLocalizationTransliterator
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class GalLogApplication : Application(), ImageLoaderFactory {

    override fun onCreate() {
        super.onCreate()
        installAndroidLocalizationTransliterator()
    }

    override fun newImageLoader(): ImageLoader {
        val headerInterceptor = Interceptor { chain ->
            val original = chain.request()
            val host = original.url.host.lowercase()
            val builder = original.newBuilder()
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
                )
                .header("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")

            when {
                host.contains("achost.top") || host.contains("2dfan") || host.contains("galge.fun") -> {
                    builder.header("Referer", "https://2dfan.com/")
                }
                host.contains("vndb.org") -> {
                    builder.header("Referer", "https://vndb.org/")
                }
                host.contains("bgm.tv") || host.contains("chii.in") -> {
                    builder.header("Referer", "https://bgm.tv/")
                }
            }
            chain.proceed(builder.build())
        }

        val okHttpClient = OkHttpClient.Builder()
            .addInterceptor(headerInterceptor)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()

        return ImageLoader.Builder(this)
            .okHttpClient(okHttpClient)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(128L * 1024L * 1024L)
                    .build()
            }
            .respectCacheHeaders(false)
            .crossfade(true)
            .build()
    }
}
