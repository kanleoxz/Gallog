package com.gallog.app.ui.components

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import com.gallog.app.data.GameEntry
import com.gallog.app.data.GameStatus
import com.gallog.app.data.RouteStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ShareCardGenerator {

    private val googleColors = intArrayOf(
        Color.parseColor("#1A73E8"),
        Color.parseColor("#EA4335"),
        Color.parseColor("#F9AB00"),
        Color.parseColor("#1E8E3E")
    )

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

                // Google 4-color top accent bar
                drawGoogleAccentBar(canvas, width.toFloat(), 12f)

                val cardFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
                val cardBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#DADCE0")
                    style = Paint.Style.STROKE
                    strokeWidth = 2f
                }

                // Header Card
                val headerRect = RectF(48f, 48f, width - 48f, 290f)
                canvas.drawRoundRect(headerRect, 32f, 32f, cardFill)
                canvas.drawRoundRect(headerRect, 32f, 32f, cardBorder)

                val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#1A73E8")
                    textSize = 26f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#202124")
                    textSize = 48f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#5F6368")
                    textSize = 28f
                }

                canvas.drawText("GALLOG · 游玩数据概览", 92f, 114f, brandPaint)
                canvas.drawText("$nickname 的 Galgame 档案", 92f, 182f, titlePaint)
                canvas.drawText("生成日期：$dateStr", 92f, 240f, subPaint)

                // KPI Calculations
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

                // Top Rated Section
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

                val topGames = games.sortedByDescending { it.rating }.take(5)
                val itemTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#202124")
                    textSize = 31f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                val itemMetaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#1A73E8")
                    textSize = 28f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                val itemSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#5F6368")
                    textSize = 24f
                }

                var y = 804f
                topGames.forEachIndexed { idx, game ->
                    val rowRect = RectF(48f, y, width - 48f, y + 112f)
                    canvas.drawRoundRect(rowRect, 24f, 24f, cardFill)
                    canvas.drawRoundRect(rowRect, 24f, 24f, cardBorder)
                    val safeTitle = if (game.title.length > 18) game.title.take(18) + "…" else game.title
                    canvas.drawText("${idx + 1}. $safeTitle", 84f, y + 48f, itemTitlePaint)
                    val info = "${game.status.label} · ${game.clearedRouteCount}/${game.characters.size}线 · ${String.format(Locale.US, "%.1fh", game.playHours)}"
                    canvas.drawText(info, 84f, y + 88f, itemSubPaint)
                    val scoreStr = if (game.rating > 0f) "★ ${String.format(Locale.US, "%.1f", game.rating)}" else "未评分"
                    canvas.drawText(scoreStr, width - 210f, y + 66f, itemMetaPaint)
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
            val height = 1420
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
                val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#202124")
                    textSize = 48f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#5F6368")
                    textSize = 28f
                }
                val scorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#1A73E8")
                    textSize = 60f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }

                canvas.drawText("GALLOG 推图档案 · ${game.status.label}", 96f, 128f, tagPaint)
                val titleText = if (game.title.length > 17) game.title.take(17) + "…" else game.title
                canvas.drawText(titleText, 96f, 204f, titlePaint)
                canvas.drawText(
                    listOf(game.brand, game.releaseDate).filter { it.isNotBlank() }.joinToString(" · ")
                        .ifBlank { "GalLog 个人记录" },
                    96f,
                    256f,
                    subPaint
                )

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
                val routeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#202124")
                    textSize = 29f
                }
                val routeStatusPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    textSize = 26f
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
                    canvas.drawText("${ch.name}$fav$cvText", 96f, y, routeTextPaint)
                    routeStatusPaint.color = Color.parseColor(badgeColor)
                    routeStatusPaint.textAlign = Paint.Align.RIGHT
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

                val safeName = game.title.replace(Regex("[^a-zA-Z0-9\\u4e00-\\u9fa5]"), "_").take(20)
                writeBitmapToCache(context, bitmap, "GalLog_$safeName.png")
            } finally {
                bitmap.recycle()
            }
        }
        launchImageShare(context, file, "分享《${game.title}》的推图档案")
    }

    fun shareTextFile(
        context: Context,
        fileName: String,
        content: String,
        mimeType: String,
        chooserTitle: String
    ): Result<Unit> = runCatching {
        val dir = File(context.cacheDir, "backups").apply { mkdirs() }
        val file = File(dir, fileName)
        file.writeText(content, Charsets.UTF_8)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, fileName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, chooserTitle))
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
        context.startActivity(Intent.createChooser(intent, chooserTitle))
    }
}
