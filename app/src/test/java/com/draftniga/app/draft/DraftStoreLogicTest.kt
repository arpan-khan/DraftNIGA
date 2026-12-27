package com.draftniga.app.draft

import com.draftniga.app.data.BundleUpdater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DraftStoreLogicTest {
    @Test
    fun sanitizeRepairsPersistedState() {
        val messy = DraftState(
            allies = listOf(1, 2, 2, null, null),
            allyLanes = listOf(1, 2, 3, 4, 5),
            enemies = listOf(2, 3, 3, null, null),
            enemyLanes = listOf(1, 2, 3, null, null),
            bans = listOf(3, 4, 4, null, null, null, null, null, null, null),
            phase = Phase.BAN,
            focusLane = 9,
        )
        val clean = sanitizeDraftState(messy)
        assertEquals(listOf(1, 2, null, null, null), clean.allies)
        assertEquals(listOf(1, 2, null, null, null), clean.allyLanes)
        assertEquals(listOf(null, 3, null, null, null), clean.enemies)
        assertEquals(listOf(null, 2, null, null, null), clean.enemyLanes)
        assertEquals(listOf(null, 4, null, null, null, null, null, null, null, null), clean.bans)
        assertNull(clean.focusLane)
        assertEquals(clean, sanitizeDraftState(clean))
    }

    @Test
    fun applyCompNeverOverwritesOrDuplicates() {
        val start = DraftState(
            allies = listOf(10, null, null, null, null),
            allyLanes = listOf(1, null, null, null, null),
            enemies = listOf(20, null, null, null, null),
            bans = listOf(30, null, null, null, null, null, null, null, null, null),
        )
        val picks = listOf(
            10 to 1, 20 to 2, 30 to 3, 
            11 to 1, 12 to 2, 11 to 4, 
            13 to 1, 14 to 2, 15 to 3, 
        )
        val result = applyCompToState(start, picks)
        assertEquals(listOf(10, 11, 12, 13, 14), result.allies)
        assertEquals(listOf(1, 1, 2, 1, 2), result.allyLanes)
        assertEquals(start.enemies, result.enemies)
        assertEquals(start.bans, result.bans)
        assertEquals(Phase.ENEMY, result.phase)

        val fromEmpty = applyCompToState(DraftState(), listOf(1 to 2, 2 to 1, 3 to 5))
        assertEquals(listOf(2, 1, null, null, 3), fromEmpty.allies)
        assertEquals(listOf(1, 2, null, null, 5), fromEmpty.allyLanes)
    }

    @Test
    fun placeRejectsDuplicatesAcrossTeamsAndAdvancesPhase() {
        val s = DraftState(
            allies = listOf(1, null, null, null, null),
            enemies = listOf(2, null, null, null, null),
        )
        assertEquals(s, placeAllyState(s, 2, null))
        assertEquals(s, placeAllyState(s, 2, 0))
        assertEquals(s, placeEnemyState(s, 1, null))
        val placed = placeAllyState(s, 3, null)
        assertEquals(listOf(1, 3, null, null, null), placed.allies)

        val four = DraftState(
            allies = listOf(1, 2, 3, 4, null),
            phase = Phase.ALLY,
        )
        assertEquals(Phase.ENEMY, placeAllyState(four, 5, null).phase)
    }

    @Test
    fun pinLaneRejectsInvalidAndStaleTags() {
        val s = DraftState(allies = listOf(1, null, null, null, null))
        assertEquals(listOf(3, null, null, null, null), pinLaneState(s, true, 0, 3).allyLanes)
        assertEquals(listOf(null, null, null, null, null), pinLaneState(s, true, 0, null).allyLanes)
        assertEquals(s, pinLaneState(s, true, 0, 6))
        
        assertEquals(s, pinLaneState(s, true, 1, 2))
        
        val e = DraftState(enemies = listOf(4, null, null, null, null), enemyLanes = listOf(5, 2, null, null, null))
        assertEquals(listOf(5, null, null, null, null), sanitizeDraftState(e).enemyLanes)
    }

    @Test
    fun toggleBanMirrorsPlaceBanPhase() {
        val nearFull = DraftState(
            bans = listOf(1, 2, 3, 4, 5, 6, 7, 8, 9, null),
            phase = Phase.BAN,
        )
        val full = toggleBanState(nearFull, 10)
        assertEquals(10, full.bans[9])
        assertEquals(Phase.REVIEW, full.phase)
        val reopened = toggleBanState(full, 10)
        assertNull(reopened.bans[9])
        assertEquals(Phase.BAN, reopened.phase)

        val picked = DraftState(allies = listOf(5, null, null, null, null))
        assertEquals(picked, toggleBanState(picked, 5))
    }

    @Test
    fun manifestPathsAreConfined() {
        assertTrue(BundleUpdater.isSafePackPath("catalog.json"))
        assertTrue(BundleUpdater.isSafePackPath("heroes/1/head.png"))
        assertFalse(BundleUpdater.isSafePackPath("../evil.json"))
        assertFalse(BundleUpdater.isSafePackPath("heroes/../../evil.json"))
        assertFalse(BundleUpdater.isSafePackPath("/abs/path"))
        assertFalse(BundleUpdater.isSafePackPath("C:\\Windows\\x"))
        assertFalse(BundleUpdater.isSafePackPath("a//b"))
        assertFalse(BundleUpdater.isSafePackPath(""))
        assertFalse(BundleUpdater.isSafePackPath("https://example.com/x"))
    }
}
