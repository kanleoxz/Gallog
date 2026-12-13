package com.gallog.app

import com.gallog.app.data.AppSettings
import com.gallog.app.data.BackupPayload
import com.gallog.app.data.CharacterRoute
import com.gallog.app.data.GameEntry
import com.gallog.app.data.GameStatus
import com.gallog.app.data.LocalRepository
import com.gallog.app.data.RouteStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LocalRepositoryTest {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    @Test
    fun loadState_createsInitialSampleGamesAndPersistsRoundTrip() {
        val dir = tempFolder.newFolder("db")
        val repo = LocalRepository(dir)

        val initial = repo.loadState()
        assertEquals(3, initial.games.size)
        assertTrue(initial.games.all { it.characters.size >= 14 })
        assertTrue(initial.games.all { it.screenshots.size >= 4 && it.screenshots.all { s -> s.startsWith("https://t.vndb.org/") } })
        assertEquals(true, initial.games[0].isAdult)
        assertEquals(true, initial.games[1].isAdult)
        assertEquals(false, initial.games[2].isAdult)
        assertTrue(initial.games.all { it.coverUrl.startsWith("https://t.vndb.org/") })
        assertTrue(initial.games.flatMap { it.characters }.all { it.avatarUrl.startsWith("https://t.vndb.org/") })
        assertTrue(repo.todayString().matches(Regex("\\d{4}-\\d{2}-\\d{2}")))

        val custom = initial.copy(
            settings = AppSettings(darkTheme = true, playerNickname = "TestPlayer"),
            games = listOf(
                GameEntry(
                    id = "custom-1",
                    title = "测试游戏",
                    status = GameStatus.PLAYING,
                    rating = 9.0f
                )
            )
        )
        repo.saveState(custom)

        val reloaded = repo.loadState()
        assertEquals("TestPlayer", reloaded.settings.playerNickname)
        assertTrue(reloaded.settings.darkTheme)
        assertEquals(1, reloaded.games.size)
        assertEquals("测试游戏", reloaded.games.first().title)
    }

    @Test
    fun parseBackup_rejectsInvalidPayloadsAndAcceptsValid() {
        val repo = LocalRepository(tempFolder.newFolder("backup"))
        val validPayload = BackupPayload(
            version = 1,
            exportedAt = "2026-12-09 18:00:00",
            games = listOf(GameEntry(id = "g1", title = "Valid Game"))
        )
        val raw = repo.serializeBackup(validPayload)
        val parsed = repo.parseBackup(raw)
        assertEquals(1, parsed.games.size)
        assertEquals("Valid Game", parsed.games.first().title)

        // UTF-8 BOM prefixed JSON (e.g. saved by Windows Notepad) must also parse cleanly
        val bomParsed = repo.parseBackup("\uFEFF$raw")
        assertEquals(1, bomParsed.games.size)
        assertEquals("Valid Game", bomParsed.games.first().title)

        val invalidInputs = listOf("", "{}", """{"settings":{}}""", """{"games":"not-array"}""", "{broken")
        for (bad in invalidInputs) {
            var threw = false
            try {
                repo.parseBackup(bad)
            } catch (_: Exception) {
                threw = true
            }
            assertTrue("Expected failure for input: $bad", threw)
        }
    }

    @Test
    fun exportCsv_includesBomEscapesQuotesAndStripsNewlines() {
        val repo = LocalRepository(tempFolder.newFolder("csv"))
        val csv = repo.exportCsv(
            listOf(
                GameEntry(
                    title = "含\"引号\"的作品",
                    brand = "Key",
                    status = GameStatus.CLEARED,
                    rating = 9.5f,
                    playHours = 12.5f,
                    review = "第一行\r\n第二行\n第三行",
                    characters = listOf(
                        CharacterRoute(name = "女主", status = RouteStatus.CLEARED)
                    )
                )
            )
        )
        assertTrue(csv.startsWith("\uFEFF"))
        assertTrue(csv.contains("\"含\"\"引号\"\"的作品\""))
        assertTrue(csv.contains("\"9.5\""))
        assertTrue(csv.contains("\"第一行 第二行 第三行\""))
    }

    @Test
    fun loadState_autoRepairsLegacyBrokenSampleUrlsAndBlankCharacterAvatars() {
        val dir = tempFolder.newFolder("migrate")
        val repo = LocalRepository(dir)
        val brokenPayload = BackupPayload(
            version = 1,
            exportedAt = "2026-12-09",
            games = listOf(
                GameEntry(
                    id = "legacy-1",
                    title = "千恋*万花",
                    coverUrl = "https://lain.bgm.tv/pic/cover/l/9e/51/173517_8M77d.jpg",
                    playHours = 25.0f,
                    review = "用户自定义评价必须保留",
                    characters = listOf(
                        CharacterRoute(name = "丛雨", avatarUrl = "", note = "保留备注")
                    )
                )
            )
        )
        repo.saveState(brokenPayload)

        val migrated = repo.loadState()
        val game = migrated.games.first()
        assertEquals("https://t.vndb.org/cv/46/80746.jpg", game.coverUrl)
        assertEquals(25.0f, game.playHours, 0.001f)
        assertEquals("用户自定义评价必须保留", game.review)
        assertEquals("https://t.vndb.org/ch/06/95006.jpg", game.characters.first().avatarUrl)
        assertEquals("保留备注", game.characters.first().note)
    }

    @Test
    fun loadState_autoExpandsLegacyFourCharacterSampleCastWhilePreservingProgress() {
        val dir = tempFolder.newFolder("migrate-cast")
        val repo = LocalRepository(dir)
        val legacySample = BackupPayload(
            version = 1,
            exportedAt = "2026-12-10",
            games = listOf(
                GameEntry(
                    id = "sample-senren",
                    title = "千恋*万花",
                    coverUrl = "https://t.vndb.org/cv/46/80746.jpg",
                    sourceName = "示例数据",
                    characters = listOf(
                        CharacterRoute(
                            name = "丛雨",
                            avatarUrl = "https://t.vndb.org/ch/06/95006.jpg",
                            status = RouteStatus.CLEARED,
                            isFavorite = true,
                            note = "最喜欢的角色"
                        ),
                        CharacterRoute(name = "朝武芳乃", avatarUrl = "https://t.vndb.org/ch/07/95007.jpg"),
                        CharacterRoute(name = "常陆茉子", avatarUrl = "https://t.vndb.org/ch/02/95002.jpg"),
                        CharacterRoute(name = "蕾娜·列支敦瑙尔", avatarUrl = "https://t.vndb.org/ch/04/95004.jpg")
                    )
                )
            )
        )
        repo.saveState(legacySample)

        val migrated = repo.loadState()
        val game = migrated.games.first()
        assertEquals(14, game.characters.size)
        val murasame = game.characters.first { it.name == "丛雨" }
        assertEquals(RouteStatus.CLEARED, murasame.status)
        assertTrue(murasame.isFavorite)
        assertEquals("最喜欢的角色", murasame.note)
        assertTrue(game.characters.any { it.name == "鞍马小春" })
        assertTrue(game.characters.any { it.name == "马庭芦花" })
    }
}
