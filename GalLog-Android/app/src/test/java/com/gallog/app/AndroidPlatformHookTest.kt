package com.gallog.app

import com.gallog.app.data.GameEntry
import com.gallog.app.data.GameStatus
import com.gallog.app.data.LocalizationHelper
import com.gallog.app.ui.viewmodel.GalLogUiState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class AndroidPlatformHookTest {

    @After
    fun tearDown() {
        LocalizationHelper.platformSimplifiedTransliterator = null
    }

    @Test
    fun sharedKmpModelsAndPlatformTransliteratorHook_workFromAndroidAppModule() {
        LocalizationHelper.platformSimplifiedTransliterator = { it.replace("體", "体") }
        assertEquals("繁体中文", LocalizationHelper.toSimplifiedChinese("繁體中文"))

        val state = GalLogUiState(
            isLoading = false,
            games = listOf(GameEntry(id = "kmp-1", title = "KMP 共享模块校验", status = GameStatus.CLEARED))
        )
        assertEquals(1, state.filteredGames.size)
    }
}
