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
        "settings.theme" to "Theme",
        "settings.language" to "Language",
        "status.foundation" to "Multiplatform foundation"
    )

    // Additional language maps are added as reviewed translations become available.
    fun text(key: String, languageTag: String): String {
        val localized = translations[languageTag]?.get(key)
        return localized ?: english[key] ?: key
    }

    private val translations: Map<String, Map<String, String>> = emptyMap()
}
