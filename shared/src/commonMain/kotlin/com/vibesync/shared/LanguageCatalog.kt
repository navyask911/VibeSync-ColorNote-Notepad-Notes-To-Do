package com.vibesync.shared

data class AppLanguage(
    val tag: String,
    val englishName: String
)

object LanguageCatalog {
    const val DEFAULT_LANGUAGE_TAG = "en"

    val supported: List<AppLanguage> = listOf(
        AppLanguage("en", "English"),
        AppLanguage("hi", "Hindi"),
        AppLanguage("bn", "Bengali"),
        AppLanguage("te", "Telugu"),
        AppLanguage("mr", "Marathi"),
        AppLanguage("ta", "Tamil"),
        AppLanguage("ur", "Urdu"),
        AppLanguage("gu", "Gujarati"),
        AppLanguage("kn", "Kannada"),
        AppLanguage("or", "Odia"),
        AppLanguage("ml", "Malayalam"),
        AppLanguage("pa", "Punjabi"),
        AppLanguage("as", "Assamese"),
        AppLanguage("ne", "Nepali"),
        AppLanguage("si", "Sinhala"),
        AppLanguage("ar", "Arabic"),
        AppLanguage("fa", "Persian"),
        AppLanguage("he", "Hebrew"),
        AppLanguage("id", "Indonesian"),
        AppLanguage("ms", "Malay"),
        AppLanguage("th", "Thai"),
        AppLanguage("vi", "Vietnamese"),
        AppLanguage("fil", "Filipino"),
        AppLanguage("zh-Hans", "Chinese (Simplified)"),
        AppLanguage("zh-Hant", "Chinese (Traditional)"),
        AppLanguage("ja", "Japanese"),
        AppLanguage("ko", "Korean"),
        AppLanguage("es", "Spanish"),
        AppLanguage("pt", "Portuguese"),
        AppLanguage("fr", "French"),
        AppLanguage("de", "German"),
        AppLanguage("it", "Italian"),
        AppLanguage("nl", "Dutch"),
        AppLanguage("sv", "Swedish"),
        AppLanguage("da", "Danish"),
        AppLanguage("no", "Norwegian"),
        AppLanguage("fi", "Finnish"),
        AppLanguage("pl", "Polish"),
        AppLanguage("cs", "Czech"),
        AppLanguage("sk", "Slovak"),
        AppLanguage("hu", "Hungarian"),
        AppLanguage("ro", "Romanian"),
        AppLanguage("bg", "Bulgarian"),
        AppLanguage("uk", "Ukrainian"),
        AppLanguage("ru", "Russian"),
        AppLanguage("tr", "Turkish"),
        AppLanguage("el", "Greek"),
        AppLanguage("sr", "Serbian"),
        AppLanguage("hr", "Croatian"),
        AppLanguage("sw", "Swahili"),
        AppLanguage("am", "Amharic"),
        AppLanguage("ha", "Hausa")
    )

    fun find(tag: String): AppLanguage =
        supported.firstOrNull { it.tag.equals(tag, ignoreCase = true) }
            ?: supported.first { it.tag == DEFAULT_LANGUAGE_TAG }
}

object StringCatalog {
    private val english = mapOf(
        "app.title" to "VibeSync",
        "app.subtitle" to "Useful by design. Private by principle.",
        "about_us_title" to "About Us",
        "about_us_mission_heading" to "Mission",
        "about_us_mission" to "Building Products & Connecting People with Privacy & Security. We build thoughtful Android applications and explore next-generation ideas in artificial intelligence, privacy, and security — creating technology that puts people first.",
        "about_us_ecosystem" to "Our Mobile Apps Ecosystem",
        "app_pdf_name" to "VibeSync All in ONE PDF Suite",
        "app_pdf_desc" to "A practical Android PDF utility designed to make everyday document tasks easier on the go.",
        "app_kids_name" to "Kids Drawing Studio",
        "app_kids_desc" to "A playful drawing and painting experience that gives children a simple space to explore creativity.",
        "app_dev_name" to "Developer Options Shortcut",
        "app_dev_desc" to "A convenient Android shortcut for users who want quicker access to Developer Options on their devices.",
        "app_av_name" to "SafeMobile Antivirus",
        "app_av_desc" to "A next-generation mobile security and antivirus app currently in development. Stay tuned!",
        "about_us_website" to "Visit our Website",
        "about_us_more_apps" to "More apps on Google Play",
        "settings.theme" to "Theme",
        "settings.language" to "Language",
        "status.foundation" to "Multiplatform foundation",
        "navigation.notes" to "Notes Feed",
        "navigation.calendar" to "Calendar View",
        "navigation.archive" to "Archive",
        "navigation.trash" to "Trash Bin",
        "navigation.backupVault" to "Backup & Vault",
        "navigation.settings" to "Settings",
        "navigation.emptyNotes" to "Your local notes will appear here.",
        "navigation.noteRoutePlaceholder" to "This note route is ready for later note-detail navigation. Editing is outside Phase 1 Step 3.",
        "navigation.placeholder" to "This area is a navigation placeholder. Its feature is outside Phase 1 Step 3.",
        "navigation.databaseLoading" to "Opening your encrypted local notes database…",
        "navigation.databaseFailure" to "The encrypted local database is unavailable. No unencrypted fallback was opened.",
        "settings.appearance" to "Appearance",
        "settings.languageHelp" to "The language selector changes at runtime. English is used when a translation is not yet available.",
        "editor.newText" to "New text note",
        "editor.newChecklist" to "New checklist",
        "editor.title" to "Title",
        "editor.body" to "Start writing…",
        "editor.words" to "words",
        "editor.characters" to "characters",
        "editor.ruledLines" to "Ruled lines",
        "editor.undo" to "Undo",
        "editor.redo" to "Redo",
        "editor.bold" to "Bold",
        "editor.italic" to "Italic",
        "editor.underline" to "Underline",
        "editor.highlight" to "Highlight",
        "editor.bullets" to "Bullet list",
        "editor.find" to "Find in note",
        "editor.findPlaceholder" to "Find text",
        "editor.color" to "Color",
        "editor.pin" to "Pin",
        "editor.unpin" to "Unpin",
        "editor.reminder" to "Reminder",
        "editor.lock" to "Lock",
        "editor.unlock" to "Unlock",
        "editor.edit" to "Edit",
        "editor.view" to "View",
        "editor.saved" to "Saved",
        "editor.saving" to "Saving…",
        "editor.saveFailed" to "Save failed",
        "editor.checklistAdd" to "Add item",
        "editor.moveChecked" to "Move Checked to Bottom",
        "editor.uncheckAll" to "Uncheck All",
        "editor.delete" to "Delete",
        "editor.dragToReorder" to "Drag to reorder",
        "editor.reminderRecordOnly" to "This stores a local reminder record only. Notifications are planned for Phase 3.",
        "editor.selectDate" to "Choose reminder date",
        "editor.cancel" to "Cancel",
        "editor.saveReminder" to "Save reminder",
        "editor.reminderSet" to "Reminder record saved locally",
        "editor.noteMissing" to "This note is no longer available.",
        "editor.loading" to "Opening note…",
        "editor.completed" to "Completed",
        "editor.noMatches" to "No matches",
        "editor.matches" to "matches"
    )

    // Additional language maps are added as reviewed translations become available.
    fun text(key: String, languageTag: String): String {
        val localized = translations[languageTag]?.get(key)
        return localized ?: english[key] ?: key
    }

    private val translations: Map<String, Map<String, String>> = emptyMap()
}
