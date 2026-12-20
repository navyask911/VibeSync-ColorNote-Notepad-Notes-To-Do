package com.vibesync.android

import android.content.res.Configuration
import android.os.LocaleList
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RetainedLocaleResourcesTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private val resourceNames = listOf(
        "app_name",
        "about_us_title",
        "about_us_mission_heading",
        "about_us_mission",
        "about_us_ecosystem",
        "app_pdf_name",
        "app_pdf_desc",
        "app_kids_name",
        "app_kids_desc",
        "app_dev_name",
        "app_dev_desc",
        "app_av_name",
        "app_av_desc",
        "about_us_website",
        "about_us_more_apps",
        "widget_quick_sticky_shortcut",
        "widget_vibe_sync_unavailable",
        "widget_database_unavailable",
        "widget_choose_pinned_note",
        "widget_choose_checklist",
        "widget_no_active_pinned_notes",
        "widget_no_active_checklist_notes",
        "widget_locked_note_number",
        "widget_untitled_checklist",
        "widget_untitled_note",
        "widget_new_color_note",
        "widget_new_color_checklist",
        "widget_checklist_title",
        "widget_locked_note",
        "widget_locked_note_hint",
        "widget_no_checklist_items",
        "widget_new_note",
        "widget_pinned_note",
        "widget_pin_note_prompt",
        "widget_choose_pinned_in_settings",
        "widget_add_checklist_prompt",
        "widget_done"
    )

    private val retainedLocales = listOf(
        "en-US", "es-ES", "pt-BR", "hi-IN", "ar", "de-DE", "fr-FR",
        "ja-JP", "ko-KR", "it-IT", "id", "ru-RU", "tr-TR", "vi", "th",
        "zh-CN", "nl-NL", "bn-BD", "te-IN", "ta-IN", "ml-IN", "kn-IN"
    )

    private fun formatTokens(value: String): List<String> =
        Regex("%[0-9]+[$][sd]").findAll(value).map { it.value }.sorted().toList()

    @Test
    fun retainedAndroidResourcesKeepAllKeysAndFormatPlaceholders() {
        assertEquals("Expected exactly 37 Android string resources", 37, resourceNames.size)
        assertEquals("Expected exactly 22 supported locales", 22, retainedLocales.size)
        val baseResources = context.resources
        val resourceIds = resourceNames.associateWith { name ->
            val id = baseResources.getIdentifier(name, "string", context.packageName)
            assertTrue("Missing default Android string resource: $name", id != 0)
            id
        }

        val englishConfiguration = Configuration(baseResources.configuration).apply {
            setLocales(LocaleList.forLanguageTags("en-US"))
        }
        val englishResources = context.createConfigurationContext(englishConfiguration).resources
        val englishValues = resourceIds.mapValues { (_, id) -> englishResources.getString(id) }
        val englishAboutTitle = englishValues.getValue("about_us_title")

        retainedLocales.forEach { locale ->
            val configuration = Configuration(baseResources.configuration).apply {
                setLocales(LocaleList.forLanguageTags(locale))
            }
            val localizedResources = context.createConfigurationContext(configuration).resources
            resourceIds.forEach { (name, id) ->
                assertEquals(
                    "Format placeholders differ for $name in $locale",
                    formatTokens(englishValues.getValue(name)),
                    formatTokens(localizedResources.getString(id))
                )
            }
            if (locale != "en-US") {
                assertTrue(
                    "Android resources did not resolve the retained $locale translation folder",
                    localizedResources.getString(resourceIds.getValue("about_us_title")) != englishAboutTitle
                )
            }
        }
    }
}
