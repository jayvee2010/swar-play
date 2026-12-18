package com.swarplay.access

import com.swarplay.core.GameAction
import org.junit.Assert.*
import org.junit.Test

class SingleSwitchSettingsTest {
    @Test fun everyStartDirectionStillScansAllFourMoves() {
        GameAction.entries.forEach { first ->
            val order = SingleSwitchSettings(firstDirection=first).directionOrder()
            assertEquals(first,order.first())
            assertEquals(4,order.size)
            assertEquals(GameAction.entries.toSet(),order.toSet())
        }
    }

    @Test fun intervalsOutsideValidRangeAreRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            SingleSwitchSettings(intervalMillis=599)
        }
        assertThrows(IllegalArgumentException::class.java) {
            SingleSwitchSettings(intervalMillis=5001)
        }
    }

    @Test fun userMayChooseAnyDeclaredSwitchSource() {
        SwitchSource.entries.forEach { source ->
            assertEquals(source, SingleSwitchSettings(source=source).source)
        }
    }
}
