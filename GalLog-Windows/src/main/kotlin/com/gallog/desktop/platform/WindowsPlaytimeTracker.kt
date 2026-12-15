package com.gallog.desktop.platform

import com.gallog.app.data.GameEntry
import com.gallog.app.data.PlaySession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.Desktop
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class RunningProcessInfo(
    val pid: Long,
    val executablePath: String,
    val processName: String
)

data class ActiveTrackingSession(
    val gameId: String,
    val gameTitle: String,
    val processName: String,
    val isManual: Boolean,
    val startedAt: Long,
    val accumulatedSeconds: Long = 0L,
    val lastResumeAt: Long = startedAt,
    val isPaused: Boolean = false,
    val displayElapsedSeconds: Long = 0L
) {
    fun elapsedSecondsAt(nowMs: Long): Long {
        val activeDelta = if (isPaused) 0L else ((nowMs - lastResumeAt).coerceAtLeast(0L) / 1000L)
        return accumulatedSeconds + activeDelta
    }
}

/**
 * Pure process matching and command-line tokenizing logic extracted for deterministic unit testing.
 */
object ProcessMatcher {

    private val ignoredDirectoryExes = setOf(
        "unins000.exe", "uninstall.exe", "setup.exe", "update.exe", "updater.exe", "crashreporter.exe"
    )

    private val systemProcessNames = setOf(
        "system", "registry", "smss.exe", "csrss.exe", "wininit.exe", "services.exe", "lsass.exe",
        "svchost.exe", "fontdrvhost.exe", "dwm.exe", "winlogon.exe", "spoolsv.exe", "conhost.exe",
        "explorer.exe", "searchhost.exe", "startmenuexperiencehost.exe", "shellexperiencehost.exe",
        "runtimebroker.exe", "taskhostw.exe", "sihost.exe", "ctfmon.exe", "dllhost.exe",
        "textinputhost.exe", "widgetservice.exe", "widgets.exe", "msedgewebview2.exe",
        "gallog.exe", "java.exe", "javaw.exe", "cmd.exe", "powershell.exe", "pwsh.exe"
    )

    fun normalizePath(raw: String): String =
        raw.trim().trim('"').replace('/', '\\').lowercase(Locale.ROOT)

    fun normalizeProcessName(raw: String): String {
        val cleaned = raw.trim().trim('"').substringAfterLast('\\').substringAfterLast('/').lowercase(Locale.ROOT)
        return if (cleaned.isNotEmpty() && !cleaned.endsWith(".exe")) "$cleaned.exe" else cleaned
    }

    fun isSystemProcess(proc: RunningProcessInfo): Boolean {
        val pathNorm = normalizePath(proc.executablePath)
        val nameNorm = proc.processName.lowercase(Locale.ROOT)
        if (nameNorm in systemProcessNames) return true
        if (pathNorm.startsWith("c:\\windows\\") || pathNorm.startsWith("c:\\program files\\windowsapps\\")) {
            return true
        }
        return false
    }

    /**
     * Returns the first running process matching [game], supporting:
     * 1. Explicit `processName` override (ideal for Locale Emulator / Steam / multi-stage launchers).
     * 2. Exact `executablePath` match or executable file name match.
     * 3. When [allowFolderFallback] is true (e.g. just launched from GalLog), any non-uninstaller `.exe`
     *    running from inside the same game installation directory.
     */
    fun findMatchingProcess(
        game: GameEntry,
        processes: List<RunningProcessInfo>,
        allowFolderFallback: Boolean = false
    ): RunningProcessInfo? {
        val targetProcName = game.processName.trim().takeIf { it.isNotEmpty() }?.let(::normalizeProcessName)
        val targetExePath = game.executablePath.trim().takeIf { it.isNotEmpty() }?.let(::normalizePath)
        val targetExeName = targetExePath
            ?.takeIf { it.endsWith(".exe") }
            ?.substringAfterLast('\\')

        if (targetProcName != null) {
            processes.firstOrNull { it.processName.lowercase(Locale.ROOT) == targetProcName }?.let { return it }
        }

        if (targetExePath != null) {
            processes.firstOrNull { normalizePath(it.executablePath) == targetExePath }?.let { return it }
            if (targetExeName != null) {
                processes.firstOrNull { it.processName.lowercase(Locale.ROOT) == targetExeName }?.let { return it }
            }
            if (allowFolderFallback) {
                val parentDir = targetExePath.substringBeforeLast('\\', "")
                if (parentDir.length >= 4) {
                    val dirPrefix = "$parentDir\\"
                    processes.firstOrNull { proc ->
                        val p = normalizePath(proc.executablePath)
                        p.startsWith(dirPrefix) && proc.processName.lowercase(Locale.ROOT) !in ignoredDirectoryExes
                    }?.let { return it }
                }
            }
        }
        return null
    }

    fun tokenizeArgs(raw: String): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        for (ch in raw.trim()) {
            when {
                ch == '"' -> inQuotes = !inQuotes
                ch.isWhitespace() && !inQuotes -> {
                    if (current.isNotEmpty()) {
                        result.add(current.toString())
                        current.clear()
                    }
                }
                else -> current.append(ch)
            }
        }
        if (current.isNotEmpty()) result.add(current.toString())
        return result
    }
}

/**
 * Low-overhead Windows background playtime tracker using JDK 17 native `ProcessHandle.allProcesses()`.
 * Supports:
 * - Automatic detection of bound games even when launched outside GalLog.
 * - One-click game launch with proper working directory (required by most Galgame engines).
 * - Launch grace period (15s) and exit grace period (6s) to handle multi-stage launchers seamlessly.
 * - Manual timer mode for Switch / Steam Deck / unbound titles.
 */
class WindowsPlaytimeTracker(
    private val scope: CoroutineScope,
    private val gamesProvider: () -> List<GameEntry>,
    private val autoTrackEnabledProvider: () -> Boolean,
    private val onSessionFinalized: (gameId: String, session: PlaySession) -> Unit,
    private val onTrackingStarted: (gameTitle: String, isManual: Boolean) -> Unit = { _, _ -> },
    private val processProvider: () -> List<RunningProcessInfo> = ::scanRunningProcesses,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    companion object {
        const val AUTO_SAVE_MIN_SECONDS = 30L
        const val MANUAL_SAVE_MIN_SECONDS = 10L
        private const val POLL_INTERVAL_MS = 3_000L
        private const val LAUNCH_GRACE_MS = 18_000L
        private const val EXIT_GRACE_MISSES = 2 // 2 * 3s = 6s grace period

        fun scanRunningProcesses(): List<RunningProcessInfo> {
            return runCatching {
                ProcessHandle.allProcesses().use { stream ->
                    stream
                        .filter { it.isAlive }
                        .map { ph ->
                            val cmd = ph.info().command().orElse("")
                            val name = cmd.substringAfterLast('\\').substringAfterLast('/')
                            RunningProcessInfo(
                                pid = ph.pid(),
                                executablePath = cmd,
                                processName = name
                            )
                        }
                        .filter { it.processName.isNotBlank() }
                        .toList()
                }
            }.getOrDefault(emptyList())
        }

        fun listUserCandidateProcesses(): List<RunningProcessInfo> {
            return scanRunningProcesses()
                .filterNot { ProcessMatcher.isSystemProcess(it) }
                .distinctBy { it.processName.lowercase(Locale.ROOT) }
                .sortedBy { it.processName.lowercase(Locale.ROOT) }
        }
    }

    private val _activeSession = MutableStateFlow<ActiveTrackingSession?>(null)
    val activeSession: StateFlow<ActiveTrackingSession?> = _activeSession.asStateFlow()

    private var monitorJob: Job? = null
    private var tickJob: Job? = null
    private var launchedGraceUntilMs: Long = 0L
    private var consecutiveMisses: Int = 0

    fun startMonitoring() {
        if (monitorJob?.isActive == true) return

        tickJob = scope.launch {
            while (isActive) {
                val cur = _activeSession.value
                if (cur != null) {
                    val elapsed = cur.elapsedSecondsAt(clock())
                    if (elapsed != cur.displayElapsedSeconds) {
                        _activeSession.value = cur.copy(displayElapsedSeconds = elapsed)
                    }
                }
                delay(1_000L)
            }
        }

        monitorJob = scope.launch(Dispatchers.IO) {
            while (isActive) {
                runCatching { pollOnce() }
                delay(POLL_INTERVAL_MS)
            }
        }
    }

    fun stopMonitoringAndFlush() {
        monitorJob?.cancel()
        tickJob?.cancel()
        val pending = finalizeActiveInternal(minSeconds = MANUAL_SAVE_MIN_SECONDS)
        if (pending != null) {
            onSessionFinalized(pending.first, pending.second)
        }
    }

    /**
     * Executes a single process scan cycle (exposed internally for deterministic unit tests).
     */
    internal fun pollOnce() {
        val now = clock()
        val current = _activeSession.value
        val games = gamesProvider()

        if (current != null) {
            if (current.isManual) return
            val boundGame = games.find { it.id == current.gameId }
            if (boundGame == null || !boundGame.hasLauncherBinding) {
                val finished = finalizeActiveInternal(minSeconds = AUTO_SAVE_MIN_SECONDS)
                if (finished != null) onSessionFinalized(finished.first, finished.second)
                return
            }

            val processes = processProvider()
            val match = ProcessMatcher.findMatchingProcess(
                game = boundGame,
                processes = processes,
                allowFolderFallback = true
            )
            if (match != null) {
                consecutiveMisses = 0
                if (match.processName != current.processName && match.processName.isNotBlank()) {
                    _activeSession.value = current.copy(processName = match.processName)
                }
            } else if (now >= launchedGraceUntilMs) {
                consecutiveMisses++
                if (consecutiveMisses >= EXIT_GRACE_MISSES) {
                    val finished = finalizeActiveInternal(minSeconds = AUTO_SAVE_MIN_SECONDS)
                    if (finished != null) {
                        onSessionFinalized(finished.first, finished.second)
                    }
                }
            }
            return
        }

        if (!autoTrackEnabledProvider()) return
        val boundGames = games.filter { it.hasLauncherBinding }
        if (boundGames.isEmpty()) return

        val processes = processProvider()
        for (game in boundGames) {
            val matched = ProcessMatcher.findMatchingProcess(
                game = game,
                processes = processes,
                allowFolderFallback = false
            )
            if (matched != null) {
                consecutiveMisses = 0
                launchedGraceUntilMs = 0L
                _activeSession.value = ActiveTrackingSession(
                    gameId = game.id,
                    gameTitle = game.title,
                    processName = matched.processName.ifBlank { game.processName },
                    isManual = false,
                    startedAt = now,
                    accumulatedSeconds = 0L,
                    lastResumeAt = now,
                    isPaused = false,
                    displayElapsedSeconds = 0L
                )
                onTrackingStarted(game.title, false)
                break
            }
        }
    }

    suspend fun launchGame(game: GameEntry): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val rawPath = game.executablePath.trim().trim('"')
            require(rawPath.isNotEmpty()) { "尚未为《${game.title}》绑定本地游戏可执行文件" }

            // Support steam:// or custom URL scheme shortcuts cleanly
            if (rawPath.startsWith("steam://", ignoreCase = true) || rawPath.startsWith("http://", true) || rawPath.startsWith("https://", true)) {
                ProcessBuilder("cmd", "/c", "start", "", rawPath).start()
            } else {
                val exeFile = File(rawPath)
                require(exeFile.exists()) { "找不到绑定文件：${exeFile.name}，请检查路径是否移动" }
                val ext = exeFile.extension.lowercase(Locale.ROOT)
                when (ext) {
                    "lnk", "url" -> {
                        if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
                            Desktop.getDesktop().open(exeFile)
                        } else {
                            ProcessBuilder("cmd", "/c", "start", "", exeFile.absolutePath)
                                .directory(exeFile.parentFile)
                                .start()
                        }
                    }
                    "bat", "cmd" -> {
                        val cmd = mutableListOf("cmd", "/c", exeFile.absolutePath)
                        if (game.launchArgs.isNotBlank()) {
                            cmd.addAll(ProcessMatcher.tokenizeArgs(game.launchArgs))
                        }
                        ProcessBuilder(cmd)
                            .directory(exeFile.parentFile)
                            .start()
                    }
                    else -> {
                        val cmd = mutableListOf(exeFile.absolutePath)
                        if (game.launchArgs.isNotBlank()) {
                            cmd.addAll(ProcessMatcher.tokenizeArgs(game.launchArgs))
                        }
                        ProcessBuilder(cmd)
                            .directory(exeFile.parentFile)
                            .start()
                    }
                }
            }

            // Finalize any previously running session before starting the new one
            val prev = finalizeActiveInternal(minSeconds = MANUAL_SAVE_MIN_SECONDS)
            if (prev != null) {
                onSessionFinalized(prev.first, prev.second)
            }

            val now = clock()
            consecutiveMisses = 0
            launchedGraceUntilMs = now + LAUNCH_GRACE_MS
            val label = game.processName.ifBlank { File(rawPath).name }
            _activeSession.value = ActiveTrackingSession(
                gameId = game.id,
                gameTitle = game.title,
                processName = label,
                isManual = false,
                startedAt = now,
                accumulatedSeconds = 0L,
                lastResumeAt = now,
                isPaused = false,
                displayElapsedSeconds = 0L
            )
            onTrackingStarted(game.title, false)
        }
    }

    fun startManualTimer(game: GameEntry) {
        val prev = finalizeActiveInternal(minSeconds = MANUAL_SAVE_MIN_SECONDS)
        if (prev != null) {
            onSessionFinalized(prev.first, prev.second)
        }
        val now = clock()
        consecutiveMisses = 0
        launchedGraceUntilMs = 0L
        _activeSession.value = ActiveTrackingSession(
            gameId = game.id,
            gameTitle = game.title,
            processName = "手动计时",
            isManual = true,
            startedAt = now,
            accumulatedSeconds = 0L,
            lastResumeAt = now,
            isPaused = false,
            displayElapsedSeconds = 0L
        )
        onTrackingStarted(game.title, true)
    }

    fun togglePause() {
        val cur = _activeSession.value ?: return
        val now = clock()
        _activeSession.value = if (cur.isPaused) {
            cur.copy(isPaused = false, lastResumeAt = now)
        } else {
            val total = cur.elapsedSecondsAt(now)
            cur.copy(
                isPaused = true,
                accumulatedSeconds = total,
                displayElapsedSeconds = total
            )
        }
    }

    fun stopAndSave(): PlaySession? {
        val finished = finalizeActiveInternal(minSeconds = MANUAL_SAVE_MIN_SECONDS) ?: return null
        onSessionFinalized(finished.first, finished.second)
        return finished.second
    }

    fun discardSession() {
        consecutiveMisses = 0
        launchedGraceUntilMs = 0L
        _activeSession.value = null
    }

    @Synchronized
    private fun finalizeActiveInternal(minSeconds: Long): Pair<String, PlaySession>? {
        val cur = _activeSession.value ?: return null
        val now = clock()
        val totalSeconds = cur.elapsedSecondsAt(now)
        consecutiveMisses = 0
        launchedGraceUntilMs = 0L
        _activeSession.value = null

        if (totalSeconds < minSeconds) return null
        val dateStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(cur.startedAt))
        val session = PlaySession(
            date = dateStr,
            startedAt = cur.startedAt,
            endedAt = now,
            durationSeconds = totalSeconds,
            device = "Windows"
        )
        return cur.gameId to session
    }
}
