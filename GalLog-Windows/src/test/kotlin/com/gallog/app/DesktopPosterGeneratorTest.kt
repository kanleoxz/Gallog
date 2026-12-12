package com.gallog.app

import com.gallog.app.data.CharacterRoute
import com.gallog.app.data.DimensionRatings
import com.gallog.app.data.GameDomainLogic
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

    @Test
    fun generateAnnualWrappedPoster_darkAndLightThemes_producesValid1080pPngs() = runTest {
        val outDir = tempFolder.newFolder("annual_posters")
        val g1 = sampleGame().copy(
            writers = listOf("木绪那智", "渡边僚一"),
            artists = listOf("铃森"),
            startDate = "2026-01-12",
            finishDate = "2026-03-18"
        )
        val g2 = GameEntry(
            id = "g-poster-2",
            title = "CLANNAD",
            brand = "Key",
            writers = listOf("麻枝准"),
            artists = listOf("樋上いたる"),
            tags = listOf("催泪", "亲情"),
            status = GameStatus.CLEARED,
            rating = 9.8f,
            playHours = 64f,
            startDate = "2026-04-01",
            finishDate = "2026-05-20",
            characters = listOf(
                CharacterRoute(name = "古河渚", status = RouteStatus.CLEARED, isFavorite = true, clearedDate = "2026-05-20")
            )
        )
        val report = GameDomainLogic.buildAnnualReport(
            games = listOf(g1, g2),
            year = 2026,
            nickname = "年度旅人"
        )

        val darkFile = ShareCardGenerator.generateAnnualWrappedPoster(
            report = report,
            darkStyle = true,
            outputDir = outDir
        ).getOrThrow()
        assertTrue(darkFile.exists() && darkFile.length() > 10_000L)
        val darkImg = ImageIO.read(darkFile)
        assertEquals(1080, darkImg.width)
        assertTrue(darkImg.height >= 1200)

        val lightFile = ShareCardGenerator.generateAnnualWrappedPoster(
            report = report,
            darkStyle = false,
            outputDir = outDir
        ).getOrThrow()
        assertTrue(lightFile.exists() && lightFile.length() > 10_000L)
        val lightImg = ImageIO.read(lightFile)
        assertEquals(1080, lightImg.width)
        assertTrue(lightImg.height >= 1200)
    }
}
