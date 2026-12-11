package com.gallog.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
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
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gallog.app.data.CharacterRoute
import com.gallog.app.data.GameEntry
import com.gallog.app.data.GameStatus
import com.gallog.app.data.RouteStatus
import com.gallog.app.ui.components.GalLogImage
import com.gallog.app.ui.components.ShareCardGenerator
import com.gallog.app.ui.components.copyUriToPrivateImage
import com.gallog.app.ui.theme.GoogleBlue
import com.gallog.app.ui.theme.GoogleGreen
import com.gallog.app.ui.theme.GoogleRed
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun GameDetailScreen(
    game: GameEntry,
    isEnrichingArtwork: Boolean,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onUpdateGame: (GameEntry) -> Unit,
    onUpdateReview: (String) -> Unit,
    onEnrichArtwork: () -> Unit,
    onDeleteGame: () -> Unit,
    onUpdateRouteStatus: (String, RouteStatus) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onUpdateCharacterNote: (String, String) -> Unit,
    onUpdateCharacterAvatar: (String, String) -> Unit,
    onAddCustomCharacter: (String, String, String, String, String) -> Unit,
    onRemoveCharacter: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showEditGameDialog by remember { mutableStateOf(false) }
    var showAddCharDialog by remember { mutableStateOf(false) }
    var showAddTagDialog by remember { mutableStateOf(false) }
    var summaryExpanded by remember(game.id) { mutableStateOf(false) }
    var selectedCharacterForDetail by remember { mutableStateOf<CharacterRoute?>(null) }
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

    val missingAnyArtwork = game.coverUrl.isBlank() ||
        game.characters.isEmpty() ||
        game.characters.any { it.avatarUrl.isBlank() }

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
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                        }
                    },
                    actions = {
                        IconButton(
                            enabled = !isEnrichingArtwork,
                            onClick = onEnrichArtwork
                        ) {
                            if (isEnrichingArtwork) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(Icons.Outlined.AutoFixHigh, contentDescription = "联网补全封面与立绘")
                            }
                        }
                        IconButton(onClick = { showEditGameDialog = true }) {
                            Icon(Icons.Outlined.Edit, contentDescription = "编辑作品信息")
                        }
                        IconButton(onClick = {
                            scope.launch {
                                val res = ShareCardGenerator.shareSingleGamePoster(context, game)
                                res.onFailure {
                                    snackbarHostState.showSnackbar("海报生成失败：${it.message?.take(30) ?: "请重试"}")
                                }
                            }
                        }) {
                            Icon(Icons.Outlined.Share, contentDescription = "分享海报")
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
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Cover & Basic Info
            item {
                OutlinedCard(
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(modifier = Modifier.fillMaxWidth()) {
                            Box(
                                modifier = Modifier
                                    .width(104.dp)
                                    .height(146.dp)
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

                            Spacer(modifier = Modifier.width(14.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = game.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                if (game.originalTitle.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = game.originalTitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                if (game.brand.isNotBlank()) {
                                    Text(
                                        text = "社团：${game.brand}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                if (game.releaseDate.isNotBlank()) {
                                    Text(
                                        text = "发售：${game.releaseDate}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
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
                            }
                        }

                        if (missingAnyArtwork) {
                            Spacer(modifier = Modifier.height(10.dp))
                            FilledTonalButton(
                                enabled = !isEnrichingArtwork,
                                onClick = onEnrichArtwork,
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.AutoFixHigh,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isEnrichingArtwork) "正在联网补全封面与立绘..." else "一键联网补全封面与角色立绘",
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }

                        if (game.summary.isNotBlank()) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = game.summary,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = if (summaryExpanded) Int.MAX_VALUE else 4,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (game.summary.length > 90) {
                                Text(
                                    text = if (summaryExpanded) "收起简介" else "展开全文",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .padding(top = 4.dp)
                                        .clickable { summaryExpanded = !summaryExpanded }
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

            // 2. Status & Playtime
            item {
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
                                Text(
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

            // 3. Character Routes Section Header
            item {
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
                                    text = "角色立绘与剧情线进度",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "已通 ${game.clearedRouteCount} / ${game.characters.size} 条线 · 推进中 ${game.inProgressRouteCount} 条",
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
                        LinearProgressIndicator(
                            progress = { game.routeProgressRatio },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    }
                }
            }

            if (game.characters.isEmpty()) {
                item {
                    OutlinedCard(
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        colors = CardDefaults.outlinedCardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "暂未获取到角色列表，点击上方「一键联网补全」或「+ 添加角色」即可补充立绘与攻略路线。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(game.characters, key = { it.id }) { character ->
                    CharacterRouteCard(
                        character = character,
                        onStatusChange = { newStatus -> onUpdateRouteStatus(character.id, newStatus) },
                        onToggleFavorite = { onToggleFavorite(character.id) },
                        onInspect = { selectedCharacterForDetail = character }
                    )
                }
            }

            // 4. Multi-dimensional Rating & Review
            item {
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
                            label = { Text("个人推完感想 / 短评") },
                            placeholder = { Text("写下你对这部作品的感受、名场面或推荐理由...") },
                            minLines = 3,
                            maxLines = 6,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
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
        var cDesc by remember { mutableStateOf("") }
        var cAvatar by remember { mutableStateOf("") }
        val pickCharImgLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.GetContent()
        ) { uri ->
            if (uri != null) {
                scope.launch {
                    copyUriToPrivateImage(context, uri)?.let { savedPath ->
                        cAvatar = savedPath
                    }
                }
            }
        }
        AlertDialog(
            onDismissRequest = { showAddCharDialog = false },
            title = { Text("新增角色 / 剧情线") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(value = cName, onValueChange = { cName = it }, label = { Text("角色名 / 路线名 *") }, singleLine = true)
                    OutlinedTextField(value = cCv, onValueChange = { cCv = it }, label = { Text("CV 声优（选填）") }, singleLine = true)
                    OutlinedTextField(value = cRole, onValueChange = { cRole = it }, label = { Text("定位（如：女主角 / True End）") }, singleLine = true)
                    OutlinedTextField(value = cAvatar, onValueChange = { cAvatar = it }, label = { Text("立绘图片 URL（选填）") }, singleLine = true)
                    OutlinedButton(
                        onClick = { pickCharImgLauncher.launch("image/*") },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("从相册选择角色立绘", fontSize = 12.sp)
                    }
                    OutlinedTextField(value = cDesc, onValueChange = { cDesc = it }, label = { Text("角色简介（选填）") }, maxLines = 3)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onAddCustomCharacter(cName, cCv, cRole, cDesc, cAvatar)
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

    selectedCharacterForDetail?.let { ch ->
        val latest = game.characters.find { it.id == ch.id } ?: ch
        var noteText by remember(latest.id) { mutableStateOf(latest.note) }
        var avatarText by remember(latest.id, latest.avatarUrl) { mutableStateOf(latest.avatarUrl) }
        val pickAvatarLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.GetContent()
        ) { uri ->
            if (uri != null) {
                scope.launch {
                    copyUriToPrivateImage(context, uri)?.let { savedPath ->
                        avatarText = savedPath
                    }
                }
            }
        }

        AlertDialog(
            onDismissRequest = { selectedCharacterForDetail = null },
            title = {
                Column {
                    Text(latest.name, fontWeight = FontWeight.SemiBold)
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
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (avatarText.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp)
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
                        Text(latest.description, style = MaterialTheme.typography.bodySmall)
                    }
                    if (latest.clearedDate.isNotBlank()) {
                        Text(
                            text = "通关日期：${latest.clearedDate}",
                            style = MaterialTheme.typography.labelMedium,
                            color = GoogleGreen
                        )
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
                        onClick = { pickAvatarLauncher.launch("image/*") },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("从手机相册选择立绘", fontSize = 12.sp)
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
private fun EditGameInfoDialog(
    game: GameEntry,
    onDismiss: () -> Unit,
    onSave: (GameEntry) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var title by remember(game.id) { mutableStateOf(game.title) }
    var originalTitle by remember(game.id) { mutableStateOf(game.originalTitle) }
    var brand by remember(game.id) { mutableStateOf(game.brand) }
    var releaseDate by remember(game.id) { mutableStateOf(game.releaseDate) }
    var coverUrl by remember(game.id) { mutableStateOf(game.coverUrl) }
    var summary by remember(game.id) { mutableStateOf(game.summary) }

    val pickCoverLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                copyUriToPrivateImage(context, uri)?.let { savedPath ->
                    coverUrl = savedPath
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("编辑作品信息") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("游戏名称 *") }, singleLine = true)
                OutlinedTextField(value = originalTitle, onValueChange = { originalTitle = it }, label = { Text("原名") }, singleLine = true)
                OutlinedTextField(value = brand, onValueChange = { brand = it }, label = { Text("开发社团") }, singleLine = true)
                OutlinedTextField(value = releaseDate, onValueChange = { releaseDate = it }, label = { Text("发售日期") }, singleLine = true)
                OutlinedTextField(value = coverUrl, onValueChange = { coverUrl = it }, label = { Text("封面图片 URL / 本地路径") }, singleLine = true)
                OutlinedButton(
                    onClick = { pickCoverLauncher.launch("image/*") },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("从手机相册选择封面", fontSize = 12.sp)
                }
                OutlinedTextField(value = summary, onValueChange = { summary = it }, label = { Text("作品简介") }, maxLines = 4)
            }
        },
        confirmButton = {
            TextButton(
                enabled = title.isNotBlank(),
                onClick = {
                    onSave(
                        game.copy(
                            title = title.trim(),
                            originalTitle = originalTitle.trim(),
                            brand = brand.trim(),
                            releaseDate = releaseDate.trim(),
                            coverUrl = coverUrl.trim(),
                            summary = summary.trim()
                        )
                    )
                }
            ) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
private fun CharacterRouteCard(
    character: CharacterRoute,
    onStatusChange: (RouteStatus) -> Unit,
    onToggleFavorite: () -> Unit,
    onInspect: () -> Unit
) {
    val isCleared = character.status == RouteStatus.CLEARED
    val isInProgress = character.status == RouteStatus.IN_PROGRESS

    OutlinedCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onInspect),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(
            width = 1.dp,
            color = when {
                isInProgress -> GoogleBlue.copy(alpha = 0.45f)
                isCleared -> GoogleGreen.copy(alpha = 0.4f)
                else -> MaterialTheme.colorScheme.outlineVariant
            }
        ),
        colors = CardDefaults.outlinedCardColors(
            containerColor = when {
                isInProgress -> GoogleBlue.copy(alpha = 0.04f)
                isCleared -> GoogleGreen.copy(alpha = 0.04f)
                else -> MaterialTheme.colorScheme.surface
            }
        )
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

                // Standing-art portrait thumbnail framed to TopCenter (face & upper body)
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
                    if (character.avatarUrl.isNotBlank()) {
                        Text(
                            text = "点击查看立绘与攻略备注",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                IconButton(onClick = onToggleFavorite) {
                    Icon(
                        imageVector = if (character.isFavorite) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = "本命角色",
                        tint = if (character.isFavorite) GoogleRed else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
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
