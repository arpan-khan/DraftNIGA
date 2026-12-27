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
import com.draftniga.app.data.TierListData
import com.draftniga.app.data.TierListMeta
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.tanh




private fun syntheticCounterBundle(cells: Map<Int, Map<Int, Double>>): BundleData {
    val heroes = listOf(
        Hero(1, "A", null, listOf(1), listOf(2), emptyList(), emptyList(), emptyList(), "", ""),
        Hero(2, "B", null, listOf(1), listOf(2), emptyList(), emptyList(), emptyList(), "", ""),
    )
    val heroStats = mapOf(
        1 to HeroStats(0.50, 0.10, 0.0),
        2 to HeroStats(0.50, 0.10, 0.0),
    )
    val allPeriods = cells.values.flatMap { it.keys }.distinct().sorted()
    val periods = allPeriods.associateWith { p ->
        val brackets = HashMap<Int, StatsBracket>()
        for ((b, byPeriod) in cells) {
            val v = byPeriod[p] ?: continue
            brackets[b] = StatsBracket(heroStats, listOf(CounterObs(1, 2, v)), emptyList())
        }
        StatsPeriod(p, "", brackets)
    }
    val stats = StatsData(
        generatedAt = "",
        brackets = cells.keys.sorted(),
        periods = allPeriods,
        data = periods,
        records = 2,
    )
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

class ConsensusTest {
    @Test
    fun f01PeriodCountDoesNotChangeConsensusValueOrZeta() {
        val subsets = listOf(
            listOf(7), listOf(15), listOf(30),
            listOf(7, 15), listOf(7, 30), listOf(15, 30),
            listOf(7, 15, 30),
        )
        val expectedRaw = 4.0
        val pick = 0.10
        val s2 = pick * pick
        
        val w = s2 / (s2 + EngineConfig.PAIR_SHRINK_K * EngineConfig.PAIR_SHRINK_K)
        val expectedStat = EngineConfig.COUNTER_CLAMP * tanh(w * expectedRaw / EngineConfig.COUNTER_CLAMP)
        for (periods in subsets) {
            val bundle = syntheticCounterBundle(mapOf(7 to periods.associateWith { expectedRaw }))
            val model = LensModel(bundle, 7)
            val e = model.counterEdge(1, 2)
            assertTrue("periods=$periods should be known", e.known)
            assertNotNull("periods=$periods raw", e.raw)
            assertEquals("raw for periods=$periods", expectedRaw, e.raw!!, 1e-12)
            assertEquals("zeta for periods=$periods (one bracket only)", 1.0, e.zeta!!, 0.0)
            assertEquals("statValue for periods=$periods", expectedStat, e.statValue, 1e-12)
        }
    }

    @Test
    fun f01PerBracketPlainMeanOfObservedPeriods() {
        
        val bundle = syntheticCounterBundle(mapOf(7 to mapOf(7 to 2.0, 30 to 6.0)))
        val model = LensModel(bundle, 7)
        val e = model.counterEdge(1, 2)
        assertEquals(4.0, e.raw!!, 1e-12)
        assertEquals(1.0, e.zeta!!, 0.0)
    }

    @Test
    fun f01BracketsAreChiWeightedOverObservedBracketsOnly() {
        
        val bundle = syntheticCounterBundle(
            mapOf(
                7 to mapOf(7 to 4.0),
                8 to mapOf(30 to 8.0),
            ),
        )
        val model = LensModel(bundle, 7)
        val chi7 = model.bracketWeights[7] ?: error("no chi 7")
        val chi8 = model.bracketWeights[8] ?: error("no chi 8")
        val expected = (chi7 * 4.0 + chi8 * 8.0) / (chi7 + chi8)
        val e = model.counterEdge(1, 2)
        assertEquals("chi-weighted bracket mean", expected, e.raw!!, 1e-12)
        assertEquals("two distinct brackets same sign", 1.1, e.zeta!!, 0.0)
    }

    @Test
    fun f01CrossBracketConflictHalvesZeta() {
        val bundle = syntheticCounterBundle(
            mapOf(
                7 to mapOf(7 to 4.0),
                8 to mapOf(15 to -4.0),
            ),
        )
        val model = LensModel(bundle, 7)
        val chi7 = model.bracketWeights[7] ?: error("no chi 7")
        val chi8 = model.bracketWeights[8] ?: error("no chi 8")
        val minority = minOf(chi7, chi8) / (chi7 + chi8)
        assertTrue("precondition: minority $minority > ${EngineConfig.CONFLICT_SHARE}", minority > EngineConfig.CONFLICT_SHARE)
        val e = model.counterEdge(1, 2)
        assertEquals("conflict zeta", 0.5, e.zeta!!, 0.0)
    }

    @Test
    fun f01PeriodCountAloneNeverGrantsMultipleBracketZeta() {
        
        val bundle = syntheticCounterBundle(mapOf(7 to mapOf(7 to 4.0, 15 to 4.0, 30 to 4.0)))
        val model = LensModel(bundle, 7)
        val e = model.counterEdge(1, 2)
        assertEquals(1.0, e.zeta!!, 0.0)
    }
}
