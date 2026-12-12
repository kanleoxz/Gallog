package com.gallog.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.PointerMatcher
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.onClick
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Business
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.ViewAgenda
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gallog.app.data.GameDomainLogic
import com.gallog.app.data.GameEntry
import com.gallog.app.data.GameStatus
import com.gallog.app.data.RouteStatus
import com.gallog.app.ui.components.AnimatedRouteProgressBar
import com.gallog.app.ui.components.BindGameExecutableDialog
import com.gallog.app.ui.components.BrandProfileCard
import com.gallog.app.ui.components.EditGameInfoDialog
import com.gallog.app.ui.components.GalLogImage
import com.gallog.app.ui.components.GalLogMotion
import com.gallog.app.ui.components.bouncyScale
import com.gallog.app.ui.components.galLogSharedCover
import com.gallog.app.ui.theme.GoogleAmber
import com.gallog.app.ui.theme.GoogleGreen
import com.gallog.app.ui.theme.GoogleRed
import com.gallog.app.ui.viewmodel.GalLogUiState
import com.gallog.app.ui.viewmodel.SortOption
import com.gallog.desktop.platform.ActiveTrackingSession
import java.util.Locale

@Composable
fun LibraryScreen(
    uiState: GalLogUiState,
    activeTrackingSession: ActiveTrackingSession? = null,
    onStatusFilterChange: (GameStatus?) -> Unit,
    onBrandFilterChange: (String?) -> Unit = {},
    onWriterFilterChange: (String?) -> Unit = {},
    onArtistFilterChange: (String?) -> Unit = {},
    onToggleGroupByBrand: () -> Unit = {},
    onEnsureBrandProfile: (String) -> Unit = {},
    onRefreshBrandProfile: (String) -> Unit = {},
    onTagFilterChange: (String?) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSortOptionChange: (SortOption) -> Unit,
    onResetFilters: () -> Unit,
    onGameClick: (String) -> Unit,
    onOpenAddDialog: () -> Unit,
    onUpdateGame: (GameEntry) -> Unit = {},
    onQuickStatusChange: (String, GameStatus) -> Unit = { _, _ -> },
    onEnrichArtwork: (String) -> Unit = {},
    onDeleteGame: (String) -> Unit = {},
    onBatchUpdateStatus: (Set<String>, GameStatus) -> Unit = { _, _ -> },
    onBatchDelete: (Set<String>) -> Unit = {},
    onSelectionModeChange: (Boolean) -> Unit = {},
    onOpenRecommendPoster: (Set<String>) -> Unit = {},
    onBindExecutable: (String, String, String, String) -> Unit = { _, _, _, _ -> },
    onLaunchGame: (String) -> Unit = {},
    onStartManualTimer: (String) -> Unit = {}
) {
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var useGridLayout by remember { mutableStateOf(true) }
    var showCreatorsRow by remember { mutableStateOf(false) }

    var editingGame by remember { mutableStateOf<GameEntry?>(null) }
    var bindingGame by remember { mutableStateOf<GameEntry?>(null) }
    var deleteConfirmGame by remember { mutableStateOf<GameEntry?>(null) }

    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var forceMultiSelect by remember { mutableStateOf(false) }
    var batchStatusMenuExpanded by remember { mutableStateOf(false) }
    var showBatchDeleteConfirm by remember { mutableStateOf(false) }

    val isMultiSelectMode = forceMultiSelect || selectedIds.isNotEmpty()

    LaunchedEffect(uiState.games) {
        if (selectedIds.isNotEmpty()) {
            val validIds = uiState.games.map { it.id }.toSet()
            val pruned = selectedIds.intersect(validIds)
            if (pruned.size != selectedIds.size) {
                selectedIds = pruned
            }
        }
    }

    LaunchedEffect(isMultiSelectMode) {
        onSelectionModeChange(isMultiSelectMode)
    }

    DisposableEffect(Unit) {
        onDispose { onSelectionModeChange(false) }
    }

    val exitMultiSelect: () -> Unit = {
        forceMultiSelect = false
        selectedIds = emptySet()
    }

    val toggleSelection: (String) -> Unit = { gameId ->
        selectedIds = if (gameId in selectedIds) {
            selectedIds - gameId
        } else {
            selectedIds + gameId
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        AnimatedContent(
            targetState = isMultiSelectMode,
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
            label = "desktop_library_header"
        ) { multiSelectActive ->
        if (multiSelectActive) {
            // Contextual Action Bar for multi-select batch editing
            Surface(color = MaterialTheme.colorScheme.primaryContainer) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = exitMultiSelect) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "退出多选",
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    Text(
                        text = "批量管理模式 · 已选 ${selectedIds.size} 部作品",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.weight(1f)
                    )

                    if (selectedIds.size == 1) {
                        val singleGame = uiState.games.find { it.id == selectedIds.first() }
                        if (singleGame != null) {
                            TextButton(onClick = { editingGame = singleGame }) {
                                Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("编辑")
                            }
                        }
                    }

                    val visibleIds = uiState.filteredGames.map { it.id }.toSet()
                    val allVisibleSelected = visibleIds.isNotEmpty() && visibleIds.all { it in selectedIds }
                    TextButton(
                        onClick = {
                            selectedIds = if (allVisibleSelected) emptySet() else selectedIds + visibleIds
                        }
                    ) {
                        Icon(Icons.Outlined.SelectAll, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (allVisibleSelected) "取消全选" else "全选当前")
                    }

                    TextButton(
                        enabled = selectedIds.isNotEmpty(),
                        onClick = {
                            val targets = selectedIds
                            exitMultiSelect()
                            onOpenRecommendPoster(targets)
                        }
                    ) {
                        Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("生成推荐图")
                    }

                    Box {
                        TextButton(
                            enabled = selectedIds.isNotEmpty(),
                            onClick = { batchStatusMenuExpanded = true }
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.Label, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("批量改状态")
                        }
                        DropdownMenu(
                            expanded = batchStatusMenuExpanded,
                            onDismissRequest = { batchStatusMenuExpanded = false }
                        ) {
                            GameStatus.entries.forEach { status ->
                                DropdownMenuItem(
                                    text = {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(8.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(status.colorHex))
                                            )
                                            Text("设为「${status.label}」")
                                        }
                                    },
                                    onClick = {
                                        batchStatusMenuExpanded = false
                                        val targets = selectedIds
                                        exitMultiSelect()
                                        onBatchUpdateStatus(targets, status)
                                    }
                                )
                            }
                        }
                    }

                    TextButton(
                        enabled = selectedIds.isNotEmpty(),
                        onClick = { showBatchDeleteConfirm = true }
                    ) {
                        Icon(
                            Icons.Outlined.DeleteOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("删除", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        } else {
            Surface(color = MaterialTheme.colorScheme.surface) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "作品库",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${uiState.games.size} 部作品 · 已通 ${uiState.games.sumOf { it.clearedRouteCount }} 条角色线 · 右键卡片或点击 ⋮ 可快速操作",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (uiState.games.isNotEmpty()) {
                                Surface(
                                    shape = RoundedCornerShape(20.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(20.dp))
                                        .clickable { forceMultiSelect = true }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Checklist,
                                            contentDescription = "批量管理",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Text(
                                            text = "批量管理",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(20.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(20.dp))
                                        .clickable { onOpenRecommendPoster(emptySet()) }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.AutoAwesome,
                                            contentDescription = "生成推荐图",
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Text(
                                            text = "推荐图",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                }
                            }

                            // Grid / List Toggle
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(20.dp))
                                    .clickable { useGridLayout = !useGridLayout }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = if (useGridLayout) Icons.Outlined.GridView else Icons.Outlined.ViewAgenda,
                                        contentDescription = "切换视图",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = if (useGridLayout) "网格" else "列表",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }

                            Box {
                                Surface(
                                    shape = RoundedCornerShape(20.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(20.dp))
                                        .clickable { sortMenuExpanded = true }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.Sort,
                                            contentDescription = "排序",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = uiState.sortOption.label,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                                DropdownMenu(
                                    expanded = sortMenuExpanded,
                                    onDismissRequest = { sortMenuExpanded = false }
                                ) {
                                    SortOption.entries.forEach { option ->
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = if (uiState.sortOption == option) "✓ ${option.label}" else option.label,
                                                    fontWeight = if (uiState.sortOption == option) FontWeight.SemiBold else FontWeight.Normal,
                                                    color = if (uiState.sortOption == option) {
                                                        MaterialTheme.colorScheme.primary
                                                    } else {
                                                        MaterialTheme.colorScheme.onSurface
                                                    }
                                                )
                                            },
                                            onClick = {
                                                onSortOptionChange(option)
                                                sortMenuExpanded = false
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Google Pill Search Bar
                    Surface(
                        shape = RoundedCornerShape(28.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        TextField(
                            value = uiState.searchQuery,
                            onValueChange = onSearchQueryChange,
                            placeholder = {
                                Text(
                                    text = "搜索作品、社团、剧本家、画师、角色或标签...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            },
                            trailingIcon = {
                                if (uiState.searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { onSearchQueryChange("") }) {
                                        Icon(
                                            imageVector = Icons.Rounded.Clear,
                                            contentDescription = "清除",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            },
                            singleLine = true,
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                disabledContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                                disabledIndicatorColor = Color.Transparent
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Status Filter Chips
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = uiState.selectedStatusFilter == null,
                                onClick = { onStatusFilterChange(null) },
                                label = { Text("全部 (${uiState.games.size})") },
                                shape = RoundedCornerShape(8.dp),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = uiState.selectedStatusFilter == null,
                                    borderColor = MaterialTheme.colorScheme.outlineVariant
                                )
                            )
                        }
                        items(GameStatus.entries) { status ->
                            val count = uiState.games.count { it.status == status }
                            val selected = uiState.selectedStatusFilter == status
                            val statusColor = Color(status.colorHex)
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    onStatusFilterChange(if (selected) null else status)
                                },
                                label = { Text("${status.label} ($count)") },
                                shape = RoundedCornerShape(8.dp),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = statusColor.copy(alpha = 0.14f),
                                    selectedLabelColor = statusColor
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = selected,
                                    borderColor = MaterialTheme.colorScheme.outlineVariant,
                                    selectedBorderColor = statusColor.copy(alpha = 0.35f)
                                )
                            )
                        }
                    }

                    // Production Company / Brand Classification Chips
                    if (uiState.allBrands.isNotEmpty()) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(top = 6.dp)
                        ) {
                            item {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (uiState.groupByBrand) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.surface
                                    },
                                    border = BorderStroke(
                                        1.dp,
                                        if (uiState.groupByBrand) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.outlineVariant
                                        }
                                    ),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable(onClick = onToggleGroupByBrand)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Business,
                                            contentDescription = null,
                                            tint = if (uiState.groupByBrand) {
                                                MaterialTheme.colorScheme.onPrimary
                                            } else {
                                                MaterialTheme.colorScheme.primary
                                            },
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = if (uiState.groupByBrand) "已按会社分组" else "按会社分类",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Medium,
                                            color = if (uiState.groupByBrand) {
                                                MaterialTheme.colorScheme.onPrimary
                                            } else {
                                                MaterialTheme.colorScheme.onSurface
                                            }
                                        )
                                    }
                                }
                            }
                            if (uiState.allWriters.isNotEmpty() || uiState.allArtists.isNotEmpty()) {
                                item {
                                    val creatorActive = showCreatorsRow || uiState.selectedWriterFilter != null || uiState.selectedArtistFilter != null
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (creatorActive) Color(0xFF8430CE).copy(alpha = 0.14f) else MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(
                                            1.dp,
                                            if (creatorActive) Color(0xFF8430CE).copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant
                                        ),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable { showCreatorsRow = !showCreatorsRow }
                                    ) {
                                        Text(
                                            text = "剧本/画师",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Medium,
                                            color = if (creatorActive) Color(0xFF8430CE) else MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                        )
                                    }
                                }
                            }
                            items(uiState.allBrands) { (brand, count) ->
                                val selected = uiState.selectedBrandFilter == brand
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                                    },
                                    border = if (selected) {
                                        BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
                                    } else {
                                        null
                                    },
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onBrandFilterChange(brand) }
                                ) {
                                    Text(
                                        text = "$brand ($count)",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Writer & Artist Creator Filter Chips
                    val expandCreators = showCreatorsRow || uiState.selectedWriterFilter != null || uiState.selectedArtistFilter != null
                    AnimatedVisibility(visible = expandCreators && (uiState.allWriters.isNotEmpty() || uiState.allArtists.isNotEmpty())) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(top = 6.dp)
                        ) {
                            items(uiState.allWriters.take(12), key = { "w_${it.first}" }) { (writer, count) ->
                                val selected = uiState.selectedWriterFilter == writer
                                val accent = Color(0xFF8430CE)
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (selected) accent.copy(alpha = 0.18f) else accent.copy(alpha = 0.08f),
                                    border = if (selected) BorderStroke(1.dp, accent.copy(alpha = 0.5f)) else null,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onWriterFilterChange(writer) }
                                ) {
                                    Text(
                                        text = "剧本·$writer ($count)",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        color = accent,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                    )
                                }
                            }
                            items(uiState.allArtists.take(12), key = { "a_${it.first}" }) { (artist, count) ->
                                val selected = uiState.selectedArtistFilter == artist
                                val accent = Color(0xFFE91E63)
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (selected) accent.copy(alpha = 0.18f) else accent.copy(alpha = 0.08f),
                                    border = if (selected) BorderStroke(1.dp, accent.copy(alpha = 0.5f)) else null,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onArtistFilterChange(artist) }
                                ) {
                                    Text(
                                        text = "画师·$artist ($count)",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        color = accent,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Tag Filter Chips
                    if (uiState.allTags.isNotEmpty() || uiState.hasActiveFilters) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(top = 6.dp)
                        ) {
                            if (uiState.hasActiveFilters) {
                                item {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.2f),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable(onClick = onResetFilters)
                                    ) {
                                        Text(
                                            text = "重置筛选",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                        )
                                    }
                                }
                            }
                            items(uiState.allTags.take(16)) { tag ->
                                val selected = uiState.selectedTagFilter == tag
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                                    },
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onTagFilterChange(tag) }
                                ) {
                                    Text(
                                        text = "#$tag",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        }

        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)

        if (uiState.filteredGames.isEmpty()) {
            EmptyLibraryState(
                hasAnyGames = uiState.games.isNotEmpty(),
                onOpenAddDialog = onOpenAddDialog,
                onResetFilters = onResetFilters
            )
        } else {
            val activeBrand = uiState.selectedBrandFilter
            val groupedByBrand = remember(uiState.filteredGames, uiState.groupByBrand, activeBrand) {
                if (uiState.groupByBrand && activeBrand == null) {
                    GameDomainLogic.groupGamesByBrand(uiState.filteredGames)
                } else {
                    emptyList()
                }
            }

            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val columns = when {
                    !useGridLayout -> 1
                    maxWidth >= 1220.dp -> 3
                    maxWidth >= 740.dp -> 2
                    else -> 1
                }

                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (activeBrand != null) {
                        item(key = "brand_header_$activeBrand", contentType = "brand_profile") {
                            LaunchedEffect(activeBrand) {
                                onEnsureBrandProfile(activeBrand)
                            }
                            Box(
                                modifier = Modifier.animateItem(
                                    fadeInSpec = tween(180),
                                    fadeOutSpec = tween(140),
                                    placementSpec = GalLogMotion.ItemPlacementSpring
                                )
                            ) {
                                BrandProfileCard(
                                    brandName = activeBrand,
                                    brandGames = uiState.filteredGames,
                                    profile = uiState.brandProfiles[activeBrand],
                                    isLoading = activeBrand in uiState.loadingBrands,
                                    onRefresh = { onRefreshBrandProfile(activeBrand) }
                                )
                            }
                        }
                    }

                    if (groupedByBrand.isNotEmpty()) {
                        groupedByBrand.forEach { (brandName, brandGames) ->
                            item(key = "brand_group_$brandName", contentType = "brand_profile") {
                                LaunchedEffect(brandName) {
                                    onEnsureBrandProfile(brandName)
                                }
                                Box(
                                    modifier = Modifier.animateItem(
                                        fadeInSpec = tween(180),
                                        fadeOutSpec = tween(140),
                                        placementSpec = GalLogMotion.ItemPlacementSpring
                                    )
                                ) {
                                    BrandProfileCard(
                                        brandName = brandName,
                                        brandGames = brandGames,
                                        profile = uiState.brandProfiles[brandName],
                                        isLoading = brandName in uiState.loadingBrands,
                                        onRefresh = { onRefreshBrandProfile(brandName) }
                                    )
                                }
                            }
                            val rows = brandGames.chunked(columns)
                            items(
                                items = rows,
                                key = { row -> "row_${brandName}_${row.joinToString("_") { it.id }}" },
                                contentType = { "game_row" }
                            ) { rowGames ->
                                GameCardRow(
                                    rowGames = rowGames,
                                    columns = columns,
                                    activeTrackingSession = activeTrackingSession,
                                    isMultiSelectMode = isMultiSelectMode,
                                    selectedIds = selectedIds,
                                    isEnrichingArtwork = uiState.isEnrichingArtwork,
                                    modifier = Modifier.animateItem(
                                        fadeInSpec = tween(180),
                                        fadeOutSpec = tween(140),
                                        placementSpec = GalLogMotion.ItemPlacementSpring
                                    ),
                                    onClick = { id -> if (isMultiSelectMode) toggleSelection(id) else onGameClick(id) },
                                    onEdit = { editingGame = it },
                                    onBind = { bindingGame = it },
                                    onLaunch = onLaunchGame,
                                    onStartManualTimer = onStartManualTimer,
                                    onQuickStatus = onQuickStatusChange,
                                    onEnrich = onEnrichArtwork,
                                    onRecommend = { id -> onOpenRecommendPoster(setOf(id)) },
                                    onEnterMultiSelect = { id ->
                                        forceMultiSelect = true
                                        selectedIds = selectedIds + id
                                    },
                                    onDelete = { deleteConfirmGame = it }
                                )
                            }
                        }
                    } else {
                        val rows = uiState.filteredGames.chunked(columns)
                        items(
                            items = rows,
                            key = { row -> "row_${row.joinToString("_") { it.id }}" },
                            contentType = { "game_row" }
                        ) { rowGames ->
                            GameCardRow(
                                rowGames = rowGames,
                                columns = columns,
                                activeTrackingSession = activeTrackingSession,
                                isMultiSelectMode = isMultiSelectMode,
                                selectedIds = selectedIds,
                                isEnrichingArtwork = uiState.isEnrichingArtwork,
                                modifier = Modifier.animateItem(
                                    fadeInSpec = tween(180),
                                    fadeOutSpec = tween(140),
                                    placementSpec = GalLogMotion.ItemPlacementSpring
                                ),
                                onClick = { id -> if (isMultiSelectMode) toggleSelection(id) else onGameClick(id) },
                                onEdit = { editingGame = it },
                                onBind = { bindingGame = it },
                                onLaunch = onLaunchGame,
                                onStartManualTimer = onStartManualTimer,
                                onQuickStatus = onQuickStatusChange,
                                onEnrich = onEnrichArtwork,
                                onRecommend = { id -> onOpenRecommendPoster(setOf(id)) },
                                onEnterMultiSelect = { id ->
                                    forceMultiSelect = true
                                    selectedIds = selectedIds + id
                                },
                                onDelete = { deleteConfirmGame = it }
                            )
                        }
                    }
                }
            }
        }
    }

    editingGame?.let { target ->
        EditGameInfoDialog(
            game = target,
            onDismiss = { editingGame = null },
            onSave = { updated ->
                onUpdateGame(updated)
                editingGame = null
                if (isMultiSelectMode) {
                    exitMultiSelect()
                }
            }
        )
    }

    bindingGame?.let { target ->
        BindGameExecutableDialog(
            game = target,
            onDismiss = { bindingGame = null },
            onSave = { exe, proc, args ->
                onBindExecutable(target.id, exe, proc, args)
                bindingGame = null
            }
        )
    }

    deleteConfirmGame?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteConfirmGame = null },
            title = { Text("删除作品记录") },
            text = { Text("确定要删除《${target.title}》及其全部角色线进度吗？此操作无法撤销。") },
            confirmButton = {
                TextButton(onClick = {
                    val id = target.id
                    deleteConfirmGame = null
                    onDeleteGame(id)
                }) { Text("确认删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmGame = null }) { Text("取消") }
            }
        )
    }

    if (showBatchDeleteConfirm && selectedIds.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { showBatchDeleteConfirm = false },
            title = { Text("批量删除作品") },
            text = { Text("确定要删除已选中的 ${selectedIds.size} 部作品及其角色线进度吗？此操作无法撤销。") },
            confirmButton = {
                TextButton(onClick = {
                    val targets = selectedIds
                    showBatchDeleteConfirm = false
                    exitMultiSelect()
                    onBatchDelete(targets)
                }) { Text("确认删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showBatchDeleteConfirm = false }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun GameCardRow(
    rowGames: List<GameEntry>,
    columns: Int,
    activeTrackingSession: ActiveTrackingSession?,
    isMultiSelectMode: Boolean,
    selectedIds: Set<String>,
    isEnrichingArtwork: Boolean,
    modifier: Modifier = Modifier,
    onClick: (String) -> Unit,
    onEdit: (GameEntry) -> Unit,
    onBind: (GameEntry) -> Unit,
    onLaunch: (String) -> Unit,
    onStartManualTimer: (String) -> Unit,
    onQuickStatus: (String, GameStatus) -> Unit,
    onEnrich: (String) -> Unit,
    onRecommend: (String) -> Unit,
    onEnterMultiSelect: (String) -> Unit,
    onDelete: (GameEntry) -> Unit
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        rowGames.forEach { game ->
            Box(modifier = Modifier.weight(1f)) {
                GameLibraryCard(
                    game = game,
                    trackingSession = activeTrackingSession?.takeIf { it.gameId == game.id },
                    isMultiSelectMode = isMultiSelectMode,
                    isSelected = game.id in selectedIds,
                    isEnrichingArtwork = isEnrichingArtwork,
                    onClick = { onClick(game.id) },
                    onEdit = { onEdit(game) },
                    onBind = { onBind(game) },
                    onLaunch = { onLaunch(game.id) },
                    onStartManualTimer = { onStartManualTimer(game.id) },
                    onQuickStatus = { st -> onQuickStatus(game.id, st) },
                    onEnrich = { onEnrich(game.id) },
                    onRecommend = { onRecommend(game.id) },
                    onEnterMultiSelect = { onEnterMultiSelect(game.id) },
                    onDelete = { onDelete(game) }
                )
            }
        }
        repeat((columns - rowGames.size).coerceAtLeast(0)) {
            Spacer(modifier = Modifier.weight(1f))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GameLibraryCard(
    game: GameEntry,
    trackingSession: ActiveTrackingSession?,
    isMultiSelectMode: Boolean,
    isSelected: Boolean,
    isEnrichingArtwork: Boolean,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onBind: () -> Unit,
    onLaunch: () -> Unit,
    onStartManualTimer: () -> Unit,
    onQuickStatus: (GameStatus) -> Unit,
    onEnrich: () -> Unit,
    onRecommend: () -> Unit,
    onEnterMultiSelect: () -> Unit,
    onDelete: () -> Unit
) {
    val statusColor = Color(game.status.colorHex)
    val activeRoutes = remember(game.characters) {
        game.characters.filter { it.status == RouteStatus.IN_PROGRESS }
    }
    var menuExpanded by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val borderColor by animateColorAsState(
        targetValue = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        animationSpec = tween(180),
        label = "desktop_card_border"
    )
    val containerColor by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        animationSpec = tween(180),
        label = "desktop_card_bg"
    )

    OutlinedCard(
        modifier = Modifier
            .fillMaxWidth()
            .bouncyScale(interactionSource)
            .clip(RoundedCornerShape(16.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onClick
            )
            .onClick(
                matcher = PointerMatcher.mouse(PointerButton.Secondary),
                onClick = {
                    if (!isMultiSelectMode) {
                        menuExpanded = true
                    }
                }
            ),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(
            width = if (isSelected) 2.dp else 1.dp,
            color = borderColor
        ),
        colors = CardDefaults.outlinedCardColors(containerColor = containerColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .galLogSharedCover("cover_${game.id}")
                    .width(84.dp)
                    .height(118.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                GalLogImage(
                    urlOrPath = game.coverUrl,
                    contentDescription = game.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                ) {
                    Text(
                        text = game.title.take(2),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(5.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(statusColor.copy(alpha = 0.92f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = game.status.label,
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 118.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = game.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (isMultiSelectMode) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(
                                imageVector = if (isSelected) Icons.Rounded.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                                contentDescription = if (isSelected) "已选中" else "未选中",
                                tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp)
                            )
                        } else {
                            if (game.rating > 0f) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = GoogleAmber.copy(alpha = 0.14f)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Star,
                                            contentDescription = null,
                                            tint = GoogleAmber,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Spacer(modifier = Modifier.width(2.dp))
                                        Text(
                                            text = String.format(Locale.US, "%.1f", game.rating),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                            Box {
                                IconButton(
                                    onClick = { menuExpanded = true },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.MoreVert,
                                        contentDescription = "更多操作",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                                DropdownMenu(
                                    expanded = menuExpanded,
                                    onDismissRequest = { menuExpanded = false }
                                ) {
                                    if (game.executablePath.isNotBlank()) {
                                        DropdownMenuItem(
                                            leadingIcon = { Icon(Icons.Outlined.PlayArrow, null, tint = GoogleGreen, modifier = Modifier.size(18.dp)) },
                                            text = { Text("一键启动游戏并计时", color = GoogleGreen, fontWeight = FontWeight.Medium) },
                                            onClick = {
                                                menuExpanded = false
                                                onLaunch()
                                            }
                                        )
                                    }
                                    DropdownMenuItem(
                                        leadingIcon = { Icon(Icons.Outlined.Link, null, modifier = Modifier.size(18.dp)) },
                                        text = { Text(if (game.hasLauncherBinding) "修改 .exe / 自动计时绑定" else "绑定 .exe 自动计时") },
                                        onClick = {
                                            menuExpanded = false
                                            onBind()
                                        }
                                    )
                                    DropdownMenuItem(
                                        leadingIcon = { Icon(Icons.Outlined.Timer, null, modifier = Modifier.size(18.dp)) },
                                        text = { Text("开始手动计时") },
                                        onClick = {
                                            menuExpanded = false
                                            onStartManualTimer()
                                        }
                                    )
                                    HorizontalDivider()
                                    DropdownMenuItem(
                                        leadingIcon = { Icon(Icons.Outlined.Edit, null, modifier = Modifier.size(18.dp)) },
                                        text = { Text("编辑作品信息") },
                                        onClick = {
                                            menuExpanded = false
                                            onEdit()
                                        }
                                    )
                                    DropdownMenuItem(
                                        leadingIcon = { Icon(Icons.Outlined.AutoAwesome, null, modifier = Modifier.size(18.dp)) },
                                        text = { Text("生成游戏推荐图") },
                                        onClick = {
                                            menuExpanded = false
                                            onRecommend()
                                        }
                                    )
                                    DropdownMenuItem(
                                        enabled = !isEnrichingArtwork,
                                        leadingIcon = { Icon(Icons.Outlined.AutoFixHigh, null, modifier = Modifier.size(18.dp)) },
                                        text = { Text(if (isEnrichingArtwork) "正在联网补全..." else "一键联网补全信息") },
                                        onClick = {
                                            menuExpanded = false
                                            onEnrich()
                                        }
                                    )
                                    DropdownMenuItem(
                                        leadingIcon = { Icon(Icons.Outlined.Checklist, null, modifier = Modifier.size(18.dp)) },
                                        text = { Text("进入多选批量管理") },
                                        onClick = {
                                            menuExpanded = false
                                            onEnterMultiSelect()
                                        }
                                    )
                                    HorizontalDivider()
                                    GameStatus.entries.forEach { st ->
                                        DropdownMenuItem(
                                            text = {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(8.dp)
                                                            .clip(CircleShape)
                                                            .background(Color(st.colorHex))
                                                    )
                                                    Text(
                                                        text = if (game.status == st) "✓ ${st.label}" else "设为 ${st.label}",
                                                        fontWeight = if (game.status == st) FontWeight.SemiBold else FontWeight.Normal
                                                    )
                                                }
                                            },
                                            onClick = {
                                                menuExpanded = false
                                                onQuickStatus(st)
                                            }
                                        )
                                    }
                                    HorizontalDivider()
                                    DropdownMenuItem(
                                        leadingIcon = {
                                            Icon(
                                                Icons.Outlined.DeleteOutline,
                                                null,
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        },
                                        text = { Text("删除该作品", color = MaterialTheme.colorScheme.error) },
                                        onClick = {
                                            menuExpanded = false
                                            onDelete()
                                        }
                                    )
                                }
                            }
                        }
                    }

                    if (game.originalTitle.isNotBlank()) {
                        Spacer(modifier = Modifier.height(1.dp))
                        Text(
                            text = game.originalTitle,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    val meta = listOf(game.brand, game.releaseDate)
                        .filter { it.isNotBlank() }
                        .joinToString(" · ")
                    if (meta.isNotBlank() || game.isAdult != null) {
                        Spacer(modifier = Modifier.height(3.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            game.isAdult?.let { adult ->
                                val badgeColor = if (adult) GoogleRed else GoogleGreen
                                Surface(
                                    shape = RoundedCornerShape(5.dp),
                                    color = badgeColor.copy(alpha = 0.14f)
                                ) {
                                    Text(
                                        text = if (adult) "18+" else "全年龄",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = badgeColor,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                    )
                                }
                            }
                            if (meta.isNotBlank()) {
                                Text(
                                    text = meta,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    if (trackingSession != null) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = GoogleGreen.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = if (trackingSession.isPaused) {
                                    "已暂停 ${GameDomainLogic.formatTimerClock(trackingSession.displayElapsedSeconds)}"
                                } else {
                                    "● 游玩计时中 ${GameDomainLogic.formatTimerClock(trackingSession.displayElapsedSeconds)}"
                                },
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = GoogleGreen,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    } else if (activeRoutes.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "推进中：${activeRoutes.joinToString("、") { it.name }}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else if (game.tags.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = game.tags.take(4).joinToString("  ") { "#$it" },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (game.characters.isEmpty()) {
                                "未添加角色线"
                            } else {
                                "可推线 ${game.clearedRouteCount}/${game.routeCharacters.size}"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = String.format(Locale.US, "%.1f h", game.playHours),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Spacer(modifier = Modifier.height(5.dp))
                    AnimatedRouteProgressBar(
                        progress = game.routeProgressRatio,
                        color = statusColor,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyLibraryState(
    hasAnyGames: Boolean,
    onOpenAddDialog: () -> Unit,
    onResetFilters: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.AutoStories,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(30.dp)
                )
            }
            Text(
                text = if (hasAnyGames) "没有符合筛选条件的作品" else "作品库还是空的",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = if (hasAnyGames) {
                    "试试清除关键词或切换分类标签"
                } else {
                    "支持从 2DFan / Bangumi / VNDB 自动抓取封面与角色信息，或手动创建作品记录"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(4.dp))
            if (hasAnyGames) {
                OutlinedButton(
                    onClick = onResetFilters,
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("重置筛选条件")
                }
            } else {
                Button(
                    onClick = onOpenAddDialog,
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("添加第一部作品")
                }
            }
        }
    }
}
