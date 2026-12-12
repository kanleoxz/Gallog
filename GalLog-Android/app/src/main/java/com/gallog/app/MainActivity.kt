package com.gallog.app

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gallog.app.ui.screens.AddGameDialog
import com.gallog.app.ui.screens.DashboardScreen
import com.gallog.app.ui.screens.GameDetailScreen
import com.gallog.app.ui.screens.LibraryScreen
import com.gallog.app.ui.screens.RecommendationPosterDialog
import com.gallog.app.ui.screens.SettingsScreen
import com.gallog.app.ui.theme.GalLogTheme
import com.gallog.app.ui.viewmodel.GalLogViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            GalLogRoot()
        }
    }
}

@Composable
private fun GalLogRoot(vm: GalLogViewModel = viewModel()) {
    val uiState by vm.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val activity = LocalContext.current as? ComponentActivity

    var currentTab by rememberSaveable { mutableIntStateOf(0) }
    var selectedGameId by rememberSaveable { mutableStateOf<String?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var isLibrarySelectionMode by remember { mutableStateOf(false) }
    var recommendationInitialIds by remember { mutableStateOf<Set<String>?>(null) }

    LaunchedEffect(uiState.settings.darkTheme) {
        val style = if (uiState.settings.darkTheme) {
            SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        } else {
            SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
        }
        activity?.enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }

    LaunchedEffect(uiState.toastMessage) {
        val msg = uiState.toastMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            vm.consumeToast()
        }
    }

    GalLogTheme(darkTheme = uiState.settings.darkTheme) {
        val activeGame = selectedGameId?.let { id -> uiState.games.find { it.id == id } }

        BackHandler(enabled = activeGame != null) {
            selectedGameId = null
        }

        if (activeGame != null) {
            GameDetailScreen(
                game = activeGame,
                isEnrichingArtwork = uiState.isEnrichingArtwork,
                snackbarHostState = snackbarHostState,
                onBack = { selectedGameId = null },
                onUpdateGame = { vm.addOrUpdateGame(it) },
                onUpdateReview = { review -> vm.updateGameReview(activeGame.id, review) },
                onEnrichArtwork = { vm.enrichGameArtwork(activeGame.id) },
                onDeleteGame = {
                    vm.deleteGame(activeGame.id)
                    selectedGameId = null
                },
                onUpdateRouteStatus = { charId, st -> vm.updateRouteStatus(activeGame.id, charId, st) },
                onToggleFavorite = { charId -> vm.toggleCharacterFavorite(activeGame.id, charId) },
                onUpdateCharacterNote = { charId, note -> vm.updateCharacterNote(activeGame.id, charId, note) },
                onUpdateCharacterAvatar = { charId, avatar -> vm.updateCharacterAvatar(activeGame.id, charId, avatar) },
                onUpdateCharacterCategory = { charId, cat -> vm.updateCharacterCategory(activeGame.id, charId, cat) },
                onAddCustomCharacter = { name, cv, role, desc, avatar, category ->
                    vm.addCustomCharacter(activeGame.id, name, cv, role, desc, avatar, category)
                },
                onRemoveCharacter = { charId -> vm.removeCharacter(activeGame.id, charId) }
            )
        } else {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                floatingActionButton = {
                    if (currentTab == 0 && !uiState.isLoading && !isLibrarySelectionMode) {
                        ExtendedFloatingActionButton(
                            onClick = { showAddDialog = true },
                            icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                            text = { Text("添加作品", fontWeight = FontWeight.Medium) },
                            shape = RoundedCornerShape(16.dp),
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 2.dp)
                        )
                    }
                },
                bottomBar = {
                    Column {
                        HorizontalDivider(
                            thickness = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant
                        )
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            tonalElevation = 0.dp
                        ) {
                            val itemColors = NavigationBarItemDefaults.colors(
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                selectedTextColor = MaterialTheme.colorScheme.onSurface,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            NavigationBarItem(
                                selected = currentTab == 0,
                                onClick = { currentTab = 0 },
                                colors = itemColors,
                                icon = {
                                    Icon(
                                        imageVector = if (currentTab == 0) Icons.Rounded.AutoStories else Icons.Outlined.AutoStories,
                                        contentDescription = "作品库"
                                    )
                                },
                                label = { Text("作品库") }
                            )
                            NavigationBarItem(
                                selected = currentTab == 1,
                                onClick = { currentTab = 1 },
                                colors = itemColors,
                                icon = {
                                    Icon(
                                        imageVector = if (currentTab == 1) Icons.Rounded.BarChart else Icons.Outlined.BarChart,
                                        contentDescription = "数据"
                                    )
                                },
                                label = { Text("数据") }
                            )
                            NavigationBarItem(
                                selected = currentTab == 2,
                                onClick = { currentTab = 2 },
                                colors = itemColors,
                                icon = {
                                    Icon(
                                        imageVector = if (currentTab == 2) Icons.Rounded.Settings else Icons.Outlined.Settings,
                                        contentDescription = "设置"
                                    )
                                },
                                label = { Text("设置") }
                            )
                        }
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (uiState.isLoading) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator()
                        }
                    } else {
                        when (currentTab) {
                            0 -> LibraryScreen(
                                uiState = uiState,
                                onStatusFilterChange = { vm.setStatusFilter(it) },
                                onBrandFilterChange = { vm.setBrandFilter(it) },
                                onToggleGroupByBrand = { vm.toggleGroupByBrand() },
                                onEnsureBrandProfile = { vm.ensureBrandProfile(it) },
                                onRefreshBrandProfile = { vm.ensureBrandProfile(it, forceRefresh = true) },
                                onTagFilterChange = { vm.setTagFilter(it) },
                                onSearchQueryChange = { vm.setSearchQuery(it) },
                                onSortOptionChange = { vm.setSortOption(it) },
                                onResetFilters = { vm.resetFilters() },
                                onGameClick = { selectedGameId = it },
                                onOpenAddDialog = { showAddDialog = true },
                                onUpdateGame = { updated ->
                                    vm.addOrUpdateGame(updated)
                                    vm.showToast("已保存「${updated.title}」")
                                },
                                onQuickStatusChange = { gameId, status -> vm.updateGameStatus(gameId, status) },
                                onEnrichArtwork = { gameId -> vm.enrichGameArtwork(gameId) },
                                onDeleteGame = { gameId -> vm.deleteGame(gameId) },
                                onBatchUpdateStatus = { ids, status -> vm.batchUpdateGameStatus(ids, status) },
                                onBatchDelete = { ids -> vm.batchDeleteGames(ids) },
                                onSelectionModeChange = { active -> isLibrarySelectionMode = active },
                                onOpenRecommendPoster = { preselected -> recommendationInitialIds = preselected }
                            )

                            1 -> DashboardScreen(
                                uiState = uiState,
                                onShowToast = { vm.showToast(it) },
                                onOpenRecommendPoster = { recommendationInitialIds = emptySet() },
                                onGameClick = { selectedGameId = it },
                                onEnsureBrandProfile = { vm.ensureBrandProfile(it) },
                                onRefreshBrandProfile = { vm.ensureBrandProfile(it, forceRefresh = true) }
                            )

                            2 -> SettingsScreen(
                                uiState = uiState,
                                onUpdateSettings = { vm.updateSettings(it) },
                                onTestWebDav = { vm.testWebDavConnection(it) },
                                onSyncWebDav = { mode, cfg -> vm.syncWithWebDav(mode = mode, overrideSettings = cfg) },
                                onBuildBackupJson = { vm.buildBackupJson() },
                                onBuildCsvText = { vm.buildCsvText() },
                                onImportBackupJson = { raw, merge -> vm.importBackupJson(raw, merge) },
                                onRestoreSamples = { vm.restoreSampleGames() },
                                onShowToast = { vm.showToast(it) },
                                onClearAll = { vm.clearAllGames() }
                            )
                        }
                    }
                }
            }
        }

        if (showAddDialog) {
            AddGameDialog(
                uiState = uiState,
                onDismiss = {
                    showAddDialog = false
                    vm.clearOnlineSearch()
                },
                onSearchOnline = { query, mode -> vm.searchOnline(query, mode) },
                onSelectCandidate = { candidate ->
                    vm.importCandidate(candidate) { newId ->
                        showAddDialog = false
                        selectedGameId = newId
                    }
                },
                onAddManual = { title, brand, tags ->
                    vm.addManualGame(title, brand, tags) { newId ->
                        showAddDialog = false
                        selectedGameId = newId
                    }
                }
            )
        }

        recommendationInitialIds?.let { preselected ->
            RecommendationPosterDialog(
                games = uiState.games,
                nickname = uiState.settings.playerNickname,
                initialSelectedIds = preselected,
                onDismiss = { recommendationInitialIds = null },
                onShowToast = { vm.showToast(it) }
            )
        }
    }
}
