package com.v2ray.ang.automode

import org.junit.Assert.*
import org.junit.Test

class AutoModeSourceModeTest {
    @Test fun personalIsDefaultAndPublicRequiresOptIn() {
        assertEquals(AutoModeSourceMode.PERSONAL, AutoModeSourceMode.fromStored(null))
        assertEquals(AutoModeSourceMode.PERSONAL, AutoModeSourceMode.fromStored("invalid"))
        assertTrue(AutoModeSourceMode.PERSONAL.usePersonal)
        assertFalse(AutoModeSourceMode.PERSONAL.usePublic)
        assertFalse(AutoModeSourceMode.PUBLIC.usePersonal)
        assertTrue(AutoModeSourceMode.PUBLIC.usePublic)
        assertEquals(2, AutoModeSourceMode.entries.size)
        assertEquals(AutoModeSourceMode.PERSONAL, AutoModeSourceMode.fromStored("COMBINED"))
    }

    @Test fun reserveCannotCrossModes() {
        val store = AutoModeStore(reserveSourceMode = "COMBINED")
        assertFalse(AutoModeReserve.reserveMatchesMode(store, AutoModeSourceMode.PERSONAL))
        assertFalse(AutoModeReserve.reserveMatchesMode(store, AutoModeSourceMode.PUBLIC))
        assertTrue(AutoModeReserve.reserveMatchesMode(AutoModeStore(reserveSourceMode = "PERSONAL"), AutoModeSourceMode.PERSONAL))
        assertTrue(AutoModeReserve.reserveMatchesMode(AutoModeStore(reserveSourceMode = "PUBLIC"), AutoModeSourceMode.PUBLIC))
    }
}
