package com.gallog.app.ui.viewmodel

import com.gallog.app.data.AppSettings
import com.gallog.app.data.BackupPayload
import com.gallog.app.data.BrandProfile
import com.gallog.app.data.CharacterCategory
import com.gallog.app.data.CharacterRoute
import com.gallog.app.data.DataSourceMode
import com.gallog.app.data.GameDomainLogic
import com.gallog.app.data.GameEntry
import com.gallog.app.data.GameStatus
import com.gallog.app.data.LocalRepository
import com.gallog.app.data.RouteStatus
import com.gallog.app.data.ScraperService
import com.gallog.app.data.SearchCandidate
import com.gallog.desktop.platform.AppPaths
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class SortOption(val label: String) {
    UPDATED_DESC("最近更新"),
    RATING_DESC("评分从高到低"),
    HOURS_DESC("时长从长到短"),
    TITLE_ASC("按名称排序")
}

data class GalLogUiState(
    val isLoading: Boolean = true,
    val games: List<GameEntry> = emptyList(),
    val settings: AppSettings = AppSettings(),
    val brandProfiles: Map<String, BrandProfile> = emptyMap(),
    val loadingBrands: Set<String> = emptySet(),
    val selectedStatusFilter: GameStatus? = null,
    val selectedBrandFilter: String? = null,
    val selectedTagFilter: String? = null,
    val groupByBrand: Boolean = false,
    val searchQuery: String = "",
    val sortOption: SortOption = SortOption.UPDATED_DESC,
    val isSearchingOnline: Boolean = false,
    val isFetchingDetail: Boolean = false,
    val isEnrichingArtwork: Boolean = false,
    val onlineCandidates: List<SearchCandidate> = emptyList(),
    val onlineStatusMessage: String = "",
    val toastMessage: String? = null
) {
    val hasActiveFilters: Boolean
        get() = selectedStatusFilter != null ||
            selectedBrandFilter != null ||
            selectedTagFilter != null ||
            searchQuery.isNotBlank()

    val allBrands: List<Pair<String, Int>>
        get() = games
            .map { it.brand.trim() }
            .filter { it.isNotBlank() }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key.lowercase() })
            .map { it.key to it.value }

    val allTags: List<String>
        get() = games.flatMap { it.tags }.groupingBy { it }.eachCount()
            .entries.sortedByDescending { it.value }.map { it.key }

    val filteredGames: List<GameEntry>
        get() {
            val base = games.filter { g ->
                val statusOk = selectedStatusFilter == null || g.status == selectedStatusFilter
                val brandOk = selectedBrandFilter == null || g.brand.trim() == selectedBrandFilter
                val tagOk = selectedTagFilter == null || g.tags.contains(selectedTagFilter)
                val q = searchQuery.trim()
                val queryOk = q.isEmpty() ||
                    g.title.contains(q, ignoreCase = true) ||
                    g.originalTitle.contains(q, ignoreCase = true) ||
                    g.brand.contains(q, ignoreCase = true) ||
                    g.tags.any { it.contains(q, ignoreCase = true) } ||
                    g.characters.any { it.name.contains(q, ignoreCase = true) }
                statusOk && brandOk && tagOk && queryOk
            }
            return when (sortOption) {
                SortOption.UPDATED_DESC -> base.sortedByDescending { it.updatedAt }
                SortOption.RATING_DESC -> base.sortedByDescending { it.rating }
                SortOption.HOURS_DESC -> base.sortedByDescending { it.playHours }
                SortOption.TITLE_ASC -> base.sortedBy { it.title }
            }
        }
}

class GalLogViewModel(
    storageDir: File = AppPaths.dataDir,
    private val scraper: ScraperService = ScraperService()
) {
    private val repository = LocalRepository(storageDir)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _uiState = MutableStateFlow(GalLogUiState())
    val uiState: StateFlow<GalLogUiState> = _uiState.asStateFlow()

    private val persistChannel = Channel<BackupPayload>(Channel.CONFLATED)
    private var searchJob: Job? = null

    init {
        scope.launch(Dispatchers.IO) {
            val loaded = repository.loadState()
            _uiState.update {
                it.copy(
                    isLoading = false,
                    games = loaded.games,
                    settings = loaded.settings,
                    brandProfiles = loaded.brandProfiles
                )
            }
        }

        scope.launch(Dispatchers.IO) {
            for (payload in persistChannel) {
                repository.saveState(payload)
            }
        }
    }

    /**
     * Flushes the latest state synchronously on window exit so no unsaved edits are ever lost.
     */
    fun flushAndDispose() {
        val state = _uiState.value
        if (!state.isLoading) {
            runCatching {
                repository.saveState(
                    BackupPayload(
                        version = 1,
                        exportedAt = repository.todayString(),
                        settings = state.settings,
                        games = state.games,
                        brandProfiles = state.brandProfiles
                    )
                )
            }
        }
        persistChannel.close()
        scope.cancel()
    }

    private fun persist(
        games: List<GameEntry>,
        settings: AppSettings,
        brandProfiles: Map<String, BrandProfile> = _uiState.value.brandProfiles
    ) {
        persistChannel.trySend(
            BackupPayload(
                version = 1,
                exportedAt = repository.todayString(),
                settings = settings,
                games = games,
                brandProfiles = brandProfiles
            )
        )
    }

    private fun sanitizeTagFilter(games: List<GameEntry>, currentTag: String?): String? {
        if (currentTag == null) return null
        return if (games.any { currentTag in it.tags }) currentTag else null
    }

    private fun sanitizeBrandFilter(games: List<GameEntry>, currentBrand: String?): String? {
        if (currentBrand == null) return null
        return if (games.any { it.brand.trim() == currentBrand }) currentBrand else null
    }

    fun consumeToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    fun showToast(msg: String) {
        _uiState.update { it.copy(toastMessage = msg) }
    }

    fun setStatusFilter(status: GameStatus?) {
        _uiState.update { it.copy(selectedStatusFilter = status) }
    }

    fun setTagFilter(tag: String?) {
        _uiState.update {
            it.copy(selectedTagFilter = if (it.selectedTagFilter == tag) null else tag)
        }
    }

    fun setBrandFilter(brand: String?) {
        val nextBrand = if (brand == null || _uiState.value.selectedBrandFilter == brand) null else brand
        _uiState.update { it.copy(selectedBrandFilter = nextBrand) }
        if (nextBrand != null) {
            ensureBrandProfile(nextBrand)
        }
    }

    fun toggleGroupByBrand() {
        val next = !_uiState.value.groupByBrand
        _uiState.update { it.copy(groupByBrand = next) }
        if (next) {
            _uiState.value.allBrands.take(6).forEach { (brand, _) ->
                ensureBrandProfile(brand)
            }
        }
    }

    fun ensureBrandProfile(brand: String, forceRefresh: Boolean = false) {
        val clean = brand.trim()
        if (clean.isEmpty() || clean == GameDomainLogic.UNASSIGNED_BRAND_LABEL) return
        val current = _uiState.value
        if (clean in current.loadingBrands) return
        if (!forceRefresh && current.brandProfiles[clean]?.summary?.isNotBlank() == true) return

        scope.launch {
            _uiState.update { it.copy(loadingBrands = it.loadingBrands + clean) }
            try {
                val profile = scraper.fetchBrandProfile(clean)
                if (profile != null) {
                    _uiState.update { state ->
                        val updatedProfiles = state.brandProfiles + (clean to profile)
                        persist(state.games, state.settings, updatedProfiles)
                        state.copy(
                            brandProfiles = updatedProfiles,
                            toastMessage = if (forceRefresh) "已从${profile.source}刷新「$clean」简介" else state.toastMessage
                        )
                    }
                } else if (forceRefresh) {
                    showToast("暂未找到「$clean」的会社简介")
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                if (forceRefresh) showToast("刷新会社简介失败，请稍后重试")
            } finally {
                _uiState.update { it.copy(loadingBrands = it.loadingBrands - clean) }
            }
        }
    }

    fun setSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun setSortOption(option: SortOption) {
        _uiState.update { it.copy(sortOption = option) }
    }

    fun resetFilters() {
        _uiState.update {
            it.copy(
                selectedStatusFilter = null,
                selectedBrandFilter = null,
                selectedTagFilter = null,
                searchQuery = ""
            )
        }
    }

    fun getGameById(id: String): GameEntry? {
        return _uiState.value.games.find { it.id == id }
    }

    fun searchOnline(keyword: String, mode: DataSourceMode) {
        searchJob?.cancel()
        searchJob = scope.launch {
            _uiState.update {
                it.copy(
                    isSearchingOnline = true,
                    onlineCandidates = emptyList(),
                    onlineStatusMessage = "正在从 ${mode.label} 获取信息..."
                )
            }
            val result = scraper.searchGames(keyword, mode, _uiState.value.settings)
            _uiState.update {
                it.copy(
                    isSearchingOnline = false,
                    onlineCandidates = result.candidates,
                    onlineStatusMessage = result.statusNote
                )
            }
        }
    }

    fun clearOnlineSearch() {
        searchJob?.cancel()
        _uiState.update {
            it.copy(
                onlineCandidates = emptyList(),
                onlineStatusMessage = "",
                isSearchingOnline = false,
                isFetchingDetail = false
            )
        }
    }

    fun importCandidate(candidate: SearchCandidate, onAdded: (String) -> Unit) {
        scope.launch {
            _uiState.update {
                it.copy(isFetchingDetail = true, onlineStatusMessage = "正在拉取封面、简介与角色信息...")
            }
            try {
                val entry = scraper.fetchFullGameDetails(candidate, _uiState.value.settings).copy(
                    startDate = repository.todayString(),
                    updatedAt = System.currentTimeMillis()
                )
                addOrUpdateGame(entry)
                _uiState.update {
                    it.copy(
                        onlineCandidates = emptyList(),
                        onlineStatusMessage = "",
                        toastMessage = "已添加「${entry.title}」（含 ${entry.characters.size} 名角色）"
                    )
                }
                onAdded(entry.id)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(onlineStatusMessage = "抓取详情失败：${e.message?.take(40) ?: "请重试"}")
                }
            } finally {
                _uiState.update { it.copy(isFetchingDetail = false) }
            }
        }
    }

    fun addManualGame(title: String, brand: String, tags: List<String>, onAdded: (String) -> Unit) {
        val entry = GameEntry(
            title = title.trim(),
            brand = brand.trim(),
            tags = tags.distinct(),
            startDate = repository.todayString(),
            sourceName = "手动录入",
            updatedAt = System.currentTimeMillis()
        )
        addOrUpdateGame(entry)
        showToast("已手动创建「${entry.title}」")
        onAdded(entry.id)
    }

    fun addOrUpdateGame(game: GameEntry) {
        val normalized = GameDomainLogic.applyGameStatusUpdate(
            game = game,
            newStatus = game.status,
            today = repository.todayString()
        )
        val updatedEntry = normalized.copy(updatedAt = System.currentTimeMillis())
        _uiState.update { state ->
            val exists = state.games.any { it.id == updatedEntry.id }
            val newGames = if (exists) {
                state.games.map { if (it.id == updatedEntry.id) updatedEntry else it }
            } else {
                listOf(updatedEntry) + state.games
            }
            persist(newGames, state.settings)
            state.copy(
                games = newGames,
                selectedBrandFilter = sanitizeBrandFilter(newGames, state.selectedBrandFilter),
                selectedTagFilter = sanitizeTagFilter(newGames, state.selectedTagFilter)
            )
        }
    }

    fun updateGameStatus(gameId: String, newStatus: GameStatus) {
        val today = repository.todayString()
        val now = System.currentTimeMillis()
        _uiState.update { state ->
            val target = state.games.find { it.id == gameId } ?: return@update state
            if (target.status == newStatus) return@update state
            val updated = GameDomainLogic.applyGameStatusUpdate(target, newStatus, today).copy(updatedAt = now)
            val newGames = state.games.map { if (it.id == gameId) updated else it }
            persist(newGames, state.settings)
            state.copy(
                games = newGames,
                toastMessage = "已将「${target.title}」设为${newStatus.label}"
            )
        }
    }

    fun batchUpdateGameStatus(gameIds: Set<String>, newStatus: GameStatus) {
        if (gameIds.isEmpty()) return
        val today = repository.todayString()
        val now = System.currentTimeMillis()
        _uiState.update { state ->
            val affected = state.games.count { it.id in gameIds }
            if (affected == 0) return@update state
            val newGames = GameDomainLogic.applyBatchStatusUpdate(
                games = state.games,
                targetIds = gameIds,
                newStatus = newStatus,
                today = today,
                timestampMs = now
            )
            persist(newGames, state.settings)
            state.copy(
                games = newGames,
                toastMessage = "已将 $affected 部作品状态更新为「${newStatus.label}」"
            )
        }
    }

    fun batchDeleteGames(gameIds: Set<String>) {
        if (gameIds.isEmpty()) return
        _uiState.update { state ->
            val removedCount = state.games.count { it.id in gameIds }
            if (removedCount == 0) return@update state
            val newGames = GameDomainLogic.applyBatchDelete(state.games, gameIds)
            persist(newGames, state.settings)
            state.copy(
                games = newGames,
                selectedBrandFilter = sanitizeBrandFilter(newGames, state.selectedBrandFilter),
                selectedTagFilter = sanitizeTagFilter(newGames, state.selectedTagFilter),
                toastMessage = "已删除 $removedCount 部作品"
            )
        }
    }

    fun updateGameReview(gameId: String, review: String) {
        _uiState.update { state ->
            val target = state.games.find { it.id == gameId } ?: return@update state
            if (target.review == review) return@update state
            val now = System.currentTimeMillis()
            val newGames = state.games.map { g ->
                if (g.id == gameId) g.copy(review = review, updatedAt = now) else g
            }
            persist(newGames, state.settings)
            state.copy(games = newGames)
        }
    }

    fun deleteGame(gameId: String) {
        _uiState.update { state ->
            val newGames = state.games.filterNot { it.id == gameId }
            persist(newGames, state.settings)
            state.copy(
                games = newGames,
                selectedBrandFilter = sanitizeBrandFilter(newGames, state.selectedBrandFilter),
                selectedTagFilter = sanitizeTagFilter(newGames, state.selectedTagFilter),
                toastMessage = "已删除该游戏记录"
            )
        }
    }

    fun updateRouteStatus(gameId: String, characterId: String, newStatus: RouteStatus) {
        val today = repository.todayString()
        _uiState.update { state ->
            val game = state.games.find { it.id == gameId } ?: return@update state
            val (updatedGame, justAllClear) = GameDomainLogic.applyRouteStatusUpdate(
                game = game,
                characterId = characterId,
                newStatus = newStatus,
                today = today
            )
            val stamped = updatedGame.copy(updatedAt = System.currentTimeMillis())
            val newGames = state.games.map { if (it.id == gameId) stamped else it }
            persist(newGames, state.settings)
            state.copy(
                games = newGames,
                toastMessage = if (justAllClear) "恭喜！《${game.title}》全线制霸达成！" else state.toastMessage
            )
        }
    }

    fun toggleCharacterFavorite(gameId: String, characterId: String) {
        _uiState.update { state ->
            val game = state.games.find { it.id == gameId } ?: return@update state
            val updatedChars = game.characters.map { ch ->
                if (ch.id == characterId) ch.copy(isFavorite = !ch.isFavorite) else ch
            }
            val stamped = game.copy(characters = updatedChars, updatedAt = System.currentTimeMillis())
            val newGames = state.games.map { if (it.id == gameId) stamped else it }
            persist(newGames, state.settings)
            state.copy(games = newGames)
        }
    }

    fun updateCharacterNote(gameId: String, characterId: String, note: String) {
        _uiState.update { state ->
            val game = state.games.find { it.id == gameId } ?: return@update state
            val updatedChars = game.characters.map { ch ->
                if (ch.id == characterId) ch.copy(note = note) else ch
            }
            val stamped = game.copy(characters = updatedChars, updatedAt = System.currentTimeMillis())
            val newGames = state.games.map { if (it.id == gameId) stamped else it }
            persist(newGames, state.settings)
            state.copy(games = newGames)
        }
    }

    fun addCustomCharacter(
        gameId: String,
        name: String,
        cv: String,
        role: String,
        desc: String,
        avatarUrl: String = "",
        category: CharacterCategory = CharacterCategory.ROUTE
    ) {
        if (name.isBlank()) return
        val defaultRole = when (category) {
            CharacterCategory.ROUTE -> "女主角"
            CharacterCategory.PROTAGONIST -> "主人公（玩家）"
            CharacterCategory.NON_ROUTE -> "无个人线 / 配角"
        }
        val newChar = CharacterRoute(
            name = name.trim(),
            avatarUrl = avatarUrl.trim(),
            cv = cv.trim(),
            role = role.trim().ifBlank { defaultRole },
            category = category,
            description = desc.trim()
        )
        _uiState.update { state ->
            val game = state.games.find { it.id == gameId } ?: return@update state
            val updatedGame = GameDomainLogic.applyAddCharacter(game, newChar)
                .copy(updatedAt = System.currentTimeMillis())
            val newGames = state.games.map { if (it.id == gameId) updatedGame else it }
            persist(newGames, state.settings)
            state.copy(
                games = newGames,
                toastMessage = "已添加角色「${newChar.name}」"
            )
        }
    }

    fun updateCharacterCategory(gameId: String, characterId: String, newCategory: CharacterCategory) {
        val today = repository.todayString()
        _uiState.update { state ->
            val game = state.games.find { it.id == gameId } ?: return@update state
            val (updatedGame, justAllClear) = GameDomainLogic.applyUpdateCharacterCategory(
                game = game,
                characterId = characterId,
                newCategory = newCategory,
                today = today
            )
            val stamped = updatedGame.copy(updatedAt = System.currentTimeMillis())
            val newGames = state.games.map { if (it.id == gameId) stamped else it }
            persist(newGames, state.settings)
            state.copy(
                games = newGames,
                toastMessage = if (justAllClear) "恭喜！《${game.title}》全线制霸达成！" else "已切换角色分类为「${newCategory.label}」"
            )
        }
    }

    fun updateCharacterAvatar(gameId: String, characterId: String, avatarUrl: String) {
        _uiState.update { state ->
            val game = state.games.find { it.id == gameId } ?: return@update state
            val updatedChars = game.characters.map { ch ->
                if (ch.id == characterId) ch.copy(avatarUrl = avatarUrl.trim()) else ch
            }
            val stamped = game.copy(characters = updatedChars, updatedAt = System.currentTimeMillis())
            val newGames = state.games.map { if (it.id == gameId) stamped else it }
            persist(newGames, state.settings)
            state.copy(games = newGames)
        }
    }

    fun enrichGameArtwork(gameId: String) {
        val target = getGameById(gameId) ?: return
        if (_uiState.value.isEnrichingArtwork) return
        scope.launch {
            _uiState.update { it.copy(isEnrichingArtwork = true) }
            try {
                val enriched = scraper.enrichGameArtwork(target)
                val changed = enriched.coverUrl != target.coverUrl ||
                    enriched.screenshots != target.screenshots ||
                    enriched.isAdult != target.isAdult ||
                    enriched.characters != target.characters ||
                    enriched.tags != target.tags ||
                    enriched.title != target.title ||
                    enriched.originalTitle != target.originalTitle ||
                    enriched.brand != target.brand ||
                    enriched.summary != target.summary
                if (changed) {
                    val stamped = enriched.copy(updatedAt = System.currentTimeMillis())
                    val addedChars = (stamped.characters.size - target.characters.size).coerceAtLeast(0)
                    val addedTags = (stamped.tags.size - target.tags.size).coerceAtLeast(0)
                    val addedShots = (stamped.screenshots.size - target.screenshots.size).coerceAtLeast(0)
                    val portraitCount = stamped.characters.count { it.avatarUrl.isNotBlank() }
                    val msg = buildString {
                        append("已同步补全")
                        if (addedChars > 0) append(" $addedChars 位角色")
                        if (addedTags > 0) append(" $addedTags 个标签")
                        if (addedShots > 0) append(" $addedShots 张画面")
                        if (addedChars == 0 && addedTags == 0 && addedShots == 0) append("中文简介、分级与立绘")
                        append("（共 ${stamped.characters.size} 位角色，$portraitCount 张立绘）")
                    }
                    _uiState.update { state ->
                        val newGames = state.games.map { if (it.id == gameId) stamped else it }
                        persist(newGames, state.settings)
                        state.copy(
                            games = newGames,
                            toastMessage = msg
                        )
                    }
                } else {
                    showToast("未找到可补全的新信息，可在编辑中手动调整")
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                showToast("自动补全失败：${e.message?.take(36) ?: "请检查网络"}")
            } finally {
                _uiState.update { it.copy(isEnrichingArtwork = false) }
            }
        }
    }

    fun removeCharacter(gameId: String, characterId: String) {
        val today = repository.todayString()
        _uiState.update { state ->
            val game = state.games.find { it.id == gameId } ?: return@update state
            val (updatedGame, justAllClear) = GameDomainLogic.applyRemoveCharacter(game, characterId, today)
            val stamped = updatedGame.copy(updatedAt = System.currentTimeMillis())
            val newGames = state.games.map { if (it.id == gameId) stamped else it }
            persist(newGames, state.settings)
            state.copy(
                games = newGames,
                toastMessage = if (justAllClear) "恭喜！《${game.title}》全线制霸达成！" else state.toastMessage
            )
        }
    }

    fun updateSettings(newSettings: AppSettings) {
        _uiState.update { state ->
            persist(state.games, newSettings)
            state.copy(settings = newSettings, toastMessage = "设置已保存")
        }
    }

    fun toggleDarkTheme() {
        _uiState.update { state ->
            val next = state.settings.copy(darkTheme = !state.settings.darkTheme)
            persist(state.games, next)
            state.copy(settings = next)
        }
    }

    suspend fun buildBackupJson(): String = withContext(Dispatchers.Default) {
        val state = _uiState.value
        repository.serializeBackup(
            BackupPayload(
                version = 1,
                exportedAt = repository.timestampString(),
                settings = state.settings,
                games = state.games,
                brandProfiles = state.brandProfiles
            )
        )
    }

    suspend fun buildCsvText(): String = withContext(Dispatchers.Default) {
        repository.exportCsv(_uiState.value.games)
    }

    fun importBackupJson(rawJson: String, merge: Boolean) {
        try {
            val payload = repository.parseBackup(rawJson)
            _uiState.update { state ->
                val finalGames = GameDomainLogic.mergeBackupGames(state.games, payload.games, merge)
                val finalSettings = if (merge) state.settings else payload.settings
                val finalProfiles = if (merge) state.brandProfiles + payload.brandProfiles else payload.brandProfiles
                persist(finalGames, finalSettings, finalProfiles)
                state.copy(
                    games = finalGames,
                    settings = finalSettings,
                    brandProfiles = finalProfiles,
                    selectedBrandFilter = sanitizeBrandFilter(finalGames, state.selectedBrandFilter),
                    selectedTagFilter = sanitizeTagFilter(finalGames, state.selectedTagFilter),
                    toastMessage = if (merge)
                        "合并恢复成功，当前共 ${finalGames.size} 部作品"
                    else
                        "覆盖恢复成功，已导入 ${finalGames.size} 部作品"
                )
            }
        } catch (e: Exception) {
            showToast("备份文件解析失败：${e.message?.take(40) ?: "格式错误"}")
        }
    }

    fun restoreSampleGames() {
        val samples = repository.createSampleGamesList()
        _uiState.update { state ->
            val existingTitles = state.games.map { it.title }.toSet()
            val toAdd = samples.filterNot { it.title in existingTitles }
            val finalGames = if (toAdd.isEmpty()) state.games else state.games + toAdd
            persist(finalGames, state.settings)
            state.copy(
                games = finalGames,
                toastMessage = if (toAdd.isEmpty()) "示例作品已在库中" else "已补充 ${toAdd.size} 部示例作品"
            )
        }
    }

    fun clearAllGames() {
        _uiState.update { state ->
            persist(emptyList(), state.settings)
            state.copy(
                games = emptyList(),
                selectedBrandFilter = null,
                selectedTagFilter = null,
                toastMessage = "已清空游戏库"
            )
        }
    }
}
