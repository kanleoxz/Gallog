package com.gallog.app.ui.screens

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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.gallog.app.data.GameDomainLogic
import com.gallog.app.data.GameEntry
import com.gallog.app.data.RecommendationPosterOptions
import com.gallog.app.ui.components.GalLogImage
import com.gallog.app.ui.components.ShareCardGenerator
import com.gallog.app.ui.theme.GoogleAmber
import com.gallog.app.ui.theme.GoogleGreen
import com.gallog.desktop.platform.WindowsPlatform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

private const val MAX_RECOMMEND_GAMES = 12

@Composable
fun RecommendationPosterDialog(
    games: List<GameEntry>,
    nickname: String,
    initialSelectedIds: Set<String> = emptySet(),
    onDismiss: () -> Unit,
    onShowToast: (String) -> Unit
) {
    val scope = rememberCoroutineScope()

    val sortedGames = remember(games) {
        games.sortedWith(
            compareByDescending<GameEntry> { it.rating }
                .thenByDescending { it.playHours }
                .thenByDescending { it.updatedAt }
        )
    }

    val defaultSelection = remember(sortedGames, initialSelectedIds) {
        val validInitial = initialSelectedIds.intersect(sortedGames.map { it.id }.toSet())
        if (validInitial.isNotEmpty()) {
            validInitial.take(MAX_RECOMMEND_GAMES).toSet()
        } else {
            sortedGames.take(5).map { it.id }.toSet()
        }
    }

    val safeNickname = nickname.trim().ifBlank { "Galgame 旅人" }
    var selectedIds by remember(defaultSelection) { mutableStateOf(defaultSelection) }
    var posterTitle by remember(safeNickname) { mutableStateOf("$safeNickname 的 Galgame 推荐清单") }
    var includeReview by remember { mutableStateOf(true) }
    var includePlayedCharacters by remember { mutableStateOf(true) }
    var includePlayHours by remember { mutableStateOf(true) }

    var isGenerating by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    var generatedFile by remember { mutableStateOf<File?>(null) }

    val toggleGameSelection: (String) -> Unit = { id ->
        if (id in selectedIds) {
            selectedIds = selectedIds - id
        } else if (selectedIds.size >= MAX_RECOMMEND_GAMES) {
            onShowToast("单张推荐图最多支持勾选 $MAX_RECOMMEND_GAMES 部作品")
        } else {
            selectedIds = selectedIds + id
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .widthIn(min = 660.dp, max = 920.dp)
                .heightIn(min = 560.dp, max = 760.dp)
                .padding(16.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.background,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header Top Bar
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (generatedFile != null) {
                            IconButton(onClick = { generatedFile = null }) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = "返回调整",
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        } else {
                            Spacer(modifier = Modifier.width(6.dp))
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (generatedFile != null) "推荐图预览" else "一键生成游戏推荐图",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (generatedFile != null) {
                                    "可保存高清 PNG、复制到剪贴板粘贴发送，或用系统看图打开"
                                } else {
                                    "默认附带个人评分，可自由开关短评、已推角色与游玩时长"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        IconButton(onClick = onDismiss) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "关闭",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)

                val previewFile = generatedFile
                if (previewFile != null) {
                    // ===== Preview Step =====
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .widthIn(max = 620.dp)
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            GalLogImage(
                                urlOrPath = previewFile.absolutePath,
                                contentDescription = "游戏推荐长图预览",
                                contentScale = ContentScale.FillWidth,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("推荐图预览加载失败", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }

                    HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
                    Surface(color = MaterialTheme.colorScheme.surface) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    WindowsPlatform.openFileInSystem(previewFile)
                                        .onFailure { onShowToast("打开图片失败：${it.message?.take(30)}") }
                                },
                                shape = RoundedCornerShape(20.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("系统打开")
                            }

                            FilledTonalButton(
                                onClick = {
                                    scope.launch {
                                        WindowsPlatform.copyImageFileToClipboard(previewFile)
                                            .onSuccess { onShowToast("推荐图已复制到剪贴板，可直接 Ctrl+V 粘贴") }
                                            .onFailure { onShowToast("复制失败：${it.message?.take(30)}") }
                                    }
                                },
                                shape = RoundedCornerShape(20.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("复制图片")
                            }

                            Button(
                                enabled = !isSaving,
                                onClick = {
                                    scope.launch {
                                        isSaving = true
                                        val dest = WindowsPlatform.pickSaveFile("保存游戏推荐图", previewFile.name)
                                        if (dest != null) {
                                            val finalFile = if (dest.name.endsWith(".png", ignoreCase = true)) {
                                                dest
                                            } else {
                                                File(dest.parentFile, "${dest.name}.png")
                                            }
                                            runCatching {
                                                withContext(Dispatchers.IO) {
                                                    previewFile.copyTo(finalFile, overwrite = true)
                                                }
                                            }.onSuccess {
                                                onShowToast("推荐图已保存到：${finalFile.name}")
                                            }.onFailure {
                                                onShowToast("保存失败：${it.message?.take(30)}")
                                            }
                                        }
                                        isSaving = false
                                    }
                                },
                                shape = RoundedCornerShape(20.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (isSaving) "保存中..." else "保存 PNG")
                            }
                        }
                    }
                } else {
                    // ===== Configure & Select Step (Desktop 2-Column) =====
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .padding(20.dp),
                        horizontalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        // Left: Title & Display Options
                        Column(
                            modifier = Modifier
                                .weight(0.95f)
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            OutlinedTextField(
                                value = posterTitle,
                                onValueChange = { posterTitle = it },
                                label = { Text("推荐图标题") },
                                placeholder = { Text("例如：2026 必推神作清单") },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            )

                            OutlinedCard(
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface)
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "推荐图展示内容",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = GoogleAmber.copy(alpha = 0.16f)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Star,
                                                    contentDescription = null,
                                                    tint = GoogleAmber,
                                                    modifier = Modifier.size(13.dp)
                                                )
                                                Spacer(modifier = Modifier.width(3.dp))
                                                Text(
                                                    text = "默认附带评分",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                        }
                                    }

                                    OptionToggleRow(
                                        title = "附带个人短评",
                                        subtitle = "展示你在作品详情中写下的短评与感想",
                                        checked = includeReview,
                                        onCheckedChange = { includeReview = it }
                                    )
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                    OptionToggleRow(
                                        title = "展示已推角色",
                                        subtitle = "展示已通关与推进中的角色立绘头像及本命标记",
                                        checked = includePlayedCharacters,
                                        onCheckedChange = { includePlayedCharacters = it }
                                    )
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                    OptionToggleRow(
                                        title = "附带游玩时长",
                                        subtitle = "在每部推荐作品旁展示累计推图小时数",
                                        checked = includePlayHours,
                                        onCheckedChange = { includePlayHours = it }
                                    )
                                }
                            }
                        }

                        // Right: Game Checklist
                        Column(
                            modifier = Modifier
                                .weight(1.05f)
                                .fillMaxHeight()
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "勾选要推荐的游戏（${selectedIds.size}/${sortedGames.size}）",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    TextButton(
                                        onClick = {
                                            selectedIds = sortedGames.take(MAX_RECOMMEND_GAMES).map { it.id }.toSet()
                                        },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                    ) { Text("全选", fontSize = 12.sp) }
                                    TextButton(
                                        onClick = { selectedIds = emptySet() },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                    ) { Text("清空", fontSize = 12.sp) }
                                }
                            }
                            Spacer(modifier = Modifier.height(8.dp))

                            if (sortedGames.isEmpty()) {
                                OutlinedCard(
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface)
                                ) {
                                    Text(
                                        text = "作品库中还没有游戏，先添加几部作品后再来生成推荐图吧。",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(16.dp)
                                    )
                                }
                            } else {
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize(),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    items(sortedGames, key = { it.id }) { game ->
                                        val checked = game.id in selectedIds
                                        val playedCount = remember(game.characters) {
                                            GameDomainLogic.extractPlayedCharacters(game).size
                                        }
                                        SelectableGameRow(
                                            game = game,
                                            checked = checked,
                                            playedCharacterCount = playedCount,
                                            onToggle = { toggleGameSelection(game.id) }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
                    Surface(color = MaterialTheme.colorScheme.surface) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.End
                        ) {
                            Button(
                                enabled = selectedIds.isNotEmpty() && !isGenerating,
                                onClick = {
                                    val chosen = GameDomainLogic.selectGamesForRecommendation(
                                        allGames = sortedGames,
                                        selectedIds = selectedIds,
                                        maxCount = MAX_RECOMMEND_GAMES
                                    )
                                    if (chosen.isEmpty()) return@Button
                                    isGenerating = true
                                    scope.launch {
                                        val result = ShareCardGenerator.generateRecommendationPoster(
                                            nickname = safeNickname,
                                            games = chosen,
                                            options = RecommendationPosterOptions(
                                                posterTitle = posterTitle,
                                                includeReview = includeReview,
                                                includePlayedCharacters = includePlayedCharacters,
                                                includePlayHours = includePlayHours
                                            )
                                        )
                                        isGenerating = false
                                        result.onSuccess { file ->
                                            generatedFile = file
                                        }.onFailure { err ->
                                            onShowToast("生成推荐图失败：${err.message?.take(36) ?: "请重试"}")
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(22.dp),
                                modifier = Modifier.height(44.dp)
                            ) {
                                if (isGenerating) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("正在绘制高清推荐图与封面...", fontWeight = FontWeight.Medium)
                                } else {
                                    Icon(
                                        imageVector = Icons.Outlined.AutoAwesome,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (selectedIds.isEmpty()) "请先勾选至少 1 部作品" else "一键生成推荐图（已选 ${selectedIds.size} 部）",
                                        fontWeight = FontWeight.Medium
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

@Composable
private fun OptionToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SelectableGameRow(
    game: GameEntry,
    checked: Boolean,
    playedCharacterCount: Int,
    onToggle: () -> Unit
) {
    OutlinedCard(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onToggle),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            width = if (checked) 1.5.dp else 1.dp,
            color = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        colors = CardDefaults.outlinedCardColors(
            containerColor = if (checked) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.22f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = checked,
                onCheckedChange = { onToggle() }
            )

            Box(
                modifier = Modifier
                    .width(40.dp)
                    .height(54.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp)),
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
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = game.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (game.rating > 0f) "★${String.format(Locale.US, "%.1f", game.rating)}" else "未评分",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (game.rating > 0f) GoogleAmber else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(modifier = Modifier.height(3.dp))

                val detailParts = buildList {
                    add(String.format(Locale.US, "%.1fh", game.playHours))
                    if (playedCharacterCount > 0) add("已推 $playedCharacterCount 位角色")
                    if (game.review.isNotBlank()) add("有短评")
                }.joinToString(" · ")

                Text(
                    text = detailParts,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (game.review.isNotBlank()) GoogleGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
