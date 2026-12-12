package com.gallog.app

import com.gallog.app.data.CharacterRoute
import com.gallog.app.data.GameDomainLogic
import com.gallog.app.data.GameEntry
import com.gallog.app.data.GameStatus
import com.gallog.app.data.PlaySession
import com.gallog.app.data.RouteStatus
import com.gallog.app.ui.viewmodel.GalLogUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class AnnualReportAndCreatorsTest {

    @Test
    fun parseCreatorList_splitsDelimitersStripsNotesAndDeduplicates() {
        val parsed = GameDomainLogic.parseCreatorList(
            "麻枝准（主剧本）, 魁 / 新岛夕、麻枝准; ハサマ(共同剧本)\n  "
        )
        assertEquals(listOf("麻枝准", "魁", "新岛夕", "ハサマ"), parsed)
        assertTrue(GameDomainLogic.parseCreatorList("   ").isEmpty())
    }

    @Test
    fun availableReportYears_andBuildAnnualReport_aggregatesYearlyAndAllTimeMetrics() {
        val games = listOf(
            GameEntry(
                id = "g1",
                title = "CLANNAD",
                brand = "Key",
                writers = listOf("麻枝准", "魁"),
                artists = listOf("樋上いたる"),
                tags = listOf("催泪", "亲情"),
                status = GameStatus.ALL_CLEAR,
                rating = 9.8f,
                playHours = 65f,
                startDate = "2026-01-10",
                finishDate = "2026-03-15",
                review = "CLANNAD 是人生。",
                characters = listOf(
                    CharacterRoute(name = "古河渚", status = RouteStatus.CLEARED, isFavorite = true, clearedDate = "2026-03-10"),
                    CharacterRoute(name = "坂上智代", status = RouteStatus.CLEARED, clearedDate = "2026-03-15")
                )
            ),
            GameEntry(
                id = "g2",
                title = "Summer Pockets",
                brand = "Key",
                writers = listOf("新岛夕", "魁"),
                artists = listOf("Na-Ga"),
                tags = listOf("催泪", "夏日"),
                status = GameStatus.CLEARED,
                rating = 9.2f,
                playHours = 40f,
                startDate = "2026-03-20",
                finishDate = "2026-03-28",
                characters = listOf(
                    CharacterRoute(name = "鸣濑白羽", status = RouteStatus.CLEARED, isFavorite = true, clearedDate = "2026-03-28")
                ),
                playSessions = listOf(
                    PlaySession(
                        id = "s1",
                        startedAt = 1_774_051_200_000L,
                        endedAt = 1_774_058_400_000L,
                        durationSeconds = 7200L,
                        date = "2026-03-21"
                    )
                )
            ),
            GameEntry(
                id = "g3",
                title = "白色相簿2",
                brand = "Leaf",
                writers = listOf("丸户史明"),
                artists = listOf("中村毅"),
                tags = listOf("胃痛", "三角恋"),
                status = GameStatus.ALL_CLEAR,
                rating = 9.6f,
                playHours = 55f,
                startDate = "2025-11-01",
                finishDate = "2025-12-20",
                characters = listOf(
                    CharacterRoute(name = "冬马和纱", status = RouteStatus.CLEARED, isFavorite = true, clearedDate = "2025-12-20")
                )
            )
        )

        val years = GameDomainLogic.availableReportYears(games, currentYear = 2026)
        assertEquals(listOf(2026, 2025), years)

        // Yearly report for 2026
        val report2026 = GameDomainLogic.buildAnnualReport(games, year = 2026, nickname = "键子")
        assertEquals("2026 年度总结", report2026.periodTitle)
        assertEquals("2026 ANNUAL WRAPPED", report2026.periodTag)
        assertEquals("键子", report2026.nickname)
        assertEquals(2, report2026.totalGames)
        assertEquals(2, report2026.clearedGamesCount)
        assertEquals(1, report2026.allClearGamesCount)
        assertEquals(3, report2026.clearedRoutesCount)
        assertEquals(105.0, report2026.totalHours, 0.01)
        assertEquals(9.5, report2026.averageRating, 0.01)
        assertEquals(12, report2026.monthlyActivity.size)
        assertEquals("3月", report2026.peakMonth?.first)
        assertEquals("CLANNAD", report2026.topGameOfTheYear?.title)
        assertEquals("Key" to 2, report2026.topBrand)
        assertEquals("魁" to 2, report2026.topWriter)
        assertEquals(2, report2026.favoriteCharacters.size)
        assertEquals("全线制霸收藏家", report2026.playerPersonaTitle)

        // All-time career report (year = 0)
        val allTime = GameDomainLogic.buildAnnualReport(games, year = 0, nickname = "")
        assertEquals("全生涯推图总览", allTime.periodTitle)
        assertEquals("Galgame 旅人", allTime.nickname)
        assertEquals(3, allTime.totalGames)
        assertEquals(2, allTime.allClearGamesCount)
        assertEquals(4, allTime.clearedRoutesCount)
        assertEquals(160.0, allTime.totalHours, 0.01)
        assertEquals(3, allTime.favoriteCharacters.size)
    }

    @Test
    fun uiState_writerAndArtistFiltersAndSearchAndLazyCache() {
        val g1 = GameEntry(
            id = "1",
            title = "白色相簿2",
            brand = "Leaf",
            writers = listOf("丸户史明"),
            artists = listOf("中村毅")
        )
        val g2 = GameEntry(
            id = "2",
            title = "路人女主的养成方法 联动",
            brand = "Fan",
            writers = listOf("丸户史明"),
            artists = listOf("深崎暮人")
        )
        val g3 = GameEntry(
            id = "3",
            title = "苍之彼方的四重奏",
            brand = "sprite",
            writers = listOf("木绪那智"),
            artists = listOf("铃森")
        )

        val state = GalLogUiState(isLoading = false, games = listOf(g1, g2, g3))

        // Frequency-sorted creator lists & lazy instance caching
        assertEquals("丸户史明" to 2, state.allWriters.first())
        assertEquals(2, state.allWriters.size)
        assertEquals(3, state.allArtists.size)
        assertSame(state.allWriters, state.allWriters)
        assertSame(state.allArtists, state.allArtists)

        // Filter by writer
        val writerFiltered = state.copy(selectedWriterFilter = "丸户史明")
        assertTrue(writerFiltered.hasActiveFilters)
        assertEquals(setOf("1", "2"), writerFiltered.filteredGames.map { it.id }.toSet())

        // Filter by artist
        val artistFiltered = state.copy(selectedArtistFilter = "铃森")
        assertTrue(artistFiltered.hasActiveFilters)
        assertEquals(listOf("3"), artistFiltered.filteredGames.map { it.id })

        // Free-text search matches writer & artist names
        assertEquals(listOf("3"), state.copy(searchQuery = "木绪那智").filteredGames.map { it.id })
        assertEquals(listOf("2"), state.copy(searchQuery = "深崎暮人").filteredGames.map { it.id })
    }
}
