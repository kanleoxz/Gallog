package com.gallog.app.ui.components

import com.gallog.app.data.CharacterRoute
import com.gallog.app.data.GameDomainLogic
import com.gallog.app.data.GameEntry
import com.gallog.app.data.GameStatus
import com.gallog.app.data.RecommendationPosterOptions
import com.gallog.app.data.RouteStatus
import com.gallog.desktop.platform.AppPaths
import com.gallog.desktop.platform.DesktopImageLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.FontMetrics
import java.awt.Graphics2D
import java.awt.GraphicsEnvironment
import java.awt.RenderingHints
import java.awt.geom.Ellipse2D
import java.awt.geom.RoundRectangle2D
import java.awt.image.BufferedImage
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.imageio.ImageIO
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * High-resolution 1080p PNG poster generator for Windows Desktop using Java2D + Skia artwork decoding.
 * Supports:
 * 1. Customizable Galgame Recommendation Poster (with real cover art & TopCenter-cropped character avatars)
 * 2. Dashboard Statistics Overview Poster
 * 3. Single Game Archive Poster
 */
object ShareCardGenerator {

    private val googleColors = arrayOf(
        Color(0x1A, 0x73, 0xE8),
        Color(0xEA, 0x43, 0x35),
        Color(0xF9, 0xAB, 0x00),
        Color(0x1E, 0x8E, 0x3E)
    )

    private val preferredFontFamily: String by lazy {
        val available = runCatching {
            GraphicsEnvironment.getLocalGraphicsEnvironment().availableFontFamilyNames.toSet()
        }.getOrDefault(emptySet())
        val candidates = listOf(
            "Microsoft YaHei UI",
            "Microsoft YaHei",
            "PingFang SC",
            "Noto Sans CJK SC",
            "SimHei",
            "Segoe UI",
            Font.SANS_SERIF
        )
        candidates.firstOrNull { it in available } ?: Font.SANS_SERIF
    }

    private fun font(size: Float, bold: Boolean = false): Font {
        val style = if (bold) Font.BOLD else Font.PLAIN
        return Font(preferredFontFamily, style, size.roundToInt()).deriveFont(size)
    }

    private data class MeasuredRecommendationCard(
        val game: GameEntry,
        val rank: Int,
        val titleLines: List<String>,
        val titleHeight: Float,
        val metaLine: String,
        val tagsLine: String,
        val playedChars: List<CharacterRoute>,
        val displayedChars: List<CharacterRoute>,
        val reviewLines: List<String>,
        val reviewHeight: Float,
        val topSectionHeight: Float,
        val charSectionHeight: Float,
        val reviewSectionHeight: Float,
        val totalHeight: Float
    )

    suspend fun generateRecommendationPoster(
        nickname: String,
        games: List<GameEntry>,
        options: RecommendationPosterOptions,
        outputDir: File = AppPaths.postersCacheDir
    ): Result<File> = runCatching {
        require(games.isNotEmpty()) { "请至少选择一部要推荐的作品" }

        val dateStr = SimpleDateFormat("yyyy.MM.dd", Locale.US).format(Date())
        val fileStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val bitmapMap = preloadArtworkBitmaps(games, options.includePlayedCharacters)

        withContext(Dispatchers.Default) {
            val width = 1080
            val outerMargin = 44f
            val cardWidth = width - outerMargin * 2f // 992
            val innerPad = 32f
            val innerWidth = cardWidth - innerPad * 2f // 928
            val coverW = 168f
            val coverH = 232f
            val coverGap = 28f
            val infoWidth = innerWidth - coverW - coverGap // 732

            val measureImg = BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB)
            val measureG = createHiResGraphics(measureImg)
            val cardTitleFont = font(33f, bold = true)
            val reviewFont = font(25f, bold = false)
            val titleFm = measureG.getFontMetrics(cardTitleFont)
            val reviewFm = measureG.getFontMetrics(reviewFont)
            val titleLineH = titleFm.height + 6f
            val reviewLineH = reviewFm.height + 10f

            val measuredCards = games.mapIndexed { index, game ->
                val titleLines = wrapText(game.title, titleFm, infoWidth, maxLines = 2)
                val titleHeight = max(titleLineH, titleLines.size * titleLineH)

                val metaLine = listOf(game.brand, game.releaseDate)
                    .filter { it.isNotBlank() }
                    .joinToString(" · ")
                val tagsLine = game.tags.take(4).joinToString("  ") { "#$it" }

                var infoHeight = 36f // Rank + status pill row
                infoHeight += 10f + titleHeight
                if (metaLine.isNotBlank()) infoHeight += 8f + 30f
                infoHeight += 16f + 46f // Score + optional hours pill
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
                val reviewLines = if (options.includeReview && trimmedReview.isNotEmpty()) {
                    wrapText(trimmedReview, reviewFm, innerWidth - 56f, maxLines = 6)
                } else {
                    emptyList()
                }
                val reviewHeight = reviewLines.size * reviewLineH
                val reviewSectionHeight = if (reviewLines.isNotEmpty()) {
                    22f + 20f + 28f + 10f + reviewHeight + 22f
                } else {
                    0f
                }

                val totalCardHeight = innerPad + topSectionHeight + charSectionHeight + reviewSectionHeight + innerPad
                MeasuredRecommendationCard(
                    game = game,
                    rank = index + 1,
                    titleLines = titleLines,
                    titleHeight = titleHeight,
                    metaLine = metaLine,
                    tagsLine = tagsLine,
                    playedChars = playedChars,
                    displayedChars = displayedChars,
                    reviewLines = reviewLines,
                    reviewHeight = reviewHeight,
                    topSectionHeight = topSectionHeight,
                    charSectionHeight = charSectionHeight,
                    reviewSectionHeight = reviewSectionHeight,
                    totalHeight = totalCardHeight
                )
            }
            measureG.dispose()

            val headerTop = 44f
            val headerHeight = 232f
            val cardSpacing = 24f
            val footerHeight = 96f
            val totalHeight = (headerTop + headerHeight + 28f +
                measuredCards.sumOf { it.totalHeight.toDouble() }.toFloat() +
                max(0, measuredCards.size - 1) * cardSpacing +
                footerHeight).roundToInt().coerceAtLeast(720)

            val image = BufferedImage(width, totalHeight, BufferedImage.TYPE_INT_ARGB)
            val g = createHiResGraphics(image)
            try {
                g.color = Color(0xF8, 0xF9, 0xFA)
                g.fillRect(0, 0, width, totalHeight)
                drawGoogleAccentBar(g, width.toFloat(), 14f)

                // ===== Header Card =====
                drawCard(g, outerMargin, headerTop, cardWidth, headerHeight, 32f)

                val safeNick = nickname.trim().ifBlank { "Galgame 旅人" }
                val resolvedTitle = options.posterTitle.trim().ifBlank { "$safeNick 的 Galgame 推荐清单" }
                val rated = games.filter { it.rating > 0f }
                val avgStr = if (rated.isEmpty()) "—" else String.format(Locale.US, "★%.1f", rated.map { it.rating.toDouble() }.average())

                g.font = font(23f, bold = true)
                g.color = Color(0x1A, 0x73, 0xE8)
                g.drawString("GALLOG · 游戏推荐清单", outerMargin + 40f, headerTop + 58f)

                g.font = font(42f, bold = true)
                g.color = Color(0x20, 0x21, 0x24)
                g.drawString(ellipsize(resolvedTitle, g.fontMetrics, innerWidth - 16f), outerMargin + 40f, headerTop + 122f)

                g.font = font(24f, bold = false)
                g.color = Color(0x5F, 0x63, 0x68)
                g.drawString(
                    ellipsize("精选 ${games.size} 部作品 · 均分 $avgStr · $dateStr", g.fontMetrics, innerWidth - 16f),
                    outerMargin + 40f,
                    headerTop + 172f
                )

                val includedLabels = buildList {
                    add("个人评分")
                    if (options.includePlayHours) add("游玩时长")
                    if (options.includePlayedCharacters) add("已推角色")
                    if (options.includeReview) add("个人短评")
                }.joinToString(" · ")
                g.font = font(20f, bold = false)
                g.color = Color(0x80, 0x86, 0x8B)
                g.drawString(
                    ellipsize("展示内容：$includedLabels", g.fontMetrics, innerWidth - 16f),
                    outerMargin + 40f,
                    headerTop + 208f
                )

                // ===== Render Game Cards =====
                var currentY = headerTop + headerHeight + 28f
                measuredCards.forEach { card ->
                    val game = card.game
                    drawCard(g, outerMargin, currentY, cardWidth, card.totalHeight, 28f)

                    val contentLeft = outerMargin + innerPad
                    val contentTop = currentY + innerPad

                    // 1. Cover Art
                    val coverBmp = bitmapMap[game.coverUrl.trim()]
                    if (coverBmp != null) {
                        drawRoundedCroppedImage(g, coverBmp, contentLeft, contentTop, coverW, coverH, 20f, alignTop = false)
                    } else {
                        g.color = Color(0xE8, 0xF0, 0xFE)
                        g.fill(RoundRectangle2D.Float(contentLeft, contentTop, coverW, coverH, 20f, 20f))
                        g.color = Color(0x1A, 0x73, 0xE8)
                        g.font = font(42f, bold = true)
                        drawCenteredText(g, game.title.take(2), contentLeft + coverW / 2f, contentTop + coverH / 2f)
                    }
                    g.color = Color(0xDA, 0xDC, 0xE0)
                    g.stroke = BasicStroke(2f)
                    g.draw(RoundRectangle2D.Float(contentLeft, contentTop, coverW, coverH, 20f, 20f))

                    // 2. Game Info Column
                    val infoLeft = contentLeft + coverW + coverGap
                    var infoY = contentTop

                    // Rank + Status Pills
                    g.font = font(20f, bold = true)
                    val rankText = String.format(Locale.US, "#%02d", card.rank)
                    val rankPillW = g.fontMetrics.stringWidth(rankText) + 28f
                    g.color = Color(0xE8, 0xF0, 0xFE)
                    g.fill(RoundRectangle2D.Float(infoLeft, infoY, rankPillW, 34f, 10f, 10f))
                    g.color = Color(0x1A, 0x73, 0xE8)
                    g.drawString(rankText, infoLeft + 14f, infoY + 24f)

                    val statusColor = colorFromHex(game.status.colorHex)
                    val statusText = game.status.label
                    val statusPillW = g.fontMetrics.stringWidth(statusText) + 28f
                    val statusLeft = infoLeft + rankPillW + 12f
                    g.color = Color(statusColor.red, statusColor.green, statusColor.blue, 34)
                    g.fill(RoundRectangle2D.Float(statusLeft, infoY, statusPillW, 34f, 10f, 10f))
                    g.color = statusColor
                    g.drawString(statusText, statusLeft + 14f, infoY + 24f)

                    infoY += 46f

                    // Title lines
                    g.font = cardTitleFont
                    g.color = Color(0x20, 0x21, 0x24)
                    val tFm = g.fontMetrics
                    var ty = infoY + tFm.ascent
                    card.titleLines.forEach { line ->
                        g.drawString(line, infoLeft, ty)
                        ty += titleLineH
                    }
                    infoY += card.titleHeight

                    // Meta line
                    if (card.metaLine.isNotBlank()) {
                        infoY += 8f
                        g.font = font(22f, bold = false)
                        g.color = Color(0x5F, 0x63, 0x68)
                        g.drawString(ellipsize(card.metaLine, g.fontMetrics, infoWidth), infoLeft, infoY + 23f)
                        infoY += 30f
                    }

                    // Score pill + optional play hours pill
                    infoY += 16f
                    g.font = font(24f, bold = true)
                    val scoreText = if (game.rating > 0f) {
                        String.format(Locale.US, "★ %.1f / 10", game.rating)
                    } else {
                        "★ 暂未评分"
                    }
                    val scorePillW = g.fontMetrics.stringWidth(scoreText) + 34f
                    g.color = Color(0xFE, 0xF7, 0xE0)
                    g.fill(RoundRectangle2D.Float(infoLeft, infoY, scorePillW, 46f, 14f, 14f))
                    g.color = Color(0xF9, 0xAB, 0x00)
                    g.stroke = BasicStroke(1.8f)
                    g.draw(RoundRectangle2D.Float(infoLeft, infoY, scorePillW, 46f, 14f, 14f))
                    g.color = Color(0xB0, 0x60, 0x00)
                    g.drawString(scoreText, infoLeft + 17f, infoY + 32f)

                    if (options.includePlayHours) {
                        g.font = font(23f, bold = true)
                        val hoursText = String.format(Locale.US, "%.1f 小时", game.playHours)
                        val hoursPillW = g.fontMetrics.stringWidth(hoursText) + 32f
                        val hoursLeft = infoLeft + scorePillW + 14f
                        if (hoursLeft + hoursPillW <= contentLeft + innerWidth + 2f) {
                            g.color = Color(0xE8, 0xF0, 0xFE)
                            g.fill(RoundRectangle2D.Float(hoursLeft, infoY, hoursPillW, 46f, 14f, 14f))
                            g.color = Color(0x19, 0x67, 0xD2)
                            g.drawString(hoursText, hoursLeft + 16f, infoY + 32f)
                        }
                    }
                    infoY += 46f

                    // Tags line
                    if (card.tagsLine.isNotBlank()) {
                        infoY += 14f
                        g.font = font(21f, bold = false)
                        g.color = Color(0x5F, 0x63, 0x68)
                        g.drawString(ellipsize(card.tagsLine, g.fontMetrics, infoWidth), infoLeft, infoY + 22f)
                    }

                    var sectionY = contentTop + card.topSectionHeight

                    // 3. Optional Played Characters Section
                    if (card.displayedChars.isNotEmpty()) {
                        sectionY += 22f
                        g.color = Color(0xE8, 0xEA, 0xED)
                        g.stroke = BasicStroke(2f)
                        g.drawLine(contentLeft.roundToInt(), sectionY.roundToInt(), (contentLeft + innerWidth).roundToInt(), sectionY.roundToInt())
                        sectionY += 22f

                        g.font = font(22f, bold = true)
                        g.color = Color(0x1A, 0x73, 0xE8)
                        g.drawString("已推角色（${card.playedChars.size}）", contentLeft, sectionY + 23f)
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

                            g.color = Color(0xF8, 0xF9, 0xFA)
                            g.fill(RoundRectangle2D.Float(chipLeft, chipTop, chipW, chipH, 18f, 18f))
                            g.color = Color(0xDA, 0xDC, 0xE0)
                            g.stroke = BasicStroke(1.8f)
                            g.draw(RoundRectangle2D.Float(chipLeft, chipTop, chipW, chipH, 18f, 18f))

                            // Circular character avatar (TopCenter crop so face is preserved)
                            val avX = chipLeft + 10f
                            val avY = chipTop + 10f
                            val avSize = 48f
                            val charBmp = bitmapMap[ch.avatarUrl.trim()]
                            if (charBmp != null) {
                                drawRoundedCroppedImage(g, charBmp, avX, avY, avSize, avSize, avSize, alignTop = true)
                            } else {
                                g.color = if (ch.isFavorite) Color(0xFC, 0xE8, 0xE6) else Color(0xE8, 0xF0, 0xFE)
                                g.fill(Ellipse2D.Float(avX, avY, avSize, avSize))
                                g.color = if (ch.isFavorite) Color(0xEA, 0x43, 0x35) else Color(0x1A, 0x73, 0xE8)
                                g.font = font(21f, bold = true)
                                drawCenteredText(g, ch.name.take(1), avX + avSize / 2f, avY + avSize / 2f)
                            }

                            val statusBadgeText = buildString {
                                if (ch.isFavorite) append("♥ ")
                                append(if (ch.status == RouteStatus.CLEARED) "已通" else "推进中")
                            }
                            g.font = font(18f, bold = true)
                            val badgeWidth = g.fontMetrics.stringWidth(statusBadgeText).toFloat()
                            g.color = when {
                                ch.isFavorite -> Color(0xEA, 0x43, 0x35)
                                ch.status == RouteStatus.CLEARED -> Color(0x1E, 0x8E, 0x3E)
                                else -> Color(0x1A, 0x73, 0xE8)
                            }
                            g.drawString(statusBadgeText, chipLeft + chipW - 14f - badgeWidth, chipTop + chipH / 2f + 7f)

                            g.font = font(22f, bold = true)
                            g.color = Color(0x20, 0x21, 0x24)
                            val nameMaxW = (chipW - 72f - badgeWidth - 24f).coerceAtLeast(80f)
                            val safeCharName = ellipsize(ch.name, g.fontMetrics, nameMaxW)
                            g.drawString(safeCharName, chipLeft + 70f, chipTop + chipH / 2f + 8f)
                        }

                        val rows = ceil(card.displayedChars.size / 2.0).toInt()
                        sectionY += rows * chipH + (rows - 1) * rowGap
                        if (card.playedChars.size > 6) {
                            sectionY += 6f
                            g.font = font(20f, bold = false)
                            g.color = Color(0x80, 0x86, 0x8B)
                            g.drawString("另有 ${card.playedChars.size - 6} 位已推角色未展示", contentLeft, sectionY + 20f)
                            sectionY += 26f
                        }
                    }

                    // 4. Optional Personal Review Quote Section
                    if (card.reviewLines.isNotEmpty()) {
                        sectionY += 22f
                        val quoteHeight = 20f + 28f + 10f + card.reviewHeight + 22f
                        g.color = Color(0xF8, 0xF9, 0xFA)
                        g.fill(RoundRectangle2D.Float(contentLeft, sectionY, innerWidth, quoteHeight, 18f, 18f))

                        g.color = Color(0x1A, 0x73, 0xE8)
                        g.fill(RoundRectangle2D.Float(contentLeft, sectionY, 8f, quoteHeight, 4f, 4f))

                        g.font = font(19f, bold = true)
                        g.color = Color(0x5F, 0x63, 0x68)
                        g.drawString("推荐短评", contentLeft + 28f, sectionY + 38f)

                        g.font = reviewFont
                        g.color = Color(0x3C, 0x40, 0x43)
                        var ry = sectionY + 56f + g.fontMetrics.ascent
                        card.reviewLines.forEach { line ->
                            g.drawString(line, contentLeft + 28f, ry)
                            ry += reviewLineH
                        }
                    }

                    currentY += card.totalHeight + cardSpacing
                }

                // ===== Brand Footer =====
                val footerCenterY = totalHeight - 44f
                val dotRadius = 5f
                val dotGap = 18f
                val dotsStartX = width / 2f - (googleColors.size - 1) * dotGap / 2f
                googleColors.forEachIndexed { idx, c ->
                    g.color = c
                    val cx = dotsStartX + idx * dotGap
                    g.fill(Ellipse2D.Float(cx - dotRadius, footerCenterY - 26f - dotRadius, dotRadius * 2, dotRadius * 2))
                }
                g.font = font(22f, bold = false)
                g.color = Color(0x80, 0x86, 0x8B)
                val footerText = "GalLog · 记录每一段 Galgame 旅程"
                val fw = g.fontMetrics.stringWidth(footerText)
                g.drawString(footerText, (width - fw) / 2f, footerCenterY + 12f)

                withContext(Dispatchers.IO) {
                    writePng(outputDir, image, "GalLog_Recommend_$fileStamp.png")
                }
            } finally {
                g.dispose()
            }
        }
    }

    suspend fun generateDashboardPoster(
        nickname: String,
        games: List<GameEntry>,
        outputDir: File = AppPaths.postersCacheDir
    ): Result<File> = runCatching {
        val dateStr = SimpleDateFormat("yyyy.MM.dd", Locale.US).format(Date())
        val fileStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())

        withContext(Dispatchers.Default) {
            val width = 1080
            val height = 1520
            val image = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
            val g = createHiResGraphics(image)
            try {
                g.color = Color(0xF8, 0xF9, 0xFA)
                g.fillRect(0, 0, width, height)
                drawGoogleAccentBar(g, width.toFloat(), 12f)

                // Header Card
                drawCard(g, 48f, 48f, width - 96f, 242f, 32f)

                g.font = font(25f, bold = true)
                g.color = Color(0x1A, 0x73, 0xE8)
                g.drawString("GALLOG · 游玩数据概览", 92f, 114f)

                g.font = font(46f, bold = true)
                g.color = Color(0x20, 0x21, 0x24)
                val safeNick = nickname.trim().ifBlank { "Galgame 旅人" }
                g.drawString(ellipsize("$safeNick 的 Galgame 档案", g.fontMetrics, width - 184f), 92f, 182f)

                g.font = font(26f, bold = false)
                g.color = Color(0x5F, 0x63, 0x68)
                g.drawString("生成日期：$dateStr", 92f, 240f)

                val totalGames = games.size
                val clearedGames = games.count { it.status == GameStatus.CLEARED || it.status == GameStatus.ALL_CLEAR }
                val totalRoutesCleared = games.sumOf { it.clearedRouteCount }
                val totalHours = games.sumOf { it.playHours.toDouble() }
                val ratedGames = games.filter { it.rating > 0f }
                val avgRating = if (ratedGames.isEmpty()) 0.0 else ratedGames.map { it.rating.toDouble() }.average()

                val kpiColors = listOf(
                    Color(0x1A, 0x73, 0xE8),
                    Color(0x1E, 0x8E, 0x3E),
                    Color(0xEA, 0x43, 0x35),
                    Color(0xF9, 0xAB, 0x00)
                )
                val kpis = listOf(
                    "收录作品" to "$totalGames 部",
                    "通关 / 制霸" to "$clearedGames 部",
                    "已通角色线" to "$totalRoutesCleared 条",
                    "累计推图时长" to String.format(Locale.US, "%.1f h", totalHours)
                )

                kpis.forEachIndexed { idx, (label, value) ->
                    val col = idx % 2
                    val row = idx / 2
                    val left = 48f + col * 504f
                    val top = 330f + row * 184f
                    drawCard(g, left, top, 480f, 160f, 28f)
                    g.font = font(50f, bold = true)
                    g.color = kpiColors[idx]
                    g.drawString(value, left + 36f, top + 82f)
                    g.font = font(25f, bold = false)
                    g.color = Color(0x5F, 0x63, 0x68)
                    g.drawString(label, left + 36f, top + 128f)
                }

                g.font = font(34f, bold = true)
                g.color = Color(0x20, 0x21, 0x24)
                g.drawString("高分殿堂 TOP 5（均分 ${String.format(Locale.US, "%.1f", avgRating)}）", 56f, 760f)

                val topGames = games
                    .sortedWith(compareByDescending<GameEntry> { it.rating }.thenByDescending { it.playHours })
                    .take(5)

                var y = 804f
                topGames.forEachIndexed { idx, game ->
                    drawCard(g, 48f, y, width - 96f, 112f, 24f)

                    g.font = font(30f, bold = true)
                    g.color = Color(0x20, 0x21, 0x24)
                    g.drawString(ellipsize("${idx + 1}. ${game.title}", g.fontMetrics, 720f), 84f, y + 48f)

                    g.font = font(23f, bold = false)
                    g.color = Color(0x5F, 0x63, 0x68)
                    val info = ellipsize(
                        "${game.status.label} · ${game.clearedRouteCount}/${game.routeCharacters.size}线 · ${String.format(Locale.US, "%.1fh", game.playHours)}",
                        g.fontMetrics,
                        720f
                    )
                    g.drawString(info, 84f, y + 88f)

                    g.font = font(27f, bold = true)
                    g.color = Color(0x1A, 0x73, 0xE8)
                    val scoreStr = if (game.rating > 0f) "★ ${String.format(Locale.US, "%.1f", game.rating)}" else "未评分"
                    val sw = g.fontMetrics.stringWidth(scoreStr)
                    g.drawString(scoreStr, width - 84f - sw, y + 66f)
                    y += 128f
                }

                g.font = font(23f, bold = false)
                g.color = Color(0x80, 0x86, 0x8B)
                val footer = "GalLog · 清爽记录每一段 Galgame 旅程"
                val fw = g.fontMetrics.stringWidth(footer)
                g.drawString(footer, (width - fw) / 2f, height - 40f)

                withContext(Dispatchers.IO) {
                    writePng(outputDir, image, "GalLog_Dashboard_$fileStamp.png")
                }
            } finally {
                g.dispose()
            }
        }
    }

    suspend fun generateSingleGamePoster(
        game: GameEntry,
        outputDir: File = AppPaths.postersCacheDir
    ): Result<File> = runCatching {
        val coverBmp = game.coverUrl.trim().takeIf { it.isNotEmpty() }?.let { url ->
            withTimeoutOrNull(4_500L) { DesktopImageLoader.loadBufferedImage(url) }
        }

        withContext(Dispatchers.Default) {
            val width = 1080
            val height = 1520
            val image = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
            val g = createHiResGraphics(image)
            try {
                g.color = Color(0xF8, 0xF9, 0xFA)
                g.fillRect(0, 0, width, height)
                drawGoogleAccentBar(g, width.toFloat(), 12f)

                drawCard(g, 48f, 48f, width - 96f, height - 136f, 32f)

                val textLeft = if (coverBmp != null) 278f else 96f
                val headerMaxW = width - textLeft - 96f

                if (coverBmp != null) {
                    drawRoundedCroppedImage(g, coverBmp, 96f, 92f, 152f, 204f, 18f, alignTop = false)
                    g.color = Color(0xDA, 0xDC, 0xE0)
                    g.stroke = BasicStroke(2f)
                    g.draw(RoundRectangle2D.Float(96f, 92f, 152f, 204f, 18f, 18f))
                }

                g.font = font(26f, bold = true)
                g.color = Color(0x1A, 0x73, 0xE8)
                g.drawString("GALLOG 推图档案 · ${game.status.label}", textLeft, 132f)

                g.font = font(44f, bold = true)
                g.color = Color(0x20, 0x21, 0x24)
                g.drawString(ellipsize(game.title, g.fontMetrics, headerMaxW), textLeft, 206f)

                g.font = font(26f, bold = false)
                g.color = Color(0x5F, 0x63, 0x68)
                val metaLine = listOf(game.brand, game.releaseDate)
                    .filter { it.isNotBlank() }
                    .joinToString(" · ")
                    .ifBlank { "GalLog 个人记录" }
                g.drawString(ellipsize(metaLine, g.fontMetrics, headerMaxW), textLeft, 258f)

                g.color = Color(0xE8, 0xEA, 0xED)
                g.stroke = BasicStroke(2f)
                g.drawLine(96, 324, width - 96, 324)

                g.font = font(56f, bold = true)
                g.color = Color(0x1A, 0x73, 0xE8)
                val scoreStr = if (game.rating > 0f) String.format(Locale.US, "★ %.1f / 10", game.rating) else "尚未评分"
                g.drawString(scoreStr, 96f, 404f)

                g.font = font(26f, bold = false)
                g.color = Color(0x5F, 0x63, 0x68)
                val dims = "剧情 ${String.format(Locale.US, "%.1f", game.dimensions.story)}  ·  " +
                    "画风 ${String.format(Locale.US, "%.1f", game.dimensions.art)}  ·  " +
                    "音乐 ${String.format(Locale.US, "%.1f", game.dimensions.music)}  ·  " +
                    "人设 ${String.format(Locale.US, "%.1f", game.dimensions.character)}"
                g.drawString(dims, 96f, 460f)

                g.color = Color(0xE8, 0xEA, 0xED)
                g.drawLine(96, 494, width - 96, 494)

                g.font = font(26f, bold = true)
                g.color = Color(0x1A, 0x73, 0xE8)
                g.drawString("角色剧情线进度（${game.clearedRouteCount} / ${game.routeCharacters.size} 已通关）", 96f, 548f)

                var y = 600f
                val routeChars = GameDomainLogic.sortCharactersByCategory(game.characters).take(8)
                routeChars.forEach { ch ->
                    val (badge, badgeColor) = when (ch.status) {
                        RouteStatus.CLEARED -> "✓ 已通关" to Color(0x1E, 0x8E, 0x3E)
                        RouteStatus.IN_PROGRESS -> "● 推进中" to Color(0x1A, 0x73, 0xE8)
                        RouteStatus.NOT_STARTED -> "○ 未开始" to Color(0x80, 0x86, 0x8B)
                    }
                    val fav = if (ch.isFavorite) " ♥" else ""
                    val cvText = if (ch.cv.isNotBlank()) " · CV: ${ch.cv}" else ""
                    g.font = font(27f, bold = false)
                    g.color = Color(0x20, 0x21, 0x24)
                    g.drawString(ellipsize("${ch.name}$fav$cvText", g.fontMetrics, 700f), 96f, y)

                    g.font = font(24f, bold = true)
                    g.color = badgeColor
                    val bw = g.fontMetrics.stringWidth(badge)
                    g.drawString(badge, width - 96f - bw, y)
                    y += 48f
                }

                val reviewTop = max(y + 26f, 970f)
                g.color = Color(0xE8, 0xEA, 0xED)
                g.drawLine(96, (reviewTop - 24f).roundToInt(), width - 96, (reviewTop - 24f).roundToInt())

                g.font = font(26f, bold = true)
                g.color = Color(0x1A, 0x73, 0xE8)
                g.drawString("个人感想", 96f, reviewTop + 20f)

                val reviewBody = game.review.ifBlank { "暂未填写推完感想，继续享受这段美好的物语吧。" }
                g.font = font(27f, bold = false)
                g.color = Color(0x3C, 0x40, 0x43)
                val reviewLines = wrapText(reviewBody, g.fontMetrics, (width - 192).toFloat(), maxLines = 6)
                val lineH = g.fontMetrics.height + 10f
                var ry = reviewTop + 56f + g.fontMetrics.ascent
                reviewLines.forEach { line ->
                    g.drawString(line, 96f, ry)
                    ry += lineH
                }

                g.font = font(23f, bold = false)
                g.color = Color(0x80, 0x86, 0x8B)
                val footer = "GalLog · 清爽记录每一段 Galgame 旅程"
                val fw = g.fontMetrics.stringWidth(footer)
                g.drawString(footer, (width - fw) / 2f, height - 34f)

                val safeName = game.title
                    .replace(Regex("[^a-zA-Z0-9\\u3040-\\u30ff\\u4e00-\\u9fa5]+"), "_")
                    .trim('_')
                    .take(20)
                    .ifBlank { "Game" }
                withContext(Dispatchers.IO) {
                    writePng(outputDir, image, "GalLog_$safeName.png")
                }
            } finally {
                g.dispose()
            }
        }
    }

    private suspend fun preloadArtworkBitmaps(
        games: List<GameEntry>,
        includeCharacters: Boolean
    ): Map<String, BufferedImage> = coroutineScope {
        val urls = linkedSetOf<String>()
        games.forEach { game ->
            val cover = game.coverUrl.trim()
            if (cover.isNotEmpty()) urls.add(cover)
            if (includeCharacters) {
                GameDomainLogic.extractPlayedCharacters(game).take(6).forEach { ch ->
                    val av = ch.avatarUrl.trim()
                    if (av.isNotEmpty()) urls.add(av)
                }
            }
        }
        urls.map { urlOrPath ->
            async(Dispatchers.IO) {
                val bmp = withTimeoutOrNull(4_500L) {
                    DesktopImageLoader.loadBufferedImage(urlOrPath)
                }
                if (bmp != null) urlOrPath to bmp else null
            }
        }.awaitAll().filterNotNull().toMap()
    }

    private fun createHiResGraphics(image: BufferedImage): Graphics2D {
        return image.createGraphics().apply {
            setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
            setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
            setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
            setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON)
        }
    }

    private fun drawCard(g: Graphics2D, x: Float, y: Float, w: Float, h: Float, radius: Float) {
        val rect = RoundRectangle2D.Float(x, y, w, h, radius, radius)
        g.color = Color.WHITE
        g.fill(rect)
        g.color = Color(0xDA, 0xDC, 0xE0)
        g.stroke = BasicStroke(2f)
        g.draw(rect)
    }

    private fun drawGoogleAccentBar(g: Graphics2D, totalWidth: Float, barHeight: Float) {
        val segWidth = totalWidth / googleColors.size
        googleColors.forEachIndexed { index, c ->
            g.color = c
            g.fillRect(
                (index * segWidth).roundToInt(),
                0,
                ceil(segWidth).toInt(),
                barHeight.roundToInt()
            )
        }
    }

    private fun drawRoundedCroppedImage(
        g: Graphics2D,
        src: BufferedImage,
        dx: Float,
        dy: Float,
        dw: Float,
        dh: Float,
        cornerRadius: Float,
        alignTop: Boolean
    ) {
        val bw = src.width
        val bh = src.height
        if (bw <= 0 || bh <= 0) return

        val destRatio = dw / dh
        val srcRatio = bw.toFloat() / bh.toFloat()
        val sx1: Int
        val sy1: Int
        val sx2: Int
        val sy2: Int
        if (srcRatio > destRatio) {
            val newW = (bh * destRatio).roundToInt().coerceIn(1, bw)
            sx1 = (bw - newW) / 2
            sy1 = 0
            sx2 = sx1 + newW
            sy2 = bh
        } else {
            val newH = (bw / destRatio).roundToInt().coerceIn(1, bh)
            sx1 = 0
            sy1 = if (alignTop) 0 else (bh - newH) / 2
            sx2 = bw
            sy2 = (sy1 + newH).coerceAtMost(bh)
        }

        val oldClip = g.clip
        g.clip(RoundRectangle2D.Float(dx, dy, dw, dh, cornerRadius, cornerRadius))
        g.drawImage(
            src,
            dx.roundToInt(),
            dy.roundToInt(),
            (dx + dw).roundToInt(),
            (dy + dh).roundToInt(),
            sx1,
            sy1,
            sx2,
            sy2,
            null
        )
        g.clip = oldClip
    }

    private fun drawCenteredText(g: Graphics2D, text: String, centerX: Float, centerY: Float) {
        val fm = g.fontMetrics
        val x = centerX - fm.stringWidth(text) / 2f
        val y = centerY + (fm.ascent - fm.descent) / 2f
        g.drawString(text, x, y)
    }

    private fun colorFromHex(argb: Long): Color {
        val r = ((argb shr 16) and 0xFF).toInt()
        val gr = ((argb shr 8) and 0xFF).toInt()
        val b = (argb and 0xFF).toInt()
        return Color(r, gr, b)
    }

    private fun ellipsize(text: String, fm: FontMetrics, maxWidth: Float): String {
        if (fm.stringWidth(text) <= maxWidth) return text
        val ellipsis = "…"
        val ellipsisW = fm.stringWidth(ellipsis)
        val sb = StringBuilder()
        for (ch in text) {
            if (fm.stringWidth(sb.toString() + ch) + ellipsisW > maxWidth) break
            sb.append(ch)
        }
        return sb.toString().trimEnd() + ellipsis
    }

    private fun wrapText(text: String, fm: FontMetrics, maxWidth: Float, maxLines: Int): List<String> {
        if (text.isBlank()) return emptyList()
        val lines = mutableListOf<String>()
        val paragraphs = text.replace("\r\n", "\n").split('\n')

        for (para in paragraphs) {
            if (lines.size >= maxLines) break
            if (para.isEmpty()) continue
            var current = StringBuilder()
            var i = 0
            while (i < para.length) {
                val ch = para[i]
                val candidate = current.toString() + ch
                if (fm.stringWidth(candidate) <= maxWidth || current.isEmpty()) {
                    current.append(ch)
                    i++
                } else {
                    if (lines.size == maxLines - 1) {
                        val remaining = current.toString() + para.substring(i)
                        lines.add(ellipsize(remaining, fm, maxWidth))
                        return lines
                    }
                    lines.add(current.toString())
                    current = StringBuilder()
                }
            }
            if (current.isNotEmpty()) {
                if (lines.size == maxLines - 1 && para != paragraphs.last()) {
                    lines.add(ellipsize("$current…", fm, maxWidth))
                    return lines
                }
                lines.add(current.toString())
            }
        }
        return lines.take(maxLines)
    }

    private fun writePng(dir: File, image: BufferedImage, fileName: String): File {
        dir.mkdirs()
        val file = File(dir, fileName)
        ImageIO.write(image, "png", file)
        return file
    }
}
