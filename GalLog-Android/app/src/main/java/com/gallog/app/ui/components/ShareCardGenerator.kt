package com.gallog.app.ui.components

import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.FileProvider
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.gallog.app.data.CharacterRoute
import com.gallog.app.data.GameDomainLogic
import com.gallog.app.data.GameEntry
import com.gallog.app.data.GameStatus
import com.gallog.app.data.RecommendationPosterOptions
import com.gallog.app.data.RouteStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

object ShareCardGenerator {

    private val googleColors = intArrayOf(
        Color.parseColor("#1A73E8"),
        Color.parseColor("#EA4335"),
        Color.parseColor("#F9AB00"),
        Color.parseColor("#1E8E3E")
    )

    private data class MeasuredRecommendationCard(
        val game: GameEntry,
        val rank: Int,
        val titleLayout: StaticLayout,
        val metaLine: String,
        val tagsLine: String,
        val playedChars: List<CharacterRoute>,
        val displayedChars: List<CharacterRoute>,
        val reviewLayout: StaticLayout?,
        val topSectionHeight: Float,
        val charSectionHeight: Float,
        val reviewSectionHeight: Float,
        val totalHeight: Float
    )

    /**
     * Generates a high-resolution, dynamic-height Galgame recommendation poster PNG file
     * featuring real cover art, personal ratings (always shown by default), and optional
     * play hours, played character avatars, and personal reviews.
     */
    suspend fun generateRecommendationPoster(
        context: Context,
        nickname: String,
        games: List<GameEntry>,
        options: RecommendationPosterOptions
    ): Result<File> = runCatching {
        require(games.isNotEmpty()) { "请至少选择一部要推荐的作品" }

        val dateStr = SimpleDateFormat("yyyy.MM.dd", Locale.US).format(Date())
        val fileStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())

        // Preload cover & played-character bitmaps concurrently via Coil's configured ImageLoader
        val bitmapMap = preloadArtworkBitmaps(context, games, options.includePlayedCharacters)

        withContext(Dispatchers.Default) {
            val width = 1080
            val outerMargin = 44f
            val cardWidth = width - outerMargin * 2f // 992f
            val innerPad = 32f
            val innerWidth = cardWidth - innerPad * 2f // 928f
            val coverW = 168f
            val coverH = 232f
            val coverGap = 28f
            val infoWidth = (innerWidth - coverW - coverGap).toInt() // 732

            val cardTitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#202124")
                textSize = 34f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val reviewPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#3C4043")
                textSize = 26f
            }

            // Measure every game card before allocating Bitmap so nothing ever overlaps or clips
            val measuredCards = games.mapIndexed { index, game ->
                val titleLayout = StaticLayout.Builder
                    .obtain(game.title, 0, game.title.length, cardTitlePaint, infoWidth)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setLineSpacing(6f, 1f)
                    .setMaxLines(2)
                    .setEllipsize(TextUtils.TruncateAt.END)
                    .build()

                val metaLine = listOf(game.brand, game.releaseDate)
                    .filter { it.isNotBlank() }
                    .joinToString(" · ")
                val tagsLine = game.tags.take(4).joinToString("  ") { "#$it" }

                var infoHeight = 36f // Rank + status pill row
                infoHeight += 10f + titleLayout.height
                if (metaLine.isNotBlank()) infoHeight += 8f + 30f
                infoHeight += 16f + 46f // Score pill (always shown) + optional hours pill
                if (tagsLine.isNotBlank()) infoHeight += 14f + 28f

                val topSectionHeight = max(coverH, infoHeight)

                val playedChars = if (options.includePlayedCharacters) {
                    GameDomainLogic.extractPlayedCharacters(game)
                } else {
                    emptyList()
                }
                val displayedChars = playedChars.take(6)
                val charSectionHeight = if (displayedChars.isNotEmpty()) {
                    val rows = ceil(displayedChars.size / 2.0).toInt()
                    val extraNote = if (playedChars.size > 6) 32f else 0f
                    22f + 2f + 20f + 32f + 14f + rows * 68f + (rows - 1) * 12f + extraNote
                } else {
                    0f
                }

                val trimmedReview = game.review.trim()
                val reviewLayout = if (options.includeReview && trimmedReview.isNotEmpty()) {
                    StaticLayout.Builder
                        .obtain(trimmedReview, 0, trimmedReview.length, reviewPaint, (innerWidth - 56f).toInt())
                        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                        .setLineSpacing(10f, 1f)
                        .setMaxLines(6)
                        .setEllipsize(TextUtils.TruncateAt.END)
                        .build()
                } else {
                    null
                }
                val reviewSectionHeight = if (reviewLayout != null) {
                    22f + 20f + 28f + 10f + reviewLayout.height + 22f
                } else {
                    0f
                }

                val totalCardHeight = innerPad + topSectionHeight + charSectionHeight + reviewSectionHeight + innerPad
                MeasuredRecommendationCard(
                    game = game,
                    rank = index + 1,
                    titleLayout = titleLayout,
                    metaLine = metaLine,
                    tagsLine = tagsLine,
                    playedChars = playedChars,
                    displayedChars = displayedChars,
                    reviewLayout = reviewLayout,
                    topSectionHeight = topSectionHeight,
                    charSectionHeight = charSectionHeight,
                    reviewSectionHeight = reviewSectionHeight,
                    totalHeight = totalCardHeight
                )
            }

            val headerTop = 44f
            val headerHeight = 232f
            val cardSpacing = 24f
            val footerHeight = 96f
            val totalHeight = (headerTop + headerHeight + 28f +
                measuredCards.sumOf { it.totalHeight.toDouble() }.toFloat() +
                max(0, measuredCards.size - 1) * cardSpacing +
                footerHeight).roundToInt().coerceAtLeast(720)

            val bitmap = Bitmap.createBitmap(width, totalHeight, Bitmap.Config.ARGB_8888)
            try {
                val canvas = Canvas(bitmap)
                canvas.drawColor(Color.parseColor("#F8F9FA"))
                drawGoogleAccentBar(canvas, width.toFloat(), 14f)

                val cardFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
                val cardBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#DADCE0")
                    style = Paint.Style.STROKE
                    strokeWidth = 2f
                }
                val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#E8EAED")
                    strokeWidth = 2f
                }

                // ===== Header Card =====
                val headerRect = RectF(outerMargin, headerTop, width - outerMargin, headerTop + headerHeight)
                canvas.drawRoundRect(headerRect, 32f, 32f, cardFill)
                canvas.drawRoundRect(headerRect, 32f, 32f, cardBorder)

                val eyebrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#1A73E8")
                    textSize = 24f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                val headerTitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#202124")
                    textSize = 44f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                val headerSubPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#5F6368")
                    textSize = 25f
                }
                val headerHintPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#80868B")
                    textSize = 21f
                }

                val safeNick = nickname.trim().ifBlank { "Galgame 旅人" }
                val resolvedTitle = options.posterTitle.trim().ifBlank { "$safeNick 的 Galgame 推荐清单" }
                val rated = games.filter { it.rating > 0f }
                val avgStr = if (rated.isEmpty()) "—" else String.format(Locale.US, "★%.1f", rated.map { it.rating.toDouble() }.average())

                canvas.drawText("GALLOG · 游戏推荐清单", outerMargin + 40f, headerTop + 58f, eyebrowPaint)
                canvas.drawText(
                    ellipsize(resolvedTitle, headerTitlePaint, innerWidth - 16f),
                    outerMargin + 40f,
                    headerTop + 122f,
                    headerTitlePaint
                )
                canvas.drawText(
                    ellipsize("精选 ${games.size} 部作品 · 均分 $avgStr · $dateStr", headerSubPaint, innerWidth - 16f),
                    outerMargin + 40f,
                    headerTop + 172f,
                    headerSubPaint
                )

                val includedLabels = buildList {
                    add("个人评分")
                    if (options.includePlayHours) add("游玩时长")
                    if (options.includePlayedCharacters) add("已推角色")
                    if (options.includeReview) add("个人短评")
                }.joinToString(" · ")
                canvas.drawText(
                    ellipsize("展示内容：$includedLabels", headerHintPaint, innerWidth - 16f),
                    outerMargin + 40f,
                    headerTop + 208f,
                    headerHintPaint
                )

                // ===== Paint Pool for Game Cards =====
                val pillFill = Paint(Paint.ANTI_ALIAS_FLAG)
                val pillStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 1.8f
                }
                val pillTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    textSize = 21f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                val metaPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#5F6368")
                    textSize = 23f
                }
                val tagPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#5F6368")
                    textSize = 22f
                }
                val scoreTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#B06000")
                    textSize = 25f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                val hoursTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#1967D2")
                    textSize = 24f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                val sectionLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#1A73E8")
                    textSize = 23f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                val charNamePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#202124")
                    textSize = 23f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                val charBadgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    textSize = 19f
                    textAlign = Paint.Align.RIGHT
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                val reviewLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#5F6368")
                    textSize = 20f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                val fallbackInitialPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    textAlign = Paint.Align.CENTER
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }

                // ===== Render Each Game Card =====
                var currentY = headerTop + headerHeight + 28f
                measuredCards.forEach { card ->
                    val game = card.game
                    val cardRect = RectF(outerMargin, currentY, width - outerMargin, currentY + card.totalHeight)
                    canvas.drawRoundRect(cardRect, 28f, 28f, cardFill)
                    canvas.drawRoundRect(cardRect, 28f, 28f, cardBorder)

                    val contentLeft = outerMargin + innerPad
                    val contentTop = currentY + innerPad

                    // 1. Cover Art (Left)
                    val coverRect = RectF(contentLeft, contentTop, contentLeft + coverW, contentTop + coverH)
                    val coverBmp = bitmapMap[game.coverUrl.trim()]
                    if (coverBmp != null && !coverBmp.isRecycled) {
                        drawRoundedCroppedBitmap(canvas, coverBmp, coverRect, 20f, alignTop = false)
                    } else {
                        pillFill.color = Color.parseColor("#E8F0FE")
                        canvas.drawRoundRect(coverRect, 20f, 20f, pillFill)
                        fallbackInitialPaint.color = Color.parseColor("#1A73E8")
                        fallbackInitialPaint.textSize = 44f
                        val initials = game.title.take(2)
                        val textY = coverRect.centerY() - (fallbackInitialPaint.descent() + fallbackInitialPaint.ascent()) / 2f
                        canvas.drawText(initials, coverRect.centerX(), textY, fallbackInitialPaint)
                    }
                    canvas.drawRoundRect(coverRect, 20f, 20f, cardBorder)

                    // 2. Game Info Column (Right)
                    val infoLeft = contentLeft + coverW + coverGap
                    var infoY = contentTop

                    // Rank + Status Pills
                    val rankText = String.format(Locale.US, "#%02d", card.rank)
                    val rankPillW = pillTextPaint.measureText(rankText) + 28f
                    val rankRect = RectF(infoLeft, infoY, infoLeft + rankPillW, infoY + 34f)
                    pillFill.color = Color.parseColor("#E8F0FE")
                    canvas.drawRoundRect(rankRect, 10f, 10f, pillFill)
                    pillTextPaint.color = Color.parseColor("#1A73E8")
                    canvas.drawText(rankText, rankRect.left + 14f, rankRect.top + 24f, pillTextPaint)

                    val statusColorInt = game.status.colorHex.toInt()
                    val statusText = game.status.label
                    val statusPillW = pillTextPaint.measureText(statusText) + 28f
                    val statusRect = RectF(rankRect.right + 12f, infoY, rankRect.right + 12f + statusPillW, infoY + 34f)
                    pillFill.color = Color.argb(
                        34,
                        Color.red(statusColorInt),
                        Color.green(statusColorInt),
                        Color.blue(statusColorInt)
                    )
                    canvas.drawRoundRect(statusRect, 10f, 10f, pillFill)
                    pillTextPaint.color = statusColorInt
                    canvas.drawText(statusText, statusRect.left + 14f, statusRect.top + 24f, pillTextPaint)

                    infoY += 46f

                    // Title (1-2 lines)
                    canvas.save()
                    canvas.translate(infoLeft, infoY)
                    card.titleLayout.draw(canvas)
                    canvas.restore()
                    infoY += card.titleLayout.height

                    // Brand · Release date
                    if (card.metaLine.isNotBlank()) {
                        infoY += 8f
                        canvas.drawText(
                            ellipsize(card.metaLine, metaPaint, infoWidth.toFloat()),
                            infoLeft,
                            infoY + 23f,
                            metaPaint
                        )
                        infoY += 30f
                    }

                    // Score Pill (ALWAYS shown by default) + Optional Play Hours Pill
                    infoY += 16f
                    val scoreText = if (game.rating > 0f) {
                        String.format(Locale.US, "★ %.1f / 10", game.rating)
                    } else {
                        "★ 暂未评分"
                    }
                    val scorePillW = scoreTextPaint.measureText(scoreText) + 34f
                    val scoreRect = RectF(infoLeft, infoY, infoLeft + scorePillW, infoY + 46f)
                    pillFill.color = Color.parseColor("#FEF7E0")
                    pillStroke.color = Color.parseColor("#F9AB00")
                    canvas.drawRoundRect(scoreRect, 14f, 14f, pillFill)
                    canvas.drawRoundRect(scoreRect, 14f, 14f, pillStroke)
                    canvas.drawText(scoreText, scoreRect.left + 17f, scoreRect.top + 32f, scoreTextPaint)

                    if (options.includePlayHours) {
                        val hoursText = String.format(Locale.US, "⏱ %.1f 小时", game.playHours)
                        val hoursPillW = hoursTextPaint.measureText(hoursText) + 32f
                        val hoursLeft = scoreRect.right + 14f
                        if (hoursLeft + hoursPillW <= contentLeft + innerWidth + 2f) {
                            val hoursRect = RectF(hoursLeft, infoY, hoursLeft + hoursPillW, infoY + 46f)
                            pillFill.color = Color.parseColor("#E8F0FE")
                            canvas.drawRoundRect(hoursRect, 14f, 14f, pillFill)
                            canvas.drawText(hoursText, hoursRect.left + 16f, hoursRect.top + 32f, hoursTextPaint)
                        }
                    }
                    infoY += 46f

                    // Tags line
                    if (card.tagsLine.isNotBlank()) {
                        infoY += 14f
                        canvas.drawText(
                            ellipsize(card.tagsLine, tagPaint, infoWidth.toFloat()),
                            infoLeft,
                            infoY + 22f,
                            tagPaint
                        )
                    }

                    var sectionY = contentTop + card.topSectionHeight

                    // 3. Optional Played Characters Section
                    if (card.displayedChars.isNotEmpty()) {
                        sectionY += 22f
                        canvas.drawLine(contentLeft, sectionY, contentLeft + innerWidth, sectionY, dividerPaint)
                        sectionY += 22f

                        canvas.drawText(
                            "已推角色（${card.playedChars.size}）",
                            contentLeft,
                            sectionY + 23f,
                            sectionLabelPaint
                        )
                        sectionY += 46f

                        val colGap = 18f
                        val chipW = (innerWidth - colGap) / 2f
                        val chipH = 68f
                        val rowGap = 12f

                        card.displayedChars.forEachIndexed { cIdx, ch ->
                            val col = cIdx % 2
                            val row = cIdx / 2
                            val chipLeft = contentLeft + col * (chipW + colGap)
                            val chipTop = sectionY + row * (chipH + rowGap)
                            val chipRect = RectF(chipLeft, chipTop, chipLeft + chipW, chipTop + chipH)

                            pillFill.color = Color.parseColor("#F8F9FA")
                            canvas.drawRoundRect(chipRect, 18f, 18f, pillFill)
                            canvas.drawRoundRect(chipRect, 18f, 18f, cardBorder)

                            // Circular character avatar (TopCenter crop so face is preserved)
                            val avatarRect = RectF(chipLeft + 10f, chipTop + 10f, chipLeft + 58f, chipTop + 58f)
                            val charBmp = bitmapMap[ch.avatarUrl.trim()]
                            if (charBmp != null && !charBmp.isRecycled) {
                                drawRoundedCroppedBitmap(canvas, charBmp, avatarRect, 24f, alignTop = true)
                            } else {
                                pillFill.color = if (ch.isFavorite) Color.parseColor("#FCE8E6") else Color.parseColor("#E8F0FE")
                                canvas.drawOval(avatarRect, pillFill)
                                fallbackInitialPaint.color = if (ch.isFavorite) Color.parseColor("#EA4335") else Color.parseColor("#1A73E8")
                                fallbackInitialPaint.textSize = 22f
                                val ty = avatarRect.centerY() - (fallbackInitialPaint.descent() + fallbackInitialPaint.ascent()) / 2f
                                canvas.drawText(ch.name.take(1), avatarRect.centerX(), ty, fallbackInitialPaint)
                            }

                            val statusBadgeText = buildString {
                                if (ch.isFavorite) append("♥ ")
                                append(if (ch.status == RouteStatus.CLEARED) "已通" else "推进中")
                            }
                            val badgeWidth = charBadgePaint.measureText(statusBadgeText)
                            charBadgePaint.color = when {
                                ch.isFavorite -> Color.parseColor("#EA4335")
                                ch.status == RouteStatus.CLEARED -> Color.parseColor("#1E8E3E")
                                else -> Color.parseColor("#1A73E8")
                            }
                            canvas.drawText(statusBadgeText, chipRect.right - 14f, chipRect.centerY() + 7f, charBadgePaint)

                            val nameMaxW = (chipW - 72f - badgeWidth - 24f).coerceAtLeast(80f)
                            val safeCharName = ellipsize(ch.name, charNamePaint, nameMaxW)
                            canvas.drawText(safeCharName, chipLeft + 70f, chipRect.centerY() + 8f, charNamePaint)
                        }

                        val rows = ceil(card.displayedChars.size / 2.0).toInt()
                        sectionY += rows * chipH + (rows - 1) * rowGap
                        if (card.playedChars.size > 6) {
                            sectionY += 6f
                            canvas.drawText(
                                "另有 ${card.playedChars.size - 6} 位已推角色未展示",
                                contentLeft,
                                sectionY + 20f,
                                headerHintPaint
                            )
                            sectionY += 26f
                        }
                    }

                    // 4. Optional Personal Review Quote Section
                    if (card.reviewLayout != null) {
                        sectionY += 22f
                        val quoteHeight = 20f + 28f + 10f + card.reviewLayout.height + 22f
                        val quoteRect = RectF(contentLeft, sectionY, contentLeft + innerWidth, sectionY + quoteHeight)
                        pillFill.color = Color.parseColor("#F8F9FA")
                        canvas.drawRoundRect(quoteRect, 18f, 18f, pillFill)

                        val accentRect = RectF(quoteRect.left, quoteRect.top, quoteRect.left + 8f, quoteRect.bottom)
                        pillFill.color = Color.parseColor("#1A73E8")
                        canvas.drawRoundRect(accentRect, 4f, 4f, pillFill)

                        canvas.drawText("推荐短评", quoteRect.left + 28f, quoteRect.top + 38f, reviewLabelPaint)
                        canvas.save()
                        canvas.translate(quoteRect.left + 28f, quoteRect.top + 56f)
                        card.reviewLayout.draw(canvas)
                        canvas.restore()
                    }

                    currentY += card.totalHeight + cardSpacing
                }

                // ===== Brand Footer =====
                val footerCenterY = totalHeight - 44f
                val dotRadius = 5f
                val dotGap = 18f
                val dotsStartX = width / 2f - (googleColors.size - 1) * dotGap / 2f
                googleColors.forEachIndexed { idx, c ->
                    pillFill.color = c
                    canvas.drawCircle(dotsStartX + idx * dotGap, footerCenterY - 26f, dotRadius, pillFill)
                }
                val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#80868B")
                    textSize = 23f
                    textAlign = Paint.Align.CENTER
                }
                canvas.drawText("GalLog · 记录每一段 Galgame 旅程", width / 2f, footerCenterY + 12f, footerPaint)

                withContext(Dispatchers.IO) {
                    writeBitmapToCache(context, bitmap, "GalLog_Recommend_$fileStamp.png")
                }
            } finally {
                bitmap.recycle()
            }
        }
    }

    /**
     * Saves a generated PNG image file directly into the system Gallery (`Pictures/GalLog`) on Android 10+.
     */
    suspend fun saveImageToGallery(
        context: Context,
        sourceFile: File,
        displayName: String = sourceFile.name
    ): Result<String> = runCatching {
        withContext(Dispatchers.IO) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/GalLog")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("无法创建相册图片条目")
                try {
                    resolver.openOutputStream(uri)?.use { out ->
                        sourceFile.inputStream().use { input ->
                            input.copyTo(out)
                        }
                    } ?: throw IllegalStateException("无法写入相册文件")
                    values.clear()
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                } catch (e: Exception) {
                    resolver.delete(uri, null, null)
                    throw e
                }
                "已保存到手机相册 Pictures/GalLog"
            } else {
                throw UnsupportedOperationException("LEGACY_SAVE_REQUIRED")
            }
        }
    }

    fun shareImageFile(
        context: Context,
        file: File,
        chooserTitle: String = "分享 GalLog 游戏推荐图"
    ): Result<Unit> = runCatching {
        launchImageShare(context, file, chooserTitle)
    }

    private suspend fun preloadArtworkBitmaps(
        context: Context,
        games: List<GameEntry>,
        includeCharacters: Boolean
    ): Map<String, Bitmap> = coroutineScope {
        val requests = linkedMapOf<String, Int>()
        games.forEach { game ->
            val cover = game.coverUrl.trim()
            if (cover.isNotEmpty()) requests[cover] = 420
            if (includeCharacters) {
                GameDomainLogic.extractPlayedCharacters(game).take(6).forEach { ch ->
                    val av = ch.avatarUrl.trim()
                    if (av.isNotEmpty() && av !in requests) {
                        requests[av] = 180
                    }
                }
            }
        }
        requests.entries.map { (urlOrPath, maxDim) ->
            async(Dispatchers.IO) {
                val bmp = loadSoftwareBitmap(context, urlOrPath, maxDim)
                if (bmp != null) urlOrPath to bmp else null
            }
        }.awaitAll().filterNotNull().toMap()
    }

    private suspend fun loadSoftwareBitmap(
        context: Context,
        urlOrPath: String,
        maxDimension: Int
    ): Bitmap? {
        val data: Any = if (
            urlOrPath.startsWith("http://") ||
            urlOrPath.startsWith("https://") ||
            urlOrPath.startsWith("content://")
        ) {
            urlOrPath
        } else {
            val f = File(urlOrPath)
            if (!f.exists()) return null
            f
        }
        return withTimeoutOrNull(4_500L) {
            runCatching {
                val req = ImageRequest.Builder(context)
                    .data(data)
                    .size(maxDimension)
                    .allowHardware(false)
                    .build()
                val result = context.imageLoader.execute(req)
                if (result is SuccessResult) {
                    (result.drawable as? BitmapDrawable)?.bitmap
                } else {
                    null
                }
            }.getOrNull()
        }
    }

    private fun drawRoundedCroppedBitmap(
        canvas: Canvas,
        bitmap: Bitmap,
        dest: RectF,
        cornerRadius: Float,
        alignTop: Boolean
    ) {
        val bw = bitmap.width
        val bh = bitmap.height
        if (bw <= 0 || bh <= 0) return

        val destRatio = dest.width() / dest.height()
        val srcRatio = bw.toFloat() / bh.toFloat()
        val srcRect = if (srcRatio > destRatio) {
            val newW = (bh * destRatio).roundToInt().coerceIn(1, bw)
            val left = (bw - newW) / 2
            Rect(left, 0, left + newW, bh)
        } else {
            val newH = (bw / destRatio).roundToInt().coerceIn(1, bh)
            val top = if (alignTop) 0 else (bh - newH) / 2
            Rect(0, top, bw, (top + newH).coerceAtMost(bh))
        }

        val clipPath = Path().apply {
            addRoundRect(dest, cornerRadius, cornerRadius, Path.Direction.CW)
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.save()
        canvas.clipPath(clipPath)
        canvas.drawBitmap(bitmap, srcRect, dest, paint)
        canvas.restore()
    }

    suspend fun shareDashboardPoster(
        context: Context,
        nickname: String,
        games: List<GameEntry>
    ): Result<Unit> = runCatching {
        val dateStr = SimpleDateFormat("yyyy.MM.dd", Locale.US).format(Date())
        val file = withContext(Dispatchers.IO) {
            val width = 1080
            val height = 1520
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            try {
                val canvas = Canvas(bitmap)
                canvas.drawColor(Color.parseColor("#F8F9FA"))

                drawGoogleAccentBar(canvas, width.toFloat(), 12f)

                val cardFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
                val cardBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#DADCE0")
                    style = Paint.Style.STROKE
                    strokeWidth = 2f
                }

                val headerRect = RectF(48f, 48f, width - 48f, 290f)
                canvas.drawRoundRect(headerRect, 32f, 32f, cardFill)
                canvas.drawRoundRect(headerRect, 32f, 32f, cardBorder)

                val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#1A73E8")
                    textSize = 26f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#202124")
                    textSize = 48f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#5F6368")
                    textSize = 28f
                }

                canvas.drawText("GALLOG · 游玩数据概览", 92f, 114f, brandPaint)
                val headerTitle = ellipsize("$nickname 的 Galgame 档案", titlePaint, width - 184f)
                canvas.drawText(headerTitle, 92f, 182f, titlePaint)
                canvas.drawText("生成日期：$dateStr", 92f, 240f, subPaint)

                val totalGames = games.size
                val clearedGames = games.count { it.status == GameStatus.CLEARED || it.status == GameStatus.ALL_CLEAR }
                val totalRoutesCleared = games.sumOf { it.clearedRouteCount }
                val totalHours = games.sumOf { it.playHours.toDouble() }
                val ratedGames = games.filter { it.rating > 0f }
                val avgRating = if (ratedGames.isEmpty()) 0.0 else ratedGames.map { it.rating.toDouble() }.average()

                val kpiColors = listOf("#1A73E8", "#1E8E3E", "#EA4335", "#F9AB00")
                val kpis = listOf(
                    Pair("收录作品", "$totalGames 部"),
                    Pair("通关 / 制霸", "$clearedGames 部"),
                    Pair("已通角色线", "$totalRoutesCleared 条"),
                    Pair("累计推图时长", String.format(Locale.US, "%.1f h", totalHours))
                )

                val kpiValuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    textSize = 52f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                val kpiLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#5F6368")
                    textSize = 26f
                }

                kpis.forEachIndexed { idx, (label, value) ->
                    val col = idx % 2
                    val row = idx / 2
                    val left = 48f + col * 504f
                    val top = 330f + row * 184f
                    val rect = RectF(left, top, left + 480f, top + 160f)
                    canvas.drawRoundRect(rect, 28f, 28f, cardFill)
                    canvas.drawRoundRect(rect, 28f, 28f, cardBorder)
                    kpiValuePaint.color = Color.parseColor(kpiColors[idx])
                    canvas.drawText(value, left + 36f, top + 82f, kpiValuePaint)
                    canvas.drawText(label, left + 36f, top + 128f, kpiLabelPaint)
                }

                val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#202124")
                    textSize = 36f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                canvas.drawText(
                    "高分殿堂 TOP 5（均分 ${String.format(Locale.US, "%.1f", avgRating)}）",
                    56f,
                    760f,
                    sectionPaint
                )

                val topGames = games
                    .sortedWith(compareByDescending<GameEntry> { it.rating }.thenByDescending { it.playHours })
                    .take(5)
                val itemTitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#202124")
                    textSize = 31f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                val itemMetaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#1A73E8")
                    textSize = 28f
                    textAlign = Paint.Align.RIGHT
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                val itemSubPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#5F6368")
                    textSize = 24f
                }

                var y = 804f
                topGames.forEachIndexed { idx, game ->
                    val rowRect = RectF(48f, y, width - 48f, y + 112f)
                    canvas.drawRoundRect(rowRect, 24f, 24f, cardFill)
                    canvas.drawRoundRect(rowRect, 24f, 24f, cardBorder)
                    val safeTitle = ellipsize("${idx + 1}. ${game.title}", itemTitlePaint, 720f)
                    canvas.drawText(safeTitle, 84f, y + 48f, itemTitlePaint)
                    val info = ellipsize(
                        "${game.status.label} · ${game.clearedRouteCount}/${game.characters.size}线 · ${String.format(Locale.US, "%.1fh", game.playHours)}",
                        itemSubPaint,
                        720f
                    )
                    canvas.drawText(info, 84f, y + 88f, itemSubPaint)
                    val scoreStr = if (game.rating > 0f) "★ ${String.format(Locale.US, "%.1f", game.rating)}" else "未评分"
                    canvas.drawText(scoreStr, width - 84f, y + 66f, itemMetaPaint)
                    y += 128f
                }

                val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#80868B")
                    textSize = 24f
                    textAlign = Paint.Align.CENTER
                }
                canvas.drawText("GalLog · 清爽记录每一段 Galgame 旅程", width / 2f, height - 40f, footerPaint)

                writeBitmapToCache(context, bitmap, "GalLog_Dashboard_$dateStr.png")
            } finally {
                bitmap.recycle()
            }
        }
        launchImageShare(context, file, "我的 Galgame 游玩数据报告")
    }

    suspend fun shareSingleGamePoster(
        context: Context,
        game: GameEntry
    ): Result<Unit> = runCatching {
        val file = withContext(Dispatchers.IO) {
            val width = 1080
            val height = 1520
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            try {
                val canvas = Canvas(bitmap)
                canvas.drawColor(Color.parseColor("#F8F9FA"))
                drawGoogleAccentBar(canvas, width.toFloat(), 12f)

                val cardFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
                val cardBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#DADCE0")
                    style = Paint.Style.STROKE
                    strokeWidth = 2f
                }

                val mainCard = RectF(48f, 48f, width - 48f, height - 88f)
                canvas.drawRoundRect(mainCard, 32f, 32f, cardFill)
                canvas.drawRoundRect(mainCard, 32f, 32f, cardBorder)

                val tagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#1A73E8")
                    textSize = 28f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#202124")
                    textSize = 48f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#5F6368")
                    textSize = 28f
                }
                val scorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#1A73E8")
                    textSize = 60f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }

                canvas.drawText("GALLOG 推图档案 · ${game.status.label}", 96f, 128f, tagPaint)
                val titleText = ellipsize(game.title, titlePaint, width - 192f)
                canvas.drawText(titleText, 96f, 204f, titlePaint)
                val metaLine = ellipsize(
                    listOf(game.brand, game.releaseDate).filter { it.isNotBlank() }.joinToString(" · ")
                        .ifBlank { "GalLog 个人记录" },
                    subPaint,
                    width - 192f
                )
                canvas.drawText(metaLine, 96f, 256f, subPaint)

                val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#E8EAED")
                    strokeWidth = 2f
                }
                canvas.drawLine(96f, 290f, width - 96f, 290f, dividerPaint)

                val scoreStr = if (game.rating > 0f) String.format(Locale.US, "★ %.1f / 10", game.rating) else "尚未评分"
                canvas.drawText(scoreStr, 96f, 376f, scorePaint)

                val dims = "剧情 ${String.format(Locale.US, "%.1f", game.dimensions.story)}  ·  " +
                    "画风 ${String.format(Locale.US, "%.1f", game.dimensions.art)}  ·  " +
                    "音乐 ${String.format(Locale.US, "%.1f", game.dimensions.music)}  ·  " +
                    "人设 ${String.format(Locale.US, "%.1f", game.dimensions.character)}"
                canvas.drawText(dims, 96f, 434f, subPaint)

                canvas.drawLine(96f, 468f, width - 96f, 468f, dividerPaint)

                canvas.drawText(
                    "角色剧情线进度（${game.clearedRouteCount} / ${game.characters.size} 已通关）",
                    96f,
                    524f,
                    tagPaint
                )

                var y = 578f
                val routeTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#202124")
                    textSize = 29f
                }
                val routeStatusPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    textSize = 26f
                    textAlign = Paint.Align.RIGHT
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }

                game.characters.take(8).forEach { ch ->
                    val (badge, badgeColor) = when (ch.status) {
                        RouteStatus.CLEARED -> "✓ 已通关" to "#1E8E3E"
                        RouteStatus.IN_PROGRESS -> "● 推进中" to "#1A73E8"
                        RouteStatus.NOT_STARTED -> "○ 未开始" to "#80868B"
                    }
                    val fav = if (ch.isFavorite) " ♥" else ""
                    val cvText = if (ch.cv.isNotBlank()) " · CV: ${ch.cv}" else ""
                    val leftLabel = ellipsize("${ch.name}$fav$cvText", routeTextPaint, 720f)
                    canvas.drawText(leftLabel, 96f, y, routeTextPaint)
                    routeStatusPaint.color = Color.parseColor(badgeColor)
                    canvas.drawText(badge, width - 96f, y, routeStatusPaint)
                    y += 50f
                }

                val reviewTop = (y + 26f).coerceAtLeast(930f)
                canvas.drawLine(96f, reviewTop - 24f, width - 96f, reviewTop - 24f, dividerPaint)
                canvas.drawText("个人感想", 96f, reviewTop + 20f, tagPaint)

                val reviewBody = game.review.ifBlank { "暂未填写推完感想，继续享受这段美好的物语吧。" }
                val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#3C4043")
                    textSize = 28f
                }
                val availableWidth = width - 192
                val staticLayout = StaticLayout.Builder
                    .obtain(reviewBody, 0, reviewBody.length, textPaint, availableWidth)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setLineSpacing(10f, 1f)
                    .setMaxLines(6)
                    .build()

                canvas.save()
                canvas.translate(96f, reviewTop + 48f)
                staticLayout.draw(canvas)
                canvas.restore()

                val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#80868B")
                    textSize = 24f
                    textAlign = Paint.Align.CENTER
                }
                canvas.drawText("GalLog · 清爽记录每一段 Galgame 旅程", width / 2f, height - 34f, footerPaint)

                val safeName = game.title
                    .replace(Regex("[^a-zA-Z0-9\\u3040-\\u30ff\\u4e00-\\u9fa5]+"), "_")
                    .trim('_')
                    .take(20)
                    .ifBlank { "Game" }
                writeBitmapToCache(context, bitmap, "GalLog_$safeName.png")
            } finally {
                bitmap.recycle()
            }
        }
        launchImageShare(context, file, "分享《${game.title}》的推图档案")
    }

    suspend fun shareTextFile(
        context: Context,
        fileName: String,
        content: String,
        mimeType: String,
        chooserTitle: String
    ): Result<Unit> = runCatching {
        val file = withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "backups").apply { mkdirs() }
            val out = File(dir, fileName)
            out.writeText(content, Charsets.UTF_8)
            out
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, fileName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, chooserTitle)
        if (context !is Activity) {
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    private fun ellipsize(text: String, paint: TextPaint, maxWidth: Float): String {
        return TextUtils.ellipsize(text, paint, maxWidth, TextUtils.TruncateAt.END).toString()
    }

    private fun drawGoogleAccentBar(canvas: Canvas, totalWidth: Float, barHeight: Float) {
        val segWidth = totalWidth / googleColors.size
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        googleColors.forEachIndexed { index, c ->
            paint.color = c
            canvas.drawRect(index * segWidth, 0f, (index + 1) * segWidth, barHeight, paint)
        }
    }

    private fun writeBitmapToCache(context: Context, bitmap: Bitmap, fileName: String): File {
        val dir = File(context.cacheDir, "posters").apply { mkdirs() }
        val file = File(dir, fileName)
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 95, out)
        }
        return file
    }

    private fun launchImageShare(context: Context, file: File, chooserTitle: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, chooserTitle)
        if (context !is Activity) {
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }
}
