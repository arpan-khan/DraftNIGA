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
import com.draftniga.app.draft.DraftState
import com.draftniga.app.testutil.loadBundle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.tanh

private data class SynthStats(
    val winRate: Double = 0.50,
    val pickRate: Double = 0.01,
    val banRate: Double = 0.01,
)






private fun banBundle(): BundleData {
    fun hero(id: Int, name: String, counters: List<Int> = emptyList()) =
        Hero(id, name, null, listOf(1), listOf(2), counters, emptyList(), emptyList(), "", "")
    val heroes = listOf(
        hero(1, "PopularBad"),
        hero(2, "Strong"),
        hero(3, "Filler3"),
        hero(4, "Filler4"),
        hero(5, "Filler5"),
        hero(6, "Filler6"),
        hero(7, "Filler7"),
        hero(8, "Filler8"),
        hero(9, "AllyTarget"),
        hero(10, "CounterGuy"),
    )
    val statsByHero = mapOf(
        1 to SynthStats(winRate = 0.48, pickRate = 0.02, banRate = 0.60),
        2 to SynthStats(winRate = 0.56, pickRate = 0.03, banRate = 0.05),
        3 to SynthStats(),
        4 to SynthStats(),
        5 to SynthStats(),
        6 to SynthStats(),
        7 to SynthStats(),
        8 to SynthStats(),
        9 to SynthStats(pickRate = 0.03),
        10 to SynthStats(pickRate = 0.03, banRate = 0.02),
    )
    val heroStats = heroes.associate { h ->
        val s = statsByHero.getValue(h.id)
        h.id to HeroStats(s.winRate, s.pickRate, s.banRate)
    }
    val ranks = mapOf(1 to 4, 2 to 0, 3 to 2, 4 to 2, 5 to 2, 6 to 2, 7 to 2, 8 to 2, 9 to 2, 10 to 2)
    val placements = ArrayList<TierPlacement>()
    val byHero = HashMap<Int, Map<Int, TierPlacement>>()
    for (h in heroes) {
        val rank = ranks.getValue(h.id)
        val p = TierPlacement(h.id, 2, "T$rank", rank)
        placements += p
        byHero[h.id] = mapOf(2 to p)
    }
    val stats = StatsData(
        generatedAt = "",
        brackets = listOf(7),
        periods = listOf(7),
        data = mapOf(
            7 to StatsPeriod(
                7,
                "",
                mapOf(
                    7 to StatsBracket(
                        heroStats,
                        listOf(CounterObs(10, 9, 5.0)),
                        emptyList<SynergyObs>(),
                    ),
                ),
            ),
        ),
        records = heroes.size,
    )
    val tierlist = TierListData(
        meta = TierListMeta(patch = "", date = "", reviewedAt = "", generatedAt = "", source = "", id = ""),
        tiers = emptyList(),
        lanes = emptyList(),
        placements = placements,
        byHero = byHero,
    )
    val version = BundleVersion("", "", "", BundleCounts(), emptyMap())
    return BundleData(heroes, heroes.associateBy { it.id }, tierlist, stats, version, "", false)
}

class BanRankingTest {
    @Test
    fun f10HighBanRateLowAdvantageDoesNotRankFirst() {
        val engine = ScoringEngine(banBundle())
        val model = engine.model(null)
        val popular = model.frameOf(1)
        val strong = model.frameOf(2)
        
        assertTrue(popular.banRate > strong.banRate * 5)
        val advPopular = model.banAdvantage(1)
        val advStrong = model.banAdvantage(2)
        assertTrue("popular advantage should be below average: $advPopular", advPopular < 0.0)
        assertTrue("strong advantage should be positive: $advStrong", advStrong > advPopular)

        val candidates = engine.banCandidates(DraftState(), null, limit = 10)
        assertEquals(10, candidates.size)
        assertEquals("the strongest advantage hero must lead, not the most banned", 2, candidates.first().heroId)
        val popularCandidate = candidates.first { it.heroId == 1 }
        assertTrue("below-average advantage with a large ban share must score negative", popularCandidate.score < 0.0)
        assertTrue(candidates.first().score > popularCandidate.score)
        assertEquals("ban 5%", candidates.first().reason)
        
        assertEquals(candidates, engine.banCandidates(DraftState(), null, limit = 10))
    }

    @Test
    fun f10BanPhaseWithNoPicksReturnsSensibleRealList() {
        val engine = ScoringEngine(loadBundle())
        val state = DraftState()
        val candidates = engine.banCandidates(state, null, limit = 3)
        assertEquals(3, candidates.size)
        assertEquals(3, candidates.map { it.heroId }.toSet().size)
        assertTrue(candidates.all { it.score.isFinite() && it.banRate.isFinite() })
        assertTrue(candidates.zipWithNext().all { (a, b) -> a.score >= b.score })
        assertTrue(candidates.all { it.reason.startsWith("ban ") })
        
        val banned = candidates.first().heroId
        val after = engine.banCandidates(state.copy(bans = listOf(banned) + List(9) { null }), null, limit = 10)
        assertFalse(after.any { it.heroId == banned })
    }

    @Test
    fun f10ThreatContributionUsesCounterEdgeAndReason() {
        val engine = ScoringEngine(banBundle())
        val model = engine.model(null)
        val allies = listOf<Int?>(9, null, null, null, null)
        val state = DraftState(allies = allies, allyLanes = List(5) { null })
        val edge = model.counterEdge(10, 9).value
        assertTrue(edge > 1.5)
        val expectedThreat = EngineConfig.COUNTER_CAP * tanh(edge / EngineConfig.COUNTER_CAP)
        val candidates = engine.banCandidates(state, null, limit = 10)
        val counter = candidates.first { it.heroId == 10 }
        
        val shareSum = 0.08 + 0.035 + 6 * 0.011 + 0.032
        val pEnemyPicks10 = (EngineConfig.BAN_ENEMY_PICKS * 0.032 / shareSum).coerceIn(0.0, 1.0)
        val expectedScore = pEnemyPicks10 * model.banAdvantage(10) + expectedThreat
        assertEquals(expectedScore, counter.score, 1e-9)
        assertTrue(counter.score > 0.0)
        assertEquals("counters AllyTarget", counter.reason)
        
        val noAlly = engine.banCandidates(DraftState(), null, limit = 10).first { it.heroId == 10 }
        assertEquals("ban 2%", noAlly.reason)
        assertTrue(counter.score > noAlly.score)
    }
}
