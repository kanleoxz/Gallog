package com.gallog.app

import com.gallog.app.data.CharacterRoute
import com.gallog.app.data.DimensionRatings
import com.gallog.app.data.GameEntry
import com.gallog.app.data.GameStatus
import com.gallog.app.data.RecommendationPosterOptions
import com.gallog.app.data.RouteStatus
import com.gallog.app.ui.components.ShareCardGenerator
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import javax.imageio.ImageIO

class DesktopPosterGeneratorTest {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    private fun sampleGame(): GameEntry = GameEntry(
        id = "g-poster",
        title = "苍之彼方的四重奏",
        brand = "sprite",
        releaseDate = "2014-11-28",
        tags = listOf("热血", "青春", "纯爱"),
        status = GameStatus.ALL_CLEAR,
        rating = 9.5f,
        dimensions = DimensionRatings(9.5f, 9.5f, 9.8f, 9.6f),
        playHours = 42.5f,
        review = "四条线各有闪光点，美咲线的心理描写与真白线的温柔治愈都让人印象深刻，FC 比赛演出堪称一绝！",
        characters = listOf(
            CharacterRoute(name = "鸢泽美咲", cv = "绀野由梨", status = RouteStatus.CLEARED, isFavorite = true),
            CharacterRoute(name = "有坂真白", cv = "濑良美都", status = RouteStatus.CLEARED, isFavorite = true),
            CharacterRoute(name = "仓科明日香", cv = "泽田夏", status = RouteStatus.IN_PROGRESS)
        )
    )

    @Test
    fun generateAllThreeDesktopPosters_producesValidHighResPngs() = runTest {
        val outDir = tempFolder.newFolder("posters")
        val game = sampleGame()

        val recFile = ShareCardGenerator.generateRecommendationPoster(
            nickname = "测试旅人",
            games = listOf(game),
            options = RecommendationPosterOptions(
                posterTitle = "2026 必推神作",
                includeReview = true,
                includePlayedCharacters = true,
                includePlayHours = true
            ),
            outputDir = outDir
        ).getOrThrow()
        assertTrue(recFile.exists() && recFile.length() > 5_000L)
        val recImg = ImageIO.read(recFile)
        assertEquals(1080, recImg.width)
        assertTrue(recImg.height >= 720)

        val dashFile = ShareCardGenerator.generateDashboardPoster(
            nickname = "测试旅人",
            games = listOf(game),
            outputDir = outDir
        ).getOrThrow()
        assertTrue(dashFile.exists() && dashFile.length() > 5_000L)
        val dashImg = ImageIO.read(dashFile)
        assertEquals(1080, dashImg.width)
        assertEquals(1520, dashImg.height)

        val singleFile = ShareCardGenerator.generateSingleGamePoster(
            game = game,
            outputDir = outDir
        ).getOrThrow()
        assertTrue(singleFile.exists() && singleFile.length() > 5_000L)
        val singleImg = ImageIO.read(singleFile)
        assertEquals(1080, singleImg.width)
        assertEquals(1520, singleImg.height)
    }
}
