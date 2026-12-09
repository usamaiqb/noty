package com.noty.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppLanguageTest {

    private val tags = listOf("en", "cs", "de", "es", "zh-CN")

    @Test
    fun `a tag the system reports matches by tag, then by language`() {
        assertEquals("zh-CN", AppLanguage.matchTag("zh-CN", tags))
        assertEquals("en", AppLanguage.matchTag("en-US", tags))
        assertEquals("en", AppLanguage.matchTag("en-GB", tags))
        assertEquals("de", AppLanguage.matchTag("de-AT", tags))
        assertNull(AppLanguage.matchTag("ja", tags))
    }

    @Test
    fun `each language is named in its own language`() {
        assertEquals("Deutsch", AppLanguage.displayName("de"))
        assertEquals("Čeština", AppLanguage.displayName("cs"))
    }
}
