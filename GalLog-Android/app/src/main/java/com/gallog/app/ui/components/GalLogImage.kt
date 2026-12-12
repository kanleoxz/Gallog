package com.gallog.app.ui.components

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import coil.request.ImageRequest
import coil.size.Precision
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * High-performance 120Hz image loader backed by zero-subcomposition Coil [AsyncImage].
 * Supports remote URLs (with custom Coil headers), content URIs, and local private files,
 * falling back cleanly to [placeholder] when blank or failed.
 */
@Composable
fun GalLogImage(
    urlOrPath: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    alignment: Alignment = Alignment.Center,
    placeholder: @Composable () -> Unit
) {
    val trimmed = urlOrPath.trim()
    if (trimmed.isEmpty()) {
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            placeholder()
        }
        return
    }

    val context = LocalContext.current
    val request = remember(trimmed, context) {
        val data: Any = if (
            trimmed.startsWith("http://") ||
            trimmed.startsWith("https://") ||
            trimmed.startsWith("content://")
        ) {
            trimmed
        } else {
            File(trimmed)
        }
        ImageRequest.Builder(context)
            .data(data)
            .crossfade(160)
            .precision(Precision.INEXACT)
            .allowHardware(true)
            .build()
    }

    var painterState by remember(trimmed) {
        mutableStateOf<AsyncImagePainter.State>(AsyncImagePainter.State.Empty)
    }

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        if (painterState is AsyncImagePainter.State.Loading || painterState is AsyncImagePainter.State.Empty) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            )
        }
        AsyncImage(
            model = request,
            contentDescription = contentDescription,
            contentScale = contentScale,
            alignment = alignment,
            onState = { painterState = it },
            modifier = Modifier.fillMaxSize()
        )
        if (painterState is AsyncImagePainter.State.Error) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                placeholder()
            }
        }
    }
}

/**
 * Copies a gallery-picked image [Uri] into the app's private storage so it persists across restarts.
 */
suspend fun copyUriToPrivateImage(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
    runCatching {
        val dir = File(context.filesDir, "images").apply { mkdirs() }
        val ext = when (context.contentResolver.getType(uri)?.lowercase()) {
            "image/png" -> "png"
            "image/webp" -> "webp"
            else -> "jpg"
        }
        val target = File(dir, "img_${UUID.randomUUID()}.$ext")
        context.contentResolver.openInputStream(uri)?.use { input ->
            target.outputStream().use { output ->
                input.copyTo(output)
            }
        } ?: return@withContext null
        target.absolutePath
    }.getOrNull()
}
