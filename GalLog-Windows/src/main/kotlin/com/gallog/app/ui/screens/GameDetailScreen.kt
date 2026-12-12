package com.gallog.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.gallog.app.data.CharacterCategory
import com.gallog.app.data.CharacterRoute
import com.gallog.app.data.GameDomainLogic
import com.gallog.app.data.GameEntry
import com.gallog.app.data.GameStatus
import com.gallog.app.data.RouteStatus
import com.gallog.app.ui.components.AnimatedFavoriteHeartButton
import com.gallog.app.ui.components.AnimatedOdometerText
import com.gallog.app.ui.components.AnimatedRouteProgressBar
import com.gallog.app.ui.components.BindGameExecutableDialog
import com.gallog.app.ui.components.EditGameInfoDialog
import com.gallog.app.ui.components.GalLogImage
import com.gallog.app.ui.components.GalLogMotion
import com.gallog.app.ui.components.PosterPreviewDialog
import com.gallog.app.ui.components.ShareCardGenerator
import com.gallog.app.ui.components.bouncyScale
import com.gallog.app.ui.components.galLogSharedCover
import com.gallog.app.ui.theme.GoogleAmber
import com.gallog.app.ui.theme.GoogleBlue
import com.gallog.app.ui.theme.GoogleGreen
import com.gallog.app.ui.theme.GoogleRed
import com.gallog.desktop.platform.ActiveTrackingSession
import com.gallog.desktop.platform.WindowsPlatform
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun GameDetailScreen(
    game: GameEntry,
    isEnrichingArtwork: Boolean,
    activeTrackingSession: ActiveTrackingSession? = null,
    snackbarHostState: SnackbarHostState,
    onShowToast: (String) -> Unit,
    onBack: () -> Unit,
    onUpdateGame: (GameEntry) -> Unit,
    onUpdateReview: (String) -> Unit,
    onEnrichArtwork: () -> Unit,
    onDeleteGame: () -> Unit,
    onBindExecutable: (String, String, String) -> Unit = { _, _, _ -> },
    onLaunchGame: () -> Unit = {},
    onStartManualTimer: () -> Unit = {},
    onToggleTimerPause: () -> Unit = {},
    onStopAndSaveTimer: () -> Unit = {},
    onUpdateRouteStatus: (String, RouteStatus) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onUpdateCharacterNote: (String, String) -> Unit,
    onUpdateCharacterAvatar: (String, String) -> Unit,
    onUpdateCharacterCategory: (String, CharacterCategory) -> Unit = { _, _ -> },
    onAddCustomCharacter: (String, String, String, String, String, CharacterCategory) -> Unit,
    onRemoveCharacter: (String) -> Unit
) {
    val scope = rememberCoroutineScope()

    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showEditGameDialog by remember { mutableStateOf(false) }
    var showBindExeDialog by remember { mutableStateOf(false) }
    var showAddCharDialog by remember { mutableStateOf(false) }
    var showAddTagDialog by remember { mutableStateOf(false) }
    var summaryExpanded by remember(game.id) { mutableStateOf(false) }
    var selectedCharacterForDetail by remember { mutableStateOf<CharacterRoute?>(null) }
    var inspectingScreenshotIndex by remember(game.id) { mutableStateOf<Int?>(null) }
    var generatedPosterFile by remember { mutableStateOf<File?>(null) }
    var isGeneratingPoster by remember { mutableStateOf(false) }
    var isDeleting by remember(game.id) { mutableStateOf(false) }

    var reviewDraft by remember(game.id) { mutableStateOf(game.review) }
    val latestGame by rememberUpdatedState(game)
    val latestOnUpdateReview by rememberUpdatedState(onUpdateReview)

    LaunchedEffect(game.id, reviewDraft) {
        if (!isDeleting && reviewDraft != latestGame.review) {
            delay(500)
            if (!isDeleting) {
                latestOnUpdateReview(reviewDraft)
            }
        }
    }

    DisposableEffect(game.id) {
        onDispose {
            if (!isDeleting && reviewDraft != latestGame.review) {
                latestOnUpdateReview(reviewDraft)
            }
        }
    }

    val hasEnglishBio = remember(game.characters, game.summary) {
        fun looksEnglish(t: String): Boolean {
            if (t.length < 16) return false
            val han = t.count { it.code in 0x4E00..0x9FFF }
            val latin = t.count { it in 'A'..'Z' || it in 'a'..'z' }
            return latin >= 12 && han * 2 < latin
        }
        looksEnglish(game.summary) || game.characters.any { looksEnglish(it.description) }
    }

    val missingAnyArtwork = game.coverUrl.isBlank() ||
        game.screenshots.isEmpty() ||
        game.isAdult == null ||
        game.summary.isBlank() ||
        game.tags.isEmpty() ||
        game.writers.isEmpty() ||
        game.artists.isEmpty() ||
        game.characters.size <= 4 ||
        game.characters.any { it.avatarUrl.isBlank() } ||
        hasEnglishBio

    val sortedCharacters = remember(game.characters) {
        GameDomainLogic.sortCharactersByCategory(game.characters)
    }
    val routeCharactersList = remember(sortedCharacters) {
        sortedCharacters.filter { it.effectiveCategory == CharacterCategory.ROUTE }
    }
    val protagonistList = remember(sortedCharacters) {
        sortedCharacters.filter { it.effectiveCategory == CharacterCategory.PROTAGONIST }
    }
    val nonRouteList = remember(sortedCharacters) {
        sortedCharacters.filter { it.effectiveCategory == CharacterCategory.NON_ROUTE }
    }

    fun LazyListScope.leftColumnItems() {
        // 1. Cover & Basic Info
        item(key = "basic_info") {
            OutlinedCard(
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Box(
                            modifier = Modifier
                                .galLogSharedCover("cover_${game.id}")
                                .width(116.dp)
                                .height(162.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                                .clickable { showEditGameDialog = true },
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
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(16.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = game.title,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (game.originalTitle.isNotBlank()) {
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = game.originalTitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            if (game.brand.isNotBlank()) {
                                Text(
                                    text = "社团：${game.brand}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            if (game.writers.isNotEmpty()) {
                                Text(
                                    text = "剧本：${game.writers.joinToString(" / ")}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (game.artists.isNotEmpty()) {
                                Text(
                                    text = "画师：${game.artists.joinToString(" / ")}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (game.releaseDate.isNotBlank()) {
                                Text(
                                    text = "发售：${game.releaseDate}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer
                                ) {
                                    Text(
                                        text = game.sourceName,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                                game.isAdult?.let { adult ->
                                    val badgeColor = if (adult) GoogleRed else GoogleGreen
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = badgeColor.copy(alpha = 0.14f),
                                        border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.35f))
                                    ) {
                                        Text(
                                            text = if (adult) "18+" else "全年龄",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = badgeColor,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (missingAnyArtwork) {
                        Spacer(modifier = Modifier.height(12.dp))
                        FilledTonalButton(
                            enabled = !isEnrichingArtwork,
                            onClick = onEnrichArtwork,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AutoFixHigh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isEnrichingArtwork) "正在联网同步补全中..." else "一键联网补全中文简介、画面、分级与角色",
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        game.tags.forEach { tag ->
                            AssistChip(
                                onClick = { onUpdateGame(game.copy(tags = game.tags - tag)) },
                                label = { Text("#$tag ×", fontSize = 11.sp) },
                                shape = RoundedCornerShape(8.dp)
                            )
                        }
                        AssistChip(
                            onClick = { showAddTagDialog = true },
                            label = { Text("+ 标签", fontSize = 11.sp) },
                            shape = RoundedCornerShape(8.dp)
                        )
                    }
                }
            }
        }

        // 1.5 Dedicated Game Summary Card
        item(key = "summary_card") {
            OutlinedCard(
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier
                        .padding(16.dp)
                        .animateContentSize(animationSpec = spring(dampingRatio = 0.85f, stiffness = 420f))
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Outlined.Description,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "游戏简介",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    if (game.summary.isNotBlank()) {
                        Text(
                            text = game.summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = if (summaryExpanded) Int.MAX_VALUE else 5,
                            overflow = TextOverflow.Ellipsis,
                            lineHeight = 20.sp
                        )
                        if (game.summary.length > 100) {
                            Text(
                                text = if (summaryExpanded) "收起简介" else "展开全文",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .padding(top = 6.dp)
                                    .clickable { summaryExpanded = !summaryExpanded }
                            )
                        }
                    } else {
                        Text(
                            text = "暂无游戏简介，点击上方「一键联网补全」自动获取中文简介，或在编辑页面手动填写。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // 1.6 Game Screenshots Gallery Card
        if (game.screenshots.isNotEmpty()) {
            item(key = "screenshots_card") {
                OutlinedCard(
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Outlined.Collections,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "游戏画面（${game.screenshots.size} 张）",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Text(
                                text = "点击查看大图（支持 ← → 方向键切换）",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            itemsIndexed(game.screenshots) { idx, shotUrl ->
                                Box(
                                    modifier = Modifier
                                        .width(230.dp)
                                        .height(130.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                        .border(
                                            1.dp,
                                            MaterialTheme.colorScheme.outlineVariant,
                                            RoundedCornerShape(12.dp)
                                        )
                                        .clickable { inspectingScreenshotIndex = idx },
                                    contentAlignment = Alignment.Center
                                ) {
                                    GalLogImage(
                                        urlOrPath = shotUrl,
                                        contentDescription = "${game.title} 游戏画面 ${idx + 1}",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    ) {
                                        Text(
                                            text = "画面加载失败",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 1.7 Windows Game Launcher & Auto Playtime Tracker Card
        item(key = "launcher_tracker_card") {
            val activeForThisGame = activeTrackingSession?.takeIf { it.gameId == game.id }
            val isThisTracking = activeForThisGame != null
            OutlinedCard(
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(
                    1.dp,
                    if (isThisTracking) GoogleGreen.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outlineVariant
                ),
                colors = CardDefaults.outlinedCardColors(
                    containerColor = if (isThisTracking) {
                        GoogleGreen.copy(alpha = 0.06f)
                    } else {
                        MaterialTheme.colorScheme.surface
                    }
                )
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Outlined.Timer,
                                contentDescription = null,
                                tint = if (isThisTracking) GoogleGreen else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "本地启动与自动计时",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        if (activeForThisGame != null) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = GoogleGreen.copy(alpha = 0.16f)
                            ) {
                                Text(
                                    text = if (activeForThisGame.isPaused) {
                                        "已暂停 ${GameDomainLogic.formatTimerClock(activeForThisGame.displayElapsedSeconds)}"
                                    } else {
                                        "● 计时中 ${GameDomainLogic.formatTimerClock(activeForThisGame.displayElapsedSeconds)}"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = GoogleGreen,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }

                    val bindingDesc = when {
                        game.executablePath.isNotBlank() && game.processName.isNotBlank() ->
                            "程序：${game.executablePath}（进程：${game.processName}）"
                        game.executablePath.isNotBlank() ->
                            "程序：${game.executablePath}"
                        game.processName.isNotBlank() ->
                            "监测进程：${game.processName}"
                        else ->
                            "尚未绑定本地游戏 .exe，绑定后支持一键启动并在后台自动记录推图时长"
                    }
                    Text(
                        text = bindingDesc,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (activeForThisGame != null) {
                            FilledTonalButton(
                                onClick = onToggleTimerPause,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = if (activeForThisGame.isPaused) Icons.Outlined.PlayArrow else Icons.Outlined.Pause,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(if (activeForThisGame.isPaused) "继续计时" else "暂停", fontSize = 12.sp)
                            }
                            Button(
                                onClick = onStopAndSaveTimer,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Outlined.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("结束并保存", fontSize = 12.sp)
                            }
                        } else {
                            Button(
                                onClick = {
                                    if (game.executablePath.isNotBlank()) {
                                        onLaunchGame()
                                    } else {
                                        showBindExeDialog = true
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1.1f)
                            ) {
                                Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(if (game.executablePath.isNotBlank()) "启动游戏" else "绑定并启动", fontSize = 12.sp)
                            }
                            FilledTonalButton(
                                onClick = onStartManualTimer,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(0.95f)
                            ) {
                                Icon(Icons.Outlined.Timer, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("手动计时", fontSize = 12.sp)
                            }
                        }
                        OutlinedButton(
                            onClick = { showBindExeDialog = true },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Outlined.Link, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (game.hasLauncherBinding) "修改绑定" else "绑定程序", fontSize = 12.sp)
                        }
                    }

                    if (game.playSessions.isNotEmpty()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Text(
                            text = "最近游玩计时记录（共 ${game.playSessions.size} 次）",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            game.playSessions.take(5).forEach { s ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${s.date} · ${s.device}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = GameDomainLogic.formatDurationHuman(s.durationSeconds),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. Status & Playtime
        item(key = "status_playtime") {
            OutlinedCard(
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "游玩状态与时长",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        GameStatus.entries.forEach { st ->
                            val selected = game.status == st
                            val stColor = Color(st.colorHex)
                            FilterChip(
                                selected = selected,
                                onClick = { onUpdateGame(game.copy(status = st)) },
                                label = { Text(st.label, fontSize = 12.sp) },
                                shape = RoundedCornerShape(8.dp),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = stColor.copy(alpha = 0.14f),
                                    selectedLabelColor = stColor
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = selected,
                                    borderColor = MaterialTheme.colorScheme.outlineVariant,
                                    selectedBorderColor = stColor.copy(alpha = 0.35f)
                                )
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = "累计推图时长",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            AnimatedOdometerText(
                                text = "${String.format(Locale.US, "%.1f", game.playHours)} 小时",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(
                                onClick = {
                                    onUpdateGame(game.copy(playHours = (game.playHours - 0.5f).coerceAtLeast(0f)))
                                },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) { Text("-0.5h", fontSize = 12.sp) }
                            OutlinedButton(
                                onClick = { onUpdateGame(game.copy(playHours = game.playHours + 0.5f)) },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) { Text("+0.5h", fontSize = 12.sp) }
                            FilledTonalButton(
                                onClick = { onUpdateGame(game.copy(playHours = game.playHours + 2.0f)) },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) { Text("+2h", fontSize = 12.sp) }
                        }
                    }
                }
            }
        }

        // 4. Multi-dimensional Rating & Review
        item(key = "rating_review") {
            OutlinedCard(
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "综合评价与四维打分",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    RatingSliderRow(
                        label = "综合评分",
                        value = game.rating,
                        highlight = true,
                        onChange = { onUpdateGame(game.copy(rating = it)) }
                    )
                    RatingSliderRow(
                        label = "剧情深度",
                        value = game.dimensions.story,
                        onChange = { onUpdateGame(game.copy(dimensions = game.dimensions.copy(story = it))) }
                    )
                    RatingSliderRow(
                        label = "画风立绘",
                        value = game.dimensions.art,
                        onChange = { onUpdateGame(game.copy(dimensions = game.dimensions.copy(art = it))) }
                    )
                    RatingSliderRow(
                        label = "音乐配音",
                        value = game.dimensions.music,
                        onChange = { onUpdateGame(game.copy(dimensions = game.dimensions.copy(music = it))) }
                    )
                    RatingSliderRow(
                        label = "角色塑造",
                        value = game.dimensions.character,
                        onChange = { onUpdateGame(game.copy(dimensions = game.dimensions.copy(character = it))) }
                    )

                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = reviewDraft,
                        onValueChange = { reviewDraft = it },
                        label = { Text("个人推图短评与感想（自动保存）") },
                        placeholder = { Text("记录印象最深的场景、BGM、结局感想...") },
                        minLines = 3,
                        maxLines = 8,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }

    fun LazyListScope.rightCharacterItems() {
        item(key = "char_header") {
            OutlinedCard(
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = "角色立绘与剧情线进度（共 ${game.characters.size} 位）",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "可推线 ${game.clearedRouteCount} / ${game.routeCharacters.size} 已通 · 推进中 ${game.inProgressRouteCount} 条",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(onClick = { showAddCharDialog = true }) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("添加角色")
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    AnimatedRouteProgressBar(
                        progress = game.routeProgressRatio,
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                    )
                }
            }
        }

        if (sortedCharacters.isEmpty()) {
            item(key = "char_empty") {
                OutlinedCard(
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    colors = CardDefaults.outlinedCardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "暂未获取到角色列表，点击「一键联网补全」或「+ 添加角色」即可补充立绘与攻略路线。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            if (routeCharactersList.isNotEmpty()) {
                item(key = "group_route", contentType = "char_header") {
                    CharacterGroupHeader(
                        title = "可推角色 · 含个人剧情线",
                        count = routeCharactersList.size,
                        accentColor = GoogleBlue
                    )
                }
                items(
                    items = routeCharactersList,
                    key = { it.id },
                    contentType = { "route_card" }
                ) { character ->
                    CharacterRouteCard(
                        character = character,
                        modifier = Modifier.animateItem(
                            fadeInSpec = tween(180),
                            fadeOutSpec = tween(140),
                            placementSpec = GalLogMotion.ItemPlacementSpring
                        ),
                        onStatusChange = { newStatus -> onUpdateRouteStatus(character.id, newStatus) },
                        onToggleFavorite = { onToggleFavorite(character.id) },
                        onInspect = { selectedCharacterForDetail = character }
                    )
                }
            }

            if (protagonistList.isNotEmpty()) {
                item(key = "group_protagonist", contentType = "char_header") {
                    CharacterGroupHeader(
                        title = "主人公（玩家）",
                        count = protagonistList.size,
                        accentColor = GoogleAmber
                    )
                }
                items(
                    items = protagonistList,
                    key = { it.id },
                    contentType = { "info_card" }
                ) { character ->
                    CharacterInfoCard(
                        character = character,
                        badgeText = "主人公（玩家）",
                        badgeColor = GoogleAmber,
                        modifier = Modifier.animateItem(
                            fadeInSpec = tween(180),
                            fadeOutSpec = tween(140),
                            placementSpec = GalLogMotion.ItemPlacementSpring
                        ),
                        onToggleFavorite = { onToggleFavorite(character.id) },
                        onInspect = { selectedCharacterForDetail = character }
                    )
                }
            }

            if (nonRouteList.isNotEmpty()) {
                item(key = "group_non_route", contentType = "char_header") {
                    CharacterGroupHeader(
                        title = "无个人线 · 不可推角色",
                        count = nonRouteList.size,
                        accentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                items(
                    items = nonRouteList,
                    key = { it.id },
                    contentType = { "info_card" }
                ) { character ->
                    CharacterInfoCard(
                        character = character,
                        badgeText = "无个人线",
                        badgeColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.animateItem(
                            fadeInSpec = tween(180),
                            fadeOutSpec = tween(140),
                            placementSpec = GalLogMotion.ItemPlacementSpring
                        ),
                        onToggleFavorite = { onToggleFavorite(character.id) },
                        onInspect = { selectedCharacterForDetail = character }
                    )
                }
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            Column {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        titleContentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    title = {
                        Text(
                            text = game.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回作品库")
                        }
                    },
                    actions = {
                        TextButton(
                            enabled = !isEnrichingArtwork,
                            onClick = onEnrichArtwork
                        ) {
                            if (isEnrichingArtwork) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Outlined.AutoFixHigh, contentDescription = null, modifier = Modifier.size(17.dp))
                            }
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("联网补全")
                        }
                        TextButton(onClick = { showEditGameDialog = true }) {
                            Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("编辑")
                        }
                        TextButton(
                            enabled = !isGeneratingPoster,
                            onClick = {
                                isGeneratingPoster = true
                                scope.launch {
                                    val res = ShareCardGenerator.generateSingleGamePoster(game.copy(review = reviewDraft))
                                    isGeneratingPoster = false
                                    res.onSuccess { generatedPosterFile = it }
                                        .onFailure { onShowToast("海报生成失败：${it.message?.take(30)}") }
                                }
                            }
                        ) {
                            Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (isGeneratingPoster) "生成中..." else "档案海报")
                        }
                        IconButton(onClick = { showDeleteConfirm = true }) {
                            Icon(
                                Icons.Outlined.Delete,
                                contentDescription = "删除",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                )
                HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    ) { padding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (maxWidth >= 940.dp) {
                // Wide 2-Column Desktop Layout
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    LazyColumn(
                        modifier = Modifier
                            .weight(1.05f)
                            .fillMaxHeight(),
                        contentPadding = PaddingValues(vertical = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        leftColumnItems()
                    }

                    LazyColumn(
                        modifier = Modifier
                            .weight(0.95f)
                            .fillMaxHeight(),
                        contentPadding = PaddingValues(vertical = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        rightCharacterItems()
                    }
                }
            } else {
                // Narrow Single-Column Layout
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    leftColumnItems()
                    rightCharacterItems()
                }
            }
        }
    }

    generatedPosterFile?.let { file ->
        PosterPreviewDialog(
            title = "《${game.title}》推图档案海报",
            file = file,
            onDismiss = { generatedPosterFile = null },
            onShowToast = onShowToast
        )
    }

    if (showEditGameDialog) {
        EditGameInfoDialog(
            game = game.copy(review = reviewDraft),
            onDismiss = { showEditGameDialog = false },
            onSave = { updated ->
                onUpdateGame(updated.copy(review = reviewDraft))
                showEditGameDialog = false
            }
        )
    }

    if (showBindExeDialog) {
        BindGameExecutableDialog(
            game = game,
            onDismiss = { showBindExeDialog = false },
            onSave = { exe, proc, args ->
                onBindExecutable(exe, proc, args)
                showBindExeDialog = false
            }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("删除作品记录") },
            text = { Text("确定要删除《${game.title}》及其全部角色线进度吗？此操作无法撤销。") },
            confirmButton = {
                TextButton(onClick = {
                    isDeleting = true
                    showDeleteConfirm = false
                    onDeleteGame()
                }) { Text("确认删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("取消") }
            }
        )
    }

    if (showAddTagDialog) {
        var tagInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddTagDialog = false },
            title = { Text("添加自定义标签") },
            text = {
                OutlinedTextField(
                    value = tagInput,
                    onValueChange = { tagInput = it },
                    placeholder = { Text("例如：纯爱、悬疑、催泪") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp)
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val newTags = tagInput
                        .split(",", "，", " ", "/")
                        .map { it.trim().trimStart('#').trim() }
                        .filter { it.isNotBlank() && !game.tags.contains(it) }
                        .distinct()
                    if (newTags.isNotEmpty()) {
                        onUpdateGame(game.copy(tags = game.tags + newTags, review = reviewDraft))
                    }
                    showAddTagDialog = false
                }) { Text("添加") }
            },
            dismissButton = {
                TextButton(onClick = { showAddTagDialog = false }) { Text("取消") }
            }
        )
    }

    if (showAddCharDialog) {
        var cName by remember { mutableStateOf("") }
        var cCv by remember { mutableStateOf("") }
        var cRole by remember { mutableStateOf("女主角") }
        var cCategory by remember { mutableStateOf(CharacterCategory.ROUTE) }
        var cDesc by remember { mutableStateOf("") }
        var cAvatar by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showAddCharDialog = false },
            title = { Text("新增角色 / 剧情线") },
            text = {
                Column(
                    modifier = Modifier
                        .width(460.dp)
                        .heightIn(max = 520.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = cName,
                        onValueChange = { cName = it },
                        label = { Text("角色名 / 路线名 *") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("角色分类", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        CharacterCategory.entries.forEach { cat ->
                            FilterChip(
                                selected = cCategory == cat,
                                onClick = {
                                    cCategory = cat
                                    cRole = when (cat) {
                                        CharacterCategory.ROUTE -> "女主角"
                                        CharacterCategory.PROTAGONIST -> "主人公（玩家）"
                                        CharacterCategory.NON_ROUTE -> "无个人线 / 配角"
                                    }
                                },
                                label = { Text(cat.label, fontSize = 11.sp) },
                                shape = RoundedCornerShape(8.dp)
                            )
                        }
                    }
                    OutlinedTextField(
                        value = cCv,
                        onValueChange = { cCv = it },
                        label = { Text("CV 声优（选填）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = cRole,
                        onValueChange = { cRole = it },
                        label = { Text("定位（如：女主角 / 配角）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = cAvatar,
                        onValueChange = { cAvatar = it },
                        label = { Text("立绘图片 URL（选填）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                WindowsPlatform.pickImageAndCopyToLocal()?.let { savedPath ->
                                    cAvatar = savedPath
                                }
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("从本地电脑选择角色立绘", fontSize = 12.sp)
                    }
                    OutlinedTextField(
                        value = cDesc,
                        onValueChange = { cDesc = it },
                        label = { Text("角色简介（选填）") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onAddCustomCharacter(cName, cCv, cRole, cDesc, cAvatar, cCategory)
                        showAddCharDialog = false
                    },
                    enabled = cName.isNotBlank()
                ) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { showAddCharDialog = false }) { Text("取消") }
            }
        )
    }

    // Telegram-style Full-screen Screenshot Lightbox with spring transitions, drag-to-dismiss, and keyboard arrows
    inspectingScreenshotIndex?.let { startIdx ->
        val shots = game.screenshots
        if (shots.isNotEmpty()) {
            var currentIdx by remember(startIdx, shots) { mutableStateOf(startIdx.coerceIn(0, shots.lastIndex)) }
            var slideForward by remember { mutableStateOf(true) }
            val dragOffsetY = remember { Animatable(0f) }
            val dismissThresholdPx = with(LocalDensity.current) { 140.dp.toPx() }

            Dialog(
                onDismissRequest = { inspectingScreenshotIndex = null },
                properties = DialogProperties(usePlatformDefaultWidth = false)
            ) {
                val dragProgress = (abs(dragOffsetY.value) / (dismissThresholdPx * 2.2f)).coerceIn(0f, 1f)
                val backdropAlpha = (0.92f * (1f - dragProgress * 0.72f)).coerceIn(0.22f, 0.92f)
                val imgScale = 1f - dragProgress * 0.14f

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = backdropAlpha))
                        .onPreviewKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown) {
                                when (event.key) {
                                    Key.DirectionLeft -> {
                                        slideForward = false
                                        currentIdx = if (currentIdx > 0) currentIdx - 1 else shots.lastIndex
                                        true
                                    }
                                    Key.DirectionRight -> {
                                        slideForward = true
                                        currentIdx = if (currentIdx < shots.lastIndex) currentIdx + 1 else 0
                                        true
                                    }
                                    Key.Escape -> {
                                        inspectingScreenshotIndex = null
                                        true
                                    }
                                    else -> false
                                }
                            } else {
                                false
                            }
                        }
                        .pointerInput(Unit) {
                            detectVerticalDragGestures(
                                onDragEnd = {
                                    if (abs(dragOffsetY.value) > dismissThresholdPx) {
                                        inspectingScreenshotIndex = null
                                    } else {
                                        scope.launch {
                                            dragOffsetY.animateTo(0f, animationSpec = GalLogMotion.SpatialSpring)
                                        }
                                    }
                                },
                                onDragCancel = {
                                    scope.launch {
                                        dragOffsetY.animateTo(0f, animationSpec = GalLogMotion.SpatialSpring)
                                    }
                                },
                                onVerticalDrag = { _, dragAmount ->
                                    scope.launch {
                                        dragOffsetY.snapTo(dragOffsetY.value + dragAmount)
                                    }
                                }
                            )
                        }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { inspectingScreenshotIndex = null }
                ) {
                    AnimatedContent(
                        targetState = currentIdx,
                        transitionSpec = {
                            val dir = if (slideForward) 1 else -1
                            (slideInHorizontally(animationSpec = GalLogMotion.IntOffsetSpring) { w -> (w * 0.18f * dir).toInt() } +
                                fadeIn(tween(180)))
                                .togetherWith(
                                    slideOutHorizontally(animationSpec = GalLogMotion.IntOffsetSpring) { w -> (-w * 0.18f * dir).toInt() } +
                                        fadeOut(tween(140))
                                )
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                translationY = dragOffsetY.value
                                scaleX = imgScale
                                scaleY = imgScale
                            },
                        label = "desktop_lightbox_shot"
                    ) { idx ->
                        GalLogImage(
                            urlOrPath = shots[idx],
                            contentDescription = "${game.title} 画面 ${idx + 1}",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 48.dp, vertical = 72.dp)
                        ) {
                            Text("图片加载失败", color = Color.White)
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter)
                            .graphicsLayer { alpha = (1f - dragProgress * 1.5f).coerceIn(0f, 1f) }
                            .padding(horizontal = 24.dp, vertical = 20.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = Color.White.copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = "游戏画面 ${currentIdx + 1} / ${shots.size} · ← → 切换 · 上下拖拽或 Esc 关闭",
                                color = Color.White,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                        IconButton(onClick = { inspectingScreenshotIndex = null }) {
                            Icon(Icons.Rounded.Close, contentDescription = "关闭", tint = Color.White)
                        }
                    }

                    if (shots.size > 1) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.BottomCenter)
                                .graphicsLayer { alpha = (1f - dragProgress * 1.5f).coerceIn(0f, 1f) }
                                .padding(bottom = 28.dp, start = 32.dp, end = 32.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            FilledTonalButton(
                                onClick = {
                                    slideForward = false
                                    currentIdx = if (currentIdx > 0) currentIdx - 1 else shots.lastIndex
                                },
                                shape = RoundedCornerShape(20.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = null)
                                Text("上一张")
                            }
                            FilledTonalButton(
                                onClick = {
                                    slideForward = true
                                    currentIdx = if (currentIdx < shots.lastIndex) currentIdx + 1 else 0
                                },
                                shape = RoundedCornerShape(20.dp)
                            ) {
                                Text("下一张")
                                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null)
                            }
                        }
                    }
                }
            }
        }
    }

    selectedCharacterForDetail?.let { ch ->
        val latest = game.characters.find { it.id == ch.id } ?: ch
        var noteText by remember(latest.id) { mutableStateOf(latest.note) }
        var avatarText by remember(latest.id, latest.avatarUrl) { mutableStateOf(latest.avatarUrl) }

        AlertDialog(
            onDismissRequest = { selectedCharacterForDetail = null },
            title = {
                Column {
                    Text(latest.name, fontWeight = FontWeight.SemiBold)
                    if (latest.originalName.isNotBlank()) {
                        Text(
                            text = latest.originalName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (latest.cv.isNotBlank() || latest.role.isNotBlank()) {
                        Text(
                            text = listOfNotNull(
                                latest.cv.takeIf { it.isNotBlank() }?.let { "CV: $it" },
                                latest.role.takeIf { it.isNotBlank() }
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .width(480.dp)
                        .heightIn(max = 540.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (avatarText.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(240.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            GalLogImage(
                                urlOrPath = avatarText,
                                contentDescription = latest.name,
                                contentScale = ContentScale.Fit,
                                alignment = Alignment.Center,
                                modifier = Modifier.fillMaxSize()
                            ) {
                                Text(
                                    text = "立绘加载失败，可更换图片",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    if (latest.description.isNotBlank()) {
                        Text(
                            text = latest.description,
                            style = MaterialTheme.typography.bodySmall,
                            lineHeight = 19.sp
                        )
                    }
                    if (latest.clearedDate.isNotBlank()) {
                        Text(
                            text = "通关日期：${latest.clearedDate}",
                            style = MaterialTheme.typography.labelMedium,
                            color = GoogleGreen
                        )
                    }

                    Text(
                        text = "剧情线分类（可手动调整归属）",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        CharacterCategory.entries.forEach { cat ->
                            FilterChip(
                                selected = latest.effectiveCategory == cat,
                                onClick = { onUpdateCharacterCategory(latest.id, cat) },
                                label = { Text(cat.label, fontSize = 11.sp) },
                                shape = RoundedCornerShape(8.dp)
                            )
                        }
                    }

                    OutlinedTextField(
                        value = avatarText,
                        onValueChange = { avatarText = it },
                        label = { Text("角色立绘 URL / 本地路径") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                WindowsPlatform.pickImageAndCopyToLocal()?.let { savedPath ->
                                    avatarText = savedPath
                                }
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("从本地电脑选择立绘图片", fontSize = 12.sp)
                    }

                    OutlinedTextField(
                        value = noteText,
                        onValueChange = { noteText = it },
                        label = { Text("该角色线感想 / 攻略备注") },
                        minLines = 3,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (avatarText.trim() != latest.avatarUrl) {
                        onUpdateCharacterAvatar(latest.id, avatarText)
                    }
                    onUpdateCharacterNote(latest.id, noteText)
                    selectedCharacterForDetail = null
                }) { Text("保存") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        onRemoveCharacter(latest.id)
                        selectedCharacterForDetail = null
                    }) { Text("移除角色", color = MaterialTheme.colorScheme.error) }
                    TextButton(onClick = { selectedCharacterForDetail = null }) { Text("关闭") }
                }
            }
        )
    }
}

@Composable
private fun CharacterRouteCard(
    character: CharacterRoute,
    modifier: Modifier = Modifier,
    onStatusChange: (RouteStatus) -> Unit,
    onToggleFavorite: () -> Unit,
    onInspect: () -> Unit
) {
    val isCleared = character.status == RouteStatus.CLEARED
    val isInProgress = character.status == RouteStatus.IN_PROGRESS
    val interactionSource = remember { MutableInteractionSource() }
    val borderColor by animateColorAsState(
        targetValue = when {
            isInProgress -> GoogleBlue.copy(alpha = 0.45f)
            isCleared -> GoogleGreen.copy(alpha = 0.4f)
            else -> MaterialTheme.colorScheme.outlineVariant
        },
        animationSpec = tween(220),
        label = "desktop_route_border"
    )
    val containerColor by animateColorAsState(
        targetValue = when {
            isInProgress -> GoogleBlue.copy(alpha = 0.05f)
            isCleared -> GoogleGreen.copy(alpha = 0.05f)
            else -> MaterialTheme.colorScheme.surface
        },
        animationSpec = tween(220),
        label = "desktop_route_bg"
    )

    OutlinedCard(
        modifier = modifier
            .fillMaxWidth()
            .bouncyScale(interactionSource, pressedScale = 0.988f)
            .clip(RoundedCornerShape(16.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onInspect
            ),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(width = 1.dp, color = borderColor),
        colors = CardDefaults.outlinedCardColors(containerColor = containerColor)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = isCleared,
                    onCheckedChange = { checked ->
                        onStatusChange(if (checked) RouteStatus.CLEARED else RouteStatus.NOT_STARTED)
                    }
                )

                Box(
                    modifier = Modifier
                        .width(52.dp)
                        .height(70.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    GalLogImage(
                        urlOrPath = character.avatarUrl,
                        contentDescription = character.name,
                        contentScale = ContentScale.Crop,
                        alignment = Alignment.TopCenter,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Text(
                            text = character.name.take(1),
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = character.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (character.originalName.isNotBlank()) {
                        Text(
                            text = character.originalName,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    val sub = listOfNotNull(
                        character.cv.takeIf { it.isNotBlank() }?.let { "CV: $it" },
                        character.role.takeIf { it.isNotBlank() }
                    ).joinToString(" · ")
                    if (sub.isNotBlank()) {
                        Text(
                            text = sub,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (character.description.isNotBlank()) {
                        Text(
                            text = character.description,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            lineHeight = 15.sp,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    } else if (character.avatarUrl.isNotBlank()) {
                        Text(
                            text = "点击查看立绘与攻略备注",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                AnimatedFavoriteHeartButton(
                    isFavorite = character.isFavorite,
                    onClick = onToggleFavorite
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RouteStatus.entries.forEach { st ->
                    val selected = character.status == st
                    val stColor = Color(st.colorHex)
                    FilterChip(
                        selected = selected,
                        onClick = { onStatusChange(st) },
                        label = { Text(st.label, fontSize = 11.sp) },
                        shape = RoundedCornerShape(8.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = stColor.copy(alpha = 0.14f),
                            selectedLabelColor = stColor
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selected,
                            borderColor = MaterialTheme.colorScheme.outlineVariant,
                            selectedBorderColor = stColor.copy(alpha = 0.35f)
                        )
                    )
                }
            }

            if (character.note.isNotBlank()) {
                Text(
                    text = "备注：${character.note}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 12.dp, top = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun CharacterGroupHeader(
    title: String,
    count: Int,
    accentColor: Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 2.dp, start = 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(accentColor)
        )
        Text(
            text = "$title ($count)",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun CharacterInfoCard(
    character: CharacterRoute,
    badgeText: String,
    badgeColor: Color,
    modifier: Modifier = Modifier,
    onToggleFavorite: () -> Unit,
    onInspect: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    OutlinedCard(
        modifier = modifier
            .fillMaxWidth()
            .bouncyScale(interactionSource, pressedScale = 0.988f)
            .clip(RoundedCornerShape(16.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onInspect
            ),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(48.dp)
                    .height(64.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                GalLogImage(
                    urlOrPath = character.avatarUrl,
                    contentDescription = character.name,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxSize()
                ) {
                    Text(
                        text = character.name.take(1),
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = character.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = badgeColor.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = badgeText,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            color = badgeColor,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                if (character.originalName.isNotBlank()) {
                    Text(
                        text = character.originalName,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (character.cv.isNotBlank()) {
                    Text(
                        text = "CV: ${character.cv}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (character.description.isNotBlank()) {
                    Text(
                        text = character.description,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        lineHeight = 15.sp,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }

            AnimatedFavoriteHeartButton(
                isFavorite = character.isFavorite,
                onClick = onToggleFavorite
            )
        }
    }
}

@Composable
private fun RatingSliderRow(
    label: String,
    value: Float,
    highlight: Boolean = false,
    onChange: (Float) -> Unit
) {
    var sliderPos by remember(value) { mutableFloatStateOf(value) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = if (highlight) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodySmall,
                fontWeight = if (highlight) FontWeight.SemiBold else FontWeight.Normal,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = String.format(Locale.US, "%.1f / 10", sliderPos),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Slider(
            value = sliderPos,
            onValueChange = { raw ->
                sliderPos = (raw * 2f).roundToInt() / 2f
            },
            onValueChangeFinished = {
                if (sliderPos != value) {
                    onChange(sliderPos)
                }
            },
            valueRange = 0f..10f,
            steps = 19
        )
    }
}
