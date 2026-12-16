package com.vibesync.shared

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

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
    fun exposesExactlyNineStickyColors() {
        assertEquals(9, StickyNotePalette.colors.size)
        assertEquals(9, StickyNotePalette.colors.map { it.name }.toSet().size)
    }

    @Test
    fun exposesFiftyTwoUniqueLanguagesWithEnglishFallback() {
        assertEquals(52, LanguageCatalog.supported.size)
        assertEquals(52, LanguageCatalog.supported.map { it.tag.lowercase() }.toSet().size)
        assertEquals("en", LanguageCatalog.find("unsupported").tag)
        assertTrue(StringCatalog.text("app.title", "unsupported") == "VibeSync")
        assertFalse(LanguageCatalog.supported.none { it.tag == "en" })
    }
}
