package com.gallog.app

import com.gallog.app.data.AppSettings
import com.gallog.app.data.BackupPayload
import com.gallog.app.data.BrandProfile
import com.gallog.app.data.GameEntry
import com.gallog.app.data.GameStatus
import com.gallog.app.data.PlaySession
import com.gallog.app.data.WebDavSyncMerger
import com.gallog.app.data.WebDavSyncMode
import com.gallog.app.data.WebDavSyncService
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class WebDavSyncServiceTest {

    private lateinit var server: MockWebServer
    private lateinit var service: WebDavSyncService

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        service = WebDavSyncService(client = OkHttpClient())
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun merge_preservesWindowsExeBindingCombinesPlaySessionsAndPropagatesTombstones() {
        val now = 2_000_000L
        val pcSession = PlaySession(
            id = "sess-pc-1",
            date = "2026-12-12",
            startedAt = 1_000_000L,
            endedAt = 1_003_600_000L,
            durationSeconds = 3600L, // +1.0h tracked on PC
            device = "Windows"
        )
        val localWindows = BackupPayload(
            settings = AppSettings(
                webDavUrl = "https://dav.jianguoyun.com/dav/GalLog",
                webDavUsername = "alice@example.com",
                webDavPassword = "secret-app-password",
                playerNickname = "Galgame 旅人"
            ),
            games = listOf(
                GameEntry(
                    id = "shared-game",
                    title = "苍之彼方的四重奏",
                    rating = 9.0f,
                    playHours = 11.0f,
                    executablePath = "D:\\Games\\Aokana\\aokana.exe",
                    processName = "aokana.exe",
                    launchArgs = "-windowed",
                    playSessions = listOf(pcSession),
                    updatedAt = 1_000_000L
                ),
                GameEntry(
                    id = "deleted-on-phone",
                    title = "已删除作品",
                    updatedAt = 900_000L
                ),
                GameEntry(
                    id = "pc-only",
                    title = "PC新增作品",
                    updatedAt = 1_500_000L
                )
            ),
            brandProfiles = mapOf("Key" to BrandProfile("Key", "旧简介", "萌娘百科", updatedAt = 100L))
        )

        val remoteAndroid = BackupPayload(
            settings = AppSettings(playerNickname = "柚子厨旅人"),
            games = listOf(
                GameEntry(
                    id = "shared-game",
                    title = "苍之彼方的四重奏",
                    rating = 9.5f, // Rated later on Android!
                    playHours = 10.0f, // Did not yet have the +1.0h PC session
                    review = "手机上补充的新短评",
                    executablePath = "",
                    processName = "",
                    playSessions = emptyList(),
                    updatedAt = 1_600_000L
                ),
                GameEntry(
                    id = "phone-only",
                    title = "手机新增作品",
                    updatedAt = 1_700_000L
                )
            ),
            brandProfiles = mapOf("Key" to BrandProfile("Key", "维基百科更新简介", "维基百科", updatedAt = 500L)),
            deletedGameIds = mapOf("deleted-on-phone" to 1_800_000L)
        )

        val outcome = WebDavSyncMerger.merge(localWindows, remoteAndroid, nowMs = now)
        val merged = outcome.mergedPayload

        assertEquals(3, merged.games.size)
        assertTrue(merged.games.none { it.id == "deleted-on-phone" })
        assertEquals(1, outcome.addedFromRemote)
        assertEquals(1, outcome.updatedFromRemote)
        assertEquals(1, outcome.deletedByRemote)
        assertEquals(1, outcome.localOnlyToPush)
        assertTrue(outcome.needsUpload)

        val shared = merged.games.first { it.id == "shared-game" }
        assertEquals(9.5f, shared.rating, 0.001f)
        assertEquals("手机上补充的新短评", shared.review)
        // Windows .exe binding MUST be preserved even though Android won on updatedAt
        assertEquals("D:\\Games\\Aokana\\aokana.exe", shared.executablePath)
        assertEquals("aokana.exe", shared.processName)
        assertEquals("-windowed", shared.launchArgs)
        // PC +1.0h playSession MUST be merged and added to playHours (10.0 + 1.0 = 11.0)
        assertEquals(11.0f, shared.playHours, 0.01f)
        assertEquals(1, shared.playSessions.size)

        // Brand profile takes newer summary, nickname synced from remote, local WebDAV credentials intact
        assertEquals("维基百科更新简介", merged.brandProfiles["Key"]?.summary)
        assertEquals("柚子厨旅人", merged.settings.playerNickname)
        assertEquals("secret-app-password", merged.settings.webDavPassword)
    }

    @Test
    fun webDavClient_testConnectionAndFullRoundTripSyncNeverLeaksPassword() = runTest {
        var storedJson: String? = null
        var mkcolCount = 0
        var lastAuthHeader = ""

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                lastAuthHeader = request.getHeader("Authorization").orEmpty()
                if (!lastAuthHeader.startsWith("Basic ")) {
                    return MockResponse().setResponseCode(401)
                }
                return when (request.method) {
                    "PROPFIND" -> {
                        if (request.path?.endsWith(".json") == true) {
                            if (storedJson != null) MockResponse().setResponseCode(207)
                            else MockResponse().setResponseCode(404)
                        } else {
                            MockResponse().setResponseCode(207)
                        }
                    }
                    "MKCOL" -> {
                        mkcolCount++
                        MockResponse().setResponseCode(201)
                    }
                    "GET" -> {
                        val body = storedJson
                        if (body != null) MockResponse().setResponseCode(200).setBody(body)
                        else MockResponse().setResponseCode(404)
                    }
                    "PUT" -> {
                        storedJson = request.body.readUtf8()
                        MockResponse().setResponseCode(201)
                    }
                    else -> MockResponse().setResponseCode(405)
                }
            }
        }

        val baseUrl = server.url("/dav/GalLog").toString()
        val settings = AppSettings(
            webDavUrl = baseUrl,
            webDavUsername = "tester@example.com",
            webDavPassword = "ultra-secret-password",
            webDavRemoteFile = "gallog_cloud_sync_v1.json"
        )

        // 1. Test connection before any file exists
        val test1 = service.testConnection(settings)
        assertTrue(test1.ok)
        assertFalse(test1.remoteExists)

        // 2. First smart sync uploads local payload and strips password
        val deviceA = BackupPayload(
            settings = settings,
            games = listOf(GameEntry(id = "g1", title = "千恋*万花", status = GameStatus.PLAYING, updatedAt = 1000L))
        )
        val syncA = service.sync(settings, deviceA, WebDavSyncMode.SMART_MERGE).getOrThrow()
        assertTrue(syncA.pushedToRemote)
        assertTrue(mkcolCount >= 1)
        assertTrue(storedJson != null && storedJson!!.contains("千恋*万花"))
        assertFalse("WebDAV password must NEVER be written to remote JSON", storedJson!!.contains("ultra-secret-password"))

        // 3. Test connection now sees existing file
        val test2 = service.testConnection(settings)
        assertTrue(test2.ok)
        assertTrue(test2.remoteExists)

        // 4. Second device pulls & merges cleanly
        val deviceB = BackupPayload(
            settings = settings,
            games = listOf(GameEntry(id = "g2", title = "Summer Pockets", status = GameStatus.CLEARED, updatedAt = 2000L))
        )
        val syncB = service.sync(settings, deviceB, WebDavSyncMode.SMART_MERGE).getOrThrow()
        assertEquals(2, syncB.mergedPayload.games.size)
        assertEquals(1, syncB.addedFromRemote)
        assertTrue(syncB.pushedToRemote)
        assertEquals("ultra-secret-password", syncB.mergedPayload.settings.webDavPassword)
    }
}
