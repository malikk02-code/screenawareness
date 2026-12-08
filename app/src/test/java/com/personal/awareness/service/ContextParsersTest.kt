package com.personal.awareness.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ContextParsersTest {

    @Test
    fun sanitizeUrl_stripsQueryParamsAndWww() {
        val result = ContextParsers.sanitizeUrl("https://www.github.com/owner/repo/issues?token=secret123#top")
        assertEquals("github.com", result?.domain)
        assertEquals("github.com/owner/repo", result?.displayUrl)
    }

    @Test
    fun sanitizeUrl_handlesDomainWithoutScheme() {
        val result = ContextParsers.sanitizeUrl("developer.android.com/jetpack/compose/tutorial?hl=id")
        assertEquals("developer.android.com", result?.domain)
        assertEquals("developer.android.com/jetpack/compose", result?.displayUrl)
    }

    @Test
    fun sanitizeUrl_ignoresInternalPagesAndSearchText() {
        assertNull(ContextParsers.sanitizeUrl("brave://settings"))
        assertNull(ContextParsers.sanitizeUrl("chrome://newtab"))
        assertNull(ContextParsers.sanitizeUrl("about:blank"))
        assertNull(ContextParsers.sanitizeUrl("Search or type URL"))
        assertNull(ContextParsers.sanitizeUrl(""))
    }
}
