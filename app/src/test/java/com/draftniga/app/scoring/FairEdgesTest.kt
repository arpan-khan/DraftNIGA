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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.tanh


private fun fairBundle(
    pickA: Double,
    pickB: Double,
    brackets: Map<Int, Pair<Double?, Double?>>,
): BundleData {
    val heroes = listOf(
        Hero(1, "A", null, listOf(1), listOf(2), emptyList(), emptyList(), emptyList(), "", ""),
        Hero(2, "B", null, listOf(1), listOf(2), emptyList(), emptyList(), emptyList(), "", ""),
    )
    val heroStats = mapOf(
        1 to HeroStats(0.50, pickA, 0.0),
        2 to HeroStats(0.50, pickB, 0.0),
    )
    val bracketCells = HashMap<Int, StatsBracket>()
    for ((b, raw) in brackets) {
        val counters = raw.first?.let { listOf(CounterObs(1, 2, it)) } ?: emptyList()
        val synergy = raw.second?.let { listOf(SynergyObs(1, 2, it)) } ?: emptyList()
        bracketCells[b] = StatsBracket(heroStats, counters, synergy)
    }
    val periods = mapOf(7 to StatsPeriod(7, "", bracketCells))
    val stats = StatsData("", brackets.keys.sorted(), listOf(7), periods, 2)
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

class FairEdgesTest {
    private fun expectedW(pickA: Double, pickB: Double): Double {
        val s2 = pickA * pickB
        val k2 = EngineConfig.PAIR_SHRINK_K * EngineConfig.PAIR_SHRINK_K
        return s2 / (s2 + k2)
    }

    @Test
    fun f02CounterReliabilityAndShrinkBeforeCap() {
        val pick = 0.02
        val model = LensModel(fairBundle(pick, pick, mapOf(7 to (2.0 to null))), 7)
        val e = model.counterEdge(1, 2)
        val w = expectedW(pick, pick)
        assertTrue("synthetic w=$w should pass floor", w >= EngineConfig.PAIR_W_FLOOR)
        assertTrue("edge should be known", e.known)
        assertEquals("edge.w", w, e.w!!, 1e-12)
        assertEquals("edge.zeta", 1.0, e.zeta!!, 0.0)
        val expected = EngineConfig.COUNTER_CLAMP * tanh(w * 2.0 / EngineConfig.COUNTER_CLAMP)
        assertEquals("shrunk statValue", expected, e.statValue, 1e-12)
        assertEquals("no editorial offset", expected, e.value, 1e-12)
    }

    @Test
    fun f02SynergyUsesSamePipeline() {
        val pick = 0.02
        val model = LensModel(fairBundle(pick, pick, mapOf(7 to (null to 3.0))), 7)
        val e = model.synergyEdge(1, 2)
        val w = expectedW(pick, pick)
        assertTrue(e.known)
        assertEquals("edge.w", w, e.w!!, 1e-12)
        val expected = EngineConfig.SYNERGY_CLAMP * tanh(w * 3.0 / EngineConfig.SYNERGY_CLAMP)
        assertEquals("shrunk synergy statValue", expected, e.statValue, 1e-12)
        assertEquals(expected, e.value, 1e-12)
    }

    @Test
    fun f02ZetaMultipliesAfterShrinkage() {
        val pick = 0.02
        val model = LensModel(fairBundle(pick, pick, mapOf(7 to (2.0 to null), 8 to (2.0 to null))), 7)
        val e = model.counterEdge(1, 2)
        val w = expectedW(pick, pick)
        assertEquals("same-sign two-bracket zeta", 1.1, e.zeta!!, 0.0)
        val expected = EngineConfig.COUNTER_CLAMP * tanh(w * 2.0 * 1.1 / EngineConfig.COUNTER_CLAMP)
        assertEquals("zeta after shrink", expected, e.statValue, 1e-12)
    }

    @Test
    fun f02LowReliabilityIsTreatedAsUnknown() {
        val pick = 0.001
        val w = expectedW(pick, pick)
        assertTrue("synthetic w=$w must be under floor", w < EngineConfig.PAIR_W_FLOOR)
        val model = LensModel(fairBundle(pick, pick, mapOf(7 to (8.0 to 8.0))), 7)
        val c = model.counterEdge(1, 2)
        assertFalse("counter below floor unknown", c.known)
        assertNull(c.raw)
        assertNull(c.w)
        assertNull(c.zeta)
        assertEquals("neutral value", 0.0, c.value, 0.0)
        assertEquals("neutral statValue", 0.0, c.statValue, 0.0)
        assertEquals("neutral sigma unchanged", 1.5, c.sigma, 0.0)
        assertEquals("source", "unknown", c.source)

        val s = model.synergyEdge(1, 2)
        assertFalse("synergy below floor unknown", s.known)
        assertNull(s.raw)
        assertNull(s.w)
        assertNull(s.zeta)
        assertEquals("neutral value", 0.0, s.value, 0.0)
        assertEquals("neutral sigma unchanged", 2.0, s.sigma, 0.0)
        assertEquals("source", "unknown", s.source)
    }

    @Test
    fun f02PerPairSoftCapsBoundSingleEdge() {
        val pick = 0.1
        val model = LensModel(fairBundle(pick, pick, mapOf(7 to (100.0 to 100.0))), 7)
        val w = expectedW(pick, pick)
        val c = model.counterEdge(1, 2)
        assertTrue(c.known)
        assertTrue("counter cap 3.0, got ${c.value}", c.value <= 3.0)
        assertTrue("counter should approach cap, got ${c.value}", c.value > 2.99)
        assertEquals(3.0 * tanh(w * 100.0 / 3.0), c.statValue, 1e-12)

        val s = model.synergyEdge(1, 2)
        assertTrue(s.known)
        assertTrue("synergy cap 3.5, got ${s.value}", s.value <= 3.5)
        assertTrue("synergy should approach cap, got ${s.value}", s.value > 3.49)
        assertEquals(3.5 * tanh(w * 100.0 / 3.5), s.statValue, 1e-12)
    }
}
