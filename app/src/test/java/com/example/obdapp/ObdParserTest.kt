package com.example.obdapp

import com.example.obdapp.bt.ObdParser
import com.example.obdapp.model.AlertLevel
import com.example.obdapp.model.ObdCatalog
import org.junit.Assert.*
import org.junit.Test

class ObdParserTest {
    private fun spec(pid: String) = ObdCatalog.specs.getValue(pid)

    @Test fun readsValues() {
        assertEquals(1726.0, ObdParser.value(spec("010C"), "410C1AF8\r\r")!!, 0.01)
        assertEquals(90.0, ObdParser.value(spec("0105"), "SEARCHING...\r41 05 82\r")!!, 0.01)
        assertNull(ObdParser.value(spec("015C"), "NO DATA\r"))
        assertNull(ObdParser.value(spec("010C"), "410C1A\r"))
    }

    @Test fun readsVinCan() {
        val raw = "014\r0:490201314847\r1:434D3832363333\r2:41303034333532\r"
        assertEquals("1HGCM82633A004352", ObdParser.vin(raw))
    }

    @Test fun readsVinOldProtocols() {
        val raw = "49020100000031\r4902024847434D\r49020338323633\r49020433413030\r49020534333532\r"
        assertEquals("1HGCM82633A004352", ObdParser.vin(raw))
    }

    @Test fun readsDtcs() {
        assertEquals(listOf("P0171", "P0300"), ObdParser.dtcs("430201710300\r", true))
        // الحشو بعد العدد ما يتحول لأكواد وهمية
        assertEquals(listOf("P0171"), ObdParser.dtcs("43010171AAAA\r", true))
        assertEquals(listOf("P0133"), ObdParser.dtcs("43013300000000\r", false))
        assertEquals(emptyList<String>(), ObdParser.dtcs("4300\r", true))
        assertNull(ObdParser.dtcs("CAN ERROR\r", true))
    }

    @Test fun multiFrameDtcs() {
        val raw = "00A\r0:430401710300\r1:04200442AAAAAA\r"
        assertEquals(listOf("P0171", "P0300", "P0420", "P0442"), ObdParser.dtcs(raw, true))
    }

    @Test fun clearReply() {
        assertTrue(ObdParser.cleared("44\r"))
        assertFalse(ObdParser.cleared("7F0422\r"))
    }

    @Test fun levels() {
        assertEquals(AlertLevel.CRITICAL, ObdCatalog.evaluateLevel("0105", 115.0, true))
        assertEquals(AlertLevel.WARNING, ObdCatalog.evaluateLevel("0106", -15.0, true))
        assertEquals(AlertLevel.NEUTRAL, ObdCatalog.evaluateLevel("0142", 12.4, false))
        assertEquals(AlertLevel.NEUTRAL, ObdCatalog.evaluateLevel("010C", 5000.0, true))
    }

    @Test fun groupsUseKnownReadings() {
        assertEquals(20, ObdCatalog.suggestedGroups.size)
        ObdCatalog.suggestedGroups.forEach { g -> g.pids.forEach { assertTrue(it, it in ObdCatalog.specs) } }
    }
}
