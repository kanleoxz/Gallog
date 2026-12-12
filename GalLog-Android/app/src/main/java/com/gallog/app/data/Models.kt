package com.gallog.app.data

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
enum class GameStatus(val label: String, val colorHex: Long) {
    PLAYING("正在推", 0xFF1A73E8),
    CLEARED("已通关", 0xFF1E8E3E),
    ALL_CLEAR("全线制霸", 0xFFEA4335),
    WISHLIST("想玩", 0xFFF9AB00),
    ON_HOLD("搁置", 0xFF5F6368)
}

@Serializable
enum class RouteStatus(val label: String, val colorHex: Long) {
    NOT_STARTED("未开始", 0xFF80868B),
    IN_PROGRESS("推进中", 0xFF1A73E8),
    CLEARED("已通关", 0xFF1E8E3E)
}

@Serializable
enum class CharacterCategory(val label: String, val sortOrder: Int) {
    ROUTE("可推角色", 0),
    PROTAGONIST("主人公", 1),
    NON_ROUTE("无个人线", 2)
}

@Serializable
enum class DataSourceMode(val label: String) {
    AUTO_2DFAN_FIRST("2DFan优先(自动补全)"),
    TWODFAN_ONLY("仅 2DFan"),
    BANGUMI("Bangumi 番组"),
    VNDB("VNDB 数据库")
}

@Immutable
@Serializable
data class DimensionRatings(
    val story: Float = 8.0f,
    val art: Float = 8.0f,
    val music: Float = 8.0f,
    val character: Float = 8.0f
)

@Immutable
@Serializable
data class PlaySession(
    val id: String = UUID.randomUUID().toString(),
    val date: String,
    val startedAt: Long,
    val endedAt: Long,
    val durationSeconds: Long,
    val device: String = "Windows"
)

@Immutable
@Serializable
data class CharacterRoute(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val originalName: String = "",
    val avatarUrl: String = "",
    val cv: String = "",
    val role: String = "主要角色",
    val category: CharacterCategory? = null,
    val description: String = "",
    val status: RouteStatus = RouteStatus.NOT_STARTED,
    val isFavorite: Boolean = false,
    val clearedDate: String = "",
    val note: String = ""
) {
    val effectiveCategory: CharacterCategory
        get() = category ?: inferCategoryFromRole(role)

    val hasPersonalRoute: Boolean
        get() = effectiveCategory == CharacterCategory.ROUTE

    companion object {
        fun inferCategoryFromRole(role: String): CharacterCategory {
            val r = role.trim()
            return when {
                r.contains("主人公") || r.contains("玩家") || r.contains("男主") -> CharacterCategory.PROTAGONIST
                r.contains("无个人线") || r.contains("不可推") || r.contains("配角") ||
                    r.contains("客串") || r.contains("重要角色") || r.contains("关键角色") -> CharacterCategory.NON_ROUTE
                else -> CharacterCategory.ROUTE
            }
        }
    }
}

@Immutable
@Serializable
data class GameEntry(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val originalTitle: String = "",
    val coverUrl: String = "",
    val screenshots: List<String> = emptyList(),
    val isAdult: Boolean? = null,
    val brand: String = "",
    val writers: List<String> = emptyList(),
    val artists: List<String> = emptyList(),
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
    val updatedAt: Long = System.currentTimeMillis(),
    // Windows Auto Playtime Tracker fields (preserved cleanly across cross-platform WebDAV sync)
    val executablePath: String = "",
    val processName: String = "",
    val launchArgs: String = "",
    val lastPlayedAt: Long = 0L,
    val playSessions: List<PlaySession> = emptyList()
) {
    val routeCharacters: List<CharacterRoute>
        get() {
            val routes = characters.filter { it.hasPersonalRoute }
            return if (routes.isNotEmpty()) routes else characters
        }

    val clearedRouteCount: Int
        get() = routeCharacters.count { it.status == RouteStatus.CLEARED }

    val inProgressRouteCount: Int
        get() = routeCharacters.count { it.status == RouteStatus.IN_PROGRESS }

    val routeProgressRatio: Float
        get() = if (routeCharacters.isEmpty()) 0f else clearedRouteCount.toFloat() / routeCharacters.size.toFloat()

    val hasLauncherBinding: Boolean
        get() = executablePath.isNotBlank() || processName.isNotBlank()
}

@Immutable
@Serializable
data class AppSettings(
    val twoDFanDomain: String = "https://2dfan.com",
    val twoDFanCookie: String = "",
    val defaultSource: DataSourceMode = DataSourceMode.AUTO_2DFAN_FIRST,
    val darkTheme: Boolean = false,
    val playerNickname: String = "Galgame 旅人",
    // WebDAV Cloud Sync settings (password is never uploaded to remote cloud JSON)
    val webDavUrl: String = "",
    val webDavUsername: String = "",
    val webDavPassword: String = "",
    val webDavRemoteFile: String = "gallog_cloud_sync_v1.json",
    val webDavAutoSync: Boolean = false,
    val lastSyncAt: Long = 0L,
    val lastSyncSummary: String = "",
    // Windows Desktop Auto Tracker & System Tray settings
    val autoTrackGames: Boolean = true,
    val minimizeToTray: Boolean = true
) {
    val isWebDavConfigured: Boolean
        get() = webDavUrl.trim().isNotEmpty() &&
            webDavUsername.trim().isNotEmpty() &&
            webDavPassword.isNotEmpty()
}

@Immutable
@Serializable
data class BrandProfile(
    val brand: String,
    val summary: String,
    val source: String = "",
    val updatedAt: Long = System.currentTimeMillis()
)

@Serializable
data class BackupPayload(
    val version: Int = 1,
    val exportedAt: String = "",
    val settings: AppSettings = AppSettings(),
    val games: List<GameEntry> = emptyList(),
    val brandProfiles: Map<String, BrandProfile> = emptyMap(),
    val deletedGameIds: Map<String, Long> = emptyMap()
)

@Immutable
data class SearchCandidate(
    val externalId: String,
    val title: String,
    val originalTitle: String = "",
    val coverUrl: String = "",
    val subtitle: String = "",
    val source: String,
    val detailUrl: String = "",
    val isAdult: Boolean? = null
)
