package com.v2ray.ang.automode

import com.v2ray.ang.ui.compose.MenuLayoutOrder
import org.junit.Assert.*
import org.junit.Test

class MenuLayoutOrderTest {
    private val defaults = listOf("a", "b", "c")

    @Test fun preservesDefaultAndReconcilesOldSettings() {
        assertEquals(defaults, MenuLayoutOrder.resolve(defaults, null))
        assertEquals(listOf("b", "a", "c"), MenuLayoutOrder.resolve(defaults, "b|removed|b|a"))
    }

    @Test fun movesBothDirectionsAndRejectsOutOfBounds() {
        assertEquals(listOf("a", "c", "b"), MenuLayoutOrder.move(defaults, "b", 1))
        assertEquals(listOf("b", "a", "c"), MenuLayoutOrder.move(defaults, "b", -1))
        assertEquals(defaults, MenuLayoutOrder.move(defaults, "a", -1))
        assertEquals(defaults, MenuLayoutOrder.move(defaults, "c", 1))
    }

    @Test fun savedOrderRoundTripsAndNewItemsAreRetained() {
        val reordered = listOf("c", "a", "b")
        assertEquals(reordered, MenuLayoutOrder.resolve(defaults, MenuLayoutOrder.encode(reordered)))
        assertEquals(reordered + "d", MenuLayoutOrder.resolve(defaults + "d", MenuLayoutOrder.encode(reordered)))
    }
}
