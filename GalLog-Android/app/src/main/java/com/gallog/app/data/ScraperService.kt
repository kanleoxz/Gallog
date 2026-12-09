package com.gallog.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.jsoup.Jsoup
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class SearchResponse(
    val candidates: List<SearchCandidate>,
    val statusNote: String = ""
)

class ScraperService {

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val json = Json { ignoreUnknownKeys = true }
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val browserUserAgent =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

    private val apiUserAgent = "GalLogAndroid/1.0 (https://github.com/gallog-app)"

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
                    val bgmRes = searchBangumi(trimmed)
                    if (bgmRes.candidates.isNotEmpty()) {
                        SearchResponse(
                            candidates = bgmRes.candidates,
                            statusNote = "2DFan 暂不可直连(${twoDFanRes.statusNote})，已自动通过 Bangumi 补全结果"
                        )
                    } else {
                        val vndbRes = searchVndb(trimmed)
                        SearchResponse(
                            candidates = vndbRes.candidates,
                            statusNote = if (vndbRes.candidates.isNotEmpty())
                                "已通过 VNDB 备选源获取结果"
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
                // If 2DFan page had no characters or missing cover, enrich seamlessly from Bangumi
                if (base.characters.isEmpty() || base.coverUrl.isBlank()) {
                    val enriched = tryEnrichFromBangumi(base)
                    enriched
                } else {
                    base
                }
            }

            "Bangumi" -> fetchBangumiDetail(candidate)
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

    // ==================== 2DFan Scraper ====================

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

            if (settings.twoDFanCookie.isNotBlank()) {
                reqBuilder.header("Cookie", settings.twoDFanCookie.trim())
            }

            client.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return SearchResponse(emptyList(), "HTTP ${resp.code}")
                }
                val html = resp.body?.string().orEmpty()
                if (html.contains("cf-browser-verification") || html.contains("Just a moment...")) {
                    return SearchResponse(emptyList(), "触发站点防护验证")
                }

                val doc = Jsoup.parse(html, domain)
                val results = mutableListOf<SearchCandidate>()
                val seenIds = mutableSetOf<String>()

                // Match 2DFan Rails media list cards or subject links
                val cards = doc.select("li.media, div.media, div.subject-item, div.span10 li")
                for (card in cards) {
                    val link = card.selectFirst("a[href*=/subjects/]") ?: continue
                    val href = link.absUrl("href")
                    val idMatch = Regex("/subjects/(\\d+)").find(href) ?: continue
                    val subjectId = idMatch.groupValues[1]
                    if (!seenIds.add(subjectId)) continue

                    val titleText = card.selectFirst("h4.media-heading a, h4 a, .subject-title, a[href*=/subjects/$subjectId]")
                        ?.text()?.trim().orEmpty()
                    if (titleText.isBlank()) continue

                    val imgEl = card.selectFirst("img")
                    val cover = imgEl?.let {
                        it.absUrl("data-src").ifBlank { it.absUrl("src") }
                    }.orEmpty()

                    val subtitle = card.select("p.tags, span.muted, p.muted, .subject-meta")
                        .text().trim().take(80)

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

                // Fallback generic anchor scan if layout differs on a mirror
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
        } catch (e: Exception) {
            SearchResponse(emptyList(), e.message?.take(40) ?: "连接超时")
        }
    }

    private fun fetch2DFanDetail(candidate: SearchCandidate, settings: AppSettings): GameEntry {
        val domain = normalizeDomain(settings.twoDFanDomain)
        val detailUrl = candidate.detailUrl.ifBlank { "$domain/subjects/${candidate.externalId}" }
        var title = candidate.title
        var originalTitle = candidate.originalTitle
        var coverUrl = candidate.coverUrl
        var brand = ""
        var releaseDate = ""
        var summary = ""
        val tags = mutableListOf<String>()
        val characters = mutableListOf<CharacterRoute>()

        try {
            val reqBuilder = Request.Builder()
                .url(detailUrl)
                .header("User-Agent", browserUserAgent)
                .header("Referer", "$domain/")
            if (settings.twoDFanCookie.isNotBlank()) {
                reqBuilder.header("Cookie", settings.twoDFanCookie.trim())
            }

            client.newCall(reqBuilder.build()).execute().use { resp ->
                if (resp.isSuccessful) {
                    val html = resp.body?.string().orEmpty()
                    val doc = Jsoup.parse(html, domain)

                    doc.selectFirst("h3, h1.subject-title, .navbar-inner h3")?.text()?.trim()?.let {
                        if (it.isNotBlank()) title = it
                    }

                    val ogImg = doc.selectFirst("meta[property=og:image]")?.attr("content").orEmpty()
                    val coverImg = doc.selectFirst("img.img-polaroid, .subject-cover img, #subject-cover img")
                        ?.let { it.absUrl("data-src").ifBlank { it.absUrl("src") } }
                        .orEmpty()
                    if (coverImg.isNotBlank()) coverUrl = coverImg
                    else if (ogImg.isNotBlank()) coverUrl = ogImg

                    // Parse metadata rows (品牌 / 发售日期 / 原名 / 又名)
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

                    // Parse tags
                    doc.select("a[href*=/tags/], span.label, .subject-tags a").forEach { el ->
                        val t = el.text().trim()
                        if (t.length in 1..12 && !tags.contains(t)) tags.add(t)
                    }

                    // Parse summary
                    summary = doc.selectFirst(".subject-intro, #subject-intro, meta[name=description]")
                        ?.let { if (it.tagName() == "meta") it.attr("content") else it.text() }
                        ?.trim().orEmpty()

                    // Parse characters embedded on detail page if present
                    characters.addAll(parse2DFanCharacters(doc))
                }
            }

            // Also attempt /subjects/{id}/characters page if none found inline
            if (characters.isEmpty()) {
                val charUrl = "$domain/subjects/${candidate.externalId}/characters"
                val charReq = Request.Builder()
                    .url(charUrl)
                    .header("User-Agent", browserUserAgent)
                    .header("Referer", detailUrl)
                if (settings.twoDFanCookie.isNotBlank()) {
                    charReq.header("Cookie", settings.twoDFanCookie.trim())
                }
                client.newCall(charReq.build()).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val charDoc = Jsoup.parse(resp.body?.string().orEmpty(), domain)
                        characters.addAll(parse2DFanCharacters(charDoc))
                    }
                }
            }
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

    private fun parse2DFanCharacters(doc: org.jsoup.nodes.Document): List<CharacterRoute> {
        val list = mutableListOf<CharacterRoute>()
        val seen = mutableSetOf<String>()
        val blocks = doc.select(".character-item, .characters li.media, #characters .media, .character-card")
        for (block in blocks) {
            val name = block.selectFirst("h4, h5, .character-name, strong")?.text()?.trim().orEmpty()
            if (name.isBlank() || !seen.add(name)) continue
            val avatar = block.selectFirst("img")?.let {
                it.absUrl("data-src").ifBlank { it.absUrl("src") }
            }.orEmpty()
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
        return try {
            val payload = buildJsonObject {
                put("keyword", query)
                put("sort", "match")
                put("filter", buildJsonObject {
                    put("type", buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive(4)) })
                })
            }.toString()

            val request = Request.Builder()
                .url("https://api.bgm.tv/v0/search/subjects?limit=15")
                .header("User-Agent", apiUserAgent)
                .header("Accept", "application/json")
                .post(payload.toRequestBody(jsonMediaType))
                .build()

            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return SearchResponse(emptyList(), "Bangumi HTTP ${resp.code}")
                }
                val root = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                val dataArr = root["data"]?.jsonArray ?: JsonArray(emptyList())
                val list = dataArr.mapNotNull { el ->
                    val obj = el.jsonObject
                    val id = obj["id"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
                    val name = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val nameCn = obj["name_cn"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val displayTitle = nameCn.ifBlank { name }
                    val cover = obj["images"]?.jsonObject?.get("large")?.jsonPrimitive?.contentOrNull
                        ?: obj["images"]?.jsonObject?.get("common")?.jsonPrimitive?.contentOrNull
                        ?: ""
                    val date = obj["date"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val score = obj["rating"]?.jsonObject?.get("score")?.jsonPrimitive?.contentOrNull.orEmpty()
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
        } catch (e: Exception) {
            SearchResponse(emptyList(), e.message?.take(40) ?: "Bangumi 查询失败")
        }
    }

    private fun fetchBangumiDetail(candidate: SearchCandidate): GameEntry {
        val id = candidate.externalId
        var title = candidate.title
        var originalTitle = candidate.originalTitle
        var coverUrl = candidate.coverUrl
        var brand = ""
        var releaseDate = ""
        var summary = ""
        val tags = mutableListOf<String>()
        val characters = mutableListOf<CharacterRoute>()

        try {
            val detailReq = Request.Builder()
                .url("https://api.bgm.tv/v0/subjects/$id")
                .header("User-Agent", apiUserAgent)
                .header("Accept", "application/json")
                .build()

            client.newCall(detailReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                    val name = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val nameCn = obj["name_cn"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    if (nameCn.isNotBlank()) {
                        title = nameCn
                        originalTitle = name
                    } else if (name.isNotBlank()) {
                        title = name
                    }
                    val img = obj["images"]?.jsonObject?.get("large")?.jsonPrimitive?.contentOrNull
                        ?: obj["images"]?.jsonObject?.get("common")?.jsonPrimitive?.contentOrNull
                    if (!img.isNullOrBlank()) coverUrl = img

                    releaseDate = obj["date"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    summary = obj["summary"]?.jsonPrimitive?.contentOrNull.orEmpty()

                    // Parse brand/developer from infobox
                    val infobox = obj["infobox"]?.jsonArray ?: JsonArray(emptyList())
                    for (item in infobox) {
                        val kv = item.jsonObject
                        val key = kv["key"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        if (key in listOf("开发", "开发商", "发行", "制作", "品牌")) {
                            val valueEl = kv["value"]
                            val extracted = when (valueEl) {
                                is JsonArray -> valueEl.firstOrNull()?.jsonObject?.get("v")?.jsonPrimitive?.contentOrNull
                                else -> valueEl?.jsonPrimitive?.contentOrNull
                            }.orEmpty()
                            if (extracted.isNotBlank() && brand.isBlank()) {
                                brand = extracted
                            }
                        }
                    }

                    // Tags
                    obj["tags"]?.jsonArray?.take(8)?.forEach { tagEl ->
                        val tName = tagEl.jsonObject["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        if (tName.isNotBlank() && tName.length <= 12) tags.add(tName)
                    }
                }
            }

            // Fetch Characters
            val charReq = Request.Builder()
                .url("https://api.bgm.tv/v0/subjects/$id/characters")
                .header("User-Agent", apiUserAgent)
                .header("Accept", "application/json")
                .build()

            client.newCall(charReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    val arr = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonArray
                    for (item in arr.take(18)) {
                        val obj = item.jsonObject
                        val name = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        if (name.isBlank()) continue
                        val relation = obj["relation"]?.jsonPrimitive?.contentOrNull.orEmpty().ifBlank { "主要角色" }
                        val avatar = obj["images"]?.jsonObject?.get("medium")?.jsonPrimitive?.contentOrNull
                            ?: obj["images"]?.jsonObject?.get("grid")?.jsonPrimitive?.contentOrNull
                            ?: ""
                        val actors = obj["actors"]?.jsonArray
                        val cv = actors?.firstOrNull()?.jsonObject?.get("name")?.jsonPrimitive?.contentOrNull.orEmpty()
                        characters.add(
                            CharacterRoute(
                                name = name,
                                avatarUrl = avatar,
                                cv = cv,
                                role = relation
                            )
                        )
                    }
                }
            }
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
            tags = tags,
            sourceName = "Bangumi",
            sourceUrl = "https://bgm.tv/subject/$id",
            characters = characters
        )
    }

    private fun tryEnrichFromBangumi(entry: GameEntry): GameEntry {
        val search = searchBangumi(entry.originalTitle.ifBlank { entry.title })
        val top = search.candidates.firstOrNull() ?: return entry
        val bgm = fetchBangumiDetail(top)
        return entry.copy(
            coverUrl = entry.coverUrl.ifBlank { bgm.coverUrl },
            originalTitle = entry.originalTitle.ifBlank { bgm.originalTitle },
            brand = entry.brand.ifBlank { bgm.brand },
            releaseDate = entry.releaseDate.ifBlank { bgm.releaseDate },
            summary = entry.summary.ifBlank { bgm.summary },
            tags = if (entry.tags.isEmpty()) bgm.tags else entry.tags,
            characters = if (entry.characters.isEmpty()) bgm.characters else entry.characters,
            sourceName = if (entry.characters.isEmpty() && bgm.characters.isNotEmpty()) "2DFan + Bangumi" else entry.sourceName
        )
    }

    // ==================== VNDB Kana API v2 ====================

    private fun searchVndb(query: String): SearchResponse {
        return try {
            val payload = buildJsonObject {
                put("filters", buildJsonArray {
                    add(kotlinx.serialization.json.JsonPrimitive("search"))
                    add(kotlinx.serialization.json.JsonPrimitive("="))
                    add(kotlinx.serialization.json.JsonPrimitive(query))
                })
                put("fields", "id,title,alttitle,released,image.url,developers.name")
                put("results", 12)
            }.toString()

            val request = Request.Builder()
                .url("https://api.vndb.org/kana/vn")
                .header("User-Agent", apiUserAgent)
                .post(payload.toRequestBody(jsonMediaType))
                .build()

            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return SearchResponse(emptyList(), "VNDB HTTP ${resp.code}")
                }
                val root = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                val arr = root["results"]?.jsonArray ?: JsonArray(emptyList())
                val list = arr.mapNotNull { el ->
                    val obj = el.jsonObject
                    val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                    val title = obj["title"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val altTitle = obj["alttitle"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val cover = obj["image"]?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull.orEmpty()
                    val released = obj["released"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val dev = obj["developers"]?.jsonArray?.firstOrNull()?.jsonObject?.get("name")?.jsonPrimitive?.contentOrNull.orEmpty()
                    SearchCandidate(
                        externalId = id,
                        title = altTitle.ifBlank { title },
                        originalTitle = if (altTitle.isNotBlank()) title else "",
                        coverUrl = cover,
                        subtitle = listOf(dev, released).filter { it.isNotBlank() }.joinToString(" · "),
                        source = "VNDB",
                        detailUrl = "https://vndb.org/$id"
                    )
                }
                SearchResponse(list, if (list.isEmpty()) "VNDB 未找到相关条目" else "已从 VNDB 获取 ${list.size} 条结果")
            }
        } catch (e: Exception) {
            SearchResponse(emptyList(), e.message?.take(40) ?: "VNDB 查询失败")
        }
    }

    private fun fetchVndbDetail(candidate: SearchCandidate): GameEntry {
        val vnId = candidate.externalId
        var title = candidate.title
        var originalTitle = candidate.originalTitle
        var coverUrl = candidate.coverUrl
        var brand = ""
        var releaseDate = ""
        var summary = ""
        val characters = mutableListOf<CharacterRoute>()

        try {
            val vnPayload = buildJsonObject {
                put("filters", buildJsonArray {
                    add(kotlinx.serialization.json.JsonPrimitive("id"))
                    add(kotlinx.serialization.json.JsonPrimitive("="))
                    add(kotlinx.serialization.json.JsonPrimitive(vnId))
                })
                put("fields", "id,title,alttitle,released,description,image.url,developers.name")
            }.toString()

            val vnReq = Request.Builder()
                .url("https://api.vndb.org/kana/vn")
                .header("User-Agent", apiUserAgent)
                .post(vnPayload.toRequestBody(jsonMediaType))
                .build()

            client.newCall(vnReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    val arr = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject["results"]?.jsonArray
                    val obj: JsonObject? = arr?.firstOrNull()?.jsonObject
                    if (obj != null) {
                        val t = obj["title"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        val alt = obj["alttitle"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        title = alt.ifBlank { t }
                        originalTitle = if (alt.isNotBlank()) t else ""
                        coverUrl = obj["image"]?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull.orEmpty()
                        releaseDate = obj["released"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        brand = obj["developers"]?.jsonArray?.firstOrNull()?.jsonObject?.get("name")?.jsonPrimitive?.contentOrNull.orEmpty()
                        summary = obj["description"]?.jsonPrimitive?.contentOrNull.orEmpty()
                            .replace(Regex("\\[/?[^\\]]+]"), "")
                    }
                }
            }

            // Fetch VNDB characters
            val charPayload = buildJsonObject {
                put("filters", buildJsonArray {
                    add(kotlinx.serialization.json.JsonPrimitive("vn"))
                    add(kotlinx.serialization.json.JsonPrimitive("="))
                    add(buildJsonArray {
                        add(kotlinx.serialization.json.JsonPrimitive("id"))
                        add(kotlinx.serialization.json.JsonPrimitive("="))
                        add(kotlinx.serialization.json.JsonPrimitive(vnId))
                    })
                })
                put("fields", "id,name,original,description,image.url")
                put("results", 16)
            }.toString()

            val charReq = Request.Builder()
                .url("https://api.vndb.org/kana/character")
                .header("User-Agent", apiUserAgent)
                .post(charPayload.toRequestBody(jsonMediaType))
                .build()

            client.newCall(charReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    val arr = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject["results"]?.jsonArray
                    arr?.forEach { item ->
                        val c = item.jsonObject
                        val cName = c["original"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                            ?: c["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        if (cName.isNotBlank()) {
                            characters.add(
                                CharacterRoute(
                                    name = cName,
                                    originalName = c["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                                    avatarUrl = c["image"]?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull.orEmpty(),
                                    description = c["description"]?.jsonPrimitive?.contentOrNull.orEmpty()
                                        .replace(Regex("\\[/?[^\\]]+]"), "").take(240)
                                )
                            )
                        }
                    }
                }
            }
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

    private fun normalizeDomain(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isBlank()) return "https://2dfan.com"
        return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) trimmed else "https://$trimmed"
    }
}
