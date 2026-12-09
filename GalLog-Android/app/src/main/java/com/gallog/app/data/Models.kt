package com.gallog.app.data

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
enum class GameStatus(val label: String, val colorHex: Long) {
    PLAYING("正在推", 0xFF6C63FF),
    CLEARED("已通关", 0xFF2EC4B6),
    ALL_CLEAR("全线制霸", 0xFFFF6B9D),
    WISHLIST("想玩", 0xFFFFB703),
    ON_HOLD("搁置", 0xFF8D99AE)
}

@Serializable
enum class RouteStatus(val label: String, val colorHex: Long) {
    NOT_STARTED("未开始", 0xFF94A3B8),
    IN_PROGRESS("推进中", 0xFF6C63FF),
    CLEARED("已通关", 0xFF10B981)
}

@Serializable
enum class DataSourceMode(val label: String) {
    AUTO_2DFAN_FIRST("2DFan优先(自动补全)"),
    TWODFAN_ONLY("仅 2DFan"),
    BANGUMI("Bangumi 番组"),
    VNDB("VNDB 数据库")
}

@Serializable
data class DimensionRatings(
    val story: Float = 8.0f,
    val art: Float = 8.0f,
    val music: Float = 8.0f,
    val character: Float = 8.0f
)

@Serializable
data class CharacterRoute(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val originalName: String = "",
    val avatarUrl: String = "",
    val cv: String = "",
    val role: String = "主要角色",
    val description: String = "",
    val status: RouteStatus = RouteStatus.NOT_STARTED,
    val isFavorite: Boolean = false,
    val clearedDate: String = "",
    val note: String = ""
)

@Serializable
data class GameEntry(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val originalTitle: String = "",
    val coverUrl: String = "",
    val brand: String = "",
    val releaseDate: String = "",
    val summary: String = "",
    val tags: List<String> = emptyList(),
    val status: GameStatus = GameStatus.PLAYING,
    val rating: Float = 0f,
    val dimensions: DimensionRatings = DimensionRatings(),
    val playHours: Float = 0f,
    val review: String = "",
    val startDate: String = "",
    val finishDate: String = "",
    val sourceName: String = "手动录入",
    val sourceUrl: String = "",
    val characters: List<CharacterRoute> = emptyList(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    val clearedRouteCount: Int
        get() = characters.count { it.status == RouteStatus.CLEARED }

    val inProgressRouteCount: Int
        get() = characters.count { it.status == RouteStatus.IN_PROGRESS }

    val routeProgressRatio: Float
        get() = if (characters.isEmpty()) 0f else clearedRouteCount.toFloat() / characters.size.toFloat()
}

@Serializable
data class AppSettings(
    val twoDFanDomain: String = "https://2dfan.com",
    val twoDFanCookie: String = "",
    val defaultSource: DataSourceMode = DataSourceMode.AUTO_2DFAN_FIRST,
    val darkTheme: Boolean = false,
    val playerNickname: String = "Galgame 旅人"
)

@Serializable
data class BackupPayload(
    val version: Int = 1,
    val exportedAt: String = "",
    val settings: AppSettings = AppSettings(),
    val games: List<GameEntry> = emptyList()
)

data class SearchCandidate(
    val externalId: String,
    val title: String,
    val originalTitle: String = "",
    val coverUrl: String = "",
    val subtitle: String = "",
    val source: String,
    val detailUrl: String = ""
)
