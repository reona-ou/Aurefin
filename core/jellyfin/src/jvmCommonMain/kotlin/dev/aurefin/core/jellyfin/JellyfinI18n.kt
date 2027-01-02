package dev.aurefin.core.jellyfin

/**
 * Lightweight process-wide language selector for `:core:jellyfin` domain labels and error messages,
 * synchronized by the app shell whenever [AppLanguage] changes.
 */
object JellyfinI18n {
    @Volatile
    var languageCode: String = "zh-CN"

    fun pick(zh: String, en: String, ja: String): String = when {
        languageCode.startsWith("en", ignoreCase = true) -> en
        languageCode.startsWith("ja", ignoreCase = true) -> ja
        else -> zh
    }
}
