package com.draftniga.app.scoring

import com.draftniga.app.draft.DraftState
import com.draftniga.app.testutil.assertFiniteGraph
import com.draftniga.app.testutil.draftState
import com.draftniga.app.testutil.loadBundle
import com.draftniga.app.testutil.permuteTeam
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.system.measureNanoTime

class InvariantsTest {
    private val bundle = loadBundle()
    private val engine = ScoringEngine(bundle)
    private val ids = bundle.heroes.map { it.id }
    private val lenses = listOf<Int?>(null, 101, 5, 6, 7, 8, 9)

    @Test
    fun t1EdgeLookupsAreMirroredOrSymmetric() {
        for (lens in lenses) {
            val model = engine.model(lens)
            for (a in ids) {
                assertFalse("counter self $a lens=$lens", model.counterEdge(a, a).known)
                assertEquals(0.0, model.counterEdge(a, a).value, 0.0)
                for (b in ids) {
                    if (a == b) continue
                    val ab = model.counterEdge(a, b)
                    val ba = model.counterEdge(b, a)
                    assertEquals("counter value $a,$b lens=$lens", ab.value, -ba.value, 0.0)
                    assertEquals("counter stat $a,$b lens=$lens", ab.statValue, -ba.statValue, 0.0)
                    assertEquals("counter editorial $a,$b lens=$lens", ab.editorialOffset, -ba.editorialOffset, 0.0)
                    assertEquals("counter known $a,$b lens=$lens", ab.known, ba.known)
                    assertEquals("counter sigma $a,$b lens=$lens", ab.sigma, ba.sigma, 0.0)
                    if (ab.bounds != null) {
                        assertNotNull("mirrored bounds $a,$b lens=$lens", ba.bounds)
                        assertEquals(ab.bounds!!.first, -ba.bounds!!.second, 0.0)
                        assertEquals(ab.bounds!!.second, -ba.bounds!!.first, 0.0)
                    } else {
                        assertNull(ba.bounds)
                    }
                    assertEquals("synergy symmetry $a,$b lens=$lens", model.synergyEdge(a, b), model.synergyEdge(b, a))
                }
            }
        }
    }

    @Test
    fun t2SameInputGivesIdenticalOutput() {
        val rng = Random(4242)
        val state = draftState(rng, ids, 3, 2, 2, laneTags = true, focusLane = 5)
        val first = engine.analyze(state, null, limit = 20)
        val second = engine.analyze(state, null, limit = 20)
        assertEquals(first, second)
        assertEquals(first, ScoringEngine(bundle).analyze(state, null, limit = 20))

        val full = draftState(Random(4343), ids, 5, 5, 0, laneTags = true)
        val picksA = full.allies.mapIndexedNotNull { i, id -> id?.let { DraftPick(it, full.allyLanes[i]) } }
        val picksB = full.enemies.mapIndexedNotNull { i, id -> id?.let { DraftPick(it, full.enemyLanes[i]) } }
        val w1 = engine.winProbability(picksA, picksB, 7)
        val w2 = engine.winProbability(picksA, picksB, 7)
        assertNotNull(w1)
        assertEquals(w1, w2)
    }

    @Test
    fun t3FuzzNoNaNOrInfinityAcrossLenses() {
        val rng = Random(20261220)
        var withWin = 0
        for (iter in 0 until 2000) {
            val lens = lenses[iter % lenses.size]
            val allyCount = rng.nextInt(6)
            val enemyCount = rng.nextInt(6)
            val banCount = rng.nextInt(7)
            val laneTags = rng.nextBoolean()
            val allowDupLanes = rng.nextInt(6) == 0
            val focus = if (laneTags && rng.nextBoolean()) 1 + rng.nextInt(5) else null
            val state = draftState(
                rng, ids, allyCount, enemyCount, banCount,
                laneTags = laneTags,
                focusLane = focus,
                allowDuplicateLanes = allowDupLanes,
            )
            val analysis = engine.analyze(state, lens, limit = 10, offMeta = rng.nextBoolean())
            assertFiniteGraph("iter=$iter lens=$lens suggestions", analysis.suggestions)
            assertFiniteGraph("iter=$iter lens=$lens lanes", analysis.lanes)
            assertFiniteGraph("iter=$iter lens=$lens bans", analysis.bans)
            assertFiniteGraph("iter=$iter lens=$lens threats", analysis.threats)
            analysis.win?.let {
                withWin += 1
                assertFiniteGraph("iter=$iter lens=$lens win", it)
            }
        }
        assertTrue("fuzz should exercise full 5v5 win results", withWin > 0)
    }

    @Test
    fun t4PermutingAlliesOrEnemiesKeepsScores() {
        val rng = Random(77)
        for (iter in 0 until 40) {
            val lens = lenses[iter % lenses.size]
            val state = draftState(rng, ids, 2 + rng.nextInt(3), 2 + rng.nextInt(3), rng.nextInt(4), laneTags = true)
            val usedAllyLanes = state.allyLanes.filterNotNull().toSet()
            val open = EngineConfig.LANE_IDS.filter { it !in usedAllyLanes }
            val focus = open[rng.nextInt(open.size)]
            val focused = state.copy(focusLane = focus)
            val base = engine.suggest(focused, lens, limit = 100)

            val (aTeam, aLanes) = permuteTeam(state.allies, state.allyLanes, rng)
            val (eTeam, eLanes) = permuteTeam(state.enemies, state.enemyLanes, rng)
            val permuted = state.copy(
                allies = aTeam, allyLanes = aLanes,
                enemies = eTeam, enemyLanes = eLanes,
                focusLane = focus,
            )
            val after = engine.suggest(permuted, lens, limit = 100)

            val baseByLane = base.lanes.associateBy { it.lane }
            val afterByLane = after.lanes.associateBy { it.lane }
            assertEquals("lanes iter=$iter", baseByLane.keys, afterByLane.keys)
            for (lane in baseByLane.keys) {
                val b = baseByLane.getValue(lane).results.associate { it.heroId to it.score }
                val a = afterByLane.getValue(lane).results.associate { it.heroId to it.score }
                assertEquals("candidate set iter=$iter lens=$lens lane=$lane", b.keys, a.keys)
                for (id in b.keys) {
                    assertEquals("score order sensitivity iter=$iter lens=$lens hero=$id", b.getValue(id), a.getValue(id), 1e-9)
                }
            }
        }
    }

    @Test
    fun t5UnavailableCandidatesAndMalformedInputs() {
        val a1 = ids[0]
        val a2 = ids[1]
        val e1 = ids[2]
        val e2 = ids[3]
        val ban1 = ids[4]
        val valid = DraftState(
            allies = listOf(a1, a2, null, null, null),
            allyLanes = listOf(1, 2, null, null, null),
            enemies = listOf(e1, null, null, null, null),
            enemyLanes = listOf(1, null, null, null, null),
            bans = listOf(ban1, null, null, null, null, null, null, null, null, null),
            focusLane = 5,
        )
        val clean = engine.analyze(valid, null, limit = 100)
        val candidates = clean.lanes.flatMap { it.results }.map { it.heroId }.toSet()
        assertTrue(candidates.isNotEmpty())
        assertTrue("picked or banned leaked: ${candidates.intersect(setOf(a1, a2, e1, ban1))}", candidates.intersect(setOf(a1, a2, e1, ban1)).isEmpty())

        val occupied = engine.evaluateLane(engine.model(null), 1, listOf(DraftPick(a1, 1)), emptyList(), setOf(ban1), false, 100)
        assertTrue(occupied.results.isEmpty())
        assertTrue(occupied.warnings.any { it.contains("already assigned") })

        val bad = DraftState(
            allies = listOf(a1, a1, 99999, a2, null),
            allyLanes = listOf(1, 1, 3, 1, null),
            enemies = listOf(a1, e1, e2, e2, null),
            enemyLanes = listOf(1, 2, 2, 2, null),
            bans = listOf(a2, ban1, ban1, 88888, null, null, null, null, null, null),
            focusLane = 5,
        )
        val badResult = engine.analyze(bad, null, limit = 100)
        val warnings = badResult.warnings.joinToString(" | ")
        assertTrue("duplicate ally warning missing: $warnings", warnings.contains("duplicate ally"))
        assertTrue("invalid ally ignored warning missing: $warnings", warnings.contains("#99999"))
        assertTrue("cross-team warning missing: $warnings", warnings.contains("both teams"))
        assertTrue("duplicate enemy warning missing: $warnings", warnings.contains("duplicate enemy"))
        assertTrue("duplicate ally lane tag warning missing: $warnings", warnings.contains("duplicate ally lane tag"))
        assertTrue("duplicate enemy lane tag warning missing: $warnings", warnings.contains("duplicate enemy lane tag"))
        assertTrue("ban also picked warning missing: $warnings", warnings.contains("also picked"))
        val badCandidates = (badResult.lanes.flatMap { it.results } + badResult.suggestions).map { it.heroId }.toSet()
        assertTrue(
            "unavailable hero leaked: ${badCandidates.intersect(setOf(a1, a2, e1, e2, ban1))}",
            badCandidates.intersect(setOf(a1, a2, e1, e2, ban1)).isEmpty(),
        )
        assertTrue(badCandidates.none { it == 99999 || it == 88888 })

        
        val duplicateTags = DraftState(
            allies = listOf(a1, a2, null, null, null),
            allyLanes = listOf(1, 1, null, null, null),
            focusLane = 5,
        )
        val dupResult = engine.analyze(duplicateTags, null, limit = 20)
        assertFiniteGraph("duplicate tags", dupResult)
        assertTrue(dupResult.warnings.isNotEmpty())
    }

    @Test
    fun t6WinProbabilityIsComplementary() {
        val rng = Random(99)
        for (iter in 0 until 30) {
            val lens = lenses[iter % lenses.size]
            val state = draftState(rng, ids, 5, 5, 0, laneTags = true)
            val picksA = state.allies.mapIndexed { i, id -> DraftPick(id!!, state.allyLanes[i]) }
            val picksB = state.enemies.mapIndexed { i, id -> DraftPick(id!!, state.enemyLanes[i]) }
            val ab = engine.winProbability(picksA, picksB, lens)
            val ba = engine.winProbability(picksB, picksA, lens)
            assertNotNull(ab)
            assertNotNull(ba)
            assertEquals("rawPA iter=$iter lens=$lens", 1.0, ab!!.rawPA + ba!!.rawPA, 1e-9)
            assertEquals("pA iter=$iter lens=$lens", 1.0, ab.pA + ba.pA, 1e-9)
        }
    }

    @Test
    fun t7FullDraftHasUniqueLanesAndPartialDraftHasNoWinResult() {
        val rng = Random(1234)
        val state = draftState(rng, ids, 5, 5, 2, laneTags = true)
        val picksA = state.allies.mapIndexed { i, id -> DraftPick(id!!, state.allyLanes[i]) }
        val picksB = state.enemies.mapIndexed { i, id -> DraftPick(id!!, state.enemyLanes[i]) }
        val win = engine.winProbability(picksA, picksB, 7)
        assertNotNull(win)
        assertEquals(5, win!!.lanesA.map { it.lane }.toSet().size)
        assertEquals(5, win.lanesB.map { it.lane }.toSet().size)
        assertTrue(win.lanesA.map { it.lane }.toSet() == EngineConfig.LANE_IDS.toSet())
        assertTrue(win.lanesB.map { it.lane }.toSet() == EngineConfig.LANE_IDS.toSet())

        val analysis = engine.analyze(state, null, limit = 10)
        assertNotNull(analysis.win)
        assertEquals(5, analysis.win!!.lanesA.map { it.lane }.toSet().size)
        assertEquals(5, analysis.win!!.lanesB.map { it.lane }.toSet().size)

        assertNull(engine.winProbability(picksA.take(4), picksB, null))
        assertNull(engine.winProbability(picksA, picksB.take(4), null))
        assertNull(engine.winProbability(picksB.take(4), picksA.take(4), null))
        assertNull(engine.winProbability(emptyList(), emptyList(), null))
        val duplicate = picksA.take(4) + DraftPick(picksA[0].heroId, picksA[0].lane)
        assertNull(engine.winProbability(duplicate, picksB, null))
        val partialState = draftState(rng, ids, 3, 3, 0, laneTags = true)
        assertNull(engine.analyze(partialState, null, limit = 10).win)
    }

    @Test
    fun t8SuggestOnFullCatalogueIsFast() {
        val freshEngine = ScoringEngine(bundle)
        val empty = DraftState()
        repeat(3) { freshEngine.suggest(empty, null, limit = 10) }
        val times = ArrayList<Double>()
        repeat(5) {
            val ns = measureNanoTime { freshEngine.suggest(empty, null, limit = 10) }
            times.add(ns / 1_000_000.0)
        }
        val median = times.sorted()[times.size / 2]
        assertTrue("suggest() median ${"%.1f".format(median)} ms (runs=$times) must be < 150 ms", median < 150.0)
    }
}
