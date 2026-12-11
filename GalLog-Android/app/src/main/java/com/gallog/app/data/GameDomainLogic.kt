package com.gallog.app.data

/**
 * Pure domain state transitions for game & route tracking, extracted for deterministic unit testing.
 */
object GameDomainLogic {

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
        val allCleared = updatedChars.isNotEmpty() && updatedChars.all { it.status == RouteStatus.CLEARED }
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
     * Appends a new character route to a game, downgrading [GameStatus.ALL_CLEAR] to [GameStatus.PLAYING]
     * since the newly added route starts as [RouteStatus.NOT_STARTED].
     */
    fun applyAddCharacter(game: GameEntry, newChar: CharacterRoute): GameEntry {
        val updatedStatus = if (game.status == GameStatus.ALL_CLEAR && newChar.status != RouteStatus.CLEARED) {
            GameStatus.PLAYING
        } else {
            game.status
        }
        return game.copy(
            characters = game.characters + newChar,
            status = updatedStatus
        )
    }

    /**
     * Removes a character route and recalculates [GameStatus.ALL_CLEAR]:
     * - If no characters remain and status was [GameStatus.ALL_CLEAR], downgrades to [GameStatus.PLAYING].
     * - If remaining characters are non-empty and all cleared, upgrades to [GameStatus.ALL_CLEAR].
     */
    fun applyRemoveCharacter(
        game: GameEntry,
        characterId: String,
        today: String
    ): Pair<GameEntry, Boolean> {
        val remaining = game.characters.filterNot { it.id == characterId }
        val allCleared = remaining.isNotEmpty() && remaining.all { it.status == RouteStatus.CLEARED }
        val newStatus = when {
            remaining.isEmpty() && game.status == GameStatus.ALL_CLEAR -> GameStatus.PLAYING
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
}
