package com.draftniga.app.scoring

import com.draftniga.app.data.BundleCounts
import com.draftniga.app.data.BundleData
import com.draftniga.app.data.BundleVersion
import com.draftniga.app.data.Hero
import com.draftniga.app.data.HeroStats
import com.draftniga.app.data.StatsBracket
import com.draftniga.app.data.StatsData
import com.draftniga.app.data.StatsPeriod
import com.draftniga.app.data.TierListData
import com.draftniga.app.data.TierListMeta
import com.draftniga.app.data.TierPlacement
import com.draftniga.app.draft.DraftState
import com.draftniga.app.testutil.loadBundle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

private fun hero(id: Int, roles: List<Int>, lanes: List<Int>) =
    Hero(id, "H$id", null, roles, lanes, emptyList(), emptyList(), emptyList(), "", "")

private fun place(heroId: Int, lane: Int, rank: Int) =
    TierPlacement(heroId, lane, "T$rank", rank)

private fun tierBundle(
    heroes: List<Hero>,
    byHero: Map<Int, Map<Int, TierPlacement>> = emptyMap(),
    tierDate: String = "2026-11-01",
    statsGeneratedAt: String = "2026-11-24T20:35:01.254Z",
): BundleData {
    val heroStats = heroes.associate { it.id to HeroStats(0.50, 0.10, 0.0) }
    val stats = StatsData(
        generatedAt = statsGeneratedAt,
        brackets = listOf(7),
        periods = listOf(7),
        data = mapOf(7 to StatsPeriod(7, "", mapOf(7 to StatsBracket(heroStats, emptyList(), emptyList())))),
        records = heroes.size,
    )
    val tierlist = TierListData(
        meta = TierListMeta(patch = "", date = tierDate, reviewedAt = "", generatedAt = "", source = "", id = ""),
        tiers = emptyList(),
        lanes = emptyList(),
        placements = byHero.values.flatMap { it.values },
        byHero = byHero,
    )
    val version = BundleVersion("", "", "", BundleCounts(), emptyMap())
    return BundleData(heroes, heroes.associateBy { it.id }, tierlist, stats, version, "", false)
}

class TierAndSlotTest {
    companion object {
        private val bundle by lazy { loadBundle() }
        private val engine by lazy { ScoringEngine(bundle) }
    }

    @Test
    fun f06TierScaleBoundsPointsAndOffMetaInOnePlace() {
        assertEquals("F-06 TIER_SCALE default", 1.0, EngineConfig.TIER_SCALE, 0.0)
        val heroes = (1..4).map { hero(it, listOf(4), listOf(2)) }
        val byHero = mapOf(
            1 to mapOf(2 to place(1, 2, 0)),
            2 to mapOf(2 to place(2, 2, 5)),
            3 to mapOf(1 to place(3, 1, 0)), 
        )
        val model = LensModel(tierBundle(heroes, byHero), null)
        assertEquals(3.0 * 1.0, model.tierPoints(1, 2), 1e-12)
        assertEquals(-1.0 * 1.0, model.tierPoints(2, 2), 1e-12)
        assertEquals(-2.5 * 1.0, model.tierPoints(3, 2), 1e-12)
        assertEquals("unlisted uses the same off-meta penalty", -2.5 * 1.0, model.tierPoints(4, 2), 1e-12)

        val oldScale = EngineConfig.TIER_SCALE
        try {
            EngineConfig.TIER_SCALE = 0.5
            val scaled = LensModel(tierBundle(heroes, byHero), null)
            assertEquals("TIER_POINTS scaled", 3.0 * 0.5, scaled.tierPoints(1, 2), 1e-12)
            assertEquals("OFF_META scaled", -2.5 * 0.5, scaled.tierPoints(3, 2), 1e-12)
            assertEquals("unlisted off-meta scaled", -2.5 * 0.5, scaled.tierPoints(4, 2), 1e-12)
        } finally {
            EngineConfig.TIER_SCALE = oldScale
        }
    }

    @Test
    fun f06UnlistedHeroNeverBeatsListedTierAndNeedsOffMeta() {
        val listed = (1..6).map { hero(it, listOf(4), listOf(2)) }
        val unlisted = hero(7, listOf(4), listOf(2))
        val byHero = (0..5).associate { rank ->
            (rank + 1) to mapOf(2 to place(rank + 1, 2, rank))
        }
        val b = tierBundle(listed + unlisted, byHero)
        val model = LensModel(b, null)
        val unlistedPoints = model.tierPoints(7, 2)
        for (rank in 0..5) {
            val listedPoints = model.tierPoints(rank + 1, 2)
            assertTrue(
                "unlisted $unlistedPoints must not beat listed rank $rank ($listedPoints)",
                unlistedPoints < listedPoints,
            )
        }

        val eng = ScoringEngine(b)
        val without = eng.evaluateLane(model, 2, emptyList(), emptyList(), emptySet(), false, 100)
        assertTrue("offMeta off excludes unlisted", without.results.none { it.heroId == 7 })
        assertTrue("offMeta off keeps listed", without.results.any { it.heroId == 6 })

        val with = eng.evaluateLane(model, 2, emptyList(), emptyList(), emptySet(), true, 100)
        val unlistedS = with.results.firstOrNull { it.heroId == 7 }
        val worstListed = with.results.firstOrNull { it.heroId == 6 }
        assertTrue("offMeta on includes unlisted", unlistedS != null)
        assertTrue("offMeta on includes listed", worstListed != null)
        assertTrue(
            "unlisted score ${unlistedS!!.score} must not outscores listed worst ${worstListed!!.score}",
            unlistedS.score < worstListed.score,
        )
        assertTrue("unlisted is marked off-meta", unlistedS.offMeta)
    }

    @Test
    fun f06FreshnessWarningUsesTierMetaDateVsStatsGeneratedAt() {
        val heroes = listOf(hero(1, listOf(4), listOf(2)))
        val byHero = mapOf(1 to mapOf(2 to place(1, 2, 0)))
        val stale = ScoringEngine(tierBundle(heroes, byHero, tierDate = "2026-01-01", statsGeneratedAt = "2026-01-16T00:00:00Z"))
        val expected = "tier list is 15 days older than stats"
        assertTrue("suggest warning", stale.suggest(DraftState(), null).warnings.contains(expected))
        assertTrue("analyze warning", stale.analyze(DraftState(), null, limit = 10).warnings.contains(expected))

        val exactly14 = ScoringEngine(tierBundle(heroes, byHero, tierDate = "2026-01-02", statsGeneratedAt = "2026-01-16T00:00:00Z"))
        assertFalse(exactly14.suggest(DraftState(), null).warnings.any { it.contains("days older than stats") })

        val fresh = ScoringEngine(tierBundle(heroes, byHero, tierDate = "2026-01-10", statsGeneratedAt = "2026-01-16T00:00:00Z"))
        assertFalse(fresh.suggest(DraftState(), null).warnings.any { it.contains("days older than stats") })

        val real = engine.analyze(DraftState(), null, limit = 10).warnings
        assertTrue("real bundled data must warn (23 days old): $real", real.contains("tier list is 23 days older than stats"))
    }

    @Test
    fun f07GoldOpenCutsNoMarksmanPenaltyBelow25Pct() {
        val model = engine.model(null)
        val nonMarksman = bundle.heroes.first { 5 !in it.roleIds }
        val old = model.compositionPenalty(listOf(nonMarksman.id), emptyList())
        val oldRule = old.rules.first { it.code == "no_marksman" }
        assertEquals("baseline full no_marksman", -0.4, oldRule.penalty, 1e-12)

        val goldShare = model.roleShare(5, setOf(5))
        assertEquals("Gold viable marksman share 17/21", 17.0 / 21.0, goldShare, 1e-12)
        val withGoldOpen = model.compositionPenalty(listOf(nonMarksman.id), emptyList(), openLanes = setOf(5))
        val newRule = withGoldOpen.rules.first { it.code == "no_marksman" }
        assertEquals("multiplied by 1 - share", -0.4 * (1.0 - goldShare), newRule.penalty, 1e-12)
        assertTrue(
            "no_marksman ${newRule.penalty} should be <25% of old ${oldRule.penalty}",
            abs(newRule.penalty) < abs(oldRule.penalty) * 0.25,
        )
    }

    @Test
    fun f07GoldTakenWithNoSlotsLeftGivesFullPenalty() {
        val model = engine.model(null)
        val nonMarksmen = bundle.heroes.filter { 5 !in it.roleIds }
        val used = HashSet<Int>()
        val allies = (1..4).map { lane ->
            val id = nonMarksmen.first { it.id !in used && model.placementsOf(it.id).containsKey(lane) }.id
            used.add(id)
            DraftPick(id, lane)
        }
        
        val lane = engine.evaluateLane(model, 5, allies, emptyList(), used, false, 100)
        val candidate = lane.results.firstOrNull { 5 !in (bundle.byId[it.heroId]?.roleIds ?: emptyList()) }
        assertTrue("expected a non-marksman Gold candidate", candidate != null)
        val rule = candidate!!.composition.rules.firstOrNull { it.code == "no_marksman" }
        assertTrue("expected no_marksman rule", rule != null)
        assertEquals("0 slots left => full penalty", -0.4, rule!!.penalty, 1e-12)

        
        val used3 = HashSet<Int>()
        val allies3 = (1..3).map { l ->
            val id = nonMarksmen.first { h -> h.id !in used3 && model.placementsOf(h.id).containsKey(l) }.id
            used3.add(id)
            DraftPick(id, l)
        }
        val lane4 = engine.evaluateLane(model, 4, allies3, emptyList(), used3, false, 100)
        val openGoldCandidate = lane4.results.firstOrNull {
            5 !in (bundle.byId[it.heroId]?.roleIds ?: emptyList())
        }
        assertTrue("expected a non-marksman Jungle candidate", openGoldCandidate != null)
        val goldOpenRule = openGoldCandidate!!.composition.rules.first { it.code == "no_marksman" }
        assertEquals("Gold open should cut no_marksman", -0.4 * (1.0 - 17.0 / 21.0), goldOpenRule.penalty, 1e-9)
    }

    @Test
    fun f07RoleShareCountsViableCatalogLanePool() {
        
        val heroes = listOf(
            hero(1, listOf(4), listOf(1)),
            hero(2, listOf(4), listOf(1)),
            hero(3, listOf(5), listOf(1)),
            hero(4, listOf(1), listOf(1)),
        )
        val byHero = mapOf(
            1 to mapOf(1 to place(1, 1, 3)),
            2 to mapOf(1 to place(2, 1, 4)),
            4 to mapOf(1 to place(4, 1, 0)),
        )
        val model = LensModel(tierBundle(heroes, byHero), null)
        assertEquals("mage share 1/4", 0.25, model.roleShare(1, setOf(4)), 1e-12)
        assertEquals("frontline share tank 1/4", 0.25, model.roleShare(1, setOf(1, 2)), 1e-12)
        assertEquals("missing role no data = 0", 0.0, model.roleShare(1, setOf(6)), 0.0)

        val comp = model.compositionPenalty(listOf(4), emptyList(), openLanes = setOf(1))
        val mage = comp.rules.first { it.code == "no_mage" }
        assertEquals("-0.8 * (1 - 0.25)", -0.8 * 0.75, mage.penalty, 1e-12)
        val noOpen = model.compositionPenalty(listOf(4), emptyList())
        assertEquals("no open lanes => full penalty", -0.8, noOpen.rules.first { it.code == "no_mage" }.penalty, 1e-12)
    }
}
