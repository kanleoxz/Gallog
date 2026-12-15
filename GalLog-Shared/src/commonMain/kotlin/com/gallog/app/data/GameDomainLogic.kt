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

enum class CalendarEventType(val label: String, val sortOrder: Int) {
    GAME_CLEARED("游戏通关", 0),
    ROUTE_CLEARED("角色线通关", 1),
    GAME_STARTED("开始游玩", 2),
    PLAY_SESSION("游玩记录", 3)
}

data class CalendarEvent(
    val date: String,
    val type: CalendarEventType,
    val gameId: String,
    val gameTitle: String,
    val detail: String = "",
    val brand: String = ""
)

/**
 * Aggregated analytics snapshot powering the 1080p Annual Wrapped Poster (年度总结海报)
 * and interactive year preview dialog across Android & Windows.
 * Set [year] = 0 for an all-time lifetime career wrapped report.
 */
data class AnnualReportData(
    val year: Int,
    val nickname: String,
    val totalGames: Int,
    val clearedGamesCount: Int,
    val allClearGamesCount: Int,
    val clearedRoutesCount: Int,
    val totalHours: Double,
    val averageRating: Double,
    val monthlyActivity: List<Pair<String, Int>>,
    val peakMonth: Pair<String, Int>?,
    val topGameOfTheYear: GameEntry?,
    val topGamesGrid: List<GameEntry>,
    val topBrand: Pair<String, Int>?,
    val topWriter: Pair<String, Int>?,
    val topArtist: Pair<String, Int>?,
    val topTags: List<Pair<String, Int>>,
    val favoriteCharacters: List<Pair<String, CharacterRoute>>,
    val playerPersonaTitle: String,
    val playerPersonaSubtitle: String
) {
    val periodTitle: String
        get() = if (year > 0) "${year} 年度总结" else "全生涯推图总览"

    val periodTag: String
        get() = if (year > 0) "$year ANNUAL WRAPPED" else "ALL-TIME WRAPPED"
}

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
     * Merges asynchronously enriched metadata/artwork ([enriched]) onto the [latest] in-memory
     * game entry without overwriting any concurrent user edits (status, rating, review, playtime,
     * play sessions, launcher bindings, or per-character route progress/favorites/notes).
     */
    fun mergeEnrichmentPreservingUserEdits(
        latest: GameEntry,
        enriched: GameEntry,
        nowMs: Long
    ): GameEntry {
        val latestCharsById = latest.characters.associateBy { it.id }
        val mergedCharacters = enriched.characters.map { ch ->
            val cur = latestCharsById[ch.id]
            if (cur != null) {
                ch.copy(
                    status = cur.status,
                    isFavorite = cur.isFavorite,
                    clearedDate = cur.clearedDate,
                    note = cur.note,
                    avatarUrl = cur.avatarUrl.ifBlank { ch.avatarUrl },
                    category = cur.category ?: ch.category
                )
            } else {
                ch
            }
        }
        val mergedCharIds = mergedCharacters.map { it.id }.toSet()
        val extraLatestChars = latest.characters.filterNot { it.id in mergedCharIds }
        val finalChars = sortCharactersByCategory(mergedCharacters + extraLatestChars)

        return latest.copy(
            title = enriched.title.ifBlank { latest.title },
            originalTitle = enriched.originalTitle.ifBlank { latest.originalTitle },
            coverUrl = latest.coverUrl.ifBlank { enriched.coverUrl },
            screenshots = latest.screenshots.ifEmpty { enriched.screenshots },
            isAdult = latest.isAdult ?: enriched.isAdult,
            brand = latest.brand.ifBlank { enriched.brand },
            writers = latest.writers.ifEmpty { enriched.writers },
            artists = latest.artists.ifEmpty { enriched.artists },
            releaseDate = latest.releaseDate.ifBlank { enriched.releaseDate },
            summary = enriched.summary.ifBlank { latest.summary },
            tags = if (latest.tags.size >= enriched.tags.size) latest.tags else (latest.tags + enriched.tags).distinct().take(8),
            sourceName = enriched.sourceName.ifBlank { latest.sourceName },
            sourceUrl = latest.sourceUrl.ifBlank { enriched.sourceUrl },
            characters = finalChars,
            updatedAt = nowMs
        )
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

    private val isoDateRegex = Regex("^\\d{4}-\\d{2}-\\d{2}$")

    /**
     * Extracts all dated gameplay milestones (game completions, character route completions,
     * and start dates) for the interactive Game Calendar, sorted newest first.
     */
    fun buildCalendarEvents(games: List<GameEntry>): List<CalendarEvent> {
        val events = mutableListOf<CalendarEvent>()
        for (game in games) {
            val cleanFinish = game.finishDate.trim()
            if (isoDateRegex.matches(cleanFinish)) {
                events.add(
                    CalendarEvent(
                        date = cleanFinish,
                        type = CalendarEventType.GAME_CLEARED,
                        gameId = game.id,
                        gameTitle = game.title,
                        detail = if (game.status == GameStatus.ALL_CLEAR) "全线制霸" else "通关达成",
                        brand = game.brand.trim()
                    )
                )
            }
            for (ch in game.characters) {
                val cleanRouteDate = ch.clearedDate.trim()
                if (ch.status == RouteStatus.CLEARED && isoDateRegex.matches(cleanRouteDate)) {
                    events.add(
                        CalendarEvent(
                            date = cleanRouteDate,
                            type = CalendarEventType.ROUTE_CLEARED,
                            gameId = game.id,
                            gameTitle = game.title,
                            detail = ch.name,
                            brand = game.brand.trim()
                        )
                    )
                }
            }
            val cleanStart = game.startDate.trim()
            if (isoDateRegex.matches(cleanStart)) {
                events.add(
                    CalendarEvent(
                        date = cleanStart,
                        type = CalendarEventType.GAME_STARTED,
                        gameId = game.id,
                        gameTitle = game.title,
                        detail = "开始游玩",
                        brand = game.brand.trim()
                    )
                )
            }
            if (game.playSessions.isNotEmpty()) {
                val byDate = game.playSessions
                    .filter { isoDateRegex.matches(it.date.trim()) && it.durationSeconds > 0L }
                    .groupBy { it.date.trim() }
                for ((sessionDate, list) in byDate) {
                    val totalSec = list.sumOf { it.durationSeconds }
                    events.add(
                        CalendarEvent(
                            date = sessionDate,
                            type = CalendarEventType.PLAY_SESSION,
                            gameId = game.id,
                            gameTitle = game.title,
                            detail = formatDurationHuman(totalSec),
                            brand = game.brand.trim()
                        )
                    )
                }
            }
        }
        return events.sortedWith(
            compareByDescending<CalendarEvent> { it.date }
                .thenBy { it.type.sortOrder }
                .thenBy { it.gameTitle }
                .thenBy { it.detail }
        )
    }

    /**
     * Records a completed gameplay tracking session on a [GameEntry], adding rounded hours
     * (minimum +0.1h for any recorded session), appending to [GameEntry.playSessions],
     * stamping [GameEntry.startDate] if blank, and moving WISHLIST/ON_HOLD -> PLAYING.
     */
    fun applyRecordedPlaySession(
        game: GameEntry,
        session: PlaySession,
        nowMs: Long = session.endedAt
    ): GameEntry {
        if (session.durationSeconds <= 0L) return game
        val addedHours = ((session.durationSeconds / 3600.0) * 10.0)
            .let { kotlin.math.round(it) / 10.0 }
            .coerceAtLeast(0.1)
            .toFloat()
        val updatedHours = (((game.playHours + addedHours) * 10f).let { kotlin.math.round(it) } / 10f)
        val updatedStatus = if (game.status == GameStatus.WISHLIST || game.status == GameStatus.ON_HOLD) {
            GameStatus.PLAYING
        } else {
            game.status
        }
        val updatedStart = game.startDate.ifBlank { session.date }
        val updatedSessions = (listOf(session) + game.playSessions.filterNot { it.id == session.id })
            .sortedByDescending { it.startedAt }
            .take(500)
        return game.copy(
            playHours = updatedHours,
            status = updatedStatus,
            startDate = updatedStart,
            lastPlayedAt = maxOf(game.lastPlayedAt, session.endedAt),
            playSessions = updatedSessions,
            updatedAt = nowMs
        )
    }

    fun formatDurationHuman(totalSeconds: Long): String {
        val safe = totalSeconds.coerceAtLeast(0L)
        val hours = safe / 3600
        val minutes = (safe % 3600) / 60
        val seconds = safe % 60
        return when {
            hours > 0 && minutes > 0 -> "${hours}小时${minutes}分"
            hours > 0 -> "${hours}小时"
            minutes > 0 -> "${minutes}分钟"
            else -> "${seconds}秒"
        }
    }

    fun formatTimerClock(totalSeconds: Long): String {
        val safe = totalSeconds.coerceAtLeast(0L)
        val hours = safe / 3600
        val minutes = (safe % 3600) / 60
        val seconds = safe % 60
        return "${hours.toString().padStart(2, '0')}:${minutes.toString().padStart(2, '0')}:${seconds.toString().padStart(2, '0')}"
    }

    const val UNASSIGNED_BRAND_LABEL = "未分类会社"

    /**
     * Groups games by their production company/brand, placing named studios first
     * (ordered by game count descending, then alphabetically) and unassigned games last.
     */
    fun groupGamesByBrand(games: List<GameEntry>): List<Pair<String, List<GameEntry>>> {
        val grouped = games.groupBy { it.brand.trim().ifBlank { UNASSIGNED_BRAND_LABEL } }
        return grouped.entries
            .sortedWith(
                compareBy<Map.Entry<String, List<GameEntry>>> { if (it.key == UNASSIGNED_BRAND_LABEL) 1 else 0 }
                    .thenByDescending { it.value.size }
                    .thenBy { it.key.lowercase() }
            )
            .map { it.key to it.value }
    }

    /**
     * Parses a comma / Chinese-comma / slash / dunhao delimited creator string (writers or artists)
     * into a clean deduplicated list of names.
     */
    fun parseCreatorList(raw: String, maxCount: Int = 10): List<String> {
        if (raw.isBlank()) return emptyList()
        return raw
            .split(",", "，", "、", "/", "／", ";", "；", "\n")
            .map { token ->
                token
                    .replace(Regex("[（(][^）)]{0,24}[）)]"), "")
                    .trim()
            }
            .filter { it.isNotBlank() && it.length <= 40 }
            .distinctBy { it.lowercase() }
            .take(maxCount)
    }

    /**
     * Extracts all distinct years present in gameplay dates (finish, start, route clear, sessions),
     * always including [currentYear] and ordered newest first.
     */
    fun availableReportYears(games: List<GameEntry>, currentYear: Int): List<Int> {
        val years = linkedSetOf(currentYear)
        val yearRegex = Regex("^(\\d{4})-\\d{2}-\\d{2}$")
        fun collect(dateStr: String) {
            val y = yearRegex.matchEntire(dateStr.trim())?.groupValues?.get(1)?.toIntOrNull()
            if (y != null && y in 1995..2100) years.add(y)
        }
        for (g in games) {
            collect(g.finishDate)
            collect(g.startDate)
            g.characters.forEach { if (it.status == RouteStatus.CLEARED) collect(it.clearedDate) }
            g.playSessions.forEach { collect(it.date) }
        }
        return years.sortedDescending()
    }

    /**
     * Builds a deterministic [AnnualReportData] snapshot for a given [year] (or 0 for all-time).
     */
    fun buildAnnualReport(
        games: List<GameEntry>,
        year: Int,
        nickname: String
    ): AnnualReportData {
        val yearPrefix = if (year > 0) "$year-" else ""

        fun matchesYear(dateStr: String): Boolean {
            val clean = dateStr.trim()
            return if (year > 0) clean.startsWith(yearPrefix) else isoDateRegex.matches(clean)
        }

        val scopedGames = if (year <= 0) {
            games
        } else {
            games.filter { g ->
                matchesYear(g.finishDate) ||
                    matchesYear(g.startDate) ||
                    g.characters.any { it.status == RouteStatus.CLEARED && matchesYear(it.clearedDate) } ||
                    g.playSessions.any { it.durationSeconds > 0L && matchesYear(it.date) }
            }
        }

        val clearedGamesCount = if (year <= 0) {
            scopedGames.count { it.status == GameStatus.CLEARED || it.status == GameStatus.ALL_CLEAR }
        } else {
            scopedGames.count { g ->
                (g.status == GameStatus.CLEARED || g.status == GameStatus.ALL_CLEAR) &&
                    (matchesYear(g.finishDate) ||
                        g.finishDate.isBlank() ||
                        g.characters.any { it.status == RouteStatus.CLEARED && matchesYear(it.clearedDate) })
            }
        }
        val allClearGamesCount = scopedGames.count { it.status == GameStatus.ALL_CLEAR }

        val clearedRoutesCount = scopedGames.sumOf { g ->
            if (year <= 0) {
                g.clearedRouteCount
            } else {
                val dated = g.characters.count { it.status == RouteStatus.CLEARED && matchesYear(it.clearedDate) }
                if (dated > 0) {
                    dated
                } else if (matchesYear(g.finishDate)) {
                    g.clearedRouteCount
                } else {
                    0
                }
            }
        }

        val totalHours = scopedGames.sumOf { g ->
            if (year <= 0) {
                g.playHours.toDouble()
            } else {
                val yearSessionsHours = g.playSessions
                    .filter { it.durationSeconds > 0L && matchesYear(it.date) }
                    .sumOf { it.durationSeconds } / 3600.0
                when {
                    yearSessionsHours > 0.0 && (matchesYear(g.finishDate) || matchesYear(g.startDate)) ->
                        maxOf(yearSessionsHours, g.playHours.toDouble())
                    yearSessionsHours > 0.0 -> yearSessionsHours
                    else -> g.playHours.toDouble()
                }
            }
        }

        val rated = scopedGames.filter { it.rating > 0f }
        val avgRating = if (rated.isEmpty()) 0.0 else rated.map { it.rating.toDouble() }.average()

        val monthCounts = IntArray(12)
        fun addMonthFromDate(dateStr: String) {
            val clean = dateStr.trim()
            if (!isoDateRegex.matches(clean)) return
            if (year > 0 && !clean.startsWith(yearPrefix)) return
            val month = clean.substring(5, 7).toIntOrNull() ?: return
            if (month in 1..12) monthCounts[month - 1]++
        }
        for (g in scopedGames) {
            addMonthFromDate(g.finishDate)
            g.characters.forEach { ch ->
                if (ch.status == RouteStatus.CLEARED) addMonthFromDate(ch.clearedDate)
            }
            val sessionDates = g.playSessions
                .filter { it.durationSeconds > 0L && matchesYear(it.date) }
                .map { it.date.trim() }
                .distinct()
            if (sessionDates.isNotEmpty()) {
                sessionDates.forEach { addMonthFromDate(it) }
            } else if (!matchesYear(g.finishDate) && g.characters.none { it.status == RouteStatus.CLEARED && matchesYear(it.clearedDate) }) {
                addMonthFromDate(g.startDate)
            }
        }

        val monthlyActivity = (1..12).map { m -> "${m}月" to monthCounts[m - 1] }
        val peakMonth = monthlyActivity.maxByOrNull { it.second }?.takeIf { it.second > 0 }

        val rankedGames = scopedGames.sortedWith(
            compareByDescending<GameEntry> { it.rating }
                .thenByDescending { if (it.status == GameStatus.ALL_CLEAR) 2 else if (it.status == GameStatus.CLEARED) 1 else 0 }
                .thenByDescending { it.playHours }
                .thenByDescending { it.updatedAt }
        )
        val topGameOfTheYear = rankedGames.firstOrNull()
        val topGamesGrid = rankedGames.take(6)

        val topBrand = scopedGames
            .map { it.brand.trim() }
            .filter { it.isNotBlank() }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key.lowercase() })
            .firstOrNull()
            ?.let { it.key to it.value }

        val topWriter = scopedGames
            .flatMap { it.writers }
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key.lowercase() })
            .firstOrNull()
            ?.let { it.key to it.value }

        val topArtist = scopedGames
            .flatMap { it.artists }
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key.lowercase() })
            .firstOrNull()
            ?.let { it.key to it.value }

        val topTags = scopedGames
            .flatMap { it.tags }
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key.lowercase() })
            .take(4)
            .map { it.key to it.value }

        val favoriteCharacters = scopedGames
            .flatMap { g -> g.characters.filter { it.isFavorite }.map { ch -> g.title to ch } }
            .sortedByDescending { if (it.second.avatarUrl.isNotBlank()) 1 else 0 }
            .take(4)

        val (personaTitle, personaSub) = computePlayerPersona(
            totalGames = scopedGames.size,
            allClearCount = allClearGamesCount,
            totalHours = totalHours,
            avgRating = avgRating,
            topTags = topTags.map { it.first },
            topBrand = topBrand,
            topWriter = topWriter
        )

        return AnnualReportData(
            year = year,
            nickname = nickname.trim().ifBlank { "Galgame 旅人" },
            totalGames = scopedGames.size,
            clearedGamesCount = clearedGamesCount,
            allClearGamesCount = allClearGamesCount,
            clearedRoutesCount = clearedRoutesCount,
            totalHours = totalHours,
            averageRating = avgRating,
            monthlyActivity = monthlyActivity,
            peakMonth = peakMonth,
            topGameOfTheYear = topGameOfTheYear,
            topGamesGrid = topGamesGrid,
            topBrand = topBrand,
            topWriter = topWriter,
            topArtist = topArtist,
            topTags = topTags,
            favoriteCharacters = favoriteCharacters,
            playerPersonaTitle = personaTitle,
            playerPersonaSubtitle = personaSub
        )
    }

    private fun computePlayerPersona(
        totalGames: Int,
        allClearCount: Int,
        totalHours: Double,
        avgRating: Double,
        topTags: List<String>,
        topBrand: Pair<String, Int>?,
        topWriter: Pair<String, Int>?
    ): Pair<String, String> {
        val tagSet = topTags.joinToString(" ")
        return when {
            totalGames == 0 -> "待启程的物语旅人" to "收录一部作品，开启你的年度文字冒险档案"
            allClearCount >= 3 || (totalGames >= 2 && allClearCount * 2 >= totalGames) ->
                "全线制霸收藏家" to "不留遗憾地走完每一条结局，是对心动故事最高的敬意"
            totalHours >= 150.0 ->
                "深夜长篇沉浸者" to "超过 ${totalHours.toInt()} 小时的深情陪伴，文字与音声已成日常"
            tagSet.contains("催泪") || tagSet.contains("泣き") || tagSet.contains("治愈") ->
                "催泪剧情品鉴师" to "偏爱余韵悠长的情感风暴，每次通关都值得铭记"
            tagSet.contains("纯爱") || tagSet.contains("甜") || tagSet.contains("废萌") ->
                "高糖纯爱守护者" to "在温柔的日常与恋爱物语里，收获最纯粹的悸动"
            tagSet.contains("悬疑") || tagSet.contains("推理") || tagSet.contains("轮回") ->
                "智斗悬疑解谜家" to "热衷抽丝剥茧与伏笔回收，于迷雾中直抵真相"
            topWriter != null && topWriter.second >= 2 ->
                "剧本家巡礼行者" to "循着「${topWriter.first}」的笔触，品味独一无二的叙事美学"
            topBrand != null && topBrand.second >= 2 ->
                "${topBrand.first} 忠实拥趸" to "偏爱同一社团的独特画风与演出气质，始终如一"
            avgRating >= 8.8 ->
                "精品神作鉴赏家" to "眼光独到，只把时间留给最闪耀的高分佳作"
            else ->
                "星辰文字冒险家" to "在每一部 Galgame 的平行世界里，收集独一无二的青春"
        }
    }
}
