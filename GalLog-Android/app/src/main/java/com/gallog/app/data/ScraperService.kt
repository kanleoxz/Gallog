package com.gallog.app.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class SearchResponse(
    val candidates: List<SearchCandidate>,
    val statusNote: String = ""
)

class ScraperService(
    private val client: OkHttpClient = defaultClient(),
    private val bangumiApiBase: String = "https://api.bgm.tv",
    private val vndbApiBase: String = "https://api.vndb.org"
) {

    companion object {
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    private val json = Json { ignoreUnknownKeys = true }
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val browserUserAgent =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

    private val apiUserAgent = "GalLogAndroid/1.1 (https://github.com/kanleoxz/Gallog)"

    private val genericNoiseTags = setOf("PC", "GALGAME", "Galgame", "汉化", "游戏", "生肉", "官中")

    suspend fun searchGames(
        query: String,
        mode: DataSourceMode,
        settings: AppSettings
    ): SearchResponse = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext SearchResponse(emptyList(), "请输入游戏名称")

        when (mode) {
            DataSourceMode.TWODFAN_ONLY -> {
                val res = search2DFan(trimmed, settings)
                if (res.candidates.isNotEmpty()) res
                else SearchResponse(
                    emptyList(),
                    res.statusNote.ifBlank { "2DFan 未找到相关条目，可在设置中切换镜像域名或填写 Cookie。" }
                )
            }

            DataSourceMode.BANGUMI -> searchBangumi(trimmed)

            DataSourceMode.VNDB -> searchVndb(trimmed)

            DataSourceMode.AUTO_2DFAN_FIRST -> {
                val twoDFanRes = search2DFan(trimmed, settings)
                if (twoDFanRes.candidates.isNotEmpty()) {
                    SearchResponse(
                        candidates = twoDFanRes.candidates,
                        statusNote = "已从 2DFan 获取 ${twoDFanRes.candidates.size} 条结果"
                    )
                } else {
                    val vndbRes = searchVndb(trimmed)
                    if (vndbRes.candidates.isNotEmpty()) {
                        SearchResponse(
                            candidates = vndbRes.candidates,
                            statusNote = "2DFan 暂不可直连(${twoDFanRes.statusNote})，已自动通过 VNDB 获取 ${vndbRes.candidates.size} 条结果"
                        )
                    } else {
                        val bgmRes = searchBangumi(trimmed)
                        SearchResponse(
                            candidates = bgmRes.candidates,
                            statusNote = if (bgmRes.candidates.isNotEmpty())
                                "已通过 Bangumi 备选源获取 ${bgmRes.candidates.size} 条结果"
                            else
                                "未找到匹配条目，可尝试更换关键词或手动录入"
                        )
                    }
                }
            }
        }
    }

    suspend fun fetchFullGameDetails(
        candidate: SearchCandidate,
        settings: AppSettings
    ): GameEntry = withContext(Dispatchers.IO) {
        when (candidate.source) {
            "2DFan" -> {
                val base = fetch2DFanDetail(candidate, settings)
                if (base.characters.isEmpty() || base.coverUrl.isBlank() || base.characters.any { it.avatarUrl.isBlank() }) {
                    enrichEntryInternal(base)
                } else {
                    base
                }
            }

            "Bangumi" -> {
                val base = fetchBangumiDetail(candidate)
                if (base.coverUrl.isBlank() || base.characters.isEmpty()) {
                    tryEnrichFromVndb(base)
                } else {
                    base
                }
            }

            "VNDB" -> fetchVndbDetail(candidate)

            else -> GameEntry(
                title = candidate.title,
                originalTitle = candidate.originalTitle,
                coverUrl = candidate.coverUrl,
                sourceName = candidate.source,
                sourceUrl = candidate.detailUrl
            )
        }
    }

    /**
     * Public artwork/character enrichment entry point for existing or manually-added games.
     * Prefers VNDB (directly accessible without VPN and includes standing art), then falls back to Bangumi.
     */
    suspend fun enrichGameArtwork(entry: GameEntry): GameEntry = withContext(Dispatchers.IO) {
        enrichEntryInternal(entry)
    }

    private fun enrichEntryInternal(entry: GameEntry): GameEntry {
        val afterVndb = tryEnrichFromVndb(entry)
        val stillMissingArtwork = afterVndb.coverUrl.isBlank() ||
            afterVndb.characters.isEmpty() ||
            afterVndb.characters.all { it.avatarUrl.isBlank() }
        return if (stillMissingArtwork) {
            tryEnrichFromBangumi(afterVndb)
        } else {
            afterVndb
        }
    }

    // ==================== 2DFan Scraper ====================

    private fun isCloudflareChallenge(html: String): Boolean {
        return html.contains("cf-browser-verification") ||
            html.contains("Just a moment...") ||
            html.contains("_cf_chl_opt")
    }

    private fun search2DFan(query: String, settings: AppSettings): SearchResponse {
        val domain = normalizeDomain(settings.twoDFanDomain)
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "$domain/subjects/search?keyword=$encoded"

        return try {
            val reqBuilder = Request.Builder()
                .url(url)
                .header("User-Agent", browserUserAgent)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "zh-CN,zh;q=0.9,ja;q=0.8")
                .header("Referer", "$domain/")

            val sanitizedCookie = sanitizeCookie(settings.twoDFanCookie)
            if (sanitizedCookie.isNotEmpty()) {
                reqBuilder.header("Cookie", sanitizedCookie)
            }

            client.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return SearchResponse(emptyList(), "HTTP ${resp.code}")
                }
                val html = resp.body?.string().orEmpty()
                if (isCloudflareChallenge(html)) {
                    return SearchResponse(emptyList(), "触发站点防护验证")
                }

                val doc = Jsoup.parse(html, domain)
                val results = mutableListOf<SearchCandidate>()
                val seenIds = mutableSetOf<String>()

                val cards = doc.select("div.subject-card, li.media, div.media, div.subject-item, div.span10 li")
                for (card in cards) {
                    val link = card.selectFirst("a[href*=/subjects/]") ?: continue
                    val href = link.absUrl("href")
                    val idMatch = Regex("/subjects/(\\d+)").find(href) ?: continue
                    val subjectId = idMatch.groupValues[1]

                    val titleText = (card.selectFirst("h3.subject-card-title a")?.text()?.takeIf { it.isNotBlank() }
                        ?: card.selectFirst("h4.media-heading a")?.text()?.takeIf { it.isNotBlank() }
                        ?: card.selectFirst("h4 a")?.text()?.takeIf { it.isNotBlank() }
                        ?: card.selectFirst(".subject-title")?.text()?.takeIf { it.isNotBlank() }
                        ?: card.select("a[href*=/subjects/$subjectId]")
                            .firstOrNull { it.text().isNotBlank() }?.text())
                        ?.trim().orEmpty()
                    if (titleText.isBlank() || !seenIds.add(subjectId)) continue

                    val imgEl = card.selectFirst(".subject-card-cover img") ?: card.selectFirst("img")
                    val cover = imgEl?.let { extractImageUrl(it, domain) }.orEmpty()

                    val modernMeta = card.select(".subject-card-meta-item")
                        .take(2)
                        .map { it.text().replace(Regex("\\s+"), " ").trim() }
                        .filter { it.isNotBlank() }
                        .joinToString(" · ")
                    val subtitle = modernMeta.ifBlank {
                        card.select("p.tags, span.muted, p.muted, .subject-meta").text().trim()
                    }.take(80)

                    results.add(
                        SearchCandidate(
                            externalId = subjectId,
                            title = titleText,
                            coverUrl = cover,
                            subtitle = subtitle.ifBlank { "2DFan 条目 #$subjectId" },
                            source = "2DFan",
                            detailUrl = "$domain/subjects/$subjectId"
                        )
                    )
                    if (results.size >= 15) break
                }

                if (results.isEmpty()) {
                    for (link in doc.select("a[href*=/subjects/]")) {
                        val href = link.absUrl("href")
                        val idMatch = Regex("/subjects/(\\d+)$").find(href) ?: continue
                        val subjectId = idMatch.groupValues[1]
                        val text = link.text().trim()
                        if (text.length < 2 || !seenIds.add(subjectId)) continue
                        results.add(
                            SearchCandidate(
                                externalId = subjectId,
                                title = text,
                                subtitle = "2DFan 条目 #$subjectId",
                                source = "2DFan",
                                detailUrl = "$domain/subjects/$subjectId"
                            )
                        )
                        if (results.size >= 15) break
                    }
                }

                SearchResponse(results, if (results.isEmpty()) "无匹配条目" else "")
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            SearchResponse(emptyList(), e.message?.take(40) ?: "连接超时")
        }
    }

    private fun fetch2DFanDetail(candidate: SearchCandidate, settings: AppSettings): GameEntry {
        val domain = normalizeDomain(settings.twoDFanDomain)
        val detailUrl = candidate.detailUrl.ifBlank { "$domain/subjects/${candidate.externalId}" }
        var title = candidate.title
        var originalTitle = candidate.originalTitle
        var coverUrl = normalizeImageUrl(candidate.coverUrl, domain)
        var brand = ""
        var releaseDate = ""
        var summary = ""
        val tags = mutableListOf<String>()
        val characters = mutableListOf<CharacterRoute>()

        try {
            val sanitizedCookie = sanitizeCookie(settings.twoDFanCookie)
            val reqBuilder = Request.Builder()
                .url(detailUrl)
                .header("User-Agent", browserUserAgent)
                .header("Referer", "$domain/")
            if (sanitizedCookie.isNotEmpty()) {
                reqBuilder.header("Cookie", sanitizedCookie)
            }

            client.newCall(reqBuilder.build()).execute().use { resp ->
                if (resp.isSuccessful) {
                    val html = resp.body?.string().orEmpty()
                    if (!isCloudflareChallenge(html)) {
                        val doc = Jsoup.parse(html, domain)

                        val parsedTitle = (doc.selectFirst("h1.subject-title")?.text()?.takeIf { it.isNotBlank() }
                            ?: doc.selectFirst(".subject-header h1, .subject-header h3")?.text()?.takeIf { it.isNotBlank() }
                            ?: doc.selectFirst(".navbar-inner h3")?.text()?.takeIf { it.isNotBlank() }
                            ?: doc.selectFirst("div.span10 h3, .media-body h3, main h3, body > h3")?.text()?.takeIf { it.isNotBlank() })
                            ?.trim()
                        if (!parsedTitle.isNullOrBlank()) {
                            title = parsedTitle
                        }

                        val ogImg = doc.selectFirst("meta[property=og:image]")?.let {
                            normalizeImageUrl(it.attr("content"), domain)
                        }.orEmpty()
                        val coverImg = doc.selectFirst("img.subject-cover-img, .subject-cover img, img.img-polaroid, #subject-cover img")
                            ?.let { extractImageUrl(it, domain) }
                            .orEmpty()
                        if (coverImg.isNotBlank()) coverUrl = coverImg
                        else if (ogImg.isNotBlank()) coverUrl = ogImg

                        // Modern 2DFan dl.subject-meta-list
                        for (row in doc.select("dl.subject-meta-list .meta-row")) {
                            val key = row.selectFirst("dt")?.text()?.trim().orEmpty()
                            val value = row.selectFirst("dd")?.text()?.trim().orEmpty()
                            if (value.isBlank()) continue
                            when {
                                key.contains("品牌") || key.contains("会社") || key.contains("制作") -> {
                                    if (brand.isBlank()) brand = value
                                }
                                key.contains("发售") || key.contains("发行") -> {
                                    if (releaseDate.isBlank()) {
                                        releaseDate = Regex("\\d{4}[-/.]\\d{1,2}[-/.]\\d{1,2}")
                                            .find(value)?.value?.replace("/", "-")?.replace(".", "-") ?: value
                                    }
                                }
                                key.contains("原名") || key.contains("又名") -> {
                                    if (originalTitle.isBlank()) originalTitle = value
                                }
                            }
                        }

                        // Legacy 2DFan metadata lines
                        val metaTextLines = doc.select("p.tags, .control-group, .subject-info p, .subject-info li")
                            .map { it.text().trim() }
                        for (line in metaTextLines) {
                            when {
                                line.contains("品牌") || line.contains("会社") || line.contains("制作") -> {
                                    if (brand.isBlank()) {
                                        brand = line.substringAfter("：", line.substringAfter(":", "")).trim()
                                            .split(" ", "/", "、").firstOrNull().orEmpty()
                                    }
                                }
                                line.contains("发售") || line.contains("发行") -> {
                                    if (releaseDate.isBlank()) {
                                        val dateRegex = Regex("\\d{4}[-/.]\\d{1,2}[-/.]\\d{1,2}")
                                        releaseDate = dateRegex.find(line)?.value?.replace("/", "-")?.replace(".", "-") ?: ""
                                    }
                                }
                                line.contains("原名") || line.contains("又名") -> {
                                    if (originalTitle.isBlank()) {
                                        originalTitle = line.substringAfter("：", line.substringAfter(":", "")).trim()
                                    }
                                }
                            }
                        }

                        doc.select(".subject-tags a, span.label, p.tags a[href*=/tags/]").forEach { el ->
                            val t = el.text().trim()
                            if (t.length in 1..12 && !tags.contains(t)) tags.add(t)
                        }

                        summary = doc.selectFirst(".subject-intro, #subject-intro, .intro-content, meta[name=description]")
                            ?.let { if (it.tagName() == "meta") it.attr("content") else it.text() }
                            ?.trim().orEmpty()

                        characters.addAll(parse2DFanCharacters(doc, domain))
                    }
                }
            }

            if (characters.isEmpty()) {
                val charUrl = "$domain/subjects/${candidate.externalId}/characters"
                val charReq = Request.Builder()
                    .url(charUrl)
                    .header("User-Agent", browserUserAgent)
                    .header("Referer", detailUrl)
                if (sanitizedCookie.isNotEmpty()) {
                    charReq.header("Cookie", sanitizedCookie)
                }
                client.newCall(charReq.build()).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val charHtml = resp.body?.string().orEmpty()
                        if (!isCloudflareChallenge(charHtml)) {
                            val charDoc = Jsoup.parse(charHtml, domain)
                            characters.addAll(parse2DFanCharacters(charDoc, domain))
                        }
                    }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            // Gracefully return whatever partial data was parsed
        }

        return GameEntry(
            title = title,
            originalTitle = originalTitle,
            coverUrl = coverUrl,
            brand = brand,
            releaseDate = releaseDate,
            summary = summary,
            tags = tags.take(8),
            sourceName = "2DFan",
            sourceUrl = detailUrl,
            characters = characters
        )
    }

    private fun parse2DFanCharacters(doc: org.jsoup.nodes.Document, domain: String): List<CharacterRoute> {
        val list = mutableListOf<CharacterRoute>()
        val seen = mutableSetOf<String>()
        val blocks = doc.select(".character-item, .characters li.media, #characters .media, .character-card")
        for (block in blocks) {
            val name = block.selectFirst("h4, h5, .character-name, strong")?.text()?.trim().orEmpty()
            if (name.isBlank() || !seen.add(name)) continue
            val avatar = block.selectFirst("img")?.let { extractImageUrl(it, domain) }.orEmpty()
            val textAll = block.text()
            val cvMatch = Regex("(?:CV|声优)[：:\\s]*([^\\s,，/]+)").find(textAll)
            val cv = cvMatch?.groupValues?.getOrNull(1).orEmpty()
            val desc = block.selectFirst("p, .character-intro")?.text()?.trim().orEmpty()
            list.add(
                CharacterRoute(
                    name = name,
                    avatarUrl = avatar,
                    cv = cv,
                    description = desc.take(260)
                )
            )
            if (list.size >= 16) break
        }
        return list
    }

    // ==================== Bangumi API v0 ====================

    private fun searchBangumi(query: String): SearchResponse {
        val base = bangumiApiBase.trimEnd('/')
        return try {
            val payload = buildJsonObject {
                put("keyword", query)
                put("sort", "match")
                put("filter", buildJsonObject {
                    put("type", buildJsonArray { add(JsonPrimitive(4)) })
                })
            }.toString()

            val request = Request.Builder()
                .url("$base/v0/search/subjects?limit=15")
                .header("User-Agent", apiUserAgent)
                .header("Accept", "application/json")
                .post(payload.toRequestBody(jsonMediaType))
                .build()

            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return SearchResponse(emptyList(), "Bangumi HTTP ${resp.code}")
                }
                val bodyStr = resp.body?.string().orEmpty()
                val root = json.parseToJsonElement(bodyStr).asObjectOrNull()
                    ?: return SearchResponse(emptyList(), "Bangumi 响应格式异常")
                val dataArr = root["data"].asArrayOrNull() ?: JsonArray(emptyList())
                val list = dataArr.mapNotNull { el ->
                    val obj = el.asObjectOrNull() ?: return@mapNotNull null
                    val id = obj["id"].asIntOrNull() ?: return@mapNotNull null
                    val name = obj["name"].asStringOrEmpty()
                    val nameCn = obj["name_cn"].asStringOrEmpty()
                    val displayTitle = nameCn.ifBlank { name }
                    if (displayTitle.isBlank()) return@mapNotNull null
                    val imagesObj = obj["images"].asObjectOrNull()
                    val rawCover = imagesObj?.get("large").asStringOrEmpty()
                        .ifBlank { imagesObj?.get("common").asStringOrEmpty() }
                        .ifBlank { obj["image"].asStringOrEmpty() }
                    val cover = normalizeImageUrl(rawCover, "https://bgm.tv")
                    val date = obj["date"].asStringOrEmpty()
                    val score = obj["rating"].asObjectOrNull()?.get("score").asStringOrEmpty()
                    val sub = listOfNotNull(
                        date.takeIf { it.isNotBlank() },
                        score.takeIf { it.isNotBlank() }?.let { "BGM ★$it" }
                    ).joinToString(" · ")

                    SearchCandidate(
                        externalId = id.toString(),
                        title = displayTitle,
                        originalTitle = if (nameCn.isNotBlank() && name != nameCn) name else "",
                        coverUrl = cover,
                        subtitle = sub.ifBlank { "Bangumi 游戏条目" },
                        source = "Bangumi",
                        detailUrl = "https://bgm.tv/subject/$id"
                    )
                }
                SearchResponse(list, if (list.isEmpty()) "未找到相关游戏" else "已从 Bangumi 获取 ${list.size} 条结果")
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            SearchResponse(emptyList(), e.message?.take(40) ?: "Bangumi 查询失败")
        }
    }

    private fun fetchBangumiDetail(candidate: SearchCandidate): GameEntry {
        val base = bangumiApiBase.trimEnd('/')
        val id = candidate.externalId
        var title = candidate.title
        var originalTitle = candidate.originalTitle
        var coverUrl = normalizeImageUrl(candidate.coverUrl, "https://bgm.tv")
        var brand = ""
        var releaseDate = ""
        var summary = ""
        val rawTags = mutableListOf<String>()
        val characters = mutableListOf<CharacterRoute>()

        try {
            val detailReq = Request.Builder()
                .url("$base/v0/subjects/$id")
                .header("User-Agent", apiUserAgent)
                .header("Accept", "application/json")
                .build()

            client.newCall(detailReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).asObjectOrNull()
                    if (obj != null) {
                        val name = obj["name"].asStringOrEmpty()
                        val nameCn = obj["name_cn"].asStringOrEmpty()
                        if (nameCn.isNotBlank()) {
                            title = nameCn
                            originalTitle = if (name != nameCn) name else originalTitle
                        } else if (name.isNotBlank()) {
                            title = name
                        }
                        val imagesObj = obj["images"].asObjectOrNull()
                        val img = normalizeImageUrl(
                            imagesObj?.get("large").asStringOrEmpty()
                                .ifBlank { imagesObj?.get("common").asStringOrEmpty() }
                                .ifBlank { obj["image"].asStringOrEmpty() },
                            "https://bgm.tv"
                        )
                        if (img.isNotBlank()) coverUrl = img

                        releaseDate = obj["date"].asStringOrEmpty()
                        summary = obj["summary"].asStringOrEmpty()

                        val infobox = obj["infobox"].asArrayOrNull() ?: JsonArray(emptyList())
                        for (item in infobox) {
                            val kv = item.asObjectOrNull() ?: continue
                            val key = kv["key"].asStringOrEmpty()
                            if (key in listOf("开发", "开发商", "发行", "制作", "品牌")) {
                                val valueEl = kv["value"]
                                val extracted = when (valueEl) {
                                    is JsonArray -> valueEl.firstOrNull().asObjectOrNull()?.get("v").asStringOrEmpty()
                                    else -> valueEl.asStringOrEmpty()
                                }
                                if (extracted.isNotBlank() && brand.isBlank()) {
                                    brand = extracted
                                }
                            }
                        }

                        obj["tags"].asArrayOrNull()?.forEach { tagEl ->
                            val tName = tagEl.asObjectOrNull()?.get("name").asStringOrEmpty()
                            if (tName.isNotBlank() && tName.length <= 12 && !rawTags.contains(tName)) {
                                rawTags.add(tName)
                            }
                        }
                    }
                }
            }

            val charReq = Request.Builder()
                .url("$base/v0/subjects/$id/characters")
                .header("User-Agent", apiUserAgent)
                .header("Accept", "application/json")
                .build()

            client.newCall(charReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    val arr = json.parseToJsonElement(resp.body?.string().orEmpty()).asArrayOrNull()
                    if (arr != null) {
                        val parsedChars = mutableListOf<CharacterRoute>()
                        for (item in arr) {
                            val obj = item.asObjectOrNull() ?: continue
                            val name = obj["name"].asStringOrEmpty()
                            if (name.isBlank()) continue
                            val relation = obj["relation"].asStringOrEmpty().ifBlank { "主要角色" }
                            val imagesObj = obj["images"].asObjectOrNull()
                            val avatar = normalizeImageUrl(
                                imagesObj?.get("medium").asStringOrEmpty()
                                    .ifBlank { imagesObj?.get("large").asStringOrEmpty() }
                                    .ifBlank { imagesObj?.get("grid").asStringOrEmpty() },
                                "https://bgm.tv"
                            )
                            val actors = obj["actors"].asArrayOrNull()
                            val cv = actors?.firstOrNull().asObjectOrNull()?.get("name").asStringOrEmpty()
                            parsedChars.add(
                                CharacterRoute(
                                    name = name,
                                    avatarUrl = avatar,
                                    cv = cv,
                                    role = relation
                                )
                            )
                        }
                        characters.addAll(
                            parsedChars
                                .sortedBy { if (it.role.contains("主角")) 0 else 1 }
                                .take(18)
                        )
                    }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            // Return best-effort data
        }

        val filteredTags = rawTags.filterNot { it in genericNoiseTags }
        val finalTags = (if (filteredTags.size >= 3) filteredTags else rawTags).take(8)

        return GameEntry(
            title = title,
            originalTitle = originalTitle,
            coverUrl = coverUrl,
            brand = brand,
            releaseDate = releaseDate,
            summary = summary,
            tags = finalTags,
            sourceName = "Bangumi",
            sourceUrl = "https://bgm.tv/subject/$id",
            characters = characters
        )
    }

    private fun tryEnrichFromBangumi(entry: GameEntry): GameEntry {
        val search = searchBangumi(entry.originalTitle.ifBlank { entry.title })
        val top = search.candidates.firstOrNull()
            ?: if (entry.originalTitle.isNotBlank() && entry.originalTitle != entry.title) {
                searchBangumi(entry.title).candidates.firstOrNull()
            } else {
                null
            }
            ?: return entry
        val bgm = fetchBangumiDetail(top)
        return mergeEnrichedEntry(entry, bgm, "Bangumi")
    }

    private fun tryEnrichFromVndb(entry: GameEntry): GameEntry {
        val firstQuery = entry.originalTitle.ifBlank { entry.title }
        val search = searchVndb(firstQuery)
        val top = search.candidates.firstOrNull()
            ?: if (entry.originalTitle.isNotBlank() && entry.originalTitle != entry.title) {
                searchVndb(entry.title).candidates.firstOrNull()
            } else {
                null
            }
            ?: return entry
        val vndb = fetchVndbDetail(top)
        return mergeEnrichedEntry(entry, vndb, "VNDB")
    }

    private fun mergeEnrichedEntry(base: GameEntry, enriched: GameEntry, enrichSource: String): GameEntry {
        val mergedCharacters = if (base.characters.isEmpty()) {
            enriched.characters
        } else {
            base.characters.map { existing ->
                if (existing.avatarUrl.isNotBlank()) {
                    existing
                } else {
                    val match = findMatchingCharacter(existing, enriched.characters)
                    if (match != null && match.avatarUrl.isNotBlank()) {
                        existing.copy(
                            avatarUrl = match.avatarUrl,
                            originalName = existing.originalName.ifBlank { match.originalName },
                            description = existing.description.ifBlank { match.description }
                        )
                    } else {
                        existing
                    }
                }
            }
        }

        val addedCharsOrArt = (base.characters.isEmpty() && enriched.characters.isNotEmpty()) ||
            (base.coverUrl.isBlank() && enriched.coverUrl.isNotBlank()) ||
            (mergedCharacters != base.characters)
        val newSource = if (addedCharsOrArt && !base.sourceName.contains(enrichSource)) {
            if (base.sourceName == "2DFan") "2DFan + $enrichSource" else base.sourceName
        } else {
            base.sourceName
        }

        return base.copy(
            coverUrl = base.coverUrl.ifBlank { enriched.coverUrl },
            originalTitle = base.originalTitle.ifBlank { enriched.originalTitle },
            brand = base.brand.ifBlank { enriched.brand },
            releaseDate = base.releaseDate.ifBlank { enriched.releaseDate },
            summary = base.summary.ifBlank { enriched.summary },
            tags = if (base.tags.isEmpty()) enriched.tags else base.tags,
            characters = mergedCharacters,
            sourceName = newSource
        )
    }

    private fun findMatchingCharacter(target: CharacterRoute, candidates: List<CharacterRoute>): CharacterRoute? {
        fun norm(s: String): String = s.lowercase().replace(Regex("[\\s·・*＊\\-_/]+"), "")
        val targetKeys = listOf(target.name, target.originalName).map(::norm).filter { it.isNotBlank() }
        if (targetKeys.isEmpty()) return null
        return candidates.firstOrNull { cand ->
            val candKeys = listOf(cand.name, cand.originalName).map(::norm).filter { it.isNotBlank() }
            targetKeys.any { tk -> candKeys.any { ck -> tk == ck || tk.contains(ck) || ck.contains(tk) } }
        }
    }

    // ==================== VNDB Kana API v2 ====================

    private fun stripVndbBbCodeAndSpoilers(raw: String): String {
        if (raw.isBlank()) return ""
        return raw
            .replace(Regex("\\[spoiler][\\s\\S]*?\\[/spoiler]", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\[/?[^\\]]+]"), "")
            .replace(Regex("[ \\t]+"), " ")
            .trim()
    }

    private fun searchVndb(query: String): SearchResponse {
        val base = vndbApiBase.trimEnd('/')
        return try {
            val payload = buildJsonObject {
                put("filters", buildJsonArray {
                    add(JsonPrimitive("search"))
                    add(JsonPrimitive("="))
                    add(JsonPrimitive(query))
                })
                put("fields", "id,title,alttitle,released,image.url,developers.name")
                put("results", 12)
            }.toString()

            val request = Request.Builder()
                .url("$base/kana/vn")
                .header("User-Agent", apiUserAgent)
                .post(payload.toRequestBody(jsonMediaType))
                .build()

            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return SearchResponse(emptyList(), "VNDB HTTP ${resp.code}")
                }
                val root = json.parseToJsonElement(resp.body?.string().orEmpty()).asObjectOrNull()
                    ?: return SearchResponse(emptyList(), "VNDB 响应格式异常")
                val arr = root["results"].asArrayOrNull() ?: JsonArray(emptyList())
                val list = arr.mapNotNull { el ->
                    val obj = el.asObjectOrNull() ?: return@mapNotNull null
                    val id = obj["id"].asStringOrEmpty()
                    if (id.isBlank()) return@mapNotNull null
                    val title = obj["title"].asStringOrEmpty()
                    val altTitle = obj["alttitle"].asStringOrEmpty()
                    val cover = normalizeImageUrl(obj["image"].asObjectOrNull()?.get("url").asStringOrEmpty(), "https://vndb.org")
                    val released = obj["released"].asStringOrEmpty()
                    val dev = obj["developers"].asArrayOrNull()?.firstOrNull().asObjectOrNull()?.get("name").asStringOrEmpty()
                    SearchCandidate(
                        externalId = id,
                        title = altTitle.ifBlank { title },
                        originalTitle = if (altTitle.isNotBlank() && altTitle != title) title else "",
                        coverUrl = cover,
                        subtitle = listOf(dev, released).filter { it.isNotBlank() }.joinToString(" · "),
                        source = "VNDB",
                        detailUrl = "https://vndb.org/$id"
                    )
                }
                SearchResponse(list, if (list.isEmpty()) "VNDB 未找到相关条目" else "已从 VNDB 获取 ${list.size} 条结果")
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            SearchResponse(emptyList(), e.message?.take(40) ?: "VNDB 查询失败")
        }
    }

    private fun fetchVndbDetail(candidate: SearchCandidate): GameEntry {
        val base = vndbApiBase.trimEnd('/')
        val vnId = candidate.externalId
        var title = candidate.title
        var originalTitle = candidate.originalTitle
        var coverUrl = normalizeImageUrl(candidate.coverUrl, "https://vndb.org")
        var brand = ""
        var releaseDate = ""
        var summary = ""
        val characters = mutableListOf<CharacterRoute>()

        try {
            val vnPayload = buildJsonObject {
                put("filters", buildJsonArray {
                    add(JsonPrimitive("id"))
                    add(JsonPrimitive("="))
                    add(JsonPrimitive(vnId))
                })
                put("fields", "id,title,alttitle,released,description,image.url,developers.name")
            }.toString()

            val vnReq = Request.Builder()
                .url("$base/kana/vn")
                .header("User-Agent", apiUserAgent)
                .post(vnPayload.toRequestBody(jsonMediaType))
                .build()

            client.newCall(vnReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    val arr = json.parseToJsonElement(resp.body?.string().orEmpty()).asObjectOrNull()?.get("results").asArrayOrNull()
                    val obj = arr?.firstOrNull().asObjectOrNull()
                    if (obj != null) {
                        val t = obj["title"].asStringOrEmpty()
                        val alt = obj["alttitle"].asStringOrEmpty()
                        if (alt.isNotBlank() || t.isNotBlank()) {
                            title = alt.ifBlank { t }
                            originalTitle = if (alt.isNotBlank() && alt != t) t else ""
                        }
                        val img = normalizeImageUrl(obj["image"].asObjectOrNull()?.get("url").asStringOrEmpty(), "https://vndb.org")
                        if (img.isNotBlank()) coverUrl = img
                        releaseDate = obj["released"].asStringOrEmpty()
                        brand = obj["developers"].asArrayOrNull()?.firstOrNull().asObjectOrNull()?.get("name").asStringOrEmpty()
                        summary = stripVndbBbCodeAndSpoilers(obj["description"].asStringOrEmpty())
                    }
                }
            }

            val charPayload = buildJsonObject {
                put("filters", buildJsonArray {
                    add(JsonPrimitive("vn"))
                    add(JsonPrimitive("="))
                    add(buildJsonArray {
                        add(JsonPrimitive("id"))
                        add(JsonPrimitive("="))
                        add(JsonPrimitive(vnId))
                    })
                })
                put("fields", "id,name,original,description,image.url,vns.id,vns.role")
                put("results", 16)
            }.toString()

            val charReq = Request.Builder()
                .url("$base/kana/character")
                .header("User-Agent", apiUserAgent)
                .post(charPayload.toRequestBody(jsonMediaType))
                .build()

            client.newCall(charReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    val arr = json.parseToJsonElement(resp.body?.string().orEmpty()).asObjectOrNull()?.get("results").asArrayOrNull()
                    val parsed = mutableListOf<Pair<Int, CharacterRoute>>()
                    arr?.forEach { item ->
                        val c = item.asObjectOrNull() ?: return@forEach
                        val orig = c["original"].asStringOrEmpty()
                        val eng = c["name"].asStringOrEmpty()
                        val cName = orig.ifBlank { eng }
                        if (cName.isNotBlank()) {
                            val roleCode = c["vns"].asArrayOrNull()
                                ?.mapNotNull { it.asObjectOrNull() }
                                ?.firstOrNull { it["id"].asStringOrEmpty() == vnId }
                                ?.get("role").asStringOrEmpty()
                            val (priority, roleLabel) = when (roleCode) {
                                "primary" -> 0 to "主要角色"
                                "main" -> 1 to "主人公"
                                "side" -> 2 to "配角"
                                "appears" -> 3 to "客串"
                                else -> 1 to "主要角色"
                            }
                            parsed.add(
                                priority to CharacterRoute(
                                    name = cName,
                                    originalName = if (orig.isNotBlank() && orig != eng) eng else "",
                                    avatarUrl = normalizeImageUrl(
                                        c["image"].asObjectOrNull()?.get("url").asStringOrEmpty(),
                                        "https://vndb.org"
                                    ),
                                    role = roleLabel,
                                    description = stripVndbBbCodeAndSpoilers(
                                        c["description"].asStringOrEmpty()
                                    ).take(240)
                                )
                            )
                        }
                    }
                    characters.addAll(parsed.sortedBy { it.first }.map { it.second })
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            // Return best-effort data
        }

        return GameEntry(
            title = title,
            originalTitle = originalTitle,
            coverUrl = coverUrl,
            brand = brand,
            releaseDate = releaseDate,
            summary = summary,
            sourceName = "VNDB",
            sourceUrl = "https://vndb.org/$vnId",
            characters = characters
        )
    }

    private fun extractImageUrl(img: Element, baseDomain: String): String {
        val rawAttr = img.attr("data-src").trim().ifBlank { img.attr("src").trim() }
        if (rawAttr.startsWith("//")) return "https:$rawAttr"
        val resolved = img.absUrl("data-src").ifBlank { img.absUrl("src") }.ifBlank { rawAttr }
        return normalizeImageUrl(resolved, baseDomain)
    }

    private fun normalizeImageUrl(raw: String, baseDomain: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        return when {
            trimmed.startsWith("http://") || trimmed.startsWith("https://") -> trimmed
            trimmed.startsWith("//") -> "https:$trimmed"
            trimmed.startsWith("/") -> "${baseDomain.trimEnd('/')}$trimmed"
            else -> trimmed
        }
    }

    private fun sanitizeCookie(raw: String): String {
        return raw.replace(Regex("[\\r\\n]+"), " ").trim()
    }

    private fun normalizeDomain(raw: String): String {
        val trimmed = raw.trim().replace(Regex("\\s+"), "").trimEnd('/')
        if (trimmed.isBlank()) return "https://2dfan.com"
        return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) trimmed else "https://$trimmed"
    }

    private fun JsonElement?.asObjectOrNull(): JsonObject? = this as? JsonObject

    private fun JsonElement?.asArrayOrNull(): JsonArray? = this as? JsonArray

    private fun JsonElement?.asStringOrEmpty(): String =
        (this as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull.orEmpty()

    private fun JsonElement?.asIntOrNull(): Int? =
        (this as? JsonPrimitive)?.takeIf { it !is JsonNull }?.intOrNull
}
