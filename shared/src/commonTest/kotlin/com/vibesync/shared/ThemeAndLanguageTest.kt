package com.vibesync.shared

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import androidx.compose.ui.text.font.FontFamily

class ThemeAndLanguageTest {
    @Test
    fun exposesExactlyThreeNamedThemes() {
        assertEquals(
            setOf(
                VibeTheme.PRIVACY_CLARITY,
                VibeTheme.CYBER_SECURE,
                VibeTheme.SAFETY_WARMTH
            ),
            ThemeCatalog.themes.map { it.id }.toSet()
        )
    }

    @Test
    fun allMaterialTypographySlotsUseSerifFamily() {
        val slots = listOf(
            VibeSyncTypography.displayLarge, VibeSyncTypography.displayMedium, VibeSyncTypography.displaySmall,
            VibeSyncTypography.headlineLarge, VibeSyncTypography.headlineMedium, VibeSyncTypography.headlineSmall,
            VibeSyncTypography.titleLarge, VibeSyncTypography.titleMedium, VibeSyncTypography.titleSmall,
            VibeSyncTypography.bodyLarge, VibeSyncTypography.bodyMedium, VibeSyncTypography.bodySmall,
            VibeSyncTypography.labelLarge, VibeSyncTypography.labelMedium, VibeSyncTypography.labelSmall
        )
        assertTrue(slots.all { it.fontFamily == FontFamily.Serif })
    }

    @Test
    fun canonicalEnglishCatalogContainsTheCompleteNewUiAndFormatsPlaceholders() {
        val requiredKeys = setOf(
            "settings.advertisingPrivacyTitle",
            "feed.searchAccessibility",
            "editor.offlineSpeechPackRequiredDescription",
            "backup.restoreComplete",
            "calendar.writeDailyJournal",
            "reminder.pinMode",
            "vault.enableBiometricDescription",
            "welcome.privacyTagline",
            "theme.privacy_clarity",
            "color.yellow",
            "notification.markDone"
        )
        assertEquals(441, StringCatalog.englishKeys.size)
        assertTrue(StringCatalog.englishKeys.containsAll(requiredKeys))
        assertEquals("All colors (9)", StringCatalog.text("feed.allColors", "en-US", 9))
        assertEquals("Copy of Meeting", StringCatalog.text("feed.copyOfTitle", "xx-XX", "Meeting"))
        assertEquals("Scale: 90%", StringCatalog.text("settings.scalePercent", "en-US", 90))
        assertEquals(
            "Imported 3 notes from notes.vibesync; 2 unsupported/deleted/folder records skipped.",
            StringCatalog.text("backup.importedNotes", "en-US", 3, "notes.vibesync", 2)
        )
        assertEquals("not.a.catalog.key", StringCatalog.text("not.a.catalog.key", "unsupported"))
    }

    @Test
    fun allTwentyTwoLocaleCatalogsHaveCompleteKeysAndPlaceholderParity() {
        val expectedLocales = listOf(
            "en-US", "es-ES", "pt-BR", "hi-IN", "ar", "de-DE", "fr-FR",
            "ja-JP", "ko-KR", "it-IT", "id", "ru-RU", "tr-TR", "vi", "th",
            "zh-CN", "nl-NL", "bn-BD", "te-IN", "ta-IN", "ml-IN", "kn-IN"
        )
        assertEquals(expectedLocales, LanguageCatalog.supported.map { it.tag })
        assertEquals(22, expectedLocales.size)
        assertEquals(441, StringCatalog.englishKeys.size)
        expectedLocales.forEach { locale ->
            assertTrue(
                StringCatalog.hasCompleteTranslation(locale),
                "The 441-key catalog is incomplete or has a placeholder mismatch: $locale"
            )
        }
        expectedLocales.filterNot { it == "en-US" }.forEach { locale ->
            assertTrue(
                StringCatalog.text("about_us_title", locale) != StringCatalog.text("about_us_title", "en-US"),
                "The locale must resolve its translated About title: $locale"
            )
        }
        assertEquals("Title", StringCatalog.text("editor.title", "en-US"))
        assertEquals("Preview", StringCatalog.text("editor.view", "en-US"))
    }

    @Test
    fun backupAndFirstLaunchCopyIsLocalizedForAllTwentyTwoLocales() {
        val copyKeys = listOf(
            "backup.screenTitle",
            "backup.portableTitle",
            "backup.portableDescription",
            "backup.restoreArchive",
            "backup.importTitle",
            "backup.importDescription",
            "welcome.importHeading",
            "welcome.importDescription",
            "welcome.continue",
            "navigation.emptyNotes"
        )
        val english = copyKeys.associateWith { StringCatalog.text(it, "en-US") }
        LanguageCatalog.supported.forEach { locale ->
            copyKeys.forEach { key ->
                val value = StringCatalog.text(key, locale.tag)
                assertTrue("Missing localized backup/welcome copy for $key in ${locale.tag}", value.isNotBlank())
                assertTrue("Backup/welcome copy fell back to English for $key in ${locale.tag}", value != english.getValue(key) || locale.tag == "en-US")
            }
        }
        assertEquals(441, StringCatalog.englishKeys.size)
    }

    @Test
    fun exposesExactlyNineStickyColors() {
        assertEquals(9, StickyNotePalette.colors.size)
        assertEquals(9, StickyNotePalette.colors.map { it.name }.toSet().size)
    }

    @Test
    fun exposesExactlyTwentyTwoLocalesWithEnglishFallback() {
        val expectedTags = listOf("en-US", "es-ES", "pt-BR", "hi-IN", "ar", "de-DE", "fr-FR", "ja-JP", "ko-KR", "it-IT", "id", "ru-RU", "tr-TR", "vi", "th", "zh-CN", "nl-NL", "bn-BD", "te-IN", "ta-IN", "ml-IN", "kn-IN")
        assertEquals(expectedTags, LanguageCatalog.supported.map { it.tag })
        assertEquals(22, LanguageCatalog.supported.size)
        assertEquals(22, LanguageCatalog.supported.map { it.tag.lowercase() }.toSet().size)
        assertEquals("en-US", LanguageCatalog.find("unsupported").tag)
        assertEquals("en-US", LanguageCatalog.findAndroidApplicationLocale("unsupported").tag)
        assertTrue(StringCatalog.text("app.title", "unsupported") == "VibeSync")
    }
}
