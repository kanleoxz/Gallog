package com.gallog.desktop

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
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.gallog.app.data.GameStatus
import com.gallog.app.ui.screens.AddGameDialog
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
import com.gallog.desktop.platform.DesktopImageLoader
import java.awt.Dimension
import java.util.Locale

fun main() = application {
    val vm = remember { GalLogViewModel() }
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

    var currentTab by remember { mutableIntStateOf(0) }
    var selectedGameId by remember { mutableStateOf<String?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var recommendationInitialIds by remember { mutableStateOf<Set<String>?>(null) }

    Window(
        onCloseRequest = {
            vm.flushAndDispose()
            exitApplication()
        },
        state = windowState,
        title = "GalLog · Galgame 游玩进度管理",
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

        DisposableEffect(Unit) {
            onDispose { vm.flushAndDispose() }
        }

        GalLogDesktopRoot(
            vm = vm,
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

@Composable
private fun GalLogDesktopRoot(
    vm: GalLogViewModel,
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

    LaunchedEffect(uiState.toastMessage) {
        val msg = uiState.toastMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            vm.consumeToast()
        }
    }

    GalLogTheme(darkTheme = uiState.settings.darkTheme) {
        val activeGame = selectedGameId?.let { id -> uiState.games.find { it.id == id } }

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
                onSelectTab = onTabChange,
                onOpenAdd = { onShowAddDialogChange(true) },
                onToggleTheme = { vm.toggleDarkTheme() }
            )

            VerticalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)

            // Main Content Pane
            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                if (activeGame != null) {
                    GameDetailScreen(
                        game = activeGame,
                        isEnrichingArtwork = uiState.isEnrichingArtwork,
                        snackbarHostState = snackbarHostState,
                        onShowToast = { vm.showToast(it) },
                        onBack = { onSelectedGameChange(null) },
                        onUpdateGame = { vm.addOrUpdateGame(it) },
                        onUpdateReview = { review -> vm.updateGameReview(activeGame.id, review) },
                        onEnrichArtwork = { vm.enrichGameArtwork(activeGame.id) },
                        onDeleteGame = {
                            vm.deleteGame(activeGame.id)
                            onSelectedGameChange(null)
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
                                        onOpenRecommendPoster = { preselected -> onRecommendationIdsChange(preselected) }
                                    )

                                    1 -> DashboardScreen(
                                        uiState = uiState,
                                        onShowToast = { vm.showToast(it) },
                                        onOpenRecommendPoster = { onRecommendationIdsChange(emptySet()) },
                                        onGameClick = { onSelectedGameChange(it) },
                                        onEnsureBrandProfile = { vm.ensureBrandProfile(it) },
                                        onRefreshBrandProfile = { vm.ensureBrandProfile(it, forceRefresh = true) }
                                    )

                                    2 -> SettingsScreen(
                                        uiState = uiState,
                                        onUpdateSettings = { vm.updateSettings(it) },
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
                }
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
    onSelectTab: (Int) -> Unit,
    onOpenAdd: () -> Unit,
    onToggleTheme: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .width(216.dp)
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
                    text = "Windows 桌面版 · v1.3.0",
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
                    label = "设置与备份",
                    selected = currentTab == 2,
                    icon = if (currentTab == 2) Icons.Rounded.Settings else Icons.Outlined.Settings,
                    onClick = { onSelectTab(2) }
                )
            }

            // Footer: Mini Stats + Theme Toggle
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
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
                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
