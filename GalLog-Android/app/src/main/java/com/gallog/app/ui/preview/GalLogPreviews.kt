package com.gallog.app.ui.preview

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.tooling.preview.Preview
import com.gallog.app.data.AppSettings
import com.gallog.app.data.LocalRepository
import com.gallog.app.ui.screens.DashboardScreen
import com.gallog.app.ui.screens.GameDetailScreen
import com.gallog.app.ui.screens.LibraryScreen
import com.gallog.app.ui.screens.SettingsScreen
import com.gallog.app.ui.theme.GalLogTheme
import com.gallog.app.ui.viewmodel.GalLogUiState
import java.io.File

private fun previewUiState(darkTheme: Boolean = false): GalLogUiState {
    val samples = LocalRepository(File(".")).createSampleGamesList()
    return GalLogUiState(
        isLoading = false,
        games = samples,
        settings = AppSettings(darkTheme = darkTheme, playerNickname = "kanleoxz")
    )
}

@Preview(name = "Library Light", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
fun LibraryScreenLightPreview() {
    GalLogTheme(darkTheme = false) {
        LibraryScreen(
            uiState = previewUiState(darkTheme = false),
            onStatusFilterChange = {},
            onTagFilterChange = {},
            onSearchQueryChange = {},
            onSortOptionChange = {},
            onResetFilters = {},
            onGameClick = {},
            onOpenAddDialog = {}
        )
    }
}

@Preview(name = "Library Dark", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
fun LibraryScreenDarkPreview() {
    GalLogTheme(darkTheme = true) {
        LibraryScreen(
            uiState = previewUiState(darkTheme = true),
            onStatusFilterChange = {},
            onTagFilterChange = {},
            onSearchQueryChange = {},
            onSortOptionChange = {},
            onResetFilters = {},
            onGameClick = {},
            onOpenAddDialog = {}
        )
    }
}

@Preview(name = "Dashboard Light", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
fun DashboardScreenLightPreview() {
    GalLogTheme(darkTheme = false) {
        DashboardScreen(
            uiState = previewUiState(darkTheme = false),
            onShowToast = {}
        )
    }
}

@Preview(name = "Game Detail Light", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
fun GameDetailScreenLightPreview() {
    val state = previewUiState(darkTheme = false)
    val snackbarHostState = remember { SnackbarHostState() }
    GalLogTheme(darkTheme = false) {
        GameDetailScreen(
            game = state.games[1],
            isEnrichingArtwork = false,
            snackbarHostState = snackbarHostState,
            onBack = {},
            onUpdateGame = {},
            onUpdateReview = {},
            onEnrichArtwork = {},
            onDeleteGame = {},
            onUpdateRouteStatus = { _, _ -> },
            onToggleFavorite = {},
            onUpdateCharacterNote = { _, _ -> },
            onUpdateCharacterAvatar = { _, _ -> },
            onUpdateCharacterCategory = { _, _ -> },
            onAddCustomCharacter = { _, _, _, _, _, _ -> },
            onRemoveCharacter = {}
        )
    }
}

@Preview(name = "Settings Light", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
fun SettingsScreenLightPreview() {
    GalLogTheme(darkTheme = false) {
        SettingsScreen(
            uiState = previewUiState(darkTheme = false),
            onUpdateSettings = {},
            onBuildBackupJson = { "{}" },
            onBuildCsvText = { "" },
            onImportBackupJson = { _, _ -> },
            onRestoreSamples = {},
            onShowToast = {},
            onClearAll = {}
        )
    }
}
