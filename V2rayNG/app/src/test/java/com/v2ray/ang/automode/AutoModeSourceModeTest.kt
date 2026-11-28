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
        assertTrue(AutoModeSourceMode.COMBINED.usePersonal)
        assertTrue(AutoModeSourceMode.COMBINED.usePublic)
    }

    @Test fun reserveCannotCrossModes() {
        val store = AutoModeStore(reserveSourceMode = "COMBINED")
        assertFalse(AutoModeReserve.reserveMatchesMode(store, AutoModeSourceMode.PERSONAL))
        assertFalse(AutoModeReserve.reserveMatchesMode(store, AutoModeSourceMode.PUBLIC))
        assertTrue(AutoModeReserve.reserveMatchesMode(store, AutoModeSourceMode.COMBINED))
    }
}
