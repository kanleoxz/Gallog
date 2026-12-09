package com.gallog.app.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.gallog.app.data.GameEntry
import com.gallog.app.data.GameStatus
import com.gallog.app.data.RouteStatus
import com.gallog.app.ui.components.FourDimensionRadarChart
import com.gallog.app.ui.components.HorizontalRankBar
import com.gallog.app.ui.components.MonthlyTrendChart
import com.gallog.app.ui.components.PieSlice
import com.gallog.app.ui.components.RatingBarChart
import com.gallog.app.ui.components.ShareCardGenerator
import com.gallog.app.ui.components.StatusDonutChart
import com.gallog.app.ui.theme.AmberGold
import com.gallog.app.ui.theme.MintTeal
import com.gallog.app.ui.theme.SakuraPink
import com.gallog.app.ui.theme.TwilightIndigo
import com.gallog.app.ui.viewmodel.GalLogUiState
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

@Composable
fun DashboardScreen(uiState: GalLogUiState) {
    val context = LocalContext.current
    val games = uiState.games

    val totalGames = games.size
    val clearedGames = games.count { it.status == GameStatus.CLEARED || it.status == GameStatus.ALL_CLEAR }
    val totalClearedRoutes = games.sumOf { it.clearedRouteCount }
    val totalRoutes = games.sumOf { it.characters.size }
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

    val avgStory = if (games.isEmpty()) 0f else games.map { it.dimensions.story }.average().toFloat()
    val avgArt = if (games.isEmpty()) 0f else games.map { it.dimensions.art }.average().toFloat()
    val avgMusic = if (games.isEmpty()) 0f else games.map { it.dimensions.music }.average().toFloat()
    val avgChar = if (games.isEmpty()) 0f else games.map { it.dimensions.character }.average().toFloat()

    val monthlyPoints = buildLast6MonthsTrend(games)

    val topBrands = games
        .map { it.brand.trim() }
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

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Hero Banner + Share Poster Button
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(SakuraPink, TwilightIndigo)
                        )
                    )
                    .padding(18.dp)
            ) {
                Column {
                    Text(
                        text = "${uiState.settings.playerNickname} 的数据看板",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "平均评分 ${String.format(Locale.US, "%.1f", avgRating)} 分 · 全线攻略率 ${if (totalRoutes == 0) 0 else (totalClearedRoutes * 100 / totalRoutes)}%",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.9f)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = {
                            ShareCardGenerator.shareDashboardPoster(
                                context,
                                uiState.settings.playerNickname,
                                games
                            )
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.White,
                            contentColor = SakuraPink
                        ),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("一键生成并分享统计海报", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // KPI Grid 2x2
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    KpiCard("收录作品", "$totalGames 部", SakuraPink, Modifier.weight(1f))
                    KpiCard("已通关 / 制霸", "$clearedGames 部", MintTeal, Modifier.weight(1f))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    KpiCard("已通角色线", "$totalClearedRoutes 条", TwilightIndigo, Modifier.weight(1f))
                    KpiCard(
                        "累计推图时长",
                        String.format(Locale.US, "%.1f h", totalHours),
                        AmberGold,
                        Modifier.weight(1f)
                    )
                }
            }
        }

        // Donut Chart: Status Breakdown
        item {
            DashboardSectionCard(title = "游玩状态分布") {
                StatusDonutChart(
                    slices = statusSlices,
                    centerLabel = "部作品",
                    centerValue = totalGames.toString()
                )
            }
        }

        // Bar Chart: Rating Distribution
        item {
            DashboardSectionCard(title = "个人评分分布") {
                RatingBarChart(
                    buckets = ratingBuckets,
                    barColor = SakuraPink
                )
            }
        }

        // Monthly Cleared Routes Trend
        item {
            DashboardSectionCard(title = "近 6 个月角色线通关趋势") {
                MonthlyTrendChart(
                    points = monthlyPoints,
                    lineColor = TwilightIndigo
                )
            }
        }

        // 4-Dimension Radar Chart
        item {
            DashboardSectionCard(title = "四维评分偏好雷达") {
                FourDimensionRadarChart(
                    story = avgStory,
                    art = avgArt,
                    music = avgMusic,
                    character = avgChar,
                    accentColor = SakuraPink
                )
            }
        }

        // Top Brands & Tags
        if (topBrands.isNotEmpty()) {
            item {
                DashboardSectionCard(title = "最常推的开发社团 TOP 5") {
                    val maxB = topBrands.first().value
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        topBrands.forEach { (brand, count) ->
                            HorizontalRankBar(brand, count, maxB, TwilightIndigo)
                        }
                    }
                }
            }
        }

        if (topTags.isNotEmpty()) {
            item {
                DashboardSectionCard(title = "最偏好的题材标签 TOP 5") {
                    val maxT = topTags.first().value
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        topTags.forEach { (tag, count) ->
                            HorizontalRankBar("#$tag", count, maxT, MintTeal)
                        }
                    }
                }
            }
        }

        // Favorite Heroines Wall
        if (favoriteCharacters.isNotEmpty()) {
            item {
                DashboardSectionCard(title = "本命角色墙 (${favoriteCharacters.size})") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(favoriteCharacters, key = { it.second.id }) { (gameTitle, ch) ->
                            Column(
                                modifier = Modifier.width(82.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(62.dp)
                                        .clip(CircleShape)
                                        .background(SakuraPink.copy(alpha = 0.2f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (ch.avatarUrl.isNotBlank()) {
                                        AsyncImage(
                                            model = ch.avatarUrl,
                                            contentDescription = ch.name,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Text(
                                            text = ch.name.take(1),
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 20.sp,
                                            color = SakuraPink
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = ch.name,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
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

@Composable
private fun KpiCard(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = accent
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun DashboardSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(12.dp))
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
