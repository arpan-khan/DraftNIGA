package com.draftniga.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncProgressTest {

    @Test
    fun labelsDescribeActivities() {
        assertEquals("Downloading 3/8", syncProgressLabel(BundleUpdater.Progress("download", 2, 8)))
        assertEquals("Verifying 8 files…", syncProgressLabel(BundleUpdater.Progress("verify", 8, 8)))
        assertEquals("Downloading images 5/10…", syncProgressLabel(BundleUpdater.Progress("images", 4, 10)))
        assertEquals("Official stats 2/4…", syncProgressLabel(BundleUpdater.Progress("official", 1, 4)))
        assertEquals("Building data pack…", syncProgressLabel(BundleUpdater.Progress("official", 4, 4)))
        assertEquals("Finishing…", syncProgressLabel(BundleUpdater.Progress("done", 1, 1)))
    }

    @Test
    fun trackerUpdatesCurrentStepInPlace() {
        val tracker = SyncProgressTracker()
        tracker.append("Checking for updates…")
        tracker.onProgress(BundleUpdater.Progress("download", 0, 4))
        val second = tracker.onProgress(BundleUpdater.Progress("download", 1, 4))
        assertEquals(0.25f, second.progress, 0.0001f)
        assertFalse(second.stepChanged)
        assertTrue(second.logs.contains("Downloading 2/4"))
        assertFalse(second.logs.contains("Downloading 1/4"))

        val verify = tracker.onProgress(BundleUpdater.Progress("verify", 4, 4))
        assertTrue(verify.stepChanged)
        assertTrue(verify.logs.last() == "Verifying 4 files…")
        assertEquals(3, verify.logs.size)
    }

    @Test
    fun doneIsShownButNotLogged() {
        val tracker = SyncProgressTracker()
        val update = tracker.onProgress(BundleUpdater.Progress("done", 1, 1))
        assertEquals("Finishing…", update.label)
        assertEquals(1f, update.progress, 0.0001f)
        assertTrue(update.stepChanged)
        assertTrue(update.logs.isEmpty())
    }

    @Test
    fun emptyTotalIsIndeterminateAndAppendTrims() {
        val tracker = SyncProgressTracker(maxLines = 3)
        val zero = tracker.onProgress(BundleUpdater.Progress("images", 0, 0))
        assertEquals(0f, zero.progress, 0.0001f)
        listOf("one", "two", "three", "four").forEach(tracker::append)
        assertEquals(listOf("two", "three", "four"), tracker.logs)
    }
}
