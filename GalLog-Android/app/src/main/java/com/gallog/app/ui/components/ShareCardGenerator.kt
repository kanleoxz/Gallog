package com.gallog.app.ui.components

import android.app.Activity
import android.content.ClipData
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
import com.gallog.app.data.AnnualReportData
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
     * Generates a 1080p Annual Wrapped Poster (年度总结海报) PNG file supporting both
     * Dark Starlight ("暗夜星河") and Editorial Light ("纯净留白") visual themes.
     */
    suspend fun generateAnnualWrappedPoster(
        context: Context,
        report: AnnualReportData,
        darkStyle: Boolean = true
    ): Result<File> = runCatching {
        require(report.totalGames > 0) { "该年份暂无游玩记录，可切换其他年份或「全生涯总览」" }

        val dateStr = SimpleDateFormat("yyyy.MM.dd", Locale.US).format(Date())
        val fileStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())

        val bitmapMap = coroutineScope {
            val urls = linkedMapOf<String, Int>()
            report.topGameOfTheYear?.coverUrl?.trim()?.takeIf { it.isNotEmpty() }?.let { urls[it] = 520 }
            report.topGamesGrid.take(5).forEach { g ->
                val u = g.coverUrl.trim()
                if (u.isNotEmpty() && u !in urls) urls[u] = 360
            }
            report.favoriteCharacters.take(4).forEach { (_, ch) ->
                val av = ch.avatarUrl.trim()
                if (av.isNotEmpty() && av !in urls) urls[av] = 240
            }
            urls.entries.map { (u, dim) ->
                async(Dispatchers.IO) {
                    val bmp = loadSoftwareBitmap(context, u, dim)
                    if (bmp != null) u to bmp else null
                }
            }.awaitAll().filterNotNull().toMap()
        }

        withContext(Dispatchers.Default) {
            val width = 1080
            val margin = 44f
            val cardW = width - margin * 2f // 992f
            val innerPad = 32f
            val innerW = cardW - innerPad * 2f // 928f
            val sectionGap = 24f

            val bgColor = if (darkStyle) Color.parseColor("#0F1526") else Color.parseColor("#F8F9FA")
            val cardColor = if (darkStyle) Color.parseColor("#182036") else Color.WHITE
            val cardAltColor = if (darkStyle) Color.parseColor("#1E2944") else Color.parseColor("#F1F3F4")
            val borderColor = if (darkStyle) Color.parseColor("#2A3656") else Color.parseColor("#DADCE0")
            val textPrimary = if (darkStyle) Color.parseColor("#F8FAFC") else Color.parseColor("#202124")
            val textSecondary = if (darkStyle) Color.parseColor("#94A3B8") else Color.parseColor("#5F6368")
            val accentBlue = if (darkStyle) Color.parseColor("#60A5FA") else Color.parseColor("#1A73E8")
            val accentGreen = if (darkStyle) Color.parseColor("#34D399") else Color.parseColor("#1E8E3E")
            val accentRose = if (darkStyle) Color.parseColor("#F472B6") else Color.parseColor("#E91E63")
            val accentGold = if (darkStyle) Color.parseColor("#FBBF24") else Color.parseColor("#D97706")
            val accentPurple = if (darkStyle) Color.parseColor("#A78BFA") else Color.parseColor("#8430CE")

            val heroH = 316f
            val kpiSectionH = 292f
            val goty = report.topGameOfTheYear
            val gotyReviewPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = textSecondary
                textSize = 23f
            }
            val gotyReviewText = goty?.review?.trim().orEmpty()
            val gotyReviewLayout = if (gotyReviewText.isNotEmpty()) {
                StaticLayout.Builder
                    .obtain("“$gotyReviewText”", 0, gotyReviewText.length + 2, gotyReviewPaint, (innerW - 210f).toInt())
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setLineSpacing(8f, 1f)
                    .setMaxLines(3)
                    .setEllipsize(TextUtils.TruncateAt.END)
                    .build()
            } else {
                null
            }
            val gotyH = if (goty != null) {
                val baseH = 352f
                val extra = gotyReviewLayout?.height?.let { max(0f, it - 68f) } ?: 0f
                baseH + extra
            } else {
                0f
            }
            val monthlyH = 304f
            val dnaH = 316f
            val coverWallGames = report.topGamesGrid.take(5)
            val coverWallH = if (coverWallGames.size >= 2) 348f else 0f
            val favChars = report.favoriteCharacters.take(4)
            val favWallH = if (favChars.isNotEmpty()) 258f else 0f
            val footerH = 104f

            var totalHeightFloat = 44f + heroH + sectionGap + kpiSectionH + sectionGap
            if (gotyH > 0f) totalHeightFloat += gotyH + sectionGap
            totalHeightFloat += monthlyH + sectionGap + dnaH + sectionGap
            if (coverWallH > 0f) totalHeightFloat += coverWallH + sectionGap
            if (favWallH > 0f) totalHeightFloat += favWallH + sectionGap
            totalHeightFloat += footerH

            val totalHeight = totalHeightFloat.roundToInt().coerceAtLeast(1200)
            val bitmap = Bitmap.createBitmap(width, totalHeight, Bitmap.Config.ARGB_8888)
            try {
                val canvas = Canvas(bitmap)
                canvas.drawColor(bgColor)
                drawGoogleAccentBar(canvas, width.toFloat(), 14f)

                val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
                val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 2f
                    color = borderColor
                }

                // Subtle starlight ambience for dark mode
                if (darkStyle) {
                    fillPaint.color = Color.argb(26, 96, 165, 250)
                    canvas.drawCircle(width - 120f, 140f, 220f, fillPaint)
                    fillPaint.color = Color.argb(22, 167, 139, 250)
                    canvas.drawCircle(110f, 340f, 180f, fillPaint)
                }

                fun drawPanel(left: Float, top: Float, w: Float, h: Float, radius: Float = 28f, bg: Int = cardColor) {
                    val r = RectF(left, top, left + w, top + h)
                    fillPaint.color = bg
                    canvas.drawRoundRect(r, radius, radius, fillPaint)
                    canvas.drawRoundRect(r, radius, radius, strokePaint)
                }

                val boldPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                val regPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)

                var y = 44f

                // ===== 1. HERO BANNER =====
                drawPanel(margin, y, cardW, heroH, 32f)
                val tagText = "GALLOG · ${report.periodTag}"
                boldPaint.textSize = 22f
                val tagW = boldPaint.measureText(tagText) + 34f
                fillPaint.color = if (darkStyle) Color.argb(46, 96, 165, 250) else Color.parseColor("#E8F0FE")
                canvas.drawRoundRect(RectF(margin + innerPad, y + 30f, margin + innerPad + tagW, y + 70f), 20f, 20f, fillPaint)
                boldPaint.color = accentBlue
                canvas.drawText(tagText, margin + innerPad + 17f, y + 57f, boldPaint)

                boldPaint.textSize = 46f
                boldPaint.color = textPrimary
                val heroTitle = "${report.nickname} 的 ${report.periodTitle}"
                canvas.drawText(
                    ellipsize(heroTitle, boldPaint, innerW),
                    margin + innerPad,
                    y + 132f,
                    boldPaint
                )

                // Player Persona Highlight Strip
                val personaRect = RectF(margin + innerPad, y + 162f, margin + innerPad + innerW, y + heroH - 28f)
                fillPaint.color = cardAltColor
                canvas.drawRoundRect(personaRect, 20f, 20f, fillPaint)
                fillPaint.color = accentGold
                canvas.drawRoundRect(RectF(personaRect.left, personaRect.top, personaRect.left + 8f, personaRect.bottom), 4f, 4f, fillPaint)

                boldPaint.textSize = 28f
                boldPaint.color = accentGold
                canvas.drawText("✦ 年度玩家人格：${report.playerPersonaTitle}", personaRect.left + 28f, personaRect.top + 48f, boldPaint)
                regPaint.textSize = 23f
                regPaint.color = textSecondary
                canvas.drawText(
                    ellipsize(report.playerPersonaSubtitle, regPaint, innerW - 44f),
                    personaRect.left + 28f,
                    personaRect.top + 92f,
                    regPaint
                )
                y += heroH + sectionGap

                // ===== 2. 4-TILE KPI SHOWCASE =====
                val tileGap = 18f
                val tileW = (cardW - tileGap) / 2f
                val tileH = (kpiSectionH - tileGap) / 2f
                val avgStr = if (report.averageRating > 0.0) String.format(Locale.US, "均分 ★%.1f", report.averageRating) else "尚无评分"
                val kpis = listOf(
                    Triple("活跃 / 收录作品", "${report.totalGames} 部", avgStr to accentBlue),
                    Triple("通关 / 制霸作品", "${report.clearedGamesCount} 部", "其中全线制霸 ${report.allClearGamesCount} 部" to accentGreen),
                    Triple("攻略角色剧情线", "${report.clearedRoutesCount} 条", "本命收藏 ${report.favoriteCharacters.size} 位" to accentRose),
                    Triple("累计推图时长", String.format(Locale.US, "%.1f h", report.totalHours), (report.peakMonth?.let { "巅峰月 ${it.first}" } ?: "持续记录中") to accentGold)
                )
                kpis.forEachIndexed { idx, (label, bigVal, subPair) ->
                    val col = idx % 2
                    val row = idx / 2
                    val tx = margin + col * (tileW + tileGap)
                    val ty = y + row * (tileH + tileGap)
                    drawPanel(tx, ty, tileW, tileH, 24f)
                    fillPaint.color = subPair.second
                    canvas.drawCircle(tx + 34f, ty + 38f, 7f, fillPaint)
                    regPaint.textSize = 22f
                    regPaint.color = textSecondary
                    canvas.drawText(label, tx + 52f, ty + 46f, regPaint)

                    boldPaint.textSize = 44f
                    boldPaint.color = textPrimary
                    canvas.drawText(bigVal, tx + 28f, ty + 102f, boldPaint)

                    regPaint.textSize = 20f
                    regPaint.color = subPair.second
                    canvas.drawText(subPair.first, tx + 28f, ty + tileH - 16f, regPaint)
                }
                y += kpiSectionH + sectionGap

                // ===== 3. GOTY SPOTLIGHT =====
                if (goty != null) {
                    drawPanel(margin, y, cardW, gotyH, 28f)
                    val gx = margin + innerPad
                    val gy = y + 28f

                    val gotyBadge = if (report.year > 0) "🏆 ${report.year} 年度最佳作品 (GOTY)" else "🏆 生涯最爱作品 (Best Pick)"
                    boldPaint.textSize = 23f
                    boldPaint.color = accentGold
                    canvas.drawText(gotyBadge, gx, gy + 26f, boldPaint)

                    val coverTop = gy + 48f
                    val cW = 172f
                    val cH = 238f
                    val coverRect = RectF(gx, coverTop, gx + cW, coverTop + cH)
                    val coverBmp = bitmapMap[goty.coverUrl.trim()]
                    if (coverBmp != null && !coverBmp.isRecycled) {
                        drawRoundedCroppedBitmap(canvas, coverBmp, coverRect, 18f, alignTop = false)
                    } else {
                        fillPaint.color = cardAltColor
                        canvas.drawRoundRect(coverRect, 18f, 18f, fillPaint)
                        boldPaint.textSize = 44f
                        boldPaint.color = accentBlue
                        boldPaint.textAlign = Paint.Align.CENTER
                        canvas.drawText(goty.title.take(2), coverRect.centerX(), coverRect.centerY() + 14f, boldPaint)
                        boldPaint.textAlign = Paint.Align.LEFT
                    }
                    canvas.drawRoundRect(coverRect, 18f, 18f, strokePaint)

                    val infoX = gx + cW + 28f
                    val infoW = innerW - cW - 28f
                    var iy = coverTop + 34f
                    boldPaint.textSize = 35f
                    boldPaint.color = textPrimary
                    canvas.drawText(ellipsize(goty.title, boldPaint, infoW), infoX, iy, boldPaint)
                    iy += 38f

                    val creatorMeta = buildList {
                        if (goty.brand.isNotBlank()) add(goty.brand)
                        if (goty.writers.isNotEmpty()) add("剧本: ${goty.writers.take(2).joinToString("/")}")
                        if (goty.artists.isNotEmpty()) add("画师: ${goty.artists.take(2).joinToString("/")}")
                    }.joinToString(" · ")
                    if (creatorMeta.isNotBlank()) {
                        regPaint.textSize = 22f
                        regPaint.color = textSecondary
                        canvas.drawText(ellipsize(creatorMeta, regPaint, infoW), infoX, iy, regPaint)
                        iy += 36f
                    }

                    // Rating & Status Pills
                    val scoreStr = if (goty.rating > 0f) String.format(Locale.US, "★ %.1f / 10", goty.rating) else goty.status.label
                    boldPaint.textSize = 24f
                    val sw = boldPaint.measureText(scoreStr) + 32f
                    fillPaint.color = if (darkStyle) Color.argb(44, 251, 191, 36) else Color.parseColor("#FEF7E0")
                    canvas.drawRoundRect(RectF(infoX, iy - 22f, infoX + sw, iy + 22f), 12f, 12f, fillPaint)
                    boldPaint.color = accentGold
                    canvas.drawText(scoreStr, infoX + 16f, iy + 8f, boldPaint)

                    val hoursStr = String.format(Locale.US, "%.1f 小时 · %s", goty.playHours, goty.status.label)
                    regPaint.textSize = 22f
                    regPaint.color = accentBlue
                    canvas.drawText(ellipsize(hoursStr, regPaint, infoW - sw - 16f), infoX + sw + 16f, iy + 8f, regPaint)
                    iy += 46f

                    if (gotyReviewLayout != null) {
                        canvas.save()
                        canvas.translate(infoX, iy - 12f)
                        gotyReviewLayout.draw(canvas)
                        canvas.restore()
                    } else if (goty.tags.isNotEmpty()) {
                        regPaint.textSize = 22f
                        regPaint.color = textSecondary
                        canvas.drawText(
                            ellipsize(goty.tags.take(5).joinToString("  ") { "#$it" }, regPaint, infoW),
                            infoX,
                            iy + 12f,
                            regPaint
                        )
                    }
                    y += gotyH + sectionGap
                }

                // ===== 4. 12-MONTH RHYTHM BAR CHART =====
                drawPanel(margin, y, cardW, monthlyH, 28f)
                val mx = margin + innerPad
                boldPaint.textSize = 26f
                boldPaint.color = textPrimary
                canvas.drawText("12 个月游玩活跃节律", mx, y + 52f, boldPaint)

                report.peakMonth?.let { (pm, pc) ->
                    val peakLabel = "巅峰月份：$pm ($pc)"
                    boldPaint.textSize = 21f
                    val pw = boldPaint.measureText(peakLabel) + 28f
                    fillPaint.color = if (darkStyle) Color.argb(44, 251, 191, 36) else Color.parseColor("#FEF7E0")
                    canvas.drawRoundRect(RectF(margin + cardW - innerPad - pw, y + 26f, margin + cardW - innerPad, y + 60f), 14f, 14f, fillPaint)
                    boldPaint.color = accentGold
                    canvas.drawText(peakLabel, margin + cardW - innerPad - pw + 14f, y + 50f, boldPaint)
                }

                val maxMonthVal = max(1, report.monthlyActivity.maxOfOrNull { it.second } ?: 1)
                val chartTop = y + 96f
                val chartBottom = y + monthlyH - 54f
                val chartH = chartBottom - chartTop
                val colW = innerW / 12f
                val barW = colW * 0.52f
                val peakVal = report.peakMonth?.second ?: -1

                report.monthlyActivity.forEachIndexed { idx, (mLabel, count) ->
                    val cx = mx + colW * idx + colW / 2f
                    val bh = if (count > 0) max(14f, chartH * (count.toFloat() / maxMonthVal)) else 8f
                    val isPeak = count > 0 && count == peakVal
                    fillPaint.color = when {
                        isPeak -> accentGold
                        count > 0 -> accentBlue
                        else -> if (darkStyle) Color.parseColor("#25314F") else Color.parseColor("#E8EAED")
                    }
                    canvas.drawRoundRect(
                        RectF(cx - barW / 2f, chartBottom - bh, cx + barW / 2f, chartBottom),
                        8f,
                        8f,
                        fillPaint
                    )
                    if (count > 0) {
                        boldPaint.textSize = 19f
                        boldPaint.color = if (isPeak) accentGold else textSecondary
                        boldPaint.textAlign = Paint.Align.CENTER
                        canvas.drawText(count.toString(), cx, chartBottom - bh - 10f, boldPaint)
                    }
                    regPaint.textSize = 19f
                    regPaint.color = if (isPeak) textPrimary else textSecondary
                    regPaint.textAlign = Paint.Align.CENTER
                    canvas.drawText(mLabel.removeSuffix("月"), cx, chartBottom + 28f, regPaint)
                }
                boldPaint.textAlign = Paint.Align.LEFT
                regPaint.textAlign = Paint.Align.LEFT
                y += monthlyH + sectionGap

                // ===== 5. CREATOR & TASTE DNA (2x2) =====
                drawPanel(margin, y, cardW, dnaH, 28f)
                boldPaint.textSize = 26f
                boldPaint.color = textPrimary
                canvas.drawText("年度创作者偏好与题材 DNA", margin + innerPad, y + 50f, boldPaint)

                val dnaCellGap = 16f
                val dnaCellW = (innerW - dnaCellGap) / 2f
                val dnaCellH = 98f
                val dnaItems = listOf(
                    Triple("最爱社团", report.topBrand?.first ?: "暂无社团记录", (report.topBrand?.let { "${it.second} 部作品" } ?: "编辑作品即可统计") to accentBlue),
                    Triple("最爱剧本家", report.topWriter?.first ?: "暂无剧本家记录", (report.topWriter?.let { "${it.second} 部作品" } ?: "联网补全自动抓取") to accentPurple),
                    Triple("最爱画师 / 原画", report.topArtist?.first ?: "暂无画师记录", (report.topArtist?.let { "${it.second} 部作品" } ?: "联网补全自动抓取") to accentRose),
                    Triple(
                        "年度题材关键词",
                        report.topTags.take(3).joinToString(" · ") { "#${it.first}" }.ifBlank { "暂无标签" },
                        (report.topTags.firstOrNull()?.let { "最常出现：#${it.first} (${it.second})" } ?: "添加标签解锁画像") to accentGreen
                    )
                )
                dnaItems.forEachIndexed { idx, (label, mainVal, subPair) ->
                    val col = idx % 2
                    val row = idx / 2
                    val dx = margin + innerPad + col * (dnaCellW + dnaCellGap)
                    val dy = y + 74f + row * (dnaCellH + dnaCellGap)
                    val cellRect = RectF(dx, dy, dx + dnaCellW, dy + dnaCellH)
                    fillPaint.color = cardAltColor
                    canvas.drawRoundRect(cellRect, 18f, 18f, fillPaint)
                    fillPaint.color = subPair.second
                    canvas.drawRoundRect(RectF(dx, dy + 16f, dx + 6f, dy + dnaCellH - 16f), 3f, 3f, fillPaint)

                    regPaint.textSize = 19f
                    regPaint.color = subPair.second
                    canvas.drawText(label, dx + 22f, dy + 30f, regPaint)

                    boldPaint.textSize = 26f
                    boldPaint.color = textPrimary
                    canvas.drawText(ellipsize(mainVal, boldPaint, dnaCellW - 36f), dx + 22f, dy + 64f, boldPaint)

                    regPaint.textSize = 18f
                    regPaint.color = textSecondary
                    canvas.drawText(ellipsize(subPair.first, regPaint, dnaCellW - 36f), dx + 22f, dy + 88f, regPaint)
                }
                y += dnaH + sectionGap

                // ===== 6. TOP COVERS MEMORY STRIP =====
                if (coverWallH > 0f) {
                    drawPanel(margin, y, cardW, coverWallH, 28f)
                    boldPaint.textSize = 26f
                    boldPaint.color = textPrimary
                    canvas.drawText("年度高光封面墙", margin + innerPad, y + 50f, boldPaint)

                    val slotGap = 16f
                    val count = coverWallGames.size
                    val slotW = ((innerW - slotGap * (count - 1)) / count).coerceAtMost(182f)
                    val slotH = 226f
                    val totalStripW = slotW * count + slotGap * (count - 1)
                    val startX = margin + innerPad + (innerW - totalStripW) / 2f
                    val stripTop = y + 74f

                    coverWallGames.forEachIndexed { idx, g ->
                        val cx = startX + idx * (slotW + slotGap)
                        val cRect = RectF(cx, stripTop, cx + slotW, stripTop + slotH)
                        val bmp = bitmapMap[g.coverUrl.trim()]
                        if (bmp != null && !bmp.isRecycled) {
                            drawRoundedCroppedBitmap(canvas, bmp, cRect, 14f, alignTop = false)
                        } else {
                            fillPaint.color = cardAltColor
                            canvas.drawRoundRect(cRect, 14f, 14f, fillPaint)
                            boldPaint.textSize = 30f
                            boldPaint.color = accentBlue
                            boldPaint.textAlign = Paint.Align.CENTER
                            canvas.drawText(g.title.take(2), cRect.centerX(), cRect.centerY() + 10f, boldPaint)
                            boldPaint.textAlign = Paint.Align.LEFT
                        }
                        canvas.drawRoundRect(cRect, 14f, 14f, strokePaint)

                        if (g.rating > 0f) {
                            val rBadge = String.format(Locale.US, "★%.1f", g.rating)
                            boldPaint.textSize = 18f
                            val rw = boldPaint.measureText(rBadge) + 16f
                            fillPaint.color = Color.argb(190, 15, 21, 38)
                            canvas.drawRoundRect(RectF(cx + slotW - rw - 6f, stripTop + 6f, cx + slotW - 6f, stripTop + 34f), 8f, 8f, fillPaint)
                            boldPaint.color = Color.parseColor("#FBBF24")
                            canvas.drawText(rBadge, cx + slotW - rw + 2f, stripTop + 26f, boldPaint)
                        }

                        regPaint.textSize = 19f
                        regPaint.color = textPrimary
                        regPaint.textAlign = Paint.Align.CENTER
                        canvas.drawText(ellipsize(g.title, regPaint, slotW), cx + slotW / 2f, stripTop + slotH + 28f, regPaint)
                        regPaint.textAlign = Paint.Align.LEFT
                    }
                    y += coverWallH + sectionGap
                }

                // ===== 7. FAVORITE CHARACTERS WALL =====
                if (favWallH > 0f) {
                    drawPanel(margin, y, cardW, favWallH, 28f)
                    boldPaint.textSize = 26f
                    boldPaint.color = textPrimary
                    canvas.drawText("💖 年度心动本命角色", margin + innerPad, y + 50f, boldPaint)

                    val slotW = innerW / favChars.size
                    val avSize = 108f
                    val avTop = y + 76f
                    favChars.forEachIndexed { idx, (gameTitle, ch) ->
                        val centerX = margin + innerPad + slotW * idx + slotW / 2f
                        val avRect = RectF(centerX - avSize / 2f, avTop, centerX + avSize / 2f, avTop + avSize)
                        val avBmp = bitmapMap[ch.avatarUrl.trim()]
                        if (avBmp != null && !avBmp.isRecycled) {
                            drawRoundedCroppedBitmap(canvas, avBmp, avRect, avSize / 2f, alignTop = true)
                        } else {
                            fillPaint.color = if (darkStyle) Color.argb(50, 244, 114, 182) else Color.parseColor("#FCE4EC")
                            canvas.drawOval(avRect, fillPaint)
                            boldPaint.textSize = 34f
                            boldPaint.color = accentRose
                            boldPaint.textAlign = Paint.Align.CENTER
                            canvas.drawText(ch.name.take(1), avRect.centerX(), avRect.centerY() + 12f, boldPaint)
                        }
                        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            style = Paint.Style.STROKE
                            strokeWidth = 3f
                            color = accentRose
                        }
                        canvas.drawOval(avRect, ringPaint)

                        boldPaint.textSize = 22f
                        boldPaint.color = textPrimary
                        boldPaint.textAlign = Paint.Align.CENTER
                        canvas.drawText(ellipsize(ch.name, boldPaint, slotW - 18f), centerX, avTop + avSize + 30f, boldPaint)

                        regPaint.textSize = 18f
                        regPaint.color = textSecondary
                        regPaint.textAlign = Paint.Align.CENTER
                        canvas.drawText(ellipsize(gameTitle, regPaint, slotW - 18f), centerX, avTop + avSize + 56f, regPaint)
                    }
                    boldPaint.textAlign = Paint.Align.LEFT
                    regPaint.textAlign = Paint.Align.LEFT
                }

                // ===== FOOTER =====
                val footerY = totalHeight - 40f
                val dotGap = 18f
                val dotsStartX = width / 2f - (googleColors.size - 1) * dotGap / 2f
                googleColors.forEachIndexed { idx, c ->
                    fillPaint.color = c
                    canvas.drawCircle(dotsStartX + idx * dotGap, footerY - 30f, 5f, fillPaint)
                }
                regPaint.textSize = 22f
                regPaint.color = textSecondary
                regPaint.textAlign = Paint.Align.CENTER
                canvas.drawText("GalLog v${com.gallog.app.data.GALLOG_VERSION} · 铭记每一段心动的物语 · $dateStr", width / 2f, footerY + 8f, regPaint)

                val yearSuffix = if (report.year > 0) report.year.toString() else "AllTime"
                withContext(Dispatchers.IO) {
                    writeBitmapToCache(context, bitmap, "GalLog_Wrapped_${yearSuffix}_$fileStamp.png")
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
            clipData = ClipData.newRawUri(fileName, uri)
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
            clipData = ClipData.newRawUri(chooserTitle, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, chooserTitle)
        if (context !is Activity) {
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }
}
