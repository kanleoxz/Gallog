package com.gallog.app.data

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class LocalRepository(private val storageDir: File) {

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
     * Automatically migrates existing installs whose sample games still contain legacy broken 404 cover URLs,
     * empty character portrait URLs, or the legacy 4-character truncated cast, without touching user progress or notes.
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

                val refCharsByName = ref.characters.associateBy { it.name }
                var newChars = game.characters.map { ch ->
                    val refCh = refCharsByName[ch.name]
                    if (refCh != null) {
                        val updatedAvatar = if (ch.avatarUrl.isBlank() && refCh.avatarUrl.isNotBlank()) {
                            changed = true
                            refCh.avatarUrl
                        } else {
                            ch.avatarUrl
                        }
                        val updatedCategory = if (ch.category == null && refCh.category != null) {
                            changed = true
                            refCh.category
                        } else {
                            ch.category
                        }
                        if (updatedAvatar != ch.avatarUrl || updatedCategory != ch.category) {
                            ch.copy(avatarUrl = updatedAvatar, category = updatedCategory)
                        } else {
                            ch
                        }
                    } else {
                        ch
                    }
                }

                // Expand legacy 4-character sample games to the full cast once while preserving user progress
                if (game.sourceName == "示例数据" && newChars.size <= 4 && ref.characters.size > newChars.size) {
                    val existingNames = newChars.map { it.name }.toSet()
                    val existingOriginals = newChars.map { it.originalName }.filter { it.isNotBlank() }.toSet()
                    val missing = ref.characters.filter { refChar ->
                        refChar.name !in existingNames &&
                            (refChar.originalName.isBlank() || refChar.originalName !in existingOriginals)
                    }.map { it.copy(status = RouteStatus.NOT_STARTED, isFavorite = false, clearedDate = "", note = "") }
                    if (missing.isNotEmpty()) {
                        changed = true
                        newChars = newChars + missing
                    }
                }

                val sortedChars = GameDomainLogic.sortCharactersByCategory(newChars)
                if (sortedChars != newChars) {
                    changed = true
                    newChars = sortedChars
                }

                val newShots = if (game.screenshots.isEmpty() && ref.screenshots.isNotEmpty()) {
                    changed = true
                    ref.screenshots
                } else {
                    game.screenshots
                }
                val newIsAdult = if (game.isAdult == null && ref.isAdult != null) {
                    changed = true
                    ref.isAdult
                } else {
                    game.isAdult
                }
                val newWriters = if (game.writers.isEmpty() && ref.writers.isNotEmpty()) {
                    changed = true
                    ref.writers
                } else {
                    game.writers
                }
                val newArtists = if (game.artists.isEmpty() && ref.artists.isNotEmpty()) {
                    changed = true
                    ref.artists
                } else {
                    game.artists
                }

                if (newCover != game.coverUrl ||
                    newChars != game.characters ||
                    newShots != game.screenshots ||
                    newIsAdult != game.isAdult ||
                    newWriters != game.writers ||
                    newArtists != game.artists
                ) {
                    game.copy(
                        coverUrl = newCover,
                        screenshots = newShots,
                        isAdult = newIsAdult,
                        writers = newWriters,
                        artists = newArtists,
                        characters = newChars
                    )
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
        try {
            Files.move(
                tempFile.toPath(),
                dbFile.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE
            )
        } catch (_: Exception) {
            try {
                Files.move(tempFile.toPath(), dbFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
            } catch (_: Exception) {
                tempFile.copyTo(dbFile, overwrite = true)
                tempFile.delete()
            }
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
        sb.appendLine("游戏名称,原名,开发社团,剧本家,画师,发售日期,状态,综合评分,剧情,画风,音乐,人设,游玩时长(h),已通线路,总线路数,标签,通关日期,数据来源,个人评价")
        for (g in games) {
            val row = listOf(
                g.title,
                g.originalTitle,
                g.brand,
                g.writers.joinToString("/"),
                g.artists.joinToString("/"),
                g.releaseDate,
                g.status.label,
                if (g.rating > 0f) String.format(Locale.US, "%.1f", g.rating) else "",
                String.format(Locale.US, "%.1f", g.dimensions.story),
                String.format(Locale.US, "%.1f", g.dimensions.art),
                String.format(Locale.US, "%.1f", g.dimensions.music),
                String.format(Locale.US, "%.1f", g.dimensions.character),
                String.format(Locale.US, "%.1f", g.playHours),
                g.clearedRouteCount.toString(),
                g.routeCharacters.size.toString(),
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

    fun createSampleGamesList(updatedAtMs: Long = SAMPLE_DEFAULT_UPDATED_AT): List<GameEntry> =
        createSampleGames(updatedAtMs)

    companion object {
        /**
         * Fixed historical timestamp for initial sample entries so fresh installs on a second device
         * never override edits or resurrect deleted sample games during WebDAV two-way sync.
         */
        const val SAMPLE_DEFAULT_UPDATED_AT: Long = 1_700_000_000_000L
    }

    private fun createSampleGames(updatedAtMs: Long = SAMPLE_DEFAULT_UPDATED_AT): List<GameEntry> {
        val rawSamples = listOf(
            "sample-aokana" to GameEntry(
                title = "苍之彼方的四重奏",
                originalTitle = "蒼の彼方のフォーリズム / Aokana - Four Rhythms Across the Blue",
                coverUrl = "https://t.vndb.org/cv/55/79855.jpg",
                screenshots = listOf(
                    "https://t.vndb.org/sf/18/149418.jpg",
                    "https://t.vndb.org/sf/19/149419.jpg",
                    "https://t.vndb.org/sf/20/149420.jpg",
                    "https://t.vndb.org/sf/21/149421.jpg"
                ),
                isAdult = true,
                brand = "sprite",
                writers = listOf("木绪なち", "渡边僚一", "陆奥龙介"),
                artists = listOf("铃森"),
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
                        originalName = "倉科 明日香 / Kurashina Asuka",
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
                        originalName = "鳶沢 みさき / Tobisawa Misaki",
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
                        originalName = "有坂 真白 / Arisaka Mashiro",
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
                        originalName = "市ノ瀬 莉佳 / Ichinose Rika",
                        avatarUrl = "https://t.vndb.org/ch/15/28115.jpg",
                        cv = "三代真子",
                        role = "女主角",
                        description = "高藤学园的优等生，住在晶也隔壁的认真少女。",
                        status = RouteStatus.CLEARED,
                        clearedDate = "2026-09-03",
                        note = "反差萌很可爱，感情推进非常自然。"
                    ),
                    CharacterRoute(
                        name = "日向晶也",
                        originalName = "日向 晶也",
                        avatarUrl = "https://t.vndb.org/ch/16/28116.jpg",
                        role = "主人公",
                        description = "曾被誉为 FC 未来之星，如今担任久奈浜学院 FC 部教练的本作主人公。"
                    ),
                    CharacterRoute(
                        name = "乾沙希",
                        originalName = "乾 沙希",
                        avatarUrl = "https://t.vndb.org/ch/18/28118.jpg",
                        cv = "鸟居花音",
                        role = "重要角色",
                        description = "海陵学园的冷峻王牌选手，与伊莉娜一同贯彻高效制胜的飞行风格。"
                    ),
                    CharacterRoute(
                        name = "青柳窗果",
                        originalName = "青柳 窓果",
                        avatarUrl = "https://t.vndb.org/ch/20/28120.jpg",
                        cv = "铃田美夜子",
                        role = "配角",
                        description = "久奈浜学院 FC 部的经理，性格爽朗可靠，默默守护着社团成员。"
                    ),
                    CharacterRoute(
                        name = "各务葵",
                        originalName = "各務 葵",
                        avatarUrl = "https://t.vndb.org/ch/19/28119.jpg",
                        cv = "绪方惠美",
                        role = "配角",
                        description = "久奈浜学院 FC 部顾问，同时也是晶也过去在 FC 领域的恩师。"
                    ),
                    CharacterRoute(
                        name = "佐藤院丽子",
                        originalName = "佐藤 麗子",
                        avatarUrl = "https://t.vndb.org/ch/17/28117.jpg",
                        cv = "小野凉子",
                        role = "配角",
                        description = "高藤学园 FC 部副部长，优雅自信的实力派选手。"
                    ),
                    CharacterRoute(
                        name = "保坂实里",
                        originalName = "保坂 実里",
                        avatarUrl = "https://t.vndb.org/ch/03/28203.jpg",
                        cv = "桃井莓",
                        role = "配角",
                        description = "久奈浜学院广播部成员，经常担任 FC 赛事的现场解说。"
                    ),
                    CharacterRoute(
                        name = "白濑美奈萌",
                        originalName = "白瀬 みなも",
                        avatarUrl = "https://t.vndb.org/ch/04/28204.jpg",
                        cv = "清水爱",
                        role = "配角",
                        description = "白濑隼人的妹妹，负责照看反重力鞋专卖店。"
                    ),
                    CharacterRoute(
                        name = "有坂牡丹",
                        originalName = "有坂 牡丹",
                        avatarUrl = "https://t.vndb.org/ch/05/28205.jpg",
                        role = "配角",
                        description = "真白的母亲，经营着备受大家喜爱的「ましろうどん」乌冬面店。"
                    ),
                    CharacterRoute(
                        name = "伊莉娜·阿瓦隆",
                        originalName = "イリーナ・アヴァロン",
                        avatarUrl = "https://t.vndb.org/ch/06/28206.jpg",
                        cv = "水桥香织",
                        role = "配角",
                        description = "乾沙希的搭档兼教练，制定精准严密战术的天才军师。"
                    ),
                    CharacterRoute(
                        name = "虎鱼有梨华",
                        originalName = "虎魚 有梨華",
                        avatarUrl = "https://t.vndb.org/ch/07/28207.jpg",
                        cv = "小暮英麻",
                        role = "配角",
                        description = "四岛水产学园的活泼选手，也是真白自幼相识的好友。"
                    ),
                    CharacterRoute(
                        name = "我如古茧",
                        originalName = "我如古 繭",
                        avatarUrl = "https://t.vndb.org/ch/08/28208.jpg",
                        cv = "佐佐木望",
                        role = "配角",
                        description = "四岛水产学园的前辈选手，性格温柔而充满大姐姐气场。"
                    ),
                    CharacterRoute(
                        name = "黑渕霞",
                        originalName = "黒渕 霞",
                        avatarUrl = "https://t.vndb.org/ch/09/28209.jpg",
                        cv = "深田爱衣",
                        role = "配角",
                        description = "堂浦工业学园的选手，打法凌厉极具侵略性。"
                    ),
                    CharacterRoute(
                        name = "真藤一成",
                        originalName = "真藤 一成",
                        avatarUrl = "https://t.vndb.org/ch/06/33706.jpg",
                        cv = "兴津和幸",
                        role = "配角",
                        description = "高藤学园 FC 部部长，曾蝉联冠军的绝对王者。"
                    ),
                    CharacterRoute(
                        name = "青柳紫苑",
                        originalName = "青柳 紫苑",
                        avatarUrl = "https://t.vndb.org/ch/71/39471.jpg",
                        cv = "近藤孝行",
                        role = "配角",
                        description = "青柳窗果的哥哥，久奈浜学院 FC 部部长。"
                    ),
                    CharacterRoute(
                        name = "白濑隼人",
                        originalName = "白瀬 隼人",
                        avatarUrl = "https://t.vndb.org/ch/72/39472.jpg",
                        cv = "水岛大宙",
                        role = "配角",
                        description = "反重力鞋专卖店店长，为久奈浜学院提供装备维护与支持。"
                    ),
                    CharacterRoute(
                        name = "覆面选手",
                        originalName = "覆面選手",
                        avatarUrl = "https://t.vndb.org/ch/59/72859.jpg",
                        role = "客串",
                        description = "身着神秘面具亮相赛场的奇特 FC 选手。"
                    )
                )
            ),
            "sample-senren-banka" to GameEntry(
                title = "千恋*万花",
                originalTitle = "千恋＊万花 / Senren * Banka",
                coverUrl = "https://t.vndb.org/cv/46/80746.jpg",
                screenshots = listOf(
                    "https://t.vndb.org/sf/39/96739.jpg",
                    "https://t.vndb.org/sf/40/96740.jpg",
                    "https://t.vndb.org/sf/42/96742.jpg",
                    "https://t.vndb.org/sf/45/96745.jpg"
                ),
                isAdult = true,
                brand = "Yuzusoft (柚子社)",
                writers = listOf("天宫りつ", "濑尾顺", "保住圭"),
                artists = listOf("むりりん", "こぶいち"),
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
                        originalName = "ムラサメ / Murasame",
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
                        originalName = "朝武 芳乃 / Tomotake Yoshino",
                        avatarUrl = "https://t.vndb.org/ch/07/95007.jpg",
                        cv = "遥空",
                        role = "女主角",
                        description = "穗织的巫女姬，性格认真端庄却不擅长应付突发的浪漫展开。",
                        status = RouteStatus.IN_PROGRESS,
                        note = "正在推进中，后半段剧情展开很有趣。"
                    ),
                    CharacterRoute(
                        name = "常陆茉子",
                        originalName = "常陸 茉子 / Hitachi Mako",
                        avatarUrl = "https://t.vndb.org/ch/02/95002.jpg",
                        cv = "小鸟居夕花",
                        role = "女主角",
                        description = "守护芳乃的忍者少女，身手敏捷但其实很怕鬼。",
                        status = RouteStatus.NOT_STARTED
                    ),
                    CharacterRoute(
                        name = "蕾娜·列支敦瑙尔",
                        originalName = "レナ・リヒテナウアー / Lena Liechtenauer",
                        avatarUrl = "https://t.vndb.org/ch/04/95004.jpg",
                        cv = "泽泽砂羽",
                        role = "女主角",
                        description = "从异国来穗织游学的开朗留学生。",
                        status = RouteStatus.NOT_STARTED
                    ),
                    CharacterRoute(
                        name = "鞍马小春",
                        originalName = "鞍馬 小春 / Kurama Koharu",
                        avatarUrl = "https://t.vndb.org/ch/03/95003.jpg",
                        cv = "真宫柚",
                        role = "次要女主角",
                        description = "将臣的表妹，性格文静温柔，在穗织经营的甜品屋帮忙（含专属可攻略路线）。"
                    ),
                    CharacterRoute(
                        name = "马庭芦花",
                        originalName = "馬庭 芦花 / Maniwa Roka",
                        avatarUrl = "https://t.vndb.org/ch/05/95005.jpg",
                        cv = "西山冴希",
                        role = "次要女主角",
                        description = "小春的好友兼大姐姐，经营日式甜点屋「芦花屋」（含专属可攻略路线）。"
                    ),
                    CharacterRoute(
                        name = "有地将臣",
                        originalName = "有地 将臣",
                        avatarUrl = "https://t.vndb.org/ch/53/120353.jpg",
                        role = "主人公",
                        description = "因意外折断神刀丛雨丸而被卷入穗织风俗与命运的本作主人公。"
                    ),
                    CharacterRoute(
                        name = "鞍马廉太郎",
                        originalName = "鞍馬 廉太郎",
                        avatarUrl = "https://t.vndb.org/ch/09/68809.jpg",
                        role = "配角",
                        description = "小春的哥哥、将臣的表哥，性格豪爽幽默的旅馆少东。"
                    ),
                    CharacterRoute(
                        name = "鞍马玄十郎",
                        originalName = "鞍馬 玄十郎",
                        avatarUrl = "https://t.vndb.org/ch/10/68810.jpg",
                        role = "配角",
                        description = "将臣的外公，穗织温泉旅馆「穗织屋」的老板。"
                    ),
                    CharacterRoute(
                        name = "朝武安晴",
                        originalName = "朝武 安晴",
                        avatarUrl = "https://t.vndb.org/ch/11/68811.jpg",
                        role = "配角",
                        description = "芳乃的父亲，建实神社的神主，十分疼爱女儿。"
                    ),
                    CharacterRoute(
                        name = "驹川美津羽",
                        originalName = "駒川 みづは",
                        avatarUrl = "https://t.vndb.org/ch/12/68812.jpg",
                        role = "配角",
                        description = "穗织当地诊所的年轻女医生，冷静干练。"
                    ),
                    CharacterRoute(
                        name = "中条比奈实",
                        originalName = "中条 比奈実",
                        avatarUrl = "https://t.vndb.org/ch/13/68813.jpg",
                        role = "配角",
                        description = "旅馆的勤劳女侍，暗中默默照顾大家。"
                    ),
                    CharacterRoute(
                        name = "猪谷心子",
                        originalName = "猪谷 心子",
                        avatarUrl = "https://t.vndb.org/ch/14/68814.jpg",
                        role = "配角",
                        description = "穗织的常客与小镇居民之一。"
                    ),
                    CharacterRoute(
                        name = "朝武秋穗",
                        originalName = "朝武 秋穂",
                        avatarUrl = "https://t.vndb.org/ch/41/107241.jpg",
                        role = "配角",
                        description = "芳乃的母亲，与穗织历史有着深厚渊源。"
                    )
                )
            ),
            "sample-summer-pockets" to GameEntry(
                title = "Summer Pockets REFLECTION BLUE",
                originalTitle = "Summer Pockets REFLECTION BLUE",
                coverUrl = "https://t.vndb.org/cv/08/75908.jpg",
                screenshots = listOf(
                    "https://t.vndb.org/sf/76/111676.jpg",
                    "https://t.vndb.org/sf/77/111677.jpg",
                    "https://t.vndb.org/sf/54/127754.jpg",
                    "https://t.vndb.org/sf/55/127755.jpg"
                ),
                isAdult = false,
                brand = "Key",
                writers = listOf("新岛夕", "魁", "ハサマ"),
                artists = listOf("Na-Ga", "和泉つばす", "永山ゆうのん"),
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
                        originalName = "鳴瀬 しろは / Naruse Shiroha",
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
                        originalName = "空門 蒼 / Sorakado Ao",
                        avatarUrl = "https://t.vndb.org/ch/38/82438.jpg",
                        cv = "高森奈津美",
                        role = "女主角",
                        description = "追寻岛上传承的七影蝶的少女。",
                        status = RouteStatus.CLEARED,
                        clearedDate = "2026-10-16"
                    ),
                    CharacterRoute(
                        name = "久岛鸥",
                        originalName = "久島 鴎 / Kushima Kamome",
                        avatarUrl = "https://t.vndb.org/ch/36/82436.jpg",
                        cv = "岭内智美",
                        role = "女主角",
                        description = "拉着行李箱寻找海盗船的不可思议少女。",
                        status = RouteStatus.IN_PROGRESS,
                        note = "准备开启真结局前再重温一遍海盗船路线。"
                    ),
                    CharacterRoute(
                        name = "加藤羽未 / ALKA",
                        originalName = "加藤 うみ / Katou Umi",
                        avatarUrl = "https://t.vndb.org/ch/68/82268.jpg",
                        cv = "田中爱美",
                        role = "核心线",
                        description = "为了守护盛夏记忆而跨越时光的少女。",
                        status = RouteStatus.CLEARED,
                        clearedDate = "2026-10-28",
                        note = "炒饭那段直接泪崩。"
                    ),
                    CharacterRoute(
                        name = "䌷文德斯",
                        originalName = "紬 ヴェンダース / Tsumugi Wenders",
                        avatarUrl = "https://t.vndb.org/ch/39/82439.jpg",
                        cv = "岩井映美里",
                        role = "女主角",
                        description = "在灯塔附近寻找「自己想做的事」的德日混血少女，口头禅是「姆啾」。"
                    ),
                    CharacterRoute(
                        name = "野村美希",
                        originalName = "野村 美希 / Nomura Miki",
                        avatarUrl = "https://t.vndb.org/ch/11/108311.jpg",
                        cv = "一宫朔",
                        role = "女主角",
                        description = "鸟白岛少年团的治安担当，手持水枪守护岛上秩序（REFLECTION BLUE 升格主线）。"
                    ),
                    CharacterRoute(
                        name = "水织静久",
                        originalName = "水織 静久 / Mizuori Shizuku",
                        avatarUrl = "https://t.vndb.org/ch/36/199636.jpg",
                        cv = "小山佐保美",
                        role = "女主角",
                        description = "邻岛的学园学生会长，性格温柔宽容（REFLECTION BLUE 升格主线）。"
                    ),
                    CharacterRoute(
                        name = "神山识",
                        originalName = "神山 識 / Kamiyama Shiki",
                        avatarUrl = "https://t.vndb.org/ch/10/108310.jpg",
                        cv = "菲鲁兹·蓝",
                        role = "女主角",
                        description = "来到鸟白岛寻访鬼之传说的神秘旅人少女（REFLECTION BLUE 新增主线）。"
                    ),
                    CharacterRoute(
                        name = "鹰原羽依里",
                        originalName = "鷹原 羽依里",
                        avatarUrl = "https://t.vndb.org/ch/35/82435.jpg",
                        cv = "千叶翔也",
                        role = "主人公",
                        description = "为整理祖母遗物而在盛夏登上鸟白岛的本作主人公。"
                    ),
                    CharacterRoute(
                        name = "七海",
                        originalName = "七海",
                        avatarUrl = "https://t.vndb.org/ch/03/88303.jpg",
                        cv = "花泽香菜",
                        role = "关键角色",
                        description = "失去记忆、怀揣着想要守护某人强烈心愿的神秘少女。"
                    ),
                    CharacterRoute(
                        name = "空门蓝",
                        originalName = "空門 藍",
                        avatarUrl = "https://t.vndb.org/ch/31/87531.jpg",
                        cv = "高森奈津美",
                        role = "配角",
                        description = "空门苍的双胞胎姐姐，性格温柔稳重。"
                    ),
                    CharacterRoute(
                        name = "三谷良一",
                        originalName = "三谷 良一",
                        avatarUrl = "https://t.vndb.org/ch/64/82264.jpg",
                        cv = "熊谷健太郎",
                        role = "配角",
                        description = "岛上的热情少年，喜欢建秘密基地的活宝好友。"
                    ),
                    CharacterRoute(
                        name = "加纳天善",
                        originalName = "加納 天善",
                        avatarUrl = "https://t.vndb.org/ch/65/82265.jpg",
                        cv = "浜田洋平",
                        role = "配角",
                        description = "将青春全情投入乒乓球的热血少年。"
                    ),
                    CharacterRoute(
                        name = "岬镜子",
                        originalName = "岬 鏡子",
                        avatarUrl = "https://t.vndb.org/ch/69/82269.jpg",
                        cv = "高本惠",
                        role = "配角",
                        description = "羽依里的阿姨，邀请他来鸟白岛整理遗物并细心照料起居。"
                    ),
                    CharacterRoute(
                        name = "鸣濑小鸠",
                        originalName = "鳴瀬 小鳩",
                        avatarUrl = "https://t.vndb.org/ch/70/82270.jpg",
                        cv = "白石稔",
                        role = "配角",
                        description = "白羽的祖父，精通古武术、外冷内热的守护者。"
                    ),
                    CharacterRoute(
                        name = "稻荷",
                        originalName = "イナリ",
                        avatarUrl = "https://t.vndb.org/ch/71/82271.jpg",
                        cv = "铃木好美",
                        role = "配角",
                        description = "总是跟在空门苍身边、通人性的神奇小狐狸。"
                    ),
                    CharacterRoute(
                        name = "久岛鹭",
                        originalName = "久島 鷺",
                        avatarUrl = "https://t.vndb.org/ch/20/87420.jpg",
                        role = "客串",
                        description = "与久岛鸥和海盗船传说息息相关的关键人物。"
                    )
                )
            )
        )
        return rawSamples.map { (fixedId, game) ->
            game.copy(
                id = fixedId,
                updatedAt = updatedAtMs,
                characters = game.characters.mapIndexed { idx, ch ->
                    ch.copy(id = "$fixedId-c${idx + 1}")
                }
            )
        }
    }
}
