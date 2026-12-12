package com.gallog.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.gallog.app.data.GameDomainLogic
import com.gallog.app.data.GameEntry
import com.gallog.app.ui.components.AnimatedOdometerText
import com.gallog.app.ui.components.PosterPreviewDialog
import com.gallog.app.ui.components.ShareCardGenerator
import com.gallog.app.ui.theme.GoogleAmber
import com.gallog.app.ui.theme.GoogleBlue
import com.gallog.app.ui.theme.GoogleGreen
import com.gallog.app.ui.theme.GoogleRed
import kotlinx.coroutines.launch
import java.io.File
import java.util.Calendar
import java.util.Locale

@Composable
fun AnnualReportDialog(
    games: List<GameEntry>,
    nickname: String,
    onDismiss: () -> Unit,
    onShowToast: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val currentYear = remember { Calendar.getInstance().get(Calendar.YEAR) }
    val years = remember(games, currentYear) {
        GameDomainLogic.availableReportYears(games, currentYear)
    }

    var selectedYear by remember(years) { mutableIntStateOf(years.firstOrNull() ?: currentYear) }
    var darkPosterStyle by remember { mutableStateOf(true) }
    var isGenerating by remember { mutableStateOf(false) }
    var generatedFile by remember { mutableStateOf<File?>(null) }

    val report = remember(games, selectedYear, nickname) {
        GameDomainLogic.buildAnnualReport(games, selectedYear, nickname)
    }

    generatedFile?.let { file ->
        PosterPreviewDialog(
            title = "GalLog ${report.periodTitle} 海报",
            file = file,
            onDismiss = { generatedFile = null },
            onShowToast = onShowToast
        )
        return
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .widthIn(min = 540.dp, max = 660.dp)
                .heightIn(max = 700.dp)
                .padding(16.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.background,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "年度总结海报（Annual Wrapped）",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "1080p 高清长图，支持一键复制剪贴板（Ctrl+V 分享）或保存 PNG",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Rounded.Close, contentDescription = "关闭")
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("选择统计年份", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(years) { yr ->
                            val sel = selectedYear == yr
                            FilterChip(
                                selected = sel,
                                onClick = { selectedYear = yr },
                                label = { Text("${yr} 年", fontSize = 12.sp) },
                                shape = RoundedCornerShape(10.dp),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            )
                        }
                        item {
                            val sel = selectedYear == 0
                            FilterChip(
                                selected = sel,
                                onClick = { selectedYear = 0 },
                                label = { Text("全生涯总览", fontSize = 12.sp) },
                                shape = RoundedCornerShape(10.dp),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            )
                        }
                    }

                    Text("海报视觉主题", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = darkPosterStyle,
                            onClick = { darkPosterStyle = true },
                            leadingIcon = { Icon(Icons.Outlined.DarkMode, contentDescription = null, modifier = Modifier.size(15.dp)) },
                            label = { Text("暗夜星河 · 典藏版", fontSize = 12.sp) },
                            shape = RoundedCornerShape(10.dp)
                        )
                        FilterChip(
                            selected = !darkPosterStyle,
                            onClick = { darkPosterStyle = false },
                            leadingIcon = { Icon(Icons.Outlined.LightMode, contentDescription = null, modifier = Modifier.size(15.dp)) },
                            label = { Text("纯净留白 · 刊物版", fontSize = 12.sp) },
                            shape = RoundedCornerShape(10.dp)
                        )
                    }

                    OutlinedCard(
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                        colors = CardDefaults.outlinedCardColors(
                            containerColor = if (darkPosterStyle) Color(0xFF141B2E) else MaterialTheme.colorScheme.surface
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val titleColor = if (darkPosterStyle) Color(0xFFF8FAFC) else MaterialTheme.colorScheme.onSurface
                        val subColor = if (darkPosterStyle) Color(0xFF94A3B8) else MaterialTheme.colorScheme.onSurfaceVariant
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = report.periodTag,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (darkPosterStyle) Color(0xFF60A5FA) else GoogleBlue
                            )
                            Text(
                                text = "✦ ${report.playerPersonaTitle}",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = if (darkPosterStyle) Color(0xFFFBBF24) else GoogleAmber
                            )
                            Text(
                                text = report.playerPersonaSubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = subColor
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                DesktopMiniStat("活跃作品", "${report.totalGames} 部", titleColor, subColor)
                                DesktopMiniStat("通关/制霸", "${report.clearedGamesCount} 部", GoogleGreen, subColor)
                                DesktopMiniStat("角色线", "${report.clearedRoutesCount} 条", GoogleRed, subColor)
                                DesktopMiniStat("时长", String.format(Locale.US, "%.1f h", report.totalHours), if (darkPosterStyle) Color(0xFFFBBF24) else GoogleAmber, subColor)
                            }

                            HorizontalDivider(color = subColor.copy(alpha = 0.2f))

                            report.topGameOfTheYear?.let { goty ->
                                Text(
                                    text = "🏆 年度最佳：${goty.title}" + if (goty.rating > 0f) "（★${String.format(Locale.US, "%.1f", goty.rating)}）" else "",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = titleColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            val creatorLine = listOfNotNull(
                                report.topBrand?.let { "社团: ${it.first}" },
                                report.topWriter?.let { "剧本: ${it.first}" },
                                report.topArtist?.let { "画师: ${it.first}" }
                            ).joinToString(" · ")
                            if (creatorLine.isNotBlank()) {
                                Text(
                                    text = "年度挚爱：$creatorLine",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = subColor
                                )
                            }
                            report.peakMonth?.let { (pm, cnt) ->
                                Text(
                                    text = "年度最活跃月份：$pm（共 $cnt 项推图里程碑）",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = subColor
                                )
                            }
                        }
                    }

                    if (report.totalGames == 0) {
                        Text(
                            text = "${selectedYear} 年暂无带日期的游玩记录，你可以切换上方年份或选择「全生涯总览」生成海报。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 14.dp)
                    ) {
                        Button(
                            enabled = !isGenerating && report.totalGames > 0,
                            onClick = {
                                isGenerating = true
                                scope.launch {
                                    val res = ShareCardGenerator.generateAnnualWrappedPoster(
                                        report = report,
                                        darkStyle = darkPosterStyle
                                    )
                                    isGenerating = false
                                    res.onSuccess { generatedFile = it }
                                        .onFailure { onShowToast("生成失败：${it.message?.take(40) ?: "请重试"}") }
                                }
                            },
                            shape = RoundedCornerShape(22.dp),
                            contentPadding = PaddingValues(vertical = 12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (isGenerating) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("正在渲染 1080p 年度海报...")
                            } else {
                                Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("一键生成 1080p 年度总结海报", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DesktopMiniStat(label: String, value: String, valueColor: Color, labelColor: Color) {
    Column(horizontalAlignment = Alignment.Start) {
        Text(label, fontSize = 11.sp, color = labelColor)
        AnimatedOdometerText(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = valueColor
        )
    }
}
