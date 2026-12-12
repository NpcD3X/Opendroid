package com.opendroid.ai.core.security

import android.app.Activity
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class GateActivityProviderTest {

    private fun activity(): Activity = Robolectric.buildActivity(Activity::class.java).get()

    @Test fun `nothing is attached to begin with`() {
        assertNull(GateActivityProvider().current)
    }

    @Test fun `attach then detach of the same activity clears it`() {
        val provider = GateActivityProvider()
        val a = activity()

        provider.attach(a)
        assertSame(a, provider.current)
        provider.detach(a)

        assertNull(provider.current)
    }

    @Test fun `an old instance detaching does not clear a newer one`() {
        val provider = GateActivityProvider()
        val old = activity()
        val newer = activity()

        provider.attach(old)
        provider.attach(newer)
        provider.detach(old)

        assertSame(newer, provider.current)
    }

    @Test fun `detaching an activity that was never attached changes nothing`() {
        val provider = GateActivityProvider()
        val a = activity()
        val other = activity()

        provider.attach(a)
        provider.detach(other)

        assertSame(a, provider.current)
    }
}
