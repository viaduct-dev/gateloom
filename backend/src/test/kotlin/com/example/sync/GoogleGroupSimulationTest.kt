package com.example.sync

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class GoogleGroupSimulationTest {
    @Test
    fun `simulation accepts only its fixture and cannot cross into live groups`() {
        assertEquals(GoogleGroupSimulation.GROUP_ID,
            GoogleGroupSimulation.lookup("gateloom.test", "docs@gateloom.test").id())
        assertThrows(IllegalArgumentException::class.java) { GoogleGroupSimulation.lookup("example.com", "docs@example.com") }
        assertThrows(IllegalArgumentException::class.java) { GoogleGroupSimulation.validateTarget("real-google-id", true) }
        assertThrows(IllegalArgumentException::class.java) { GoogleGroupSimulation.validateTarget(GoogleGroupSimulation.GROUP_ID, false) }
        GoogleGroupSimulation.validateTarget("real-google-id", false)
    }

    @Test
    fun `simulation preserves fixtures and reports only managed additions and removals`() {
        val desired = setOf("alice@gateloom.test", "owner@gateloom.test", "unmanaged@gateloom.test")
        assertEquals(setOf("alice@gateloom.test"), GoogleGroupSimulation.plan(desired, emptyMap()).managed)
        assertEquals(setOf("owner@gateloom.test", "unmanaged@gateloom.test"), GoogleGroupSimulation.plan(desired, emptyMap()).preserved)
        val previous = mapOf("alice@gateloom.test" to "alice-id")
        assertTrue(GoogleGroupSimulation.summary(emptySet(), previous).contains("remove: alice@gateloom.test"))
        assertTrue(GoogleGroupSimulation.summary(desired, previous).contains("add: none; remove: none"))
    }
}
