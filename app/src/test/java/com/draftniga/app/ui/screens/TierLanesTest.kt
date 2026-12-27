package com.draftniga.app.ui.screens

import com.draftniga.app.data.TierDef
import com.draftniga.app.data.TierLane
import com.draftniga.app.data.TierListData
import com.draftniga.app.data.TierListMeta
import com.draftniga.app.data.TierRow
import com.draftniga.app.testutil.loadBundle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TierLanesTest {

    private val names = mapOf(1 to "Esmeralda", 2 to "Chou", 3 to "Ling", 4 to "Fanny", 5 to "Atlas")

    private fun sample(): TierListData = TierListData(
        meta = TierListMeta(
            patch = "2.2.16",
            date = "2026-11-01",
            reviewedAt = "2026-11-18",
            generatedAt = "2026-11-18",
            source = "test",
            id = "test",
        ),
        tiers = listOf(TierDef(0, "BEST"), TierDef(1, "GREAT")),
        lanes = listOf(
            TierLane(1, "EXP Lane", listOf(TierRow(0, "BEST", listOf(1, 2)), TierRow(1, "GREAT", listOf(3)))),
            TierLane(2, "Jungle", listOf(TierRow(0, "BEST", listOf(3, 4)), TierRow(1, "GREAT", listOf(2)))),
            TierLane(3, "Roam", listOf(TierRow(0, "BEST", listOf(5)))),
        ),
        placements = emptyList(),
        byHero = emptyMap(),
    )

    @Test
    fun allLanesMergesEveryHeroByTier() {
        val result = buildTierLanes(sample(), queryIds = null, lane = null) { names[it] ?: "" }
        assertEquals(1, result.size)
        assertEquals("all lanes", result.single().name)
        val rows = result.single().rows.associate { it.rank to it.ids }
        assertEquals(listOf(1, 2, 3, 4, 5), rows.getValue(0).sorted())
        assertEquals(listOf(2, 3), rows.getValue(1).sorted())
    }

    @Test
    fun pickedLaneKeepsItsOwnPlacements() {
        val result = buildTierLanes(sample(), queryIds = null, lane = 2) { names[it] ?: "" }
        assertEquals(1, result.size)
        assertEquals("Jungle", result.single().name)
        val rows = result.single().rows.associate { it.rank to it.ids }
        assertEquals(listOf(3, 4), rows.getValue(0).sorted())
        assertEquals(listOf(2), rows.getValue(1))
    }

    @Test
    fun searchFilterAppliesToMergedRows() {
        val result = buildTierLanes(sample(), queryIds = setOf(2, 3, 5), lane = null) { names[it] ?: "" }
        val rows = result.single().rows.associate { it.rank to it.ids }
        assertEquals(listOf(2, 3, 5), rows.getValue(0).sorted())
        assertEquals(listOf(2, 3), rows.getValue(1).sorted())
        assertTrue(buildTierLanes(sample(), setOf(99), null) { "" }.isEmpty())
    }

    @Test
    fun fixtureAllLanesCoversEveryPlacement() {
        val bundle = loadBundle()
        val tierlist = bundle.tierlist
        val laneCount = tierlist.lanes.size
        assertTrue("fixture should have multiple lanes", laneCount > 1)
        val result = buildTierLanes(tierlist, null, null) { bundle.byId[it]?.name ?: "" }
        assertEquals(1, result.size)
        val expected = tierlist.lanes.flatMap { lane -> lane.tiers.flatMap { row -> row.heroIds.map { row.rank to it } } }
        val actual = result.single().rows.flatMap { row -> row.ids.map { row.rank to it } }
        assertEquals(expected.toSet(), actual.toSet())
        assertEquals(expected.distinct().size, actual.size)
        assertTrue("all lanes should show more heroes than the first lane alone",
            actual.toSet().size > tierlist.lanes.first().tiers.flatMap { it.heroIds }.toSet().size)
    }
}
