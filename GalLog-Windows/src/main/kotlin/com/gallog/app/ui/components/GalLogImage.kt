package com.gallog.app.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.gallog.desktop.platform.DesktopImageLoader

/**
 * Resilient desktop image loader supporting remote HTTP(S) URLs (with custom 2DFan/VNDB/Bangumi headers
 * and disk/memory caching) and local file paths. Falls back to [placeholder] when blank or failed.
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

    var bitmap by remember(trimmed) { mutableStateOf<ImageBitmap?>(DesktopImageLoader.getCachedComposeBitmap(trimmed)) }
    var isLoading by remember(trimmed) { mutableStateOf(bitmap == null) }

    LaunchedEffect(trimmed) {
        if (bitmap == null) {
            isLoading = true
            bitmap = DesktopImageLoader.loadComposeBitmap(trimmed)
            isLoading = false
        }
    }

    val loaded = bitmap
    when {
        loaded != null -> {
            Image(
                bitmap = loaded,
                contentDescription = contentDescription,
                contentScale = contentScale,
                alignment = alignment,
                filterQuality = FilterQuality.Medium,
                modifier = modifier
            )
        }

        isLoading -> {
            Box(modifier = modifier, contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                )
            }
        }

        else -> {
            Box(modifier = modifier, contentAlignment = Alignment.Center) {
                placeholder()
            }
        }
    }
}
