package com.gallog.app.ui.viewmodel

import com.gallog.app.data.AccountImportFetchResult
import com.gallog.app.data.AppSettings
import com.gallog.app.data.BrandProfile
import com.gallog.app.data.GameEntry
import com.gallog.app.data.GameStatus
import com.gallog.app.data.SearchCandidate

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
