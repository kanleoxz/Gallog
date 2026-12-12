package com.gallog.app.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Timer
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gallog.app.data.AppSettings
import com.gallog.app.data.DataSourceMode
import com.gallog.app.data.WebDavSyncMode
import com.gallog.app.ui.viewmodel.GalLogUiState
import com.gallog.desktop.platform.AppPaths
import com.gallog.desktop.platform.WindowsPlatform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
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
                Text(
                    text = "设置与备份",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "外观主题、抓取源配置与 Android/Windows 通用 JSON 备份管理",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)

        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .widthIn(max = 840.dp)
                    .fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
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

                // 1.5 Desktop Auto Playtime Tracker & System Tray
                item {
                    SettingsGroupCard(
                        title = "自动计时与系统托盘（Windows 专属）",
                        icon = Icons.Outlined.Timer
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "后台自动监测游戏进程并计时",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = "检测到已绑定 .exe / 进程启动时自动开始计时，游戏关闭后自动累加总时长并写入游戏日历",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = settings.autoTrackGames,
                                onCheckedChange = { enabled ->
                                    onUpdateSettings(settings.copy(autoTrackGames = enabled))
                                }
                            )
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "关闭窗口时最小化到系统托盘",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = "点击右上角关闭按钮后在右下角托盘静默常驻，持续监测游戏时长（可在托盘右键完全退出）",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = settings.minimizeToTray,
                                onCheckedChange = { enabled ->
                                    onUpdateSettings(settings.copy(minimizeToTray = enabled))
                                }
                            )
                        }
                    }
                }

                // 1.8 WebDAV Cross-Platform Cloud Sync
                item {
                    SettingsGroupCard(
                        title = "WebDAV 云同步（Android ↔ Windows）",
                        icon = Icons.Outlined.Cloud
                    ) {
                        Text(
                            text = "支持坚果云、Nextcloud、Alist 与群晖 NAS。智能双向合并会自动保留 Windows 本机绑定路径并累加两端游玩记录，密码仅存本机不会上传云端。",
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
                                    label = { Text(label, fontSize = 12.sp) },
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

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = webDavUsername,
                                onValueChange = { webDavUsername = it },
                                label = { Text("账号 / 邮箱") },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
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
                                modifier = Modifier.weight(1f)
                            )
                        }

                        OutlinedTextField(
                            value = webDavRemoteFile,
                            onValueChange = { webDavRemoteFile = it },
                            label = { Text("云端同步文件名") },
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
                                    text = "开启后启动桌面端、游玩计时结算或编辑记录后自动静默同步",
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
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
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
                                Text("测试连接")
                            }
                            FilledTonalButton(
                                enabled = !uiState.isSyncingWebDav,
                                onClick = { onUpdateSettings(buildWebDavCandidate()) },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(20.dp)
                            ) {
                                Text("保存配置")
                            }
                            Button(
                                enabled = !uiState.isSyncingWebDav && !uiState.isTestingWebDav,
                                onClick = {
                                    val cand = buildWebDavCandidate()
                                    onUpdateSettings(cand)
                                    onSyncWebDav(WebDavSyncMode.SMART_MERGE, cand)
                                },
                                modifier = Modifier.weight(1.4f),
                                shape = RoundedCornerShape(20.dp)
                            ) {
                                if (uiState.isSyncingWebDav) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(15.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("同步中...")
                                } else {
                                    Icon(Icons.Outlined.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("智能双向同步")
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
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
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("仅上传覆盖云端")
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
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("仅从云端拉取合并")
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

                // 1.9 Bangumi / VNDB Account Batch Import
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
                            Text("打开 Bangumi / VNDB 批量导入向导")
                        }
                    }
                }

                // 2. Backup & Export (100% Android Compatible)
                item {
                    SettingsGroupCard(
                        title = "备份与导出（与安卓版完全互通）",
                        icon = Icons.Outlined.SaveAlt
                    ) {
                        Text(
                            text = "所有游戏记录、角色线进度、会社简介与设置均以标准 JSON 格式存储，可直接与 GalLog 安卓版互相导入导出。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = {
                                    scope.launch {
                                        val dest = WindowsPlatform.pickSaveFile(
                                            title = "导出 GalLog JSON 备份",
                                            defaultFileName = "GalLog_Backup_$dateSuffix.json"
                                        )
                                        if (dest != null) {
                                            val finalFile = if (dest.name.endsWith(".json", ignoreCase = true)) {
                                                dest
                                            } else {
                                                File(dest.parentFile, "${dest.name}.json")
                                            }
                                            runCatching {
                                                val jsonText = onBuildBackupJson()
                                                withContext(Dispatchers.IO) {
                                                    finalFile.writeText(jsonText, Charsets.UTF_8)
                                                }
                                            }.onSuccess {
                                                onShowToast("JSON 备份已保存到：${finalFile.name}")
                                            }.onFailure {
                                                onShowToast("导出失败：${it.message?.take(30)}")
                                            }
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(20.dp)
                            ) {
                                Text("导出 JSON 备份")
                            }

                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        val dest = WindowsPlatform.pickSaveFile(
                                            title = "导出 Excel / CSV 游玩总表",
                                            defaultFileName = "GalLog_Records_$dateSuffix.csv"
                                        )
                                        if (dest != null) {
                                            val finalFile = if (dest.name.endsWith(".csv", ignoreCase = true)) {
                                                dest
                                            } else {
                                                File(dest.parentFile, "${dest.name}.csv")
                                            }
                                            runCatching {
                                                val csvText = onBuildCsvText()
                                                withContext(Dispatchers.IO) {
                                                    finalFile.writeText(csvText, Charsets.UTF_8)
                                                }
                                            }.onSuccess {
                                                onShowToast("CSV 表格已导出，可用 Excel 直接打开")
                                            }.onFailure {
                                                onShowToast("导出失败：${it.message?.take(30)}")
                                            }
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(20.dp)
                            ) {
                                Text("导出 Excel / CSV")
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        val picked = WindowsPlatform.pickOpenFile(
                                            title = "选择 GalLog JSON 备份文件（合并导入）",
                                            filterPattern = "*.json"
                                        )
                                        if (picked != null) {
                                            runCatching {
                                                withContext(Dispatchers.IO) { picked.readText(Charsets.UTF_8) }
                                            }.onSuccess { raw ->
                                                onImportBackupJson(raw, true)
                                            }.onFailure {
                                                onShowToast("读取文件失败：${it.message?.take(30)}")
                                            }
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(20.dp)
                            ) {
                                Text("合并导入 JSON")
                            }

                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        val picked = WindowsPlatform.pickOpenFile(
                                            title = "选择 GalLog JSON 备份文件（覆盖恢复）",
                                            filterPattern = "*.json"
                                        )
                                        if (picked != null) {
                                            runCatching {
                                                withContext(Dispatchers.IO) { picked.readText(Charsets.UTF_8) }
                                            }.onSuccess { raw ->
                                                onImportBackupJson(raw, false)
                                            }.onFailure {
                                                onShowToast("读取文件失败：${it.message?.take(30)}")
                                            }
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(20.dp)
                            ) {
                                Text("覆盖恢复 JSON")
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
                                    text = "本地数据目录",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = AppPaths.dataDir.absolutePath,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            FilledTonalButton(
                                onClick = {
                                    WindowsPlatform.openFolderInExplorer(AppPaths.dataDir)
                                        .onFailure { onShowToast("打开目录失败：${it.message?.take(30)}") }
                                },
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("打开文件夹", fontSize = 12.sp)
                            }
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
                            text = "默认优先抓取 2DFan；若遇站点域名变更或防护验证，可切换镜像域名或填写 Cookie，并在需要时自动通过 VNDB / Bangumi / 萌娘百科 / 维基百科补全信息。",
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
                                    label = { Text(mode.label, fontSize = 12.sp) },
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
                                    label = { Text(preset.removePrefix("https://"), fontSize = 12.sp) },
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
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("确认清空游戏库？") },
            text = { Text("此操作会删除本地所有游戏和角色进度记录，建议先点击上方「导出 JSON 备份」做好备份。") },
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
            modifier = Modifier.padding(18.dp),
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
