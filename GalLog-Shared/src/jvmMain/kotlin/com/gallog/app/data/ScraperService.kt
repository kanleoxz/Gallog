package com.gallog.app.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import okhttp3.FormBody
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
    private val vndbApiBase: String = "https://api.vndb.org",
    private val wikipediaApiBase: String = "https://zh.wikipedia.org",
    private val moegirlApiBases: List<String> = listOf("https://moegirl.uk", "https://moegirl.icu"),
    private val baikeApiBase: String = "https://baike.baidu.com",
    private val youdaoTranslateUrl: String = "https://m.youdao.com/translate",
    private val myMemoryApiBase: String = "https://api.mymemory.translated.net"
) {

    companion object {
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()

        internal fun isAndroidRuntime(): Boolean {
            val vm = System.getProperty("java.vm.name").orEmpty().lowercase()
            val vendor = System.getProperty("java.vendor").orEmpty().lowercase()
            return "dalvik" in vm || "art" in vm || "android" in vendor
        }

        // Strict Android ICU-compatible precompiled regexes (all literal ], {, } escaped)
        private val vndbSpoilerRegex = Regex("\\[spoiler\\][\\s\\S]*?\\[/spoiler\\]", RegexOption.IGNORE_CASE)
        private val vndbBbCodeTagRegex = Regex("\\[/?[^\\]]+\\]")
        private val horizontalSpacesRegex = Regex("[ \\t]+")
        private val moegirlInlineTemplateRegex = Regex("\\{\\{(?:Cate|cate|黑幕|lj|lang\\|ja|del)\\|([^\\}|]+)(?:\\|[^\\}]*)?\\}\\}")
        private val moegirlRubyTemplateRegex = Regex("\\{\\{ruby\\|([^\\}|]+)\\|[^\\}]*\\}\\}")
        private val moegirlColoredLinkRegex = Regex("\\{\\{coloredlink\\|[^|]+\\|[^|]+\\|([^\\}]+)\\}\\}", RegexOption.IGNORE_CASE)
        private val moegirlAnyTemplateRegex = Regex("\\{\\{[^\\}]*\\}\\}")
        private val moegirlPipeWikiLinkRegex = Regex("\\[\\[[^\\]|]+\\|([^\\]]+)\\]\\]")
        private val moegirlSimpleWikiLinkRegex = Regex("\\[\\[([^\\]]+)\\]\\]")
    }

    private val json = Json { ignoreUnknownKeys = true }
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val browserUserAgent = if (isAndroidRuntime()) {
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
    } else {
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
    }

    private val apiUserAgent = if (isAndroidRuntime()) {
        "GalLogAndroid/$GALLOG_VERSION (https://github.com/kanleoxz/Gallog)"
    } else {
        "GalLogWindows/$GALLOG_VERSION (https://github.com/kanleoxz/Gallog)"
    }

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
        val fetched = when (candidate.source) {
            "2DFan" -> {
                val base = fetch2DFanDetail(candidate, settings)
                enrichEntryInternal(base)
            }

            "Bangumi" -> {
                val base = fetchBangumiDetail(candidate)
                if (base.coverUrl.isBlank() ||
                    base.screenshots.isEmpty() ||
                    base.writers.isEmpty() ||
                    base.artists.isEmpty() ||
                    base.characters.size < 6 ||
                    base.characters.any { it.avatarUrl.isBlank() }
                ) {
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
                isAdult = candidate.isAdult,
                sourceName = candidate.source,
                sourceUrl = candidate.detailUrl
            )
        }
        val localized = localizeEntryDescriptionsToChinese(fetched)
        localized.copy(characters = GameDomainLogic.sortCharactersByCategory(localized.characters))
    }

    /**
     * Public artwork/character/metadata enrichment entry point for existing or manually-added games.
     * Prefers VNDB (directly accessible without VPN and includes standing art, screenshots, tags, and 18+ info),
     * then falls back to Bangumi, and localizes English summaries/bios to Chinese.
     */
    suspend fun enrichGameArtwork(entry: GameEntry): GameEntry = withContext(Dispatchers.IO) {
        val merged = enrichEntryInternal(entry)
        val localized = localizeEntryDescriptionsToChinese(merged)
        localized.copy(characters = GameDomainLogic.sortCharactersByCategory(localized.characters))
    }

    private fun enrichEntryInternal(entry: GameEntry): GameEntry {
        val afterVndb = tryEnrichFromVndb(entry)
        val vndbAddedCharacters = afterVndb.characters.size > entry.characters.size
        val stillMissingArtwork = afterVndb.coverUrl.isBlank() ||
            afterVndb.writers.isEmpty() ||
            afterVndb.artists.isEmpty() ||
            afterVndb.characters.isEmpty() ||
            afterVndb.characters.all { it.avatarUrl.isBlank() } ||
            (!vndbAddedCharacters && afterVndb.characters.size <= 4)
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
        val writers = mutableListOf<String>()
        val artists = mutableListOf<String>()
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
                                key.contains("剧本") || key.contains("脚本") || key.contains("シナリオ") -> {
                                    writers.addAll(GameDomainLogic.parseCreatorList(value))
                                }
                                key.contains("原画") || key.contains("画师") || key.contains("人设") || key.contains("角色设计") -> {
                                    artists.addAll(GameDomainLogic.parseCreatorList(value))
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
                                line.contains("剧本") || line.contains("脚本") -> {
                                    val v = line.substringAfter("：", line.substringAfter(":", "")).trim()
                                    writers.addAll(GameDomainLogic.parseCreatorList(v))
                                }
                                line.contains("原画") || line.contains("画师") -> {
                                    val v = line.substringAfter("：", line.substringAfter(":", "")).trim()
                                    artists.addAll(GameDomainLogic.parseCreatorList(v))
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
            writers = writers.distinctBy { it.lowercase() }.take(8),
            artists = artists.distinctBy { it.lowercase() }.take(8),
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
        val writers = mutableListOf<String>()
        val artists = mutableListOf<String>()
        var releaseDate = ""
        var summary = ""
        var isAdult: Boolean? = candidate.isAdult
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

                        val bgmNsfw = (obj["nsfw"] as? JsonPrimitive)?.booleanOrNull
                        if (bgmNsfw != null) isAdult = bgmNsfw

                        releaseDate = obj["date"].asStringOrEmpty()
                        summary = obj["summary"].asStringOrEmpty()

                        val infobox = obj["infobox"].asArrayOrNull() ?: JsonArray(emptyList())
                        for (item in infobox) {
                            val kv = item.asObjectOrNull() ?: continue
                            val key = kv["key"].asStringOrEmpty()
                            val valueEl = kv["value"]
                            val extractedValues = when (valueEl) {
                                is JsonArray -> valueEl.mapNotNull { el ->
                                    el.asObjectOrNull()?.get("v").asStringOrEmpty().takeIf { it.isNotBlank() }
                                }
                                else -> listOfNotNull(valueEl.asStringOrEmpty().takeIf { it.isNotBlank() })
                            }
                            if (extractedValues.isEmpty()) continue
                            when (key) {
                                "开发", "开发商", "发行", "制作", "品牌" -> {
                                    if (brand.isBlank()) brand = extractedValues.first()
                                }
                                "剧本", "脚本", "系列构成", "主剧本", "故事" -> {
                                    extractedValues.forEach { writers.addAll(GameDomainLogic.parseCreatorList(it)) }
                                }
                                "原画", "人物设定", "角色设计", "人设", "美工", "插画", "画师", "SD原画" -> {
                                    extractedValues.forEach { artists.addAll(GameDomainLogic.parseCreatorList(it)) }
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
                        val seenNames = mutableSetOf<String>()
                        for (item in arr) {
                            val obj = item.asObjectOrNull() ?: continue
                            val rawName = obj["name"].asStringOrEmpty()
                            if (rawName.isBlank()) continue
                            val (displayName, charSubtitle) = LocalizationHelper.resolveCharacterNames(jaName = rawName)
                            val normKey = normalizeCharKey(displayName)
                            if (normKey.isNotBlank() && !seenNames.add(normKey)) continue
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
                            val category = when {
                                relation.contains("主角") -> CharacterCategory.ROUTE
                                else -> CharacterCategory.NON_ROUTE
                            }
                            parsedChars.add(
                                CharacterRoute(
                                    name = displayName,
                                    originalName = charSubtitle,
                                    avatarUrl = avatar,
                                    cv = cv,
                                    role = relation,
                                    category = category
                                )
                            )
                        }
                        characters.addAll(
                            GameDomainLogic.sortCharactersByCategory(
                                parsedChars.sortedBy { if (it.avatarUrl.isNotBlank()) 0 else 1 }
                            )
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
        if (isAdult == null && rawTags.any { it.equals("R18", true) || it.contains("18+") || it.contains("拔作") }) {
            isAdult = true
        }

        return GameEntry(
            title = title,
            originalTitle = originalTitle,
            coverUrl = coverUrl,
            isAdult = isAdult,
            brand = brand,
            writers = writers.distinctBy { it.lowercase() }.take(8),
            artists = artists.distinctBy { it.lowercase() }.take(8),
            releaseDate = releaseDate,
            summary = summary,
            tags = finalTags,
            sourceName = "Bangumi",
            sourceUrl = "https://bgm.tv/subject/$id",
            characters = characters
        )
    }

    private fun primarySearchAlias(entry: GameEntry): String {
        val rawOrig = entry.originalTitle.substringBefore(" / ").trim()
        return rawOrig.ifBlank { entry.title }
    }

    private fun tryEnrichFromBangumi(entry: GameEntry): GameEntry {
        val firstQuery = primarySearchAlias(entry)
        val search = searchBangumi(firstQuery)
        val top = search.candidates.firstOrNull()
            ?: if (firstQuery != entry.title) {
                searchBangumi(entry.title).candidates.firstOrNull()
            } else {
                null
            }
            ?: return entry
        val bgm = fetchBangumiDetail(top)
        return mergeEnrichedEntry(entry, bgm, "Bangumi")
    }

    private fun tryEnrichFromVndb(entry: GameEntry): GameEntry {
        val firstQuery = primarySearchAlias(entry)
        val search = searchVndb(firstQuery)
        val top = search.candidates.firstOrNull()
            ?: if (firstQuery != entry.title) {
                searchVndb(entry.title).candidates.firstOrNull()
            } else {
                null
            }
            ?: return entry
        val vndb = fetchVndbDetail(top)
        return mergeEnrichedEntry(entry, vndb, "VNDB")
    }

    private fun looksLikePureChineseTitle(text: String): Boolean {
        val hasHan = text.any { it.code in 0x4E00..0x9FFF }
        val hasKana = text.any { it.code in 0x3040..0x30FF }
        return hasHan && !hasKana
    }

    private fun mergeEnrichedEntry(base: GameEntry, enriched: GameEntry, enrichSource: String): GameEntry {
        val shouldPromoteEnrichedTitle = !looksLikePureChineseTitle(base.title) &&
            looksLikePureChineseTitle(enriched.title)
        val finalTitle = if (shouldPromoteEnrichedTitle) enriched.title else base.title
        val extraSubtitle = buildList {
            if (shouldPromoteEnrichedTitle && base.title.isNotBlank()) add(base.title)
            if (enriched.originalTitle.isNotBlank()) add(enriched.originalTitle)
            if (!shouldPromoteEnrichedTitle && enriched.title.isNotBlank() && enriched.title != finalTitle) {
                add(enriched.title)
            }
        }.joinToString(" / ")
        val finalOriginalTitle = LocalizationHelper.combineSubtitles(
            existing = base.originalTitle,
            extra = extraSubtitle,
            mainTitle = finalTitle
        )

        val mergedCharacters = if (base.characters.isEmpty()) {
            enriched.characters
        } else {
            val matchedEnrichedIds = mutableSetOf<String>()
            val updatedExisting = base.characters.map { existing ->
                val match = findMatchingCharacter(existing, enriched.characters)
                if (match != null) {
                    matchedEnrichedIds.add(match.id)
                    val promoteCharName = !looksLikePureChineseTitle(existing.name) &&
                        looksLikePureChineseTitle(match.name)
                    val finalCharName = if (promoteCharName) match.name else existing.name
                    val charExtraSub = buildList {
                        if (promoteCharName && existing.name.isNotBlank()) add(existing.name)
                        if (match.originalName.isNotBlank()) add(match.originalName)
                        if (!promoteCharName && match.name.isNotBlank() && match.name != finalCharName) add(match.name)
                    }.joinToString(" / ")
                    val mergedCharSub = LocalizationHelper.combineSubtitles(
                        existing = existing.originalName,
                        extra = charExtraSub,
                        mainTitle = finalCharName
                    )
                    val mergedDesc = when {
                        existing.description.isBlank() -> match.description
                        !isMostlyChinese(existing.description) && isMostlyChinese(match.description) -> match.description
                        else -> existing.description
                    }
                    val mergedCategory = existing.category ?: match.category
                    existing.copy(
                        name = finalCharName,
                        avatarUrl = existing.avatarUrl.ifBlank { match.avatarUrl },
                        originalName = mergedCharSub,
                        cv = existing.cv.ifBlank { match.cv },
                        category = mergedCategory,
                        description = mergedDesc
                    )
                } else {
                    existing
                }
            }
            val missingFromBase = enriched.characters.filter { cand ->
                cand.id !in matchedEnrichedIds && findMatchingCharacter(cand, updatedExisting) == null
            }
            GameDomainLogic.sortCharactersByCategory(updatedExisting + missingFromBase)
        }

        val mergedTags = when {
            base.tags.isEmpty() -> enriched.tags
            base.tags.size < 3 && enriched.tags.isNotEmpty() -> (base.tags + enriched.tags).distinct().take(8)
            else -> base.tags
        }
        val mergedScreenshots = if (base.screenshots.isEmpty()) enriched.screenshots else base.screenshots
        val mergedIsAdult = base.isAdult ?: enriched.isAdult
        val mergedSummary = when {
            base.summary.isBlank() -> enriched.summary
            !isMostlyChinese(base.summary) && isMostlyChinese(enriched.summary) -> enriched.summary
            else -> base.summary
        }

        val mergedWriters = base.writers.ifEmpty { enriched.writers }
        val mergedArtists = base.artists.ifEmpty { enriched.artists }

        val addedCharsOrArt = (base.characters.isEmpty() && enriched.characters.isNotEmpty()) ||
            (mergedCharacters.size > base.characters.size) ||
            (base.coverUrl.isBlank() && enriched.coverUrl.isNotBlank()) ||
            (mergedScreenshots != base.screenshots) ||
            (mergedIsAdult != base.isAdult) ||
            (mergedSummary != base.summary) ||
            (mergedTags != base.tags) ||
            (mergedWriters != base.writers) ||
            (mergedArtists != base.artists) ||
            (finalTitle != base.title) ||
            (finalOriginalTitle != base.originalTitle) ||
            (mergedCharacters != base.characters)
        val newSource = if (addedCharsOrArt && !base.sourceName.contains(enrichSource)) {
            if (base.sourceName == "2DFan") "2DFan + $enrichSource" else base.sourceName
        } else {
            base.sourceName
        }

        return base.copy(
            title = finalTitle,
            coverUrl = base.coverUrl.ifBlank { enriched.coverUrl },
            screenshots = mergedScreenshots,
            isAdult = mergedIsAdult,
            originalTitle = finalOriginalTitle,
            brand = base.brand.ifBlank { enriched.brand },
            writers = mergedWriters,
            artists = mergedArtists,
            releaseDate = base.releaseDate.ifBlank { enriched.releaseDate },
            summary = mergedSummary,
            tags = mergedTags,
            characters = mergedCharacters,
            sourceName = newSource
        )
    }

    private fun normalizeCharKey(s: String): String =
        LocalizationHelper.toSimplifiedChinese(s)
            .lowercase()
            .replace(Regex("[\\s·・*＊\\-_/／()（）]+"), "")

    private fun characterKeys(ch: CharacterRoute): List<String> {
        val rawParts = listOf(ch.name) + ch.originalName.split(" / ", "/", "｜", "|")
        return rawParts.map(::normalizeCharKey).filter { it.isNotBlank() }.distinct()
    }

    private fun findMatchingCharacter(target: CharacterRoute, candidates: List<CharacterRoute>): CharacterRoute? {
        val targetKeys = characterKeys(target)
        if (targetKeys.isEmpty()) return null
        return candidates.firstOrNull { cand ->
            val candKeys = characterKeys(cand)
            targetKeys.any { tk ->
                candKeys.any { ck ->
                    tk == ck ||
                        (tk.length >= 2 && ck.length >= 2 && (tk.contains(ck) || ck.contains(tk)))
                }
            }
        }
    }

    // ==================== VNDB Kana API v2 ====================

    private fun stripVndbBbCodeAndSpoilers(raw: String): String {
        if (raw.isBlank()) return ""
        return raw
            .replace(vndbSpoilerRegex, "")
            .replace(vndbBbCodeTagRegex, "")
            .replace(horizontalSpacesRegex, " ")
            .trim()
    }

    private fun extractVndbTitles(obj: JsonObject): Pair<String, String> {
        val rootTitle = obj["title"].asStringOrEmpty()
        val rootAlt = obj["alttitle"].asStringOrEmpty()
        val titlesArr = obj["titles"].asArrayOrNull()

        var zhHansOfficial = ""
        var zhHansAny = ""
        var zhHantOfficial = ""
        var zhHantAny = ""
        var jaMain = ""
        var jaAny = ""
        var enOfficial = ""
        var enAny = ""

        titlesArr?.forEach { item ->
            val tObj = item.asObjectOrNull() ?: return@forEach
            val lang = tObj["lang"].asStringOrEmpty()
            val text = tObj["title"].asStringOrEmpty()
            if (text.isBlank()) return@forEach
            val official = (tObj["official"] as? JsonPrimitive)?.booleanOrNull == true
            val isMain = (tObj["main"] as? JsonPrimitive)?.booleanOrNull == true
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

        val zhHans = zhHansOfficial.ifBlank { zhHansAny }
        val zhHant = zhHantOfficial.ifBlank { zhHantAny }
        val ja = jaMain.ifBlank { jaAny }.ifBlank { rootAlt }
        val en = enOfficial.ifBlank { enAny }.ifBlank { rootTitle }

        return LocalizationHelper.resolveGameTitles(
            zhHans = zhHans,
            zhHant = zhHant,
            ja = ja,
            en = en
        )
    }

    private fun extractVndbChineseTags(obj: JsonObject): List<String> {
        val tagsArr = obj["tags"].asArrayOrNull() ?: return emptyList()
        val scored = mutableListOf<Pair<String, Double>>()
        for (item in tagsArr) {
            val t = item.asObjectOrNull() ?: continue
            val spoiler = t["spoiler"].asIntOrNull() ?: 0
            if (spoiler > 0) continue
            val category = t["category"].asStringOrEmpty()
            if (category == "ero") continue
            val name = t["name"].asStringOrEmpty()
            val rating = (t["rating"] as? JsonPrimitive)?.doubleOrNull ?: 0.0
            if (name.isNotBlank()) {
                val boost = if (category == "cont") 0.25 else 0.0
                scored.add(name to (rating + boost))
            }
        }
        return LocalizationHelper.mapVndbTagsToChinese(scored, maxTags = 8)
    }

    private fun extractVndbScreenshots(obj: JsonObject, maxCount: Int = 8): List<String> {
        val shotsArr = obj["screenshots"].asArrayOrNull() ?: return emptyList()
        val safeShots = mutableListOf<String>()
        val mildShots = mutableListOf<String>()
        for (item in shotsArr) {
            val s = item.asObjectOrNull() ?: continue
            val sexual = s["sexual"].asIntOrNull() ?: 0
            if (sexual >= 2) continue // Never expose explicit NSFW CGs in the preview strip
            val rawUrl = s["url"].asStringOrEmpty().ifBlank { s["thumbnail"].asStringOrEmpty() }
            val normalized = normalizeImageUrl(rawUrl, "https://vndb.org")
            if (normalized.isBlank()) continue
            if (sexual == 0) safeShots.add(normalized) else mildShots.add(normalized)
        }
        val combined = if (safeShots.size >= 3) safeShots else (safeShots + mildShots)
        return combined.distinct().take(maxCount)
    }

    private fun detectVndbAdult(obj: JsonObject): Boolean? {
        val tagsArr = obj["tags"].asArrayOrNull()
        val shotsArr = obj["screenshots"].asArrayOrNull()
        val hasEroTag = tagsArr?.any {
            it.asObjectOrNull()?.get("category").asStringOrEmpty() == "ero"
        } == true
        val hasExplicitShot = shotsArr?.any {
            (it.asObjectOrNull()?.get("sexual").asIntOrNull() ?: 0) >= 2
        } == true
        val hasNoSexTag = tagsArr?.any {
            it.asObjectOrNull()?.get("name").asStringOrEmpty().equals("No Sexual Content", ignoreCase = true)
        } == true
        return when {
            hasEroTag || hasExplicitShot -> true
            hasNoSexTag || !tagsArr.isNullOrEmpty() -> false
            else -> null
        }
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
                put("fields", "id,title,alttitle,titles.lang,titles.title,titles.official,titles.main,released,image.url,developers.name,tags.category")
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
                    val (resolvedTitle, resolvedSubtitle) = extractVndbTitles(obj)
                    if (resolvedTitle.isBlank()) return@mapNotNull null
                    val cover = normalizeImageUrl(obj["image"].asObjectOrNull()?.get("url").asStringOrEmpty(), "https://vndb.org")
                    val released = obj["released"].asStringOrEmpty()
                    val dev = obj["developers"].asArrayOrNull()?.firstOrNull().asObjectOrNull()?.get("name").asStringOrEmpty()
                    val isAdult = detectVndbAdult(obj)
                    SearchCandidate(
                        externalId = id,
                        title = resolvedTitle,
                        originalTitle = resolvedSubtitle,
                        coverUrl = cover,
                        subtitle = listOf(dev, released).filter { it.isNotBlank() }.joinToString(" · "),
                        source = "VNDB",
                        detailUrl = "https://vndb.org/$id",
                        isAdult = isAdult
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
        var screenshots = emptyList<String>()
        var isAdult: Boolean? = candidate.isAdult
        var brand = ""
        var writers = emptyList<String>()
        var artists = emptyList<String>()
        var releaseDate = ""
        var summary = ""
        var tags = emptyList<String>()
        val characters = mutableListOf<CharacterRoute>()

        try {
            val vnPayload = buildJsonObject {
                put("filters", buildJsonArray {
                    add(JsonPrimitive("id"))
                    add(JsonPrimitive("="))
                    add(JsonPrimitive(vnId))
                })
                put("fields", "id,title,alttitle,titles.lang,titles.title,titles.official,titles.main,released,description,image.url,developers.name,staff.role,staff.name,staff.original,tags.name,tags.rating,tags.spoiler,tags.category,screenshots.url,screenshots.thumbnail,screenshots.sexual")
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
                        val (resolvedTitle, resolvedSubtitle) = extractVndbTitles(obj)
                        if (resolvedTitle.isNotBlank()) {
                            title = resolvedTitle
                            originalTitle = resolvedSubtitle
                        }
                        val img = normalizeImageUrl(obj["image"].asObjectOrNull()?.get("url").asStringOrEmpty(), "https://vndb.org")
                        if (img.isNotBlank()) coverUrl = img
                        screenshots = extractVndbScreenshots(obj)
                        isAdult = detectVndbAdult(obj) ?: isAdult
                        releaseDate = obj["released"].asStringOrEmpty()
                        brand = obj["developers"].asArrayOrNull()?.firstOrNull().asObjectOrNull()?.get("name").asStringOrEmpty()
                        val (parsedWriters, parsedArtists) = extractVndbCreators(obj)
                        writers = parsedWriters
                        artists = parsedArtists
                        summary = stripVndbBbCodeAndSpoilers(obj["description"].asStringOrEmpty())
                        tags = extractVndbChineseTags(obj)
                    }
                }
            }

            // Paginate VNDB character endpoint (up to 100 per page, max 5 pages = 500 characters)
            // so even large visual novel casts are fetched completely without truncation.
            val parsedByKey = linkedMapOf<String, Pair<Int, CharacterRoute>>()
            var page = 1
            while (page <= 5) {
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
                    put("results", 100)
                    put("page", page)
                }.toString()

                val charReq = Request.Builder()
                    .url("$base/kana/character")
                    .header("User-Agent", apiUserAgent)
                    .post(charPayload.toRequestBody(jsonMediaType))
                    .build()

                var hasMore = false
                client.newCall(charReq).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val rootObj = json.parseToJsonElement(resp.body?.string().orEmpty()).asObjectOrNull()
                        val arr = rootObj?.get("results").asArrayOrNull()
                        hasMore = (rootObj?.get("more") as? JsonPrimitive)?.booleanOrNull == true
                        arr?.forEach { item ->
                            val c = item.asObjectOrNull() ?: return@forEach
                            val orig = c["original"].asStringOrEmpty()
                            val eng = c["name"].asStringOrEmpty()
                            val (cName, cSubtitle) = LocalizationHelper.resolveCharacterNames(
                                jaName = orig,
                                enName = eng
                            )
                            if (cName.isBlank()) return@forEach

                            val bestRoleCode = c["vns"].asArrayOrNull()
                                ?.mapNotNull { it.asObjectOrNull() }
                                ?.filter { it["id"].asStringOrEmpty() == vnId }
                                ?.map { it["role"].asStringOrEmpty() }
                                ?.minByOrNull { vndbRolePriority(it) }
                                .orEmpty()
                            val (priority, roleLabel, category) = vndbRoleInfo(bestRoleCode)
                            val avatarUrl = normalizeImageUrl(
                                c["image"].asObjectOrNull()?.get("url").asStringOrEmpty(),
                                "https://vndb.org"
                            )
                            val candidateChar = CharacterRoute(
                                name = cName,
                                originalName = cSubtitle,
                                avatarUrl = avatarUrl,
                                role = roleLabel,
                                category = category,
                                description = stripVndbBbCodeAndSpoilers(
                                    c["description"].asStringOrEmpty()
                                ).take(280)
                            )
                            val dedupeKey = normalizeCharKey(cName).ifBlank { c["id"].asStringOrEmpty() }
                            val existing = parsedByKey[dedupeKey]
                            if (existing == null) {
                                parsedByKey[dedupeKey] = priority to candidateChar
                            } else {
                                // Merge duplicates (e.g. variant entries of the same character) keeping best role & image
                                val mergedPriority = minOf(existing.first, priority)
                                val mergedRole = if (priority < existing.first) roleLabel else existing.second.role
                                val mergedCategory = if (priority < existing.first) category else existing.second.category
                                parsedByKey[dedupeKey] = mergedPriority to existing.second.copy(
                                    avatarUrl = existing.second.avatarUrl.ifBlank { candidateChar.avatarUrl },
                                    originalName = LocalizationHelper.combineSubtitles(
                                        existing.second.originalName,
                                        candidateChar.originalName,
                                        existing.second.name
                                    ),
                                    role = mergedRole,
                                    category = mergedCategory,
                                    description = existing.second.description.ifBlank { candidateChar.description }
                                )
                            }
                        }
                    }
                }
                if (!hasMore) break
                page++
            }
            characters.addAll(
                parsedByKey.values
                    .sortedWith(
                        compareBy<Pair<Int, CharacterRoute>> { it.second.effectiveCategory.sortOrder }
                            .thenBy { it.first }
                            .thenBy { if (it.second.avatarUrl.isNotBlank()) 0 else 1 }
                    )
                    .map { it.second }
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            // Return best-effort data
        }

        return GameEntry(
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
            sourceName = "VNDB",
            sourceUrl = "https://vndb.org/$vnId",
            characters = characters
        )
    }

    private fun extractVndbCreators(obj: JsonObject): Pair<List<String>, List<String>> {
        val staffArr = obj["staff"].asArrayOrNull() ?: return emptyList<String>() to emptyList()
        val writers = mutableListOf<String>()
        val artists = mutableListOf<String>()
        for (el in staffArr) {
            val s = el.asObjectOrNull() ?: continue
            val role = s["role"].asStringOrEmpty().lowercase()
            val displayName = s["original"].asStringOrEmpty().ifBlank { s["name"].asStringOrEmpty() }.trim()
            if (displayName.isBlank()) continue
            when (role) {
                "scenario" -> writers.add(displayName)
                "art", "chardesign" -> artists.add(displayName)
            }
        }
        return writers.distinctBy { it.lowercase() }.take(8) to artists.distinctBy { it.lowercase() }.take(8)
    }

    // ==================== Chinese Bio / Summary Localization ====================

    private fun isMostlyChinese(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return false
        var han = 0
        var latin = 0
        for (ch in trimmed) {
            val code = ch.code
            if (code in 0x4E00..0x9FFF) han++
            else if (ch in 'A'..'Z' || ch in 'a'..'z') latin++
        }
        return han >= 4 && han * 2 >= latin
    }

    /**
     * Localizes English game summary and character descriptions into Simplified Chinese.
     * Strategy (all directly reachable in Mainland China without VPN):
     * 1. Moegirlpedia (萌娘百科 MediaWiki API via moegirl.uk / moegirl.icu) FIRST for native ACG Chinese summaries, character bios, and CVs.
     * 2. Baidu Baike OpenAPI as secondary Chinese encyclopedia fallback.
     * 3. Youdao Mobile Translate -> MyMemory Translate fallback for English-only entries.
     */
    private suspend fun localizeEntryDescriptionsToChinese(entry: GameEntry): GameEntry = coroutineScope {
        val summaryDeferred = async(Dispatchers.IO) {
            try {
                if (entry.summary.isBlank() || !isMostlyChinese(entry.summary)) {
                    val moegirlSummary = withTimeoutOrNull(4_500L) {
                        fetchMoegirlGameSummary(entry.title, entry.brand)
                    }
                    if (!moegirlSummary.isNullOrBlank()) {
                        moegirlSummary
                    } else {
                        val baikeSummary = withTimeoutOrNull(4_000L) {
                            fetchBaikeGameSummary(entry.title, entry.brand)
                        }
                        if (!baikeSummary.isNullOrBlank()) {
                            baikeSummary
                        } else if (entry.summary.isNotBlank()) {
                            withTimeoutOrNull(4_000L) {
                                translateEnglishToChinese(entry.summary.take(450))
                            }?.takeIf { isMostlyChinese(it) } ?: entry.summary
                        } else {
                            entry.summary
                        }
                    }
                } else {
                    entry.summary
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                entry.summary
            }
        }

        val sortedChars = GameDomainLogic.sortCharactersByCategory(entry.characters)
        val semaphore = Semaphore(5)
        val maxToLocalize = 24

        val localizedChars = sortedChars.mapIndexed { idx, ch ->
            async(Dispatchers.IO) {
                val needsBio = ch.description.isBlank() || !isMostlyChinese(ch.description)
                val needsCv = ch.cv.isBlank() && ch.effectiveCategory != CharacterCategory.NON_ROUTE
                if (idx >= maxToLocalize || (!needsBio && !needsCv)) {
                    ch
                } else {
                    semaphore.withPermit {
                        try {
                            var newDesc = ch.description
                            var newCv = ch.cv
                            val hasChineseCharName = ch.name.count { it.code in 0x4E00..0x9FFF } >= 2

                            // 1. Primary Chinese ACG source: Moegirlpedia (萌娘百科)
                            if (hasChineseCharName) {
                                val moegirlInfo = withTimeoutOrNull(4_000L) {
                                    fetchMoegirlCharacterInfo(ch.name, entry.title, entry.brand)
                                }
                                if (moegirlInfo != null) {
                                    if (needsBio && moegirlInfo.first.isNotBlank()) {
                                        newDesc = moegirlInfo.first
                                    }
                                    if (newCv.isBlank() && moegirlInfo.second.isNotBlank()) {
                                        newCv = moegirlInfo.second
                                    }
                                }
                            }

                            // 2. Secondary Chinese source: Baidu Baike (only if Moegirlpedia missed bio or CV)
                            val stillNeedsBio = newDesc.isBlank() || !isMostlyChinese(newDesc)
                            val stillNeedsCv = newCv.isBlank() && ch.effectiveCategory != CharacterCategory.NON_ROUTE
                            if (hasChineseCharName && (stillNeedsBio || stillNeedsCv)) {
                                val baikeInfo = withTimeoutOrNull(3_500L) {
                                    fetchBaikeCharacterInfo(ch.name, entry.title, entry.brand)
                                }
                                if (baikeInfo != null) {
                                    if (stillNeedsBio && baikeInfo.first.isNotBlank()) {
                                        newDesc = baikeInfo.first
                                    }
                                    if (newCv.isBlank() && baikeInfo.second.isNotBlank()) {
                                        newCv = baikeInfo.second
                                    }
                                }
                            }

                            // 3. Fallback translation for remaining English bios
                            if ((newDesc.isBlank() || !isMostlyChinese(newDesc)) && ch.description.isNotBlank()) {
                                val translated = withTimeoutOrNull(3_500L) {
                                    translateEnglishToChinese(ch.description.take(280))
                                }
                                if (!translated.isNullOrBlank() && isMostlyChinese(translated)) {
                                    newDesc = translated
                                }
                            }

                            ch.copy(description = newDesc.take(280), cv = newCv)
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (_: Exception) {
                            ch
                        }
                    }
                }
            }
        }.awaitAll()

        entry.copy(
            summary = summaryDeferred.await(),
            characters = localizedChars
        )
    }

    private fun queryMoegirlPage(title: String, exChars: Int = 380): Triple<String, String, String>? {
        val clean = title.trim()
        if (clean.isEmpty()) return null
        val encoded = URLEncoder.encode(clean, "UTF-8")

        for (base in moegirlApiBases) {
            val url = "${base.trimEnd('/')}/api.php?action=query&prop=extracts|revisions" +
                "&explaintext=1&exchars=$exChars&rvprop=content&rvslots=main&rvsection=0" +
                "&redirects=1&variant=zh-cn&format=json&formatversion=2&titles=$encoded"
            val result = runCatching {
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", apiUserAgent)
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val root = json.parseToJsonElement(resp.body?.string().orEmpty()).asObjectOrNull() ?: return@use null
                    val pages = root["query"].asObjectOrNull()?.get("pages").asArrayOrNull() ?: return@use null
                    val page = pages.firstOrNull().asObjectOrNull() ?: return@use null
                    if ((page["missing"] as? JsonPrimitive)?.booleanOrNull == true) return@use Triple("", "", "")
                    val resolvedTitle = page["title"].asStringOrEmpty()
                    val rawExtract = page["extract"].asStringOrEmpty()
                    if (rawExtract.isBlank()) return@use Triple("", "", "")
                    val wikitext = page["revisions"].asArrayOrNull()
                        ?.firstOrNull().asObjectOrNull()
                        ?.get("slots").asObjectOrNull()
                        ?.get("main").asObjectOrNull()
                        ?.get("content").asStringOrEmpty()
                    Triple(resolvedTitle, rawExtract, wikitext)
                }
            }.getOrNull()

            if (result != null) {
                // Empty triple means endpoint responded cleanly with page-missing; no need to hit backup mirror
                if (result.second.isBlank()) return null
                return result
            }
        }
        return null
    }

    private fun isMoegirlDisambiguation(rawExtract: String): Boolean {
        return rawExtract.contains("可以是指") ||
            rawExtract.contains("消歧义") ||
            rawExtract.contains("可能是指以下")
    }

    private fun cleanMoegirlExtract(rawExtract: String, maxLen: Int): String {
        if (rawExtract.isBlank()) return ""
        val stopHeaders = listOf(
            "== STAFF ==", "== CAST ==", "== 登场角色 ==", "== 登场人物 ==",
            "== 相关音乐 ==", "== 发行 ==", "== 注释 ==", "== 外部链接 ==",
            "== 衍生作品 ==", "== 获奖 ==", "== 画廊 ==", "== 参见 =="
        )
        var cut = rawExtract
        for (marker in stopHeaders) {
            val idx = cut.indexOf(marker, ignoreCase = true)
            if (idx > 20) {
                cut = cut.substring(0, idx)
            }
        }
        val cleaned = cut
            .replace(Regex("={2,}\\s*(?:简介|剧情简介|故事简介|人物简介|角色简介|设定|背景)\\s*={2,}"), "\n")
            .replace(Regex("={2,}[^=]+={2,}"), " ")
            .replace(Regex("[ \\t\\u3000]+"), " ")
            .replace(Regex("\\n{2,}"), "\n")
            .trim()
        return cleaned.take(maxLen)
    }

    private fun extractMoegirlCv(wikitext: String): String {
        if (wikitext.isBlank()) return ""
        val match = Regex("(?:声优|配音|CV)\\s*=\\s*([^\\r\\n]+)").find(wikitext) ?: return ""
        var raw = match.groupValues[1].trim()
        // Cut if another infobox parameter starts on the same line (e.g. "|身高=...")
        raw = raw.replace(Regex("\\|\\s*[\\u4E00-\\u9FFFa-zA-Z0-9_]+\\s*=.*$"), "")
        // Strip references, HTML comments, line breaks
        raw = raw
            .replace(Regex("<!--.*?-->"), "")
            .replace(Regex("<ref[^>]*>.*?</ref>", RegexOption.IGNORE_CASE), "")
            .replace(Regex("<ref[^>]*/?>", RegexOption.IGNORE_CASE), "")
            .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), " / ")
            .replace(Regex("<[^>]+>"), "")
        // Unwrap common Moegirlpedia templates like {{Cate|Name}}, {{黑幕|Text}}, {{lj|Text}}, {{ruby|Text|Kana}}
        repeat(3) {
            raw = raw.replace(moegirlInlineTemplateRegex, "$1")
            raw = raw.replace(moegirlRubyTemplateRegex, "$1")
            raw = raw.replace(moegirlColoredLinkRegex, "$1")
            raw = raw.replace(moegirlAnyTemplateRegex, "")
        }
        // Unwrap [[Target|Display]] and [[Name]]
        raw = raw
            .replace(moegirlPipeWikiLinkRegex, "$1")
            .replace(moegirlSimpleWikiLinkRegex, "$1")
            .replace(Regex("\\s*/\\s*"), " / ")
            .replace(Regex("\\s+"), " ")
            .trim(' ', '/', '、', '|', '，', ',')
        return raw.take(40)
    }

    private fun fetchMoegirlGameSummary(gameTitle: String, brand: String): String? {
        val candidates = listOf(
            gameTitle.trim(),
            gameTitle.replace(Regex("[*＊·・\\s]+"), "").trim()
        ).filter { it.length >= 2 }.distinct()

        for (key in candidates) {
            val (_, rawExtract, _) = queryMoegirlPage(key, 460) ?: continue
            if (isMoegirlDisambiguation(rawExtract)) continue
            val relevant = listOf("游戏", "视觉小说", "美少女", "恋爱", "冒险", "Galgame", "galgame", "社", "动画", "轻小说", "制作", "发售")
                .any { rawExtract.contains(it) } || (brand.length >= 2 && rawExtract.contains(brand, ignoreCase = true))
            val cleaned = cleanMoegirlExtract(rawExtract, 420)
            if (relevant && isMostlyChinese(cleaned)) {
                return cleaned
            }
        }
        return null
    }

    private fun fetchMoegirlCharacterInfo(charName: String, gameTitle: String, brand: String): Pair<String, String>? {
        val cleanTitle = gameTitle.replace(Regex("[*＊·・\\s《》]+"), "").trim()
        val gameStem = cleanTitle.take(4)
        val normGameTitle = normalizeCharKey(gameTitle)
        val candidates = buildList {
            add(charName.trim())
            if (cleanTitle.length >= 2) {
                add("${charName.trim()}($cleanTitle)")
            }
        }.distinct()

        for (key in candidates) {
            val (resolvedTitle, rawExtract, wikitext) = queryMoegirlPage(key, 380) ?: continue
            if (isMoegirlDisambiguation(rawExtract)) continue
            // Reject pages that redirected from a minor character back to the game's main article
            if (normGameTitle.isNotBlank() && normalizeCharKey(resolvedTitle) == normGameTitle) continue
            val matchesGame = gameStem.length >= 2 && rawExtract.contains(gameStem)
            val matchesBrand = brand.length >= 2 && rawExtract.contains(brand, ignoreCase = true)
            val matchesAcgChar = listOf("女主角", "主人公", "登场角色", "登场人物", "游戏", "视觉小说", "美少女", "声优", "配音", "中的角色")
                .any { rawExtract.contains(it) }
            if (!matchesGame && !matchesBrand && !matchesAcgChar) continue
            val cleaned = cleanMoegirlExtract(rawExtract, 260)
            if (!isMostlyChinese(cleaned)) continue
            val cv = extractMoegirlCv(wikitext)
            return cleaned to cv
        }
        return null
    }

    private fun queryBaikeLemma(keyword: String, length: Int = 360): JsonObject? {
        val clean = keyword.trim()
        if (clean.isEmpty()) return null
        val encoded = URLEncoder.encode(clean, "UTF-8")
        val url = "${baikeApiBase.trimEnd('/')}/api/openapi/BaikeLemmaCardApi?scope=103&format=json&appid=379020&bk_key=$encoded&bk_length=$length"
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", browserUserAgent)
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string().orEmpty()
                val obj = json.parseToJsonElement(body).asObjectOrNull() ?: return@use null
                if (obj["abstract"].asStringOrEmpty().isBlank()) return@use null
                obj
            }
        }.getOrNull()
    }

    private fun fetchBaikeGameSummary(gameTitle: String, brand: String): String? {
        val candidates = listOf(
            gameTitle.trim(),
            gameTitle.replace(Regex("[*＊·・\\s]+"), "").trim()
        ).filter { it.length >= 2 }.distinct()

        for (key in candidates) {
            val obj = queryBaikeLemma(key, 420) ?: continue
            val desc = obj["desc"].asStringOrEmpty()
            val abs = obj["abstract"].asStringOrEmpty()
            val combined = "$desc $abs"
            val relevant = listOf("游戏", "视觉小说", "美少女", "恋爱", "冒险", "Galgame", "galgame", "会社", "动画", "轻小说", "制作")
                .any { combined.contains(it) } || (brand.length >= 2 && combined.contains(brand, ignoreCase = true))
            if (relevant && isMostlyChinese(abs)) {
                return abs.trim().take(420)
            }
        }
        return null
    }

    private fun fetchBaikeCharacterInfo(charName: String, gameTitle: String, brand: String): Pair<String, String>? {
        val obj = queryBaikeLemma(charName, 300) ?: return null
        val desc = obj["desc"].asStringOrEmpty()
        val abs = obj["abstract"].asStringOrEmpty()
        val combined = "$desc $abs"

        val gameStem = gameTitle.replace(Regex("[*＊·・\\s《》]+"), "").take(4)
        val matchesGame = gameStem.length >= 2 && combined.contains(gameStem)
        val matchesBrand = brand.length >= 2 && combined.contains(brand, ignoreCase = true)
        val matchesAcgChar = listOf("女主角", "主人公", "登场角色", "游戏", "视觉小说", "美少女", "声优", "配音", "中的角色")
            .any { combined.contains(it) }

        if (!matchesGame && !matchesBrand && !matchesAcgChar) return null
        if (!isMostlyChinese(abs)) return null

        var cv = ""
        val cardArr = obj["card"].asArrayOrNull()
        if (cardArr != null) {
            for (item in cardArr) {
                val cObj = item.asObjectOrNull() ?: continue
                val key = cObj["name"].asStringOrEmpty()
                if (key.contains("配音") || key.contains("声优") || key.equals("CV", ignoreCase = true)) {
                    val values = cObj["value"].asArrayOrNull()
                        ?.map { Jsoup.parse(it.asStringOrEmpty()).text().trim() }
                        ?.filter { it.isNotBlank() }
                        .orEmpty()
                    if (values.isNotEmpty()) {
                        cv = values.joinToString(" / ").take(40)
                        break
                    }
                }
            }
        }
        return abs.trim().take(260) to cv
    }

    private fun translateEnglishToChinese(englishText: String): String? {
        val clean = englishText.replace(Regex("\\s+"), " ").trim()
        if (clean.isEmpty()) return null

        // 1. Primary: Youdao Mobile Translate (fast, directly reachable in Mainland China)
        val youdaoResult = runCatching {
            val form = FormBody.Builder()
                .add("inputtext", clean)
                .add("type", "EN2ZH_CN")
                .build()
            val req = Request.Builder()
                .url(youdaoTranslateUrl)
                .header("User-Agent", browserUserAgent)
                .post(form)
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val html = resp.body?.string().orEmpty()
                val doc = Jsoup.parse(html)
                doc.select("#translateResult li")
                    .map { it.text().trim() }
                    .filter { it.isNotBlank() }
                    .joinToString("")
                    .takeIf { it.isNotBlank() }
            }
        }.getOrNull()
        if (!youdaoResult.isNullOrBlank()) return youdaoResult

        // 2. Secondary fallback: MyMemory public translation API (also directly reachable)
        return runCatching {
            val encoded = URLEncoder.encode(clean.take(400), "UTF-8")
            val url = "${myMemoryApiBase.trimEnd('/')}/get?q=$encoded&langpair=en|zh-CN"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", apiUserAgent)
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val root = json.parseToJsonElement(resp.body?.string().orEmpty()).asObjectOrNull() ?: return@use null
                val translated = root["responseData"].asObjectOrNull()?.get("translatedText").asStringOrEmpty().trim()
                translated.takeIf { it.isNotBlank() && !it.startsWith("MYMEMORY WARNING", ignoreCase = true) }
            }
        }.getOrNull()
    }

    /**
     * Fetches a production company / brand profile following strict source priority:
     * 1. Chinese Wikipedia (维基百科)
     * 2. Moegirlpedia (萌娘百科)
     * 3. Other sources: Baidu Baike (百度百科) -> VNDB Producer API (+ Chinese translation)
     */
    suspend fun fetchBrandProfile(brandName: String): BrandProfile? = withContext(Dispatchers.IO) {
        val clean = brandName.trim()
        if (clean.isEmpty() || clean == GameDomainLogic.UNASSIGNED_BRAND_LABEL) return@withContext null

        val candidates = extractBrandQueryCandidates(clean)

        // 1. Wikipedia FIRST (fast timeout so direct China networks fall through cleanly)
        val wikiSummary = withTimeoutOrNull(5_000L) {
            fetchWikipediaBrandBio(candidates, clean)
        }
        if (!wikiSummary.isNullOrBlank()) {
            return@withContext BrandProfile(
                brand = clean,
                summary = wikiSummary,
                source = "维基百科",
                updatedAt = System.currentTimeMillis()
            )
        }

        // 2. Moegirlpedia SECOND
        val moegirlSummary = withTimeoutOrNull(5_000L) {
            fetchMoegirlBrandBio(candidates, clean)
        }
        if (!moegirlSummary.isNullOrBlank()) {
            return@withContext BrandProfile(
                brand = clean,
                summary = moegirlSummary,
                source = "萌娘百科",
                updatedAt = System.currentTimeMillis()
            )
        }

        // 3a. Other source: Baidu Baike
        val baikeSummary = withTimeoutOrNull(4_500L) {
            fetchBaikeBrandBio(candidates, clean)
        }
        if (!baikeSummary.isNullOrBlank()) {
            return@withContext BrandProfile(
                brand = clean,
                summary = baikeSummary,
                source = "百度百科",
                updatedAt = System.currentTimeMillis()
            )
        }

        // 3b. Other source: VNDB Producer API (+ auto Chinese translation)
        val vndbSummary = withTimeoutOrNull(6_000L) {
            fetchVndbProducerBio(candidates)
        }
        if (!vndbSummary.isNullOrBlank()) {
            return@withContext BrandProfile(
                brand = clean,
                summary = vndbSummary,
                source = "VNDB",
                updatedAt = System.currentTimeMillis()
            )
        }

        null
    }

    internal fun extractBrandQueryCandidates(rawBrand: String): List<String> {
        val trimmed = rawBrand.trim()
        if (trimmed.isEmpty()) return emptyList()
        val list = mutableListOf<String>()

        // Prefer Chinese alias inside parentheses first, e.g. "Yuzusoft (柚子社)" -> "柚子社"
        val parenMatches = Regex("[（(]([^）)]+)[）)]").findAll(trimmed)
            .map { it.groupValues[1].trim() }
            .filter { it.isNotBlank() }
            .toList()
        val outside = trimmed.replace(Regex("[（(][^）)]+[）)]"), "").trim()

        parenMatches.filter { it.any { ch -> ch.code in 0x4E00..0x9FFF } }.forEach { list.add(it) }
        if (outside.isNotBlank()) list.add(outside)
        parenMatches.forEach { list.add(it) }
        list.add(trimmed)

        // Add common "X社" alias for short brand names like "Key" -> "Key社"
        if (outside.length in 2..10 && !outside.endsWith("社") && outside.all { it.isLetterOrDigit() || it == '-' || it == ' ' }) {
            list.add("${outside}社")
        }
        return list.map { it.trim() }.filter { it.isNotBlank() }.distinct()
    }

    private fun isGameCompanyBio(text: String, rawBrand: String): Boolean {
        if (text.length < 15) return false
        val keywords = listOf(
            "游戏", "品牌", "会社", "开发", "视觉小说", "美少女", "Galgame", "galgame",
            "社团", "株式会社", "厂商", "制作", "软件", "成人游戏", "恋爱冒险", "电子游戏",
            "visual novel", "developer", "publisher", "brand", "company", "studio"
        )
        return keywords.any { text.contains(it, ignoreCase = true) } ||
            (rawBrand.length >= 3 && text.contains(rawBrand, ignoreCase = true) && text.contains("动画"))
    }

    private fun fetchWikipediaBrandBio(candidates: List<String>, rawBrand: String): String? {
        val wikiClient = client.newBuilder()
            .connectTimeout(3_500, TimeUnit.MILLISECONDS)
            .readTimeout(4_000, TimeUnit.MILLISECONDS)
            .build()
        val base = wikipediaApiBase.trimEnd('/')

        val directTitles = buildList {
            candidates.take(3).forEach { cand ->
                add(cand)
                add("$cand (遊戲品牌)")
                add("$cand (游戏品牌)")
                add("$cand (游戏公司)")
            }
        }.distinct().take(10)

        fun queryExtracts(titles: List<String>): Pair<Boolean, String?> {
            if (titles.isEmpty()) return false to null
            val encoded = URLEncoder.encode(titles.joinToString("|"), "UTF-8")
            val url = "$base/w/api.php?action=query&prop=extracts&exintro=1&explaintext=1" +
                "&redirects=1&variant=zh-cn&format=json&formatversion=2&titles=$encoded"
            return runCatching {
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", apiUserAgent)
                    .build()
                wikiClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use false to null
                    val root = json.parseToJsonElement(resp.body?.string().orEmpty()).asObjectOrNull()
                        ?: return@use false to null
                    val pages = root["query"].asObjectOrNull()?.get("pages").asArrayOrNull()
                        ?: return@use true to null
                    val validExtracts = pages.mapNotNull { el ->
                        val p = el.asObjectOrNull() ?: return@mapNotNull null
                        if ((p["missing"] as? JsonPrimitive)?.booleanOrNull == true) return@mapNotNull null
                        val ext = p["extract"].asStringOrEmpty().replace(Regex("\\s+"), " ").trim()
                        if (ext.isBlank() || isMoegirlDisambiguation(ext) || ext.contains("消歧义页")) return@mapNotNull null
                        if (!isGameCompanyBio(ext, rawBrand) || !isMostlyChinese(ext)) return@mapNotNull null
                        ext.take(380)
                    }
                    true to validExtracts.firstOrNull()
                }
            }.getOrDefault(false to null)
        }

        val (reachable, directHit) = queryExtracts(directTitles)
        if (!directHit.isNullOrBlank()) return directHit
        if (!reachable) return null

        // Fallback search on Wikipedia if reachable but direct title missed (e.g. different capitalization/disambiguation)
        val primary = candidates.firstOrNull() ?: return null
        val searchEncoded = URLEncoder.encode("$primary 游戏品牌", "UTF-8")
        val searchUrl = "$base/w/api.php?action=query&list=search&srsearch=$searchEncoded&srlimit=3&format=json&formatversion=2"
        val searchTitles = runCatching {
            val req = Request.Builder().url(searchUrl).header("User-Agent", apiUserAgent).build()
            wikiClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList<String>()
                val root = json.parseToJsonElement(resp.body?.string().orEmpty()).asObjectOrNull() ?: return@use emptyList<String>()
                root["query"].asObjectOrNull()?.get("search").asArrayOrNull()
                    ?.mapNotNull { it.asObjectOrNull()?.get("title").asStringOrEmpty().takeIf { t -> t.isNotBlank() } }
                    .orEmpty()
            }
        }.getOrDefault(emptyList())

        return queryExtracts(searchTitles).second
    }

    private fun fetchMoegirlBrandBio(candidates: List<String>, rawBrand: String): String? {
        val queries = buildList {
            candidates.forEach { cand ->
                add(cand)
                add("$cand(游戏品牌)")
            }
        }.distinct().take(6)

        for (key in queries) {
            val (_, rawExtract, _) = queryMoegirlPage(key, 440) ?: continue
            if (isMoegirlDisambiguation(rawExtract)) continue
            val cleaned = cleanMoegirlExtract(rawExtract, 380)
            if (isGameCompanyBio(cleaned, rawBrand) && isMostlyChinese(cleaned)) {
                return cleaned
            }
        }
        return null
    }

    private fun fetchBaikeBrandBio(candidates: List<String>, rawBrand: String): String? {
        for (key in candidates.take(4)) {
            val obj = queryBaikeLemma(key, 380) ?: continue
            val desc = obj["desc"].asStringOrEmpty()
            val abs = obj["abstract"].asStringOrEmpty().trim()
            if (isGameCompanyBio("$desc $abs", rawBrand) && isMostlyChinese(abs)) {
                return abs.take(380)
            }
        }
        return null
    }

    private fun fetchVndbProducerBio(candidates: List<String>): String? {
        val base = vndbApiBase.trimEnd('/')
        for (key in candidates.take(3)) {
            val payload = buildJsonObject {
                put("filters", buildJsonArray {
                    add(JsonPrimitive("search"))
                    add(JsonPrimitive("="))
                    add(JsonPrimitive(key))
                })
                put("fields", "id,name,original,description")
                put("results", 3)
            }.toString()

            val rawDesc = runCatching {
                val req = Request.Builder()
                    .url("$base/kana/producer")
                    .header("User-Agent", apiUserAgent)
                    .post(payload.toRequestBody(jsonMediaType))
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val arr = json.parseToJsonElement(resp.body?.string().orEmpty())
                        .asObjectOrNull()?.get("results").asArrayOrNull() ?: return@use null
                    arr.mapNotNull { el ->
                        val desc = stripVndbBbCodeAndSpoilers(el.asObjectOrNull()?.get("description").asStringOrEmpty())
                        desc.takeIf { it.length >= 12 }
                    }.firstOrNull()
                }
            }.getOrNull()

            if (!rawDesc.isNullOrBlank()) {
                val clean = rawDesc.take(380)
                return if (isMostlyChinese(clean)) {
                    clean
                } else {
                    translateEnglishToChinese(clean)?.takeIf { isMostlyChinese(it) } ?: clean
                }
            }
        }
        return null
    }

    private fun vndbRolePriority(roleCode: String): Int = when (roleCode) {
        "primary" -> 0
        "main" -> 1
        "side" -> 2
        "appears" -> 3
        else -> 2
    }

    private fun vndbRoleInfo(roleCode: String): Triple<Int, String, CharacterCategory> = when (roleCode) {
        "primary" -> Triple(0, "可推角色", CharacterCategory.ROUTE)
        "main" -> Triple(1, "主人公（玩家）", CharacterCategory.PROTAGONIST)
        "side" -> Triple(2, "无个人线 / 配角", CharacterCategory.NON_ROUTE)
        "appears" -> Triple(3, "无个人线 / 客串", CharacterCategory.NON_ROUTE)
        else -> Triple(2, "无个人线", CharacterCategory.NON_ROUTE)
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
