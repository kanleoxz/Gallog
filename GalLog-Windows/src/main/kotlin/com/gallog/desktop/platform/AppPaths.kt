package com.gallog.desktop.platform

import java.io.File

/**
 * Resolves standard Windows user data & cache directories for GalLog:
 * - Data directory: `%APPDATA%\GalLog` (fallback: `~/.gallog`)
 *   - `gallog_database_v1.json`
 *   - `images/` (locally imported covers & character portraits)
 * - Cache directory: `%LOCALAPPDATA%\GalLog\cache` (fallback: `<dataDir>/cache`)
 *   - `images/` (HTTP artwork disk cache)
 *   - `posters/` (rendered recommendation / stats / archive PNGs)
 */
object AppPaths {

    val dataDir: File by lazy {
        val appData = System.getenv("APPDATA")?.takeIf { it.isNotBlank() }
        val base = if (appData != null) {
            File(appData, "GalLog")
        } else {
            File(System.getProperty("user.home"), ".gallog")
        }
        base.apply { mkdirs() }
    }

    val cacheDir: File by lazy {
        val localAppData = System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() }
        val base = if (localAppData != null) {
            File(localAppData, "GalLog\\cache")
        } else {
            File(dataDir, "cache")
        }
        base.apply { mkdirs() }
    }

    val importedImagesDir: File
        get() = File(dataDir, "images").apply { mkdirs() }

    val imageCacheDir: File
        get() = File(cacheDir, "images").apply { mkdirs() }

    val postersCacheDir: File
        get() = File(cacheDir, "posters").apply { mkdirs() }
}
