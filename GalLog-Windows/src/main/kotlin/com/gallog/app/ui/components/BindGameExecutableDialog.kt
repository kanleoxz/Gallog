package com.gallog.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gallog.app.data.GameEntry
import com.gallog.desktop.platform.RunningProcessInfo
import com.gallog.desktop.platform.WindowsPlatform
import com.gallog.desktop.platform.WindowsPlaytimeTracker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Windows dialog for binding a local game `.exe` / shortcut and optional process name
 * for one-click launch and automatic playtime tracking.
 */
@Composable
fun BindGameExecutableDialog(
    game: GameEntry,
    onDismiss: () -> Unit,
    onSave: (executablePath: String, processName: String, launchArgs: String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var executablePath by remember(game.id) { mutableStateOf(game.executablePath) }
    var processName by remember(game.id) { mutableStateOf(game.processName) }
    var launchArgs by remember(game.id) { mutableStateOf(game.launchArgs) }
    var showProcessPicker by remember { mutableStateOf(false) }
    var runningProcesses by remember { mutableStateOf<List<RunningProcessInfo>>(emptyList()) }
    var processFilter by remember { mutableStateOf("") }

    fun refreshProcesses() {
        scope.launch {
            runningProcesses = withContext(Dispatchers.IO) {
                WindowsPlaytimeTracker.listUserCandidateProcesses()
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("绑定游戏程序与自动计时", fontWeight = FontWeight.SemiBold)
                Text(
                    text = "《${game.title}》",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .width(520.dp)
                    .heightIn(max = 560.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "绑定本地 .exe 或快捷方式后，既可在 GalLog 内一键启动游戏，也能在后台自动检测游戏运行并累加游玩时长。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = {
                            scope.launch {
                                WindowsPlatform.pickExecutableFile()?.let { file ->
                                    executablePath = file.absolutePath
                                    if (file.extension.equals("exe", ignoreCase = true) && processName.isBlank()) {
                                        processName = file.name
                                    }
                                }
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("选择本地 .exe", fontSize = 12.sp)
                    }

                    OutlinedButton(
                        onClick = {
                            showProcessPicker = !showProcessPicker
                            if (showProcessPicker) refreshProcesses()
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.Memory, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("从运行进程捕获", fontSize = 12.sp)
                    }
                }

                if (showProcessPicker) {
                    OutlinedCard(
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "点击正在运行的 Galgame 进程自动填入",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                IconButton(
                                    onClick = { refreshProcesses() },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = "刷新进程", modifier = Modifier.size(16.dp))
                                }
                            }

                            OutlinedTextField(
                                value = processFilter,
                                onValueChange = { processFilter = it },
                                placeholder = { Text("过滤进程名或路径...", fontSize = 12.sp) },
                                singleLine = true,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            )

                            val filtered = runningProcesses.filter {
                                processFilter.isBlank() ||
                                    it.processName.contains(processFilter, ignoreCase = true) ||
                                    it.executablePath.contains(processFilter, ignoreCase = true)
                            }
                            if (filtered.isEmpty()) {
                                Text(
                                    text = "未找到匹配的用户进程，请先启动游戏后点击右上角刷新。",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(vertical = 8.dp)
                                )
                            } else {
                                LazyColumn(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 180.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    items(filtered, key = { "${it.pid}_${it.processName}" }) { proc ->
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    executablePath = proc.executablePath
                                                    processName = proc.processName
                                                    showProcessPicker = false
                                                }
                                                .padding(horizontal = 8.dp, vertical = 6.dp)
                                        ) {
                                            Text(
                                                text = proc.processName,
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = proc.executablePath,
                                                fontSize = 10.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                    }
                                }
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = executablePath,
                    onValueChange = { executablePath = it },
                    label = { Text("游戏程序路径（支持 .exe / .lnk / steam://）") },
                    placeholder = { Text("例如：D:\\Games\\Aokana\\aokana.exe") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = processName,
                    onValueChange = { processName = it },
                    label = { Text("监测进程名（选填，适配转区/启动器游戏）") },
                    placeholder = { Text("例如：SiglusEngine.exe 或 BGI.exe") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = launchArgs,
                    onValueChange = { launchArgs = it },
                    label = { Text("启动参数（选填）") },
                    placeholder = { Text("例如：-windowed") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(executablePath.trim(), processName.trim(), launchArgs.trim())
                }
            ) { Text("保存绑定") }
        },
        dismissButton = {
            Row {
                if (game.hasLauncherBinding) {
                    TextButton(
                        onClick = { onSave("", "", "") }
                    ) { Text("解除绑定", color = MaterialTheme.colorScheme.error) }
                }
                TextButton(onClick = onDismiss) { Text("取消") }
            }
        }
    )
}
