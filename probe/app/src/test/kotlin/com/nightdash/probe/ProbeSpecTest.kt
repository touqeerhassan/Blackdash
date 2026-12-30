package com.nightdash.probe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProbeSpecTest {

    @Test
    fun ignitionActionsIncludeAllFifteenCandidates() {
        assertEquals(15, ProbeSpec.IGNITION_ACTIONS.size)
        assertTrue(ProbeSpec.IGNITION_ACTIONS.contains("com.fyt.boot.ACCON"))
        assertTrue(ProbeSpec.IGNITION_ACTIONS.contains("com.fyt.boot.ACCOFF"))
        assertTrue(ProbeSpec.IGNITION_ACTIONS.contains("com.glsx.boot.ACCON"))
        assertTrue(ProbeSpec.IGNITION_ACTIONS.contains("com.cayboy.action.ACC_ON"))
        assertTrue(ProbeSpec.IGNITION_ACTIONS.contains("com.carboy.action.ACC_ON"))
        assertTrue(ProbeSpec.IGNITION_ACTIONS.contains("com.microntek.acc"))
        assertTrue(ProbeSpec.IGNITION_ACTIONS.contains("com.mediatek.intent.action.QUICKBOOT_POWERON"))
        assertTrue(ProbeSpec.IGNITION_ACTIONS.contains("com.mediatek.intent.action.BOOT_IPO"))
        assertTrue(ProbeSpec.IGNITION_ACTIONS.contains("autochips.intent.action.QB_POWEROFF"))
        assertTrue(ProbeSpec.IGNITION_ACTIONS.contains("android.intent.action.BOOT_COMPLETED"))
        assertTrue(ProbeSpec.IGNITION_ACTIONS.contains("android.intent.action.ACTION_SHUTDOWN"))
        assertTrue(ProbeSpec.IGNITION_ACTIONS.contains("android.intent.action.ACTION_POWER_CONNECTED"))
        assertTrue(ProbeSpec.IGNITION_ACTIONS.contains("android.intent.action.ACTION_POWER_DISCONNECTED"))
        assertTrue(ProbeSpec.IGNITION_ACTIONS.contains("android.intent.action.SCREEN_ON"))
        assertTrue(ProbeSpec.IGNITION_ACTIONS.contains("android.intent.action.SCREEN_OFF"))
    }

    @Test
    fun keywordMatcherIsCaseInsensitive() {
        assertEquals(listOf("zlink"), ProbeSpec.matchedKeywords("com.ZLink.carplay.helper").take(1))
        assertTrue(ProbeSpec.matchedKeywords("com.vendor.Autokit").contains("autokit"))
        assertTrue(ProbeSpec.matchedKeywords("com.example.music").isEmpty())
    }

    @Test
    fun formatLogLineIncludesElapsedUptimeAndDelta() {
        val line = ProbeSpec.formatLogLine(0L, 12_500L, 10_000L, "HB", "#1")
        assertTrue(line.contains("elapsed=12500"))
        assertTrue(line.contains("uptime=10000"))
        assertTrue(line.contains("delta=2500"))
        assertTrue(line.contains("[HB] #1"))
    }
}
