package com.opendroid.ai.core.network

import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class NetworkLockTest {
    @Test fun `only openrouter over https is allowed`() {
        assertEquals(setOf("openrouter.ai"), NetworkLock.ALLOWED_HOSTS)
        assertTrue(NetworkLock.isAllowed("https", "openrouter.ai"))
        assertFalse(NetworkLock.isAllowed("http", "openrouter.ai"))
        assertFalse(NetworkLock.isAllowed("https", "api.openai.com"))
        assertFalse(NetworkLock.isAllowed("https", "openrouter.ai.evil.example"))
        assertFalse(NetworkLock.isAllowed("https", "wttr.in"))
        assertFalse(NetworkLock.isAllowed("https", "huggingface.co"))
    }

    @Test fun `a request to another host is refused before any connection`() {
        val client = NetworkLock.newClient()
        for (url in listOf("https://wttr.in/x", "https://api.elevenlabs.io/", "http://127.0.0.1:9/", "https://huggingface.co/")) {
            try {
                client.newCall(Request.Builder().url(url).build()).execute().close()
                fail("expected block for $url")
            } catch (e: NetworkLock.BlockedHostException) {
                // expected
            }
        }
    }
}
