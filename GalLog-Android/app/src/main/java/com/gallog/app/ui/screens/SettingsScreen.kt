package com.gallog.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gallog.app.data.AppSettings
import com.gallog.app.data.DataSourceMode
import com.gallog.app.data.WebDavSyncMode
import com.gallog.app.ui.components.ShareCardGenerator
import com.gallog.app.ui.viewmodel.GalLogUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SettingsScreen(
    uiState: GalLogUiState,
    onUpdateSettings: (AppSettings) -> Unit,
    onTestWebDav: (AppSettings) -> Unit = {},
    onSyncWebDav: (WebDavSyncMode, AppSettings) -> Unit = { _, _ -> },
    onOpenAccountImport: () -> Unit = {},
    onBuildBackupJson: suspend () -> String,
    onBuildCsvText: suspend () -> String,
    onImportBackupJson: (String, Boolean) -> Unit,
    onRestoreSamples: () -> Unit,
    onShowToast: (String) -> Unit,
    onClearAll: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings = uiState.settings

    var nickname by remember(settings.playerNickname) { mutableStateOf(settings.playerNickname) }
    var domain by remember(settings.twoDFanDomain) { mutableStateOf(settings.twoDFanDomain) }
    var cookie by remember(settings.twoDFanCookie) { mutableStateOf(settings.twoDFanCookie) }
    var defaultSource by remember(settings.defaultSource) { mutableStateOf(settings.defaultSource) }
    var webDavUrl by remember(settings.webDavUrl) { mutableStateOf(settings.webDavUrl) }
    var webDavUsername by remember(settings.webDavUsername) { mutableStateOf(settings.webDavUsername) }
    var webDavPassword by remember(settings.webDavPassword) { mutableStateOf(settings.webDavPassword) }
    var webDavRemoteFile by remember(settings.webDavRemoteFile) { mutableStateOf(settings.webDavRemoteFile) }
    var webDavAutoSync by remember(settings.webDavAutoSync) { mutableStateOf(settings.webDavAutoSync) }
    var showWebDavPassword by remember { mutableStateOf(false) }
    var pendingMergeMode by remember { mutableStateOf(true) }
    var showClearConfirm by remember { mutableStateOf(false) }

    val buildWebDavCandidate: () -> AppSettings = {
        settings.copy(
            webDavUrl = webDavUrl.trim(),
            webDavUsername = webDavUsername.trim(),
            webDavPassword = webDavPassword,
            webDavRemoteFile = webDavRemoteFile.trim().ifBlank { "gallog_cloud_sync_v1.json" },
            webDavAutoSync = webDavAutoSync
        )
    }

    val dateSuffix = remember { SimpleDateFormat("yyyyMMdd", Locale.US).format(Date()) }

    val exportJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    val jsonText = onBuildBackupJson()
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(jsonText.toByteArray(Charsets.UTF_8))
                        }
                    }
                    onShowToast("JSON 备份已保存到本地文件")
                } catch (e: Exception) {
                    onShowToast("导出失败：${e.message?.take(30)}")
                }
            }
        }
    }

    val exportCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    val csvText = onBuildCsvText()
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(csvText.toByteArray(Charsets.UTF_8))
                        }
                    }
                    onShowToast("CSV 表格已导出，可用 Excel 打开")
                } catch (e: Exception) {
                    onShowToast("导出失败：${e.message?.take(30)}")
                }
            }
        }
    }

    val importJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    val raw = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                    }
                    if (!raw.isNullOrBlank()) {
                        onImportBackupJson(raw, pendingMergeMode)
                    }
                } catch (e: Exception) {
                    onShowToast("读取文件失败：${e.message?.take(30)}")
                }
            }
        }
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
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Text(
                    text = "设置与备份",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "外观主题、抓取源与本地备份管理",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Appearance & Personalization
            item {
                SettingsGroupCard(
                    title = "个性化与外观",
                    icon = Icons.Outlined.Palette
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = nickname,
                            onValueChange = { nickname = it },
                            label = { Text("玩家昵称") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        )
                        FilledTonalButton(
                            onClick = {
                                onUpdateSettings(
                                    settings.copy(playerNickname = nickname.trim().ifBlank { "Galgame 旅人" })
                                )
                            },
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("保存")
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "深色夜间模式",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "柔和炭黑主题，夜间推图更护眼",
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

            // 1.5 WebDAV Cross-Platform Cloud Sync
            item {
                SettingsGroupCard(
                    title = "WebDAV 云同步（Android ↔ Windows）",
                    icon = Icons.Outlined.Cloud
                ) {
                    Text(
                        text = "支持坚果云、Nextcloud、Alist 与群晖 NAS。基于时间戳智能合并双向更改，且密码仅存本机不会上传云端。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(
                            listOf(
                                "坚果云" to "https://dav.jianguoyun.com/dav/GalLog",
                                "Nextcloud" to "https://your-server/remote.php/dav/files/user/GalLog",
                                "Alist / NAS" to "http://192.168.1.100:5244/dav/GalLog"
                            )
                        ) { (label, presetUrl) ->
                            val selected = webDavUrl.trim().equals(presetUrl, ignoreCase = true)
                            FilterChip(
                                selected = selected,
                                onClick = { webDavUrl = presetUrl },
                                label = { Text(label, fontSize = 11.sp) },
                                shape = RoundedCornerShape(8.dp),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = selected,
                                    borderColor = MaterialTheme.colorScheme.outlineVariant
                                )
                            )
                        }
                    }

                    OutlinedTextField(
                        value = webDavUrl,
                        onValueChange = { webDavUrl = it },
                        label = { Text("WebDAV 目录地址") },
                        placeholder = { Text("https://dav.jianguoyun.com/dav/GalLog") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = webDavUsername,
                        onValueChange = { webDavUsername = it },
                        label = { Text("账号 / 邮箱") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = webDavPassword,
                        onValueChange = { webDavPassword = it },
                        label = { Text("密码 / 坚果云应用密码") },
                        singleLine = true,
                        visualTransformation = if (showWebDavPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showWebDavPassword = !showWebDavPassword }) {
                                Icon(
                                    imageVector = if (showWebDavPassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                    contentDescription = if (showWebDavPassword) "隐藏密码" else "显示密码"
                                )
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = webDavRemoteFile,
                        onValueChange = { webDavRemoteFile = it },
                        label = { Text("云端文件名") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "启动与修改后自动云同步",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "开启后打开软件及编辑记录时静默双向同步",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = webDavAutoSync,
                            onCheckedChange = { enabled ->
                                webDavAutoSync = enabled
                                onUpdateSettings(buildWebDavCandidate().copy(webDavAutoSync = enabled))
                            }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            enabled = !uiState.isTestingWebDav && !uiState.isSyncingWebDav,
                            onClick = { onTestWebDav(buildWebDavCandidate()) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(20.dp)
                        ) {
                            if (uiState.isTestingWebDav) {
                                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                Spacer(modifier = Modifier.width(6.dp))
                            }
                            Text("测试连接", fontSize = 12.sp)
                        }
                        FilledTonalButton(
                            enabled = !uiState.isSyncingWebDav,
                            onClick = { onUpdateSettings(buildWebDavCandidate()) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(20.dp)
                        ) {
                            Text("保存配置", fontSize = 12.sp)
                        }
                    }

                    Button(
                        enabled = !uiState.isSyncingWebDav && !uiState.isTestingWebDav,
                        onClick = {
                            val cand = buildWebDavCandidate()
                            onUpdateSettings(cand)
                            onSyncWebDav(WebDavSyncMode.SMART_MERGE, cand)
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp)
                    ) {
                        if (uiState.isSyncingWebDav) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("正在云端同步...")
                        } else {
                            Icon(Icons.Outlined.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("立即智能双向同步")
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            enabled = !uiState.isSyncingWebDav && !uiState.isTestingWebDav,
                            onClick = {
                                val cand = buildWebDavCandidate()
                                onUpdateSettings(cand)
                                onSyncWebDav(WebDavSyncMode.PUSH_OVERWRITE, cand)
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(20.dp)
                        ) {
                            Icon(Icons.Outlined.CloudUpload, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("覆盖上传", fontSize = 12.sp)
                        }
                        OutlinedButton(
                            enabled = !uiState.isSyncingWebDav && !uiState.isTestingWebDav,
                            onClick = {
                                val cand = buildWebDavCandidate()
                                onUpdateSettings(cand)
                                onSyncWebDav(WebDavSyncMode.PULL_MERGE, cand)
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(20.dp)
                        ) {
                            Icon(Icons.Outlined.CloudDownload, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("仅拉取合并", fontSize = 12.sp)
                        }
                    }

                    val statusLine = uiState.webDavStatusNote.ifBlank {
                        if (settings.lastSyncAt > 0L) {
                            val timeStr = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(settings.lastSyncAt))
                            "上次同步 ($timeStr)：${settings.lastSyncSummary}"
                        } else {
                            ""
                        }
                    }
                    if (statusLine.isNotBlank()) {
                        Text(
                            text = statusLine,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            // 1.8 Bangumi / VNDB Account Batch Import
            item {
                SettingsGroupCard(
                    title = "Bangumi / VNDB 账号批量导入",
                    icon = Icons.Outlined.CloudDownload
                ) {
                    Text(
                        text = "输入 Bangumi 或 VNDB 用户名 / 主页链接，一键批量迁移已玩、在玩、想玩的游戏列表，连同个人评分、短评、社团与剧本家/画师信息自动入库。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = onOpenAccountImport,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Outlined.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("打开账号批量导入向导")
                    }
                }
            }

            // 2. Backup & Export
            item {
                SettingsGroupCard(
                    title = "备份与导出",
                    icon = Icons.Outlined.SaveAlt
                ) {
                    Text(
                        text = "所有游戏记录、角色线进度与设置均以标准 JSON 格式存储，换机不丢失。",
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
                            shape = RoundedCornerShape(20.dp)
                        ) {
                            Text("保存 JSON", fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    val jsonText = onBuildBackupJson()
                                    ShareCardGenerator.shareTextFile(
                                        context = context,
                                        fileName = "GalLog_Backup_$dateSuffix.json",
                                        content = jsonText,
                                        mimeType = "application/json",
                                        chooserTitle = "分享 GalLog 完整备份文件"
                                    ).onFailure {
                                        onShowToast("分享失败：${it.message?.take(30)}")
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(20.dp)
                        ) {
                            Text("分享备份", fontSize = 12.sp)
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
                            shape = RoundedCornerShape(20.dp)
                        ) {
                            Text("合并导入", fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = {
                                pendingMergeMode = false
                                importJsonLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(20.dp)
                        ) {
                            Text("覆盖恢复", fontSize = 12.sp)
                        }
                    }

                    OutlinedButton(
                        onClick = { exportCsvLauncher.launch("GalLog_Records_$dateSuffix.csv") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp)
                    ) {
                        Text("导出 Excel / CSV 游玩总表")
                    }
                }
            }

            // 3. Scraper Configuration
            item {
                SettingsGroupCard(
                    title = "多源抓取配置",
                    icon = Icons.Outlined.CloudSync
                ) {
                    Text(
                        text = "默认优先抓取 2DFan；若遇站点域名变更或防护验证，可切换镜像域名或填写 Cookie，并在需要时自动通过 VNDB / Bangumi 补全封面与角色立绘。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Text("默认数据源", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(DataSourceMode.entries) { mode ->
                            val selected = defaultSource == mode
                            FilterChip(
                                selected = selected,
                                onClick = { defaultSource = mode },
                                label = { Text(mode.label, fontSize = 11.sp) },
                                shape = RoundedCornerShape(8.dp),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = selected,
                                    borderColor = MaterialTheme.colorScheme.outlineVariant
                                )
                            )
                        }
                    }

                    Text("2DFan 镜像域名", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(listOf("https://2dfan.com", "https://galge.fun", "https://2dfan.org")) { preset ->
                            val selected = domain == preset
                            FilterChip(
                                selected = selected,
                                onClick = { domain = preset },
                                label = { Text(preset.removePrefix("https://"), fontSize = 11.sp) },
                                shape = RoundedCornerShape(8.dp),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = selected,
                                    borderColor = MaterialTheme.colorScheme.outlineVariant
                                )
                            )
                        }
                    }

                    OutlinedTextField(
                        value = domain,
                        onValueChange = { domain = it },
                        label = { Text("自定义域名") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = cookie,
                        onValueChange = { cookie = it },
                        label = { Text("2DFan Cookie（选填）") },
                        maxLines = 3,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Button(
                        onClick = {
                            onUpdateSettings(
                                settings.copy(
                                    twoDFanDomain = domain.trim().ifBlank { "https://2dfan.com" },
                                    twoDFanCookie = cookie.replace(Regex("[\\r\\n]+"), " ").trim(),
                                    defaultSource = defaultSource
                                )
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp)
                    ) {
                        Text("保存抓取配置")
                    }
                }
            }

            // 4. Data Management
            item {
                SettingsGroupCard(
                    title = "数据管理",
                    icon = Icons.Outlined.DeleteOutline
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("恢复示例作品", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(
                                text = "重新补充内置示例作品，不会覆盖已有记录",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        TextButton(onClick = onRestoreSamples) {
                            Text("恢复")
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "清空所有游戏数据",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.error
                            )
                            Text(
                                text = "移除所有记录（建议先导出 JSON 备份）",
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
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("确认清空游戏库？") },
            text = { Text("此操作会删除本地所有游戏和角色进度记录，建议先点击上方「保存 JSON」做好备份。") },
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

@Composable
private fun SettingsGroupCard(
    title: String,
    icon: ImageVector,
    content: @Composable () -> Unit
) {
    OutlinedCard(
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            content()
        }
    }
}
