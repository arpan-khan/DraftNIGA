package com.draftniga.app.scoring

import com.draftniga.app.testutil.draftState
import com.draftniga.app.testutil.loadBundle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

class HonestUncertaintyTest {
    companion object {
        private val bundle by lazy { loadBundle() }
        private val engine by lazy { ScoringEngine(bundle) }
    }

    private fun baseSd(model: LensModel, heroId: Int): Double {
        val f = model.frameOf(heroId)
        val base = EngineConfig.SD_BASE_WEIGHT * model.referenceSd * (1.0 - f.r)
        return sqrt(base * base + EngineConfig.TIER_AMBIGUITY * EngineConfig.TIER_AMBIGUITY)
    }

    @Test
    fun f05FirstPickSdIsBaseVarianceAndBandUsesIt() {
        assertEquals("base weight default", 0.6, EngineConfig.SD_BASE_WEIGHT, 1e-12)
        assertEquals("tier ambiguity default", 0.45, EngineConfig.TIER_AMBIGUITY, 1e-12)
        assertEquals("400 draws", 400, EngineConfig.TOP3_DRAWS)

        val model = engine.model(null)
        val lane = engine.evaluateLane(model, 1, emptyList(), emptyList(), emptySet(), false, 1000)
        assertTrue("lane should have candidates", lane.results.isNotEmpty())
        for (s in lane.results) {
            val expected = baseSd(model, s.heroId)
            assertTrue("base sd must be positive for ${s.heroId}", expected > 0.0)
            assertEquals("sd of ${s.heroId}", expected, s.sd, 1e-9)
            assertEquals("bandLo", s.score - 1.28 * expected, s.bandLo, 1e-9)
            assertEquals("bandHi", s.score + 1.28 * expected, s.bandHi, 1e-9)
        }
        
        val first = engine.suggest(com.draftniga.app.draft.DraftState(), null, limit = 1000)
        var count = 0
        for (l in first.lanes) for (s in l.results) {
            count += 1
            assertTrue("first-pick sd > 0 hero=${s.heroId}", s.sd > 0.0 && s.sd.isFinite())
        }
        assertTrue("first pick should return candidates", count > 0)
    }

    @Test
    fun f05TotalVarianceAddsCounterAndSynergyVariance() {
        val ids = bundle.heroes.map { it.id }
        val rng = Random(20261220)
        val state = draftState(rng, ids, 2, 2, 0, laneTags = true)
        val used = state.allyLanes.filterNotNull().toSet()
        val lane = EngineConfig.LANE_IDS.first { it !in used }
        val model = engine.model(null)
        val res = engine.suggest(state.copy(focusLane = lane), null, limit = 1000).lanes.first()
        assertTrue(res.results.isNotEmpty())
        var anyExtra = false
        for (s in res.results) {
            val base = baseSd(model, s.heroId)
            assertTrue("sd must be finite", s.sd.isFinite() && s.sd >= 0.0)
            assertTrue("total sd ${s.sd} must be >= base sd $base", s.sd >= base - 1e-9)
            if (s.sd > base + 1e-6) anyExtra = true
        }
        assertTrue("expected counter/synergy variance to widen sd in a mid-draft", anyExtra)
    }

    @Test
    fun f05TossUpFlagsBothNeighboursIncludingLast() {
        val model = engine.model(null)
        val results = engine.evaluateLane(model, 1, emptyList(), emptyList(), emptySet(), false, 1000).results
        assertTrue("need at least two candidates", results.size >= 2)
        var closePairs = 0
        var lastFlagged = false
        for (i in 0 until results.size - 1) {
            val a = results[i]
            val b = results[i + 1]
            val threshold = 0.5 * sqrt(max(0.0, a.sd * a.sd + b.sd * b.sd))
            if (abs(a.score - b.score) < threshold) {
                closePairs += 1
                assertTrue("upper neighbour ${a.heroId} flagged (pair $i)", a.tossUp)
                assertTrue("lower neighbour ${b.heroId} flagged (pair $i)", b.tossUp)
                if (i + 1 == results.size - 1) lastFlagged = true
            }
        }
        assertTrue("expected at least one close pair on first pick", closePairs > 0)
        
        val secondLast = results[results.size - 2]
        val last = results[results.size - 1]
        val thrLast = 0.5 * sqrt(max(0.0, secondLast.sd * secondLast.sd + last.sd * last.sd))
        if (abs(secondLast.score - last.score) < thrLast) {
            assertTrue("last candidate must be flagged", last.tossUp)
            lastFlagged = true
        }
        
        assertTrue("close pair test ran", closePairs > 0 || lastFlagged)
    }

    @Test
    fun f05PTop3MonteCarloIsDeterministicAndNormalized() {
        val model = engine.model(null)
        val first = engine.evaluateLane(model, 1, emptyList(), emptyList(), emptySet(), false, 1000)
        val results = first.results
        assertTrue("need >3 candidates", results.size > 3)
        for (s in results) {
            assertTrue("pTop3 finite in [0,1]: ${s.pTop3}", s.pTop3.isFinite() && s.pTop3 >= 0.0 && s.pTop3 <= 1.0)
        }
        assertEquals("each draw elects exactly 3 candidates", 3.0, results.sumOf { it.pTop3 }, 1e-9)

        val again = engine.evaluateLane(model, 1, emptyList(), emptyList(), emptySet(), false, 1000)
        assertEquals("same engine repeat", results, again.results)
        val fresh = ScoringEngine(bundle)
        val freshLane = fresh.evaluateLane(fresh.model(null), 1, emptyList(), emptyList(), emptySet(), false, 1000)
        assertEquals("fresh engine is identical", results, freshLane.results)

        
        for (i in 0 until results.size - 1) {
            assertTrue("sorted by mean score at $i", results[i].score >= results[i + 1].score)
        }
        
        val ids = bundle.heroes.map { it.id }
        val tiny = engine.evaluateLane(
            model, 1,
            emptyList(),
            listOf(DraftPick(ids[0], 1), DraftPick(ids[1], 1), DraftPick(ids[2], 1)),
            ids.toSet() - ids.take(10).toSet(),
            false, 1000,
        )
        if (tiny.results.size in 1..3) {
            for (s in tiny.results) assertEquals("tiny lane pTop3", 1.0, s.pTop3, 0.0)
        }
    }
}
