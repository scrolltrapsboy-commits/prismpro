package com.prism.glass

import com.prism.glass.ble.Blocked
import com.prism.glass.ble.Nordic
import com.prism.glass.ble.Safety
import com.prism.glass.ble.Uuids
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.UUID

class NordicTest {
    private val v = JSONObject(javaClass.classLoader!!.getResourceAsStream("nordic_vectors.json")!!.bufferedReader().readText())
    private fun h(b: ByteArray) = Nordic.hex(b)

    @Test fun simpleFrames() {
        assertEquals(v.getString("battery"), h(Nordic.battery()))
        assertEquals(v.getString("clock_24h_true"), h(Nordic.clock24h(true)))
        assertEquals(v.getString("clock_24h_false"), h(Nordic.clock24h(false)))
        assertEquals(v.getString("phone_type"), h(Nordic.setPhoneType()))
        assertEquals(v.getString("enable_alerts"), h(Nordic.enableAppAlerts()))
        assertEquals(v.getString("vibrate"), h(Nordic.vibrate()))
        assertEquals(v.getString("hr_on"), h(Nordic.liveHeartRate(true)))
        assertEquals(v.getString("hr_off"), h(Nordic.liveHeartRate(false)))
        assertEquals(v.getString("steps_on"), h(Nordic.liveSteps(true)))
        assertEquals(v.getString("steps_off"), h(Nordic.liveSteps(false)))
        assertEquals(v.getString("select_face_996"), h(Nordic.selectFace(996)))
    }

    @Test fun time() {
        assertEquals(v.getString("set_time_ist"), h(Nordic.setTime(2026, 12, 4, 1, 40, 5, 330)))
        assertEquals(v.getString("set_time_west"), h(Nordic.setTime(2026, 1, 9, 23, 5, 59, -210)))
    }

    @Test fun notification() {
        assertEquals(v.getString("notify_basic"), h(Nordic.notification(8, "Hanu", "New instant")))
        assertEquals(v.getString("notify_clean"), h(Nordic.notification(18, "Line1\\nLine2", "a\\nb")))
        assertEquals(v.getString("notify_limit"), h(Nordic.notification(18, "é".repeat(60), "x".repeat(300))))
        val long = Nordic.notification(18, "é".repeat(60), "x".repeat(300))
        assertEquals(150, long.size)
        assertTrue(long.size - 4 <= 146)
    }

    @Test fun safetyAllowsOnlyKnownFrames() {
        Safety.checkFrame(Nordic.battery())
        Safety.checkFrame(Nordic.notification(18, "a", "b"))
        try { Safety.checkFrame(Nordic.frame(0, 0x80)); fail("00 80 must be blocked") } catch (_: Blocked) {}
        try { Safety.checkFrame(Nordic.frame(6, 0x01)); fail("group 6 must be blocked") } catch (_: Blocked) {}
    }

    @Test fun safetyRefusesOtaTargets() {
        Safety.checkTarget(Uuids.NUS_WRITE)
        for (s in listOf("d0ff", "6287", "ffd1")) {
            val u = UUID.fromString("0000$s-0000-1000-8000-00805f9b34fb")
            try { Safety.checkTarget(u); fail("$s must be refused") } catch (_: Blocked) {}
        }
    }
}
