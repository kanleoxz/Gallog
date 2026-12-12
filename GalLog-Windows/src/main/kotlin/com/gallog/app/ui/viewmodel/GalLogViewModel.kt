package com.gallog.app.ui.viewmodel

import androidx.compose.runtime.Immutable
import com.gallog.app.data.AccountImportFetchResult
import com.gallog.app.data.AccountImportService
import com.gallog.app.data.AppSettings
import com.gallog.app.data.BackupPayload
import com.gallog.app.data.BrandProfile
import com.gallog.app.data.CharacterCategory
import com.gallog.app.data.CharacterRoute
import com.gallog.app.data.DataSourceMode
import com.gallog.app.data.ExternalAccountPlatform
import com.gallog.app.data.GameDomainLogic
import com.gallog.app.data.GameEntry
import com.gallog.app.data.GameStatus
import com.gallog.app.data.LocalRepository
import com.gallog.app.data.PlaySession
import com.gallog.app.data.RouteStatus
import com.gallog.app.data.ScraperService
import com.gallog.app.data.SearchCandidate
import com.gallog.app.data.WebDavSyncMode
import com.gallog.app.data.WebDavSyncService
import com.gallog.desktop.platform.ActiveTrackingSession
import com.gallog.desktop.platform.AppPaths
import com.gallog.desktop.platform.WindowsPlaytimeTracker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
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

@Immutable
data class GalLogUiState(
    val isLoading: Boolean = true,
    val games: List<GameEntry> = emptyList(),
    val settings: AppSettings = AppSettings(),
    val brandProfiles: Map<String, BrandProfile> = emptyMap(),
    val deletedGameIds: Map<String, Long> = emptyMap(),
    val loadingBrands: Set<String> = emptySet(),
    val selectedStatusFilter: GameStatus? = null,
    val selectedBrandFilter: String? = null,
    val selectedWriterFilter: String? = null,
    val selectedArtistFilter: String? = null,
    val selectedTagFilter: String? = null,
    val groupByBrand: Boolean = false,
    val searchQuery: String = "",
    val sortOption: SortOption = SortOption.UPDATED_DESC,
    val isSearchingOnline: Boolean = false,
    val isFetchingDetail: Boolean = false,
    val isEnrichingArtwork: Boolean = false,
    val isSyncingWebDav: Boolean = false,
    val isTestingWebDav: Boolean = false,
    val webDavStatusNote: String = "",
    val isImportingAccount: Boolean = false,
    val accountImportStatus: String = "",
    val accountImportResult: AccountImportFetchResult? = null,
    val onlineCandidates: List<SearchCandidate> = emptyList(),
    val onlineStatusMessage: String = "",
    val toastMessage: String? = null,
    val allClearCelebrationTick: Int = 0
) {
    val hasActiveFilters: Boolean
        get() = selectedStatusFilter != null ||
            selectedBrandFilter != null ||
            selectedWriterFilter != null ||
            selectedArtistFilter != null ||
            selectedTagFilter != null ||
            searchQuery.isNotBlank()

    val allBrands: List<Pair<String, Int>> by lazy(LazyThreadSafetyMode.NONE) {
        games
            .map { it.brand.trim() }
            .filter { it.isNotBlank() }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key.lowercase() })
            .map { it.key to it.value }
    }

    val allWriters: List<Pair<String, Int>> by lazy(LazyThreadSafetyMode.NONE) {
        games
            .flatMap { it.writers }
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key.lowercase() })
            .map { it.key to it.value }
    }

    val allArtists: List<Pair<String, Int>> by lazy(LazyThreadSafetyMode.NONE) {
        games
            .flatMap { it.artists }
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key.lowercase() })
            .map { it.key to it.value }
    }

    val allTags: List<String> by lazy(LazyThreadSafetyMode.NONE) {
        games.flatMap { it.tags }.groupingBy { it }.eachCount()
            .entries.sortedByDescending { it.value }.map { it.key }
    }

    val filteredGames: List<GameEntry> by lazy(LazyThreadSafetyMode.NONE) {
        val base = games.filter { g ->
            val statusOk = selectedStatusFilter == null || g.status == selectedStatusFilter
            val brandOk = selectedBrandFilter == null || g.brand.trim() == selectedBrandFilter
            val writerOk = selectedWriterFilter == null || g.writers.any { it.trim() == selectedWriterFilter }
            val artistOk = selectedArtistFilter == null || g.artists.any { it.trim() == selectedArtistFilter }
            val tagOk = selectedTagFilter == null || g.tags.contains(selectedTagFilter)
            val q = searchQuery.trim()
            val queryOk = q.isEmpty() ||
                g.title.contains(q, ignoreCase = true) ||
                g.originalTitle.contains(q, ignoreCase = true) ||
                g.brand.contains(q, ignoreCase = true) ||
                g.writers.any { it.contains(q, ignoreCase = true) } ||
                g.artists.any { it.contains(q, ignoreCase = true) } ||
                g.tags.any { it.contains(q, ignoreCase = true) } ||
                g.characters.any { it.name.contains(q, ignoreCase = true) }
            statusOk && brandOk && writerOk && artistOk && tagOk && queryOk
        }
        when (sortOption) {
            SortOption.UPDATED_DESC -> base.sortedByDescending { it.updatedAt }
            SortOption.RATING_DESC -> base.sortedByDescending { it.rating }
            SortOption.HOURS_DESC -> base.sortedByDescending { it.playHours }
            SortOption.TITLE_ASC -> base.sortedBy { it.title }
        }
    }
}

class GalLogViewModel(
    storageDir: File = AppPaths.dataDir,
    private val scraper: ScraperService = ScraperService(),
    private val webDav: WebDavSyncService = WebDavSyncService(),
    private val accountImporter: AccountImportService = AccountImportService(),
    enableBackgroundTracker: Boolean = true
) {
    private val repository = LocalRepository(storageDir)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _uiState = MutableStateFlow(GalLogUiState())
    val uiState: StateFlow<GalLogUiState> = _uiState.asStateFlow()

    private val persistChannel = Channel<BackupPayload>(Channel.CONFLATED)
    private var searchJob: Job? = null
    private var autoSyncJob: Job? = null
    private var accountImportJob: Job? = null

    private val playtimeTracker = WindowsPlaytimeTracker(
        scope = scope,
        gamesProvider = { _uiState.value.games },
        autoTrackEnabledProvider = { !_uiState.value.isLoading && _uiState.value.settings.autoTrackGames },
        onSessionFinalized = { gameId, session -> recordPlaySession(gameId, session) },
        onTrackingStarted = { title, isManual ->
            showToast(if (isManual) "已开启《$title》手动计时" else "检测到《$title》运行，已开始自动计时")
        }
    )

    val activeTrackingSession: StateFlow<ActiveTrackingSession?> = playtimeTracker.activeSession

    init {
        scope.launch(Dispatchers.IO) {
            val loaded = repository.loadState()
            _uiState.update {
                it.copy(
                    isLoading = false,
                    games = loaded.games,
                    settings = loaded.settings,
                    brandProfiles = loaded.brandProfiles,
                    deletedGameIds = loaded.deletedGameIds
                )
            }
            if (loaded.settings.webDavAutoSync && loaded.settings.isWebDavConfigured) {
                syncWithWebDav(mode = WebDavSyncMode.SMART_MERGE, silent = true)
            }
        }

        scope.launch(Dispatchers.IO) {
            for (payload in persistChannel) {
                repository.saveState(payload)
            }
        }

        if (enableBackgroundTracker) {
            playtimeTracker.startMonitoring()
        }
    }

    /**
     * Finalizes any active playtime session and flushes the latest state synchronously on window exit.
     */
    fun flushAndDispose() {
        playtimeTracker.stopMonitoringAndFlush()
        val state = _uiState.value
        if (!state.isLoading) {
            runCatching {
                repository.saveState(
                    BackupPayload(
                        version = 1,
                        exportedAt = repository.todayString(),
                        settings = state.settings,
                        games = state.games,
                        brandProfiles = state.brandProfiles,
                        deletedGameIds = state.deletedGameIds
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
        brandProfiles: Map<String, BrandProfile> = _uiState.value.brandProfiles,
        deletedGameIds: Map<String, Long> = _uiState.value.deletedGameIds,
        triggerAutoSync: Boolean = true
    ) {
        persistChannel.trySend(
            BackupPayload(
                version = 1,
                exportedAt = repository.todayString(),
                settings = settings,
                games = games,
                brandProfiles = brandProfiles,
                deletedGameIds = deletedGameIds
            )
        )
        if (triggerAutoSync && settings.webDavAutoSync && settings.isWebDavConfigured) {
            scheduleAutoSync()
        }
    }

    private fun scheduleAutoSync() {
        autoSyncJob?.cancel()
        autoSyncJob = scope.launch {
            delay(4_000L)
            val s = _uiState.value.settings
            if (s.webDavAutoSync && s.isWebDavConfigured && !_uiState.value.isSyncingWebDav) {
                syncWithWebDav(mode = WebDavSyncMode.SMART_MERGE, silent = true)
            }
        }
    }

    private fun sanitizeTagFilter(games: List<GameEntry>, currentTag: String?): String? {
        if (currentTag == null) return null
        return if (games.any { currentTag in it.tags }) currentTag else null
    }

    private fun sanitizeBrandFilter(games: List<GameEntry>, currentBrand: String?): String? {
        if (currentBrand == null) return null
        return if (games.any { it.brand.trim() == currentBrand }) currentBrand else null
    }

    private fun sanitizeWriterFilter(games: List<GameEntry>, currentWriter: String?): String? {
        if (currentWriter == null) return null
        return if (games.any { g -> g.writers.any { it.trim() == currentWriter } }) currentWriter else null
    }

    private fun sanitizeArtistFilter(games: List<GameEntry>, currentArtist: String?): String? {
        if (currentArtist == null) return null
        return if (games.any { g -> g.artists.any { it.trim() == currentArtist } }) currentArtist else null
    }

    fun consumeToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    fun showToast(msg: String) {
        _uiState.update { it.copy(toastMessage = msg) }
    }

    // ==================== Windows Auto Playtime Tracker ====================

    fun bindGameExecutable(gameId: String, executablePath: String, processName: String, launchArgs: String) {
        val now = System.currentTimeMillis()
        _uiState.update { state ->
            val target = state.games.find { it.id == gameId } ?: return@update state
            val updated = target.copy(
                executablePath = executablePath.trim(),
                processName = processName.trim(),
                launchArgs = launchArgs.trim(),
                updatedAt = now
            )
            val newGames = state.games.map { if (it.id == gameId) updated else it }
            persist(newGames, state.settings)
            val msg = if (updated.hasLauncherBinding) {
                "已为《${target.title}》绑定程序与自动计时"
            } else {
                "已解除《${target.title}》的程序绑定"
            }
            state.copy(games = newGames, toastMessage = msg)
        }
    }

    fun launchTrackedGame(gameId: String) {
        val target = getGameById(gameId) ?: return
        scope.launch {
            playtimeTracker.launchGame(target).onFailure { err ->
                showToast(err.message ?: "启动游戏失败，请检查程序路径")
            }
        }
    }

    fun startManualTimer(gameId: String) {
        val target = getGameById(gameId) ?: return
        playtimeTracker.startManualTimer(target)
    }

    fun toggleTimerPause() {
        playtimeTracker.togglePause()
    }

    fun stopAndSaveTimer() {
        val session = playtimeTracker.stopAndSave()
        if (session == null) {
            showToast("本次计时不足 10 秒，未计入游玩时长")
        }
    }

    fun discardTimer() {
        playtimeTracker.discardSession()
        showToast("已放弃本次计时")
    }

    private fun recordPlaySession(gameId: String, session: PlaySession) {
        _uiState.update { state ->
            val target = state.games.find { it.id == gameId } ?: return@update state
            val updated = GameDomainLogic.applyRecordedPlaySession(target, session)
            val newGames = state.games.map { if (it.id == gameId) updated else it }
            persist(newGames, state.settings)
            val durLabel = GameDomainLogic.formatDurationHuman(session.durationSeconds)
            state.copy(
                games = newGames,
                toastMessage = "《${target.title}》本次游玩 $durLabel，已自动计入总时长"
            )
        }
    }

    // ==================== WebDAV Cloud Sync ====================

    fun testWebDavConnection(candidateSettings: AppSettings) {
        if (_uiState.value.isTestingWebDav) return
        scope.launch {
            _uiState.update {
                it.copy(isTestingWebDav = true, webDavStatusNote = "正在测试 WebDAV 连接...")
            }
            val res = webDav.testConnection(candidateSettings)
            _uiState.update {
                it.copy(
                    isTestingWebDav = false,
                    webDavStatusNote = res.message,
                    toastMessage = res.message
                )
            }
        }
    }

    fun syncWithWebDav(
        mode: WebDavSyncMode = WebDavSyncMode.SMART_MERGE,
        overrideSettings: AppSettings? = null,
        silent: Boolean = false
    ) {
        if (_uiState.value.isSyncingWebDav) return
        scope.launch {
            val baseState = _uiState.value
            val effectiveSettings = overrideSettings ?: baseState.settings
            if (!effectiveSettings.isWebDavConfigured) {
                if (!silent) showToast("请先在设置中填写 WebDAV 服务器地址、用户名和密码")
                return@launch
            }
            _uiState.update {
                it.copy(
                    isSyncingWebDav = true,
                    webDavStatusNote = when (mode) {
                        WebDavSyncMode.SMART_MERGE -> "正在与 WebDAV 云端智能双向同步..."
                        WebDavSyncMode.PUSH_OVERWRITE -> "正在上传本地数据覆盖云端..."
                        WebDavSyncMode.PULL_MERGE -> "正在从 WebDAV 云端拉取并合并..."
                    }
                )
            }
            val current = _uiState.value
            val localPayload = BackupPayload(
                version = 1,
                exportedAt = repository.timestampString(),
                settings = effectiveSettings,
                games = current.games,
                brandProfiles = current.brandProfiles,
                deletedGameIds = current.deletedGameIds
            )
            val result = webDav.sync(effectiveSettings, localPayload, mode)
            result.onSuccess { syncRes ->
                val merged = syncRes.mergedPayload
                _uiState.update { state ->
                    persist(
                        games = merged.games,
                        settings = merged.settings,
                        brandProfiles = merged.brandProfiles,
                        deletedGameIds = merged.deletedGameIds,
                        triggerAutoSync = false
                    )
                    state.copy(
                        isSyncingWebDav = false,
                        games = merged.games,
                        settings = merged.settings,
                        brandProfiles = merged.brandProfiles,
                        deletedGameIds = merged.deletedGameIds,
                        selectedBrandFilter = sanitizeBrandFilter(merged.games, state.selectedBrandFilter),
                        selectedTagFilter = sanitizeTagFilter(merged.games, state.selectedTagFilter),
                        webDavStatusNote = syncRes.summary,
                        toastMessage = if (silent && syncRes.addedFromRemote == 0 && syncRes.updatedFromRemote == 0 && syncRes.deletedByRemote == 0) {
                            state.toastMessage
                        } else {
                            syncRes.summary
                        }
                    )
                }
            }.onFailure { err ->
                val msg = "云同步失败：${err.message?.take(60) ?: "请检查网络或账号配置"}"
                _uiState.update {
                    it.copy(
                        isSyncingWebDav = false,
                        webDavStatusNote = msg,
                        toastMessage = if (silent) it.toastMessage else msg
                    )
                }
            }
        }
    }

    // ==================== Filters, Search & Library Actions ====================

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

    fun setWriterFilter(writer: String?) {
        _uiState.update {
            it.copy(selectedWriterFilter = if (writer == null || it.selectedWriterFilter == writer) null else writer)
        }
    }

    fun setArtistFilter(artist: String?) {
        _uiState.update {
            it.copy(selectedArtistFilter = if (artist == null || it.selectedArtistFilter == artist) null else artist)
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
                selectedWriterFilter = null,
                selectedArtistFilter = null,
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
            val cleanedDeleted = state.deletedGameIds - updatedEntry.id
            persist(newGames, state.settings, deletedGameIds = cleanedDeleted)
            state.copy(
                games = newGames,
                deletedGameIds = cleanedDeleted,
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
        val now = System.currentTimeMillis()
        _uiState.update { state ->
            val removedIds = state.games.filter { it.id in gameIds }.map { it.id }
            if (removedIds.isEmpty()) return@update state
            val newGames = GameDomainLogic.applyBatchDelete(state.games, gameIds)
            val newDeleted = state.deletedGameIds + removedIds.associateWith { now }
            persist(newGames, state.settings, deletedGameIds = newDeleted)
            state.copy(
                games = newGames,
                deletedGameIds = newDeleted,
                selectedBrandFilter = sanitizeBrandFilter(newGames, state.selectedBrandFilter),
                selectedTagFilter = sanitizeTagFilter(newGames, state.selectedTagFilter),
                toastMessage = "已删除 ${removedIds.size} 部作品"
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
        val now = System.currentTimeMillis()
        _uiState.update { state ->
            val newGames = state.games.filterNot { it.id == gameId }
            val newDeleted = state.deletedGameIds + (gameId to now)
            persist(newGames, state.settings, deletedGameIds = newDeleted)
            state.copy(
                games = newGames,
                deletedGameIds = newDeleted,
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
                toastMessage = if (justAllClear) "恭喜！《${game.title}》全线制霸达成！" else state.toastMessage,
                allClearCelebrationTick = if (justAllClear) state.allClearCelebrationTick + 1 else state.allClearCelebrationTick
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
                toastMessage = if (justAllClear) "恭喜！《${game.title}》全线制霸达成！" else "已切换角色分类为「${newCategory.label}」",
                allClearCelebrationTick = if (justAllClear) state.allClearCelebrationTick + 1 else state.allClearCelebrationTick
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
                    enriched.writers != target.writers ||
                    enriched.artists != target.artists ||
                    enriched.title != target.title ||
                    enriched.originalTitle != target.originalTitle ||
                    enriched.brand != target.brand ||
                    enriched.summary != target.summary
                if (changed) {
                    val stamped = enriched.copy(updatedAt = System.currentTimeMillis())
                    val addedChars = (stamped.characters.size - target.characters.size).coerceAtLeast(0)
                    val addedTags = (stamped.tags.size - target.tags.size).coerceAtLeast(0)
                    val addedShots = (stamped.screenshots.size - target.screenshots.size).coerceAtLeast(0)
                    val addedCreators = (stamped.writers != target.writers && stamped.writers.isNotEmpty()) ||
                        (stamped.artists != target.artists && stamped.artists.isNotEmpty())
                    val portraitCount = stamped.characters.count { it.avatarUrl.isNotBlank() }
                    val msg = buildString {
                        append("已同步补全")
                        if (addedChars > 0) append(" $addedChars 位角色")
                        if (addedTags > 0) append(" $addedTags 个标签")
                        if (addedShots > 0) append(" $addedShots 张画面")
                        if (addedCreators) append(" 剧本家/画师")
                        if (addedChars == 0 && addedTags == 0 && addedShots == 0 && !addedCreators) append("中文简介、分级与立绘")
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
                toastMessage = if (justAllClear) "恭喜！《${game.title}》全线制霸达成！" else state.toastMessage,
                allClearCelebrationTick = if (justAllClear) state.allClearCelebrationTick + 1 else state.allClearCelebrationTick
            )
        }
    }

    fun updateSettings(newSettings: AppSettings) {
        _uiState.update { state ->
            persist(state.games, newSettings, triggerAutoSync = false)
            state.copy(settings = newSettings, toastMessage = "设置已保存")
        }
    }

    // ==================== Bangumi / VNDB Account Batch Import ====================

    fun fetchExternalAccount(
        platform: ExternalAccountPlatform,
        accountInput: String,
        accessToken: String = ""
    ) {
        accountImportJob?.cancel()
        accountImportJob = scope.launch {
            _uiState.update {
                it.copy(
                    isImportingAccount = true,
                    accountImportResult = null,
                    accountImportStatus = "正在连接 ${platform.label} 拉取游戏收藏..."
                )
            }
            val res = accountImporter.fetchAccountLibrary(
                platform = platform,
                accountInput = accountInput,
                accessToken = accessToken,
                existingGames = _uiState.value.games,
                onProgress = { msg ->
                    _uiState.update { it.copy(accountImportStatus = msg) }
                }
            )
            res.onSuccess { fetched ->
                val newCount = fetched.items.count { !it.isDuplicate }
                val dupCount = fetched.items.size - newCount
                _uiState.update {
                    it.copy(
                        isImportingAccount = false,
                        accountImportResult = fetched,
                        accountImportStatus = if (fetched.items.isEmpty()) {
                            "该账号下暂未读取到公开的游戏条目（私有收藏需填写 Token）"
                        } else {
                            "已读取 ${fetched.items.size} 部作品（新作品 $newCount 部 · 库中已有 $dupCount 部）"
                        }
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isImportingAccount = false,
                        accountImportResult = null,
                        accountImportStatus = "拉取失败：${err.message?.take(70) ?: "请检查账号名或网络"}"
                    )
                }
            }
        }
    }

    fun commitAccountImport(
        selectedExternalIds: Set<String>,
        updateExisting: Boolean,
        enrichBangumiCreators: Boolean,
        accessToken: String = "",
        onDone: () -> Unit = {}
    ) {
        val fetched = _uiState.value.accountImportResult ?: return
        val selectedItems = fetched.items.filter { it.externalId in selectedExternalIds }
        if (selectedItems.isEmpty()) {
            showToast("请至少勾选一部要导入的作品")
            return
        }
        accountImportJob?.cancel()
        accountImportJob = scope.launch {
            _uiState.update {
                it.copy(
                    isImportingAccount = true,
                    accountImportStatus = if (enrichBangumiCreators && fetched.platform == ExternalAccountPlatform.BANGUMI) {
                        "正在并发补全社团、剧本家与画师信息 (0/${selectedItems.size})..."
                    } else {
                        "正在导入 ${selectedItems.size} 部作品..."
                    }
                )
            }
            try {
                val finalItems = if (enrichBangumiCreators && fetched.platform == ExternalAccountPlatform.BANGUMI) {
                    accountImporter.enrichBangumiItems(
                        items = selectedItems,
                        accessToken = accessToken,
                        onProgress = { done, total ->
                            _uiState.update {
                                it.copy(accountImportStatus = "正在补全社团、剧本家与画师 ($done/$total)...")
                            }
                        }
                    )
                } else {
                    selectedItems
                }
                val now = System.currentTimeMillis()
                _uiState.update { state ->
                    val outcome = AccountImportService.mergeImportedGames(
                        existing = state.games,
                        selectedItems = finalItems,
                        updateExisting = updateExisting,
                        nowMs = now
                    )
                    val importedIds = outcome.mergedGames.map { it.id }.toSet()
                    val cleanedDeleted = state.deletedGameIds - importedIds
                    persist(outcome.mergedGames, state.settings, deletedGameIds = cleanedDeleted)
                    val summary = buildString {
                        append("批量导入完成：新增 ${outcome.addedCount} 部")
                        if (outcome.updatedCount > 0) append("，补全已有 ${outcome.updatedCount} 部")
                        if (outcome.skippedCount > 0) append("，跳过重复 ${outcome.skippedCount} 部")
                    }
                    state.copy(
                        isImportingAccount = false,
                        games = outcome.mergedGames,
                        deletedGameIds = cleanedDeleted,
                        selectedBrandFilter = sanitizeBrandFilter(outcome.mergedGames, state.selectedBrandFilter),
                        selectedWriterFilter = sanitizeWriterFilter(outcome.mergedGames, state.selectedWriterFilter),
                        selectedArtistFilter = sanitizeArtistFilter(outcome.mergedGames, state.selectedArtistFilter),
                        selectedTagFilter = sanitizeTagFilter(outcome.mergedGames, state.selectedTagFilter),
                        accountImportResult = null,
                        accountImportStatus = "",
                        toastMessage = summary
                    )
                }
                onDone()
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isImportingAccount = false,
                        accountImportStatus = "导入中断：${e.message?.take(60) ?: "请重试"}"
                    )
                }
            }
        }
    }

    fun clearAccountImport() {
        accountImportJob?.cancel()
        _uiState.update {
            it.copy(
                isImportingAccount = false,
                accountImportStatus = "",
                accountImportResult = null
            )
        }
    }

    fun toggleDarkTheme() {
        _uiState.update { state ->
            val next = state.settings.copy(darkTheme = !state.settings.darkTheme)
            persist(state.games, next, triggerAutoSync = false)
            state.copy(settings = next)
        }
    }

    suspend fun buildBackupJson(): String = withContext(Dispatchers.Default) {
        val state = _uiState.value
        repository.serializeBackup(
            BackupPayload(
                version = 1,
                exportedAt = repository.timestampString(),
                settings = state.settings.copy(webDavPassword = ""),
                games = state.games,
                brandProfiles = state.brandProfiles,
                deletedGameIds = state.deletedGameIds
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
                val finalSettings = if (merge) {
                    state.settings
                } else {
                    payload.settings.copy(
                        webDavUrl = state.settings.webDavUrl,
                        webDavUsername = state.settings.webDavUsername,
                        webDavPassword = state.settings.webDavPassword,
                        webDavRemoteFile = state.settings.webDavRemoteFile,
                        webDavAutoSync = state.settings.webDavAutoSync,
                        lastSyncAt = state.settings.lastSyncAt,
                        lastSyncSummary = state.settings.lastSyncSummary,
                        autoTrackGames = state.settings.autoTrackGames,
                        minimizeToTray = state.settings.minimizeToTray
                    )
                }
                val finalProfiles = if (merge) state.brandProfiles + payload.brandProfiles else payload.brandProfiles
                val finalDeleted = if (merge) state.deletedGameIds - finalGames.map { it.id }.toSet() else payload.deletedGameIds
                persist(finalGames, finalSettings, finalProfiles, finalDeleted)
                state.copy(
                    games = finalGames,
                    settings = finalSettings,
                    brandProfiles = finalProfiles,
                    deletedGameIds = finalDeleted,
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
        val now = System.currentTimeMillis()
        _uiState.update { state ->
            val newDeleted = state.deletedGameIds + state.games.associate { it.id to now }
            persist(emptyList(), state.settings, deletedGameIds = newDeleted)
            state.copy(
                games = emptyList(),
                deletedGameIds = newDeleted,
                selectedBrandFilter = null,
                selectedTagFilter = null,
                toastMessage = "已清空游戏库"
            )
        }
    }
}
