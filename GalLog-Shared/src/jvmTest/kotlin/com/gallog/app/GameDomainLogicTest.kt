package com.gallog.app

import com.gallog.app.data.CalendarEventType
import com.gallog.app.data.CharacterCategory
import com.gallog.app.data.CharacterRoute
import com.gallog.app.data.GameDomainLogic
import com.gallog.app.data.GameEntry
import com.gallog.app.data.GameStatus
import com.gallog.app.data.RouteStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GameDomainLogicTest {

    @Test
    fun applyRouteStatusUpdate_upgradesToAllClearAndDowngradesWhenUnchecked() {
        val c1 = CharacterRoute(id = "c1", name = "A", status = RouteStatus.CLEARED, clearedDate = "2026-10-01")
        val c2 = CharacterRoute(id = "c2", name = "B", status = RouteStatus.IN_PROGRESS)
        val game = GameEntry(
            id = "g1",
            title = "测试作",
            status = GameStatus.PLAYING,
            characters = listOf(c1, c2)
        )

        // Complete final route -> becomes ALL_CLEAR
        val (clearedGame, justCleared) = GameDomainLogic.applyRouteStatusUpdate(
            game = game,
            characterId = "c2",
            newStatus = RouteStatus.CLEARED,
            today = "2026-12-09"
        )
        assertTrue(justCleared)
        assertEquals(GameStatus.ALL_CLEAR, clearedGame.status)
        assertEquals("2026-12-09", clearedGame.finishDate)
        assertEquals("2026-12-09", clearedGame.characters[1].clearedDate)

        // Uncheck one route -> downgrades from ALL_CLEAR back to PLAYING
        val (reopenedGame, reopenedToast) = GameDomainLogic.applyRouteStatusUpdate(
            game = clearedGame,
            characterId = "c2",
            newStatus = RouteStatus.NOT_STARTED,
            today = "2026-12-10"
        )
        assertFalse(reopenedToast)
        assertEquals(GameStatus.PLAYING, reopenedGame.status)
        assertEquals("", reopenedGame.characters[1].clearedDate)
    }

    @Test
    fun applyRouteStatusUpdate_movesWishlistToPlaying() {
        val c1 = CharacterRoute(id = "c1", name = "A", status = RouteStatus.NOT_STARTED)
        val wishlistGame = GameEntry(
            id = "g1",
            title = "想玩作品",
            status = GameStatus.WISHLIST,
            characters = listOf(c1)
        )

        val (updated, _) = GameDomainLogic.applyRouteStatusUpdate(
            game = wishlistGame,
            characterId = "c1",
            newStatus = RouteStatus.IN_PROGRESS,
            today = "2026-12-09"
        )
        assertEquals(GameStatus.PLAYING, updated.status)
    }

    @Test
    fun applyAddCharacter_downgradesAllClear() {
        val cleared = GameEntry(
            id = "g1",
            title = "制霸作品",
            status = GameStatus.ALL_CLEAR,
            characters = listOf(CharacterRoute(id = "c1", name = "A", status = RouteStatus.CLEARED))
        )
        val updated = GameDomainLogic.applyAddCharacter(cleared, CharacterRoute(id = "c2", name = "DLC角色"))
        assertEquals(2, updated.characters.size)
        assertEquals(GameStatus.PLAYING, updated.status)
    }

    @Test
    fun mergeBackupGames_handlesMergeAndOverwrite() {
        val local = listOf(
            GameEntry(id = "a", title = "Local A"),
            GameEntry(id = "b", title = "Local B")
        )
        val incoming = listOf(
            GameEntry(id = "b", title = "Remote B"),
            GameEntry(id = "c", title = "Remote C")
        )

        val merged = GameDomainLogic.mergeBackupGames(local, incoming, merge = true)
        assertEquals(listOf("c", "a", "b"), merged.map { it.id })
        assertEquals("Local B", merged.first { it.id == "b" }.title)

        val overwritten = GameDomainLogic.mergeBackupGames(local, incoming, merge = false)
        assertEquals(listOf("b", "c"), overwritten.map { it.id })
        assertEquals("Remote B", overwritten.first().title)
    }

    @Test
    fun applyRemoveCharacter_recalculatesAllClearOnRemove() {
        val c1 = CharacterRoute(id = "c1", name = "Main", status = RouteStatus.CLEARED, clearedDate = "2026-12-01")
        val c2 = CharacterRoute(id = "c2", name = "Side", status = RouteStatus.NOT_STARTED)
        val game = GameEntry(
            id = "g1",
            title = "测试作",
            status = GameStatus.PLAYING,
            characters = listOf(c1, c2)
        )

        // Removing the non-cleared side character leaves 1/1 cleared -> upgrades to ALL_CLEAR
        val (afterRemoveSide, justAllClear) = GameDomainLogic.applyRemoveCharacter(game, "c2", "2026-12-11")
        assertTrue(justAllClear)
        assertEquals(GameStatus.ALL_CLEAR, afterRemoveSide.status)
        assertEquals("2026-12-11", afterRemoveSide.finishDate)
        assertEquals(1, afterRemoveSide.characters.size)

        // Removing the final character leaves 0 characters -> downgrades from ALL_CLEAR to PLAYING
        val (afterRemoveAll, toastAgain) = GameDomainLogic.applyRemoveCharacter(afterRemoveSide, "c1", "2026-12-11")
        assertFalse(toastAgain)
        assertEquals(GameStatus.PLAYING, afterRemoveAll.status)
        assertTrue(afterRemoveAll.characters.isEmpty())
    }

    @Test
    fun applyBatchStatusUpdateAndDelete_updatesSelectedGamesAndStampsFinishDate() {
        val g1 = GameEntry(id = "g1", title = "作品1", status = GameStatus.WISHLIST, finishDate = "", updatedAt = 10L)
        val g2 = GameEntry(id = "g2", title = "作品2", status = GameStatus.PLAYING, finishDate = "2026-01-01", updatedAt = 20L)
        val g3 = GameEntry(id = "g3", title = "作品3", status = GameStatus.ON_HOLD, finishDate = "", updatedAt = 30L)

        val updated = GameDomainLogic.applyBatchStatusUpdate(
            games = listOf(g1, g2, g3),
            targetIds = setOf("g1", "g2"),
            newStatus = GameStatus.CLEARED,
            today = "2026-12-11",
            timestampMs = 999L
        )
        assertEquals(GameStatus.CLEARED, updated[0].status)
        assertEquals("2026-12-11", updated[0].finishDate)
        assertEquals(999L, updated[0].updatedAt)
        // Existing finishDate on g2 is preserved
        assertEquals(GameStatus.CLEARED, updated[1].status)
        assertEquals("2026-01-01", updated[1].finishDate)
        // Unselected g3 remains untouched
        assertEquals(GameStatus.ON_HOLD, updated[2].status)
        assertEquals(30L, updated[2].updatedAt)

        val afterDelete = GameDomainLogic.applyBatchDelete(updated, setOf("g1", "g3"))
        assertEquals(listOf("g2"), afterDelete.map { it.id })
    }

    @Test
    fun extractPlayedCharactersAndSelectRecommendationGames_ordersCorrectly() {
        val cNotStarted = CharacterRoute(id = "c1", name = "未推", status = RouteStatus.NOT_STARTED, isFavorite = true)
        val cInProgress = CharacterRoute(id = "c2", name = "推进中", status = RouteStatus.IN_PROGRESS, isFavorite = false)
        val cCleared = CharacterRoute(id = "c3", name = "普通已通", status = RouteStatus.CLEARED, isFavorite = false)
        val cFavCleared = CharacterRoute(id = "c4", name = "本命已通", status = RouteStatus.CLEARED, isFavorite = true)
        val cFavInProg = CharacterRoute(id = "c5", name = "本命推进中", status = RouteStatus.IN_PROGRESS, isFavorite = true)

        val gameA = GameEntry(
            id = "a",
            title = "高分作品",
            rating = 9.6f,
            playHours = 30f,
            characters = listOf(cNotStarted, cInProgress, cCleared, cFavCleared, cFavInProg)
        )
        val gameB = GameEntry(id = "b", title = "中分长时长", rating = 8.5f, playHours = 45f)
        val gameC = GameEntry(id = "c", title = "同分短时长", rating = 8.5f, playHours = 12f)
        val gameD = GameEntry(id = "d", title = "未勾选", rating = 10.0f, playHours = 99f)

        val played = GameDomainLogic.extractPlayedCharacters(gameA)
        assertEquals(listOf("c4", "c5", "c3", "c2"), played.map { it.id })

        val chosen = GameDomainLogic.selectGamesForRecommendation(
            allGames = listOf(gameC, gameB, gameD, gameA),
            selectedIds = setOf("a", "b", "c"),
            maxCount = 2
        )
        assertEquals(listOf("a", "b"), chosen.map { it.id })
    }

    @Test
    fun sortCharactersByCategoryAndAllClear_tracksOnlyPlayableRoutes() {
        val side = CharacterRoute(id = "s1", name = "配角", role = "配角", category = CharacterCategory.NON_ROUTE)
        val protag = CharacterRoute(id = "p1", name = "主人公", role = "主人公", category = CharacterCategory.PROTAGONIST)
        val heroine1 = CharacterRoute(id = "r1", name = "女主1", role = "女主角", category = CharacterCategory.ROUTE, status = RouteStatus.CLEARED)
        val heroine2 = CharacterRoute(id = "r2", name = "女主2", role = "女主角", category = CharacterCategory.ROUTE, status = RouteStatus.IN_PROGRESS)

        val sorted = GameDomainLogic.sortCharactersByCategory(listOf(side, protag, heroine1, heroine2))
        assertEquals(listOf("r1", "r2", "p1", "s1"), sorted.map { it.id })

        val game = GameEntry(id = "g", title = "测试", status = GameStatus.PLAYING, characters = sorted)
        val (afterClear, justAllClear) = GameDomainLogic.applyRouteStatusUpdate(game, "r2", RouteStatus.CLEARED, "2026-12-11")
        // Clearing both ROUTE heroines achieves ALL_CLEAR even though protagonist & side are NOT_STARTED
        assertTrue(justAllClear)
        assertEquals(GameStatus.ALL_CLEAR, afterClear.status)
        assertEquals(2, afterClear.clearedRouteCount)
        assertEquals(2, afterClear.routeCharacters.size)

        // Adding another non-route character keeps ALL_CLEAR intact
        val afterAddSide = GameDomainLogic.applyAddCharacter(
            afterClear,
            CharacterRoute(id = "s2", name = "新配角", category = CharacterCategory.NON_ROUTE)
        )
        assertEquals(GameStatus.ALL_CLEAR, afterAddSide.status)
        assertEquals(listOf("r1", "r2", "p1", "s1", "s2"), afterAddSide.characters.map { it.id })

        // Promoting side character s1 to ROUTE moves it ahead of protagonist and downgrades ALL_CLEAR
        val (afterPromote, _) = GameDomainLogic.applyUpdateCharacterCategory(
            afterAddSide,
            "s1",
            CharacterCategory.ROUTE,
            "2026-12-11"
        )
        assertEquals(GameStatus.PLAYING, afterPromote.status)
        assertEquals(listOf("r1", "r2", "s1", "p1", "s2"), afterPromote.characters.map { it.id })
    }

    @Test
    fun buildCalendarEventsAndGroupGamesByBrand_ordersChronologicallyAndByStudioCount() {
        val g1 = GameEntry(
            id = "g1",
            title = "作品A",
            brand = "Key",
            status = GameStatus.ALL_CLEAR,
            startDate = "2026-10-01",
            finishDate = "2026-10-20",
            characters = listOf(
                CharacterRoute(id = "c1", name = "女主1", status = RouteStatus.CLEARED, clearedDate = "2026-10-20"),
                CharacterRoute(id = "c2", name = "未通", status = RouteStatus.NOT_STARTED, clearedDate = "")
            )
        )
        val g2 = GameEntry(
            id = "g2",
            title = "作品B",
            brand = "Key",
            status = GameStatus.PLAYING,
            startDate = "2026-11-05",
            finishDate = "invalid-date"
        )
        val g3 = GameEntry(id = "g3", title = "独立作品", brand = "")
        val g4 = GameEntry(id = "g4", title = "作品C", brand = "sprite")

        val events = GameDomainLogic.buildCalendarEvents(listOf(g1, g2, g3))
        assertEquals(4, events.size)
        // Sorted newest date first; on 2026-10-20 GAME_CLEARED comes before ROUTE_CLEARED
        assertEquals("2026-11-05", events[0].date)
        assertEquals(CalendarEventType.GAME_STARTED, events[0].type)
        assertEquals("2026-10-20", events[1].date)
        assertEquals(CalendarEventType.GAME_CLEARED, events[1].type)
        assertEquals("2026-10-20", events[2].date)
        assertEquals(CalendarEventType.ROUTE_CLEARED, events[2].type)
        assertEquals("女主1", events[2].detail)
        assertEquals("2026-10-01", events[3].date)

        val groups = GameDomainLogic.groupGamesByBrand(listOf(g3, g4, g1, g2))
        assertEquals(listOf("Key", "sprite", GameDomainLogic.UNASSIGNED_BRAND_LABEL), groups.map { it.first })
        assertEquals(2, groups.first().second.size)
    }
}
