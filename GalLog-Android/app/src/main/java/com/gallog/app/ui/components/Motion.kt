package com.gallog.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Telegram-inspired spring motion specifications and shared-element primitives for 120Hz fluidity.
 */
object GalLogMotion {
    val SpatialSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.85f,
        stiffness = 430f
    )

    val IntOffsetSpring: SpringSpec<IntOffset> = spring(
        dampingRatio = 0.85f,
        stiffness = 430f,
        visibilityThreshold = IntOffset.VisibilityThreshold
    )

    val ItemPlacementSpring: SpringSpec<IntOffset> = spring(
        dampingRatio = 0.86f,
        stiffness = 400f,
        visibilityThreshold = IntOffset.VisibilityThreshold
    )

    val BouncyPopSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.46f,
        stiffness = 580f
    )

    val ProgressSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.88f,
        stiffness = 280f
    )

    val PagerSnapSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.90f,
        stiffness = 460f
    )

    @OptIn(ExperimentalSharedTransitionApi::class)
    val CoverBoundsTransform: BoundsTransform = BoundsTransform { _, _ ->
        spring(dampingRatio = 0.84f, stiffness = 420f)
    }

    /**
     * Spatial detail open/close transition designed to harmonize with shared cover morphing.
     */
    fun detailContentTransform(openingDetail: Boolean): ContentTransform {
        return if (openingDetail) {
            (fadeIn(animationSpec = tween(220, easing = FastOutSlowInEasing)) +
                scaleIn(initialScale = 0.96f, animationSpec = SpatialSpring) +
                slideInHorizontally(animationSpec = IntOffsetSpring) { fullWidth -> (fullWidth * 0.08f).toInt() })
                .togetherWith(
                    fadeOut(animationSpec = tween(170)) +
                        scaleOut(targetScale = 0.96f, animationSpec = SpatialSpring)
                )
        } else {
            (fadeIn(animationSpec = tween(210, easing = FastOutSlowInEasing)) +
                scaleIn(initialScale = 0.97f, animationSpec = SpatialSpring))
                .togetherWith(
                    fadeOut(animationSpec = tween(170)) +
                        scaleOut(targetScale = 0.95f, animationSpec = SpatialSpring) +
                        slideOutHorizontally(animationSpec = IntOffsetSpring) { fullWidth -> (fullWidth * 0.10f).toInt() }
                )
        }
    }

    /**
     * Tab content switch transition for Desktop navigation rail and sub-pages.
     */
    fun tabContentTransform(forward: Boolean): ContentTransform {
        val dir = if (forward) 1 else -1
        return (fadeIn(animationSpec = tween(200)) +
            slideInHorizontally(animationSpec = IntOffsetSpring) { width -> (width * 0.05f * dir).toInt() })
            .togetherWith(
                fadeOut(animationSpec = tween(150)) +
                    slideOutHorizontally(animationSpec = IntOffsetSpring) { width -> (-width * 0.04f * dir).toInt() }
            )
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
val LocalSharedTransitionScope = compositionLocalOf<SharedTransitionScope?> { null }

val LocalAnimatedVisibilityScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

/**
 * Applies a shared-element cover transition when both SharedTransitionScope and AnimatedVisibilityScope
 * are active, and acts as a zero-overhead no-op in previews or standalone dialogs.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.galLogSharedCover(key: String): Modifier {
    val sharedScope = LocalSharedTransitionScope.current ?: return this
    val animScope = LocalAnimatedVisibilityScope.current ?: return this
    return with(sharedScope) {
        this@galLogSharedCover.sharedElement(
            state = rememberSharedContentState(key = key),
            animatedVisibilityScope = animScope,
            boundsTransform = GalLogMotion.CoverBoundsTransform
        )
    }
}

/**
 * Pure GPU-layer spring press-scale feedback (zero relayout, 120Hz friendly).
 */
@Composable
fun Modifier.bouncyScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.976f
): Modifier {
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = 0.62f,
            stiffness = 620f
        ),
        label = "bouncy_scale"
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Telegram-style rolling odometer text: digits slide vertically in the direction of numeric change,
 * while non-digit suffixes stay rock-steady without flickering.
 */
@Composable
fun AnimatedOdometerText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    fontWeight: FontWeight? = null
) {
    val numericValue = remember(text) {
        val cleaned = buildString {
            for (c in text) {
                if (c.isDigit() || c == '.' || c == '-') append(c)
            }
        }
        cleaned.toDoubleOrNull()
    }
    var previousNumeric by remember { mutableStateOf(numericValue) }
    val increasing = remember(numericValue, previousNumeric) {
        val prev = previousNumeric
        val cur = numericValue
        if (prev != null && cur != null) cur >= prev else true
    }
    SideEffect {
        previousNumeric = numericValue
    }

    Row(
        modifier = modifier.animateContentSize(
            animationSpec = spring(
                dampingRatio = 0.88f,
                stiffness = 480f
            )
        ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        text.forEachIndexed { index, ch ->
            if (ch.isDigit()) {
                AnimatedContent(
                    targetState = ch,
                    transitionSpec = {
                        val enterOffset: (Int) -> Int = { h -> if (increasing) h else -h }
                        val exitOffset: (Int) -> Int = { h -> if (increasing) -h else h }
                        (slideInVertically(animationSpec = GalLogMotion.IntOffsetSpring, initialOffsetY = enterOffset) +
                            fadeIn(animationSpec = tween(160)))
                            .togetherWith(
                                slideOutVertically(animationSpec = GalLogMotion.IntOffsetSpring, targetOffsetY = exitOffset) +
                                    fadeOut(animationSpec = tween(130))
                            ).using(SizeTransform(clip = true))
                    },
                    label = "odometer_digit_$index"
                ) { digit ->
                    Text(
                        text = digit.toString(),
                        style = style,
                        color = color,
                        fontWeight = fontWeight,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            } else {
                Text(
                    text = ch.toString(),
                    style = style,
                    color = color,
                    fontWeight = fontWeight,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

/**
 * Spring-popping favorite heart button with a subtle Telegram-like radial sparkle burst on activation.
 */
@Composable
fun AnimatedFavoriteHeartButton(
    isFavorite: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val heartScale = remember { Animatable(1f) }
    val burstProgress = remember { Animatable(0f) }
    var initialized by remember { mutableStateOf(false) }

    LaunchedEffect(isFavorite) {
        if (!initialized) {
            initialized = true
            return@LaunchedEffect
        }
        if (isFavorite) {
            heartScale.snapTo(0.76f)
            burstProgress.snapTo(0f)
            heartScale.animateTo(1.26f, animationSpec = spring(dampingRatio = 0.50f, stiffness = 900f))
            heartScale.animateTo(1f, animationSpec = GalLogMotion.BouncyPopSpring)
        } else {
            heartScale.animateTo(0.86f, animationSpec = tween(70))
            heartScale.animateTo(1f, animationSpec = GalLogMotion.SpatialSpring)
        }
    }

    LaunchedEffect(isFavorite) {
        if (initialized && isFavorite) {
            burstProgress.snapTo(0f)
            burstProgress.animateTo(1f, animationSpec = tween(420, easing = FastOutSlowInEasing))
        }
    }

    val tint by animateColorAsState(
        targetValue = if (isFavorite) Color(0xFFE91E63) else MaterialTheme.colorScheme.outline,
        animationSpec = tween(180),
        label = "favorite_tint"
    )

    Box(
        modifier = modifier.size(40.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(38.dp)) {
            val p = burstProgress.value
            if (p > 0.01f && p < 0.99f) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val maxR = size.minDimension * 0.48f
                val alpha = (1f - p).coerceIn(0f, 1f)
                drawCircle(
                    color = Color(0xFFE91E63).copy(alpha = alpha * 0.45f),
                    radius = maxR * (0.35f + p * 0.65f),
                    center = center,
                    style = Stroke(width = (1f - p) * 2.4.dp.toPx())
                )
                val dotColors = listOf(Color(0xFFE91E63), Color(0xFFFF9800), Color(0xFFFF4081))
                for (i in 0 until 6) {
                    val angle = (i * 60.0 + 18.0) * PI / 180.0
                    val dist = maxR * (0.45f + p * 0.65f)
                    val dx = (cos(angle) * dist).toFloat()
                    val dy = (sin(angle) * dist).toFloat()
                    drawCircle(
                        color = dotColors[i % dotColors.size].copy(alpha = alpha),
                        radius = (1f - p * 0.7f) * 2.2.dp.toPx(),
                        center = Offset(center.x + dx, center.y + dy)
                    )
                }
            }
        }
        IconButton(
            onClick = onClick,
            modifier = Modifier.size(36.dp)
        ) {
            Icon(
                imageVector = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                contentDescription = "本命角色",
                tint = tint,
                modifier = Modifier
                    .size(20.dp)
                    .graphicsLayer {
                        scaleX = heartScale.value
                        scaleY = heartScale.value
                    }
            )
        }
    }
}

/**
 * Zero-relayout spring-animated capsule progress bar rendered directly in Canvas at 120Hz.
 */
@Composable
fun AnimatedRouteProgressBar(
    progress: Float,
    color: Color,
    trackColor: Color,
    modifier: Modifier = Modifier
        .fillMaxWidth()
        .height(7.dp)
) {
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = GalLogMotion.ProgressSpring,
        label = "route_progress"
    )
    val animatedColor by animateColorAsState(
        targetValue = color,
        animationSpec = tween(220),
        label = "route_progress_color"
    )
    Canvas(modifier = modifier) {
        val radius = size.height / 2f
        val corner = CornerRadius(radius, radius)
        drawRoundRect(
            color = trackColor,
            size = size,
            cornerRadius = corner
        )
        val fillWidth = (size.width * animatedProgress).coerceAtLeast(if (animatedProgress > 0f) size.height else 0f)
        if (fillWidth > 0f) {
            drawRoundRect(
                color = animatedColor,
                size = Size(fillWidth.coerceAtMost(size.width), size.height),
                cornerRadius = corner
            )
        }
    }
}

private data class CelebrationParticle(
    val originXFraction: Float,
    val velocityX: Float,
    val velocityY: Float,
    val gravity: Float,
    val sizeDp: Float,
    val rotationSpeed: Float,
    val initialRotation: Float,
    val color: Color,
    val isPetal: Boolean
)

/**
 * Lightweight 120Hz draw-phase celebration burst triggered when a game achieves All-Clear (全线制霸).
 * Does not intercept pointer input and causes zero Compose recompositions while animating.
 */
@Composable
fun AllClearCelebrationOverlay(
    triggerKey: Int,
    modifier: Modifier = Modifier
) {
    if (triggerKey <= 0) return

    val progress = remember { Animatable(1f) }
    val particles = remember(triggerKey) {
        val palette = listOf(
            Color(0xFFEA4335),
            Color(0xFFFBBC04),
            Color(0xFF1A73E8),
            Color(0xFF34A853),
            Color(0xFFFF6D9D),
            Color(0xFF8E24AA)
        )
        List(44) { idx ->
            val seed = (idx * 73 + triggerKey * 31) % 360
            val angleRad = ((-145.0) + (seed % 110)) * PI / 180.0
            val speed = 0.55f + ((idx * 37) % 100) / 110f
            CelebrationParticle(
                originXFraction = 0.22f + ((idx * 19) % 56) / 100f,
                velocityX = (cos(angleRad) * speed * 0.42).toFloat(),
                velocityY = (sin(angleRad) * speed * 0.55 - 0.12).toFloat(),
                gravity = 1.45f + ((idx * 23) % 45) / 100f,
                sizeDp = 5.5f + ((idx * 13) % 5),
                rotationSpeed = if (idx % 2 == 0) 320f else -280f,
                initialRotation = (idx * 47f) % 360f,
                color = palette[idx % palette.size],
                isPetal = idx % 3 != 0
            )
        }
    }

    LaunchedEffect(triggerKey) {
        progress.snapTo(0f)
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 1650, easing = LinearEasing)
        )
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val t = progress.value
        if (t <= 0f || t >= 1f) return@Canvas
        val fade = when {
            t < 0.12f -> t / 0.12f
            t > 0.72f -> ((1f - t) / 0.28f).coerceIn(0f, 1f)
            else -> 1f
        }
        val w = size.width
        val h = size.height
        particles.forEach { p ->
            val x = w * p.originXFraction + p.velocityX * w * t
            val y = h * 0.18f + p.velocityY * h * t + 0.5f * p.gravity * h * t * t
            if (y > -40f && y < h + 40f) {
                val px = p.sizeDp.dp.toPx()
                val angle = p.initialRotation + p.rotationSpeed * t
                rotate(degrees = angle, pivot = Offset(x, y)) {
                    if (p.isPetal) {
                        drawRoundRect(
                            color = p.color.copy(alpha = fade * 0.92f),
                            topLeft = Offset(x - px * 0.7f, y - px * 0.4f),
                            size = Size(px * 1.4f, px * 0.8f),
                            cornerRadius = CornerRadius(px * 0.4f, px * 0.4f)
                        )
                    } else {
                        drawCircle(
                            color = p.color.copy(alpha = fade * 0.95f),
                            radius = px * 0.45f,
                            center = Offset(x, y)
                        )
                    }
                }
            }
        }
    }
}
