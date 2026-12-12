package com.gallog.app

import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gallog.app.data.GameEntry
import com.gallog.app.ui.components.AllClearCelebrationOverlay
import com.gallog.app.ui.components.GalLogMotion
import com.gallog.app.ui.components.LocalAnimatedVisibilityScope
import com.gallog.app.ui.components.LocalSharedTransitionScope
import com.gallog.app.ui.screens.AccountImportDialog
import com.gallog.app.ui.screens.AddGameDialog
import com.gallog.app.ui.screens.AnnualReportDialog
import com.gallog.app.ui.screens.DashboardScreen
import com.gallog.app.ui.screens.GameDetailScreen
import com.gallog.app.ui.screens.LibraryScreen
import com.gallog.app.ui.screens.RecommendationPosterDialog
import com.gallog.app.ui.screens.SettingsScreen
import com.gallog.app.ui.theme.GalLogTheme
import com.gallog.app.ui.viewmodel.GalLogViewModel
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableHighRefreshRate()
        enableEdgeToEdge()
        setContent {
            GalLogRoot()
        }
    }

    /**
     * Requests the highest refresh-rate Display.Mode matching the current physical resolution
     * so 90/120/144Hz Android displays run animations without being capped at 60Hz.
     */
    private fun enableHighRefreshRate() {
        runCatching {
            val activeDisplay = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                display
            } else {
                @Suppress("DEPRECATION")
                windowManager.defaultDisplay
            } ?: return
            val currentMode = activeDisplay.mode ?: return
            val bestMode = activeDisplay.supportedModes
                .filter {
                    it.physicalWidth == currentMode.physicalWidth &&
                        it.physicalHeight == currentMode.physicalHeight
                }
                .maxByOrNull { it.refreshRate } ?: return
            if (bestMode.modeId != currentMode.modeId) {
                window.attributes = window.attributes.apply {
                    preferredDisplayModeId = bestMode.modeId
                }
            }
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun GalLogRoot(vm: GalLogViewModel = viewModel()) {
    val uiState by vm.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val activity = LocalContext.current as? ComponentActivity
    val scope = rememberCoroutineScope()

    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 3 })
    var selectedGameId by rememberSaveable { mutableStateOf<String?>(null) }
    var lastViewedGame by remember { mutableStateOf<GameEntry?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var showAccountImportDialog by remember { mutableStateOf(false) }
    var showAnnualReportDialog by remember { mutableStateOf(false) }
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
        if (activeGame != null) {
            lastViewedGame = activeGame
        }

        BackHandler(enabled = activeGame != null) {
            selectedGameId = null
        }

        Box(modifier = Modifier.fillMaxSize()) {
            SharedTransitionLayout(modifier = Modifier.fillMaxSize()) {
                AnimatedContent(
                    targetState = activeGame?.id,
                    transitionSpec = {
                        GalLogMotion.detailContentTransform(openingDetail = targetState != null)
                    },
                    label = "root_detail_transition"
                ) { targetGameId ->
                    CompositionLocalProvider(
                        LocalSharedTransitionScope provides this@SharedTransitionLayout,
                        LocalAnimatedVisibilityScope provides this@AnimatedContent
                    ) {
                        val detailGame = targetGameId?.let { id ->
                            uiState.games.find { it.id == id } ?: lastViewedGame?.takeIf { it.id == id }
                        }
                        if (detailGame != null) {
                            GameDetailScreen(
                                game = detailGame,
                                isEnrichingArtwork = uiState.isEnrichingArtwork,
                                snackbarHostState = snackbarHostState,
                                onBack = { selectedGameId = null },
                                onUpdateGame = { vm.addOrUpdateGame(it) },
                                onUpdateReview = { review -> vm.updateGameReview(detailGame.id, review) },
                                onEnrichArtwork = { vm.enrichGameArtwork(detailGame.id) },
                                onDeleteGame = {
                                    vm.deleteGame(detailGame.id)
                                    selectedGameId = null
                                },
                                onUpdateRouteStatus = { charId, st -> vm.updateRouteStatus(detailGame.id, charId, st) },
                                onToggleFavorite = { charId -> vm.toggleCharacterFavorite(detailGame.id, charId) },
                                onUpdateCharacterNote = { charId, note -> vm.updateCharacterNote(detailGame.id, charId, note) },
                                onUpdateCharacterAvatar = { charId, avatar -> vm.updateCharacterAvatar(detailGame.id, charId, avatar) },
                                onUpdateCharacterCategory = { charId, cat -> vm.updateCharacterCategory(detailGame.id, charId, cat) },
                                onAddCustomCharacter = { name, cv, role, desc, avatar, category ->
                                    vm.addCustomCharacter(detailGame.id, name, cv, role, desc, avatar, category)
                                },
                                onRemoveCharacter = { charId -> vm.removeCharacter(detailGame.id, charId) }
                            )
                        } else {
                            val currentTab = pagerState.currentPage
                            Scaffold(
                                containerColor = MaterialTheme.colorScheme.background,
                                snackbarHost = { SnackbarHost(snackbarHostState) },
                                floatingActionButton = {
                                    AnimatedVisibility(
                                        visible = currentTab == 0 && !uiState.isLoading && !isLibrarySelectionMode,
                                        enter = scaleIn(GalLogMotion.SpatialSpring) + fadeIn(),
                                        exit = scaleOut(GalLogMotion.SpatialSpring) + fadeOut()
                                    ) {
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
                                                onClick = {
                                                    scope.launch {
                                                        pagerState.animateScrollToPage(0, animationSpec = GalLogMotion.PagerSnapSpring)
                                                    }
                                                },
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
                                                onClick = {
                                                    scope.launch {
                                                        pagerState.animateScrollToPage(1, animationSpec = GalLogMotion.PagerSnapSpring)
                                                    }
                                                },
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
                                                onClick = {
                                                    scope.launch {
                                                        pagerState.animateScrollToPage(2, animationSpec = GalLogMotion.PagerSnapSpring)
                                                    }
                                                },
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
                                        HorizontalPager(
                                            state = pagerState,
                                            beyondViewportPageCount = 1,
                                            userScrollEnabled = !isLibrarySelectionMode,
                                            modifier = Modifier.fillMaxSize()
                                        ) { page ->
                                            when (page) {
                                                0 -> LibraryScreen(
                                                    uiState = uiState,
                                                    onStatusFilterChange = { vm.setStatusFilter(it) },
                                                    onBrandFilterChange = { vm.setBrandFilter(it) },
                                                    onWriterFilterChange = { vm.setWriterFilter(it) },
                                                    onArtistFilterChange = { vm.setArtistFilter(it) },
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
                                                    onOpenAnnualReport = { showAnnualReportDialog = true },
                                                    onGameClick = { selectedGameId = it },
                                                    onEnsureBrandProfile = { vm.ensureBrandProfile(it) },
                                                    onRefreshBrandProfile = { vm.ensureBrandProfile(it, forceRefresh = true) }
                                                )

                                                else -> SettingsScreen(
                                                    uiState = uiState,
                                                    onUpdateSettings = { vm.updateSettings(it) },
                                                    onTestWebDav = { vm.testWebDavConnection(it) },
                                                    onSyncWebDav = { mode, cfg -> vm.syncWithWebDav(mode = mode, overrideSettings = cfg) },
                                                    onOpenAccountImport = { showAccountImportDialog = true },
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
                        }
                    }
                }
            }

            // Full-screen non-blocking confetti overlay when any game achieves All-Clear (全线制霸)
            AllClearCelebrationOverlay(triggerKey = uiState.allClearCelebrationTick)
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
                },
                onOpenAccountImport = {
                    showAddDialog = false
                    vm.clearOnlineSearch()
                    showAccountImportDialog = true
                }
            )
        }

        if (showAccountImportDialog) {
            AccountImportDialog(
                uiState = uiState,
                onFetchAccount = { platform, input, token ->
                    vm.fetchExternalAccount(platform, input, token)
                },
                onCommitImport = { ids, updateExisting, enrichCreators, token, done ->
                    vm.commitAccountImport(ids, updateExisting, enrichCreators, token, done)
                },
                onDismiss = {
                    showAccountImportDialog = false
                    vm.clearAccountImport()
                }
            )
        }

        if (showAnnualReportDialog) {
            AnnualReportDialog(
                games = uiState.games,
                nickname = uiState.settings.playerNickname,
                onDismiss = { showAnnualReportDialog = false },
                onShowToast = { vm.showToast(it) }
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
