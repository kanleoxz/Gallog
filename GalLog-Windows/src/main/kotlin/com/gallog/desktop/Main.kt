package com.gallog.desktop

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Notification
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberTrayState
import androidx.compose.ui.window.rememberWindowState
import com.gallog.app.data.GameDomainLogic
import com.gallog.app.data.GameEntry
import com.gallog.app.data.GameStatus
import com.gallog.app.data.WebDavSyncMode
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
import com.gallog.app.ui.theme.GoogleAmber
import com.gallog.app.ui.theme.GoogleBlue
import com.gallog.app.ui.theme.GoogleGreen
import com.gallog.app.ui.theme.GoogleRed
import com.gallog.app.ui.viewmodel.GalLogViewModel
import com.gallog.desktop.platform.ActiveTrackingSession
import com.gallog.desktop.platform.DesktopImageLoader
import java.awt.Dimension
import java.awt.SystemTray
import java.util.Locale

fun main() = application {
    val vm = remember { GalLogViewModel() }
    val uiState by vm.uiState.collectAsState()
    val activeTrackingSession by vm.activeTrackingSession.collectAsState()

    val windowState = rememberWindowState(
        size = DpSize(1280.dp, 840.dp),
        position = WindowPosition(Alignment.Center)
    )
    val appIconPainter = remember {
        runCatching {
            val stream = Thread.currentThread().contextClassLoader.getResourceAsStream("icon.png")
            stream?.use { bytes ->
                DesktopImageLoader.decodeToComposeImageBitmap(bytes.readBytes())?.let { BitmapPainter(it) }
            }
        }.getOrNull()
    }

    var windowVisible by remember { mutableStateOf(true) }
    var hasNotifiedTray by remember { mutableStateOf(false) }
    var currentTab by remember { mutableIntStateOf(0) }
    var selectedGameId by remember { mutableStateOf<String?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var recommendationInitialIds by remember { mutableStateOf<Set<String>?>(null) }

    val traySupported = remember { runCatching { SystemTray.isSupported() }.getOrDefault(false) }
    val trayState = rememberTrayState()

    val quitApplication: () -> Unit = {
        vm.flushAndDispose()
        exitApplication()
    }

    if (traySupported && appIconPainter != null) {
        val trayTooltip = activeTrackingSession?.let { s ->
            "GalLog · 正在计时：${s.gameTitle} (${GameDomainLogic.formatTimerClock(s.displayElapsedSeconds)})"
        } ?: "GalLog · Galgame 游玩进度管理"

        Tray(
            state = trayState,
            icon = appIconPainter,
            tooltip = trayTooltip,
            onAction = {
                windowVisible = true
                windowState.isMinimized = false
            },
            menu = {
                activeTrackingSession?.let { s ->
                    Item(
                        text = "正在计时：${s.gameTitle} (${GameDomainLogic.formatTimerClock(s.displayElapsedSeconds)})",
                        onClick = {
                            selectedGameId = s.gameId
                            windowVisible = true
                            windowState.isMinimized = false
                        }
                    )
                    Item(
                        text = "结束并保存当前计时",
                        onClick = { vm.stopAndSaveTimer() }
                    )
                    Separator()
                }
                Item(
                    text = "显示 GalLog 主窗口",
                    onClick = {
                        windowVisible = true
                        windowState.isMinimized = false
                    }
                )
                if (uiState.settings.isWebDavConfigured) {
                    Item(
                        text = if (uiState.isSyncingWebDav) "正在 WebDAV 同步..." else "立即 WebDAV 云同步",
                        enabled = !uiState.isSyncingWebDav,
                        onClick = { vm.syncWithWebDav(WebDavSyncMode.SMART_MERGE) }
                    )
                }
                Separator()
                Item(
                    text = "完全退出 GalLog",
                    onClick = quitApplication
                )
            }
        )
    }

    Window(
        onCloseRequest = {
            if (traySupported && appIconPainter != null && uiState.settings.minimizeToTray) {
                windowVisible = false
                if (!hasNotifiedTray) {
                    hasNotifiedTray = true
                    trayState.sendNotification(
                        Notification(
                            title = "GalLog 已最小化到系统托盘",
                            message = "后台将继续自动监测已绑定游戏的游玩时长，右键托盘图标可完全退出。"
                        )
                    )
                }
            } else {
                quitApplication()
            }
        },
        visible = windowVisible,
        state = windowState,
        title = activeTrackingSession?.let { s ->
            "GalLog · 正在游玩《${s.gameTitle}》 ${GameDomainLogic.formatTimerClock(s.displayElapsedSeconds)}"
        } ?: "GalLog · Galgame 游玩进度管理",
        icon = appIconPainter,
        onPreviewKeyEvent = { event ->
            if (event.type == KeyEventType.KeyDown) {
                when {
                    event.isCtrlPressed && event.key == Key.N -> {
                        showAddDialog = true
                        true
                    }
                    event.isCtrlPressed && event.key == Key.R -> {
                        if (vm.uiState.value.games.isNotEmpty()) {
                            recommendationInitialIds = emptySet()
                        }
                        true
                    }
                    event.key == Key.Escape && selectedGameId != null && !showAddDialog && recommendationInitialIds == null -> {
                        selectedGameId = null
                        true
                    }
                    else -> false
                }
            } else {
                false
            }
        }
    ) {
        LaunchedEffect(Unit) {
            window.minimumSize = Dimension(920, 620)
        }

        LaunchedEffect(windowVisible) {
            if (windowVisible) {
                window.toFront()
            }
        }

        DisposableEffect(Unit) {
            onDispose { vm.flushAndDispose() }
        }

        GalLogDesktopRoot(
            vm = vm,
            activeTrackingSession = activeTrackingSession,
            currentTab = currentTab,
            onTabChange = { tab ->
                currentTab = tab
                selectedGameId = null
            },
            selectedGameId = selectedGameId,
            onSelectedGameChange = { selectedGameId = it },
            showAddDialog = showAddDialog,
            onShowAddDialogChange = { showAddDialog = it },
            recommendationInitialIds = recommendationInitialIds,
            onRecommendationIdsChange = { recommendationInitialIds = it }
        )
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun GalLogDesktopRoot(
    vm: GalLogViewModel,
    activeTrackingSession: ActiveTrackingSession?,
    currentTab: Int,
    onTabChange: (Int) -> Unit,
    selectedGameId: String?,
    onSelectedGameChange: (String?) -> Unit,
    showAddDialog: Boolean,
    onShowAddDialogChange: (Boolean) -> Unit,
    recommendationInitialIds: Set<String>?,
    onRecommendationIdsChange: (Set<String>?) -> Unit
) {
    val uiState by vm.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    var lastViewedGame by remember { mutableStateOf<GameEntry?>(null) }
    var showAccountImportDialog by remember { mutableStateOf(false) }
    var showAnnualReportDialog by remember { mutableStateOf(false) }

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

        Box(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
            ) {
                // Persistent Left Desktop Sidebar
                DesktopSidebar(
                    currentTab = currentTab,
                    darkTheme = uiState.settings.darkTheme,
                    totalGames = uiState.games.size,
                    clearedGames = uiState.games.count { it.status == GameStatus.CLEARED || it.status == GameStatus.ALL_CLEAR },
                    totalHours = uiState.games.sumOf { it.playHours.toDouble() },
                    activeSession = activeTrackingSession,
                    isWebDavConfigured = uiState.settings.isWebDavConfigured,
                    isSyncingWebDav = uiState.isSyncingWebDav,
                    onSelectTab = onTabChange,
                    onOpenAdd = { onShowAddDialogChange(true) },
                    onOpenTrackedGame = { gameId -> onSelectedGameChange(gameId) },
                    onToggleTimerPause = { vm.toggleTimerPause() },
                    onStopAndSaveTimer = { vm.stopAndSaveTimer() },
                    onDiscardTimer = { vm.discardTimer() },
                    onQuickCloudSync = { vm.syncWithWebDav(WebDavSyncMode.SMART_MERGE) },
                    onToggleTheme = { vm.toggleDarkTheme() }
                )

                VerticalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)

                // Main Content Pane with SharedTransition cover morph + Telegram spring animations
                SharedTransitionLayout(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    AnimatedContent(
                        targetState = activeGame?.id,
                        transitionSpec = {
                            GalLogMotion.detailContentTransform(openingDetail = targetState != null)
                        },
                        label = "desktop_detail_transition"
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
                                    activeTrackingSession = activeTrackingSession,
                                    snackbarHostState = snackbarHostState,
                                    onShowToast = { vm.showToast(it) },
                                    onBack = { onSelectedGameChange(null) },
                                    onUpdateGame = { vm.addOrUpdateGame(it) },
                                    onUpdateReview = { review -> vm.updateGameReview(detailGame.id, review) },
                                    onEnrichArtwork = { vm.enrichGameArtwork(detailGame.id) },
                                    onDeleteGame = {
                                        vm.deleteGame(detailGame.id)
                                        onSelectedGameChange(null)
                                    },
                                    onBindExecutable = { exe, proc, args ->
                                        vm.bindGameExecutable(detailGame.id, exe, proc, args)
                                    },
                                    onLaunchGame = { vm.launchTrackedGame(detailGame.id) },
                                    onStartManualTimer = { vm.startManualTimer(detailGame.id) },
                                    onToggleTimerPause = { vm.toggleTimerPause() },
                                    onStopAndSaveTimer = { vm.stopAndSaveTimer() },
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
                                Scaffold(
                                    containerColor = MaterialTheme.colorScheme.background,
                                    snackbarHost = { SnackbarHost(snackbarHostState) }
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
                                            AnimatedContent(
                                                targetState = currentTab,
                                                transitionSpec = {
                                                    GalLogMotion.tabContentTransform(forward = targetState >= initialState)
                                                },
                                                label = "desktop_tab_transition"
                                            ) { tab ->
                                                when (tab) {
                                                    0 -> LibraryScreen(
                                                        uiState = uiState,
                                                        activeTrackingSession = activeTrackingSession,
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
                                                        onGameClick = { onSelectedGameChange(it) },
                                                        onOpenAddDialog = { onShowAddDialogChange(true) },
                                                        onUpdateGame = { updated ->
                                                            vm.addOrUpdateGame(updated)
                                                            vm.showToast("已保存「${updated.title}」")
                                                        },
                                                        onQuickStatusChange = { gameId, status -> vm.updateGameStatus(gameId, status) },
                                                        onEnrichArtwork = { gameId -> vm.enrichGameArtwork(gameId) },
                                                        onDeleteGame = { gameId -> vm.deleteGame(gameId) },
                                                        onBatchUpdateStatus = { ids, status -> vm.batchUpdateGameStatus(ids, status) },
                                                        onBatchDelete = { ids -> vm.batchDeleteGames(ids) },
                                                        onOpenRecommendPoster = { preselected -> onRecommendationIdsChange(preselected) },
                                                        onBindExecutable = { gameId, exe, proc, args ->
                                                            vm.bindGameExecutable(gameId, exe, proc, args)
                                                        },
                                                        onLaunchGame = { gameId -> vm.launchTrackedGame(gameId) },
                                                        onStartManualTimer = { gameId -> vm.startManualTimer(gameId) }
                                                    )

                                                    1 -> DashboardScreen(
                                                        uiState = uiState,
                                                        onShowToast = { vm.showToast(it) },
                                                        onOpenRecommendPoster = { onRecommendationIdsChange(emptySet()) },
                                                        onOpenAnnualReport = { showAnnualReportDialog = true },
                                                        onGameClick = { onSelectedGameChange(it) },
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
            }

            AllClearCelebrationOverlay(triggerKey = uiState.allClearCelebrationTick)
        }

        if (showAddDialog) {
            AddGameDialog(
                uiState = uiState,
                onDismiss = {
                    onShowAddDialogChange(false)
                    vm.clearOnlineSearch()
                },
                onSearchOnline = { query, mode -> vm.searchOnline(query, mode) },
                onSelectCandidate = { candidate ->
                    vm.importCandidate(candidate) { newId ->
                        onShowAddDialogChange(false)
                        onSelectedGameChange(newId)
                    }
                },
                onAddManual = { title, brand, tags ->
                    vm.addManualGame(title, brand, tags) { newId ->
                        onShowAddDialogChange(false)
                        onSelectedGameChange(newId)
                    }
                },
                onOpenAccountImport = {
                    onShowAddDialogChange(false)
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
                onDismiss = { onRecommendationIdsChange(null) },
                onShowToast = { vm.showToast(it) }
            )
        }
    }
}

@Composable
private fun DesktopSidebar(
    currentTab: Int,
    darkTheme: Boolean,
    totalGames: Int,
    clearedGames: Int,
    totalHours: Double,
    activeSession: ActiveTrackingSession?,
    isWebDavConfigured: Boolean,
    isSyncingWebDav: Boolean,
    onSelectTab: (Int) -> Unit,
    onOpenAdd: () -> Unit,
    onOpenTrackedGame: (String) -> Unit,
    onToggleTimerPause: () -> Unit,
    onStopAndSaveTimer: () -> Unit,
    onDiscardTimer: () -> Unit,
    onQuickCloudSync: () -> Unit,
    onToggleTheme: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .width(224.dp)
            .fillMaxHeight()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                // Brand Header
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 6.dp)
                ) {
                    Text(
                        text = "GalLog",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(GoogleBlue, GoogleRed, GoogleAmber, GoogleGreen).forEach { c ->
                            Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(c)
                            )
                        }
                    }
                }
                Text(
                    text = "Windows 桌面版 · v${com.gallog.app.data.GALLOG_VERSION}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 6.dp, top = 2.dp)
                )

                Spacer(modifier = Modifier.height(18.dp))

                // Primary Add CTA
                Button(
                    onClick = onOpenAdd,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("添加作品", fontWeight = FontWeight.SemiBold)
                }

                Spacer(modifier = Modifier.height(18.dp))

                // Navigation Items
                SidebarNavItem(
                    label = "作品库",
                    selected = currentTab == 0,
                    icon = if (currentTab == 0) Icons.Rounded.AutoStories else Icons.Outlined.AutoStories,
                    onClick = { onSelectTab(0) }
                )
                Spacer(modifier = Modifier.height(4.dp))
                SidebarNavItem(
                    label = "数据统计",
                    selected = currentTab == 1,
                    icon = if (currentTab == 1) Icons.Rounded.BarChart else Icons.Outlined.BarChart,
                    onClick = { onSelectTab(1) }
                )
                Spacer(modifier = Modifier.height(4.dp))
                SidebarNavItem(
                    label = "设置与同步",
                    selected = currentTab == 2,
                    icon = if (currentTab == 2) Icons.Rounded.Settings else Icons.Outlined.Settings,
                    onClick = { onSelectTab(2) }
                )
            }

            // Footer: Live Tracking Banner + Stats + Quick Cloud Sync + Theme Toggle
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AnimatedVisibility(
                    visible = activeSession != null,
                    enter = expandVertically() + fadeIn(tween(220)),
                    exit = shrinkVertically() + fadeOut(tween(180))
                ) {
                    activeSession?.let { session ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = GoogleGreen.copy(alpha = 0.11f),
                        border = BorderStroke(1.dp, GoogleGreen.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = if (session.isPaused) "计时已暂停" else "● 正在游玩",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = GoogleGreen
                                )
                                Text(
                                    text = GameDomainLogic.formatTimerClock(session.displayElapsedSeconds),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Text(
                                text = session.gameTitle,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.clickable { onOpenTrackedGame(session.gameId) }
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(onClick = onToggleTimerPause, modifier = Modifier.size(28.dp)) {
                                    Icon(
                                        imageVector = if (session.isPaused) Icons.Outlined.PlayArrow else Icons.Outlined.Pause,
                                        contentDescription = if (session.isPaused) "继续" else "暂停",
                                        tint = GoogleGreen,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                IconButton(onClick = onStopAndSaveTimer, modifier = Modifier.size(28.dp)) {
                                    Icon(
                                        imageVector = Icons.Outlined.Stop,
                                        contentDescription = "结束并保存",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                IconButton(onClick = onDiscardTimer, modifier = Modifier.size(28.dp)) {
                                    Icon(
                                        imageVector = Icons.Outlined.Close,
                                        contentDescription = "放弃本次计时",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                        }
                    }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "个人推图概览",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "收录 $totalGames 部 · 已通 $clearedGames 部",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "累计 ${String.format(Locale.US, "%.1f", totalHours)} 小时",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (isWebDavConfigured) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(enabled = !isSyncingWebDav, onClick = onQuickCloudSync)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (isSyncingWebDav) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(
                                    imageVector = Icons.Outlined.Sync,
                                    contentDescription = "云同步",
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = if (isSyncingWebDav) "正在 WebDAV 同步..." else "立即云同步",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color.Transparent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onToggleTheme)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (darkTheme) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                            contentDescription = "切换主题",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = if (darkTheme) "切换浅色模式" else "切换深色模式",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                Text(
                    text = "快捷键：Ctrl+N 添加 · Ctrl+R 推荐图",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 6.dp)
                )
            }
        }
    }
}

@Composable
private fun SidebarNavItem(
    label: String,
    selected: Boolean,
    icon: ImageVector,
    onClick: () -> Unit
) {
    val bgColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        animationSpec = tween(180),
        label = "nav_bg"
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
        animationSpec = tween(180),
        label = "nav_content"
    )
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = bgColor,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = contentColor
            )
        }
    }
}
