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
import com.draftniga.app.testutil.loadBundle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.math.tanh

private val commonPairs = listOf(3 to 4, 3 to 5, 3 to 6, 4 to 5, 4 to 6)

private fun commonCounter(xs: List<Double>): List<CounterObs> =
    commonPairs.zip(xs).map { (p, v) -> CounterObs(p.first, p.second, v) }


private fun rankBundle(
    bracket4: List<CounterObs>,
    bracket7: List<CounterObs>,
    synergy4: List<SynergyObs> = emptyList(),
    synergy7: List<SynergyObs> = emptyList(),
    pick: Double = 0.05,
): BundleData {
    val heroes = (1..8).map { id ->
        Hero(id, "H$id", null, listOf(1), listOf(2), emptyList(), emptyList(), emptyList(), "", "")
    }
    val heroStats = (1..8).associateWith { HeroStats(0.50, pick, 0.0) }
    val period = StatsPeriod(
        7, "",
        mapOf(
            4 to StatsBracket(heroStats, bracket4, synergy4),
            7 to StatsBracket(heroStats, bracket7, synergy7),
        ),
    )
    val stats = StatsData("", listOf(4, 7), listOf(7), mapOf(7 to period), 8)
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

class FairRankFillTest {
    private val x = listOf(1.0, 2.0, 3.0, 4.0, 5.0)

    private fun wFor(pick: Double): Double {
        val s2 = pick * pick
        return s2 / (s2 + EngineConfig.PAIR_SHRINK_K * EngineConfig.PAIR_SHRINK_K)
    }

    @Test
    fun f03AgreeingFarBracketFillsMissingEdgeAsCrossRank() {
        val bundle = rankBundle(
            bracket7 = commonCounter(x),
            bracket4 = commonCounter(x) + CounterObs(1, 2, 2.0),
            synergy4 = listOf(SynergyObs(1, 2, 1.5)),
        )
        val model = LensModel(bundle, 7)
        assertEquals("agreement(4,7)", 1.0, model.bracketAgreement(4, 7), 1e-9)
        val e = model.counterEdge(1, 2)
        assertTrue("cross-rank edge should be known", e.known)
        assertEquals("cross-rank", e.source)
        assertEquals(2.0, e.raw!!, 1e-12)
        val w = wFor(0.05)
        assertEquals("edge w", w, e.w!!, 1e-12)
        val expected = EngineConfig.COUNTER_CLAMP * tanh(w * 2.0 / EngineConfig.COUNTER_CLAMP)
        assertEquals("shrunk value", expected, e.statValue, 1e-12)
        assertEquals(expected, e.value, 1e-12)
        val baseSigma = 1.5 * sqrt((1.0 - w) / w)
        val extra = EngineConfig.CROSS_RANK_EXTRA_SIGMA
        val expectedSigma = min(50.0, sqrt(baseSigma * baseSigma + extra * extra))
        assertEquals("extra sigma", expectedSigma, e.sigma, 1e-9)
        assertTrue("sigma must exceed base", e.sigma > baseSigma)

        val s = model.synergyEdge(1, 2)
        assertTrue("cross-rank synergy known", s.known)
        assertEquals("cross-rank", s.source)
        assertEquals(1.5, s.raw!!, 1e-12)
        val expectedSyn = EngineConfig.SYNERGY_CLAMP * tanh(w * 1.5 / EngineConfig.SYNERGY_CLAMP)
        assertEquals(expectedSyn, s.statValue, 1e-12)
    }

    @Test
    fun f03FarBracketWithLowAgreementStaysUnknown() {
        val bundle = rankBundle(
            bracket7 = commonCounter(x),
            bracket4 = commonCounter(listOf(3.0, 3.0, 3.0, 3.0, 3.0)) + CounterObs(1, 2, 2.0),
            synergy4 = listOf(SynergyObs(1, 2, 1.5)),
        )
        val model = LensModel(bundle, 7)
        val r = model.bracketAgreement(4, 7)
        assertTrue("expected low agreement, got $r", r * r < EngineConfig.CROSS_RANK_MIN_WEIGHT)
        val c = model.counterEdge(1, 2)
        assertFalse("counter should stay unknown", c.known)
        assertEquals("unknown", c.source)
        assertEquals(0.0, c.value, 0.0)
        assertNull(c.raw)
        assertEquals(1.5, c.sigma, 0.0)
        val s = model.synergyEdge(1, 2)
        assertFalse("synergy should stay unknown", s.known)
        assertEquals("unknown", s.source)
        assertEquals(0.0, s.value, 0.0)
        assertEquals(2.0, s.sigma, 0.0)
    }

    @Test
    fun f03PrimaryObservationWinsOverFarBracket() {
        val bundle = rankBundle(
            bracket7 = commonCounter(x) + CounterObs(1, 2, -1.0),
            bracket4 = commonCounter(x) + CounterObs(1, 2, 2.0),
        )
        val model = LensModel(bundle, 7)
        val e = model.counterEdge(1, 2)
        assertTrue(e.known)
        assertEquals("statistical", e.source)
        assertEquals(-1.0, e.raw!!, 1e-12)
        val w = wFor(0.05)
        val expected = EngineConfig.COUNTER_CLAMP * tanh(w * -1.0 / EngineConfig.COUNTER_CLAMP)
        assertEquals(expected, e.statValue, 1e-12)
        val baseSigma = 1.5 * sqrt((1.0 - w) / w)
        assertEquals("no extra sigma for primary", baseSigma, e.sigma, 1e-9)
    }

    @Test
    fun f03AutoLensIsUnchangedAndNeverCrossRank() {
        val bundle = rankBundle(
            bracket7 = commonCounter(x),
            bracket4 = commonCounter(x) + CounterObs(1, 2, 2.0),
        )
        val auto = LensModel(bundle, null)
        val e = auto.counterEdge(1, 2)
        assertTrue(e.known)
        assertEquals("statistical", e.source)
        assertEquals(2.0, e.raw!!, 1e-12)
        val w = wFor(0.05)
        val baseSigma = 1.5 * sqrt((1.0 - w) / w)
        assertEquals("AUTO has no extra sigma", baseSigma, e.sigma, 1e-9)
    }

    @Test
    fun f03RealBundleRankLensFillsFromAgreeingBrackets() {
        val bundle = loadBundle()
        val auto = LensModel(bundle, null)
        var autoCross = 0
        for (a in auto.ids) for (b in auto.ids) if (a < b) {
            if (auto.counterEdge(a, b).source == "cross-rank") autoCross += 1
            if (auto.synergyEdge(a, b).source == "cross-rank") autoCross += 1
        }
        assertEquals("AUTO lens must not cross-rank fill", 0, autoCross)

        val lens7 = LensModel(bundle, 7)
        assertTrue("adjacent rank agreement", lens7.bracketAgreement(7, 8) > 0.8)
        assertTrue("far rank agreement low", lens7.bracketAgreement(4, 9) < 0.3)
        var crossCounter = 0
        var crossSynergy = 0
        var badKnown = 0
        for (a in lens7.ids) for (b in lens7.ids) if (a < b) {
            val c = lens7.counterEdge(a, b)
            if (c.source == "cross-rank") {
                crossCounter += 1
                if (!c.known) badKnown += 1
            }
            val s = lens7.synergyEdge(a, b)
            if (s.source == "cross-rank") {
                crossSynergy += 1
                if (!s.known) badKnown += 1
            }
        }
        assertTrue("lens 7 counter cross-rank edges: $crossCounter", crossCounter > 0)
        assertTrue("lens 7 synergy cross-rank edges: $crossSynergy", crossSynergy > 0)
        assertEquals("cross-rank edges must be known", 0, badKnown)
    }
}
