package com.gallog.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gallog.app.data.AppSettings
import com.gallog.app.data.DataSourceMode
import com.gallog.app.ui.components.ShareCardGenerator
import com.gallog.app.ui.viewmodel.GalLogUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SettingsScreen(
    uiState: GalLogUiState,
    onUpdateSettings: (AppSettings) -> Unit,
    onBuildBackupJson: () -> String,
    onBuildCsvText: () -> String,
    onImportBackupJson: (String, Boolean) -> Unit,
    onShowToast: (String) -> Unit,
    onClearAll: () -> Unit
) {
    val context = LocalContext.current
    val settings = uiState.settings

    var nickname by remember(settings.playerNickname) { mutableStateOf(settings.playerNickname) }
    var domain by remember(settings.twoDFanDomain) { mutableStateOf(settings.twoDFanDomain) }
    var cookie by remember(settings.twoDFanCookie) { mutableStateOf(settings.twoDFanCookie) }
    var defaultSource by remember(settings.defaultSource) { mutableStateOf(settings.defaultSource) }
    var pendingMergeMode by remember { mutableStateOf(true) }
    var showClearConfirm by remember { mutableStateOf(false) }

    val dateSuffix = remember { SimpleDateFormat("yyyyMMdd", Locale.US).format(Date()) }

    val exportJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(onBuildBackupJson().toByteArray(Charsets.UTF_8))
                }
                onShowToast("JSON 备份已保存到本地文件")
            } catch (e: Exception) {
                onShowToast("导出失败：${e.message?.take(30)}")
            }
        }
    }

    val exportCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(onBuildCsvText().toByteArray(Charsets.UTF_8))
                }
                onShowToast("CSV 表格已导出，可用 Excel 打开")
            } catch (e: Exception) {
                onShowToast("导出失败：${e.message?.take(30)}")
            }
        }
    }

    val importJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                val raw = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                if (!raw.isNullOrBlank()) {
                    onImportBackupJson(raw, pendingMergeMode)
                }
            } catch (e: Exception) {
                onShowToast("读取文件失败：${e.message?.take(30)}")
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text(
                text = "备份、分享与抓取设置",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        }

        // 1. One-click Backup & Export Card
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "一键备份与数据导出",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "所有游戏记录、角色线进度、评价与设置均以标准 JSON 格式存储，换机永不丢失。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { exportJsonLauncher.launch("GalLog_Backup_$dateSuffix.json") },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text("保存到本地 JSON", fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = {
                                ShareCardGenerator.shareTextFile(
                                    context = context,
                                    fileName = "GalLog_Backup_$dateSuffix.json",
                                    content = onBuildBackupJson(),
                                    mimeType = "application/json",
                                    chooserTitle = "分享 GalLog 完整备份文件"
                                )
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text("分享备份文件", fontSize = 12.sp)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                pendingMergeMode = true
                                importJsonLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text("合并导入备份", fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = {
                                pendingMergeMode = false
                                importJsonLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text("覆盖恢复备份", fontSize = 12.sp)
                        }
                    }

                    OutlinedButton(
                        onClick = { exportCsvLauncher.launch("GalLog_Records_$dateSuffix.csv") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("导出 Excel / CSV 游玩总表")
                    }
                }
            }
        }

        // 2. 2DFan Scraper Configuration Card
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "2DFan 与多源抓取配置",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "默认优先抓取 2DFan；若遇站点域名变更或人机验证，可切换镜像域名或填写浏览器 Cookie，系统也会在必要时自动通过 Bangumi 补全封面与角色头像。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Text("默认数据源", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(DataSourceMode.entries) { mode ->
                            FilterChip(
                                selected = defaultSource == mode,
                                onClick = { defaultSource = mode },
                                label = { Text(mode.label, fontSize = 11.sp) }
                            )
                        }
                    }

                    Text("快捷选择 2DFan 镜像域名", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(listOf("https://2dfan.com", "https://galge.fun", "https://2dfan.org")) { preset ->
                            FilterChip(
                                selected = domain == preset,
                                onClick = { domain = preset },
                                label = { Text(preset.removePrefix("https://"), fontSize = 11.sp) }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = domain,
                        onValueChange = { domain = it },
                        label = { Text("2DFan 自定义域名") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = cookie,
                        onValueChange = { cookie = it },
                        label = { Text("2DFan Cookie（选填，用于绕过登录/验证）") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Button(
                        onClick = {
                            onUpdateSettings(
                                settings.copy(
                                    playerNickname = nickname.ifBlank { "Galgame 旅人" },
                                    twoDFanDomain = domain.trim().ifBlank { "https://2dfan.com" },
                                    twoDFanCookie = cookie.trim(),
                                    defaultSource = defaultSource
                                )
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("保存抓取与个人配置")
                    }
                }
            }
        }

        // 3. Appearance & Personalization Card
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "个性化与外观",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    OutlinedTextField(
                        value = nickname,
                        onValueChange = { nickname = it },
                        label = { Text("玩家昵称（显示在看板与分享海报）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("深色夜间模式", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(
                                "深夜推图护眼主题",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.darkTheme,
                            onCheckedChange = { enabled ->
                                onUpdateSettings(settings.copy(darkTheme = enabled))
                            }
                        )
                    }
                }
            }
        }

        // 4. Danger Zone
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("清空所有游戏数据", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
                        Text(
                            "移除示例或全部记录（建议先导出备份）",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    TextButton(onClick = { showClearConfirm = true }) {
                        Text("清空", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("确认清空游戏库？") },
            text = { Text("此操作会删除本地所有游戏和角色进度记录，建议先点击上方「保存到本地 JSON」做好备份。") },
            confirmButton = {
                TextButton(onClick = {
                    showClearConfirm = false
                    onClearAll()
                }) { Text("确认清空", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) { Text("取消") }
            }
        )
    }
}
