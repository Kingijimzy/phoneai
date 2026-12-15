package com.phoneai.app

import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionThermalTest {
    @Test fun coolPhoneNeedsNoAdvice() = assertNull(OrionThermal.advice(34.0, 0))
    @Test fun warmPhoneIsToldToOffload() { val a = OrionThermal.advice(41.0, 0); assertTrue(a != null && a.contains("Offload") && a.contains("warm")) }
    @Test fun thermalStatusAloneTriggers() = assertTrue(OrionThermal.advice(0.0, 3)!!.contains("very hot"))
}
