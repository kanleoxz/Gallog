package com.gallog.app.data

/**
 * Options controlling what optional metadata is rendered on a recommendation poster.
 * Personal rating is always included by default.
 */
data class RecommendationPosterOptions(
    val posterTitle: String = "",
    val includeReview: Boolean = true,
    val includePlayedCharacters: Boolean = true,
    val includePlayHours: Boolean = true
)

/**
 * Pure domain state transitions for game & route tracking, extracted for deterministic unit testing.
 */
object GameDomainLogic {

    /**
     * Sorts characters in canonical display order:
     * 1. Playable route heroines ([CharacterCategory.ROUTE])
     * 2. Protagonist / Player ([CharacterCategory.PROTAGONIST])
     * 3. Non-route supporting / cameo characters ([CharacterCategory.NON_ROUTE])
     * Preserves relative order within each group.
     */
    fun sortCharactersByCategory(characters: List<CharacterRoute>): List<CharacterRoute> {
        return characters
            .withIndex()
            .sortedWith(
                compareBy<IndexedValue<CharacterRoute>> { it.value.effectiveCategory.sortOrder }
                    .thenBy { it.index }
            )
            .map { it.value }
    }

    /**
     * Updates a character's route status and derives the updated game status and finish date.
     * Returns the updated [GameEntry] along with whether this update newly achieved [GameStatus.ALL_CLEAR].
     */
    fun applyRouteStatusUpdate(
        game: GameEntry,
        characterId: String,
        newStatus: RouteStatus,
        today: String
    ): Pair<GameEntry, Boolean> {
        val updatedChars = game.characters.map { ch ->
            if (ch.id == characterId) {
                ch.copy(
                    status = newStatus,
                    clearedDate = if (newStatus == RouteStatus.CLEARED) ch.clearedDate.ifBlank { today } else ""
                )
            } else {
                ch
            }
        }
        val tracked = updatedChars.filter { it.hasPersonalRoute }.ifEmpty { updatedChars }
        val allCleared = tracked.isNotEmpty() && tracked.all { it.status == RouteStatus.CLEARED }
        val newGameStatus = when {
            allCleared -> GameStatus.ALL_CLEAR
            game.status == GameStatus.ALL_CLEAR -> GameStatus.PLAYING
            (newStatus == RouteStatus.IN_PROGRESS || newStatus == RouteStatus.CLEARED) &&
                (game.status == GameStatus.WISHLIST || game.status == GameStatus.ON_HOLD) -> GameStatus.PLAYING
            else -> game.status
        }
        val newFinishDate = if (allCleared && game.finishDate.isBlank()) today else game.finishDate
        val justAchievedAllClear = allCleared && game.status != GameStatus.ALL_CLEAR

        val updatedGame = game.copy(
            characters = updatedChars,
            status = newGameStatus,
            finishDate = newFinishDate
        )
        return updatedGame to justAchievedAllClear
    }

    /**
     * Appends a new character route to a game (keeping canonical category order), downgrading
     * [GameStatus.ALL_CLEAR] to [GameStatus.PLAYING] only if the newly added character has a personal route
     * that is not yet cleared.
     */
    fun applyAddCharacter(game: GameEntry, newChar: CharacterRoute): GameEntry {
        val updatedStatus = if (
            game.status == GameStatus.ALL_CLEAR &&
            newChar.hasPersonalRoute &&
            newChar.status != RouteStatus.CLEARED
        ) {
            GameStatus.PLAYING
        } else {
            game.status
        }
        return game.copy(
            characters = sortCharactersByCategory(game.characters + newChar),
            status = updatedStatus
        )
    }

    /**
     * Removes a character route and recalculates [GameStatus.ALL_CLEAR] against remaining playable routes:
     * - If no tracked routes remain and status was [GameStatus.ALL_CLEAR], downgrades to [GameStatus.PLAYING].
     * - If remaining tracked routes are non-empty and all cleared, upgrades to [GameStatus.ALL_CLEAR].
     */
    fun applyRemoveCharacter(
        game: GameEntry,
        characterId: String,
        today: String
    ): Pair<GameEntry, Boolean> {
        val remaining = game.characters.filterNot { it.id == characterId }
        val tracked = remaining.filter { it.hasPersonalRoute }.ifEmpty { remaining }
        val allCleared = tracked.isNotEmpty() && tracked.all { it.status == RouteStatus.CLEARED }
        val newStatus = when {
            tracked.isEmpty() && game.status == GameStatus.ALL_CLEAR -> GameStatus.PLAYING
            allCleared -> GameStatus.ALL_CLEAR
            else -> game.status
        }
        val newFinishDate = if (allCleared && game.finishDate.isBlank()) today else game.finishDate
        val justAchievedAllClear = allCleared && game.status != GameStatus.ALL_CLEAR
        return game.copy(
            characters = remaining,
            status = newStatus,
            finishDate = newFinishDate
        ) to justAchievedAllClear
    }

    /**
     * Updates a character's category (Route / Protagonist / Non-Route), re-sorts the cast,
     * and recalculates [GameStatus.ALL_CLEAR].
     */
    fun applyUpdateCharacterCategory(
        game: GameEntry,
        characterId: String,
        newCategory: CharacterCategory,
        today: String
    ): Pair<GameEntry, Boolean> {
        val updated = game.characters.map { ch ->
            if (ch.id == characterId) {
                val updatedRole = when (newCategory) {
                    CharacterCategory.ROUTE -> if (ch.effectiveCategory != CharacterCategory.ROUTE) "可推角色" else ch.role
                    CharacterCategory.PROTAGONIST -> "主人公（玩家）"
                    CharacterCategory.NON_ROUTE -> if (ch.effectiveCategory != CharacterCategory.NON_ROUTE) "无个人线" else ch.role
                }
                ch.copy(category = newCategory, role = updatedRole)
            } else {
                ch
            }
        }
        val sorted = sortCharactersByCategory(updated)
        val tracked = sorted.filter { it.hasPersonalRoute }.ifEmpty { sorted }
        val allCleared = tracked.isNotEmpty() && tracked.all { it.status == RouteStatus.CLEARED }
        val newStatus = when {
            allCleared -> GameStatus.ALL_CLEAR
            game.status == GameStatus.ALL_CLEAR && !allCleared -> GameStatus.PLAYING
            else -> game.status
        }
        val newFinishDate = if (allCleared && game.finishDate.isBlank()) today else game.finishDate
        val justAllClear = allCleared && game.status != GameStatus.ALL_CLEAR
        return game.copy(
            characters = sorted,
            status = newStatus,
            finishDate = newFinishDate
        ) to justAllClear
    }

    /**
     * Applies a game-level status change, automatically stamping [GameEntry.finishDate]
     * when transitioning to [GameStatus.CLEARED] or [GameStatus.ALL_CLEAR] if not yet set.
     */
    fun applyGameStatusUpdate(
        game: GameEntry,
        newStatus: GameStatus,
        today: String
    ): GameEntry {
        val shouldStampFinish = (newStatus == GameStatus.CLEARED || newStatus == GameStatus.ALL_CLEAR) &&
            game.finishDate.isBlank()
        return game.copy(
            status = newStatus,
            finishDate = if (shouldStampFinish) today else game.finishDate
        )
    }

    /**
     * Batch-updates the status of all games whose IDs are in [targetIds].
     */
    fun applyBatchStatusUpdate(
        games: List<GameEntry>,
        targetIds: Set<String>,
        newStatus: GameStatus,
        today: String,
        timestampMs: Long
    ): List<GameEntry> {
        if (targetIds.isEmpty()) return games
        return games.map { g ->
            if (g.id in targetIds) {
                applyGameStatusUpdate(g, newStatus, today).copy(updatedAt = timestampMs)
            } else {
                g
            }
        }
    }

    /**
     * Batch-deletes all games whose IDs are in [targetIds].
     */
    fun applyBatchDelete(
        games: List<GameEntry>,
        targetIds: Set<String>
    ): List<GameEntry> {
        if (targetIds.isEmpty()) return games
        return games.filterNot { it.id in targetIds }
    }

    /**
     * Merges or overwrites games during backup import.
     * In merge mode, entries whose ID already exists locally are skipped and new entries are prepended.
     */
    fun mergeBackupGames(
        existing: List<GameEntry>,
        incoming: List<GameEntry>,
        merge: Boolean
    ): List<GameEntry> {
        if (!merge) return incoming
        val existingIds = existing.map { it.id }.toSet()
        val novel = incoming.filterNot { it.id in existingIds }
        return novel + existing
    }

    /**
     * Returns characters the player has actually played (cleared or currently in progress),
     * ordered with favorite characters first, then cleared before in-progress.
     */
    fun extractPlayedCharacters(game: GameEntry): List<CharacterRoute> {
        return game.characters
            .filter { it.status == RouteStatus.CLEARED || it.status == RouteStatus.IN_PROGRESS }
            .sortedWith(
                compareByDescending<CharacterRoute> { it.isFavorite }
                    .thenBy { if (it.status == RouteStatus.CLEARED) 0 else 1 }
            )
    }

    /**
     * Selects and orders recommended games by user rating (descending) then play hours (descending),
     * capping at [maxCount] to keep generated posters sharp and memory-safe.
     */
    fun selectGamesForRecommendation(
        allGames: List<GameEntry>,
        selectedIds: Set<String>,
        maxCount: Int = 12
    ): List<GameEntry> {
        if (selectedIds.isEmpty()) return emptyList()
        return allGames
            .filter { it.id in selectedIds }
            .sortedWith(
                compareByDescending<GameEntry> { it.rating }
                    .thenByDescending { it.playHours }
                    .thenByDescending { it.updatedAt }
            )
            .take(maxCount)
    }
}
