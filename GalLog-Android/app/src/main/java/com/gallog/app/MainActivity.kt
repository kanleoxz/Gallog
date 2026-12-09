package com.gallog.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gallog.app.ui.screens.AddGameDialog
import com.gallog.app.ui.screens.DashboardScreen
import com.gallog.app.ui.screens.GameDetailScreen
import com.gallog.app.ui.screens.LibraryScreen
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

    var currentTab by remember { mutableIntStateOf(0) }
    var selectedGameId by remember { mutableStateOf<String?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }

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
            GameDetailScreen(
                game = activeGame,
                onBack = { selectedGameId = null },
                onUpdateGame = { vm.addOrUpdateGame(it) },
                onDeleteGame = {
                    vm.deleteGame(activeGame.id)
                    selectedGameId = null
                },
                onUpdateRouteStatus = { charId, st -> vm.updateRouteStatus(activeGame.id, charId, st) },
                onToggleFavorite = { charId -> vm.toggleCharacterFavorite(activeGame.id, charId) },
                onUpdateCharacterNote = { charId, note -> vm.updateCharacterNote(activeGame.id, charId, note) },
                onAddCustomCharacter = { name, cv, role, desc ->
                    vm.addCustomCharacter(activeGame.id, name, cv, role, desc)
                },
                onRemoveCharacter = { charId -> vm.removeCharacter(activeGame.id, charId) }
            )
        } else {
            Scaffold(
                snackbarHost = { SnackbarHost(snackbarHostState) },
                floatingActionButton = {
                    if (currentTab == 0) {
                        FloatingActionButton(onClick = { showAddDialog = true }) {
                            Icon(Icons.Default.Add, contentDescription = "添加游戏")
                        }
                    }
                },
                bottomBar = {
                    NavigationBar {
                        NavigationBarItem(
                            selected = currentTab == 0,
                            onClick = { currentTab = 0 },
                            icon = { Icon(Icons.Default.Book, contentDescription = "游戏库") },
                            label = { Text("游戏库") }
                        )
                        NavigationBarItem(
                            selected = currentTab == 1,
                            onClick = { currentTab = 1 },
                            icon = { Icon(Icons.Default.BarChart, contentDescription = "数据看板") },
                            label = { Text("数据看板") }
                        )
                        NavigationBarItem(
                            selected = currentTab == 2,
                            onClick = { currentTab = 2 },
                            icon = { Icon(Icons.Default.Settings, contentDescription = "备份与设置") },
                            label = { Text("备份设置") }
                        )
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    when (currentTab) {
                        0 -> LibraryScreen(
                            uiState = uiState,
                            onStatusFilterChange = { vm.setStatusFilter(it) },
                            onTagFilterChange = { vm.setTagFilter(it) },
                            onSearchQueryChange = { vm.setSearchQuery(it) },
                            onSortOptionChange = { vm.setSortOption(it) },
                            onGameClick = { selectedGameId = it },
                            onOpenAddDialog = { showAddDialog = true }
                        )

                        1 -> DashboardScreen(uiState = uiState)

                        2 -> SettingsScreen(
                            uiState = uiState,
                            onUpdateSettings = { vm.updateSettings(it) },
                            onBuildBackupJson = { vm.buildBackupJson() },
                            onBuildCsvText = { vm.buildCsvText() },
                            onImportBackupJson = { raw, merge -> vm.importBackupJson(raw, merge) },
                            onShowToast = { vm.showToast(it) },
                            onClearAll = { vm.clearAllGames() }
                        )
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
    }
}
