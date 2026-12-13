package com.gallog.app.data

import android.content.Context
import android.os.Build

/**
 * Installs Android API 29+ ICU Traditional->Simplified transliteration onto [LocalizationHelper]
 * while keeping the shared KMP module free of Android SDK dependencies.
 */
fun installAndroidLocalizationTransliterator() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && LocalizationHelper.platformSimplifiedTransliterator == null) {
        LocalizationHelper.platformSimplifiedTransliterator = { text ->
            android.icu.text.Transliterator.getInstance("Traditional-Simplified").transliterate(text)
        }
    }
}

/**
 * Android convenience factory resolving app-internal [Context.getFilesDir] storage.
 */
fun LocalRepository(context: Context): LocalRepository {
    installAndroidLocalizationTransliterator()
    return LocalRepository(context.filesDir)
}
