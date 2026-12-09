package com.gallog.app.ui.components

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.content.FileProvider
import com.gallog.app.data.GameEntry
import com.gallog.app.data.GameStatus
import com.gallog.app.data.RouteStatus
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ShareCardGenerator {

    fun shareDashboardPoster(context: Context, nickname: String, games: List<GameEntry>) {
        val width = 1080
        val height = 1520
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // Background gradient
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                intArrayOf(Color.parseColor("#FFF5F8"), Color.parseColor("#F3F0FF"), Color.parseColor("#FFFFFF")),
                null,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        // Top header banner
        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, width.toFloat(), 320f,
                Color.parseColor("#FF6B9D"),
                Color.parseColor("#6C63FF"),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(RectF(48f, 48f, width - 48f, 320f), 40f, 40f, headerPaint)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 54f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FDE8F0")
            textSize = 30f
        }

        canvas.drawText("绯色轨迹 · Galgame 游玩报告", 96f, 150f, titlePaint)
        val dateStr = SimpleDateFormat("yyyy.MM.dd", Locale.getDefault()).format(Date())
        canvas.drawText("玩家：$nickname   |   生成于 $dateStr", 96f, 225f, subPaint)

        // KPI calculations
        val totalGames = games.size
        val clearedGames = games.count { it.status == GameStatus.CLEARED || it.status == GameStatus.ALL_CLEAR }
        val totalRoutesCleared = games.sumOf { it.clearedRouteCount }
        val totalHours = games.sumOf { it.playHours.toDouble() }
        val ratedGames = games.filter { it.rating > 0f }
        val avgRating = if (ratedGames.isEmpty()) 0.0 else ratedGames.map { it.rating.toDouble() }.average()

        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        val kpiValuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FF6B9D")
            textSize = 56f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val kpiLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#64748B")
            textSize = 28f
        }

        val kpis = listOf(
            Pair("收录作品", "$totalGames 部"),
            Pair("通关 / 制霸", "$clearedGames 部"),
            Pair("已通角色线", "$totalRoutesCleared 条"),
            Pair("累计推图时长", String.format(Locale.US, "%.1f h", totalHours))
        )

        kpis.forEachIndexed { idx, (label, value) ->
            val col = idx % 2
            val row = idx / 2
            val left = 48f + col * 504f
            val top = 360f + row * 190f
            canvas.drawRoundRect(RectF(left, top, left + 480f, top + 165f), 28f, 28f, cardPaint)
            canvas.drawText(value, left + 36f, top + 85f, kpiValuePaint)
            canvas.drawText(label, left + 36f, top + 135f, kpiLabelPaint)
        }

        // Top rated works section
        val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1E1B24")
            textSize = 38f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("高分殿堂 TOP 5（均分 ${String.format(Locale.US, "%.1f", avgRating)}）", 60f, 800f, sectionPaint)

        val topGames = games.sortedByDescending { it.rating }.take(5)
        val itemTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1E1B24")
            textSize = 32f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val itemMetaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#6C63FF")
            textSize = 28f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val itemSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#64748B")
            textSize = 25f
        }

        var y = 840f
        topGames.forEachIndexed { idx, game ->
            canvas.drawRoundRect(RectF(48f, y, width - 48f, y + 106f), 22f, 22f, cardPaint)
            val safeTitle = if (game.title.length > 18) game.title.take(18) + "…" else game.title
            canvas.drawText("${idx + 1}. $safeTitle", 84f, y + 48f, itemTitlePaint)
            val info = "${game.status.label} · ${game.clearedRouteCount}/${game.characters.size}线 · ${String.format(Locale.US, "%.1fh", game.playHours)}"
            canvas.drawText(info, 84f, y + 86f, itemSubPaint)
            val scoreStr = if (game.rating > 0f) "★ ${String.format(Locale.US, "%.1f", game.rating)}" else "未评分"
            canvas.drawText(scoreStr, width - 220f, y + 64f, itemMetaPaint)
            y += 124f
        }

        // Footer
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#94A3B8")
            textSize = 24f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("由 绯色轨迹 GalLog 安卓客户端生成", width / 2f, height - 42f, footerPaint)

        saveAndShareBitmap(context, bitmap, "GalLog_Dashboard_$dateStr.png", "我的 Galgame 游玩数据报告")
    }

    fun shareSingleGamePoster(context: Context, game: GameEntry) {
        val width = 1080
        val height = 1380
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, 0f, height.toFloat(),
                Color.parseColor("#1E1B2E"),
                Color.parseColor("#2E2447"),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        val accentCard = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#2A253F")
        }
        canvas.drawRoundRect(RectF(48f, 60f, width - 48f, height - 90f), 40f, 40f, accentCard)

        val tagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FF6B9D")
            textSize = 30f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 52f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#C7C2DC")
            textSize = 28f
        }
        val scorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FFD166")
            textSize = 68f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        canvas.drawText("GALGAME 推图档案 · ${game.status.label}", 96f, 145f, tagPaint)
        val titleText = if (game.title.length > 16) game.title.take(16) + "…" else game.title
        canvas.drawText(titleText, 96f, 225f, titlePaint)
        canvas.drawText(
            listOf(game.brand, game.releaseDate).filter { it.isNotBlank() }.joinToString(" · ")
                .ifBlank { "GalLog 个人记录" },
            96f,
            280f,
            subPaint
        )

        val scoreStr = if (game.rating > 0f) String.format(Locale.US, "★ %.1f / 10", game.rating) else "尚未评分"
        canvas.drawText(scoreStr, 96f, 385f, scorePaint)

        val dims = "剧情 ${String.format(Locale.US, "%.1f", game.dimensions.story)}  ·  " +
            "画风 ${String.format(Locale.US, "%.1f", game.dimensions.art)}  ·  " +
            "音乐 ${String.format(Locale.US, "%.1f", game.dimensions.music)}  ·  " +
            "人设 ${String.format(Locale.US, "%.1f", game.dimensions.character)}"
        canvas.drawText(dims, 96f, 445f, subPaint)

        // Characters progress
        canvas.drawText(
            "角色剧情线进度（${game.clearedRouteCount} / ${game.characters.size} 已通关）",
            96f,
            535f,
            tagPaint
        )

        var y = 585f
        val routeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 30f
        }
        game.characters.take(8).forEach { ch ->
            val icon = when (ch.status) {
                RouteStatus.CLEARED -> "✅"
                RouteStatus.IN_PROGRESS -> "⏳"
                RouteStatus.NOT_STARTED -> "⬜"
            }
            val fav = if (ch.isFavorite) " ❤️" else ""
            val cvText = if (ch.cv.isNotBlank()) " (CV: ${ch.cv})" else ""
            canvas.drawText("$icon ${ch.name}$fav$cvText — ${ch.status.label}", 96f, y, routeTextPaint)
            y += 52f
        }

        // Review box
        val reviewTop = (y + 30f).coerceAtLeast(860f)
        canvas.drawText("个人感想", 96f, reviewTop, tagPaint)
        val reviewBody = game.review.ifBlank { "暂未填写推完感想，继续享受这段美好的物语吧。" }
        var ry = reviewTop + 52f
        reviewBody.chunked(26).take(6).forEach { line ->
            canvas.drawText(line, 96f, ry, subPaint)
            ry += 44f
        }

        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#8B84A8")
            textSize = 24f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("绯色轨迹 GalLog · 记录每一段心动的剧情线", width / 2f, height - 34f, footerPaint)

        val safeName = game.title.replace(Regex("[^a-zA-Z0-9\\u4e00-\\u9fa5]"), "_").take(20)
        saveAndShareBitmap(context, bitmap, "GalLog_$safeName.png", "分享《${game.title}》的推图档案")
    }

    fun shareTextFile(context: Context, fileName: String, content: String, mimeType: String, chooserTitle: String) {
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

    private fun saveAndShareBitmap(context: Context, bitmap: Bitmap, fileName: String, chooserTitle: String) {
        val dir = File(context.cacheDir, "posters").apply { mkdirs() }
        val file = File(dir, fileName)
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 95, out)
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, chooserTitle))
    }
}
