package dev.aurefin.core.player

import kotlin.concurrent.Volatile

/**
 * Lightweight process-wide language selector for `:core:player-api` enum labels/descriptions,
 * synchronized by the app shell whenever [AppLanguage] changes (keeps `:core:player-api` free of
 * Compose/designsystem dependencies).
 */
object PlayerI18n {
    @Volatile
    var languageCode: String = "zh-CN"

    fun pick(zh: String, en: String, ja: String): String = when {
        languageCode.startsWith("en", ignoreCase = true) -> en
        languageCode.startsWith("ja", ignoreCase = true) -> ja
        else -> zh
    }
}
