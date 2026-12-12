package com.gallog.app

import com.gallog.app.data.CharacterRoute
import com.gallog.app.data.GameEntry
import com.gallog.app.data.GameStatus
import com.gallog.app.data.RouteStatus
import com.gallog.app.ui.viewmodel.GalLogUiState
import com.gallog.app.ui.viewmodel.SortOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelsAndUiStateTest {

    @Test
    fun gameEntry_routeProgressCalculations() {
        val emptyGame = GameEntry(title = "空作品")
        assertEquals(0, emptyGame.clearedRouteCount)
        assertEquals(0, emptyGame.inProgressRouteCount)
        assertEquals(0f, emptyGame.routeProgressRatio, 0.001f)

        val partialGame = GameEntry(
            title = "测试作品",
            characters = listOf(
                CharacterRoute(name = "A", status = RouteStatus.CLEARED),
                CharacterRoute(name = "B", status = RouteStatus.IN_PROGRESS),
                CharacterRoute(name = "C", status = RouteStatus.NOT_STARTED),
                CharacterRoute(name = "D", status = RouteStatus.CLEARED)
            )
        )
        assertEquals(2, partialGame.clearedRouteCount)
        assertEquals(1, partialGame.inProgressRouteCount)
        assertEquals(0.5f, partialGame.routeProgressRatio, 0.001f)
    }

    @Test
    fun uiState_filteringAcrossStatusTagAndSearchQuery() {
        val g1 = GameEntry(
            id = "1",
            title = "千恋*万花",
            originalTitle = "千恋＊万花",
            brand = "Yuzusoft",
            tags = listOf("纯爱", "和风"),
            status = GameStatus.PLAYING,
            rating = 8.5f,
            playHours = 12f,
            updatedAt = 200L,
            characters = listOf(CharacterRoute(name = "丛雨"))
        )
        val g2 = GameEntry(
            id = "2",
            title = "苍之彼方的四重奏",
            originalTitle = "蒼の彼方のフォーリズム",
            brand = "sprite",
            tags = listOf("纯爱", "热血"),
            status = GameStatus.ALL_CLEAR,
            rating = 9.5f,
            playHours = 42f,
            updatedAt = 100L,
            characters = listOf(CharacterRoute(name = "鸢泽美咲"))
        )
        val g3 = GameEntry(
            id = "3",
            title = "CLANNAD",
            brand = "Key",
            tags = listOf("催泪"),
            status = GameStatus.WISHLIST,
            rating = 9.8f,
            playHours = 0f,
            updatedAt = 300L
        )

        val baseState = GalLogUiState(isLoading = false, games = listOf(g1, g2, g3))
        assertFalse(baseState.hasActiveFilters)
        assertEquals(listOf("1", "3", "2").let { listOf("3", "1", "2") }, baseState.filteredGames.map { it.id })

        // allTags sorted by frequency descending: 纯爱 appears twice
        assertEquals("纯爱", baseState.allTags.first())

        // Filter by status
        val playingState = baseState.copy(selectedStatusFilter = GameStatus.PLAYING)
        assertTrue(playingState.hasActiveFilters)
        assertEquals(listOf("1"), playingState.filteredGames.map { it.id })

        // Filter by tag
        val tearjerkerState = baseState.copy(selectedTagFilter = "催泪")
        assertEquals(listOf("3"), tearjerkerState.filteredGames.map { it.id })

        // Filter by brand / production company
        assertEquals(3, baseState.allBrands.size)
        val spriteState = baseState.copy(selectedBrandFilter = "sprite")
        assertTrue(spriteState.hasActiveFilters)
        assertEquals(listOf("2"), spriteState.filteredGames.map { it.id })

        // Search by character name (case-insensitive)
        val charSearchState = baseState.copy(searchQuery = "美咲")
        assertEquals(listOf("2"), charSearchState.filteredGames.map { it.id })

        // Search by brand case-insensitive
        val brandSearchState = baseState.copy(searchQuery = "yuzusoft")
        assertEquals(listOf("1"), brandSearchState.filteredGames.map { it.id })

        // Sort options
        assertEquals(listOf("3", "2", "1"), baseState.copy(sortOption = SortOption.RATING_DESC).filteredGames.map { it.id })
        assertEquals(listOf("2", "1", "3"), baseState.copy(sortOption = SortOption.HOURS_DESC).filteredGames.map { it.id })
        assertEquals(listOf("3", "1", "2"), baseState.copy(sortOption = SortOption.TITLE_ASC).filteredGames.map { it.id })
    }

    @Test
    fun uiState_cachesDerivedListsPerStateSnapshot() {
        val state = GalLogUiState(
            isLoading = false,
            games = listOf(
                GameEntry(id = "a", title = "作品A", brand = "Key", tags = listOf("催泪")),
                GameEntry(id = "b", title = "作品B", brand = "Yuzusoft", tags = listOf("纯爱"))
            )
        )
        assertSame(state.filteredGames, state.filteredGames)
        assertSame(state.allBrands, state.allBrands)
        assertSame(state.allTags, state.allTags)

        val updated = state.copy(selectedBrandFilter = "Key", allClearCelebrationTick = 1)
        assertNotSame(state.filteredGames, updated.filteredGames)
        assertEquals(listOf("a"), updated.filteredGames.map { it.id })
        assertEquals(1, updated.allClearCelebrationTick)
    }
}
