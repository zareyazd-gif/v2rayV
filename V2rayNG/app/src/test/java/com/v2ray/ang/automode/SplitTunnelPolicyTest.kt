package com.v2ray.ang.automode

import org.junit.Assert.*
import org.junit.Test

class SplitTunnelPolicyTest {
    @Test fun defaultsToAll() {
        assertEquals(SplitTunnelPolicy.Mode.ALL, SplitTunnelPolicy.decode(null)?.mode)
    }

    @Test fun modeListsRoundTripIndependently() {
        val p = SplitTunnelPolicy(SplitTunnelPolicy.Mode.EXCLUDE, setOf("org.example.one"), setOf("org.example.two"))
        assertEquals(p, SplitTunnelPolicy.decode(p.encode()))
        assertEquals(setOf("org.example.one"), p.active)
        assertEquals(setOf("org.example.two"), p.copy(mode = SplitTunnelPolicy.Mode.INCLUDE).active)
        assertTrue(p.copy(mode = SplitTunnelPolicy.Mode.ALL).active.isEmpty())
    }

    @Test fun rejectsInvalidOrCorruptPolicy() {
        assertNull(SplitTunnelPolicy.decode("unknown||"))
        assertNull(SplitTunnelPolicy.decode("INCLUDE||bad name"))
        assertNull(SplitTunnelPolicy.decode("ALL"))
        assertFalse(SplitTunnelPolicy.validPackage("not-a-package"))
        assertTrue(SplitTunnelPolicy.validPackage("org.example.app"))
    }

    @Test fun emptyIncludeNeverDecodesAsAll() {
        val p = SplitTunnelPolicy.decode("INCLUDE||")!!
        assertEquals(SplitTunnelPolicy.Mode.INCLUDE, p.mode)
        assertTrue(p.active.isEmpty())
    }
}
