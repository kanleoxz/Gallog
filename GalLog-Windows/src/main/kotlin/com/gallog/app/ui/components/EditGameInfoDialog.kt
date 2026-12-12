package com.gallog.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gallog.app.data.GameDomainLogic
import com.gallog.app.data.GameEntry
import com.gallog.app.data.GameStatus
import com.gallog.app.ui.theme.GoogleGreen
import com.gallog.app.ui.theme.GoogleRed
import com.gallog.desktop.platform.WindowsPlatform
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Shared full-featured game editing dialog used by both LibraryScreen and GameDetailScreen.
 */
@Composable
fun EditGameInfoDialog(
    game: GameEntry,
    onDismiss: () -> Unit,
    onSave: (GameEntry) -> Unit
) {
    val scope = rememberCoroutineScope()

    var title by remember(game.id) { mutableStateOf(game.title) }
    var originalTitle by remember(game.id) { mutableStateOf(game.originalTitle) }
    var brand by remember(game.id) { mutableStateOf(game.brand) }
    var writersText by remember(game.id) { mutableStateOf(game.writers.joinToString(", ")) }
    var artistsText by remember(game.id) { mutableStateOf(game.artists.joinToString(", ")) }
    var releaseDate by remember(game.id) { mutableStateOf(game.releaseDate) }
    var status by remember(game.id) { mutableStateOf(game.status) }
    var isAdult by remember(game.id) { mutableStateOf(game.isAdult) }
    var ratingText by remember(game.id) {
        mutableStateOf(if (game.rating > 0f) String.format(Locale.US, "%.1f", game.rating) else "")
    }
    var hoursText by remember(game.id) {
        mutableStateOf(if (game.playHours > 0f) String.format(Locale.US, "%.1f", game.playHours) else "")
    }
    var tagsText by remember(game.id) { mutableStateOf(game.tags.joinToString(", ")) }
    var coverUrl by remember(game.id) { mutableStateOf(game.coverUrl) }
    var summary by remember(game.id) { mutableStateOf(game.summary) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("编辑作品信息", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(
                modifier = Modifier
                    .width(500.dp)
                    .heightIn(max = 560.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("游戏名称 *") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = originalTitle,
                    onValueChange = { originalTitle = it },
                    label = { Text("原名") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = brand,
                        onValueChange = { brand = it },
                        label = { Text("开发社团") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = releaseDate,
                        onValueChange = { releaseDate = it },
                        label = { Text("发售日期") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = writersText,
                        onValueChange = { writersText = it },
                        label = { Text("剧本家（逗号分隔）") },
                        placeholder = { Text("如：麻枝准, 新岛夕") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = artistsText,
                        onValueChange = { artistsText = it },
                        label = { Text("画师/原画（逗号分隔）") },
                        placeholder = { Text("如：むりりん, こぶいち") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                }

                Text(
                    text = "游玩状态",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(GameStatus.entries) { st ->
                        val selected = status == st
                        val stColor = Color(st.colorHex)
                        FilterChip(
                            selected = selected,
                            onClick = { status = st },
                            label = { Text(st.label, fontSize = 12.sp) },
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

                Text(
                    text = "年龄分级",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        Triple(null, "未标注", MaterialTheme.colorScheme.primary),
                        Triple(false, "全年龄", GoogleGreen),
                        Triple(true, "18+", GoogleRed)
                    ).forEach { (value, label, accent) ->
                        val selected = isAdult == value
                        FilterChip(
                            selected = selected,
                            onClick = { isAdult = value },
                            label = { Text(label, fontSize = 12.sp) },
                            shape = RoundedCornerShape(8.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = accent.copy(alpha = 0.16f),
                                selectedLabelColor = accent
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = MaterialTheme.colorScheme.outlineVariant,
                                selectedBorderColor = accent.copy(alpha = 0.4f)
                            )
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = ratingText,
                        onValueChange = { input ->
                            if (input.isEmpty() || input.matches(Regex("^\\d{0,2}(\\.\\d{0,1})?$"))) {
                                ratingText = input
                            }
                        },
                        label = { Text("评分 (0-10)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = hoursText,
                        onValueChange = { input ->
                            if (input.isEmpty() || input.matches(Regex("^\\d{0,4}(\\.\\d{0,1})?$"))) {
                                hoursText = input
                            }
                        },
                        label = { Text("时长 (小时)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedTextField(
                    value = tagsText,
                    onValueChange = { tagsText = it },
                    label = { Text("标签（逗号或空格分隔）") },
                    placeholder = { Text("例如：纯爱, 柚子社, 催泪") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = coverUrl,
                    onValueChange = { coverUrl = it },
                    label = { Text("封面图片 URL / 本地路径") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            WindowsPlatform.pickImageAndCopyToLocal()?.let { savedPath ->
                                coverUrl = savedPath
                            }
                        }
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("从本地电脑选择封面图片", fontSize = 12.sp)
                }
                OutlinedTextField(
                    value = summary,
                    onValueChange = { summary = it },
                    label = { Text("作品简介") },
                    maxLines = 4,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = title.isNotBlank(),
                onClick = {
                    val parsedRating = ratingText.toFloatOrNull()
                        ?.coerceIn(0f, 10f)
                        ?.let { (it * 10f).roundToInt() / 10f }
                        ?: 0f
                    val parsedHours = hoursText.toFloatOrNull()
                        ?.coerceIn(0f, 9999f)
                        ?.let { (it * 10f).roundToInt() / 10f }
                        ?: 0f
                    val parsedTags = tagsText
                        .split(",", "，", " ", "/")
                        .map { it.trim().trimStart('#').trim() }
                        .filter { it.isNotBlank() }
                        .distinct()
                        .take(12)
                    onSave(
                        game.copy(
                            title = title.trim(),
                            originalTitle = originalTitle.trim(),
                            brand = brand.trim(),
                            writers = GameDomainLogic.parseCreatorList(writersText, maxCount = 8),
                            artists = GameDomainLogic.parseCreatorList(artistsText, maxCount = 8),
                            releaseDate = releaseDate.trim(),
                            status = status,
                            isAdult = isAdult,
                            rating = parsedRating,
                            playHours = parsedHours,
                            tags = parsedTags,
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
