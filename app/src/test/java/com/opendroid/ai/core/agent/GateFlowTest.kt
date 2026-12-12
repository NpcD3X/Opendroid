package com.opendroid.ai.core.agent

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GateFlowTest {

    @Test fun `a second start while one is in flight does nothing`() {
        val flight = SingleFlight()

        val first = flight.tryStart()
        assertNotNull(first)
        assertNull(flight.tryStart())
        assertNull(flight.tryStart())

        first!!.invoke()
        assertNotNull(flight.tryStart())
    }

    @Test fun `releasing twice does not free a newer holder`() {
        val flight = SingleFlight()
        val first = flight.tryStart()!!
        first()
        val second = flight.tryStart()
        assertNotNull(second)

        first() // stale handle, already released

        assertNull(flight.tryStart())
        second!!.invoke()
        assertNotNull(flight.tryStart())
    }

    @Test fun `a denied gate runs nothing and cancels nothing`() = runBlocking {
        val events = mutableListOf<String>()

        val ran = runAfterGate(
            gate = { events += "gate"; false },
            onAllowed = { events += "cancel old task" },
            body = { events += "body" }
        )

        assertFalse(ran)
        assertEquals(listOf("gate"), events)
    }

    @Test fun `an allowed gate cancels the old task only after it, then runs`() = runBlocking {
        val events = mutableListOf<String>()

        val ran = runAfterGate(
            gate = { events += "gate"; true },
            onAllowed = { events += "cancel old task" },
            body = { events += "body" }
        )

        assertTrue(ran)
        assertEquals(listOf("gate", "cancel old task", "body"), events)
    }
}
