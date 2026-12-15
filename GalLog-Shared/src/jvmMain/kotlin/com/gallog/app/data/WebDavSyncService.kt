package com.gallog.app.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URI
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.roundToInt

enum class WebDavSyncMode {
    SMART_MERGE,
    PUSH_OVERWRITE,
    PULL_MERGE
}

data class WebDavTestResult(
    val ok: Boolean,
    val remoteExists: Boolean,
    val message: String
)

data class WebDavMergeOutcome(
    val mergedPayload: BackupPayload,
    val addedFromRemote: Int,
    val updatedFromRemote: Int,
    val deletedByRemote: Int,
    val localOnlyToPush: Int,
    val needsUpload: Boolean
)

data class WebDavSyncResult(
    val mergedPayload: BackupPayload,
    val addedFromRemote: Int,
    val updatedFromRemote: Int,
    val deletedByRemote: Int,
    val pushedToRemote: Boolean,
    val summary: String,
    val syncedAt: Long
)

/**
 * Pure deterministic two-way sync merger shared identically across Android and Windows.
 * - Uses per-game `updatedAt` timestamps and `deletedGameIds` tombstones so deletions propagate cleanly.
 * - Preserves device-local Windows launcher bindings (`executablePath`, `processName`, `launchArgs`)
 *   when syncing with Android (where those fields are empty).
 * - Unions `playSessions` from both devices and preserves playtime tracked on another device
 *   even if a non-playtime edit occurred later on mobile.
 * - Never overwrites local WebDAV credentials or device-specific settings.
 */
object WebDavSyncMerger {

    private const val TOMBSTONE_RETENTION_MS = 90L * 24L * 3600L * 1000L
    private const val MAX_SESSIONS_PER_GAME = 500

    fun stripSecretsForCloud(payload: BackupPayload, exportedAt: String): BackupPayload {
        val safeSettings = payload.settings.copy(
            webDavUrl = "",
            webDavUsername = "",
            webDavPassword = "",
            webDavRemoteFile = "gallog_cloud_sync_v1.json",
            webDavAutoSync = false,
            lastSyncAt = 0L,
            lastSyncSummary = ""
        )
        return payload.copy(
            version = 1,
            exportedAt = exportedAt,
            settings = safeSettings
        )
    }

    fun merge(
        local: BackupPayload,
        remote: BackupPayload?,
        nowMs: Long = System.currentTimeMillis()
    ): WebDavMergeOutcome {
        if (remote == null) {
            val prunedTombstones = pruneTombstones(local.deletedGameIds, local.games.map { it.id }.toSet(), nowMs)
            return WebDavMergeOutcome(
                mergedPayload = local.copy(deletedGameIds = prunedTombstones),
                addedFromRemote = 0,
                updatedFromRemote = 0,
                deletedByRemote = 0,
                localOnlyToPush = local.games.size,
                needsUpload = true
            )
        }

        val combinedTombstones = LinkedHashMap<String, Long>()
        local.deletedGameIds.forEach { (id, ts) -> combinedTombstones[id] = ts }
        remote.deletedGameIds.forEach { (id, ts) ->
            combinedTombstones[id] = max(combinedTombstones[id] ?: 0L, ts)
        }

        val localById = local.games.associateBy { it.id }
        val remoteById = remote.games.associateBy { it.id }
        val allIds = LinkedHashSet<String>().apply {
            addAll(localById.keys)
            addAll(remoteById.keys)
        }

        val mergedGames = mutableListOf<GameEntry>()
        var addedFromRemote = 0
        var updatedFromRemote = 0
        var deletedByRemote = 0
        var localOnlyToPush = 0
        var differsFromRemote = false

        for (id in allIds) {
            val l = localById[id]
            val r = remoteById[id]
            val delTs = combinedTombstones[id] ?: 0L

            when {
                l != null && r != null -> {
                    val newestEdit = max(l.updatedAt, r.updatedAt)
                    if (delTs > newestEdit) {
                        deletedByRemote++
                        differsFromRemote = true
                        continue
                    }

                    val remoteNewer = r.updatedAt > l.updatedAt
                    val base = if (remoteNewer) r else l
                    val other = if (remoteNewer) l else r

                    val mergedSessions = mergePlaySessions(l.playSessions, r.playSessions)
                    val baseSessionIds = base.playSessions.map { it.id }.toSet()
                    val extraSessions = other.playSessions.filterNot { it.id in baseSessionIds }
                    val extraHours = extraSessions.sumOf { it.durationSeconds } / 3600.0
                    val adjustedPlayHours = if (extraHours > 0.0) {
                        ((base.playHours + extraHours) * 10.0).roundToInt() / 10f
                    } else {
                        base.playHours
                    }

                    // Preserve local Windows executable bindings when remote side (e.g. Android) has them blank
                    val preservedExe = if (remoteNewer && r.executablePath.isBlank()) l.executablePath else base.executablePath
                    val preservedProc = if (remoteNewer && r.processName.isBlank()) l.processName else base.processName
                    val preservedArgs = if (remoteNewer && r.launchArgs.isBlank()) l.launchArgs else base.launchArgs
                    val preservedWriters = base.writers.ifEmpty { other.writers }
                    val preservedArtists = base.artists.ifEmpty { other.artists }

                    val mergedEntry = base.copy(
                        writers = preservedWriters,
                        artists = preservedArtists,
                        playHours = adjustedPlayHours,
                        lastPlayedAt = max(l.lastPlayedAt, r.lastPlayedAt),
                        playSessions = mergedSessions,
                        executablePath = preservedExe,
                        processName = preservedProc,
                        launchArgs = preservedArgs
                    )

                    if (remoteNewer && mergedEntry != l) {
                        updatedFromRemote++
                    }
                    if (mergedEntry != r) {
                        differsFromRemote = true
                    }
                    mergedGames.add(mergedEntry)
                }

                l != null -> {
                    if (delTs > l.updatedAt) {
                        deletedByRemote++
                    } else {
                        localOnlyToPush++
                        differsFromRemote = true
                        mergedGames.add(l)
                    }
                }

                r != null -> {
                    if (delTs > r.updatedAt) {
                        differsFromRemote = true
                    } else {
                        addedFromRemote++
                        mergedGames.add(r)
                    }
                }
            }
        }

        // Keep newest updated games first
        val sortedGames = mergedGames.sortedByDescending { it.updatedAt }
        val survivingIds = sortedGames.map { it.id }.toSet()
        val finalTombstones = pruneTombstones(combinedTombstones, survivingIds, nowMs)
        if (finalTombstones != remote.deletedGameIds) {
            differsFromRemote = true
        }

        // Merge brand profiles keeping newer summary per brand
        val mergedProfiles = LinkedHashMap<String, BrandProfile>(local.brandProfiles)
        remote.brandProfiles.forEach { (brand, rProf) ->
            val lProf = mergedProfiles[brand]
            if (lProf == null || (rProf.summary.isNotBlank() && rProf.updatedAt > lProf.updatedAt)) {
                mergedProfiles[brand] = rProf
            }
        }
        if (mergedProfiles != remote.brandProfiles) {
            differsFromRemote = true
        }

        // Merge non-secret user preferences without overwriting local WebDAV/tray settings
        val mergedNickname = if (
            local.settings.playerNickname == "Galgame 旅人" &&
            remote.settings.playerNickname.isNotBlank() &&
            remote.settings.playerNickname != "Galgame 旅人"
        ) {
            remote.settings.playerNickname
        } else {
            local.settings.playerNickname
        }

        val mergedSettings = local.settings.copy(
            playerNickname = mergedNickname
        )

        val mergedPayload = BackupPayload(
            version = 1,
            exportedAt = local.exportedAt,
            settings = mergedSettings,
            games = sortedGames,
            brandProfiles = mergedProfiles,
            deletedGameIds = finalTombstones
        )

        return WebDavMergeOutcome(
            mergedPayload = mergedPayload,
            addedFromRemote = addedFromRemote,
            updatedFromRemote = updatedFromRemote,
            deletedByRemote = deletedByRemote,
            localOnlyToPush = localOnlyToPush,
            needsUpload = differsFromRemote
        )
    }

    private fun mergePlaySessions(a: List<PlaySession>, b: List<PlaySession>): List<PlaySession> {
        if (a.isEmpty() && b.isEmpty()) return emptyList()
        val byId = LinkedHashMap<String, PlaySession>()
        (a + b).forEach { session ->
            val existing = byId[session.id]
            if (existing == null || session.durationSeconds > existing.durationSeconds) {
                byId[session.id] = session
            }
        }
        return byId.values
            .sortedByDescending { it.startedAt }
            .take(MAX_SESSIONS_PER_GAME)
    }

    private fun pruneTombstones(
        tombstones: Map<String, Long>,
        survivingIds: Set<String>,
        nowMs: Long
    ): Map<String, Long> {
        val cutoff = nowMs - TOMBSTONE_RETENTION_MS
        return tombstones.filter { (id, ts) ->
            id !in survivingIds && ts >= cutoff
        }
    }
}

/**
 * Standard RFC 4918 WebDAV client (OkHttp) compatible with Jianguoyun (坚果云),
 * Nextcloud, OwnCloud, Alist, and Synology NAS.
 */
class WebDavSyncService(
    private val client: OkHttpClient = defaultClient(),
    private val userAgent: String = "GalLog-WebDAV/$GALLOG_VERSION (https://github.com/kanleoxz/Gallog)"
) {

    companion object {
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(25, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()

        fun resolveRemoteFileUrl(settings: AppSettings): String {
            val rawBase = settings.webDavUrl.trim()
            require(rawBase.isNotEmpty()) { "请先填写 WebDAV 服务器地址" }
            val normalizedBase = if (rawBase.startsWith("http://", true) || rawBase.startsWith("https://", true)) {
                rawBase
            } else {
                "https://$rawBase"
            }.trimEnd('/')

            if (normalizedBase.endsWith(".json", ignoreCase = true)) {
                return normalizedBase
            }
            val fileName = settings.webDavRemoteFile
                .trim()
                .trim('/')
                .ifBlank { "gallog_cloud_sync_v1.json" }
                .let { if (it.endsWith(".json", ignoreCase = true)) it else "$it.json" }
            return "$normalizedBase/$fileName"
        }

        fun resolveParentFolderUrl(fileUrl: String): String {
            val trimmed = fileUrl.trimEnd('/')
            val idx = trimmed.lastIndexOf('/')
            return if (idx > 8) trimmed.substring(0, idx) else trimmed
        }
    }

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val xmlMediaType = "application/xml; charset=utf-8".toMediaType()

    private fun authHeader(settings: AppSettings): String {
        val user = settings.webDavUsername.trim()
        val pass = settings.webDavPassword
        require(user.isNotEmpty() && pass.isNotEmpty()) { "请填写 WebDAV 用户名和密码" }
        return Credentials.basic(user, pass, Charsets.UTF_8)
    }

    suspend fun testConnection(settings: AppSettings): WebDavTestResult = withContext(Dispatchers.IO) {
        try {
            val fileUrl = resolveRemoteFileUrl(settings)
            val folderUrl = resolveParentFolderUrl(fileUrl)
            val auth = authHeader(settings)

            // 1. Check whether the remote sync JSON file already exists via GET/HEAD or PROPFIND Depth: 0
            val fileCheckReq = Request.Builder()
                .url(fileUrl)
                .method("PROPFIND", propfindBody())
                .header("Authorization", auth)
                .header("User-Agent", userAgent)
                .header("Depth", "0")
                .build()

            client.newCall(fileCheckReq).execute().use { resp ->
                when (resp.code) {
                    200, 207 -> return@withContext WebDavTestResult(
                        ok = true,
                        remoteExists = true,
                        message = "连接成功！云端已存在 GalLog 同步档案，可直接双向同步。"
                    )
                    401 -> return@withContext WebDavTestResult(
                        ok = false,
                        remoteExists = false,
                        message = "认证失败 (HTTP 401)：请检查用户名与密码（坚果云请使用网页端生成的“应用密码”）。"
                    )
                    403 -> return@withContext WebDavTestResult(
                        ok = false,
                        remoteExists = false,
                        message = "权限不足 (HTTP 403)：该账号无权访问此 WebDAV 路径。"
                    )
                    404 -> {
                        // File does not exist yet -> check parent directory
                    }
                    else -> {
                        // Fall through to folder check in case server blocks PROPFIND on file
                    }
                }
            }

            val folderReq = Request.Builder()
                .url("$folderUrl/")
                .method("PROPFIND", propfindBody())
                .header("Authorization", auth)
                .header("User-Agent", userAgent)
                .header("Depth", "0")
                .build()

            client.newCall(folderReq).execute().use { resp ->
                when (resp.code) {
                    200, 207 -> WebDavTestResult(
                        ok = true,
                        remoteExists = false,
                        message = "连接成功！云端目录已就绪（尚无同步文件，首次同步将自动上传）。"
                    )
                    404 -> {
                        // Check server root via OPTIONS to distinguish missing subfolder vs bad URL
                        val optReq = Request.Builder()
                            .url(parentRootUrl(folderUrl))
                            .method("OPTIONS", null)
                            .header("Authorization", auth)
                            .header("User-Agent", userAgent)
                            .build()
                        client.newCall(optReq).execute().use { optResp ->
                            when (optResp.code) {
                                in 200..299, 207 -> WebDavTestResult(
                                    ok = true,
                                    remoteExists = false,
                                    message = "连接成功！目标目录尚不存在，首次同步将自动创建目录并上传。"
                                )
                                401 -> WebDavTestResult(
                                    ok = false,
                                    remoteExists = false,
                                    message = "认证失败 (HTTP 401)：请检查账号或坚果云应用密码。"
                                )
                                else -> WebDavTestResult(
                                    ok = false,
                                    remoteExists = false,
                                    message = "目标路径不存在 (HTTP 404)，请确认 WebDAV 目录地址。"
                                )
                            }
                        }
                    }
                    401 -> WebDavTestResult(
                        ok = false,
                        remoteExists = false,
                        message = "认证失败 (HTTP 401)：请检查用户名与密码（坚果云请使用“应用密码”）。"
                    )
                    403 -> WebDavTestResult(
                        ok = false,
                        remoteExists = false,
                        message = "无权访问该 WebDAV 目录 (HTTP 403)。"
                    )
                    else -> WebDavTestResult(
                        ok = false,
                        remoteExists = false,
                        message = "服务器返回 HTTP ${resp.code}，请检查 WebDAV 地址。"
                    )
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            WebDavTestResult(
                ok = false,
                remoteExists = false,
                message = "连接失败：${e.message?.take(60) ?: "请检查网络或地址"}"
            )
        }
    }

    suspend fun sync(
        settings: AppSettings,
        localPayload: BackupPayload,
        mode: WebDavSyncMode = WebDavSyncMode.SMART_MERGE
    ): Result<WebDavSyncResult> = withContext(Dispatchers.IO) {
        runCatching {
            val fileUrl = resolveRemoteFileUrl(settings)
            val auth = authHeader(settings)
            val nowMs = System.currentTimeMillis()
            val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(nowMs))

            when (mode) {
                WebDavSyncMode.PUSH_OVERWRITE -> {
                    val sanitized = WebDavSyncMerger.stripSecretsForCloud(localPayload, timestamp)
                    uploadJson(fileUrl, auth, sanitized)
                    val summary = "已上传覆盖云端（共 ${localPayload.games.size} 部作品）"
                    WebDavSyncResult(
                        mergedPayload = localPayload.copy(
                            settings = localPayload.settings.copy(lastSyncAt = nowMs, lastSyncSummary = summary)
                        ),
                        addedFromRemote = 0,
                        updatedFromRemote = 0,
                        deletedByRemote = 0,
                        pushedToRemote = true,
                        summary = summary,
                        syncedAt = nowMs
                    )
                }

                WebDavSyncMode.PULL_MERGE -> {
                    val remote = downloadJson(fileUrl, auth)
                        ?: throw IllegalStateException("云端尚无同步文件，请先在另一台设备执行上传或智能同步")
                    val outcome = WebDavSyncMerger.merge(localPayload, remote, nowMs)
                    val summary = buildSummary(outcome, pushed = false)
                    WebDavSyncResult(
                        mergedPayload = outcome.mergedPayload.copy(
                            settings = outcome.mergedPayload.settings.copy(lastSyncAt = nowMs, lastSyncSummary = summary)
                        ),
                        addedFromRemote = outcome.addedFromRemote,
                        updatedFromRemote = outcome.updatedFromRemote,
                        deletedByRemote = outcome.deletedByRemote,
                        pushedToRemote = false,
                        summary = summary,
                        syncedAt = nowMs
                    )
                }

                WebDavSyncMode.SMART_MERGE -> {
                    val remote = downloadJson(fileUrl, auth)
                    val outcome = WebDavSyncMerger.merge(localPayload, remote, nowMs)
                    if (outcome.needsUpload) {
                        val sanitized = WebDavSyncMerger.stripSecretsForCloud(outcome.mergedPayload, timestamp)
                        uploadJson(fileUrl, auth, sanitized)
                    }
                    val summary = buildSummary(outcome, pushed = outcome.needsUpload)
                    WebDavSyncResult(
                        mergedPayload = outcome.mergedPayload.copy(
                            settings = outcome.mergedPayload.settings.copy(lastSyncAt = nowMs, lastSyncSummary = summary)
                        ),
                        addedFromRemote = outcome.addedFromRemote,
                        updatedFromRemote = outcome.updatedFromRemote,
                        deletedByRemote = outcome.deletedByRemote,
                        pushedToRemote = outcome.needsUpload,
                        summary = summary,
                        syncedAt = nowMs
                    )
                }
            }
        }
    }

    private fun downloadJson(fileUrl: String, auth: String): BackupPayload? {
        val req = Request.Builder()
            .url(fileUrl)
            .get()
            .header("Authorization", auth)
            .header("User-Agent", userAgent)
            .header("Accept", "application/json")
            .build()

        client.newCall(req).execute().use { resp ->
            return when (resp.code) {
                200 -> {
                    val raw = resp.body?.string().orEmpty().removePrefix("\uFEFF").trim()
                    if (raw.isEmpty()) return null
                    val element = json.parseToJsonElement(raw)
                    if (element !is JsonObject || element["games"] !is JsonArray) {
                        throw IllegalStateException("云端文件不是有效的 GalLog JSON 同步格式")
                    }
                    json.decodeFromString<BackupPayload>(raw)
                }
                404 -> null
                401 -> throw IllegalStateException("WebDAV 认证失败 (401)，请检查账号或应用密码")
                403 -> throw IllegalStateException("WebDAV 无访问权限 (403)")
                else -> throw IllegalStateException("拉取云端备份失败 (HTTP ${resp.code})")
            }
        }
    }

    private fun uploadJson(fileUrl: String, auth: String, payload: BackupPayload) {
        val parentFolder = resolveParentFolderUrl(fileUrl)
        ensureRemoteDirectory(parentFolder, auth)

        val content = json.encodeToString(payload)
        val req = Request.Builder()
            .url(fileUrl)
            .put(content.toRequestBody(jsonMediaType))
            .header("Authorization", auth)
            .header("User-Agent", userAgent)
            .build()

        client.newCall(req).execute().use { resp ->
            when (resp.code) {
                in 200..299 -> return
                401 -> throw IllegalStateException("WebDAV 认证失败 (401)，请检查账号或应用密码")
                403 -> throw IllegalStateException("WebDAV 无写入权限 (403)")
                409 -> throw IllegalStateException("云端父目录不存在 (409)，请先在网盘中创建目标目录")
                else -> throw IllegalStateException("上传云端失败 (HTTP ${resp.code})")
            }
        }
    }

    private fun ensureRemoteDirectory(folderUrl: String, auth: String) {
        // Attempt MKCOL on the target folder; if 409 (intermediate folder missing), create up to 2 ancestor levels
        val code = sendMkcol(folderUrl, auth)
        if (code == 409) {
            val parent = resolveParentFolderUrl(folderUrl)
            if (parent != folderUrl) {
                sendMkcol(parent, auth)
                sendMkcol(folderUrl, auth)
            }
        }
    }

    private fun sendMkcol(folderUrl: String, auth: String): Int {
        val normalized = folderUrl.trimEnd('/') + "/"
        val req = Request.Builder()
            .url(normalized)
            .method("MKCOL", ByteArray(0).toRequestBody(null))
            .header("Authorization", auth)
            .header("User-Agent", userAgent)
            .build()
        return runCatching {
            client.newCall(req).execute().use { it.code }
        }.getOrDefault(0)
    }

    private fun parentRootUrl(folderUrl: String): String {
        return runCatching {
            val uri = URI(folderUrl)
            val segments = uri.path.trim('/').split('/').filter { it.isNotBlank() }
            val rootPath = if (segments.size > 1) "/${segments.first()}/" else "/"
            "${uri.scheme}://${uri.authority}$rootPath"
        }.getOrDefault(folderUrl)
    }

    private fun propfindBody() =
        """<?xml version="1.0" encoding="utf-8"?><D:propfind xmlns:D="DAV:"><D:prop><D:resourcetype/></D:prop></D:propfind>"""
            .toRequestBody(xmlMediaType)

    private fun buildSummary(outcome: WebDavMergeOutcome, pushed: Boolean): String {
        val parts = mutableListOf<String>()
        if (outcome.addedFromRemote > 0) parts.add("拉取新增 ${outcome.addedFromRemote} 部")
        if (outcome.updatedFromRemote > 0) parts.add("更新 ${outcome.updatedFromRemote} 部")
        if (outcome.deletedByRemote > 0) parts.add("同步删除 ${outcome.deletedByRemote} 部")
        if (pushed) {
            if (outcome.localOnlyToPush > 0) {
                parts.add("上传 ${outcome.localOnlyToPush} 部")
            } else {
                parts.add("已推送最新变更")
            }
        }
        return if (parts.isEmpty()) {
            "云端已是最新，无需变更（共 ${outcome.mergedPayload.games.size} 部）"
        } else {
            "同步完成：${parts.joinToString("，")}（共 ${outcome.mergedPayload.games.size} 部）"
        }
    }
}
