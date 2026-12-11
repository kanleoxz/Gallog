package com.gallog.app.data

import android.os.Build
import java.util.Locale

/**
 * Resolves Chinese-first display titles/names with Japanese + English subtitles,
 * and maps VNDB English tags into concise Chinese Galgame tags.
 */
object LocalizationHelper {

    /**
     * Resolves a game's primary Chinese title and combined Japanese/English subtitle.
     * Priority for main title: Simplified Chinese -> Traditional Chinese (simplified) -> fallback -> Japanese -> English.
     * Subtitle combines distinct Japanese and English titles separated by " / ".
     */
    fun resolveGameTitles(
        zhHans: String = "",
        zhHant: String = "",
        ja: String = "",
        en: String = "",
        fallbackMain: String = ""
    ): Pair<String, String> {
        val cleanZhHans = zhHans.trim()
        val cleanZhHant = zhHant.trim()
        val cleanJa = ja.trim()
        val cleanEn = en.trim()
        val cleanFallback = fallbackMain.trim()

        val mainTitle = when {
            cleanZhHans.isNotBlank() -> cleanZhHans
            cleanZhHant.isNotBlank() -> toSimplifiedChinese(cleanZhHant)
            cleanFallback.isNotBlank() -> cleanFallback
            cleanJa.isNotBlank() -> cleanJa
            else -> cleanEn
        }

        val subtitle = buildSubtitle(mainTitle = mainTitle, ja = cleanJa, en = cleanEn, exactCompareJa = false)
        return mainTitle to subtitle
    }

    /**
     * Resolves a character's primary Chinese display name and combined Japanese/English subtitle.
     * If an explicit Chinese name is not provided, converts Japanese Kanji / Shinjitai / Traditional
     * characters to Simplified Chinese cleanly while preserving Japanese + English in the subtitle.
     */
    fun resolveCharacterNames(
        zhName: String = "",
        jaName: String = "",
        enName: String = ""
    ): Pair<String, String> {
        val cleanZh = zhName.trim()
        val cleanJa = jaName.trim()
        val cleanEn = enName.trim()

        val mainName = when {
            cleanZh.isNotBlank() -> toSimplifiedChinese(cleanZh)
            cleanJa.isNotBlank() -> japaneseCharacterNameToChinese(cleanJa)
            else -> cleanEn
        }

        val subtitle = buildSubtitle(mainTitle = mainName, ja = cleanJa, en = cleanEn, exactCompareJa = true)
        return mainName to subtitle
    }

    /**
     * Combines non-duplicate Japanese and English titles/names into a single subtitle string ("日文 / 英文").
     */
    fun combineSubtitles(existing: String, extra: String, mainTitle: String): String {
        val parts = (existing.split(" / ", "/", "｜", "|") + extra.split(" / ", "/", "｜", "|"))
            .map { it.trim() }
            .filter { it.isNotBlank() }
        val mainNorm = normalizeCompare(mainTitle)
        val seen = linkedSetOf<String>()
        val result = mutableListOf<String>()
        for (p in parts) {
            val norm = normalizeCompare(p)
            if (norm == mainNorm && p.trim() == mainTitle.trim()) continue
            if (norm.isNotBlank() && seen.add(norm)) {
                result.add(p)
            }
        }
        return result.joinToString(" / ")
    }

    private fun buildSubtitle(
        mainTitle: String,
        ja: String,
        en: String,
        exactCompareJa: Boolean
    ): String {
        val mainNorm = normalizeCompare(mainTitle)
        val parts = mutableListOf<String>()
        val seen = mutableSetOf<String>()

        if (ja.isNotBlank()) {
            val jaNorm = normalizeCompare(ja)
            val isDuplicateOfMain = if (exactCompareJa) {
                ja == mainTitle
            } else {
                jaNorm == mainNorm
            }
            if (!isDuplicateOfMain && seen.add(jaNorm)) {
                parts.add(ja)
            }
        }
        if (en.isNotBlank()) {
            val enNorm = normalizeCompare(en)
            if (enNorm != mainNorm && seen.add(enNorm)) {
                parts.add(en)
            }
        }
        return parts.joinToString(" / ")
    }

    private fun normalizeCompare(s: String): String =
        s.lowercase(Locale.ROOT)
            .replace('＊', '*')
            .replace('・', '·')
            .replace('　', ' ')
            .replace(Regex("\\s+"), "")

    /**
     * Converts a Japanese character name (e.g. "倉科 明日香", "綾地 寧々", "市ノ瀬 莉佳")
     * into Simplified Chinese ("仓科明日香", "绫地宁宁", "市之濑莉佳") without inventing kanji for kana.
     */
    fun japaneseCharacterNameToChinese(rawJa: String): String {
        val trimmed = rawJa.trim()
        if (trimmed.isEmpty()) return ""

        // Replace middle dot with Chinese middle dot
        var text = trimmed.replace('・', '·').replace('　', ' ')

        // Expand Japanese iteration mark 々 (e.g. 寧々 -> 寧寧)
        val expanded = StringBuilder(text.length)
        for (ch in text) {
            if (ch == '々' && expanded.isNotEmpty()) {
                expanded.append(expanded.last())
            } else {
                expanded.append(ch)
            }
        }
        text = expanded.toString()

        // Convert katakana ノ between CJK/Kana characters into 之 (e.g. 市ノ瀬 -> 市之瀬, 一ノ瀬 -> 一之瀬)
        text = text.replace(Regex("([\\u4E00-\\u9FFF])ノ([\\u4E00-\\u9FFF])"), "$1之$2")
        // Convert small ヶ between kanji (e.g. 桜ヶ丘 -> 桜丘)
        text = text.replace(Regex("([\\u4E00-\\u9FFF])ヶ([\\u4E00-\\u9FFF])"), "$1$2")

        // Apply Shinjitai + Traditional -> Simplified mapping
        text = toSimplifiedChinese(text)

        // Remove surname/given-name space when the name is CJK/Kana (keep space for Latin names)
        if (text.any { isCjkOrKana(it) } && !text.any { it in 'A'..'Z' || it in 'a'..'z' }) {
            text = text.replace(" ", "")
        }

        return text.trim()
    }

    /**
     * Converts Japanese Shinjitai & Traditional Chinese characters to Simplified Chinese.
     * Uses Android's built-in ICU Traditional-Simplified transliterator on API 29+ after Shinjitai mapping,
     * with a comprehensive embedded lookup table so JVM unit tests and API 26-28 work identically.
     */
    fun toSimplifiedChinese(input: String): String {
        if (input.isEmpty()) return ""
        val sb = StringBuilder(input.length)
        for (ch in input) {
            sb.append(KANJI_TO_SIMPLIFIED[ch] ?: ch)
        }
        val mapped = sb.toString()
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                android.icu.text.Transliterator.getInstance("Traditional-Simplified").transliterate(mapped)
            } else {
                mapped
            }
        }.getOrDefault(mapped)
    }

    private fun isCjkOrKana(ch: Char): Boolean {
        val code = ch.code
        return (code in 0x4E00..0x9FFF) || (code in 0x3040..0x30FF)
    }

    /**
     * Maps VNDB English tags (paired with their VNDB rating 0.0..3.0) to concise Chinese Galgame tags,
     * prioritizing higher-rated content tags and filtering meta/spoiler noise.
     */
    fun mapVndbTagsToChinese(
        scoredTags: List<Pair<String, Double>>,
        maxTags: Int = 8
    ): List<String> {
        val result = linkedSetOf<String>()
        val sorted = scoredTags.sortedByDescending { it.second }

        for ((rawName, rating) in sorted) {
            if (rating < 1.2) continue
            val lower = rawName.trim().lowercase(Locale.ROOT)
            if (lower.isEmpty() || NOISE_TAG_SUBSTRINGS.any { lower.contains(it) }) continue

            val exact = EXACT_VNDB_TAG_MAP[lower]
            if (exact != null) {
                result.add(exact)
            } else {
                for ((keyword, zhTag) in KEYWORD_VNDB_TAG_RULES) {
                    if (lower.contains(keyword)) {
                        result.add(zhTag)
                        break
                    }
                }
            }
            if (result.size >= maxTags) break
        }
        return result.toList()
    }

    private val NOISE_TAG_SUBSTRINGS = listOf(
        "male protagonist",
        "female protagonist",
        "virgin heroine",
        "only virgin",
        "proactive protagonist",
        "dense protagonist",
        "faceless protagonist",
        "voiceless protagonist",
        "no sexual content",
        "all ages",
        "kinetic novel",
        "support character",
        "pillow talk",
        "large breasts",
        "small breasts",
        "medium breasts",
        "hair",
        "eyes",
        "glasses",
        "uniform",
        "partial voice",
        "full voice"
    )

    private val EXACT_VNDB_TAG_MAP = mapOf(
        "romance" to "纯爱",
        "pure love" to "纯爱",
        "love comedy" to "恋爱喜剧",
        "romantic comedy" to "恋爱喜剧",
        "slice of life" to "日常",
        "slice of life comedy" to "日常搞笑",
        "comedy" to "搞笑",
        "drama" to "剧情作",
        "nakige" to "催泪",
        "utsuge" to "致郁",
        "tragedy" to "悲剧",
        "suspense" to "悬疑",
        "mystery" to "推理",
        "thriller" to "惊悚",
        "horror" to "恐怖",
        "psychological" to "心理",
        "psychological horror" to "心理恐怖",
        "fantasy" to "奇幻",
        "dark fantasy" to "暗黑奇幻",
        "urban fantasy" to "都市奇幻",
        "magic" to "魔法",
        "supernatural" to "超自然",
        "science fiction" to "科幻",
        "sci-fi" to "科幻",
        "time travel" to "时间轮回",
        "time loop" to "时间轮回",
        "parallel universes" to "平行世界",
        "cyberpunk" to "赛博朋克",
        "steampunk" to "蒸汽朋克",
        "post-apocalyptic" to "末世",
        "dystopia" to "反乌托邦",
        "mecha" to "机甲",
        "action" to "战斗",
        "adventure" to "冒险",
        "sports" to "运动",
        "competition" to "竞技",
        "high school" to "校园",
        "school" to "校园",
        "school life" to "校园",
        "school club" to "社团",
        "school sports club" to "社团",
        "coming of age" to "青春",
        "summer" to "夏日",
        "island" to "离岛",
        "shinto" to "和风",
        "shinto shrine" to "和风",
        "traditional japanese" to "和风",
        "historical" to "历史",
        "feudal japan" to "和风历史",
        "miko heroine" to "巫女",
        "ninja" to "忍者",
        "samurai" to "武士",
        "maid" to "女仆",
        "vampire" to "吸血鬼",
        "demon" to "魔族",
        "demons" to "魔族",
        "elf" to "精灵",
        "kemonomimi" to "兽耳",
        "yuri" to "百合",
        "girls' love" to "百合",
        "otome" to "乙女",
        "harem" to "后宫",
        "tsundere" to "傲娇",
        "tsundere heroine" to "傲娇",
        "modern tsundere heroine" to "傲娇",
        "yandere" to "病娇",
        "kuudere" to "三无",
        "chuunibyou" to "中二",
        "chuunibyou protagonist" to "中二",
        "childhood friend" to "青梅竹马",
        "imouto" to "妹系",
        "younger sister" to "妹系",
        "older sister" to "姐系",
        "idol" to "偶像",
        "music" to "音乐",
        "detective" to "侦探",
        "denpa" to "电波",
        "war" to "战争",
        "military" to "军事",
        "survival" to "生存",
        "death game" to "智斗",
        "revenge" to "复仇",
        "curse" to "诅咒",
        "arranged marriage" to "婚约",
        "fiancee" to "婚约",
        "isekai" to "异世界",
        "another world" to "异世界",
        "moege" to "废萌",
        "charage" to "角色作",
        "healing" to "治愈",
        "iyashikei" to "治愈",
        "family" to "亲情",
        "friendship" to "友情",
        "amnesia" to "失忆",
        "ghost" to "幽灵",
        "witch" to "魔女",
        "angel" to "天使",
        "trap" to "伪娘",
        "crossdressing" to "伪娘",
        "detective protagonist" to "推理",
        "multiple endings" to "多结局",
        "true route" to "真结局",
        "unlockable true route" to "真结局"
    )

    private val KEYWORD_VNDB_TAG_RULES = listOf(
        "time travel" to "时间轮回",
        "time loop" to "时间轮回",
        "parallel world" to "平行世界",
        "nakige" to "催泪",
        "crying" to "催泪",
        "suspense" to "悬疑",
        "mystery" to "推理",
        "detective" to "推理",
        "thriller" to "惊悚",
        "horror" to "恐怖",
        "sci-fi" to "科幻",
        "futuristic" to "科幻",
        "scientist" to "科幻",
        "space" to "科幻",
        "fantasy" to "奇幻",
        "magic" to "魔法",
        "witch" to "魔女",
        "supernatural" to "超自然",
        "shinto" to "和风",
        "japanese" to "和风",
        "miko" to "巫女",
        "ninja" to "忍者",
        "samurai" to "武士",
        "curse" to "诅咒",
        "sports" to "运动",
        "competition" to "竞技",
        "duel" to "竞技",
        "school" to "校园",
        "academy" to "校园",
        "student" to "校园",
        "summer" to "夏日",
        "island" to "离岛",
        "romance" to "纯爱",
        "love" to "纯爱",
        "fiancee" to "婚约",
        "marriage" to "婚约",
        "comedy" to "搞笑",
        "slice of life" to "日常",
        "drama" to "剧情作",
        "traged" to "悲剧",
        "tsundere" to "傲娇",
        "yandere" to "病娇",
        "chuunibyou" to "中二",
        "childhood friend" to "青梅竹马",
        "sister" to "妹系",
        "maid" to "女仆",
        "idol" to "偶像",
        "music" to "音乐",
        "band" to "音乐",
        "yuri" to "百合",
        "harem" to "后宫",
        "vampire" to "吸血鬼",
        "demon" to "魔族",
        "ghost" to "幽灵",
        "action" to "战斗",
        "battle" to "战斗",
        "adventure" to "冒险",
        "war" to "战争",
        "military" to "军事",
        "post-apocalyp" to "末世",
        "denpa" to "电波",
        "amnesia" to "失忆",
        "healing" to "治愈",
        "akihabara" to "都市",
        "urban" to "都市",
        "historical" to "历史",
        "mecha" to "机甲"
    )

    // Japanese Shinjitai + high-frequency Traditional -> Simplified Kanji map for character/game names
    private val KANJI_TO_SIMPLIFIED: Map<Char, Char> = mapOf(
        '亜' to '亚', '亞' to '亚', '愛' to '爱', '悪' to '恶', '惡' to '恶', '壓' to '压',
        '桜' to '樱', '櫻' to '樱', '応' to '应', '應' to '应', '鴎' to '鸥', '鷗' to '鸥',
        '岡' to '冈', '沖' to '冲', '億' to '亿', '憶' to '忆', '溫' to '温',
        '仮' to '假', '価' to '价', '價' to '价', '華' to '华', '菓' to '果', '過' to '过',
        '絵' to '绘', '繪' to '绘', '開' to '开', '階' to '阶', '貝' to '贝', '學' to '学',
        '楽' to '乐', '樂' to '乐', '掛' to '挂', '潟' to '泻', '葉' to '叶', '樺' to '桦',
        '巻' to '卷', '寛' to '宽', '寬' to '宽', '漢' to '汉', '関' to '关', '關' to '关',
        '観' to '观', '觀' to '观', '願' to '愿', '顔' to '颜', '顏' to '颜',
        '気' to '气', '氣' to '气', '紀' to '纪', '貴' to '贵', '輝' to '辉', '騎' to '骑',
        '義' to '义', '菊' to '菊', '吉' to '吉', '宮' to '宫', '級' to '级', '響' to '响',
        '業' to '业', '暁' to '晓', '曉' to '晓', '桐' to '桐', '錦' to '锦', '銀' to '银',
        '空' to '空', '倉' to '仓', '繰' to '缲', '勲' to '勋', '薫' to '薰', '軍' to '军',
        '恵' to '惠', '慶' to '庆', '敬' to '敬', '渓' to '溪', '経' to '经', '經' to '经',
        '蛍' to '萤', '螢' to '萤', '継' to '继', '繼' to '继', '藝' to '艺', '撃' to '击',
        '結' to '结', '剣' to '剑', '劍' to '剑', '賢' to '贤', '謙' to '谦', '見' to '见',
        '現' to '现', '厳' to '严', '嚴' to '严', '源' to '源',
        '語' to '语', '護' to '护', '広' to '广', '廣' to '广', '光' to '光', '紅' to '红',
        '香' to '香', '鴻' to '鸿', '剛' to '刚', '郷' to '乡', '鄉' to '乡', '國' to '国',
        '黒' to '黑', '紺' to '绀', '魂' to '魂',
        '佐' to '佐', '紗' to '纱', '彩' to '彩', '菜' to '菜', '斎' to '斋', '齋' to '斋',
        '斉' to '齐', '齊' to '齐', '歳' to '岁', '歲' to '岁', '細' to '细', '坂' to '坂',
        '咲' to '咲', '崎' to '崎', '桜' to '樱', '颯' to '飒', '雑' to '杂', '沢' to '泽',
        '澤' to '泽', '賛' to '赞', '讃' to '赞', '残' to '残', '殘' to '残',
        '詩' to '诗', '識' to '识', '実' to '实', '實' to '实', '篠' to '筱', '柴' to '柴',
        '島' to '岛', '嶋' to '岛', '紗' to '纱', '寿' to '寿', '壽' to '寿', '樹' to '树',
        '修' to '修', '秋' to '秋', '従' to '从', '從' to '从', '純' to '纯', '順' to '顺',
        '緒' to '绪', '書' to '书', '勝' to '胜', '将' to '将', '將' to '将', '翔' to '翔',
        '條' to '条', '浄' to '净', '淨' to '净', '畳' to '叠', '譲' to '让', '讓' to '让',
        '織' to '织', '進' to '进', '真' to '真', '眞' to '真', '神' to '神', '親' to '亲',
        '須' to '须', '瑞' to '瑞', '数' to '数', '數' to '数', '雛' to '雏', '杉' to '杉',
        '鈴' to '铃', '瀬' to '濑', '瀨' to '濑', '晴' to '晴', '聖' to '圣', '誠' to '诚',
        '静' to '静', '靜' to '静', '説' to '说', '雪' to '雪', '千' to '千', '仙' to '仙',
        '戦' to '战', '戰' to '战', '浅' to '浅', '淺' to '浅', '線' to '线', '繊' to '纤',
        '銭' to '钱', '禅' to '禅', '禪' to '禅', '曽' to '曾', '曾' to '曾', '蒼' to '苍',
        '総' to '总', '總' to '总', '双' to '双', '雙' to '双', '蔵' to '藏', '臓' to '脏',
        '続' to '续', '續' to '续', '園' to '园', '苑' to '苑',
        '対' to '对', '對' to '对', '帯' to '带', '帶' to '带', '泰' to '泰', '滝' to '泷',
        '瀧' to '泷', '達' to '达', '谷' to '谷', '団' to '团', '團' to '团', '弾' to '弹',
        '壇' to '坛', '智' to '智', '遅' to '迟', '遲' to '迟', '築' to '筑', '長' to '长',
        '鳥' to '鸟', '朝' to '朝', '蝶' to '蝶', '鎮' to '镇', '陳' to '陈', '塚' to '冢',
        '鶴' to '鹤', '貞' to '贞', '鉄' to '铁', '鐵' to '铁', '転' to '转', '轉' to '转',
        '伝' to '传', '傳' to '传', '電' to '电', '東' to '东', '凍' to '冻', '島' to '岛',
        '桃' to '桃', '桐' to '桐', '藤' to '藤', '闘' to '斗', '鬪' to '斗', '徳' to '德',
        '篤' to '笃', '独' to '独', '獨' to '独', '読' to '读', '讀' to '读', '鳶' to '鸢',
        '内' to '内', '內' to '内', '凪' to '凪', '鍋' to '锅', '難' to '难', '弐' to '贰',
        '寧' to '宁', '猫' to '猫', '貓' to '猫', '熱' to '热', '濃' to '浓', '脳' to '脑',
        '波' to '波', '馬' to '马', '梅' to '梅', '萩' to '萩', '白' to '白', '発' to '发',
        '發' to '发', '髪' to '发', '髮' to '发', '葉' to '叶', '晴' to '晴', '万' to '万',
        '萬' to '万', '番' to '番', '緋' to '绯', '飛' to '飞', '樋' to '樋', '美' to '美',
        '柊' to '柊', '姫' to '姬', '媛' to '媛', '氷' to '冰', '浜' to '滨', '濱' to '滨',
        '風' to '风', '楓' to '枫', '福' to '福', '淵' to '渊', '渕' to '渊', '仏' to '佛',
        '払' to '拂', '文' to '文', '聞' to '闻', '辺' to '边', '邊' to '边', '変' to '变',
        '變' to '变', '穂' to '穗', '歩' to '步', '宝' to '宝', '寶' to '宝', '峰' to '峰',
        '峯' to '峰', '鳳' to '凤', '豊' to '丰', '豐' to '丰', '北' to '北', '蛍' to '萤',
        '堀' to '堀', '本' to '本',
        '麻' to '麻', '槙' to '槙', '槇' to '槙', '満' to '满', '滿' to '满', '魅' to '魅',
        '緑' to '绿', '綠' to '绿', '湊' to '凑', '南' to '南', '宮' to '宫', '無' to '无',
        '夢' to '梦', '霧' to '雾', '鳴' to '鸣', '明' to '明', '綿' to '绵', '黙' to '默',
        '門' to '门', '紋' to '纹',
        '夜' to '夜', '弥' to '弥', '彌' to '弥', '薬' to '药', '藥' to '药', '訳' to '译',
        '譯' to '译', '優' to '优', '憂' to '忧', '悠' to '悠', '由' to '由', '祐' to '祐',
        '遊' to '游', '雄' to '雄', '与' to '与', '與' to '与', '葉' to '叶', '陽' to '阳',
        '養' to '养', '遥' to '遥', '遙' to '遥', '翼' to '翼',
        '来' to '来', '來' to '来', '頼' to '赖', '賴' to '赖', '雷' to '雷', '蘭' to '兰',
        '嵐' to '岚', '藍' to '蓝', '梨' to '梨', '理' to '理', '璃' to '璃', '里' to '里',
        '裏' to '里', '陸' to '陆', '立' to '立', '流' to '流', '留' to '留', '隆' to '隆',
        '竜' to '龙', '龍' to '龙', '涼' to '凉', '亮' to '亮', '凌' to '凌', '綾' to '绫',
        '緑' to '绿', '林' to '林', '輪' to '轮', '瑠' to '瑠', '涙' to '泪', '淚' to '泪',
        '霊' to '灵', '靈' to '灵', '玲' to '玲', '鈴' to '铃', '麗' to '丽', '恋' to '恋',
        '戀' to '恋', '蓮' to '莲', '連' to '连', '錬' to '炼', '煉' to '炼', '練' to '练',
        '露' to '露', '路' to '路', '浪' to '浪', '楼' to '楼', '樓' to '楼', '録' to '录',
        '錄' to '录',
        '和' to '和', '脇' to '胁', '鷲' to '鹫', '渡' to '渡', '湾' to '湾', '灣' to '湾',
        '綺' to '绮', '縁' to '缘', '緣' to '缘', '繭' to '茧', '鷹' to '鹰', '鷺' to '鹭',
        '鳩' to '鸠', '魚' to '鱼', '窓' to '窗', '隠' to '隐', '隱' to '隐', '駅' to '驿',
        '駿' to '骏', '鐘' to '钟', '鏡' to '镜', '雲' to '云', '陰' to '阴', '頭' to '头',
        '領' to '领', '飄' to '飘', '黃' to '黄', '齊' to '齐', '齋' to '斋', '萬' to '万',
        '雙' to '双', '學' to '学', '館' to '馆', '館' to '馆', '記' to '记', '語' to '语',
        '話' to '话', '謎' to '谜', '譚' to '谭', '譜' to '谱', '變' to '变', '軌' to '轨',
        '跡' to '迹', '輪' to '轮', '迴' to '回', '響' to '响', '頁' to '页', '願' to '愿',
        '風' to '风', '飛' to '飞', '館' to '馆', '馬' to '马', '騎' to '骑', '魔' to '魔',
        '鳥' to '鸟', '鳳' to '凤', '鳴' to '鸣', '鶴' to '鹤', '黒' to '黑', '點' to '点',
        '櫻' to '樱', '楓' to '枫', '夢' to '梦', '戀' to '恋', '愛' to '爱', '戰' to '战',
        '劍' to '剑', '園' to '园', '國' to '国', '時' to '时', '書' to '书', '東' to '东',
        '樂' to '乐', '機' to '机', '歲' to '岁', '殘' to '残', '氣' to '气', '漢' to '汉',
        '澤' to '泽', '濱' to '滨', '無' to '无', '熱' to '热', '獨' to '独', '獸' to '兽',
        '環' to '环', '異' to '异', '發' to '发', '眞' to '真', '禮' to '礼', '秋' to '秋',
        '種' to '种', '空' to '空', '紅' to '红', '純' to '纯', '紙' to '纸', '級' to '级',
        '細' to '细', '終' to '终', '組' to '组', '結' to '结', '絕' to '绝', '給' to '给',
        '統' to '统', '絲' to '丝', '經' to '经', '綠' to '绿', '維' to '维', '網' to '网',
        '綿' to '绵', '緊' to '紧', '線' to '线', '編' to '编', '緣' to '缘', '縫' to '缝',
        '縮' to '缩', '總' to '总', '織' to '织', '繪' to '绘', '繼' to '继', '續' to '续',
        '罪' to '罪', '羅' to '罗', '義' to '义', '習' to '习', '聖' to '圣', '聞' to '闻',
        '聯' to '联', '聲' to '声', '職' to '职', '聽' to '听', '肅' to '肃', '勝' to '胜',
        '脈' to '脉', '脫' to '脱', '臉' to '脸', '臨' to '临', '與' to '与', '興' to '兴',
        '舉' to '举', '舊' to '旧', '艦' to '舰', '節' to '节', '華' to '华', '萬' to '万',
        '落' to '落', '葉' to '叶', '著' to '著', '蒼' to '苍', '蓮' to '莲', '夢' to '梦',
        '藍' to '蓝', '藏' to '藏', '藝' to '艺', '藥' to '药', '蘇' to '苏', '蘭' to '兰',
        '處' to '处', '號' to '号', '蟲' to '虫', '蝶' to '蝶', '衛' to '卫', '衝' to '冲',
        '裝' to '装', '補' to '补', '複' to '复', '見' to '见', '規' to '规', '視' to '视',
        '親' to '亲', '覺' to '觉', '觀' to '观', '解' to '解', '觸' to '触', '計' to '计',
        '討' to '讨', '訓' to '训', '託' to '托', '記' to '记', '訪' to '访', '設' to '设',
        '許' to '许', '訴' to '诉', '診' to '诊', '証' to '证', '證' to '证', '評' to '评',
        '詞' to '词', '詢' to '询', '試' to '试', '詩' to '诗', '話' to '话', '該' to '该',
        '詳' to '详', '語' to '语', '誤' to '误', '說' to '说', '誰' to '谁', '課' to '课',
        '調' to '调', '談' to '谈', '請' to '请', '論' to '论', '諦' to '谛', '謎' to '谜',
        '謝' to '谢', '謠' to '谣', '謹' to '谨', '識' to '识', '警' to '警', '譯' to '译',
        '議' to '议', '護' to '护', '讀' to '读', '變' to '变', '讓' to '让', '讚' to '赞',
        '貝' to '贝', '貞' to '贞', '負' to '负', '財' to '财', '貢' to '贡', '貧' to '贫',
        '貨' to '货', '販' to '贩', '貪' to '贪', '貫' to '贯', '責' to '责', '貴' to '贵',
        '買' to '买', '貸' to '贷', '費' to '费', '貼' to '贴', '貿' to '贸', '賀' to '贺',
        '資' to '资', '賊' to '贼', '賓' to '宾', '賜' to '赐', '賞' to '赏', '賢' to '贤',
        '賣' to '卖', '質' to '质', '賴' to '赖', '贈' to '赠', '贊' to '赞', '贏' to '赢',
        '贖' to '赎', '紅' to '红', '趕' to '赶', '趙' to '赵', '躍' to '跃', '車' to '车',
        '軍' to '军', '軒' to '轩', '軟' to '软', '較' to '较', '載' to '载', '輔' to '辅',
        '輕' to '轻', '輝' to '辉', '輩' to '辈', '輪' to '轮', '輯' to '辑', '輸' to '输',
        '轉' to '转', '轟' to '轰', '辭' to '辞', '農' to '农', '迎' to '迎', '近' to '近',
        '這' to '这', '連' to '连', '進' to '进', '運' to '运', '過' to '过', '達' to '达',
        '違' to '违', '遙' to '遥', '遠' to '远', '適' to '适', '遭' to '遭', '選' to '选',
        '遺' to '遗', '還' to '还', '邁' to '迈', '邊' to '边', '邏' to '逻', '鄉' to '乡',
        '鄭' to '郑', '鄰' to '邻', '醫' to '医', '釋' to '释', '里' to '里', '重' to '重',
        '野' to '野', '量' to '量', '金' to '金', '針' to '针', '釣' to '钓', '鈴' to '铃',
        '鉄' to '铁', '銀' to '银', '銃' to '铳', '銅' to '铜', '銘' to '铭', '鋭' to '锐',
        '銳' to '锐', '銷' to '销', '鋒' to '锋', '錯' to '错', '録' to '录', '鋼' to '钢',
        '錦' to '锦', '錫' to '锡', '鍵' to '键', '鍾' to '钟', '鎮' to '镇', '鏡' to '镜',
        '鐘' to '钟', '鐵' to '铁', '鑑' to '鉴', '長' to '长', '門' to '门', '閃' to '闪',
        '閉' to '闭', '開' to '开', '閑' to '闲', '閒' to '闲', '間' to '间', '閣' to '阁',
        '閱' to '阅', '闇' to '暗', '關' to '关', '陣' to '阵', '陰' to '阴', '陳' to '陈',
        '陸' to '陆', '陽' to '阳', '隊' to '队', '階' to '阶', '際' to '际', '隨' to '随',
        '險' to '险', '隱' to '隐', '隻' to '只', '雄' to '雄', '雅' to '雅', '集' to '集',
        '雙' to '双', '雜' to '杂', '雞' to '鸡', '離' to '离', '難' to '难', '雨' to '雨',
        '雪' to '雪', '雲' to '云', '零' to '零', '雷' to '雷', '電' to '电', '需' to '需',
        '震' to '震', '霧' to '雾', '露' to '露', '霸' to '霸', '靈' to '灵', '青' to '青',
        '靜' to '静', '非' to '非', '面' to '面', '革' to '革', '音' to '音', '韻' to '韵',
        '響' to '响', '頁' to '页', '頂' to '顶', '項' to '项', '順' to '顺', '須' to '须',
        '預' to '预', '頑' to '顽', '頒' to '颁', '頓' to '顿', '領' to '领', '頭' to '头',
        '題' to '题', '額' to '额', '顏' to '颜', '願' to '愿', '類' to '类', '顧' to '顾',
        '顯' to '显', '風' to '风', '飄' to '飘', '飛' to '飞', '食' to '食', '飯' to '饭',
        '飲' to '饮', '飾' to '饰', '餅' to '饼', '養' to '养', '餐' to '餐', '餘' to '余',
        '館' to '馆', '首' to '首', '香' to '香', '馬' to '马', '馳' to '驰', '驅' to '驱',
        '駐' to '驻', '駒' to '驹', '駕' to '驾', '驗' to '验', '騎' to '骑', '騙' to '骗',
        '騷' to '骚', '驚' to '惊', '驟' to '骤', '骨' to '骨', '體' to '体', '高' to '高',
        '髮' to '发', '鬥' to '斗', '鬧' to '闹', '鬼' to '鬼', '魂' to '魂', '魅' to '魅',
        '魔' to '魔', '魚' to '鱼', '鮮' to '鲜', '鯉' to '鲤', '鯨' to '鲸', '鳥' to '鸟',
        '鳩' to '鸠', '鳳' to '凤', '鳴' to '鸣', '鳶' to '鸢', '鴉' to '鸦', '鴨' to '鸭',
        '鴻' to '鸿', '鵝' to '鹅', '鵬' to '鹏', '鶴' to '鹤', '鷗' to '鸥', '鷲' to '鹫',
        '鷹' to '鹰', '鷺' to '鹭', '鹿' to '鹿', '麗' to '丽', '麥' to '麦', '麻' to '麻',
        '黃' to '黄', '黎' to '黎', '黑' to '黑', '黒' to '黑', '默' to '默', '點' to '点',
        '黨' to '党', '鼓' to '鼓', '鼠' to '鼠', '鼻' to '鼻', '齊' to '齐', '齒' to '齿',
        '龍' to '龙', '龜' to '龟'
    )
}
