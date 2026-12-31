package com.nightdash.app

import com.nightdash.app.dim.DimController
import com.nightdash.app.power.IgnitionMonitor
import com.nightdash.app.power.TripTracker
import com.nightdash.app.projection.Projection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NightDashCoreTest {

    @Test
    fun ignitionClassifierHandlesKnownSignalsAndMicrontekExtras() {
        assertEquals(IgnitionMonitor.Event.ON, IgnitionMonitor.classifyAction("com.fyt.boot.ACCON", null))
        assertEquals(IgnitionMonitor.Event.OFF, IgnitionMonitor.classifyAction("com.fyt.boot.ACCOFF", null))
        assertEquals(IgnitionMonitor.Event.ON, IgnitionMonitor.classifyAction("com.microntek.acc", "on"))
        assertEquals(IgnitionMonitor.Event.OFF, IgnitionMonitor.classifyAction("com.microntek.acc", "0"))
        assertNull(IgnitionMonitor.classifyAction("com.unknown.action", null))
        assertEquals(15, IgnitionMonitor.ALL_ACTIONS.size)
    }

    @Test
    fun sunsetCalculatorProducesReasonableTimesForLahore() {
        val result = DimController.computeSunriseSunsetMinutes(
            year = 2026,
            month1Based = 12,
            dayOfMonth = 30,
            latitudeDeg = 31.5204,
            longitudeDeg = 74.3587,
            timeZoneOffsetHours = 5.0
        )
        assertNotNull(result)
        val (sunrise, sunset) = result!!
        // Winter sunrise in Lahore ~6:45-7:20 (405-440m), sunset ~16:50-17:30 (1010-1050m)
        assertTrue("Expected sunrise around 07:00, got $sunrise", sunrise in 390..460)
        assertTrue("Expected sunset around 17:05, got $sunset", sunset in 990..1060)
    }

    @Test
    fun projectionInferenceDistinguishesCarPlayAndAndroidAuto() {
        assertEquals("CarPlay", Projection.inferDisplayType("com.zlink.carplay", "ZLink"))
        assertEquals("Android Auto", Projection.inferDisplayType("com.openheadunit", "Open Headunit"))
    }

    @Test
    fun tripSummaryHidesDistanceWhenNoGpsFix() {
        assertEquals("14 minutes today", TripTracker.Summary(14, null).format())
        assertEquals("1 minute today", TripTracker.Summary(1, 0f).format())
        assertEquals("34 minutes, 12.8 km today", TripTracker.Summary(34, 12.8f).format())
    }
}
