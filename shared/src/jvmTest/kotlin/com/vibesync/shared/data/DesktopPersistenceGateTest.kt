package com.vibesync.shared.data

import kotlin.test.Test
import kotlin.test.assertFailsWith

class DesktopPersistenceGateTest {
    @Test
    fun persistentDesktopStorageFailsClosedUntilAdr0002IsApproved() {
        assertFailsWith<UnsupportedOperationException> {
            DesktopPersistenceGate.open()
        }
    }
}
