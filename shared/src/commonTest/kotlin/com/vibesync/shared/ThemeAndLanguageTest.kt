package com.vibesync.shared

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertFalse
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
    fun retainedLocaleCatalogsHaveExpectedCoverageAndPlaceholderParity() {
        val translatedLocales = listOf(
            "ar", "bn-BD", "de-DE", "es-ES", "fr-FR",
            "pt-BR", "hi-IN", "ja-JP", "ko-KR", "it-IT", "id", "ru-RU", "tr-TR"
        )
        translatedLocales.forEach { locale ->
            assertTrue(
                StringCatalog.text("about_us_title", locale) != StringCatalog.text("about_us_title", "en-US"),
                "The retained locale must resolve its translated About title: $locale"
            )
        }
        val completeCatalogLocales = listOf(
            "de-DE", "es-ES", "fr-FR",
            "pt-BR", "hi-IN", "ja-JP", "ko-KR", "it-IT", "id", "ru-RU", "tr-TR"
        )
        completeCatalogLocales.forEach { locale ->
            assertTrue(
                StringCatalog.hasCompleteTranslation(locale),
                "The full catalog is missing a key or has a placeholder mismatch: $locale"
            )
        }
        val pendingBatch3BLocales = listOf("vi", "th", "zh-CN", "nl-NL", "te-IN", "ta-IN", "ml-IN", "kn-IN")
        pendingBatch3BLocales.forEach { locale ->
            assertFalse(StringCatalog.hasCompleteTranslation(locale), "Batch 3B locale should still use English fallback: $locale")
            assertEquals(
                StringCatalog.text("about_us_title", "en-US"),
                StringCatalog.text("about_us_title", locale),
                "Batch 3B locale should fall back to the English About title: $locale"
            )
            assertEquals(
                StringCatalog.text("feed.searchPlaceholder", "en-US"),
                StringCatalog.text("feed.searchPlaceholder", locale),
                "Batch 3B locale should fall back to the English search hint: $locale"
            )
        }
        assertEquals("Title", StringCatalog.text("editor.title", "en-US"))
        assertEquals("Preview", StringCatalog.text("editor.view", "en-US"))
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
