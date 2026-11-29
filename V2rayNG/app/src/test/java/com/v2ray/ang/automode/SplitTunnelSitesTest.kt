package com.v2ray.ang.automode
import org.junit.Assert.*
import org.junit.Test
class SplitTunnelSitesTest {
    @Test fun legacyPreserved() {
        val p = SplitTunnelPolicy.decode("INCLUDE||org.example.app")!!
        assertEquals(SplitTunnelPolicy.Mode.ALL, p.siteMode)
        assertTrue(p.validSelection)
    }
    @Test fun siteModesIndependent() {
        val p = SplitTunnelPolicy(siteMode = SplitTunnelPolicy.Mode.INCLUDE, includedSites = setOf("example.com"), excludedSites = setOf("other.org"))
        assertEquals(p, SplitTunnelPolicy.decode(p.encode()))
        assertEquals(setOf("example.com"), p.activeSites)
        assertEquals(setOf("other.org"), p.copy(siteMode = SplitTunnelPolicy.Mode.EXCLUDE).activeSites)
        assertFalse(p.copy(mode = SplitTunnelPolicy.Mode.EXCLUDE).validSelection)
        assertFalse(p.copy(includedSites = emptySet()).validSelection)
    }
    @Test fun domainsValidated() {
        assertEquals(setOf("example.com", "sub.example.org"), SplitTunnelPolicy.parseSites("https://EXAMPLE.com/a\nsub.example.org"))
        assertNull(SplitTunnelPolicy.parseSites("example.com evil"))
        assertNull(SplitTunnelPolicy.normalizeSite("https://user@example.com"))
        assertNull(SplitTunnelPolicy.normalizeSite("1.2.3.4"))
    }
}
