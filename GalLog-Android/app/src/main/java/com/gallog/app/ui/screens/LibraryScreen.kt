package com.gallog.app.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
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
import com.gallog.app.ui.components.BrandProfileCard
import com.gallog.app.ui.components.EditGameInfoDialog
import com.gallog.app.ui.components.GalLogImage
import com.gallog.app.ui.components.GalLogMotion
import com.gallog.app.ui.components.bouncyScale
import com.gallog.app.ui.components.galLogSharedCover
import com.gallog.app.ui.theme.GoogleAmber
import com.gallog.app.ui.theme.GoogleBlue
import com.gallog.app.ui.theme.GoogleGreen
import com.gallog.app.ui.theme.GoogleRed
import com.gallog.app.ui.viewmodel.GalLogUiState
import com.gallog.app.ui.viewmodel.SortOption
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    uiState: GalLogUiState,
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
    onOpenRecommendPoster: (Set<String>) -> Unit = {}
) {
    val haptic = LocalHapticFeedback.current
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var showCreatorsRow by remember { mutableStateOf(false) }

    // Long-press quick-edit sheet & dialog state
    var actionSheetGameId by remember { mutableStateOf<String?>(null) }
    var editingGame by remember { mutableStateOf<GameEntry?>(null) }
    var deleteConfirmGame by remember { mutableStateOf<GameEntry?>(null) }

    // Multi-select batch edit mode state
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var batchStatusMenuExpanded by remember { mutableStateOf(false) }
    var showBatchDeleteConfirm by remember { mutableStateOf(false) }

    val isMultiSelectMode = selectedIds.isNotEmpty()

    // Keep selectedIds consistent if underlying games change (e.g. deletion)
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

    BackHandler(enabled = isMultiSelectMode) {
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
            transitionSpec = {
                fadeIn(tween(180)) togetherWith fadeOut(tween(140))
            },
            label = "library_header_mode"
        ) { multiSelectActive ->
        if (multiSelectActive) {
            // Google Material 3 Contextual Action Bar for multi-select batch editing
            Surface(color = MaterialTheme.colorScheme.primaryContainer) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { selectedIds = emptySet() }) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "退出多选",
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    Text(
                        text = "已选 ${selectedIds.size} 项",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.weight(1f)
                    )

                    if (selectedIds.size == 1) {
                        val singleId = selectedIds.first()
                        val singleGame = uiState.games.find { it.id == singleId }
                        if (singleGame != null) {
                            IconButton(onClick = { editingGame = singleGame }) {
                                Icon(
                                    imageVector = Icons.Outlined.Edit,
                                    contentDescription = "编辑作品",
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }

                    val visibleIds = uiState.filteredGames.map { it.id }.toSet()
                    val allVisibleSelected = visibleIds.isNotEmpty() && visibleIds.all { it in selectedIds }
                    IconButton(
                        onClick = {
                            selectedIds = if (allVisibleSelected) emptySet() else selectedIds + visibleIds
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.SelectAll,
                            contentDescription = if (allVisibleSelected) "取消全选" else "全选当前列表",
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }

                    IconButton(
                        onClick = {
                            val targets = selectedIds
                            selectedIds = emptySet()
                            onOpenRecommendPoster(targets)
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AutoAwesome,
                            contentDescription = "生成推荐图",
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }

                    Box {
                        IconButton(onClick = { batchStatusMenuExpanded = true }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.Label,
                                contentDescription = "批量修改状态",
                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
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
                                        selectedIds = emptySet()
                                        onBatchUpdateStatus(targets, status)
                                    }
                                )
                            }
                        }
                    }

                    IconButton(onClick = { showBatchDeleteConfirm = true }) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = "批量删除",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        } else {
            Surface(color = MaterialTheme.colorScheme.surface) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "GalLog",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            GoogleFourColorDots()
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (uiState.games.isNotEmpty()) {
                                Surface(
                                    shape = RoundedCornerShape(20.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(20.dp))
                                        .clickable { onOpenRecommendPoster(emptySet()) }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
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
                                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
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

                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "${uiState.games.size} 部作品 · 已通 ${uiState.games.sumOf { it.clearedRouteCount }} 条角色线 · 长按卡片可编辑",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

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
                                    text = "搜索作品、社团、剧本家、画师、角色或标签",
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
                            items(uiState.allWriters.take(10), key = { "w_${it.first}" }) { (writer, count) ->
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
                            items(uiState.allArtists.take(10), key = { "a_${it.first}" }) { (artist, count) ->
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
                                        modifier = Modifier.clickable(onClick = onResetFilters)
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
                            items(uiState.allTags.take(12)) { tag ->
                                val selected = uiState.selectedTagFilter == tag
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                                    },
                                    modifier = Modifier.clickable { onTagFilterChange(tag) }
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

            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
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
                        items(
                            items = brandGames,
                            key = { it.id },
                            contentType = { "game_card" }
                        ) { game ->
                            GameLibraryCard(
                                game = game,
                                isMultiSelectMode = isMultiSelectMode,
                                isSelected = game.id in selectedIds,
                                modifier = Modifier.animateItem(
                                    fadeInSpec = tween(180),
                                    fadeOutSpec = tween(140),
                                    placementSpec = GalLogMotion.ItemPlacementSpring
                                ),
                                onClick = {
                                    if (isMultiSelectMode) {
                                        toggleSelection(game.id)
                                    } else {
                                        onGameClick(game.id)
                                    }
                                },
                                onLongClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    if (isMultiSelectMode) {
                                        toggleSelection(game.id)
                                    } else {
                                        actionSheetGameId = game.id
                                    }
                                }
                            )
                        }
                    }
                } else {
                    items(
                        items = uiState.filteredGames,
                        key = { it.id },
                        contentType = { "game_card" }
                    ) { game ->
                        GameLibraryCard(
                            game = game,
                            isMultiSelectMode = isMultiSelectMode,
                            isSelected = game.id in selectedIds,
                            modifier = Modifier.animateItem(
                                fadeInSpec = tween(180),
                                fadeOutSpec = tween(140),
                                placementSpec = GalLogMotion.ItemPlacementSpring
                            ),
                            onClick = {
                                if (isMultiSelectMode) {
                                    toggleSelection(game.id)
                                } else {
                                    onGameClick(game.id)
                                }
                            },
                            onLongClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                if (isMultiSelectMode) {
                                    toggleSelection(game.id)
                                } else {
                                    actionSheetGameId = game.id
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    // Long-press quick-action ModalBottomSheet
    val sheetGame = actionSheetGameId?.let { id -> uiState.games.find { it.id == id } }
    if (sheetGame != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { actionSheetGameId = null },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header preview of the long-pressed game
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .width(48.dp)
                            .height(64.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        GalLogImage(
                            urlOrPath = sheetGame.coverUrl,
                            contentDescription = sheetGame.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            Text(
                                text = sheetGame.title.take(2),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = sheetGame.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        val infoParts = listOfNotNull(
                            sheetGame.brand.takeIf { it.isNotBlank() },
                            sheetGame.status.label,
                            sheetGame.rating.takeIf { it > 0f }?.let { "★ ${String.format(Locale.US, "%.1f", it)}" },
                            "${String.format(Locale.US, "%.1f", sheetGame.playHours)}h"
                        ).joinToString(" · ")
                        Text(
                            text = infoParts,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Quick status switcher
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "快速切换状态",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(GameStatus.entries) { status ->
                            val selected = sheetGame.status == status
                            val stColor = Color(status.colorHex)
                            FilterChip(
                                selected = selected,
                                onClick = { onQuickStatusChange(sheetGame.id, status) },
                                label = { Text(status.label, fontSize = 12.sp) },
                                shape = RoundedCornerShape(8.dp),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = stColor.copy(alpha = 0.16f),
                                    selectedLabelColor = stColor
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = selected,
                                    borderColor = MaterialTheme.colorScheme.outlineVariant,
                                    selectedBorderColor = stColor.copy(alpha = 0.4f)
                                )
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                SheetActionItem(
                    icon = Icons.Outlined.Edit,
                    title = "编辑作品信息",
                    subtitle = "修改名称、社团、评分、时长、标签、封面与简介",
                    tint = MaterialTheme.colorScheme.primary,
                    onClick = {
                        actionSheetGameId = null
                        editingGame = sheetGame
                    }
                )

                SheetActionItem(
                    icon = Icons.Outlined.AutoAwesome,
                    title = "生成游戏推荐图",
                    subtitle = "附带评分，可自定义短评、已推角色与游玩时长",
                    tint = MaterialTheme.colorScheme.primary,
                    onClick = {
                        actionSheetGameId = null
                        onOpenRecommendPoster(setOf(sheetGame.id))
                    }
                )

                SheetActionItem(
                    icon = Icons.Outlined.AutoFixHigh,
                    title = if (uiState.isEnrichingArtwork) "正在联网同步补全中..." else "一键联网补全角色、标签与立绘",
                    subtitle = "自动同步中文标题、标签、全部角色与立绘",
                    tint = MaterialTheme.colorScheme.primary,
                    enabled = !uiState.isEnrichingArtwork,
                    onClick = {
                        actionSheetGameId = null
                        onEnrichArtwork(sheetGame.id)
                    }
                )

                SheetActionItem(
                    icon = Icons.Outlined.Checklist,
                    title = "多选批量管理",
                    subtitle = "同时勾选多部作品，批量切换游玩状态或删除",
                    tint = MaterialTheme.colorScheme.primary,
                    onClick = {
                        actionSheetGameId = null
                        selectedIds = setOf(sheetGame.id)
                    }
                )

                SheetActionItem(
                    icon = Icons.Outlined.DeleteOutline,
                    title = "删除该作品",
                    subtitle = "移除作品记录及全部角色线进度",
                    tint = MaterialTheme.colorScheme.error,
                    onClick = {
                        actionSheetGameId = null
                        deleteConfirmGame = sheetGame
                    }
                )
            }
        }
    }

    // Shared EditGameInfoDialog launched from long-press sheet or single-selection top bar
    editingGame?.let { target ->
        EditGameInfoDialog(
            game = target,
            onDismiss = { editingGame = null },
            onSave = { updated ->
                onUpdateGame(updated)
                editingGame = null
                if (isMultiSelectMode) {
                    selectedIds = emptySet()
                }
            }
        )
    }

    // Single delete confirmation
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

    // Batch delete confirmation
    if (showBatchDeleteConfirm && selectedIds.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { showBatchDeleteConfirm = false },
            title = { Text("批量删除作品") },
            text = { Text("确定要删除已选中的 ${selectedIds.size} 部作品及其角色线进度吗？此操作无法撤销。") },
            confirmButton = {
                TextButton(onClick = {
                    val targets = selectedIds
                    showBatchDeleteConfirm = false
                    selectedIds = emptySet()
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
private fun SheetActionItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tint: Color,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(tint.copy(alpha = if (enabled) 0.12f else 0.06f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (enabled) tint else tint.copy(alpha = 0.4f),
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = if (tint == MaterialTheme.colorScheme.error) {
                        MaterialTheme.colorScheme.error
                    } else if (enabled) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun GoogleFourColorDots() {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf(GoogleBlue, GoogleRed, GoogleAmber, GoogleGreen).forEach { color ->
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(color)
            )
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GameLibraryCard(
    game: GameEntry,
    isMultiSelectMode: Boolean,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val statusColor = Color(game.status.colorHex)
    val activeRoutes = remember(game.characters) {
        game.characters.filter { it.status == RouteStatus.IN_PROGRESS }
    }
    val interactionSource = remember { MutableInteractionSource() }
    val borderColor by animateColorAsState(
        targetValue = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        animationSpec = tween(180),
        label = "card_border"
    )
    val containerColor by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        animationSpec = tween(180),
        label = "card_container"
    )

    OutlinedCard(
        modifier = modifier
            .fillMaxWidth()
            .bouncyScale(interactionSource)
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onClick,
                onLongClick = onLongClick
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
                    .width(82.dp)
                    .height(114.dp)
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
                    .heightIn(min = 114.dp),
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
                            Spacer(modifier = Modifier.width(8.dp))
                            Icon(
                                imageVector = if (isSelected) Icons.Rounded.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                                contentDescription = if (isSelected) "已选中" else "未选中",
                                tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp)
                            )
                        } else if (game.rating > 0f) {
                            Spacer(modifier = Modifier.width(8.dp))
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

                    if (activeRoutes.isNotEmpty()) {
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
