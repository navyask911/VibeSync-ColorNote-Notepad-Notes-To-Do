package com.vibesync.android.navigation

import androidx.appcompat.app.AppCompatDelegate
import com.vibesync.shared.LanguageCatalog
import com.vibesync.shared.StringCatalog

/** Current per-app locale for Android surfaces that are not hosted by Compose. */
fun currentAndroidUiLanguageTag(): String =
    AppCompatDelegate.getApplicationLocales().toLanguageTags()
        .substringBefore(',')
        .takeIf { it.isNotBlank() }
        ?: LanguageCatalog.DEFAULT_ANDROID_APPLICATION_LOCALE_TAG

fun currentAndroidUiText(key: String, vararg arguments: Any?): String =
    StringCatalog.text(key, currentAndroidUiLanguageTag(), *arguments)
