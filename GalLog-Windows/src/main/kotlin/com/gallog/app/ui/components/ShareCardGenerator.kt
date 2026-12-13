package com.gallog.app.ui.components

import com.gallog.app.data.AnnualReportData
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

    /**
     * Generates a 1080p Annual Wrapped Poster (年度总结海报) PNG file supporting both
     * Dark Starlight ("暗夜星河") and Editorial Light ("纯净留白") visual themes.
     */
    suspend fun generateAnnualWrappedPoster(
        report: AnnualReportData,
        darkStyle: Boolean = true,
        outputDir: File = AppPaths.postersCacheDir
    ): Result<File> = runCatching {
        require(report.totalGames > 0) { "该年份暂无游玩记录，可切换其他年份或「全生涯总览」" }

        val dateStr = SimpleDateFormat("yyyy.MM.dd", Locale.US).format(Date())
        val fileStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())

        val bitmapMap = coroutineScope {
            val urls = linkedSetOf<String>()
            report.topGameOfTheYear?.coverUrl?.trim()?.takeIf { it.isNotEmpty() }?.let { urls.add(it) }
            report.topGamesGrid.take(5).forEach { g ->
                g.coverUrl.trim().takeIf { it.isNotEmpty() }?.let { urls.add(it) }
            }
            report.favoriteCharacters.take(4).forEach { (_, ch) ->
                ch.avatarUrl.trim().takeIf { it.isNotEmpty() }?.let { urls.add(it) }
            }
            urls.map { u ->
                async(Dispatchers.IO) {
                    val bmp = withTimeoutOrNull(4_500L) {
                        DesktopImageLoader.loadBufferedImage(u)
                    }
                    if (bmp != null) u to bmp else null
                }
            }.awaitAll().filterNotNull().toMap()
        }

        withContext(Dispatchers.Default) {
            val width = 1080
            val margin = 44f
            val cardW = width - margin * 2f // 992
            val innerPad = 32f
            val innerW = cardW - innerPad * 2f // 928
            val sectionGap = 24f

            val bgColor = if (darkStyle) Color(0x0F, 0x15, 0x26) else Color(0xF8, 0xF9, 0xFA)
            val cardColor = if (darkStyle) Color(0x18, 0x20, 0x36) else Color.WHITE
            val cardAltColor = if (darkStyle) Color(0x1E, 0x29, 0x44) else Color(0xF1, 0xF3, 0xF4)
            val borderColor = if (darkStyle) Color(0x2A, 0x36, 0x56) else Color(0xDA, 0xDC, 0xE0)
            val textPrimary = if (darkStyle) Color(0xF8, 0xFA, 0xFC) else Color(0x20, 0x21, 0x24)
            val textSecondary = if (darkStyle) Color(0x94, 0xA3, 0xB8) else Color(0x5F, 0x63, 0x68)
            val accentBlue = if (darkStyle) Color(0x60, 0xA5, 0xFA) else Color(0x1A, 0x73, 0xE8)
            val accentGreen = if (darkStyle) Color(0x34, 0xD3, 0x99) else Color(0x1E, 0x8E, 0x3E)
            val accentRose = if (darkStyle) Color(0xF4, 0x72, 0xB6) else Color(0xE9, 0x1E, 0x63)
            val accentGold = if (darkStyle) Color(0xFB, 0xBF, 0x24) else Color(0xD9, 0x77, 0x06)
            val accentPurple = if (darkStyle) Color(0xA7, 0x8B, 0xFA) else Color(0x84, 0x30, 0xCE)

            val heroH = 316f
            val kpiSectionH = 292f
            val goty = report.topGameOfTheYear

            val measureImg = BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB)
            val measureG = createHiResGraphics(measureImg)
            val reviewFont = font(22f, bold = false)
            val reviewFm = measureG.getFontMetrics(reviewFont)
            val reviewLineH = reviewFm.height + 8f
            val gotyReviewText = goty?.review?.trim().orEmpty()
            val gotyReviewLines = if (gotyReviewText.isNotEmpty()) {
                wrapText("“$gotyReviewText”", reviewFm, innerW - 210f, maxLines = 3)
            } else {
                emptyList()
            }
            measureG.dispose()

            val gotyH = if (goty != null) {
                val baseH = 352f
                val extra = if (gotyReviewLines.isNotEmpty()) max(0f, gotyReviewLines.size * reviewLineH - 68f) else 0f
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
            val image = BufferedImage(width, totalHeight, BufferedImage.TYPE_INT_ARGB)
            val g = createHiResGraphics(image)
            try {
                g.color = bgColor
                g.fillRect(0, 0, width, totalHeight)
                drawGoogleAccentBar(g, width.toFloat(), 14f)

                if (darkStyle) {
                    g.color = Color(0x60, 0xA5, 0xFA, 24)
                    g.fill(Ellipse2D.Float(width - 340f, -80f, 440f, 440f))
                    g.color = Color(0xA7, 0x8B, 0xFA, 20)
                    g.fill(Ellipse2D.Float(-70f, 160f, 360f, 360f))
                }

                fun drawPanel(x: Float, py: Float, w: Float, h: Float, radius: Float = 28f, bg: Color = cardColor) {
                    val r = RoundRectangle2D.Float(x, py, w, h, radius, radius)
                    g.color = bg
                    g.fill(r)
                    g.color = borderColor
                    g.stroke = BasicStroke(2f)
                    g.draw(r)
                }

                var y = 44f

                // ===== 1. HERO BANNER =====
                drawPanel(margin, y, cardW, heroH, 32f)
                val tagText = "GALLOG · ${report.periodTag}"
                g.font = font(21f, bold = true)
                val tagW = g.fontMetrics.stringWidth(tagText) + 34f
                g.color = if (darkStyle) Color(0x60, 0xA5, 0xFA, 44) else Color(0xE8, 0xF0, 0xFE)
                g.fill(RoundRectangle2D.Float(margin + innerPad, y + 30f, tagW, 40f, 20f, 20f))
                g.color = accentBlue
                g.drawString(tagText, margin + innerPad + 17f, y + 57f)

                g.font = font(44f, bold = true)
                g.color = textPrimary
                val heroTitle = "${report.nickname} 的 ${report.periodTitle}"
                g.drawString(ellipsize(heroTitle, g.fontMetrics, innerW), margin + innerPad, y + 132f)

                // Player Persona Highlight Strip
                val pLeft = margin + innerPad
                val pTop = y + 162f
                val pH = heroH - 190f
                g.color = cardAltColor
                g.fill(RoundRectangle2D.Float(pLeft, pTop, innerW, pH, 20f, 20f))
                g.color = accentGold
                g.fill(RoundRectangle2D.Float(pLeft, pTop, 8f, pH, 4f, 4f))

                g.font = font(26f, bold = true)
                g.color = accentGold
                g.drawString("✦ 年度玩家人格：${report.playerPersonaTitle}", pLeft + 28f, pTop + 48f)
                g.font = font(22f, bold = false)
                g.color = textSecondary
                g.drawString(ellipsize(report.playerPersonaSubtitle, g.fontMetrics, innerW - 44f), pLeft + 28f, pTop + 92f)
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
                    g.color = subPair.second
                    g.fill(Ellipse2D.Float(tx + 27f, ty + 31f, 14f, 14f))
                    g.font = font(21f, bold = false)
                    g.color = textSecondary
                    g.drawString(label, tx + 52f, ty + 46f)

                    g.font = font(42f, bold = true)
                    g.color = textPrimary
                    g.drawString(bigVal, tx + 28f, ty + 102f)

                    g.font = font(19f, bold = false)
                    g.color = subPair.second
                    g.drawString(subPair.first, tx + 28f, ty + tileH - 16f)
                }
                y += kpiSectionH + sectionGap

                // ===== 3. GOTY SPOTLIGHT =====
                if (goty != null) {
                    drawPanel(margin, y, cardW, gotyH, 28f)
                    val gx = margin + innerPad
                    val gy = y + 28f

                    val gotyBadge = if (report.year > 0) "🏆 ${report.year} 年度最佳作品 (GOTY)" else "🏆 生涯最爱作品 (Best Pick)"
                    g.font = font(22f, bold = true)
                    g.color = accentGold
                    g.drawString(gotyBadge, gx, gy + 26f)

                    val coverTop = gy + 48f
                    val cW = 172f
                    val cH = 238f
                    val coverBmp = bitmapMap[goty.coverUrl.trim()]
                    if (coverBmp != null) {
                        drawRoundedCroppedImage(g, coverBmp, gx, coverTop, cW, cH, 18f, alignTop = false)
                    } else {
                        g.color = cardAltColor
                        g.fill(RoundRectangle2D.Float(gx, coverTop, cW, cH, 18f, 18f))
                        g.font = font(42f, bold = true)
                        g.color = accentBlue
                        drawCenteredText(g, goty.title.take(2), gx + cW / 2f, coverTop + cH / 2f)
                    }
                    g.color = borderColor
                    g.stroke = BasicStroke(2f)
                    g.draw(RoundRectangle2D.Float(gx, coverTop, cW, cH, 18f, 18f))

                    val infoX = gx + cW + 28f
                    val infoW = innerW - cW - 28f
                    var iy = coverTop + 34f
                    g.font = font(34f, bold = true)
                    g.color = textPrimary
                    g.drawString(ellipsize(goty.title, g.fontMetrics, infoW), infoX, iy)
                    iy += 38f

                    val creatorMeta = buildList {
                        if (goty.brand.isNotBlank()) add(goty.brand)
                        if (goty.writers.isNotEmpty()) add("剧本: ${goty.writers.take(2).joinToString("/")}")
                        if (goty.artists.isNotEmpty()) add("画师: ${goty.artists.take(2).joinToString("/")}")
                    }.joinToString(" · ")
                    if (creatorMeta.isNotBlank()) {
                        g.font = font(21f, bold = false)
                        g.color = textSecondary
                        g.drawString(ellipsize(creatorMeta, g.fontMetrics, infoW), infoX, iy)
                        iy += 36f
                    }

                    val scoreStr = if (goty.rating > 0f) String.format(Locale.US, "★ %.1f / 10", goty.rating) else goty.status.label
                    g.font = font(23f, bold = true)
                    val sw = g.fontMetrics.stringWidth(scoreStr) + 32f
                    g.color = if (darkStyle) Color(0xFB, 0xBF, 0x24, 42) else Color(0xFE, 0xF7, 0xE0)
                    g.fill(RoundRectangle2D.Float(infoX, iy - 22f, sw, 44f, 12f, 12f))
                    g.color = accentGold
                    g.drawString(scoreStr, infoX + 16f, iy + 8f)

                    val hoursStr = String.format(Locale.US, "%.1f 小时 · %s", goty.playHours, goty.status.label)
                    g.font = font(21f, bold = false)
                    g.color = accentBlue
                    g.drawString(ellipsize(hoursStr, g.fontMetrics, infoW - sw - 16f), infoX + sw + 16f, iy + 8f)
                    iy += 46f

                    if (gotyReviewLines.isNotEmpty()) {
                        g.font = reviewFont
                        g.color = textSecondary
                        var ry = iy + 10f
                        gotyReviewLines.forEach { line ->
                            g.drawString(line, infoX, ry)
                            ry += reviewLineH
                        }
                    } else if (goty.tags.isNotEmpty()) {
                        g.font = font(21f, bold = false)
                        g.color = textSecondary
                        g.drawString(
                            ellipsize(goty.tags.take(5).joinToString("  ") { "#$it" }, g.fontMetrics, infoW),
                            infoX,
                            iy + 12f
                        )
                    }
                    y += gotyH + sectionGap
                }

                // ===== 4. 12-MONTH RHYTHM BAR CHART =====
                drawPanel(margin, y, cardW, monthlyH, 28f)
                val mx = margin + innerPad
                g.font = font(25f, bold = true)
                g.color = textPrimary
                g.drawString("12 个月游玩活跃节律", mx, y + 52f)

                report.peakMonth?.let { (pm, pc) ->
                    val peakLabel = "巅峰月份：$pm ($pc)"
                    g.font = font(20f, bold = true)
                    val pw = g.fontMetrics.stringWidth(peakLabel) + 28f
                    g.color = if (darkStyle) Color(0xFB, 0xBF, 0x24, 42) else Color(0xFE, 0xF7, 0xE0)
                    g.fill(RoundRectangle2D.Float(margin + cardW - innerPad - pw, y + 26f, pw, 34f, 14f, 14f))
                    g.color = accentGold
                    g.drawString(peakLabel, margin + cardW - innerPad - pw + 14f, y + 50f)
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
                    g.color = when {
                        isPeak -> accentGold
                        count > 0 -> accentBlue
                        else -> if (darkStyle) Color(0x25, 0x31, 0x4F) else Color(0xE8, 0xEA, 0xED)
                    }
                    g.fill(RoundRectangle2D.Float(cx - barW / 2f, chartBottom - bh, barW, bh, 8f, 8f))
                    if (count > 0) {
                        g.font = font(18f, bold = true)
                        g.color = if (isPeak) accentGold else textSecondary
                        val txt = count.toString()
                        g.drawString(txt, cx - g.fontMetrics.stringWidth(txt) / 2f, chartBottom - bh - 10f)
                    }
                    g.font = font(18f, bold = false)
                    g.color = if (isPeak) textPrimary else textSecondary
                    val mNum = mLabel.removeSuffix("月")
                    g.drawString(mNum, cx - g.fontMetrics.stringWidth(mNum) / 2f, chartBottom + 28f)
                }
                y += monthlyH + sectionGap

                // ===== 5. CREATOR & TASTE DNA (2x2) =====
                drawPanel(margin, y, cardW, dnaH, 28f)
                g.font = font(25f, bold = true)
                g.color = textPrimary
                g.drawString("年度创作者偏好与题材 DNA", margin + innerPad, y + 50f)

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
                    g.color = cardAltColor
                    g.fill(RoundRectangle2D.Float(dx, dy, dnaCellW, dnaCellH, 18f, 18f))
                    g.color = subPair.second
                    g.fill(RoundRectangle2D.Float(dx, dy + 16f, 6f, dnaCellH - 32f, 3f, 3f))

                    g.font = font(18f, bold = false)
                    g.color = subPair.second
                    g.drawString(label, dx + 22f, dy + 30f)

                    g.font = font(25f, bold = true)
                    g.color = textPrimary
                    g.drawString(ellipsize(mainVal, g.fontMetrics, dnaCellW - 36f), dx + 22f, dy + 64f)

                    g.font = font(17f, bold = false)
                    g.color = textSecondary
                    g.drawString(ellipsize(subPair.first, g.fontMetrics, dnaCellW - 36f), dx + 22f, dy + 88f)
                }
                y += dnaH + sectionGap

                // ===== 6. TOP COVERS MEMORY STRIP =====
                if (coverWallH > 0f) {
                    drawPanel(margin, y, cardW, coverWallH, 28f)
                    g.font = font(25f, bold = true)
                    g.color = textPrimary
                    g.drawString("年度高光封面墙", margin + innerPad, y + 50f)

                    val slotGap = 16f
                    val count = coverWallGames.size
                    val slotW = ((innerW - slotGap * (count - 1)) / count).coerceAtMost(182f)
                    val slotH = 226f
                    val totalStripW = slotW * count + slotGap * (count - 1)
                    val startX = margin + innerPad + (innerW - totalStripW) / 2f
                    val stripTop = y + 74f

                    coverWallGames.forEachIndexed { idx, gm ->
                        val cx = startX + idx * (slotW + slotGap)
                        val bmp = bitmapMap[gm.coverUrl.trim()]
                        if (bmp != null) {
                            drawRoundedCroppedImage(g, bmp, cx, stripTop, slotW, slotH, 14f, alignTop = false)
                        } else {
                            g.color = cardAltColor
                            g.fill(RoundRectangle2D.Float(cx, stripTop, slotW, slotH, 14f, 14f))
                            g.font = font(28f, bold = true)
                            g.color = accentBlue
                            drawCenteredText(g, gm.title.take(2), cx + slotW / 2f, stripTop + slotH / 2f)
                        }
                        g.color = borderColor
                        g.stroke = BasicStroke(1.8f)
                        g.draw(RoundRectangle2D.Float(cx, stripTop, slotW, slotH, 14f, 14f))

                        if (gm.rating > 0f) {
                            val rBadge = String.format(Locale.US, "★%.1f", gm.rating)
                            g.font = font(17f, bold = true)
                            val rw = g.fontMetrics.stringWidth(rBadge) + 16f
                            g.color = Color(0x0F, 0x15, 0x26, 195)
                            g.fill(RoundRectangle2D.Float(cx + slotW - rw - 6f, stripTop + 6f, rw, 28f, 8f, 8f))
                            g.color = Color(0xFB, 0xBF, 0x24)
                            g.drawString(rBadge, cx + slotW - rw + 2f, stripTop + 26f)
                        }

                        g.font = font(18f, bold = false)
                        g.color = textPrimary
                        val lbl = ellipsize(gm.title, g.fontMetrics, slotW)
                        g.drawString(lbl, cx + (slotW - g.fontMetrics.stringWidth(lbl)) / 2f, stripTop + slotH + 28f)
                    }
                    y += coverWallH + sectionGap
                }

                // ===== 7. FAVORITE CHARACTERS WALL =====
                if (favWallH > 0f) {
                    drawPanel(margin, y, cardW, favWallH, 28f)
                    g.font = font(25f, bold = true)
                    g.color = textPrimary
                    g.drawString("💖 年度心动本命角色", margin + innerPad, y + 50f)

                    val slotW = innerW / favChars.size
                    val avSize = 108f
                    val avTop = y + 76f
                    favChars.forEachIndexed { idx, (gameTitle, ch) ->
                        val centerX = margin + innerPad + slotW * idx + slotW / 2f
                        val avLeft = centerX - avSize / 2f
                        val avBmp = bitmapMap[ch.avatarUrl.trim()]
                        if (avBmp != null) {
                            drawRoundedCroppedImage(g, avBmp, avLeft, avTop, avSize, avSize, avSize, alignTop = true)
                        } else {
                            g.color = if (darkStyle) Color(0xF4, 0x72, 0xB6, 48) else Color(0xFC, 0xE4, 0xEC)
                            g.fill(Ellipse2D.Float(avLeft, avTop, avSize, avSize))
                            g.font = font(32f, bold = true)
                            g.color = accentRose
                            drawCenteredText(g, ch.name.take(1), centerX, avTop + avSize / 2f)
                        }
                        g.color = accentRose
                        g.stroke = BasicStroke(3f)
                        g.draw(Ellipse2D.Float(avLeft, avTop, avSize, avSize))

                        g.font = font(21f, bold = true)
                        g.color = textPrimary
                        val cName = ellipsize(ch.name, g.fontMetrics, slotW - 18f)
                        g.drawString(cName, centerX - g.fontMetrics.stringWidth(cName) / 2f, avTop + avSize + 30f)

                        g.font = font(17f, bold = false)
                        g.color = textSecondary
                        val gTitle = ellipsize(gameTitle, g.fontMetrics, slotW - 18f)
                        g.drawString(gTitle, centerX - g.fontMetrics.stringWidth(gTitle) / 2f, avTop + avSize + 56f)
                    }
                }

                // ===== FOOTER =====
                val footerY = totalHeight - 40f
                val dotGap = 18f
                val dotsStartX = width / 2f - (googleColors.size - 1) * dotGap / 2f
                googleColors.forEachIndexed { idx, c ->
                    g.color = c
                    val cx = dotsStartX + idx * dotGap
                    g.fill(Ellipse2D.Float(cx - 5f, footerY - 35f, 10f, 10f))
                }
                g.font = font(21f, bold = false)
                g.color = textSecondary
                val footerText = "GalLog v${com.gallog.app.data.GALLOG_VERSION} · 铭记每一段心动的物语 · $dateStr"
                g.drawString(footerText, (width - g.fontMetrics.stringWidth(footerText)) / 2f, footerY + 8f)

                val yearSuffix = if (report.year > 0) report.year.toString() else "AllTime"
                withContext(Dispatchers.IO) {
                    writePng(outputDir, image, "GalLog_Wrapped_${yearSuffix}_$fileStamp.png")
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
