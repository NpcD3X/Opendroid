package com.opendroid.ai.core.service

import android.content.pm.ServiceInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ForegroundStartTest {

    // ForegroundServiceStartNotAllowedException is an IllegalStateException; the stub
    // android.jar can't construct it on the JVM, so the tests throw its supertype.
    private fun notAllowed() = IllegalStateException("startForeground() not allowed due to mAllowStartForeground false")

    @Test
    fun `android 14 and later start as special use only, never microphone`() {
        assertEquals(listOf(ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE), ForegroundStart.typesFor(sdk = 35))
        assertEquals(listOf(ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE), ForegroundStart.typesFor(sdk = 34))
    }

    @Test
    fun `older versions start untyped`() {
        assertEquals(listOf<Int?>(null), ForegroundStart.typesFor(sdk = 33))
        assertEquals(listOf<Int?>(null), ForegroundStart.typesFor(sdk = 29))
    }

    @Test
    fun `an allowed start is reported as started`() {
        val attempted = mutableListOf<Int?>()

        val started = ForegroundStart.startFirstAllowed(ForegroundStart.typesFor(sdk = 35)) { type -> attempted += type }

        assertTrue(started)
        assertEquals(listOf<Int?>(ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE), attempted)
    }

    @Test
    fun `a sticky restart refused for every type reports failure instead of throwing`() {
        val started = ForegroundStart.startFirstAllowed(ForegroundStart.typesFor(sdk = 35)) {
            throw notAllowed()
        }

        assertFalse(started)
    }

    @Test
    fun `a refused start on android 12 and 13 reports failure instead of throwing`() {
        val started = ForegroundStart.startFirstAllowed(ForegroundStart.typesFor(sdk = 31)) {
            throw notAllowed()
        }

        assertFalse(started)
    }

    @Test
    fun `a security exception on start reports failure instead of throwing`() {
        val started = ForegroundStart.startFirstAllowed(ForegroundStart.typesFor(sdk = 34)) {
            throw SecurityException("not allowed")
        }

        assertFalse(started)
    }
}
