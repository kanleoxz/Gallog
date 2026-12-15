package com.gallog.app.ui.screens

import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Business
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gallog.app.data.GameEntry
import com.gallog.app.data.GameStatus
import com.gallog.app.data.RouteStatus
import com.gallog.app.ui.components.AnimatedOdometerText
import com.gallog.app.ui.components.BrandProfileCard
import com.gallog.app.ui.components.FourDimensionRadarChart
import com.gallog.app.ui.components.GalLogImage
import com.gallog.app.ui.components.GalLogMotion
import com.gallog.app.ui.components.GameCalendarCard
import com.gallog.app.ui.components.HorizontalRankBar
import com.gallog.app.ui.components.MonthlyTrendChart
import com.gallog.app.ui.components.PieSlice
import com.gallog.app.ui.components.PosterPreviewDialog
import com.gallog.app.ui.components.RatingBarChart
import com.gallog.app.ui.components.ShareCardGenerator
import com.gallog.app.ui.components.StatusDonutChart
import com.gallog.app.ui.theme.GoogleAmber
import com.gallog.app.ui.theme.GoogleBlue
import com.gallog.app.ui.theme.GoogleGreen
import com.gallog.app.ui.theme.GoogleRed
import com.gallog.app.ui.viewmodel.GalLogUiState
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

@Composable
fun DashboardScreen(
    uiState: GalLogUiState,
    onShowToast: (String) -> Unit,
    onOpenRecommendPoster: () -> Unit = {},
    onOpenAnnualReport: () -> Unit = {},
    onGameClick: (String) -> Unit = {},
    onEnsureBrandProfile: (String) -> Unit = {},
    onRefreshBrandProfile: (String) -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    var isGeneratingPoster by remember { mutableStateOf(false) }
    var generatedPosterFile by remember { mutableStateOf<File?>(null) }
    var selectedBrand by remember { mutableStateOf<String?>(null) }
    var selectedWriter by remember { mutableStateOf<String?>(null) }
    var selectedArtist by remember { mutableStateOf<String?>(null) }

    val allBrands = uiState.allBrands
    LaunchedEffect(uiState.games) {
        if (selectedBrand != null && uiState.games.none { it.brand.trim() == selectedBrand }) {
            selectedBrand = null
        }
        if (selectedWriter != null && uiState.games.none { g -> g.writers.any { it.trim() == selectedWriter } }) {
            selectedWriter = null
        }
        if (selectedArtist != null && uiState.games.none { g -> g.artists.any { it.trim() == selectedArtist } }) {
            selectedArtist = null
        }
    }
    LaunchedEffect(selectedBrand) {
        selectedBrand?.let { onEnsureBrandProfile(it) }
    }

    val games = remember(uiState.games, selectedBrand, selectedWriter, selectedArtist) {
        uiState.games.filter { g ->
            val brandOk = selectedBrand == null || g.brand.trim() == selectedBrand
            val writerOk = selectedWriter == null || g.writers.any { it.trim() == selectedWriter }
            val artistOk = selectedArtist == null || g.artists.any { it.trim() == selectedArtist }
            brandOk && writerOk && artistOk
        }
    }
    val totalGames = games.size
    val clearedGames = games.count { it.status == GameStatus.CLEARED || it.status == GameStatus.ALL_CLEAR }
    val totalClearedRoutes = games.sumOf { it.clearedRouteCount }
    val totalRoutes = games.sumOf { it.routeCharacters.size }
    val totalHours = games.sumOf { it.playHours.toDouble() }
    val ratedGames = games.filter { it.rating > 0f }
    val avgRating = if (ratedGames.isEmpty()) 0.0 else ratedGames.map { it.rating.toDouble() }.average()

    val statusSlices = GameStatus.entries.map { st ->
        PieSlice(
            label = st.label,
            count = games.count { it.status == st },
            color = Color(st.colorHex)
        )
    }

    val ratingBuckets = listOf(
        "≤5" to ratedGames.count { it.rating <= 5f },
        "6" to ratedGames.count { it.rating > 5f && it.rating <= 6.5f },
        "7" to ratedGames.count { it.rating > 6.5f && it.rating <= 7.5f },
        "8" to ratedGames.count { it.rating > 7.5f && it.rating <= 8.5f },
        "9" to ratedGames.count { it.rating > 8.5f && it.rating < 9.5f },
        "9.5+" to ratedGames.count { it.rating >= 9.5f }
    )

    val avgStory = if (ratedGames.isEmpty()) 0f else ratedGames.map { it.dimensions.story }.average().toFloat()
    val avgArt = if (ratedGames.isEmpty()) 0f else ratedGames.map { it.dimensions.art }.average().toFloat()
    val avgMusic = if (ratedGames.isEmpty()) 0f else ratedGames.map { it.dimensions.music }.average().toFloat()
    val avgChar = if (ratedGames.isEmpty()) 0f else ratedGames.map { it.dimensions.character }.average().toFloat()

    val monthlyPoints = buildLast6MonthsTrend(games)

    val topBrands = games
        .map { it.brand.trim() }
        .filter { it.isNotBlank() }
        .groupingBy { it }
        .eachCount()
        .entries
        .sortedByDescending { it.value }
        .take(5)

    val topWriters = games
        .flatMap { it.writers }
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .groupingBy { it }
        .eachCount()
        .entries
        .sortedByDescending { it.value }
        .take(5)

    val topArtists = games
        .flatMap { it.artists }
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .groupingBy { it }
        .eachCount()
        .entries
        .sortedByDescending { it.value }
        .take(5)

    val topTags = games
        .flatMap { it.tags }
        .groupingBy { it }
        .eachCount()
        .entries
        .sortedByDescending { it.value }
        .take(5)

    val favoriteCharacters = games.flatMap { g ->
        g.characters.filter { it.isFavorite }.map { ch -> Pair(g.title, ch) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = uiState.settings.playerNickname.take(1).ifBlank { "G" },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            val headerTitle = when {
                                selectedWriter != null -> "剧本家：$selectedWriter"
                                selectedArtist != null -> "画师：$selectedArtist"
                                selectedBrand != null -> "$selectedBrand · 会社数据统计"
                                else -> "${uiState.settings.playerNickname} 的数据看板"
                            }
                            Text(
                                text = headerTitle,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "均分 ${String.format(Locale.US, "%.1f", avgRating)} · 可推线攻略率 ${if (totalRoutes == 0) 0 else (totalClearedRoutes * 100 / totalRoutes)}%",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (games.isNotEmpty()) {
                            FilledTonalButton(
                                onClick = onOpenAnnualReport,
                                shape = RoundedCornerShape(20.dp),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                            ) {
                                Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = GoogleAmber, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("年度总结海报", style = MaterialTheme.typography.labelMedium)
                            }
                            FilledTonalButton(
                                onClick = onOpenRecommendPoster,
                                shape = RoundedCornerShape(20.dp),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                            ) {
                                Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("游戏推荐图", style = MaterialTheme.typography.labelMedium)
                            }
                        }

                        FilledTonalButton(
                            enabled = !isGeneratingPoster && games.isNotEmpty(),
                            onClick = {
                                isGeneratingPoster = true
                                scope.launch {
                                    val posterNick = if (selectedBrand != null) {
                                        "${uiState.settings.playerNickname} ($selectedBrand)"
                                    } else {
                                        uiState.settings.playerNickname
                                    }
                                    val res = ShareCardGenerator.generateDashboardPoster(
                                        nickname = posterNick,
                                        games = games
                                    )
                                    isGeneratingPoster = false
                                    res.onSuccess { generatedPosterFile = it }
                                        .onFailure { onShowToast("生成海报失败：${it.message?.take(30) ?: "请重试"}") }
                                }
                            },
                            shape = RoundedCornerShape(20.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (isGeneratingPoster) "生成中..." else "数据海报", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }

                // Per-Company & Creator Data Scope Selector
                if (allBrands.isNotEmpty() || selectedWriter != null || selectedArtist != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        selectedWriter?.let { w ->
                            item(key = "active_writer") {
                                FilterChip(
                                    selected = true,
                                    onClick = { selectedWriter = null },
                                    label = { Text("剧本: $w ×", fontSize = 12.sp) },
                                    shape = RoundedCornerShape(8.dp),
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = Color(0xFF8430CE).copy(alpha = 0.16f),
                                        selectedLabelColor = Color(0xFF8430CE)
                                    )
                                )
                            }
                        }
                        selectedArtist?.let { a ->
                            item(key = "active_artist") {
                                FilterChip(
                                    selected = true,
                                    onClick = { selectedArtist = null },
                                    label = { Text("画师: $a ×", fontSize = 12.sp) },
                                    shape = RoundedCornerShape(8.dp),
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = Color(0xFFE91E63).copy(alpha = 0.16f),
                                        selectedLabelColor = Color(0xFFE91E63)
                                    )
                                )
                            }
                        }
                        item {
                            FilterChip(
                                selected = selectedBrand == null && selectedWriter == null && selectedArtist == null,
                                onClick = {
                                    selectedBrand = null
                                    selectedWriter = null
                                    selectedArtist = null
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Outlined.Business,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp)
                                    )
                                },
                                label = { Text("全部会社 (${uiState.games.size})", fontSize = 12.sp) },
                                shape = RoundedCornerShape(8.dp),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = selectedBrand == null,
                                    borderColor = MaterialTheme.colorScheme.outlineVariant
                                )
                            )
                        }
                        items(allBrands) { (brand, count) ->
                            val isSel = selectedBrand == brand
                            FilterChip(
                                selected = isSel,
                                onClick = { selectedBrand = if (isSel) null else brand },
                                label = { Text("$brand ($count)", fontSize = 12.sp) },
                                shape = RoundedCornerShape(8.dp),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = isSel,
                                    borderColor = MaterialTheme.colorScheme.outlineVariant
                                )
                            )
                        }
                    }
                }
            }
        }
        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isWide = maxWidth >= 900.dp

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                selectedBrand?.let { brand ->
                    item(key = "dash_brand_$brand", contentType = "brand_profile") {
                        Box(
                            modifier = Modifier.animateItem(
                                fadeInSpec = tween(180),
                                fadeOutSpec = tween(140),
                                placementSpec = GalLogMotion.ItemPlacementSpring
                            )
                        ) {
                            BrandProfileCard(
                                brandName = brand,
                                brandGames = games,
                                profile = uiState.brandProfiles[brand],
                                isLoading = brand in uiState.loadingBrands,
                                onRefresh = { onRefreshBrandProfile(brand) }
                            )
                        }
                    }
                }

                // KPI Cards: 4 across on wide windows, 2x2 on compact windows
                item(key = "kpi_row") {
                    if (isWide) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            KpiCard("收录作品", "$totalGames 部", GoogleBlue, Icons.Outlined.AutoStories, Modifier.weight(1f))
                            KpiCard("已通关 / 制霸", "$clearedGames 部", GoogleGreen, Icons.Outlined.CheckCircle, Modifier.weight(1f))
                            KpiCard("已通角色线", "$totalClearedRoutes 条", GoogleRed, Icons.Outlined.Favorite, Modifier.weight(1f))
                            KpiCard("累计推图时长", String.format(Locale.US, "%.1f h", totalHours), GoogleAmber, Icons.Outlined.Schedule, Modifier.weight(1f))
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                KpiCard("收录作品", "$totalGames 部", GoogleBlue, Icons.Outlined.AutoStories, Modifier.weight(1f))
                                KpiCard("已通关 / 制霸", "$clearedGames 部", GoogleGreen, Icons.Outlined.CheckCircle, Modifier.weight(1f))
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                KpiCard("已通角色线", "$totalClearedRoutes 条", GoogleRed, Icons.Outlined.Favorite, Modifier.weight(1f))
                                KpiCard("累计推图时长", String.format(Locale.US, "%.1f h", totalHours), GoogleAmber, Icons.Outlined.Schedule, Modifier.weight(1f))
                            }
                        }
                    }
                }

                if (games.isEmpty()) {
                    item {
                        OutlinedCard(
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Text(
                                text = "暂无作品数据，先在「作品库」中添加几部游戏后即可生成可视化图表与游玩报告。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(20.dp)
                            )
                        }
                    }
                } else {
                    if (isWide) {
                        // Row 1: Game Calendar (Left) + Status Donut & Rating Bar (Right)
                        item(key = "wide_row_1") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Box(modifier = Modifier.weight(1.05f)) {
                                    GameCalendarCard(
                                        games = games,
                                        scopeKey = selectedBrand ?: "all",
                                        onGameClick = onGameClick
                                    )
                                }
                                Column(
                                    modifier = Modifier.weight(0.95f),
                                    verticalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    DashboardSectionCard(title = "游玩状态分布") {
                                        StatusDonutChart(
                                            slices = statusSlices,
                                            centerLabel = "部作品",
                                            centerValue = totalGames.toString()
                                        )
                                    }
                                    DashboardSectionCard(title = "个人评分分布") {
                                        RatingBarChart(buckets = ratingBuckets, barColor = GoogleBlue)
                                    }
                                }
                            }
                        }

                        // Row 2: 6-Month Trend (Left) + 4D Radar (Right)
                        item(key = "wide_row_2") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Box(modifier = Modifier.weight(1f)) {
                                    DashboardSectionCard(title = "近 6 个月角色线通关趋势") {
                                        MonthlyTrendChart(points = monthlyPoints, lineColor = GoogleBlue)
                                    }
                                }
                                Box(modifier = Modifier.weight(1f)) {
                                    DashboardSectionCard(title = "四维评分偏好") {
                                        FourDimensionRadarChart(
                                            story = avgStory,
                                            art = avgArt,
                                            music = avgMusic,
                                            character = avgChar,
                                            accentColor = GoogleBlue
                                        )
                                    }
                                }
                            }
                        }

                        // Row 3: Per-company games or Top Brands + Top Tags
                        item(key = "wide_row_3") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                if (selectedBrand != null) {
                                    Box(modifier = Modifier.weight(1f)) {
                                        CompanyGamesCard(selectedBrand!!, games, onGameClick)
                                    }
                                } else if (topBrands.isNotEmpty()) {
                                    Box(modifier = Modifier.weight(1f)) {
                                        DashboardSectionCard(title = "最常推的开发社团 TOP 5") {
                                            val maxB = topBrands.first().value
                                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                                topBrands.forEach { (brand, count) ->
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .clip(RoundedCornerShape(8.dp))
                                                            .clickable { selectedBrand = brand }
                                                    ) {
                                                        HorizontalRankBar(brand, count, maxB, GoogleBlue)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                if (topTags.isNotEmpty()) {
                                    Box(modifier = Modifier.weight(1f)) {
                                        DashboardSectionCard(title = "题材标签偏好 TOP 5") {
                                            val maxT = topTags.first().value
                                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                                topTags.forEach { (tag, count) ->
                                                    HorizontalRankBar("#$tag", count, maxT, GoogleGreen)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        // Row 3.5: Top Writers & Top Artists (Creator Dimension)
                        if ((selectedWriter == null && topWriters.isNotEmpty()) || (selectedArtist == null && topArtists.isNotEmpty())) {
                            item(key = "wide_row_creators") {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    if (selectedWriter == null && topWriters.isNotEmpty()) {
                                        Box(modifier = Modifier.weight(1f)) {
                                            DashboardSectionCard(title = "最常推的剧本家 TOP 5") {
                                                val maxW = topWriters.first().value
                                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                                    topWriters.forEach { (writer, count) ->
                                                        Box(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .clip(RoundedCornerShape(8.dp))
                                                                .clickable { selectedWriter = writer }
                                                        ) {
                                                            HorizontalRankBar(writer, count, maxW, Color(0xFF8430CE))
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    if (selectedArtist == null && topArtists.isNotEmpty()) {
                                        Box(modifier = Modifier.weight(1f)) {
                                            DashboardSectionCard(title = "最常推的画师 / 原画 TOP 5") {
                                                val maxA = topArtists.first().value
                                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                                    topArtists.forEach { (artist, count) ->
                                                        Box(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .clip(RoundedCornerShape(8.dp))
                                                                .clickable { selectedArtist = artist }
                                                        ) {
                                                            HorizontalRankBar(artist, count, maxA, Color(0xFFE91E63))
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        // Single column fallback
                        item {
                            GameCalendarCard(
                                games = games,
                                scopeKey = selectedBrand ?: "all",
                                onGameClick = onGameClick
                            )
                        }
                        if (selectedBrand != null) {
                            item { CompanyGamesCard(selectedBrand!!, games, onGameClick) }
                        }
                        item {
                            DashboardSectionCard(title = "游玩状态分布") {
                                StatusDonutChart(statusSlices, "部作品", totalGames.toString())
                            }
                        }
                        item {
                            DashboardSectionCard(title = "个人评分分布") {
                                RatingBarChart(ratingBuckets, GoogleBlue)
                            }
                        }
                        item {
                            DashboardSectionCard(title = "近 6 个月角色线通关趋势") {
                                MonthlyTrendChart(monthlyPoints, GoogleBlue)
                            }
                        }
                        item {
                            DashboardSectionCard(title = "四维评分偏好") {
                                FourDimensionRadarChart(avgStory, avgArt, avgMusic, avgChar, GoogleBlue)
                            }
                        }
                        if (selectedBrand == null && topBrands.isNotEmpty()) {
                            item {
                                DashboardSectionCard(title = "最常推的开发社团 TOP 5") {
                                    val maxB = topBrands.first().value
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        topBrands.forEach { (brand, count) ->
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .clickable { selectedBrand = brand }
                                            ) {
                                                HorizontalRankBar(brand, count, maxB, GoogleBlue)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        if (selectedWriter == null && topWriters.isNotEmpty()) {
                            item {
                                DashboardSectionCard(title = "最常推的剧本家 TOP 5") {
                                    val maxW = topWriters.first().value
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        topWriters.forEach { (writer, count) ->
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .clickable { selectedWriter = writer }
                                            ) {
                                                HorizontalRankBar(writer, count, maxW, Color(0xFF8430CE))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        if (selectedArtist == null && topArtists.isNotEmpty()) {
                            item {
                                DashboardSectionCard(title = "最常推的画师 / 原画 TOP 5") {
                                    val maxA = topArtists.first().value
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        topArtists.forEach { (artist, count) ->
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .clickable { selectedArtist = artist }
                                            ) {
                                                HorizontalRankBar(artist, count, maxA, Color(0xFFE91E63))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        if (topTags.isNotEmpty()) {
                            item {
                                DashboardSectionCard(title = "题材标签偏好 TOP 5") {
                                    val maxT = topTags.first().value
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        topTags.forEach { (tag, count) ->
                                            HorizontalRankBar("#$tag", count, maxT, GoogleGreen)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (favoriteCharacters.isNotEmpty()) {
                        item(key = "fav_wall") {
                            DashboardSectionCard(title = "本命角色墙 (${favoriteCharacters.size})") {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                    itemsIndexed(
                                        items = favoriteCharacters,
                                        key = { idx, pair -> "fav_${idx}_${pair.second.id}" }
                                    ) { _, (gameTitle, ch) ->
                                        Column(
                                            modifier = Modifier.width(84.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(62.dp)
                                                    .clip(CircleShape)
                                                    .background(GoogleRed.copy(alpha = 0.12f))
                                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                GalLogImage(
                                                    urlOrPath = ch.avatarUrl,
                                                    contentDescription = ch.name,
                                                    contentScale = ContentScale.Crop,
                                                    alignment = Alignment.TopCenter,
                                                    modifier = Modifier.fillMaxSize()
                                                ) {
                                                    Text(
                                                        text = ch.name.take(1),
                                                        fontWeight = FontWeight.SemiBold,
                                                        fontSize = 18.sp,
                                                        color = GoogleRed
                                                    )
                                                }
                                            }
                                            Spacer(modifier = Modifier.height(6.dp))
                                            Text(
                                                text = ch.name,
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = gameTitle,
                                                fontSize = 10.sp,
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
            }
        }
    }

    generatedPosterFile?.let { file ->
        PosterPreviewDialog(
            title = "GalLog 游玩数据概览海报",
            file = file,
            onDismiss = { generatedPosterFile = null },
            onShowToast = onShowToast
        )
    }
}

@Composable
private fun CompanyGamesCard(
    brand: String,
    games: List<GameEntry>,
    onGameClick: (String) -> Unit
) {
    DashboardSectionCard(title = "$brand 收录作品 (${games.size})") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            games.sortedByDescending { it.rating }.forEach { g ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onGameClick(g.id) }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = g.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${g.status.label} · 可推线 ${g.clearedRouteCount}/${g.routeCharacters.size} · ${String.format(Locale.US, "%.1fh", g.playHours)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (g.rating > 0f) "★ ${String.format(Locale.US, "%.1f", g.rating)}" else "未评分",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (g.rating > 0f) GoogleAmber else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun KpiCard(
    label: String,
    value: String,
    accent: Color,
    icon: ImageVector,
    modifier: Modifier = Modifier
) {
    OutlinedCard(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            AnimatedOdometerText(
                text = value,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun DashboardSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    OutlinedCard(
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(14.dp))
            content()
        }
    }
}

private fun buildLast6MonthsTrend(games: List<GameEntry>): List<Pair<String, Int>> {
    val keyFmt = SimpleDateFormat("yyyy-MM", Locale.US)
    val labelFmt = SimpleDateFormat("M月", Locale.CHINA)
    val cal = Calendar.getInstance()
    val months = mutableListOf<Pair<String, String>>()
    cal.add(Calendar.MONTH, -5)
    repeat(6) {
        months.add(keyFmt.format(cal.time) to labelFmt.format(cal.time))
        cal.add(Calendar.MONTH, 1)
    }

    val clearedDates = games.flatMap { g ->
        g.characters.filter { it.status == RouteStatus.CLEARED && it.clearedDate.length >= 7 }
            .map { it.clearedDate.substring(0, 7) }
    }

    return months.map { (key, label) ->
        label to clearedDates.count { it == key }
    }
}
