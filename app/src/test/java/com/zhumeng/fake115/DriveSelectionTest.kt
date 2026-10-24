package com.zhumeng.fake115

import com.zhumeng.fake115.ui.netdisk.DriveSelection
import org.junit.Assert.*
import org.junit.Test

class DriveSelectionTest {
    @Test fun rangeFollowsVisibleOrderAndMissingAnchorSelectsOnlyTarget() {
        assertEquals(setOf("2", "3"), DriveSelection.range(listOf("1", "2", "3"), "3", "2"))
        assertEquals(setOf("2"), DriveSelection.range(listOf("1", "2"), "missing", "2"))
        assertTrue(DriveSelection.range(listOf("1"), "1", "missing").isEmpty())
    }
    @Test fun refreshedListsCannotKeepInvisibleSelectedIds() {
        assertEquals(setOf("2"), DriveSelection.reconcile(setOf("1", "2"), listOf("2", "3")))
    }
}
