package com.gallog.app

import com.gallog.app.data.AccountImportService
import com.gallog.app.data.CharacterRoute
import com.gallog.app.data.ExternalAccountPlatform
import com.gallog.app.data.GameEntry
import com.gallog.app.data.GameStatus
import com.gallog.app.data.ImportedAccountItem
import com.gallog.app.data.RouteStatus
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AccountImportServiceTest {

    private lateinit var server: MockWebServer
    private lateinit var service: AccountImportService

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        val baseUrl = server.url("/").toString().trimEnd('/')
        service = AccountImportService(
            client = OkHttpClient(),
            bangumiApiBase = baseUrl,
            vndbApiBase = baseUrl
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun extractAccountIdentifier_handlesPlainUsernamesAndProfileUrls() {
        assertEquals(
            "kanleo",
            AccountImportService.extractAccountIdentifier("https://bgm.tv/user/kanleo/collection", ExternalAccountPlatform.BANGUMI)
        )
        assertEquals(
            "123456",
            AccountImportService.extractAccountIdentifier("https://bangumi.tv/user/123456", ExternalAccountPlatform.BANGUMI)
        )
        assertEquals(
            "kanleo",
            AccountImportService.extractAccountIdentifier("@kanleo", ExternalAccountPlatform.BANGUMI)
        )
        assertEquals(
            "u12345",
            AccountImportService.extractAccountIdentifier("https://vndb.org/u12345/ulist", ExternalAccountPlatform.VNDB)
        )
        assertEquals(
            "yorozuya",
            AccountImportService.extractAccountIdentifier("  yorozuya  ", ExternalAccountPlatform.VNDB)
        )
        assertEquals(
            "",
            AccountImportService.extractAccountIdentifier("   ", ExternalAccountPlatform.VNDB)
        )
    }

    @Test
    fun fetchBangumiCollections_andEnrichSubjectCreators_parsesStatusRatingAndStaff() = runTest {
        var authHeaderSeen: String? = null
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/v0/users/kanleo/collections") -> {
                        authHeaderSeen = request.getHeader("Authorization")
                        MockResponse().setResponseCode(200).setBody(
                            """
                            {
                              "total": 2,
                              "limit": 50,
                              "offset": 0,
                              "data": [
                                {
                                  "subject_id": 1001,
                                  "type": 2,
                                  "rate": 9,
                                  "comment": "真白线太治愈了",
                                  "updated_at": "2026-03-18T12:00:00Z",
                                  "tags": ["纯爱", "PC", "热血"],
                                  "subject": {
                                    "id": 1001,
                                    "name": "蒼の彼方のフォーリズム",
                                    "name_cn": "苍之彼方的四重奏",
                                    "date": "2014-11-28",
                                    "short_summary": "在天空自由飞翔的物语",
                                    "images": { "large": "//lain.bgm.tv/pic/cover/l/aokana.jpg" },
                                    "tags": [{ "name": "青春" }, { "name": "Galgame" }]
                                  }
                                },
                                {
                                  "subject_id": 1002,
                                  "type": 1,
                                  "rate": 0,
                                  "comment": "",
                                  "updated_at": "2026-04-01T08:00:00Z",
                                  "tags": [],
                                  "subject": {
                                    "id": 1002,
                                    "name": "サクラノ詩",
                                    "name_cn": "樱之诗",
                                    "date": "2015-10-23",
                                    "short_summary": "在樱花之森下",
                                    "images": { "common": "https://lain.bgm.tv/pic/cover/c/sakura.jpg" },
                                    "tags": [{ "name": "剧情" }]
                                  }
                                }
                              ]
                            }
                            """.trimIndent()
                        )
                    }
                    path == "/v0/subjects/1001" -> {
                        MockResponse().setResponseCode(200).setBody(
                            """
                            {
                              "id": 1001,
                              "nsfw": true,
                              "summary": "在反重力鞋普及的四岛列岛上展开的 FC 竞技物语。",
                              "infobox": [
                                { "key": "开发", "value": "sprite" },
                                { "key": "剧本", "value": "木绪那智、渡边僚一、陆奥龙介" },
                                { "key": "原画", "value": [{ "v": "铃森（主原画）" }, { "v": "いつか" }] }
                              ]
                            }
                            """.trimIndent()
                        )
                    }
                    path == "/v0/subjects/1002" -> {
                        MockResponse().setResponseCode(200).setBody(
                            """
                            {
                              "id": 1002,
                              "nsfw": true,
                              "summary": "枕社艺术物语。",
                              "infobox": [
                                { "key": "开发", "value": "枕" },
                                { "key": "剧本", "value": "SCA-自" },
                                { "key": "原画", "value": "狗神煌、笼目" }
                              ]
                            }
                            """.trimIndent()
                        )
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val existing = listOf(
            GameEntry(
                id = "local-aokana",
                title = "苍之彼方的四重奏",
                sourceUrl = "https://bgm.tv/subject/1001"
            )
        )

        val fetched = service.fetchAccountLibrary(
            platform = ExternalAccountPlatform.BANGUMI,
            accountInput = "https://bgm.tv/user/kanleo",
            accessToken = "bgm-secret-token",
            existingGames = existing
        ).getOrThrow()

        assertEquals("Bearer bgm-secret-token", authHeaderSeen)
        assertEquals("kanleo", fetched.accountLabel)
        assertEquals(2, fetched.totalRemoteCount)
        assertEquals(2, fetched.items.size)

        val aokana = fetched.items[0]
        assertTrue(aokana.isDuplicate)
        assertEquals("local-aokana", aokana.matchedExistingId)
        assertEquals(GameStatus.CLEARED, aokana.entry.status)
        assertEquals(9f, aokana.entry.rating, 0.001f)
        assertEquals("2026-03-18", aokana.entry.finishDate)
        assertEquals("https://lain.bgm.tv/pic/cover/l/aokana.jpg", aokana.entry.coverUrl)
        assertFalse(aokana.entry.tags.contains("PC"))
        assertTrue(aokana.entry.tags.contains("纯爱"))

        val sakura = fetched.items[1]
        assertFalse(sakura.isDuplicate)
        assertNull(sakura.matchedExistingId)
        assertEquals(GameStatus.WISHLIST, sakura.entry.status)

        val enriched = service.enrichBangumiItems(fetched.items, accessToken = "bgm-secret-token")
        val enrichedAokana = enriched.first { it.externalId == "1001" }.entry
        assertEquals("sprite", enrichedAokana.brand)
        assertEquals(listOf("木绪那智", "渡边僚一", "陆奥龙介"), enrichedAokana.writers)
        assertEquals(listOf("铃森", "いつか"), enrichedAokana.artists)
        assertEquals(true, enrichedAokana.isAdult)

        val enrichedSakura = enriched.first { it.externalId == "1002" }.entry
        assertEquals("枕", enrichedSakura.brand)
        assertEquals(listOf("SCA-自"), enrichedSakura.writers)
        assertEquals(listOf("狗神煌", "笼目"), enrichedSakura.artists)
    }

    @Test
    fun fetchVndbUserList_resolvesUsernameAndParsesStaffVoteLabels() = runTest {
        var ulistAuth: String? = null
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/kana/user?q=kanleo") -> {
                        MockResponse().setResponseCode(200).setBody(
                            """{ "kanleo": { "id": "u9001", "username": "kanleo" } }"""
                        )
                    }
                    path == "/kana/ulist" -> {
                        ulistAuth = request.getHeader("Authorization")
                        MockResponse().setResponseCode(200).setBody(
                            """
                            {
                              "more": false,
                              "results": [
                                {
                                  "id": "v17",
                                  "vote": 95,
                                  "started": "2026-01-05",
                                  "finished": "2026-02-10",
                                  "notes": "神作无须多言",
                                  "lastmod": 1770681600,
                                  "labels": [{ "id": 2, "label": "Finished" }],
                                  "vn": {
                                    "title": "Ever17 -the out of infinity-",
                                    "alttitle": "Ever17",
                                    "released": "2002-08-29",
                                    "description": "[b]Deep[/b] underwater theme park.[spoiler]hidden[/spoiler]",
                                    "image": { "url": "https://t.vndb.org/cv/17.jpg" },
                                    "developers": [{ "name": "KID" }],
                                    "staff": [
                                      { "role": "scenario", "name": "Uchikoshi Kotaro", "original": "打越鋼太郎" },
                                      { "role": "scenario", "name": "Nakazawa Takumi", "original": "中澤工" },
                                      { "role": "chardesign", "name": "Takigawa Yuu", "original": "滝川悠" },
                                      { "role": "music", "name": "Abo Takeshi", "original": "阿保剛" }
                                    ],
                                    "titles": [
                                      { "lang": "zh-Hans", "title": "时空轮回 Ever17", "official": true, "main": false },
                                      { "lang": "ja", "title": "Ever17 -the out of infinity-", "official": true, "main": true }
                                    ],
                                    "tags": [
                                      { "name": "No Sexual Content", "rating": 3.0, "spoiler": 0, "category": "cont" },
                                      { "name": "Mystery", "rating": 2.9, "spoiler": 0, "category": "cont" }
                                    ],
                                    "screenshots": [
                                      { "url": "https://t.vndb.org/sf/1.jpg", "thumbnail": "https://t.vndb.org/sf.t/1.jpg", "sexual": 0 }
                                    ]
                                  }
                                },
                                {
                                  "id": "v2002",
                                  "vote": 80,
                                  "labels": [{ "id": 1, "label": "Playing" }],
                                  "lastmod": 1775001600,
                                  "vn": {
                                    "title": "Steins;Gate",
                                    "released": "2009-10-15",
                                    "developers": [{ "name": "5pb." }],
                                    "staff": [
                                      { "role": "scenario", "name": "Hayashi Naotaka", "original": "林直孝" },
                                      { "role": "art", "name": "huke", "original": "" }
                                    ],
                                    "titles": [
                                      { "lang": "zh-Hans", "title": "命运石之门", "official": true, "main": false }
                                    ],
                                    "tags": [],
                                    "screenshots": []
                                  }
                                }
                              ]
                            }
                            """.trimIndent()
                        )
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val fetched = service.fetchAccountLibrary(
            platform = ExternalAccountPlatform.VNDB,
            accountInput = "kanleo",
            accessToken = "vndb-token-xyz"
        ).getOrThrow()

        assertEquals("Token vndb-token-xyz", ulistAuth)
        assertEquals("kanleo (u9001)", fetched.accountLabel)
        assertEquals(2, fetched.items.size)

        val ever17 = fetched.items[0].entry
        assertEquals("时空轮回 Ever17", ever17.title)
        assertEquals("KID", ever17.brand)
        assertEquals(listOf("打越鋼太郎", "中澤工"), ever17.writers)
        assertEquals(listOf("滝川悠"), ever17.artists)
        assertEquals(9.5f, ever17.rating, 0.001f)
        assertEquals(GameStatus.CLEARED, ever17.status)
        assertEquals("2026-01-05", ever17.startDate)
        assertEquals("2026-02-10", ever17.finishDate)
        assertEquals(false, ever17.isAdult)
        assertFalse(ever17.summary.contains("hidden"))
        assertTrue(ever17.summary.contains("Deep underwater theme park."))
        assertEquals(listOf("https://t.vndb.org/sf/1.jpg"), ever17.screenshots)

        val sg = fetched.items[1].entry
        assertEquals("命运石之门", sg.title)
        assertEquals(GameStatus.PLAYING, sg.status)
        assertEquals(8.0f, sg.rating, 0.001f)
        assertEquals(listOf("林直孝"), sg.writers)
        assertEquals(listOf("huke"), sg.artists)
    }

    @Test
    fun mergeImportedGames_skipsOrNonDestructivelyEnrichesDuplicates() {
        val existing = listOf(
            GameEntry(
                id = "local-1",
                title = "千恋*万花",
                brand = "",
                writers = emptyList(),
                artists = emptyList(),
                rating = 0f,
                playHours = 18.5f,
                executablePath = "D:\\Games\\Senren\\senren.exe",
                characters = listOf(
                    CharacterRoute(id = "c1", name = "丛雨", status = RouteStatus.CLEARED, isFavorite = true)
                ),
                sourceUrl = "https://bgm.tv/subject/185792"
            )
        )

        val dupImport = ImportedAccountItem(
            externalId = "185792",
            platform = ExternalAccountPlatform.BANGUMI,
            matchedExistingId = "local-1",
            entry = GameEntry(
                title = "千恋*万花",
                brand = "Yuzusoft",
                writers = listOf("天宫理津", "濑尾顺"),
                artists = listOf("むりりん", "こぶいち"),
                rating = 8.8f,
                tags = listOf("纯爱", "和风"),
                sourceUrl = "https://bgm.tv/subject/185792"
            )
        )
        val freshImport = ImportedAccountItem(
            externalId = "220001",
            platform = ExternalAccountPlatform.BANGUMI,
            matchedExistingId = null,
            entry = GameEntry(
                title = "夏日口袋",
                brand = "Key",
                writers = listOf("新岛夕", "魁", "ハサマ"),
                artists = listOf("Na-Ga", "和泉つばす"),
                status = GameStatus.CLEARED,
                rating = 9.4f,
                sourceUrl = "https://bgm.tv/subject/220001"
            )
        )

        // Mode 1: updateExisting = false -> duplicate skipped, new game added
        val skipResult = AccountImportService.mergeImportedGames(
            existing = existing,
            selectedItems = listOf(dupImport, freshImport),
            updateExisting = false,
            nowMs = 5_000L
        )
        assertEquals(1, skipResult.addedCount)
        assertEquals(0, skipResult.updatedCount)
        assertEquals(1, skipResult.skippedCount)
        assertEquals(2, skipResult.mergedGames.size)
        val unchangedLocal = skipResult.mergedGames.first { it.id == "local-1" }
        assertEquals("", unchangedLocal.brand)

        // Mode 2: updateExisting = true -> enriches missing metadata while preserving local routes/hours/exe
        val enrichResult = AccountImportService.mergeImportedGames(
            existing = existing,
            selectedItems = listOf(dupImport, freshImport),
            updateExisting = true,
            nowMs = 6_000L
        )
        assertEquals(1, enrichResult.addedCount)
        assertEquals(1, enrichResult.updatedCount)
        assertEquals(0, enrichResult.skippedCount)
        val enrichedLocal = enrichResult.mergedGames.firstOrNull { it.id == "local-1" }
        assertNotNull(enrichedLocal)
        assertEquals("Yuzusoft", enrichedLocal!!.brand)
        assertEquals(listOf("天宫理津", "濑尾顺"), enrichedLocal.writers)
        assertEquals(listOf("むりりん", "こぶいち"), enrichedLocal.artists)
        assertEquals(8.8f, enrichedLocal.rating, 0.001f)
        // Local data MUST remain untouched
        assertEquals(18.5f, enrichedLocal.playHours, 0.001f)
        assertEquals("D:\\Games\\Senren\\senren.exe", enrichedLocal.executablePath)
        assertEquals(1, enrichedLocal.characters.size)
        assertEquals("丛雨", enrichedLocal.characters.first().name)
        assertTrue(enrichedLocal.characters.first().isFavorite)
    }

    @Test
    fun fetchBangumiAndVndb_multiPagePaginationExceedsLegacyCapsWithoutTruncation() = runTest {
        val totalBangumi = 560 // Exceeds legacy 500-item hard cap (12 pages of 50)
        val totalVndbPages = 12 // Exceeds legacy 10-page hard cap

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/v0/users/heavyplayer/collections") -> {
                        val offset = Regex("offset=(\\d+)").find(path)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                        val limit = 50
                        val end = minOf(offset + limit, totalBangumi)
                        val rows = (offset until end).joinToString(",") { idx ->
                            val sid = 10_000 + idx
                            """{"subject_id":$sid,"type":2,"rate":8,"subject":{"id":$sid,"name":"VN_$sid","name_cn":"作品_$sid"}}"""
                        }
                        MockResponse().setResponseCode(200)
                            .setBody("""{"total":$totalBangumi,"limit":$limit,"offset":$offset,"data":[$rows]}""")
                    }
                    path == "/kana/ulist" -> {
                        val bodyStr = request.body.readUtf8()
                        val page = Regex("\"page\"\\s*:\\s*(\\d+)").find(bodyStr)?.groupValues?.get(1)?.toIntOrNull() ?: 1
                        val hasMore = page < totalVndbPages
                        val vid = "v${20_000 + page}"
                        MockResponse().setResponseCode(200).setBody(
                            """{"more":$hasMore,"results":[{"id":"$vid","vote":85,"labels":[{"id":2}],"vn":{"title":"VNDB_$page"}}]}"""
                        )
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val bgmResult = service.fetchAccountLibrary(
            platform = ExternalAccountPlatform.BANGUMI,
            accountInput = "heavyplayer"
        ).getOrThrow()
        assertEquals(totalBangumi, bgmResult.items.size)
        assertEquals(totalBangumi, bgmResult.totalRemoteCount)
        assertFalse(bgmResult.isTruncated)

        val vndbResult = service.fetchAccountLibrary(
            platform = ExternalAccountPlatform.VNDB,
            accountInput = "u88888"
        ).getOrThrow()
        assertEquals(totalVndbPages, vndbResult.items.size)
        assertFalse(vndbResult.isTruncated)
    }
}
