package com.goyavemusic.app

import org.junit.Assert.*
import org.junit.Test

class LinksTest {
    @Test
    fun onlyHttpsProviderHostsStayInApp() {
        assertTrue(isTrusted("https", "open.spotify.com"))
        assertFalse(isTrusted("http", "open.spotify.com"))
        assertFalse(isTrusted("https", "evilspotify.com"))
    }
}
