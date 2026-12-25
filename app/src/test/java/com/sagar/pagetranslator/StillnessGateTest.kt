package com.sagar.pagetranslator

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StillnessGateTest {
    private val gate = StillnessGate()

    @Test fun waitsOutTheTapEvenWhenStill() {
        assertFalse(gate.ready(999))
        assertTrue(gate.ready(1000))
    }

    @Test fun waitsForStillnessAfterMotion() {
        gate.onMotion(0.3f, 1200)
        gate.onMotion(0.01f, 1400)
        assertFalse(gate.ready(1500))
        assertTrue(gate.ready(1600))
    }

    @Test fun neverWaitsPastTheLimit() {
        gate.onMotion(1f, 2990)
        assertFalse(gate.ready(2999))
        assertTrue(gate.ready(3000))
    }
}
