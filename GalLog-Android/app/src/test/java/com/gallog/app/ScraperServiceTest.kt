package com.gallog.app

import com.gallog.app.data.AppSettings
import com.gallog.app.data.CharacterCategory
import com.gallog.app.data.CharacterRoute
import com.gallog.app.data.DataSourceMode
import com.gallog.app.data.GameEntry
import com.gallog.app.data.RouteStatus
import com.gallog.app.data.ScraperService
import com.gallog.app.data.SearchCandidate
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ScraperServiceTest {

    private lateinit var server: MockWebServer
    private lateinit var service: ScraperService

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        val baseUrl = server.url("/").toString().trimEnd('/')
        service = ScraperService(
            client = OkHttpClient(),
            bangumiApiBase = baseUrl,
            vndbApiBase = baseUrl,
            wikipediaApiBase = baseUrl,
            moegirlApiBases = listOf(baseUrl),
            baikeApiBase = baseUrl,
            youdaoTranslateUrl = "$baseUrl/translate",
            myMemoryApiBase = baseUrl
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun searchBangumi_handlesNullImagesAndParsesDetailsWithMainCharactersFirst() = runTest {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                return when {
                    request.path?.startsWith("/v0/search/subjects") == true -> MockResponse()
                        .setResponseCode(200)
                        .setBody(
                            """
                            {
                              "data": [
                                {
                                  "id": 173517,
                                  "name": "千恋＊万花",
                                  "name_cn": "千恋*万花",
                                  "date": "2016-07-29",
                                  "images": null,
                                  "rating": {"score": 7.8}
                                }
                              ]
                            }
                            """.trimIndent()
                        )

                    request.path == "/v0/subjects/173517" -> MockResponse()
                        .setResponseCode(200)
                        .setBody(
                            """
                            {
                              "id": 173517,
                              "name": "千恋＊万花",
                              "name_cn": "千恋*万花",
                              "date": "2016-07-29",
                              "summary": "温泉乡物语",
                              "images": {"large": "https://example.com/cover.jpg"},
                              "infobox": [
                                {"key": "别名", "value": [{"v": "Senren Banka"}]},
                                {"key": "开发", "value": "Yuzusoft"}
                              ],
                              "tags": [
                                {"name": "PC"},
                                {"name": "纯爱"},
                                {"name": "和风"},
                                {"name": "柚子社"}
                              ]
                            }
                            """.trimIndent()
                        )

                    request.path == "/v0/subjects/173517/characters" -> MockResponse()
                        .setResponseCode(200)
                        .setBody(
                            """
                            [
                              {
                                "name": "鞍马小春",
                                "relation": "配角",
                                "images": null,
                                "actors": []
                              },
                              {
                                "name": "丛雨",
                                "relation": "主角",
                                "images": {"medium": "https://example.com/murasame.jpg"},
                                "actors": [{"name": "佐藤美柑"}]
                              }
                            ]
                            """.trimIndent()
                        )

                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val searchResp = service.searchGames("千恋万花", DataSourceMode.BANGUMI, AppSettings())
        assertEquals(1, searchResp.candidates.size)
        val candidate = searchResp.candidates.first()
        assertEquals("千恋*万花", candidate.title)
        assertEquals("2016-07-29 · BGM ★7.8", candidate.subtitle)

        val detail = service.fetchFullGameDetails(candidate, AppSettings())
        assertEquals("Yuzusoft", detail.brand)
        assertEquals("https://example.com/cover.jpg", detail.coverUrl)
        assertEquals(listOf("纯爱", "和风", "柚子社"), detail.tags)
        assertEquals(2, detail.characters.size)
        // Protagonists sorted before supporting roles
        assertEquals("丛雨", detail.characters.first().name)
        assertEquals("佐藤美柑", detail.characters.first().cv)
    }

    @Test
    fun searchVndb_handlesNullFieldsAndStripsBbCode() = runTest {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                return when (request.path) {
                    "/kana/vn" -> MockResponse()
                        .setResponseCode(200)
                        .setBody(
                            """
                            {
                              "results": [
                                {
                                  "id": "v19073",
                                  "title": "Senren * Banka",
                                  "alttitle": null,
                                  "released": "2016-07-29",
                                  "description": "[b]Great[/b] visual novel [spoiler]Secret true villain![/spoiler] [url=https://vndb.org]link[/url]",
                                  "image": {"url": "//t.vndb.org/cv/cover.jpg"},
                                  "developers": [{"name": "Yuzusoft"}]
                                }
                              ]
                            }
                            """.trimIndent()
                        )

                    "/kana/character" -> MockResponse()
                        .setResponseCode(200)
                        .setBody(
                            """
                            {
                              "results": [
                                {
                                  "id": "c1",
                                  "name": "Murasame",
                                  "original": "ムラサメ",
                                  "description": "[i]Spirit[/i] of the blade [SPOILER]Hidden plot twist[/SPOILER]",
                                  "image": null
                                }
                              ]
                            }
                            """.trimIndent()
                        )

                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val searchResp = service.searchGames("Senren", DataSourceMode.VNDB, AppSettings())
        assertEquals(1, searchResp.candidates.size)
        assertEquals("Senren * Banka", searchResp.candidates.first().title)
        assertEquals("https://t.vndb.org/cv/cover.jpg", searchResp.candidates.first().coverUrl)

        val detail = service.fetchFullGameDetails(searchResp.candidates.first(), AppSettings())
        assertEquals("Yuzusoft", detail.brand)
        assertEquals("Great visual novel link", detail.summary)
        assertTrue(!detail.summary.contains("villain"))
        assertEquals(1, detail.characters.size)
        assertEquals("ムラサメ", detail.characters.first().name)
        assertEquals("Spirit of the blade", detail.characters.first().description)
    }

    @Test
    fun search2DFan_parsesHtmlDetectsCloudflareSanitizesCookieAndFallsBackToBangumi() = runTest {
        val baseUrl = server.url("/").toString().trimEnd('/')
        var recordedCookie = ""

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                return when {
                    request.path?.startsWith("/subjects/search") == true -> {
                        recordedCookie = request.getHeader("Cookie").orEmpty()
                        if (request.path!!.contains("cf_test")) {
                            MockResponse().setResponseCode(200).setBody("<html>cf-browser-verification</html>")
                        } else if (request.path!!.contains("fallback_test")) {
                            MockResponse().setResponseCode(500)
                        } else {
                            MockResponse().setResponseCode(200).setBody(
                                """
                                <html><body>
                                  <li class="media">
                                    <a href="/subjects/1001"><img src="/img/cover.jpg" /></a>
                                    <h4 class="media-heading"><a href="/subjects/1001">测试作品</a></h4>
                                    <p class="tags">纯爱</p>
                                  </li>
                                </body></html>
                                """.trimIndent()
                            )
                        }
                    }

                    request.path?.startsWith("/v0/search/subjects") == true -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"data":[{"id":99,"name":"Fallback Game","name_cn":"回退作品","date":"2020-01-01","images":null}]}""")

                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val settingsWithNewlineCookie = AppSettings(
            twoDFanDomain = baseUrl,
            twoDFanCookie = "session=abc;\nother=xyz"
        )
        val okRes = service.searchGames("test", DataSourceMode.TWODFAN_ONLY, settingsWithNewlineCookie)
        assertEquals(1, okRes.candidates.size)
        assertEquals("测试作品", okRes.candidates.first().title)
        assertEquals("session=abc; other=xyz", recordedCookie)

        val cfRes = service.searchGames("cf_test", DataSourceMode.TWODFAN_ONLY, settingsWithNewlineCookie)
        assertTrue(cfRes.candidates.isEmpty())
        assertEquals("触发站点防护验证", cfRes.statusNote)

        val autoFallback = service.searchGames("fallback_test", DataSourceMode.AUTO_2DFAN_FIRST, settingsWithNewlineCookie)
        assertEquals(1, autoFallback.candidates.size)
        assertEquals("Bangumi", autoFallback.candidates.first().source)
        assertEquals("回退作品", autoFallback.candidates.first().title)
    }

    @Test
    fun fetch2DFanDetail_enrichesCharactersFromBangumiWhenMissing() = runTest {
        val baseUrl = server.url("/").toString().trimEnd('/')
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                return when {
                    request.path == "/subjects/42" -> MockResponse().setResponseCode(200).setBody(
                        """
                        <html><body>
                          <h3>测试 2DFan 作品</h3>
                          <div class="subject-intro">简介内容</div>
                        </body></html>
                        """.trimIndent()
                    )
                    request.path == "/subjects/42/characters" -> MockResponse().setResponseCode(404)
                    request.path?.startsWith("/v0/search/subjects") == true -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"data":[{"id":420,"name":"Test","name_cn":"测试 2DFan 作品"}]}""")
                    request.path == "/v0/subjects/420" -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"id":420,"name":"Test","name_cn":"测试 2DFan 作品","images":{"large":"https://bgm.tv/cover.jpg"}}""")
                    request.path == "/v0/subjects/420/characters" -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""[{"name":"补全女主","relation":"主角","images":null,"actors":[]}]""")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val entry = service.fetchFullGameDetails(
            SearchCandidate(externalId = "42", title = "测试 2DFan 作品", source = "2DFan", detailUrl = "$baseUrl/subjects/42"),
            AppSettings(twoDFanDomain = baseUrl)
        )
        assertEquals("2DFan + Bangumi", entry.sourceName)
        assertEquals("https://bgm.tv/cover.jpg", entry.coverUrl)
        assertEquals(1, entry.characters.size)
        assertEquals("补全女主", entry.characters.first().name)
    }

    @Test
    fun fetch2DFanDetail_prioritizesSubjectTitleOverBannerH3AndNormalizesRelativeOgImage() = runTest {
        val baseUrl = server.url("/").toString().trimEnd('/')
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                return when (request.path) {
                    "/subjects/77" -> MockResponse().setResponseCode(200).setBody(
                        """
                        <html>
                          <head><meta property="og:image" content="/uploads/covers/77.jpg" /></head>
                          <body>
                            <aside><h3>站点公告栏</h3></aside>
                            <div class="subject-header"><h1 class="subject-title">真正的游戏标题</h1></div>
                            <div class="character-item">
                              <h4>女主角A</h4>
                              <img src="//cdn.example.com/charA.jpg" />
                              <p>CV：花泽香菜</p>
                            </div>
                          </body>
                        </html>
                        """.trimIndent()
                    )
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val entry = service.fetchFullGameDetails(
            SearchCandidate(externalId = "77", title = "候选名", source = "2DFan", detailUrl = "$baseUrl/subjects/77"),
            AppSettings(twoDFanDomain = baseUrl)
        )
        assertEquals("真正的游戏标题", entry.title)
        assertEquals("$baseUrl/uploads/covers/77.jpg", entry.coverUrl)
        assertEquals(1, entry.characters.size)
        assertEquals("https://cdn.example.com/charA.jpg", entry.characters.first().avatarUrl)
    }

    @Test
    fun searchAndDetail2DFan_parsesModernSubjectCardAndEnrichesFromVndbFirst() = runTest {
        val baseUrl = server.url("/").toString().trimEnd('/')
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                return when {
                    request.path?.startsWith("/subjects/search") == true -> MockResponse()
                        .setResponseCode(200)
                        .setBody(
                            """
                            <html><body>
                              <div class="subject-card" id="subject_card_3100">
                                <div class="subject-card-cover">
                                  <a href="/subjects/3100">
                                    <img src="https://img.achost.top/uploads/subjects/packages/normal_test.jpg" />
                                  </a>
                                </div>
                                <h3 class="subject-card-title"><a href="/subjects/3100">千恋＊万花</a></h3>
                                <div class="subject-card-meta">
                                  <span class="subject-card-meta-item">品牌: ゆずソフト</span>
                                  <span class="subject-card-meta-item">发售日期: 2016-07-29</span>
                                </div>
                              </div>
                            </body></html>
                            """.trimIndent()
                        )

                    request.path == "/subjects/3100" -> MockResponse()
                        .setResponseCode(200)
                        .setBody(
                            """
                            <html><body>
                              <h1 class="subject-title">千恋＊万花</h1>
                              <div class="subject-cover">
                                <img class="subject-cover-img" src="https://img.achost.top/uploads/subjects/packages/full_test.jpg" />
                              </div>
                              <dl class="subject-meta-list">
                                <div class="meta-row"><dt>品牌</dt><dd>ゆずソフト</dd></div>
                                <div class="meta-row"><dt>发售日期</dt><dd>2016-07-29</dd></div>
                              </dl>
                            </body></html>
                            """.trimIndent()
                        )

                    request.path == "/kana/vn" -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"results":[{"id":"v19073","title":"Senren * Banka","alttitle":"千恋＊万花","released":"2016-07-29","image":{"url":"https://t.vndb.org/cv/46/80746.jpg"},"developers":[{"name":"Yuzusoft"}]}]}""")

                    request.path == "/kana/character" -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"results":[{"id":"c1","name":"Murasame","original":"ムラサメ","image":{"url":"https://t.vndb.org/ch/06/95006.jpg"},"vns":[{"id":"v19073","role":"primary"}]}]}""")

                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val searchRes = service.searchGames("千恋万花", DataSourceMode.TWODFAN_ONLY, AppSettings(twoDFanDomain = baseUrl))
        assertEquals(1, searchRes.candidates.size)
        val cand = searchRes.candidates.first()
        assertEquals("千恋＊万花", cand.title)
        assertEquals("https://img.achost.top/uploads/subjects/packages/normal_test.jpg", cand.coverUrl)

        val detail = service.fetchFullGameDetails(cand, AppSettings(twoDFanDomain = baseUrl))
        assertEquals("https://img.achost.top/uploads/subjects/packages/full_test.jpg", detail.coverUrl)
        assertEquals("ゆずソフト", detail.brand)
        assertEquals("2016-07-29", detail.releaseDate)
        assertEquals("2DFan + VNDB", detail.sourceName)
        assertEquals(1, detail.characters.size)
        assertEquals("https://t.vndb.org/ch/06/95006.jpg", detail.characters.first().avatarUrl)
    }

    @Test
    fun searchAndDetailVndb_resolvesChineseTitleSubtitlesPaginatesCharactersAndSyncsTags() = runTest {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val body = request.body.readUtf8()
                return when (request.path) {
                    "/kana/vn" -> MockResponse()
                        .setResponseCode(200)
                        .setBody(
                            """
                            {
                              "results": [
                                {
                                  "id": "v12849",
                                  "title": "Ao no Kanata no Four Rhythm",
                                  "alttitle": "蒼の彼方のフォーリズム",
                                  "titles": [
                                    {"lang": "en", "title": "Aokana - Four Rhythms Across the Blue", "official": true, "main": false},
                                    {"lang": "ja", "title": "蒼の彼方のフォーリズム", "official": true, "main": true},
                                    {"lang": "zh-Hans", "title": "苍之彼方的四重奏", "official": true, "main": false}
                                  ],
                                  "released": "2014-11-28",
                                  "image": {"url": "https://t.vndb.org/cv/55/79855.jpg"},
                                  "developers": [{"name": "sprite"}],
                                  "tags": [
                                    {"name": "Competition", "rating": 3.0, "spoiler": 0, "category": "cont"},
                                    {"name": "Sports", "rating": 2.8, "spoiler": 0, "category": "cont"},
                                    {"name": "School Sports Club", "rating": 2.7, "spoiler": 0, "category": "cont"},
                                    {"name": "Male Protagonist", "rating": 2.9, "spoiler": 0, "category": "cont"},
                                    {"name": "Hidden Spoiler Tag", "rating": 3.0, "spoiler": 2, "category": "cont"},
                                    {"name": "Romance", "rating": 2.5, "spoiler": 0, "category": "cont"}
                                  ]
                                }
                              ]
                            }
                            """.trimIndent()
                        )

                    "/kana/character" -> {
                        if (body.contains("\"page\":2")) {
                            MockResponse().setResponseCode(200).setBody(
                                """
                                {
                                  "more": false,
                                  "results": [
                                    {"id": "c3", "name": "Ichinose Rika", "original": "市ノ瀬 莉佳", "image": {"url": "https://t.vndb.org/ch/15/28115.jpg"}, "vns": [{"id": "v12849", "role": "primary"}]},
                                    {"id": "c4", "name": "Ayachi Nene", "original": "綾地 寧々", "image": {"url": "https://t.vndb.org/ch/99/99999.jpg"}, "vns": [{"id": "v12849", "role": "side"}]},
                                    {"id": "c5", "name": "Kurashina Asuka", "original": "倉科 明日香", "image": null, "vns": [{"id": "v12849", "role": "appears"}]}
                                  ]
                                }
                                """.trimIndent()
                            )
                        } else {
                            MockResponse().setResponseCode(200).setBody(
                                """
                                {
                                  "more": true,
                                  "results": [
                                    {"id": "c1", "name": "Kurashina Asuka", "original": "倉科 明日香", "image": {"url": "https://t.vndb.org/ch/12/28112.jpg"}, "vns": [{"id": "v12849", "role": "primary"}]},
                                    {"id": "c2", "name": "Hinata Masaya", "original": "日向 晶也", "image": {"url": "https://t.vndb.org/ch/16/28116.jpg"}, "vns": [{"id": "v12849", "role": "main"}]}
                                  ]
                                }
                                """.trimIndent()
                            )
                        }
                    }

                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val searchResp = service.searchGames("苍之彼方的四重奏", DataSourceMode.VNDB, AppSettings())
        assertEquals(1, searchResp.candidates.size)
        val cand = searchResp.candidates.first()
        assertEquals("苍之彼方的四重奏", cand.title)
        assertEquals("蒼の彼方のフォーリズム / Aokana - Four Rhythms Across the Blue", cand.originalTitle)

        val detail = service.fetchFullGameDetails(cand, AppSettings())
        assertEquals("苍之彼方的四重奏", detail.title)
        assertEquals("蒼の彼方のフォーリズム / Aokana - Four Rhythms Across the Blue", detail.originalTitle)
        assertTrue(detail.tags.contains("竞技"))
        assertTrue(detail.tags.contains("运动"))
        assertTrue(detail.tags.contains("社团"))
        assertTrue(detail.tags.contains("纯爱"))
        // Deduplicated across 2 pages: 4 unique characters (c5 merged with c1)
        assertEquals(4, detail.characters.size)
        assertEquals("仓科明日香", detail.characters[0].name)
        assertEquals("倉科 明日香 / Kurashina Asuka", detail.characters[0].originalName)
        assertEquals("市之濑莉佳", detail.characters[1].name)
        assertEquals("市ノ瀬 莉佳 / Ichinose Rika", detail.characters[1].originalName)
        assertEquals("绫地宁宁", detail.characters[3].name)
        assertEquals("綾地 寧々 / Ayachi Nene", detail.characters[3].originalName)
    }

    @Test
    fun enrichGameArtwork_promotesChineseTitleSyncsTagsAndAppendsMissingCharacters() = runTest {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                return when (request.path) {
                    "/kana/vn" -> MockResponse().setResponseCode(200).setBody(
                        """
                        {
                          "results": [
                            {
                              "id": "v16044",
                              "title": "Sanoba Witch",
                              "alttitle": "サノバウィッチ",
                              "titles": [
                                {"lang": "en", "title": "Sabbat of the Witch", "official": true, "main": false},
                                {"lang": "ja", "title": "サノバウィッチ", "official": true, "main": true},
                                {"lang": "zh-Hans", "title": "魔女的夜宴", "official": true, "main": false}
                              ],
                              "image": {"url": "https://t.vndb.org/cv/11/11111.jpg"},
                              "tags": [
                                {"name": "Romance", "rating": 2.9, "spoiler": 0, "category": "cont"},
                                {"name": "Witch", "rating": 2.8, "spoiler": 0, "category": "cont"}
                              ]
                            }
                          ]
                        }
                        """.trimIndent()
                    )
                    "/kana/character" -> MockResponse().setResponseCode(200).setBody(
                        """
                        {
                          "more": false,
                          "results": [
                            {"id": "c1", "name": "Ayachi Nene", "original": "綾地 寧々", "image": {"url": "https://t.vndb.org/ch/1/1.jpg"}, "vns": [{"id": "v16044", "role": "primary"}]},
                            {"id": "c2", "name": "Inaba Meguru", "original": "因幡 めぐる", "image": {"url": "https://t.vndb.org/ch/2/2.jpg"}, "vns": [{"id": "v16044", "role": "primary"}]},
                            {"id": "c3", "name": "Shiiba Tsumugi", "original": "椎葉 紬", "image": {"url": "https://t.vndb.org/ch/3/3.jpg"}, "vns": [{"id": "v16044", "role": "primary"}]}
                          ]
                        }
                        """.trimIndent()
                    )
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val existing = GameEntry(
            id = "g-sanoba",
            title = "サノバウィッチ",
            characters = listOf(
                CharacterRoute(
                    id = "local-nene",
                    name = "绫地宁宁",
                    status = RouteStatus.CLEARED,
                    isFavorite = true,
                    note = "保留我的进度"
                )
            )
        )

        val enriched = service.enrichGameArtwork(existing)
        assertEquals("魔女的夜宴", enriched.title)
        assertTrue(enriched.originalTitle.contains("サノバウィッチ"))
        assertTrue(enriched.originalTitle.contains("Sabbat of the Witch"))
        assertTrue(enriched.tags.contains("纯爱"))
        assertTrue(enriched.tags.contains("魔女"))
        // Existing character progress preserved + 2 missing characters appended
        assertEquals(3, enriched.characters.size)
        val nene = enriched.characters.first()
        assertEquals("local-nene", nene.id)
        assertEquals(RouteStatus.CLEARED, nene.status)
        assertTrue(nene.isFavorite)
        assertEquals("保留我的进度", nene.note)
        assertEquals("https://t.vndb.org/ch/1/1.jpg", nene.avatarUrl)
        assertEquals("綾地 寧々 / Ayachi Nene", nene.originalName)
    }

    @Test
    fun searchAndDetailVndb_extractsScreenshotsAdultFlagSorts3TierCastAndLocalizesBiosToChinese() = runTest {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path == "/kana/vn" -> MockResponse().setResponseCode(200).setBody(
                        """
                        {
                          "results": [
                            {
                              "id": "v12849",
                              "title": "Ao no Kanata no Four Rhythm",
                              "alttitle": "蒼の彼方のフォーリズム",
                              "titles": [
                                {"lang": "ja", "title": "蒼の彼方のフォーリズム", "official": true, "main": true},
                                {"lang": "zh-Hans", "title": "苍之彼方的四重奏", "official": true, "main": false},
                                {"lang": "en", "title": "Aokana", "official": true, "main": false}
                              ],
                              "description": "An inspiring story about flying circus sports in a coastal island archipelago.",
                              "image": {"url": "https://t.vndb.org/cv/55/79855.jpg"},
                              "developers": [{"name": "sprite"}],
                              "tags": [
                                {"name": "Sports", "rating": 2.9, "spoiler": 0, "category": "cont"},
                                {"name": "Sexual Content", "rating": 2.5, "spoiler": 0, "category": "ero"}
                              ],
                              "screenshots": [
                                {"url": "https://t.vndb.org/sf/18/149418.jpg", "sexual": 0},
                                {"url": "https://t.vndb.org/sf/99/explicit.jpg", "sexual": 2},
                                {"url": "https://t.vndb.org/sf/19/149419.jpg", "sexual": 0}
                              ]
                            }
                          ]
                        }
                        """.trimIndent()
                    )

                    path == "/kana/character" -> MockResponse().setResponseCode(200).setBody(
                        """
                        {
                          "more": false,
                          "results": [
                            {"id": "c_side", "name": "Inui Saki", "original": "乾 沙希", "description": "A cool and calculating flying circus ace.", "image": {"url": "https://t.vndb.org/ch/18/28118.jpg"}, "vns": [{"id": "v12849", "role": "side"}]},
                            {"id": "c_main", "name": "Hinata Masaya", "original": "日向 晶也", "description": "The coach protagonist.", "image": {"url": "https://t.vndb.org/ch/16/28116.jpg"}, "vns": [{"id": "v12849", "role": "main"}]},
                            {"id": "c_heroine", "name": "Kurashina Asuka", "original": "倉科 明日香", "description": "A cheerful transfer student.", "image": {"url": "https://t.vndb.org/ch/12/28112.jpg"}, "vns": [{"id": "v12849", "role": "primary"}]}
                          ]
                        }
                        """.trimIndent()
                    )

                    path.startsWith("/api/openapi/BaikeLemmaCardApi") -> {
                        when {
                            path.contains("%E8%8B%8D%E4%B9%8B%E5%BD%BC%E6%96%B9") -> MockResponse().setResponseCode(200).setBody(
                                """{"desc":"sprite制作的美少女游戏","abstract":"《苍之彼方的四重奏》是sprite开发的恋爱冒险游戏，围绕天空竞技FC展开青春物语。"}"""
                            )
                            path.contains("%E4%BB%93%E7%A7%91%E6%98%8E%E6%97%A5%E9%A6%99") -> MockResponse().setResponseCode(200).setBody(
                                """{"desc":"游戏《苍之彼方的四重奏》中的女主角","abstract":"仓科明日香是转入久奈滨学院的元气少女，对天空竞技满怀热情。","card":[{"name":"配音","value":["<a>泽田夏</a>"]}]}"""
                            )
                            else -> MockResponse().setResponseCode(200).setBody("""{"errno":2}""")
                        }
                    }

                    path == "/translate" -> MockResponse().setResponseCode(200).setBody(
                        """<html><body><ul id="translateResult"><li>冷静且善于计算的空中竞技王牌选手。</li></ul></body></html>"""
                    )

                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val searchResp = service.searchGames("苍之彼方的四重奏", DataSourceMode.VNDB, AppSettings())
        val cand = searchResp.candidates.first()
        assertEquals(true, cand.isAdult)

        val detail = service.fetchFullGameDetails(cand, AppSettings())
        assertEquals(true, detail.isAdult)
        assertEquals(listOf("https://t.vndb.org/sf/18/149418.jpg", "https://t.vndb.org/sf/19/149419.jpg"), detail.screenshots)
        assertTrue(detail.summary.contains("恋爱冒险游戏"))

        // Strict 3-tier order: ROUTE (仓科明日香) -> PROTAGONIST (日向晶也) -> NON_ROUTE (乾沙希)
        assertEquals(3, detail.characters.size)
        assertEquals("仓科明日香", detail.characters[0].name)
        assertEquals(CharacterCategory.ROUTE, detail.characters[0].effectiveCategory)
        assertTrue(detail.characters[0].description.contains("元气少女"))
        assertEquals("泽田夏", detail.characters[0].cv)

        assertEquals("日向晶也", detail.characters[1].name)
        assertEquals(CharacterCategory.PROTAGONIST, detail.characters[1].effectiveCategory)

        assertEquals("乾沙希", detail.characters[2].name)
        assertEquals(CharacterCategory.NON_ROUTE, detail.characters[2].effectiveCategory)
        assertEquals("冷静且善于计算的空中竞技王牌选手。", detail.characters[2].description)
    }

    @Test
    fun moegirlpedia_takesPriorityOverBaikeUnwrapsWikiCvAndFallsBackWhenMissing() = runTest {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path == "/kana/vn" -> MockResponse().setResponseCode(200).setBody(
                        """
                        {
                          "results": [
                            {
                              "id": "v19073",
                              "title": "Senren * Banka",
                              "alttitle": "千恋＊万花",
                              "titles": [
                                {"lang": "zh-Hans", "title": "千恋万花", "official": true, "main": false},
                                {"lang": "ja", "title": "千恋＊万花", "official": true, "main": true}
                              ],
                              "description": "English VNDB summary.",
                              "developers": [{"name": "Yuzusoft"}],
                              "tags": [{"name": "Romance", "rating": 2.9, "spoiler": 0, "category": "cont"}]
                            }
                          ]
                        }
                        """.trimIndent()
                    )

                    path == "/kana/character" -> MockResponse().setResponseCode(200).setBody(
                        """
                        {
                          "more": false,
                          "results": [
                            {"id": "c1", "name": "Tomotake Yoshino", "original": "朝武 芳乃", "description": "English bio for Yoshino.", "vns": [{"id": "v19073", "role": "primary"}]},
                            {"id": "c2", "name": "Hitachi Mako", "original": "常陸 茉子", "description": "English bio for Mako.", "vns": [{"id": "v19073", "role": "primary"}]}
                          ]
                        }
                        """.trimIndent()
                    )

                    path.startsWith("/api.php") -> {
                        when {
                            path.contains("%E5%8D%83%E6%81%8B%E4%B8%87%E8%8A%B1") -> MockResponse().setResponseCode(200).setBody(
                                """
                                {
                                  "query": {
                                    "pages": [{
                                      "title": "千恋万花",
                                      "extract": "《千恋＊万花》是柚子社制作的美少女游戏。\n== 简介 ==\n主人公在穗织折断神刀丛雨丸后展开的和风恋爱物语。\n== STAFF ==\n原画：梦璃凛"
                                    }]
                                  }
                                }
                                """.trimIndent()
                            )
                            path.contains("%E6%9C%9D%E6%AD%A6%E8%8A%B3%E4%B9%83") -> MockResponse().setResponseCode(200).setBody(
                                """
                                {
                                  "query": {
                                    "pages": [{
                                      "title": "朝武芳乃",
                                      "extract": "朝武芳乃是《千恋＊万花》的女主角之一。\n== 简介 ==\n穗织建实神社的巫女姬，非常喜欢甜食。",
                                      "revisions": [{"slots": {"main": {"content": "|姓名=朝武芳乃\n|声优={{Cate|遥空}}<ref>PC版</ref>\n|身高=158cm"}}}]
                                    }]
                                  }
                                }
                                """.trimIndent()
                            )
                            else -> MockResponse().setResponseCode(200).setBody(
                                """{"query":{"pages":[{"title":"常陆茉子","missing":true}]}}"""
                            )
                        }
                    }

                    path.startsWith("/api/openapi/BaikeLemmaCardApi") -> {
                        when {
                            path.contains("%E5%8D%83%E6%81%8B%E4%B8%87%E8%8A%B1") -> MockResponse().setResponseCode(200).setBody(
                                """{"desc":"美少女游戏","abstract":"百度百科的千恋万花简介不应覆盖萌娘百科。"}"""
                            )
                            path.contains("%E6%9C%9D%E6%AD%A6%E8%8A%B3%E4%B9%83") -> MockResponse().setResponseCode(200).setBody(
                                """{"desc":"《千恋万花》女主角","abstract":"百度百科的朝武芳乃简介不应覆盖萌娘百科。"}"""
                            )
                            path.contains("%E5%B8%B8%E9%99%86%E8%8C%89%E5%AD%90") -> MockResponse().setResponseCode(200).setBody(
                                """{"desc":"《千恋万花》女主角","abstract":"常陆茉子是守护芳乃的忍者少女，由百度百科作为备选源补全。","card":[{"name":"配音","value":["小鸟居夕花"]}]}"""
                            )
                            else -> MockResponse().setResponseCode(200).setBody("""{"errno":2}""")
                        }
                    }

                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val detail = service.fetchFullGameDetails(
            SearchCandidate(externalId = "v19073", title = "千恋万花", source = "VNDB"),
            AppSettings()
        )

        // Moegirlpedia summary wins over Baike and strips == STAFF ==
        assertTrue(detail.summary.contains("穗织折断神刀丛雨丸"))
        assertTrue(!detail.summary.contains("STAFF"))
        assertTrue(!detail.summary.contains("百度百科"))

        // Yoshino comes from Moegirlpedia with cleaned {{Cate|遥空}}<ref> -> 遥空
        val yoshino = detail.characters.first { it.name == "朝武芳乃" }
        assertTrue(yoshino.description.contains("穗织建实神社的巫女姬"))
        assertTrue(!yoshino.description.contains("百度百科"))
        assertEquals("遥空", yoshino.cv)

        // Mako is missing on Moegirlpedia -> cleanly falls back to Baidu Baike
        val mako = detail.characters.first { it.name == "常陆茉子" }
        assertTrue(mako.description.contains("忍者少女"))
        assertEquals("小鸟居夕花", mako.cv)
    }

    @Test
    fun fetchBrandProfile_respectsStrictPriorityWikipediaThenMoegirlThenOtherSources() = runTest {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    // 1. Wikipedia endpoint (/w/api.php)
                    path.startsWith("/w/api.php") -> {
                        if (path.contains("%E6%9F%9A%E5%AD%90%E7%A4%BE")) {
                            MockResponse().setResponseCode(200).setBody(
                                """{"query":{"pages":[{"title":"YUZUSOFT","extract":"YUZUSOFT是日本知名美少女游戏品牌，通称柚子社，来自维基百科。"}]}}"""
                            )
                        } else {
                            MockResponse().setResponseCode(200).setBody(
                                """{"query":{"pages":[{"title":"Missing","missing":true}],"search":[]}}"""
                            )
                        }
                    }

                    // 2. Moegirlpedia endpoint (/api.php)
                    path.startsWith("/api.php") -> {
                        when {
                            path.contains("%E6%9F%9A%E5%AD%90%E7%A4%BE") -> MockResponse().setResponseCode(200).setBody(
                                """{"query":{"pages":[{"title":"柚子社","extract":"萌娘百科的柚子社简介不应覆盖维基百科。"}]}}"""
                            )
                            path.contains("Key") -> MockResponse().setResponseCode(200).setBody(
                                """{"query":{"pages":[{"title":"Key","extract":"Key是位于日本大阪的游戏制作公司VISUAL ARTS旗下的美少女游戏品牌，来自萌娘百科。"}]}}"""
                            )
                            else -> MockResponse().setResponseCode(200).setBody(
                                """{"query":{"pages":[{"title":"Other","missing":true}]}}"""
                            )
                        }
                    }

                    // 3a. Baidu Baike endpoint
                    path.startsWith("/api/openapi/BaikeLemmaCardApi") -> {
                        if (path.contains("Frontwing")) {
                            MockResponse().setResponseCode(200).setBody(
                                """{"desc":"日本游戏公司","abstract":"Frontwing是日本知名美少女游戏与视觉小说开发公司，代表作灰色的果实。"}"""
                            )
                        } else {
                            MockResponse().setResponseCode(200).setBody("""{"errno":2}""")
                        }
                    }

                    // 3b. VNDB Producer endpoint + translation fallback
                    path == "/kana/producer" -> MockResponse().setResponseCode(200).setBody(
                        """{"results":[{"id":"p1","name":"Circus","description":"Japanese visual novel developer founded in 1999."}]}"""
                    )

                    path == "/translate" -> MockResponse().setResponseCode(200).setBody(
                        """<html><body><ul id="translateResult"><li>成立于1999年的日本视觉小说开发公司。</li></ul></body></html>"""
                    )

                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        // Priority 1: Wikipedia wins over Moegirlpedia
        val yuzu = service.fetchBrandProfile("Yuzusoft (柚子社)")
        assertEquals("维基百科", yuzu?.source)
        assertTrue(yuzu?.summary.orEmpty().contains("维基百科"))

        // Priority 2: Wikipedia missing -> Moegirlpedia wins
        val key = service.fetchBrandProfile("Key")
        assertEquals("萌娘百科", key?.source)
        assertTrue(key?.summary.orEmpty().contains("VISUAL ARTS"))

        // Priority 3a: Wikipedia & Moegirlpedia missing -> Baidu Baike fallback
        val fw = service.fetchBrandProfile("Frontwing")
        assertEquals("百度百科", fw?.source)
        assertTrue(fw?.summary.orEmpty().contains("灰色的果实"))

        // Priority 3b: All Chinese wikis missing -> VNDB Producer + auto Chinese translation
        val circus = service.fetchBrandProfile("Circus")
        assertEquals("VNDB", circus?.source)
        assertEquals("成立于1999年的日本视觉小说开发公司。", circus?.summary)
    }
}
