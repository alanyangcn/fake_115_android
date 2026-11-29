package com.zhumeng.fake115

import com.zhumeng.fake115.data.model.NetDiskFile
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
        assertEquals("2", DriveSelection.reconcileAnchor("2", listOf("2", "3")))
        assertNull(DriveSelection.reconcileAnchor("1", listOf("2", "3")))
        assertNull(DriveSelection.reconcileAnchor(null, listOf("2", "3")))
    }
    @Test fun deletedIdsArePrunedFromClipboard() {
        val file1 = testFile("1", "a.mp4")
        val file2 = testFile("2", "b.mp4")
        assertEquals(listOf(file2), DriveSelection.pruneClipboard(listOf(file1, file2), setOf("1")))
        assertEquals(listOf(file1, file2), DriveSelection.pruneClipboard(listOf(file1, file2), emptySet()))
        assertTrue(DriveSelection.pruneClipboard(listOf(file1), setOf("1")).isEmpty())
    }

    private fun testFile(id: String, name: String) = NetDiskFile(
        id = id,
        parentId = "0",
        isDirectory = false,
        n = name,
        ns = null,
        remark = null,
        size = 0L,
        updateTime = null,
        uploadTime = null,
        durationSeconds = null,
        fileType = null,
        suffix = null,
        isStarred = false,
        isEncrypted = false,
        isVideo = false,
        thumbnail = null,
        pc = null,
    )
}
