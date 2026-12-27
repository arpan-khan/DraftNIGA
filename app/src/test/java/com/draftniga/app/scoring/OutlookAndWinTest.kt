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
import com.draftniga.app.data.TierPlacement
import com.draftniga.app.testutil.draftState
import com.draftniga.app.testutil.loadBundle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.tanh

private fun synthHero(id: Int, name: String) =
    Hero(id, name, null, listOf(1), listOf(1, 2, 3, 4, 5), emptyList(), emptyList(), emptyList(), "", "")

private fun synthBundle(
    heroes: List<Hero>,
    placements: Map<Int, Map<Int, Int>>,
    pickRates: Map<Int, Double> = emptyMap(),
    counters: List<CounterObs> = emptyList(),
    synergy: List<SynergyObs> = emptyList(),
): BundleData {
    val heroStats = heroes.associate { it.id to HeroStats(0.50, pickRates[it.id] ?: 0.05, 0.0) }
    val stats = StatsData(
        generatedAt = "",
        brackets = listOf(7),
        periods = listOf(7),
        data = mapOf(7 to StatsPeriod(7, "", mapOf(7 to StatsBracket(heroStats, counters, synergy)))),
        records = heroes.size,
    )
    val byHero = HashMap<Int, Map<Int, TierPlacement>>()
    val allPlacements = ArrayList<TierPlacement>()
    for ((heroId, lanes) in placements) {
        val m = HashMap<Int, TierPlacement>()
        for ((lane, rank) in lanes) {
            val p = TierPlacement(heroId, lane, "T$rank", rank)
            m[lane] = p
            allPlacements.add(p)
        }
        byHero[heroId] = m
    }
    val tierlist = TierListData(
        meta = TierListMeta(patch = "", date = "", reviewedAt = "", generatedAt = "", source = "", id = ""),
        tiers = emptyList(),
        lanes = emptyList(),
        placements = allPlacements,
        byHero = byHero,
    )
    val version = BundleVersion("", "", "", BundleCounts(), emptyMap())
    return BundleData(heroes, heroes.associateBy { it.id }, tierlist, stats, version, "", false)
}


private fun outlookBundle(): BundleData = synthBundle(
    heroes = listOf(
        synthHero(1, "Cand"),
        synthHero(2, "Likely"),
        synthHero(3, "Enemy"),
        synthHero(4, "Zero"),
    ),
    placements = mapOf(
        1 to mapOf(2 to 0),
        2 to mapOf(2 to 1),
        3 to mapOf(1 to 2),
        4 to mapOf(2 to 2),
    ),
    pickRates = mapOf(1 to 0.02, 2 to 0.06, 3 to 0.02, 4 to 0.01),
    counters = listOf(CounterObs(1, 2, 3.0)),
)

private fun winHeroes() = (1..10).map { synthHero(it, "H$it") }

private fun winPlacements(): Map<Int, Map<Int, Int>> = mapOf(
    1 to mapOf(2 to 0),
    2 to mapOf(3 to 0),
    3 to mapOf(4 to 0, 2 to 0),
    4 to mapOf(5 to 0, 2 to 0),
    5 to mapOf(1 to 0),
    6 to mapOf(1 to 0),
    7 to mapOf(2 to 0),
    8 to mapOf(3 to 0),
    9 to mapOf(4 to 0),
    10 to mapOf(5 to 0),
)

private fun picksA(): List<DraftPick> = listOf(
    DraftPick(1, 2), DraftPick(2, 3), DraftPick(3, 4), DraftPick(4, 5), DraftPick(5, 1),
)

private fun picksB(): List<DraftPick> = listOf(
    DraftPick(6, 1), DraftPick(7, 2), DraftPick(8, 3), DraftPick(9, 4), DraftPick(10, 5),
)

class OutlookAndWinTest {
    companion object {
        private val bundle by lazy { loadBundle() }
        private val engine by lazy { ScoringEngine(bundle) }
    }

    @Test
    fun f08OutlookIsTwoSidedAndCapped() {
        val b = outlookBundle()
        val model = LensModel(b, 7)
        val eng = ScoringEngine(b)
        val lane = eng.evaluateLane(
            model,
            2,
            emptyList(),
            listOf(DraftPick(3, 1)),
            emptySet(),
            offMeta = false,
            limit = 30,
        )
        val cand = lane.results.firstOrNull { it.heroId == 1 }
        val likely = lane.results.firstOrNull { it.heroId == 2 }
        val zero = lane.results.firstOrNull { it.heroId == 4 }
        assertNotNull("expected candidate 1", cand)
        assertNotNull("expected likely pick 2", likely)
        assertNotNull("expected zero-edge candidate 4", zero)

        
        assertTrue("1 must counter 2: ${model.counterEdge(1, 2).value}", model.counterEdge(1, 2).value > 0.0)
        assertTrue("outlook of counter pick should be negative: ${cand!!.risk.risk}", cand.risk.risk < 0.0)
        assertTrue("outlook term should be a score bonus: ${cand.components.risk}", cand.components.risk > 0.0)
        assertEquals(-0.5 * cand.risk.risk, cand.components.risk, 1e-9)
        assertTrue("bonus candidate has no positive exposures", cand.risk.threats.isEmpty())
        assertFalse("bonus candidate reason must not be exposed: ${cand.reason}", cand.reason.startsWith("exposed"))

        
        assertEquals("all-zero edges outlook", 0.0, zero!!.risk.risk, 0.0)
        assertEquals("all-zero edges risk term", 0.0, zero.components.risk, 0.0)
        assertTrue(zero.risk.threats.isEmpty())

        
        assertTrue("2 is exposed to 1: ${likely!!.risk.risk}", likely.risk.risk > 0.0)
        assertTrue("exposed candidate loses points: ${likely.components.risk}", likely.components.risk < 0.0)
        assertEquals(-0.5 * likely.risk.risk, likely.components.risk, 1e-9)
        assertTrue("largest positive threat is hero 1", likely.risk.threats.first().heroId == 1)
        assertTrue("reason should be exposed: Cand, was ${likely.reason}", likely.reason == "exposed: Cand")

        
        for (s in lane.results) {
            assertTrue("non-finite outlook hero=${s.heroId}", s.risk.risk.isFinite())
            assertTrue("outlook exceeds cap hero=${s.heroId}: ${s.risk.risk}", abs(s.risk.risk) <= EngineConfig.COUNTER_CAP + 1e-12)
        }
    }

    @Test
    fun f09RoleClashDiscountHelperIsSharedByPointEstimate() {
        val b = synthBundle(
            heroes = winHeroes(),
            placements = winPlacements(),
            synergy = listOf(SynergyObs(1, 2, -3.0), SynergyObs(3, 4, -3.0)),
        )
        val model = LensModel(b, 7)
        val e12 = model.synergyEdge(1, 2)
        val e34 = model.synergyEdge(3, 4)
        assertTrue("negative pair 1-2: ${e12.value}", e12.value < 0.0)
        assertTrue("negative pair 3-4: ${e34.value}", e34.value < 0.0)
        assertFalse("heroes 1,2 share no viable lane", model.shareViableLane(1, 2))
        assertTrue("heroes 3,4 share viable lane 2", model.shareViableLane(3, 4))

        assertEquals("no shared viable lane => no clash discount", 1.0, model.synergyDiscount(1, 2, e12.value, 2, 3), 0.0)
        assertEquals(
            "negative pair + different lanes + shared viable lane => discount",
            EngineConfig.ROLE_CLASH_DISCOUNT,
            model.synergyDiscount(3, 4, e34.value, 4, 5),
            0.0,
        )
        assertEquals("same lane => no discount", 1.0, model.synergyDiscount(3, 4, e34.value, 4, 4), 0.0)
        assertEquals("positive edge => no discount", 1.0, model.synergyDiscount(3, 4, abs(e34.value), 4, 5), 0.0)

        val win = ScoringEngine(b).winProbability(picksA(), picksB(), 7)
        assertNotNull(win)
        val expectedY = 0.8 * e12.value + 0.7 * e34.value * EngineConfig.ROLE_CLASH_DISCOUNT
        val expectedDSyn = EngineConfig.WIN_SYNERGY_CAP * tanh(expectedY / EngineConfig.WIN_SYNERGY_CAP)
        assertEquals("point synergy uses shared discount helper", expectedDSyn, win!!.components.synergy, 1e-9)
    }

    @Test
    fun f09MonteCarloUsesSameSynergyDiscountDecision() {
        
        val b = synthBundle(
            heroes = winHeroes(),
            placements = winPlacements(),
            synergy = listOf(SynergyObs(1, 2, -3.0)),
        )
        val eng = ScoringEngine(b)
        val old = EngineConfig.ROLE_CLASH_DISCOUNT
        try {
            EngineConfig.ROLE_CLASH_DISCOUNT = 1.0
            val w1 = eng.winProbability(picksA(), picksB(), 7)
            EngineConfig.ROLE_CLASH_DISCOUNT = 0.1
            val w2 = eng.winProbability(picksA(), picksB(), 7)
            assertNotNull(w1)
            assertNotNull(w2)
            assertEquals("point ignores discount when shareViableLane=false", w1!!.components.synergy, w2!!.components.synergy, 1e-12)
            assertEquals("MC median uses the same helper decision", w1.median, w2.median, 1e-12)
            assertEquals("displayed probability same", w1.pA, w2.pA, 1e-12)
        } finally {
            EngineConfig.ROLE_CLASH_DISCOUNT = old
        }
    }

    @Test
    fun f09DisplayedProbabilityIsMcMedianAndVerdictUsesIt() {
        val ids = bundle.heroes.map { it.id }
        val rng = Random(2026)
        val lenses = listOf(4, 5, 6, 7, 8, 9, 101, null)
        for (iter in 0 until 30) {
            val state = draftState(rng, ids, 5, 5, 0, laneTags = true)
            val picksA = state.allies.mapIndexed { i, id -> DraftPick(id!!, state.allyLanes[i]) }
            val picksB = state.enemies.mapIndexed { i, id -> DraftPick(id!!, state.enemyLanes[i]) }
            val win = engine.winProbability(picksA, picksB, lenses[iter % lenses.size])
            assertNotNull("iter=$iter", win)
            assertEquals("displayed pA is MC median iter=$iter", win!!.median, win.pA, 0.0)
            assertEquals("pB complements displayed pA iter=$iter", 1.0 - win.pA, win.pB, 1e-15)
            val expectedRaw = 1.0 / (1.0 + exp(-EngineConfig.WIN_ETA * EngineConfig.WIN_LOGIT_SCALE * win.components.total))
            assertEquals("rawPA keeps the point estimate iter=$iter", expectedRaw, win.rawPA, 1e-12)
            val expectedVerdict = when {
                win.pA >= 0.6 -> "Team A clearly favored"
                win.pA >= 0.55 -> "Team A slightly favored"
                win.pA >= 0.45 -> "Toss-up"
                win.pA > 0.4 -> "Team B slightly favored"
                else -> "Team B clearly favored"
            }
            if (expectedVerdict == "Toss-up") {
                assertTrue("Toss-up verdict expected, was ${win.verdict}", win.verdict.startsWith("Toss-up"))
            } else {
                assertEquals("verdict must use displayed pA iter=$iter", expectedVerdict, win.verdict)
            }
        }
    }

    @Test
    fun f09BandReflectsBaseStrengthNoise() {
        val ids = bundle.heroes.map { it.id }
        val rng = Random(777)
        val drafts = (0 until 4).map {
            val state = draftState(rng, ids, 5, 5, 0, laneTags = true)
            state.allies.mapIndexed { i, id -> DraftPick(id!!, state.allyLanes[i]) } to
                state.enemies.mapIndexed { i, id -> DraftPick(id!!, state.enemyLanes[i]) }
        }
        val old = EngineConfig.SD_BASE_WEIGHT
        try {
            var sumZero = 0.0
            var sumDefault = 0.0
            var sumHigh = 0.0
            for ((a, b) in drafts) {
                EngineConfig.SD_BASE_WEIGHT = 0.0
                val w0 = engine.winProbability(a, b, 7)!!
                sumZero += w0.band90 - w0.band10
                EngineConfig.SD_BASE_WEIGHT = old
                val wd = engine.winProbability(a, b, 7)!!
                sumDefault += wd.band90 - wd.band10
                EngineConfig.SD_BASE_WEIGHT = old * 4.0
                val wh = engine.winProbability(a, b, 7)!!
                sumHigh += wh.band90 - wh.band10
            }
            assertTrue("bands finite zero=$sumZero", sumZero.isFinite() && sumDefault.isFinite() && sumHigh.isFinite())
            assertTrue("base noise widens band (zero=$sumZero default=$sumDefault high=$sumHigh)", sumDefault > sumZero + 1e-3)
            assertTrue("larger base noise widens band (zero=$sumZero default=$sumDefault high=$sumHigh)", sumHigh > sumDefault + 1e-3)
        } finally {
            EngineConfig.SD_BASE_WEIGHT = old
        }
    }

    @Test
    fun t10PointAndMcMedianAgreeOn200Drafts() {
        val ids = bundle.heroes.map { it.id }
        val rng = Random(4242)
        val lenses = listOf(4, 5, 6, 7, 8, 9, 101, null)
        var maxDiff = 0.0
        for (iter in 0 until 200) {
            val state = draftState(rng, ids, 5, 5, 0, laneTags = true)
            val picksA = state.allies.mapIndexed { i, id -> DraftPick(id!!, state.allyLanes[i]) }
            val picksB = state.enemies.mapIndexed { i, id -> DraftPick(id!!, state.enemyLanes[i]) }
            val win = engine.winProbability(picksA, picksB, lenses[iter % lenses.size])
            assertNotNull("iter=$iter", win)
            val diff = abs(win!!.rawPA - win.median)
            if (diff > maxDiff) maxDiff = diff
            assertTrue(
                "T10 iter=$iter rawPA=${win.rawPA} median=${win.median} diff=$diff (max so far $maxDiff)",
                diff < 0.03,
            )
        }
    }
}
