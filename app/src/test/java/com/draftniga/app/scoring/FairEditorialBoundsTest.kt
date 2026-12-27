package com.draftniga.app.scoring

import com.draftniga.app.data.BundleCounts
import com.draftniga.app.data.BundleData
import com.draftniga.app.data.BundleVersion
import com.draftniga.app.data.CounterObs
import com.draftniga.app.data.Hero
import com.draftniga.app.data.HeroStats
import com.draftniga.app.data.StatsBracket
import com.draftniga.app.data.StatsData
import com.draftniga.app.data.StatsPeriod
import com.draftniga.app.data.SynergyObs
import com.draftniga.app.data.TierListData
import com.draftniga.app.data.TierListMeta
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.tanh

private fun editorialHero(
    id: Int,
    counters: List<Int> = emptyList(),
    counteredBy: List<Int> = emptyList(),
    compatible: List<Int> = emptyList(),
) = Hero(id, "H$id", null, listOf(1), listOf(2), counters, counteredBy, compatible, "", "")

private fun editorialBundle(
    heroCount: Int,
    cells: Map<Int, List<CounterObs>>,
    editorial: Map<Int, Hero> = emptyMap(),
    synergy: Map<Int, List<SynergyObs>> = emptyMap(),
    pick: Double = 0.5,
): BundleData {
    val heroes = (1..heroCount).map { id ->
        editorial[id] ?: editorialHero(id)
    }
    val heroStats = heroes.associate { it.id to HeroStats(0.50, pick, 0.0) }
    val brackets = cells.keys.sorted()
    val bracketCells = HashMap<Int, StatsBracket>()
    for (b in brackets) {
        bracketCells[b] = StatsBracket(heroStats, cells.getValue(b), synergy[b] ?: emptyList())
    }
    val period = StatsPeriod(7, "", bracketCells)
    val stats = StatsData("", brackets, listOf(7), mapOf(7 to period), heroCount)
    val tierlist = TierListData(
        meta = TierListMeta(patch = "", date = "", reviewedAt = "", generatedAt = "", source = "", id = ""),
        tiers = emptyList(),
        lanes = emptyList(),
        placements = emptyList(),
        byHero = emptyMap(),
    )
    val version = BundleVersion("", "", "", BundleCounts(), emptyMap())
    return BundleData(heroes, heroes.associateBy { it.id }, tierlist, stats, version, "", false)
}


private fun boundsCounters(scale: Double = 1.0): List<CounterObs> {
    val out = ArrayList<CounterObs>()
    val h1Pos = listOf(5.0, 4.0, 3.0, 2.0, 1.0)
    h1Pos.forEachIndexed { i, v -> out.add(CounterObs(1, 3 + i, v * scale)) }
    val h1Neg = listOf(5.0, 4.0, 3.0, 2.0, 1.0)
    h1Neg.forEachIndexed { i, v -> out.add(CounterObs(8 + i, 1, v * scale)) }
    val h2Pos = listOf(5.0, 4.0, 3.0, 2.0, 2.0)
    h2Pos.forEachIndexed { i, v -> out.add(CounterObs(2, 13 + i, v * scale)) }
    val h2Neg = listOf(5.0, 4.0, 3.0, 2.0, 0.3)
    h2Neg.forEachIndexed { i, v -> out.add(CounterObs(18 + i, 2, v * scale)) }
    return out
}

class FairEditorialBoundsTest {
    private fun expectedToo(pick: Double, raw: Double): Double {
        val s2 = pick * pick
        val w = s2 / (s2 + EngineConfig.PAIR_SHRINK_K * EngineConfig.PAIR_SHRINK_K)
        return EngineConfig.COUNTER_CLAMP * tanh(w * raw / EngineConfig.COUNTER_CLAMP)
    }

    @Test
    fun f04DefaultsAndEditorialOnlyWhenNoStatisticalEdge() {
        assertEquals("F-04 EDITORIAL_COUNTER prior", 0.6, EngineConfig.EDITORIAL_COUNTER, 0.0)
        assertEquals("F-04 EDITORIAL_ASSIST prior", 0.4, EngineConfig.EDITORIAL_ASSIST, 0.0)

        val editorial = mapOf(
            1 to editorialHero(1, counters = listOf(2), compatible = listOf(2)),
            2 to editorialHero(2, counteredBy = listOf(1)),
        )
        val same = editorialBundle(
            heroCount = 2,
            cells = mapOf(7 to listOf(CounterObs(1, 2, 2.0))),
            editorial = editorial,
            pick = 0.5,
        )
        val model = LensModel(same, 7)
        val e = model.counterEdge(1, 2)
        assertTrue("statistical edge should be known", e.known)
        val stat = expectedToo(0.5, 2.0)
        assertEquals("stat value unchanged by same-sign editorial", stat, e.statValue, 1e-12)
        assertEquals("known edge must not add editorial offset", 0.0, e.editorialOffset, 0.0)
        assertEquals("value must equal stat value", stat, e.value, 1e-12)
        assertEquals("statistical", e.source)

        
        val noStat = editorialBundle(
            heroCount = 23,
            cells = mapOf(7 to (boundsCounters() + CounterObs(3, 4, 1.0))),
            editorial = editorial,
        )
        val m2 = LensModel(noStat, 7)
        val unk = m2.counterEdge(1, 2)
        assertFalse("pair has no stat edge", unk.known)
        assertTrue("editorial offset should be clamped by pair bounds: off=${unk.editorialOffset} bounds=${unk.bounds}", unk.editorialOffset <= 0.3 + 1e-12)
        val s = m2.synergyEdge(1, 2)
        assertFalse(s.known)
        assertEquals("synergy editorial prior", 0.4, s.editorialOffset, 1e-12)
        assertEquals("synergy value", 0.4, s.value, 1e-12)
        assertEquals("editorial", s.source)
    }

    @Test
    fun f04KnownStatisticalEdgeKeepsDisagreementDiscount() {
        val editorial = mapOf(
            1 to editorialHero(1, counters = listOf(2)),
            2 to editorialHero(2, counteredBy = listOf(1)),
        )
        
        val bundle = editorialBundle(
            heroCount = 2,
            cells = mapOf(7 to listOf(CounterObs(1, 2, -2.0))),
            editorial = editorial,
            pick = 0.5,
        )
        val e = LensModel(bundle, 7).counterEdge(1, 2)
        assertTrue(e.known)
        val stat = expectedToo(0.5, -2.0) * EngineConfig.EDITORIAL_DISAGREEMENT
        assertEquals("discounted stat value", stat, e.statValue, 1e-12)
        assertEquals("no editorial add-on", 0.0, e.editorialOffset, 0.0)
        assertEquals("value equals discounted stat", stat, e.value, 1e-12)
    }

    @Test
    fun f04UnknownEditorialOffsetIsClampedToPairBounds() {
        val editorial = mapOf(
            1 to editorialHero(1, counters = listOf(2), compatible = listOf(2)),
            2 to editorialHero(2, counteredBy = listOf(1)),
        )
        val bundle = editorialBundle(
            heroCount = 22,
            cells = mapOf(7 to boundsCounters()),
            editorial = editorial,
        )
        val m = LensModel(bundle, 7)
        val e = m.counterEdge(1, 2)
        assertFalse("no stat edge for pair 1-2", e.known)
        assertEquals("pair bounds lo", -1.0, e.bounds!!.first, 1e-12)
        assertEquals("pair bounds hi", 0.3, e.bounds!!.second, 1e-12)
        assertEquals("editorial offset clamped into bounds", 0.3, e.editorialOffset, 1e-12)
        assertEquals("value = prior + clamped offset", 0.3, e.value, 1e-12)
        assertEquals("editorial", e.source)
        assertEquals("mirrored offset", -0.3, m.counterEdge(2, 1).editorialOffset, 1e-12)
        assertEquals("mirrored bounds lo", -0.3, m.counterEdge(2, 1).bounds!!.first, 1e-12)
        assertEquals("mirrored bounds hi", 1.0, m.counterEdge(2, 1).bounds!!.second, 1e-12)
    }

    @Test
    fun f04BoundsUseMedianOfPerCellThresholds() {
        val bundle = editorialBundle(
            heroCount = 22,
            cells = mapOf(
                4 to boundsCounters(10.0),
                7 to boundsCounters(1.0),
            ),
        )
        val m = LensModel(bundle, 7)
        val e = m.counterEdge(1, 2)
        assertFalse(e.known)
        
        
        assertEquals("median pair bounds lo", -5.5, e.bounds!!.first, 1e-12)
        assertEquals("median pair bounds hi", 1.65, e.bounds!!.second, 1e-12)
        
        assertTrue("median bounds must be looser than old min", e.bounds!!.second > 0.3)
        assertEquals("unknown sigma from pair bounds", (1.65 + 5.5) / 4.0, e.sigma, 1e-12)
    }

    @Test
    fun f04RealBundleEditorialNeverAddsToKnownEdgesAndUnknownOffsetsStayBounded() {
        val bundle = com.draftniga.app.testutil.loadBundle()
        val m = LensModel(bundle, null)
        var knownWithOffset = 0
        var unknownOffsets = 0
        for (a in m.ids) for (b in m.ids) if (a < b) {
            val c = m.counterEdge(a, b)
            if (c.known && c.editorialOffset != 0.0) knownWithOffset += 1
            if (!c.known && c.editorialOffset != 0.0) {
                unknownOffsets += 1
                val bd = c.bounds
                if (bd != null) {
                    assertTrue("offset ${c.editorialOffset} outside bounds $bd", c.editorialOffset >= bd.first - 1e-12 && c.editorialOffset <= bd.second + 1e-12)
                }
            }
            val s = m.synergyEdge(a, b)
            if (s.known) assertEquals("known synergy must not add editorial", 0.0, s.editorialOffset, 0.0)
            if (!s.known) assertTrue("unknown synergy offset must be prior", kotlin.math.abs(s.editorialOffset) <= EngineConfig.EDITORIAL_ASSIST + 1e-12)
        }
        assertEquals("known counters with editorial offset", 0, knownWithOffset)
        assertTrue("unknown editorial offsets should exist", unknownOffsets > 0)
    }
}
