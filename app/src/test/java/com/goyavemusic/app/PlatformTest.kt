package com.goyavemusic.app

import org.junit.Assert.assertTrue
import org.junit.Test

class PlatformTest {
    @Test
    fun platformsUseHttps() {
        assertTrue(Platform.entries.all { it.url.startsWith("https://") })
    }
}
