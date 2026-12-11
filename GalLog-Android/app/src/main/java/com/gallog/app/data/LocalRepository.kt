package com.gallog.app.data

import android.content.Context
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class LocalRepository(private val storageDir: File) {

    constructor(context: Context) : this(context.filesDir)

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val dbFile: File
        get() = File(storageDir, "gallog_database_v1.json")

    private val legacyBrokenCoverUrls = setOf(
        "https://lain.bgm.tv/pic/cover/l/83/47/104468_52A4h.jpg",
        "https://lain.bgm.tv/pic/cover/l/9e/51/173517_8M77d.jpg",
        "https://lain.bgm.tv/pic/cover/l/4c/e2/295957_84R70.jpg"
    )

    @Synchronized
    fun loadState(): BackupPayload {
        if (!dbFile.exists()) {
            val initial = BackupPayload(
                version = 1,
                exportedAt = todayString(),
                settings = AppSettings(),
                games = createSampleGames()
            )
            saveState(initial)
            return initial
        }
        return try {
            val raw = dbFile.readText(Charsets.UTF_8)
            val decoded = json.decodeFromString<BackupPayload>(raw)
            val (repaired, changed) = repairLegacySampleArtwork(decoded)
            if (changed) {
                saveState(repaired)
            }
            repaired
        } catch (_: Exception) {
            BackupPayload(version = 1, exportedAt = todayString(), games = emptyList())
        }
    }

    /**
     * Automatically migrates existing installs whose sample games still contain legacy broken 404 cover URLs
     * or empty character portrait URLs, without touching user-customized progress or notes.
     */
    private fun repairLegacySampleArtwork(payload: BackupPayload): Pair<BackupPayload, Boolean> {
        val sampleByTitle = createSampleGames().associateBy { it.title }
        var changed = false

        val repairedGames = payload.games.map { game ->
            val ref = sampleByTitle[game.title]
            if (ref == null) {
                game
            } else {
                val needsCoverFix = game.coverUrl.isBlank() || game.coverUrl in legacyBrokenCoverUrls
                val newCover = if (needsCoverFix) {
                    changed = true
                    ref.coverUrl
                } else {
                    game.coverUrl
                }

                val refCharAvatars = ref.characters.associate { it.name to it.avatarUrl }
                val newChars = game.characters.map { ch ->
                    val refAvatar = refCharAvatars[ch.name]
                    if (ch.avatarUrl.isBlank() && !refAvatar.isNullOrBlank()) {
                        changed = true
                        ch.copy(avatarUrl = refAvatar)
                    } else {
                        ch
                    }
                }

                if (newCover != game.coverUrl || newChars != game.characters) {
                    game.copy(coverUrl = newCover, characters = newChars)
                } else {
                    game
                }
            }
        }

        return if (changed) payload.copy(games = repairedGames) to true else payload to false
    }

    @Synchronized
    fun saveState(payload: BackupPayload) {
        storageDir.mkdirs()
        val tempFile = File(storageDir, "gallog_database_v1.tmp")
        val content = json.encodeToString(payload.copy(exportedAt = todayString()))
        tempFile.writeText(content, Charsets.UTF_8)
        if (dbFile.exists()) {
            dbFile.delete()
        }
        if (!tempFile.renameTo(dbFile)) {
            tempFile.copyTo(dbFile, overwrite = true)
            tempFile.delete()
        }
    }

    fun serializeBackup(payload: BackupPayload): String {
        return json.encodeToString(payload.copy(exportedAt = timestampString()))
    }

    fun parseBackup(rawJson: String): BackupPayload {
        val trimmed = rawJson.removePrefix("\uFEFF").trim()
        if (trimmed.isEmpty()) {
            throw IllegalArgumentException("备份文件内容为空")
        }
        val element = json.parseToJsonElement(trimmed)
        if (element !is JsonObject || element["games"] !is JsonArray) {
            throw IllegalArgumentException("无效的 GalLog 备份格式：缺少 games 列表")
        }
        return json.decodeFromString<BackupPayload>(trimmed)
    }

    fun exportCsv(games: List<GameEntry>): String {
        val sb = StringBuilder()
        sb.append('\uFEFF') // UTF-8 BOM for Excel compatibility
        sb.appendLine("游戏名称,原名,开发社团,发售日期,状态,综合评分,剧情,画风,音乐,人设,游玩时长(h),已通线路,总线路数,标签,通关日期,数据来源,个人评价")
        for (g in games) {
            val row = listOf(
                g.title,
                g.originalTitle,
                g.brand,
                g.releaseDate,
                g.status.label,
                if (g.rating > 0f) String.format(Locale.US, "%.1f", g.rating) else "",
                String.format(Locale.US, "%.1f", g.dimensions.story),
                String.format(Locale.US, "%.1f", g.dimensions.art),
                String.format(Locale.US, "%.1f", g.dimensions.music),
                String.format(Locale.US, "%.1f", g.dimensions.character),
                String.format(Locale.US, "%.1f", g.playHours),
                g.clearedRouteCount.toString(),
                g.characters.size.toString(),
                g.tags.joinToString("/"),
                g.finishDate,
                g.sourceName,
                g.review.replace(Regex("[\\r\\n]+"), " ").trim()
            ).joinToString(",") { cell ->
                "\"${cell.replace("\"", "\"\"")}\""
            }
            sb.appendLine(row)
        }
        return sb.toString()
    }

    fun todayString(): String {
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    }

    fun timestampString(): String {
        return SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
    }

    fun createSampleGamesList(): List<GameEntry> = createSampleGames()

    private fun createSampleGames(): List<GameEntry> {
        return listOf(
            GameEntry(
                title = "苍之彼方的四重奏",
                originalTitle = "蒼の彼方のフォーリズム",
                coverUrl = "https://t.vndb.org/cv/55/79855.jpg",
                brand = "sprite",
                releaseDate = "2014-11-28",
                summary = "在人类可以自由翱翔于天空的群岛世界，少年日向晶也与少女们围绕天空竞技「Flying Circus」展开的热血与青春物语。",
                tags = listOf("热血", "青春", "校园", "纯爱"),
                status = GameStatus.ALL_CLEAR,
                rating = 9.5f,
                dimensions = DimensionRatings(story = 9.5f, art = 9.5f, music = 9.8f, character = 9.6f),
                playHours = 42.5f,
                review = "四条线各有闪光点，美咲线的心理描写与真白线的温柔治愈都让人印象深刻，FC 比赛演出堪称一绝！",
                startDate = "2026-08-12",
                finishDate = "2026-09-03",
                sourceName = "示例数据",
                characters = listOf(
                    CharacterRoute(
                        name = "仓科明日香",
                        originalName = "倉科 明日香",
                        avatarUrl = "https://t.vndb.org/ch/12/28112.jpg",
                        cv = "泽田夏",
                        role = "女主角",
                        description = "转学到久奈浜学院的元气少女，拥有极高的 FC 天赋与永不放弃的热情。",
                        status = RouteStatus.CLEARED,
                        clearedDate = "2026-08-18",
                        note = "王道热血的极致，结局太燃了！"
                    ),
                    CharacterRoute(
                        name = "鸢泽美咲",
                        originalName = "鳶沢 みさき",
                        avatarUrl = "https://t.vndb.org/ch/13/28113.jpg",
                        cv = "绀野由梨",
                        role = "女主角",
                        description = "随性自由却天赋异禀的天才少女，最喜欢乌冬面。",
                        status = RouteStatus.CLEARED,
                        isFavorite = true,
                        clearedDate = "2026-08-25",
                        note = "内心挣扎刻画最细腻的一条线。"
                    ),
                    CharacterRoute(
                        name = "有坂真白",
                        originalName = "有坂 真白",
                        avatarUrl = "https://t.vndb.org/ch/14/28114.jpg",
                        cv = "濑良美都",
                        role = "女主角",
                        description = "仰慕美咲的傲娇学妹，家里的乌冬面店是大家的聚集地。",
                        status = RouteStatus.CLEARED,
                        isFavorite = true,
                        clearedDate = "2026-08-29",
                        note = "傲娇又笨拙的温柔，真白线甜度满分！"
                    ),
                    CharacterRoute(
                        name = "市之濑莉佳",
                        originalName = "市ノ瀬 莉佳",
                        avatarUrl = "https://t.vndb.org/ch/15/28115.jpg",
                        cv = "三代真子",
                        role = "女主角",
                        description = "高藤学园的优等生，住在晶也隔壁的认真少女。",
                        status = RouteStatus.CLEARED,
                        clearedDate = "2026-09-03",
                        note = "反差萌很可爱，感情推进非常自然。"
                    )
                )
            ),
            GameEntry(
                title = "千恋*万花",
                originalTitle = "千恋＊万花",
                coverUrl = "https://t.vndb.org/cv/46/80746.jpg",
                brand = "Yuzusoft (柚子社)",
                releaseDate = "2016-07-29",
                summary = "在深山温泉乡「穗织」，主人公有地将臣因拔出神刀「丛雨丸」而被迫迎娶巫女朝武芳乃，由此展开的奇幻恋爱日常。",
                tags = listOf("废萌", "纯爱", "和风", "柚子社"),
                status = GameStatus.PLAYING,
                rating = 8.5f,
                dimensions = DimensionRatings(story = 7.8f, art = 9.5f, music = 8.5f, character = 9.2f),
                playHours = 18.0f,
                review = "日常轻松愉快，立绘与表情差分极度精致，非常适合下班后放松推图。",
                startDate = "2026-11-15",
                sourceName = "示例数据",
                characters = listOf(
                    CharacterRoute(
                        name = "丛雨",
                        originalName = "ムラサメ",
                        avatarUrl = "https://t.vndb.org/ch/06/95006.jpg",
                        cv = "佐藤美柑",
                        role = "女主角",
                        description = "寄宿在神刀丛雨丸中的刀灵，平时元气活泼，偶尔露出寂寞的一面。",
                        status = RouteStatus.CLEARED,
                        isFavorite = true,
                        clearedDate = "2026-11-22",
                        note = "丛雨丸天下第一！"
                    ),
                    CharacterRoute(
                        name = "朝武芳乃",
                        originalName = "朝武 芳乃",
                        avatarUrl = "https://t.vndb.org/ch/07/95007.jpg",
                        cv = "遥空",
                        role = "女主角",
                        description = "穗织的巫女姬，性格认真端庄却不擅长应付突发的浪漫展开。",
                        status = RouteStatus.IN_PROGRESS,
                        note = "正在推进中，后半段剧情展开很有趣。"
                    ),
                    CharacterRoute(
                        name = "常陆茉子",
                        originalName = "常陸 茉子",
                        avatarUrl = "https://t.vndb.org/ch/02/95002.jpg",
                        cv = "小鸟居夕花",
                        role = "女主角",
                        description = "守护芳乃的忍者少女，身手敏捷但其实很怕鬼。",
                        status = RouteStatus.NOT_STARTED
                    ),
                    CharacterRoute(
                        name = "蕾娜·列支敦瑙尔",
                        originalName = "レナ・リヒテナウアー",
                        avatarUrl = "https://t.vndb.org/ch/04/95004.jpg",
                        cv = "泽泽砂羽",
                        role = "女主角",
                        description = "从异国来穗织游学的开朗留学生。",
                        status = RouteStatus.NOT_STARTED
                    )
                )
            ),
            GameEntry(
                title = "Summer Pockets REFLECTION BLUE",
                originalTitle = "Summer Pockets REFLECTION BLUE",
                coverUrl = "https://t.vndb.org/cv/08/75908.jpg",
                brand = "Key",
                releaseDate = "2020-06-26",
                summary = "在濑户内海的离岛「鸟白岛」，为了整理祖母遗物而来的鹰原羽依里，度过了一个永生难忘的盛夏。",
                tags = listOf("催泪", "夏日", "剧情作", "Key社"),
                status = GameStatus.CLEARED,
                rating = 9.0f,
                dimensions = DimensionRatings(story = 9.4f, art = 9.0f, music = 9.6f, character = 9.0f),
                playHours = 36.0f,
                review = "Key 社最棒的夏日情书，ALKA 和 Pocket 线直接破防，BGM 一响起就想回到鸟白岛。",
                startDate = "2026-10-01",
                finishDate = "2026-10-28",
                sourceName = "示例数据",
                characters = listOf(
                    CharacterRoute(
                        name = "鸣濑白羽",
                        originalName = "鳴瀬 しろは",
                        avatarUrl = "https://t.vndb.org/ch/37/82437.jpg",
                        cv = "小原好美",
                        role = "女主角",
                        description = "忘记了暑假该如何度过的孤高少女。",
                        status = RouteStatus.CLEARED,
                        isFavorite = true,
                        clearedDate = "2026-10-10"
                    ),
                    CharacterRoute(
                        name = "空门苍",
                        originalName = "空門 蒼",
                        avatarUrl = "https://t.vndb.org/ch/38/82438.jpg",
                        cv = "高森奈津美",
                        role = "女主角",
                        description = "追寻岛上传承的七影蝶的少女。",
                        status = RouteStatus.CLEARED,
                        clearedDate = "2026-10-16"
                    ),
                    CharacterRoute(
                        name = "久岛鸥",
                        originalName = "久島 鴎",
                        avatarUrl = "https://t.vndb.org/ch/36/82436.jpg",
                        cv = "岭内智美",
                        role = "女主角",
                        description = "拉着行李箱寻找海盗船的不可思议少女。",
                        status = RouteStatus.IN_PROGRESS,
                        note = "准备开启真结局前再重温一遍海盗船路线。"
                    ),
                    CharacterRoute(
                        name = "加藤羽未 / ALKA",
                        originalName = "加藤 うみ",
                        avatarUrl = "https://t.vndb.org/ch/68/82268.jpg",
                        cv = "田中爱美",
                        role = "核心线",
                        description = "为了守护盛夏记忆而跨越时光的少女。",
                        status = RouteStatus.CLEARED,
                        clearedDate = "2026-10-28",
                        note = "炒饭那段直接泪崩。"
                    )
                )
            )
        )
    }
}
