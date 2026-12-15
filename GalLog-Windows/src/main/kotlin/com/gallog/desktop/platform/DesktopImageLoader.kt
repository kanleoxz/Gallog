package com.gallog.desktop.platform

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.graphics.toComposeImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jetbrains.skia.Image as SkiaImage
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.Collections
import java.util.concurrent.TimeUnit
import javax.imageio.ImageIO

/**
 * Desktop artwork loader with custom Referer/User-Agent headers (matching GalLog-Android),
 * disk caching under `%LOCALAPPDATA%\GalLog\cache\images`, bounded in-memory LRU cache,
 * and Skia decoding so WebP, PNG, JPEG, and GIF all render seamlessly on Windows.
 */
object DesktopImageLoader {

    private const val MAX_MEMORY_ENTRIES = 160
    private const val MAX_IMAGE_BYTES = 16 * 1024 * 1024 // 16 MB safety guard

    private val memoryCache: MutableMap<String, ImageBitmap> = Collections.synchronizedMap(
        object : LinkedHashMap<String, ImageBitmap>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?): Boolean {
                return size > MAX_MEMORY_ENTRIES
            }
        }
    )

    private val httpClient: OkHttpClient by lazy {
        val headerInterceptor = Interceptor { chain ->
            val original = chain.request()
            val host = original.url.host.lowercase()
            val builder = original.newBuilder()
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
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

        OkHttpClient.Builder()
            .addInterceptor(headerInterceptor)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    fun getCachedComposeBitmap(urlOrPath: String): ImageBitmap? {
        val key = urlOrPath.trim()
        if (key.isEmpty()) return null
        return memoryCache[key]
    }

    suspend fun loadComposeBitmap(urlOrPath: String): ImageBitmap? {
        val key = urlOrPath.trim()
        if (key.isEmpty()) return null
        memoryCache[key]?.let { return it }

        val bytes = fetchImageBytes(key) ?: return null
        val decoded = withContext(Dispatchers.Default) {
            decodeToComposeImageBitmap(bytes)
        }
        if (decoded != null) {
            memoryCache[key] = decoded
            return decoded
        }
        // Recover automatically if a cached file on disk was truncated/corrupted
        if (key.startsWith("http://") || key.startsWith("https://")) {
            evictDiskCache(key)
            val freshBytes = fetchImageBytes(key) ?: return null
            return withContext(Dispatchers.Default) {
                val retryBmp = decodeToComposeImageBitmap(freshBytes) ?: return@withContext null
                memoryCache[key] = retryBmp
                retryBmp
            }
        }
        return null
    }

    suspend fun loadBufferedImage(urlOrPath: String): BufferedImage? {
        val key = urlOrPath.trim()
        if (key.isEmpty()) return null
        val bytes = fetchImageBytes(key) ?: return null
        return withContext(Dispatchers.Default) {
            decodeToBufferedImage(bytes)
        }
    }

    private suspend fun fetchImageBytes(urlOrPath: String): ByteArray? = withContext(Dispatchers.IO) {
        if (urlOrPath.startsWith("http://") || urlOrPath.startsWith("https://")) {
            val cacheFile = File(AppPaths.imageCacheDir, "${sha256(urlOrPath)}.bin")
            if (cacheFile.exists() && cacheFile.length() in 1L..MAX_IMAGE_BYTES.toLong()) {
                val cached = runCatching { cacheFile.readBytes() }.getOrNull()
                if (cached != null && cached.isNotEmpty()) return@withContext cached
            }
            runCatching {
                val req = Request.Builder().url(urlOrPath).build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val bodyBytes = resp.body?.bytes() ?: return@use null
                    if (bodyBytes.isEmpty() || bodyBytes.size > MAX_IMAGE_BYTES) return@use null
                    runCatching {
                        cacheFile.parentFile?.mkdirs()
                        val tmp = File(cacheFile.parentFile, "${cacheFile.name}.${Thread.currentThread().id}.tmp")
                        tmp.writeBytes(bodyBytes)
                        try {
                            Files.move(tmp.toPath(), cacheFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
                        } catch (_: Exception) {
                            tmp.copyTo(cacheFile, overwrite = true)
                            tmp.delete()
                        }
                    }
                    bodyBytes
                }
            }.getOrNull()
        } else {
            runCatching {
                val file = File(urlOrPath)
                if (!file.exists() || !file.isFile || file.length() > MAX_IMAGE_BYTES) return@runCatching null
                file.readBytes()
            }.getOrNull()
        }
    }

    fun decodeToComposeImageBitmap(bytes: ByteArray): ImageBitmap? {
        return runCatching {
            SkiaImage.makeFromEncoded(bytes).use { it.toComposeImageBitmap() }
        }.getOrNull()
    }

    /**
     * Decodes encoded image bytes (including WebP, PNG, JPEG, GIF) into a Java2D [BufferedImage]
     * using Skia first, falling back to ImageIO if needed.
     */
    fun decodeToBufferedImage(bytes: ByteArray): BufferedImage? {
        val skiaDecoded = runCatching {
            SkiaImage.makeFromEncoded(bytes).use { it.toComposeImageBitmap().toAwtImage() }
        }.getOrNull()
        if (skiaDecoded != null) return skiaDecoded
        return runCatching { ImageIO.read(ByteArrayInputStream(bytes)) }.getOrNull()
    }

    private fun evictDiskCache(url: String) {
        runCatching {
            val cacheFile = File(AppPaths.imageCacheDir, "${sha256(url)}.bin")
            if (cacheFile.exists()) cacheFile.delete()
        }
    }

    private fun sha256(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
