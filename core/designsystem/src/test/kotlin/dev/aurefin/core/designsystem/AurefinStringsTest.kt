package dev.aurefin.core.designsystem

import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class AurefinStringsTest {

    @Test
    fun `parses stored language tags and detects system defaults`() {
        assertEquals(AppLanguage.ZH_CN, AppLanguage.fromStorage("zh-CN"))
        assertEquals(AppLanguage.EN, AppLanguage.fromStorage("en"))
        assertEquals(AppLanguage.JA, AppLanguage.fromStorage("ja"))
        assertEquals(AppLanguage.EN, AppLanguage.fromStorage("EN"))
        assertEquals(AppLanguage.JA, AppLanguage.fromStorage("unknown", fallback = AppLanguage.JA))

        assertEquals(AppLanguage.ZH_CN, AppLanguage.detectSystemDefault(Locale.SIMPLIFIED_CHINESE))
        assertEquals(AppLanguage.JA, AppLanguage.detectSystemDefault(Locale.JAPANESE))
        assertEquals(AppLanguage.EN, AppLanguage.detectSystemDefault(Locale.US))
        assertEquals(AppLanguage.EN, AppLanguage.detectSystemDefault(Locale.GERMAN))
    }

    @Test
    fun `provides complete non-empty localized tables for zh, en, and ja`() {
        val tables = listOf(ZhCnStrings, EnStrings, JaStrings)
        tables.forEach { s ->
            assertTrue(s.navHome.isNotBlank())
            assertTrue(s.settingsTitle.isNotBlank())
            assertTrue(s.settingsLanguageTitle.isNotBlank())
            assertTrue(s.loginSubmit.isNotBlank())
            assertTrue(s.playerShortcutsTitle.isNotBlank())
        }
        assertNotEquals(ZhCnStrings.settingsTitle, EnStrings.settingsTitle)
        assertNotEquals(ZhCnStrings.settingsTitle, JaStrings.settingsTitle)
        assertNotEquals(EnStrings.settingsTitle, JaStrings.settingsTitle)
        assertEquals("简体中文", AppLanguage.ZH_CN.nativeLabel)
        assertEquals("English", AppLanguage.EN.nativeLabel)
        assertEquals("日本語", AppLanguage.JA.nativeLabel)
    }
}
