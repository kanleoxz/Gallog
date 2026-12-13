package com.gallog.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.gallog.app.data.ExternalAccountPlatform
import com.gallog.app.data.GameStatus
import com.gallog.app.data.ImportedAccountItem
import com.gallog.app.ui.components.GalLogImage
import com.gallog.app.ui.theme.GoogleAmber
import com.gallog.app.ui.theme.GoogleGreen
import com.gallog.app.ui.viewmodel.GalLogUiState
import java.util.Locale

@Composable
fun AccountImportDialog(
    uiState: GalLogUiState,
    onFetchAccount: (ExternalAccountPlatform, String, String) -> Unit,
    onCommitImport: (Set<String>, Boolean, Boolean, String, () -> Unit) -> Unit,
    onDismiss: () -> Unit
) {
    var platform by remember { mutableStateOf(ExternalAccountPlatform.BANGUMI) }
    var accountInput by remember { mutableStateOf("") }
    var tokenInput by remember { mutableStateOf("") }
    var showTokenField by remember { mutableStateOf(false) }

    var statusFilter by remember { mutableStateOf<GameStatus?>(null) }
    var onlyNewFilter by remember { mutableStateOf(false) }
    var updateExisting by remember { mutableStateOf(true) }
    var enrichBangumiCreators by remember { mutableStateOf(true) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    val fetchResult = uiState.accountImportResult

    // Auto-select all non-duplicate items whenever a fresh account list arrives
    LaunchedEffect(fetchResult) {
        if (fetchResult != null) {
            val novel = fetchResult.items.filterNot { it.isDuplicate }.map { it.externalId }.toSet()
            selectedIds = novel.ifEmpty { fetchResult.items.map { it.externalId }.toSet() }
            statusFilter = null
            onlyNewFilter = false
        }
    }

    val displayedItems = remember(fetchResult, statusFilter, onlyNewFilter) {
        fetchResult?.items.orEmpty().filter { item ->
            val stOk = statusFilter == null || item.entry.status == statusFilter
            val newOk = !onlyNewFilter || !item.isDuplicate
            stOk && newOk
        }
    }

    Dialog(
        onDismissRequest = { if (!uiState.isImportingAccount) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp, vertical = 18.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.background,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Bangumi / VNDB 账号批量导入",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "一键迁移游玩状态、评分、短评与剧本家/画师信息",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            enabled = !uiState.isImportingAccount,
                            onClick = onDismiss
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "关闭")
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Platform & Account Input Card
                    item {
                        OutlinedCard(
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    ExternalAccountPlatform.entries.forEach { p ->
                                        val selected = platform == p
                                        FilterChip(
                                            selected = selected,
                                            enabled = !uiState.isImportingAccount,
                                            onClick = { platform = p },
                                            label = { Text(p.label, fontSize = 12.sp) },
                                            shape = RoundedCornerShape(8.dp),
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                            )
                                        )
                                    }
                                }

                                OutlinedTextField(
                                    value = accountInput,
                                    onValueChange = { accountInput = it },
                                    enabled = !uiState.isImportingAccount,
                                    label = { Text("${platform.label} 账号名 / ID") },
                                    placeholder = { Text(platform.inputHint, fontSize = 12.sp) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    TextButton(
                                        enabled = !uiState.isImportingAccount,
                                        onClick = { showTokenField = !showTokenField }
                                    ) {
                                        Icon(Icons.Outlined.Key, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            if (showTokenField) "隐藏 Token（选填）" else "填写私有收藏 Token（选填）",
                                            fontSize = 12.sp
                                        )
                                    }
                                    Button(
                                        enabled = !uiState.isImportingAccount && accountInput.isNotBlank(),
                                        onClick = { onFetchAccount(platform, accountInput, tokenInput) },
                                        shape = RoundedCornerShape(20.dp)
                                    ) {
                                        if (uiState.isImportingAccount && fetchResult == null) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp,
                                                color = MaterialTheme.colorScheme.onPrimary
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                        } else {
                                            Icon(Icons.Outlined.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                        }
                                        Text("拉取游戏列表", fontSize = 12.sp)
                                    }
                                }

                                AnimatedVisibility(visible = showTokenField) {
                                    OutlinedTextField(
                                        value = tokenInput,
                                        onValueChange = { tokenInput = it },
                                        enabled = !uiState.isImportingAccount,
                                        label = {
                                            Text(
                                                if (platform == ExternalAccountPlatform.BANGUMI) "Bangumi Access Token（仅本机请求用）"
                                                else "VNDB API Token（仅本机请求用）"
                                            )
                                        },
                                        singleLine = true,
                                        visualTransformation = PasswordVisualTransformation(),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }

                                if (uiState.accountImportStatus.isNotBlank()) {
                                    Text(
                                        text = uiState.accountImportStatus,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }

                    // Fetched items preview & import options
                    if (fetchResult != null && fetchResult.items.isNotEmpty()) {
                        item {
                            OutlinedCard(
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface)
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = buildString {
                                                append("账号「${fetchResult.accountLabel}」· 共 ${fetchResult.items.size} 部")
                                                if (fetchResult.isTruncated) {
                                                    append("（已达单次分页安全上限）")
                                                }
                                            },
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        val allShownSelected = displayedItems.isNotEmpty() && displayedItems.all { it.externalId in selectedIds }
                                        TextButton(
                                            enabled = !uiState.isImportingAccount,
                                            onClick = {
                                                val shownIds = displayedItems.map { it.externalId }.toSet()
                                                selectedIds = if (allShownSelected) selectedIds - shownIds else selectedIds + shownIds
                                            }
                                        ) {
                                            Text(if (allShownSelected) "取消全选" else "全选当前 (${displayedItems.size})", fontSize = 12.sp)
                                        }
                                    }

                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        item {
                                            FilterChip(
                                                selected = onlyNewFilter,
                                                onClick = { onlyNewFilter = !onlyNewFilter },
                                                label = { Text("仅看新作品 (${fetchResult.items.count { !it.isDuplicate }})", fontSize = 11.sp) },
                                                shape = RoundedCornerShape(8.dp)
                                            )
                                        }
                                        items(listOf(GameStatus.CLEARED, GameStatus.PLAYING, GameStatus.WISHLIST, GameStatus.ON_HOLD)) { st ->
                                            val count = fetchResult.items.count { it.entry.status == st }
                                            if (count > 0) {
                                                val sel = statusFilter == st
                                                FilterChip(
                                                    selected = sel,
                                                    onClick = { statusFilter = if (sel) null else st },
                                                    label = { Text("${st.label} ($count)", fontSize = 11.sp) },
                                                    shape = RoundedCornerShape(8.dp)
                                                )
                                            }
                                        }
                                    }

                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("同步补全已有作品信息", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                                            Text("不会覆盖本地角色进度与游戏时长，仅补全缺失的评分/社团/剧本家/画师", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        Switch(checked = updateExisting, enabled = !uiState.isImportingAccount, onCheckedChange = { updateExisting = it })
                                    }

                                    if (fetchResult.platform == ExternalAccountPlatform.BANGUMI) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text("自动拉取社团、剧本家与画师", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                                                Text("导入时并发抓取 Bangumi 完整条目详情（推荐开启）", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            Switch(checked = enrichBangumiCreators, enabled = !uiState.isImportingAccount, onCheckedChange = { enrichBangumiCreators = it })
                                        }
                                    }
                                }
                            }
                        }

                        items(displayedItems, key = { it.externalId }) { item ->
                            ImportedItemRow(
                                item = item,
                                checked = item.externalId in selectedIds,
                                enabled = !uiState.isImportingAccount,
                                onToggle = {
                                    selectedIds = if (item.externalId in selectedIds) {
                                        selectedIds - item.externalId
                                    } else {
                                        selectedIds + item.externalId
                                    }
                                }
                            )
                        }
                    }
                }

                // Bottom Commit Bar
                if (fetchResult != null && fetchResult.items.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Surface(color = MaterialTheme.colorScheme.surface) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "已选 ${selectedIds.size} 部作品",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            FilledTonalButton(
                                enabled = !uiState.isImportingAccount && selectedIds.isNotEmpty(),
                                onClick = {
                                    onCommitImport(selectedIds, updateExisting, enrichBangumiCreators, tokenInput, onDismiss)
                                },
                                shape = RoundedCornerShape(20.dp)
                            ) {
                                if (uiState.isImportingAccount) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("正在导入...")
                                } else {
                                    Text("确认导入 (${selectedIds.size})")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ImportedItemRow(
    item: ImportedAccountItem,
    checked: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit
) {
    val g = item.entry
    val statusColor = Color(g.status.colorHex)
    OutlinedCard(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onToggle),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, if (checked) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant),
        colors = CardDefaults.outlinedCardColors(
            containerColor = if (checked) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surface
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(checked = checked, enabled = enabled, onCheckedChange = { onToggle() })
            Box(
                modifier = Modifier
                    .width(44.dp)
                    .height(60.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center
            ) {
                GalLogImage(
                    urlOrPath = g.coverUrl,
                    contentDescription = g.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                ) {
                    Text(g.title.take(1), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                }
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = g.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Surface(
                        shape = RoundedCornerShape(5.dp),
                        color = if (item.isDuplicate) GoogleAmber.copy(alpha = 0.16f) else GoogleGreen.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = if (item.isDuplicate) "库中已有" else "新作品",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (item.isDuplicate) Color(0xFFB06000) else GoogleGreen,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                }
                val metaLine = buildList {
                    add(g.status.label)
                    if (g.brand.isNotBlank()) add(g.brand)
                    if (g.writers.isNotEmpty()) add("剧本:${g.writers.first()}")
                    if (g.artists.isNotEmpty()) add("画师:${g.artists.first()}")
                }.joinToString(" · ")
                Text(
                    text = metaLine,
                    style = MaterialTheme.typography.labelSmall,
                    color = statusColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (g.rating > 0f || g.review.isNotBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (g.rating > 0f) {
                            Icon(Icons.Rounded.Star, contentDescription = null, tint = GoogleAmber, modifier = Modifier.size(12.dp))
                            Text(String.format(Locale.US, "%.1f", g.rating), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                        if (g.review.isNotBlank()) {
                            Text(
                                text = g.review,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}
