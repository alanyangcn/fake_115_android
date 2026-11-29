package com.zhumeng.fake115.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoPlayerProgressTest {

    @Test
    fun doesNotEvictWhenUnderLimitAndCleansOrphanTimestamps() {
        val entries = mapOf(
            progressPositionKey("v1") to 20_000L,
            progressUpdatedAtKey("v1") to 1_000L,
            progressUpdatedAtKey("orphan") to 500L,
        )

        val toRemove = selectStaleProgressKeysToRemove(entries, maxEntries = 200)
        assertEquals(setOf(progressUpdatedAtKey("orphan")), toRemove)
    }

    @Test
    fun evictsOldestEntriesIncludingLegacyEntriesWithoutTimestamp() {
        val entries = linkedMapOf<String, Any>(
            progressPositionKey("legacy") to 15_000L,
            progressPositionKey("old") to 20_000L,
            progressUpdatedAtKey("old") to 1_000L,
            progressPositionKey("mid") to 30_000L,
            progressUpdatedAtKey("mid") to 2_000L,
            progressPositionKey("new") to 40_000L,
            progressUpdatedAtKey("new") to 3_000L,
        )

        val toRemove = selectStaleProgressKeysToRemove(
            allEntries = entries,
            maxEntries = 2,
            protectedProgressKey = "new",
        )

        assertTrue(progressPositionKey("legacy") in toRemove)
        assertTrue(progressPositionKey("old") in toRemove)
        assertTrue(progressUpdatedAtKey("old") in toRemove)
        assertFalse(progressPositionKey("mid") in toRemove)
        assertFalse(progressPositionKey("new") in toRemove)
    }

    @Test
    fun protectsCurrentKeyEvenWhenItsTimestampIsOldest() {
        val entries = mapOf(
            progressPositionKey("current") to 15_000L,
            progressUpdatedAtKey("current") to 100L,
            progressPositionKey("other1") to 20_000L,
            progressUpdatedAtKey("other1") to 200L,
            progressPositionKey("other2") to 25_000L,
            progressUpdatedAtKey("other2") to 300L,
        )

        val toRemove = selectStaleProgressKeysToRemove(
            allEntries = entries,
            maxEntries = 2,
            protectedProgressKey = "current",
        )

        assertFalse(progressPositionKey("current") in toRemove)
        assertTrue(progressPositionKey("other1") in toRemove)
        assertTrue(progressUpdatedAtKey("other1") in toRemove)
        assertFalse(progressPositionKey("other2") in toRemove)
    }
}
