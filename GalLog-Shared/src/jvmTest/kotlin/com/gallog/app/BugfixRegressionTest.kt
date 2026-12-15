package com.gallog.app

import com.gallog.app.data.BackupPayload
import com.gallog.app.data.CharacterCategory
import com.gallog.app.data.CharacterRoute
import com.gallog.app.data.GameDomainLogic
import com.gallog.app.data.GameEntry
import com.gallog.app.data.GameStatus
import com.gallog.app.data.LocalRepository
import com.gallog.app.data.PlaySession
import com.gallog.app.data.RouteStatus
import com.gallog.app.data.WebDavSyncMerger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.regex.Pattern

class BugfixRegressionTest {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    /**
     * Android ART uses ICU regex (`URegex`), which strictly rejects unescaped literal `]`, `{`, and `}`
     * outside character classes and valid `{m,n}` quantifiers — whereas OpenJDK JVM tolerates them.
     * This regression test scans EVERY production Kotlin file in the repository to prevent Android
     * `PatternSyntaxException: Syntax error in regexp pattern near index ...` from ever recurring.
     */
    @Test
    fun allProductionRegexPatterns_strictlyComplyWithAndroidIcuGrammar() {
        val repoRoot = findRepoRoot()
        val sourceRoots = listOf(
            File(repoRoot, "GalLog-Shared/src/commonMain"),
            File(repoRoot, "GalLog-Shared/src/jvmMain"),
            File(repoRoot, "GalLog-Android/app/src/main"),
            File(repoRoot, "GalLog-Windows/src/main")
        ).filter { it.isDirectory }
        assertTrue("Expected at least GalLog-Shared source root to exist", sourceRoots.isNotEmpty())

        val regexCallFinder = Pattern.compile("""Regex\(\s*"((?:\\.|[^"\\])*)"\s*(?:,|\))""")
        var checkedPatterns = 0
        val violations = mutableListOf<String>()

        for (root in sourceRoots) {
            root.walkTopDown()
                .filter { it.isFile && it.extension == "kt" }
                .forEach { file ->
                    val lines = file.readLines(Charsets.UTF_8)
                    lines.forEachIndexed { lineIdx, line ->
                        val matcher = regexCallFinder.matcher(line)
                        while (matcher.find()) {
                            val rawKotlinLiteral = matcher.group(1)
                            val patternStr = unescapeKotlinString(rawKotlinLiteral)
                            checkedPatterns++

                            // 1. Must compile on JVM
                            try {
                                Pattern.compile(patternStr)
                            } catch (e: Exception) {
                                violations.add("${file.name}:${lineIdx + 1} JVM compile error: ${e.message} -> $patternStr")
                                continue
                            }

                            // 2. Must pass strict Android ICU grammar rules
                            val icuError = findAndroidIcuSyntaxViolation(patternStr)
                            if (icuError != null) {
                                violations.add("${file.name}:${lineIdx + 1} Android ICU error ($icuError) -> $patternStr")
                            }
                        }
                    }
                }
        }

        assertTrue("Expected to audit at least 20 regex patterns, audited $checkedPatterns", checkedPatterns >= 20)
        assertTrue(
            "Found Android ICU regex syntax violations:\n${violations.joinToString("\n")}",
            violations.isEmpty()
        )
    }

    @Test
    fun mergeEnrichmentPreservingUserEdits_preservesConcurrentUserProgressAndBindings() {
        val latestLocal = GameEntry(
            id = "g-1",
            title = "千恋*万花",
            coverUrl = "",
            brand = "Yuzusoft",
            status = GameStatus.PLAYING,
            rating = 9.2f,
            playHours = 14.5f,
            review = "刚刚写完的实时评价",
            executablePath = "D:\\Games\\Senren\\senren.exe",
            processName = "senren.exe",
            playSessions = listOf(
                PlaySession(id = "s-1", date = "2026-12-15", startedAt = 1000L, endedAt = 4600L, durationSeconds = 3600L)
            ),
            characters = listOf(
                CharacterRoute(
                    id = "c-1",
                    name = "丛雨",
                    status = RouteStatus.CLEARED,
                    isFavorite = true,
                    clearedDate = "2026-12-15",
                    note = "刚推完线！"
                )
            )
        )
        val enrichedFromNetwork = GameEntry(
            id = "g-1",
            title = "千恋*万花",
            coverUrl = "https://t.vndb.org/cv/46/80746.jpg",
            screenshots = listOf("https://t.vndb.org/sf/39/96739.jpg"),
            isAdult = true,
            brand = "Yuzusoft",
            writers = listOf("天宫りつ", "濑尾顺"),
            artists = listOf("むりりん", "こぶいち"),
            status = GameStatus.PLAYING,
            rating = 0f,
            playHours = 10.0f, // Stale snapshot value before enrichment finished
            review = "",
            executablePath = "",
            characters = listOf(
                CharacterRoute(
                    id = "c-1",
                    name = "丛雨",
                    avatarUrl = "https://t.vndb.org/ch/06/95006.jpg",
                    status = RouteStatus.IN_PROGRESS, // Stale snapshot status
                    isFavorite = false
                ),
                CharacterRoute(
                    id = "c-2",
                    name = "朝武芳乃",
                    avatarUrl = "https://t.vndb.org/ch/07/95007.jpg"
                )
            )
        )

        val merged = GameDomainLogic.mergeEnrichmentPreservingUserEdits(
            latest = latestLocal,
            enriched = enrichedFromNetwork,
            nowMs = 9999L
        )

        // Newly fetched metadata applied
        assertEquals("https://t.vndb.org/cv/46/80746.jpg", merged.coverUrl)
        assertEquals(listOf("天宫りつ", "濑尾顺"), merged.writers)
        assertEquals(listOf("むりりん", "こぶいち"), merged.artists)
        assertEquals(2, merged.characters.size)
        // Concurrent user edits 100% preserved
        assertEquals(9.2f, merged.rating, 0.001f)
        assertEquals(14.5f, merged.playHours, 0.001f)
        assertEquals("刚刚写完的实时评价", merged.review)
        assertEquals("D:\\Games\\Senren\\senren.exe", merged.executablePath)
        assertEquals(1, merged.playSessions.size)
        val murasame = merged.characters.first { it.id == "c-1" }
        assertEquals(RouteStatus.CLEARED, murasame.status)
        assertTrue(murasame.isFavorite)
        assertEquals("刚推完线！", murasame.note)
        assertEquals("https://t.vndb.org/ch/06/95006.jpg", murasame.avatarUrl)
    }

    @Test
    fun sampleGames_haveDeterministicIdsAndHistoricalTimestamp_preventingWebDavDuplicates() {
        val repoA = LocalRepository(tempFolder.newFolder("devA"))
        val repoB = LocalRepository(tempFolder.newFolder("devB"))

        val stateA = repoA.loadState()
        val stateB = repoB.loadState()

        assertEquals(listOf("sample-aokana", "sample-senren-banka", "sample-summer-pockets"), stateA.games.map { it.id })
        assertEquals(stateA.games.map { it.id }, stateB.games.map { it.id })
        assertTrue(stateA.games.all { it.updatedAt == LocalRepository.SAMPLE_DEFAULT_UPDATED_AT })

        // Device A deleted all sample games at a newer timestamp and added a real game
        val now = LocalRepository.SAMPLE_DEFAULT_UPDATED_AT + 10_000_000L
        val remoteCloud = BackupPayload(
            version = 1,
            exportedAt = "2026-12-15",
            games = listOf(GameEntry(id = "real-1", title = "白色相簿2", updatedAt = now)),
            deletedGameIds = stateA.games.associate { it.id to now }
        )

        // Fresh Device B merges against remoteCloud -> tombstones win, zero sample duplicates resurrected
        val outcome = WebDavSyncMerger.merge(local = stateB, remote = remoteCloud, nowMs = now + 1000L)
        assertEquals(listOf("real-1"), outcome.mergedPayload.games.map { it.id })
    }

    @Test
    fun exportCsv_usesPlayableRouteCountNotTotalCharacterCount() {
        val repo = LocalRepository(tempFolder.newFolder("csv-routes"))
        val game = GameEntry(
            title = "三层角色测试",
            characters = listOf(
                CharacterRoute(name = "女主A", category = CharacterCategory.ROUTE, status = RouteStatus.CLEARED),
                CharacterRoute(name = "主角", category = CharacterCategory.PROTAGONIST),
                CharacterRoute(name = "配角1", category = CharacterCategory.NON_ROUTE),
                CharacterRoute(name = "配角2", category = CharacterCategory.NON_ROUTE)
            )
        )
        val csv = repo.exportCsv(listOf(game))
        val dataLine = csv.lines().drop(1).first { it.isNotBlank() }
        assertTrue("Expected cleared/total routes to be \"1\",\"1\" in CSV line: $dataLine", dataLine.contains(",\"1\",\"1\","))
    }

    private fun findRepoRoot(): File {
        var dir: File? = File(System.getProperty("user.dir")).canonicalFile
        while (dir != null) {
            if (File(dir, "GalLog-Shared").isDirectory) return dir
            dir = dir.parentFile
        }
        return File(System.getProperty("user.dir")).canonicalFile
    }

    private fun unescapeKotlinString(raw: String): String {
        val sb = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            val ch = raw[i]
            if (ch == '\\' && i + 1 < raw.length) {
                when (val next = raw[i + 1]) {
                    '\\' -> sb.append('\\')
                    '"' -> sb.append('"')
                    'n' -> sb.append('\n')
                    'r' -> sb.append('\r')
                    't' -> sb.append('\t')
                    '$' -> sb.append('$')
                    else -> {
                        sb.append('\\')
                        sb.append(next)
                    }
                }
                i += 2
            } else {
                sb.append(ch)
                i++
            }
        }
        return sb.toString()
    }

    /**
     * Checks strict Android ICU URegex syntax rules:
     * - No unescaped `]` outside character classes
     * - No unescaped `{` or `}` outside character classes unless forming a valid `{m}`, `{m,}`, `{m,n}` quantifier
     */
    private fun findAndroidIcuSyntaxViolation(pattern: String): String? {
        var inCharClass = false
        var i = 0
        while (i < pattern.length) {
            val ch = pattern[i]
            if (ch == '\\') {
                i += 2
                continue
            }
            if (inCharClass) {
                if (ch == ']') {
                    inCharClass = false
                }
                i++
                continue
            }
            when (ch) {
                '[' -> {
                    inCharClass = true
                    // Handle leading `]` or `^]` inside character class
                    if (i + 1 < pattern.length && pattern[i + 1] == '^') i++
                    if (i + 1 < pattern.length && pattern[i + 1] == ']') i++
                }
                ']' -> return "unescaped literal ']' at index $i"
                '{' -> {
                    val close = pattern.indexOf('}', i + 1)
                    if (close == -1) return "unescaped '{' without closing '}' at index $i"
                    val inside = pattern.substring(i + 1, close)
                    if (!inside.matches(Regex("^\\d+(?:,\\d*)?$"))) {
                        return "unescaped non-quantifier '{$inside}' at index $i"
                    }
                    i = close
                }
                '}' -> return "unescaped literal '}' at index $i"
            }
            i++
        }
        return null
    }
}
