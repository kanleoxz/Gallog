package com.gallog.app.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.roundToInt

/**
 * Official-API batch importer for Bangumi (API v0 user game collections) and VNDB (Kana API v2 ulist).
 * Supports public accounts out of the box and optional Access Token / API Token for private collections.
 */
class AccountImportService(
    private val client: OkHttpClient = ScraperService.defaultClient(),
    private val bangumiApiBase: String = "https://api.bgm.tv",
    private val vndbApiBase: String = "https://api.vndb.org",
    private val userAgent: String = "GalLog/$GALLOG_VERSION (https://github.com/kanleoxz/Gallog)"
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val genericNoiseTags = setOf("PC", "GALGAME", "Galgame", "汉化", "游戏", "生肉", "官中")

    companion object {
        internal const val MAX_SAFETY_PAGES = 500
        private val bangumiUrlRegex = Regex("(?:bgm\\.tv|bangumi\\.tv|chii\\.in)/user/([^/?#]+)", RegexOption.IGNORE_CASE)
        private val vndbUrlRegex = Regex("vndb\\.org/(u\\d+)", RegexOption.IGNORE_CASE)
        private val vndbUidRegex = Regex("^u\\d+$", RegexOption.IGNORE_CASE)
        private val vndbSpoilerRegex = Regex("\\[spoiler\\][\\s\\S]*?\\[/spoiler\\]", RegexOption.IGNORE_CASE)
        private val vndbBbCodeTagRegex = Regex("\\[/?[^\\]]+\\]")
        private val horizontalSpacesRegex = Regex("[ \\t]+")

        fun extractAccountIdentifier(raw: String, platform: ExternalAccountPlatform): String {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return ""
            return when (platform) {
                ExternalAccountPlatform.BANGUMI -> {
                    bangumiUrlRegex.find(trimmed)?.groupValues?.get(1)?.trim()
                        ?: trimmed.trimStart('@').trim('/')
                }
                ExternalAccountPlatform.VNDB -> {
                    vndbUrlRegex.find(trimmed)?.groupValues?.get(1)?.lowercase()
                        ?: trimmed.trimStart('@').trim('/')
                }
            }
        }

        private fun normalizeTitleKey(text: String): String {
            return LocalizationHelper.toSimplifiedChinese(text)
                .lowercase()
                .replace(Regex("[\\s·・*＊\\-_/／()（）:：!！?？~～「」『』]+"), "")
        }

        private fun matchExistingGameId(candidate: GameEntry, existingGames: List<GameEntry>): String? {
            val candSource = candidate.sourceUrl.trim().trimEnd('/').lowercase()
            if (candSource.isNotEmpty()) {
                val byUrl = existingGames.firstOrNull {
                    it.sourceUrl.trim().trimEnd('/').lowercase() == candSource
                }
                if (byUrl != null) return byUrl.id
            }
            val candKeys = buildSet {
                val k1 = normalizeTitleKey(candidate.title)
                if (k1.length >= 2) add(k1)
                candidate.originalTitle.split(" / ", "/").forEach { part ->
                    val kp = normalizeTitleKey(part)
                    if (kp.length >= 2) add(kp)
                }
            }
            if (candKeys.isEmpty()) return null
            return existingGames.firstOrNull { g ->
                val g1 = normalizeTitleKey(g.title)
                if (g1 in candKeys) return@firstOrNull true
                g.originalTitle.split(" / ", "/").any { part ->
                    val gp = normalizeTitleKey(part)
                    gp.isNotEmpty() && gp in candKeys
                }
            }?.id
        }

        /**
         * Non-destructively merges selected imported items into the local game library.
         * Never wipes existing character routes, local playSessions, or Windows launcher bindings.
         */
        fun mergeImportedGames(
            existing: List<GameEntry>,
            selectedItems: List<ImportedAccountItem>,
            updateExisting: Boolean,
            nowMs: Long = System.currentTimeMillis()
        ): AccountImportMergeResult {
            if (selectedItems.isEmpty()) {
                return AccountImportMergeResult(existing, 0, 0, 0)
            }
            val mutable = existing.toMutableList()
            var addedCount = 0
            var updatedCount = 0
            var skippedCount = 0
            val newlyAdded = mutableListOf<GameEntry>()

            for (item in selectedItems) {
                val matchedId = item.matchedExistingId ?: matchExistingGameId(item.entry, mutable)
                if (matchedId != null) {
                    if (!updateExisting) {
                        skippedCount++
                        continue
                    }
                    val idx = mutable.indexOfFirst { it.id == matchedId }
                    if (idx >= 0) {
                        val cur = mutable[idx]
                        val inc = item.entry
                        val merged = cur.copy(
                            originalTitle = cur.originalTitle.ifBlank { inc.originalTitle },
                            coverUrl = cur.coverUrl.ifBlank { inc.coverUrl },
                            screenshots = cur.screenshots.ifEmpty { inc.screenshots },
                            isAdult = cur.isAdult ?: inc.isAdult,
                            brand = cur.brand.ifBlank { inc.brand },
                            writers = cur.writers.ifEmpty { inc.writers },
                            artists = cur.artists.ifEmpty { inc.artists },
                            releaseDate = cur.releaseDate.ifBlank { inc.releaseDate },
                            summary = cur.summary.ifBlank { inc.summary },
                            tags = (cur.tags + inc.tags).distinct().take(10),
                            rating = if (cur.rating <= 0f && inc.rating > 0f) inc.rating else cur.rating,
                            review = cur.review.ifBlank { inc.review },
                            startDate = cur.startDate.ifBlank { inc.startDate },
                            finishDate = cur.finishDate.ifBlank { inc.finishDate },
                            sourceUrl = cur.sourceUrl.ifBlank { inc.sourceUrl },
                            updatedAt = nowMs
                        )
                        if (merged != cur) {
                            mutable[idx] = merged
                            updatedCount++
                        } else {
                            skippedCount++
                        }
                    } else {
                        skippedCount++
                    }
                } else {
                    newlyAdded.add(item.entry.copy(updatedAt = nowMs - newlyAdded.size))
                    addedCount++
                }
            }

            return AccountImportMergeResult(
                mergedGames = newlyAdded + mutable,
                addedCount = addedCount,
                updatedCount = updatedCount,
                skippedCount = skippedCount
            )
        }
    }

    suspend fun fetchAccountLibrary(
        platform: ExternalAccountPlatform,
        accountInput: String,
        accessToken: String = "",
        existingGames: List<GameEntry> = emptyList(),
        onProgress: (String) -> Unit = {}
    ): Result<AccountImportFetchResult> = withContext(Dispatchers.IO) {
        runCatching {
            val identifier = extractAccountIdentifier(accountInput, platform)
            require(identifier.isNotBlank()) { "请输入有效的 ${platform.label} 账号名或 ID" }
            when (platform) {
                ExternalAccountPlatform.BANGUMI -> fetchBangumiCollections(
                    username = identifier,
                    token = accessToken.trim(),
                    existingGames = existingGames,
                    onProgress = onProgress
                )
                ExternalAccountPlatform.VNDB -> fetchVndbUserList(
                    userInput = identifier,
                    token = accessToken.trim(),
                    existingGames = existingGames,
                    onProgress = onProgress
                )
            }
        }
    }

    /**
     * Concurrently enriches selected Bangumi items with full subject metadata (brand, writers, artists,
     * nsfw flag, and full summary) via GET /v0/subjects/{id}.
     */
    suspend fun enrichBangumiItems(
        items: List<ImportedAccountItem>,
        accessToken: String = "",
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): List<ImportedAccountItem> = withContext(Dispatchers.IO) {
        val bangumiItems = items.filter { it.platform == ExternalAccountPlatform.BANGUMI }
        if (bangumiItems.isEmpty()) return@withContext items

        val base = bangumiApiBase.trimEnd('/')
        val token = accessToken.trim()
        val semaphore = Semaphore(4)
        val completed = AtomicInteger(0)
        val total = bangumiItems.size
        onProgress(0, total)

        val enrichedById = coroutineScope {
            bangumiItems.map { item ->
                async {
                    val updated = semaphore.withPermit {
                        fetchBangumiSubjectExtra(base, item, token)
                    }
                    onProgress(completed.incrementAndGet(), total)
                    item.externalId to updated
                }
            }.awaitAll().toMap()
        }

        items.map { item -> enrichedById[item.externalId] ?: item }
    }

    private fun fetchBangumiCollections(
        username: String,
        token: String,
        existingGames: List<GameEntry>,
        onProgress: (String) -> Unit
    ): AccountImportFetchResult {
        val base = bangumiApiBase.trimEnd('/')
        val encodedUser = URLEncoder.encode(username, "UTF-8").replace("+", "%20")
        val limit = 50
        var offset = 0
        var total = Int.MAX_VALUE
        val results = mutableListOf<ImportedAccountItem>()
        val seenIds = mutableSetOf<String>()

        var pagesFetched = 0
        var keepFetching = true
        while (keepFetching && offset < total && pagesFetched < MAX_SAFETY_PAGES) {
            val totalSuffix = if (total != Int.MAX_VALUE && total > 0) " / $total" else ""
            onProgress("正在读取 Bangumi 游戏收藏（已获取 ${results.size}$totalSuffix 条）...")
            val url = "$base/v0/users/$encodedUser/collections?subject_type=4&limit=$limit&offset=$offset"
            val reqBuilder = Request.Builder()
                .url(url)
                .header("User-Agent", userAgent)
                .header("Accept", "application/json")
            if (token.isNotEmpty()) {
                reqBuilder.header("Authorization", "Bearer $token")
            }

            pagesFetched++
            client.newCall(reqBuilder.build()).execute().use { resp ->
                when (resp.code) {
                    200 -> {
                        val root = json.parseToJsonElement(resp.body?.string().orEmpty()).asObjectOrNull()
                            ?: throw IllegalStateException("Bangumi 返回格式异常")
                        total = root["total"].asIntOrNull() ?: 0
                        val data = root["data"].asArrayOrNull() ?: JsonArray(emptyList())
                        if (data.isEmpty()) {
                            total = offset
                            keepFetching = false
                        } else {
                            var addedInPage = 0
                            for (el in data) {
                                val col = el.asObjectOrNull() ?: continue
                                val subjectId = col["subject_id"].asIntOrNull()?.toString()
                                    ?: col["subject"].asObjectOrNull()?.get("id").asIntOrNull()?.toString()
                                    ?: continue
                                if (!seenIds.add(subjectId)) continue
                                addedInPage++

                                val subject = col["subject"].asObjectOrNull()
                                val rawName = subject?.get("name").asStringOrEmpty()
                                val rawNameCn = subject?.get("name_cn").asStringOrEmpty()
                                val title = rawNameCn.ifBlank { rawName }.ifBlank { "Bangumi #$subjectId" }
                                val originalTitle = if (rawNameCn.isNotBlank() && rawName != rawNameCn) rawName else ""

                                val images = subject?.get("images").asObjectOrNull()
                                val coverUrl = normalizeUrl(
                                    images?.get("large").asStringOrEmpty()
                                        .ifBlank { images?.get("common").asStringOrEmpty() }
                                        .ifBlank { images?.get("medium").asStringOrEmpty() },
                                    "https://bgm.tv"
                                )
                                val releaseDate = subject?.get("date").asStringOrEmpty()
                                val shortSummary = subject?.get("short_summary").asStringOrEmpty().trim()
                                val status = when (col["type"].asIntOrNull()) {
                                    1 -> GameStatus.WISHLIST
                                    2 -> GameStatus.CLEARED
                                    3 -> GameStatus.PLAYING
                                    4, 5 -> GameStatus.ON_HOLD
                                    else -> GameStatus.PLAYING
                                }
                                val rating = (col["rate"].asIntOrNull() ?: 0).coerceIn(0, 10).toFloat()
                                val comment = col["comment"].asStringOrEmpty().trim()
                                val updatedDate = extractIsoDate(col["updated_at"].asStringOrEmpty())

                                val userTags = col["tags"].asArrayOrNull()
                                    ?.mapNotNull { it.asStringOrEmpty().trim().takeIf { t -> t.isNotBlank() && t.length <= 12 } }
                                    .orEmpty()
                                val subjectTags = subject?.get("tags").asArrayOrNull()
                                    ?.mapNotNull { it.asObjectOrNull()?.get("name").asStringOrEmpty().trim().takeIf { t -> t.isNotBlank() && t.length <= 12 } }
                                    .orEmpty()
                                val combinedTags = (userTags + subjectTags)
                                    .filterNot { it in genericNoiseTags }
                                    .distinct()
                                    .take(8)
                                    .ifEmpty { (userTags + subjectTags).distinct().take(6) }

                                val entry = GameEntry(
                                    title = title,
                                    originalTitle = originalTitle,
                                    coverUrl = coverUrl,
                                    releaseDate = releaseDate,
                                    summary = shortSummary,
                                    tags = combinedTags,
                                    status = status,
                                    rating = rating,
                                    review = comment,
                                    startDate = if (status == GameStatus.PLAYING) updatedDate else "",
                                    finishDate = if (status == GameStatus.CLEARED) updatedDate else "",
                                    sourceName = "Bangumi 批量导入",
                                    sourceUrl = "https://bgm.tv/subject/$subjectId"
                                )
                                val matchedId = matchExistingGameId(entry, existingGames)
                                results.add(
                                    ImportedAccountItem(
                                        externalId = subjectId,
                                        platform = ExternalAccountPlatform.BANGUMI,
                                        entry = entry,
                                        matchedExistingId = matchedId
                                    )
                                )
                            }
                            offset += data.size
                            if (data.size < limit || addedInPage == 0) keepFetching = false
                        }
                    }
                    404 -> throw IllegalStateException("未找到 Bangumi 用户「$username」，请确认用户名或 UID 是否正确")
                    401 -> throw IllegalStateException("Bangumi Access Token 无效或已过期 (HTTP 401)")
                    429 -> throw IllegalStateException("Bangumi 请求过于频繁 (HTTP 429)，请稍后再试")
                    else -> throw IllegalStateException("Bangumi 接口返回 HTTP ${resp.code}")
                }
            }
        }

        val resolvedTotal = if (total == Int.MAX_VALUE) results.size else total
        val truncated = keepFetching && offset < resolvedTotal && pagesFetched >= MAX_SAFETY_PAGES
        return AccountImportFetchResult(
            platform = ExternalAccountPlatform.BANGUMI,
            accountLabel = username,
            items = results,
            totalRemoteCount = maxOf(resolvedTotal, results.size),
            isTruncated = truncated
        )
    }

    private fun fetchBangumiSubjectExtra(
        base: String,
        item: ImportedAccountItem,
        token: String
    ): ImportedAccountItem {
        return try {
            val reqBuilder = Request.Builder()
                .url("$base/v0/subjects/${item.externalId}")
                .header("User-Agent", userAgent)
                .header("Accept", "application/json")
            if (token.isNotEmpty()) {
                reqBuilder.header("Authorization", "Bearer $token")
            }
            client.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return item
                val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).asObjectOrNull() ?: return item
                var brand = item.entry.brand
                val writers = mutableListOf<String>()
                val artists = mutableListOf<String>()
                obj["infobox"].asArrayOrNull()?.forEach { el ->
                    val kv = el.asObjectOrNull() ?: return@forEach
                    val key = kv["key"].asStringOrEmpty()
                    val valueEl = kv["value"]
                    val extracted = when (valueEl) {
                        is JsonArray -> valueEl.mapNotNull { it.asObjectOrNull()?.get("v").asStringOrEmpty().takeIf { v -> v.isNotBlank() } }
                        else -> listOfNotNull(valueEl.asStringOrEmpty().takeIf { it.isNotBlank() })
                    }
                    if (extracted.isEmpty()) return@forEach
                    when (key) {
                        "开发", "开发商", "发行", "制作", "品牌" -> if (brand.isBlank()) brand = extracted.first()
                        "剧本", "脚本", "系列构成", "主剧本", "故事" -> extracted.forEach { writers.addAll(GameDomainLogic.parseCreatorList(it)) }
                        "原画", "人物设定", "角色设计", "人设", "美工", "插画", "画师", "SD原画" -> extracted.forEach { artists.addAll(GameDomainLogic.parseCreatorList(it)) }
                    }
                }
                val summary = obj["summary"].asStringOrEmpty().trim().ifBlank { item.entry.summary }
                val nsfw = (obj["nsfw"] as? JsonPrimitive)?.booleanOrNull ?: item.entry.isAdult
                item.copy(
                    entry = item.entry.copy(
                        brand = brand,
                        writers = writers.distinctBy { it.lowercase() }.take(8).ifEmpty { item.entry.writers },
                        artists = artists.distinctBy { it.lowercase() }.take(8).ifEmpty { item.entry.artists },
                        summary = summary,
                        isAdult = nsfw
                    )
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            item
        }
    }

    private fun fetchVndbUserList(
        userInput: String,
        token: String,
        existingGames: List<GameEntry>,
        onProgress: (String) -> Unit
    ): AccountImportFetchResult {
        val base = vndbApiBase.trimEnd('/')
        val resolvedUid = if (vndbUidRegex.matches(userInput)) {
            userInput.lowercase()
        } else {
            onProgress("正在查询 VNDB 用户「$userInput」...")
            resolveVndbUserId(base, userInput)
        }

        val results = mutableListOf<ImportedAccountItem>()
        val seenIds = mutableSetOf<String>()
        var page = 1
        var truncated = false

        while (page <= MAX_SAFETY_PAGES) {
            onProgress("正在拉取 VNDB 游戏列表（第 $page 页，已获取 ${results.size} 条）...")
            val payload = buildJsonObject {
                put("user", resolvedUid)
                put(
                    "fields",
                    "id,vote,added,lastmod,started,finished,notes,labels.id,labels.label," +
                        "vn.title,vn.alttitle,vn.titles.lang,vn.titles.title,vn.titles.official,vn.titles.main," +
                        "vn.released,vn.description,vn.image.url,vn.developers.name," +
                        "vn.staff.role,vn.staff.name,vn.staff.original," +
                        "vn.tags.name,vn.tags.rating,vn.tags.spoiler,vn.tags.category," +
                        "vn.screenshots.url,vn.screenshots.thumbnail,vn.screenshots.sexual"
                )
                put("sort", "lastmod")
                put("reverse", true)
                put("results", 100)
                put("page", page)
            }.toString()

            val reqBuilder = Request.Builder()
                .url("$base/kana/ulist")
                .header("User-Agent", userAgent)
                .header("Accept", "application/json")
                .post(payload.toRequestBody(jsonMediaType))
            if (token.isNotEmpty()) {
                reqBuilder.header("Authorization", "Token $token")
            }

            var hasMore = false
            var addedInPage = 0
            client.newCall(reqBuilder.build()).execute().use { resp ->
                when (resp.code) {
                    200 -> {
                        val root = json.parseToJsonElement(resp.body?.string().orEmpty()).asObjectOrNull()
                            ?: throw IllegalStateException("VNDB 返回格式异常")
                        hasMore = (root["more"] as? JsonPrimitive)?.booleanOrNull == true
                        val arr = root["results"].asArrayOrNull() ?: JsonArray(emptyList())
                        for (el in arr) {
                            val row = el.asObjectOrNull() ?: continue
                            val vnId = row["id"].asStringOrEmpty()
                            if (vnId.isBlank() || !seenIds.add(vnId)) continue
                            addedInPage++

                            val vn = row["vn"].asObjectOrNull() ?: continue
                            val (title, originalTitle) = extractVndbTitles(vn)
                            if (title.isBlank()) continue

                            val coverUrl = normalizeUrl(vn["image"].asObjectOrNull()?.get("url").asStringOrEmpty(), "https://vndb.org")
                            val releaseDate = vn["released"].asStringOrEmpty()
                            val brand = vn["developers"].asArrayOrNull()?.firstOrNull().asObjectOrNull()?.get("name").asStringOrEmpty()
                            val (writers, artists) = extractVndbStaff(vn)
                            val tags = extractVndbTags(vn)
                            val screenshots = extractVndbScreenshots(vn)
                            val isAdult = detectVndbAdult(vn)
                            val summary = stripBbCode(vn["description"].asStringOrEmpty())

                            val labelIds = row["labels"].asArrayOrNull()
                                ?.mapNotNull { it.asObjectOrNull()?.get("id").asIntOrNull() }
                                ?.toSet()
                                .orEmpty()
                            val status = when {
                                2 in labelIds -> GameStatus.CLEARED
                                1 in labelIds -> GameStatus.PLAYING
                                5 in labelIds -> GameStatus.WISHLIST
                                3 in labelIds || 4 in labelIds -> GameStatus.ON_HOLD
                                else -> GameStatus.PLAYING
                            }

                            val voteRaw = row["vote"].asIntOrNull() ?: 0
                            val rating = if (voteRaw > 0) ((voteRaw / 10f) * 10f).roundToInt() / 10f else 0f
                            val notes = row["notes"].asStringOrEmpty().trim()
                            val started = extractIsoDate(row["started"].asStringOrEmpty())
                            val finished = extractIsoDate(row["finished"].asStringOrEmpty())
                            val lastmodDate = row["lastmod"].asLongOrNull()?.let { epochSecToIsoDate(it) }.orEmpty()

                            val entry = GameEntry(
                                title = title,
                                originalTitle = originalTitle,
                                coverUrl = coverUrl,
                                screenshots = screenshots,
                                isAdult = isAdult,
                                brand = brand,
                                writers = writers,
                                artists = artists,
                                releaseDate = releaseDate,
                                summary = summary,
                                tags = tags,
                                status = status,
                                rating = rating.coerceIn(0f, 10f),
                                review = notes,
                                startDate = started.ifBlank { if (status == GameStatus.PLAYING) lastmodDate else "" },
                                finishDate = finished.ifBlank { if (status == GameStatus.CLEARED) lastmodDate else "" },
                                sourceName = "VNDB 批量导入",
                                sourceUrl = "https://vndb.org/$vnId"
                            )
                            val matchedId = matchExistingGameId(entry, existingGames)
                            results.add(
                                ImportedAccountItem(
                                    externalId = vnId,
                                    platform = ExternalAccountPlatform.VNDB,
                                    entry = entry,
                                    matchedExistingId = matchedId
                                )
                            )
                        }
                    }
                    401 -> throw IllegalStateException("VNDB API Token 无效 (HTTP 401)")
                    404 -> throw IllegalStateException("未找到 VNDB 用户「$userInput」或该用户的列表未公开")
                    429 -> throw IllegalStateException("VNDB 请求过于频繁 (HTTP 429)，请稍后再试")
                    else -> throw IllegalStateException("VNDB 接口返回 HTTP ${resp.code}")
                }
            }
            if (!hasMore || addedInPage == 0) break
            if (page == MAX_SAFETY_PAGES) {
                truncated = true
                break
            }
            page++
        }

        return AccountImportFetchResult(
            platform = ExternalAccountPlatform.VNDB,
            accountLabel = if (userInput.equals(resolvedUid, true)) resolvedUid else "$userInput ($resolvedUid)",
            items = results,
            totalRemoteCount = results.size,
            isTruncated = truncated
        )
    }

    private fun resolveVndbUserId(base: String, username: String): String {
        val encoded = URLEncoder.encode(username, "UTF-8")
        val req = Request.Builder()
            .url("$base/kana/user?q=$encoded")
            .header("User-Agent", userAgent)
            .header("Accept", "application/json")
            .get()
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("查询 VNDB 用户失败 (HTTP ${resp.code})")
            }
            val root = json.parseToJsonElement(resp.body?.string().orEmpty()).asObjectOrNull()
                ?: throw IllegalStateException("VNDB 用户查询返回异常")
            val matchObj = root[username].asObjectOrNull()
                ?: root.values.firstOrNull { it is JsonObject }?.asObjectOrNull()
            val uid = matchObj?.get("id").asStringOrEmpty()
            if (uid.isBlank()) {
                throw IllegalStateException("未找到 VNDB 用户「$username」，可尝试直接输入 u 开头的用户 ID（如 u12345）")
            }
            return uid
        }
    }

    private fun extractVndbTitles(vn: JsonObject): Pair<String, String> {
        val rootTitle = vn["title"].asStringOrEmpty()
        val rootAlt = vn["alttitle"].asStringOrEmpty()
        var zhHansOfficial = ""
        var zhHansAny = ""
        var zhHantOfficial = ""
        var zhHantAny = ""
        var jaMain = ""
        var jaAny = ""
        var enOfficial = ""
        var enAny = ""
        vn["titles"].asArrayOrNull()?.forEach { el ->
            val t = el.asObjectOrNull() ?: return@forEach
            val lang = t["lang"].asStringOrEmpty()
            val text = t["title"].asStringOrEmpty()
            if (text.isBlank()) return@forEach
            val official = (t["official"] as? JsonPrimitive)?.booleanOrNull == true
            val isMain = (t["main"] as? JsonPrimitive)?.booleanOrNull == true
            when (lang) {
                "zh-Hans" -> {
                    if (official && zhHansOfficial.isBlank()) zhHansOfficial = text
                    if (zhHansAny.isBlank()) zhHansAny = text
                }
                "zh-Hant" -> {
                    if (official && zhHantOfficial.isBlank()) zhHantOfficial = text
                    if (zhHantAny.isBlank()) zhHantAny = text
                }
                "ja" -> {
                    if (isMain && jaMain.isBlank()) jaMain = text
                    if (jaAny.isBlank()) jaAny = text
                }
                "en" -> {
                    if (official && enOfficial.isBlank()) enOfficial = text
                    if (enAny.isBlank()) enAny = text
                }
            }
        }
        return LocalizationHelper.resolveGameTitles(
            zhHans = zhHansOfficial.ifBlank { zhHansAny },
            zhHant = zhHantOfficial.ifBlank { zhHantAny },
            ja = jaMain.ifBlank { jaAny }.ifBlank { rootAlt },
            en = enOfficial.ifBlank { enAny }.ifBlank { rootTitle }
        )
    }

    private fun extractVndbStaff(vn: JsonObject): Pair<List<String>, List<String>> {
        val writers = mutableListOf<String>()
        val artists = mutableListOf<String>()
        vn["staff"].asArrayOrNull()?.forEach { el ->
            val s = el.asObjectOrNull() ?: return@forEach
            val role = s["role"].asStringOrEmpty().lowercase()
            val name = s["original"].asStringOrEmpty().ifBlank { s["name"].asStringOrEmpty() }.trim()
            if (name.isBlank()) return@forEach
            when (role) {
                "scenario" -> writers.add(name)
                "art", "chardesign" -> artists.add(name)
            }
        }
        return writers.distinctBy { it.lowercase() }.take(8) to artists.distinctBy { it.lowercase() }.take(8)
    }

    private fun extractVndbTags(vn: JsonObject): List<String> {
        val scored = mutableListOf<Pair<String, Double>>()
        vn["tags"].asArrayOrNull()?.forEach { el ->
            val t = el.asObjectOrNull() ?: return@forEach
            if ((t["spoiler"].asIntOrNull() ?: 0) > 0) return@forEach
            val cat = t["category"].asStringOrEmpty()
            if (cat == "ero") return@forEach
            val name = t["name"].asStringOrEmpty()
            val rating = (t["rating"] as? JsonPrimitive)?.doubleOrNull ?: 0.0
            if (name.isNotBlank()) {
                scored.add(name to (rating + if (cat == "cont") 0.25 else 0.0))
            }
        }
        return LocalizationHelper.mapVndbTagsToChinese(scored, maxTags = 8)
    }

    private fun extractVndbScreenshots(vn: JsonObject): List<String> {
        val safe = mutableListOf<String>()
        val mild = mutableListOf<String>()
        vn["screenshots"].asArrayOrNull()?.forEach { el ->
            val s = el.asObjectOrNull() ?: return@forEach
            val sexual = s["sexual"].asIntOrNull() ?: 0
            if (sexual >= 2) return@forEach
            val url = normalizeUrl(
                s["url"].asStringOrEmpty().ifBlank { s["thumbnail"].asStringOrEmpty() },
                "https://vndb.org"
            )
            if (url.isBlank()) return@forEach
            if (sexual == 0) safe.add(url) else mild.add(url)
        }
        return (if (safe.size >= 3) safe else safe + mild).distinct().take(6)
    }

    private fun detectVndbAdult(vn: JsonObject): Boolean? {
        val tagsArr = vn["tags"].asArrayOrNull()
        val shotsArr = vn["screenshots"].asArrayOrNull()
        val hasEro = tagsArr?.any { it.asObjectOrNull()?.get("category").asStringOrEmpty() == "ero" } == true
        val hasExplicit = shotsArr?.any { (it.asObjectOrNull()?.get("sexual").asIntOrNull() ?: 0) >= 2 } == true
        val hasNoSex = tagsArr?.any { it.asObjectOrNull()?.get("name").asStringOrEmpty().equals("No Sexual Content", true) } == true
        return when {
            hasEro || hasExplicit -> true
            hasNoSex || !tagsArr.isNullOrEmpty() -> false
            else -> null
        }
    }

    private fun stripBbCode(raw: String): String {
        if (raw.isBlank()) return ""
        return raw
            .replace(vndbSpoilerRegex, "")
            .replace(vndbBbCodeTagRegex, "")
            .replace(horizontalSpacesRegex, " ")
            .trim()
    }

    private fun extractIsoDate(raw: String): String {
        val m = Regex("(\\d{4}-\\d{2}-\\d{2})").find(raw)
        return m?.groupValues?.get(1).orEmpty()
    }

    private fun epochSecToIsoDate(epochSec: Long): String {
        if (epochSec <= 0L) return ""
        return runCatching {
            SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(epochSec * 1000L))
        }.getOrDefault("")
    }

    private fun normalizeUrl(raw: String, baseOrigin: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        return when {
            trimmed.startsWith("//") -> "https:$trimmed"
            trimmed.startsWith("http://") || trimmed.startsWith("https://") -> trimmed
            trimmed.startsWith("/") -> "$baseOrigin$trimmed"
            else -> trimmed
        }
    }

    private fun JsonElement?.asObjectOrNull(): JsonObject? = this as? JsonObject
    private fun JsonElement?.asArrayOrNull(): JsonArray? = this as? JsonArray
    private fun JsonElement?.asStringOrEmpty(): String {
        val p = this as? JsonPrimitive ?: return ""
        if (p is JsonNull) return ""
        return p.contentOrNull.orEmpty()
    }
    private fun JsonElement?.asIntOrNull(): Int? = (this as? JsonPrimitive)?.intOrNull
    private fun JsonElement?.asLongOrNull(): Long? = (this as? JsonPrimitive)?.longOrNull
}
