package com.draftniga.app.scoring

import com.draftniga.app.data.BundleData
import com.draftniga.app.data.TierPlacement
import com.draftniga.app.draft.DraftState
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.math.tanh
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

private val TAU_BY_TIER = mapOf(0 to 1.5, 1 to 1.3, 2 to 1.1, 3 to 0.9, 4 to 0.7, 5 to 0.4)
private val CONFIDENCE_RANK = mapOf("high" to 3, "medium" to 2, "low" to 1, "meta pick only" to 0)
private const val NOISE_BASE = 1
private const val NOISE_COUNTER = 2
private const val NOISE_SYNERGY = 3

data class Assignment(val map: Map<Int, Int>, val score: Double)

fun enumerateAssignments(
    heroIds: List<Int>,
    lanes: List<Int>,
    scorer: (Int, Int) -> Double,
    fixed: Map<Int, Int> = emptyMap(),
): List<Assignment> {
    val ids = heroIds.distinct()
    val fixedMap = HashMap<Int, Int>()
    for (id in ids) {
        val lane = fixed[id] ?: continue
        if (lane !in lanes) return emptyList()
        fixedMap[id] = lane
    }
    if (fixedMap.values.toSet().size != fixedMap.size) return emptyList()
    val freeIds = ids.filter { it !in fixedMap }
    val fixedLanes = fixedMap.values.toSet()
    val freeLanes = lanes.filter { it !in fixedLanes }
    if (freeLanes.size < freeIds.size) return emptyList()
    val results = ArrayList<Assignment>()
    val used = HashSet<Int>()
    val assign = HashMap(fixedMap)
    fun walk(i: Int, total: Double) {
        if (i == freeIds.size) {
            results.add(Assignment(HashMap(assign), total))
            return
        }
        val id = freeIds[i]
        for (lane in freeLanes) {
            if (lane in used) continue
            used.add(lane)
            assign[id] = lane
            walk(i + 1, total + scorer(id, lane))
            assign.remove(id)
            used.remove(lane)
        }
    }
    walk(0, 0.0)
    val fixedScore = fixedMap.entries.sumOf { scorer(it.key, it.value) }
    return results.map { Assignment(it.map, it.score + fixedScore) }.sortedByDescending { it.score }
}

fun softmaxMix(assignments: List<Assignment>, within: Double = 0.3, maxCount: Int = 3): List<Assignment> {
    if (assignments.isEmpty()) return emptyList()
    val best = assignments.first().score
    val top = assignments.filter { best - it.score <= within }.take(maxCount)
    val total = top.sumOf { exp(it.score - best) }.takeIf { it > 0 } ?: 1.0
    return top.map { it.copy(score = exp(it.score - best) / total) }
}

private data class Normalized(
    val allies: List<DraftPick>,
    val enemies: List<DraftPick>,
    val bans: List<Int>,
    val warnings: List<String>,
)

class ScoringEngine(val bundle: BundleData) {
    private val models = ConcurrentHashMap<Int, LensModel>()

    fun model(lens: Int?): LensModel = models.getOrPut(lens ?: -1) { LensModel(bundle, lens) }

    fun lensLabel(lens: Int?): String = model(lens).lensLabel

    fun availableBrackets(): List<Int> =
        EngineConfig.UI_BRACKETS.filter { it == 101 || bundle.stats.brackets.contains(it) }

    fun availablePeriods(): List<Int> = bundle.stats.periods.sorted()

    

    private fun normalize(allies: List<DraftPick>, enemies: List<DraftPick>, bans: List<Int>, model: LensModel): Normalized {
        val warnings = ArrayList<String>()
        fun clean(list: List<DraftPick>, label: String): List<DraftPick> {
            val seen = HashSet<Int>()
            val out = ArrayList<DraftPick>()
            for (p in list) {
                if (p.heroId !in model.published) {
                    warnings.add("$label #${p.heroId} ignored")
                    continue
                }
                if (!seen.add(p.heroId)) {
                    warnings.add("duplicate $label #${p.heroId}")
                    continue
                }
                val lane = p.lane?.takeIf { it in EngineConfig.LANE_IDS }
                out.add(DraftPick(p.heroId, lane))
            }
            return out
        }
        var allyFinal = clean(allies, "ally")
        var enemyFinal = clean(enemies, "enemy")
        val allySet = allyFinal.map { it.heroId }.toSet()
        if (enemyFinal.any { it.heroId in allySet }) {
            warnings.add("hero on both teams removed from enemy")
            enemyFinal = enemyFinal.filter { it.heroId !in allySet }
        }
        for ((label, list) in listOf("ally" to allyFinal, "enemy" to enemyFinal)) {
            val lanes = list.mapNotNull { it.lane }
            if (lanes.size != lanes.toSet().size) warnings.add("duplicate $label lane tag")
        }
        val banFinal = ArrayList<Int>()
        val seen = HashSet<Int>()
        for (id in bans) {
            if (id !in model.published) {
                warnings.add("ban #$id ignored")
                continue
            }
            if (!seen.add(id)) continue
            if (id in allySet || enemyFinal.any { it.heroId == id }) warnings.add("ban #$id also picked")
            banFinal.add(id)
        }
        return Normalized(allyFinal, enemyFinal, banFinal, warnings)
    }

    private fun normalizeForState(state: DraftState, model: LensModel): Normalized = normalize(
        allies = state.allies.mapIndexedNotNull { i, id -> id?.let { DraftPick(it, state.allyLanes[i]) } },
        enemies = state.enemies.mapIndexedNotNull { i, id -> id?.let { DraftPick(it, state.enemyLanes[i]) } },
        bans = state.bans.filterNotNull(),
        model = model,
    )

    

    fun suggest(
        state: DraftState,
        lens: Int?,
        limit: Int = 10,
        offMeta: Boolean = false,
    ): SuggestResult {
        val model = model(lens)
        val draft = normalizeForState(state, model)
        val warnings = ArrayList(draft.warnings)
        model.tierFreshnessWarning?.let { if (it !in warnings) warnings.add(it) }
        val focus = state.focusLane?.takeIf { it in EngineConfig.LANE_IDS }
        val open = if (focus != null) listOf(focus) else EngineConfig.LANE_IDS.filter { lane ->
            draft.allies.none { it.lane == lane } && draft.allies.size < 5
        }
        if (open.isEmpty()) warnings.add("no open lane")
        val lanes = open.map { lane ->
            evaluateLane(model, lane, draft.allies, draft.enemies, draft.bans.toSet(), offMeta, limit).also {
                warnings.addAll(it.warnings)
            }
        }
        return SuggestResult(lanes, warnings.distinct())
    }

    fun evaluateLane(
        model: LensModel,
        targetLane: Int,
        allies: List<DraftPick>,
        enemies: List<DraftPick>,
        bans: Set<Int>,
        offMeta: Boolean = false,
        limit: Int = 30,
    ): LaneSuggestion {
        val warnings = ArrayList<String>()
        model.tierFreshnessWarning?.let { warnings.add(it) }
        val laneName = EngineConfig.laneName(targetLane)
        if (allies.any { it.lane == targetLane }) {
            return LaneSuggestion(targetLane, laneName, emptyList(), 0, listOf("$laneName already assigned"))
        }
        if (allies.size > 4) {
            return LaneSuggestion(targetLane, laneName, emptyList(), 0, listOf("all ally slots filled"))
        }

        val selected = (allies.map { it.heroId } + enemies.map { it.heroId }).toSet()
        val available = model.ids.filter { it !in selected && it !in bans }
        val allowedAllyLanes = EngineConfig.LANE_IDS.filter { it != targetLane }
        val fixed = allies.mapNotNull { p -> p.lane?.let { p.heroId to it } }.toMap()
        var assignments = enumerateAssignments(allies.map { it.heroId }, allowedAllyLanes, model::logPrior, fixed)
        if (assignments.isEmpty()) {
            warnings.add("no valid ally lane assignment")
            assignments = listOf(Assignment(emptyMap(), 0.0))
        }
        val mix = softmaxMix(assignments).ifEmpty { listOf(Assignment(emptyMap(), 1.0)) }
        if (mix.size > 1) warnings.add("lane assignment ambiguous")

        val kEnemyRemaining = max(0, 5 - enemies.size)
        val openEnemyLanes = EngineConfig.LANE_IDS.filter { lane -> enemies.none { it.lane == lane } }
        
        val occupiedAfterPick = HashSet<Int>()
        occupiedAfterPick.add(targetLane)
        for (ally in allies) ally.lane?.let { occupiedAfterPick.add(it) }
        val openLanesAfterPick = EngineConfig.LANE_IDS.filter { it !in occupiedAfterPick }.toSet()
        val enemyOmegas = enemies.map { e ->
            Triple(e.heroId, e.lane, model.omega(targetLane, e.heroId, e.lane))
        }

        val pool = ArrayList<RiskPoolItem>()
        var poolNorm = 0.0
        if (kEnemyRemaining > 0) {
            for (heroId in available) {
                var best: TierPlacement? = null
                for (lane in openEnemyLanes) {
                    val p = model.placementsOf(heroId)[lane] ?: continue
                    if (best == null || p.tierRank < best.tierRank) best = p
                }
                if (best == null) continue
                val tau = TAU_BY_TIER[best.tierRank] ?: 0.4
                val weight = model.frameOf(heroId).pickRate * tau
                if (weight <= 0) continue
                val omega = model.omega(targetLane, heroId, best.laneId)
                pool.add(RiskPoolItem(heroId, best.laneId, tau, weight, omega))
                poolNorm += weight
            }
        }

        val candidates = model.ids.filter { id ->
            if (id in selected || id in bans) return@filter false
            val placed = model.placementsOf(id).containsKey(targetLane)
            val apiLane = bundle.byId[id]?.laneIds?.contains(targetLane) == true
            placed || (offMeta && apiLane)
        }
        if (candidates.isEmpty()) {
            warnings.add("no available $laneName heroes")
            return LaneSuggestion(targetLane, laneName, emptyList(), 0, warnings)
        }

        val results = ArrayList<Suggestion>(candidates.size)
        val termSigmas = HashMap<Int, TermSigmas>(candidates.size)
        for (heroId in candidates) {
            val frame = model.frameOf(heroId)
            val placement = model.placementsOf(heroId)[targetLane]
            val tierPts = model.tierPoints(heroId, targetLane)
            val nViable = model.nViableLanes(heroId)
            val banPts = 1.5 * max(0.0, 2.0 * (frame.banPercentile - 0.5))
            val flex = 0.25 * min(max(nViable - 1, 0), 2) * (kEnemyRemaining / 5.0)
            val statsTrust = if (model.hasBetterTierElsewhere(heroId, targetLane)) {
                EngineConfig.OFF_ROLE_TRUST
            } else {
                1.0
            }
            val statsRaw = statsTrust * 0.6 * (frame.wrAdj - 50.0) +
                statsTrust * 0.3 * frame.trend +
                0.5 * banPts
            val statsPts = if (statsRaw.isFinite()) {
                statsRaw.coerceIn(-EngineConfig.STATS_CAP, EngineConfig.STATS_CAP)
            } else {
                0.0
            }
            val baseParts = BaseParts(frame.wrAdj, frame.wr, frame.trend, tierPts, banPts, flex, nViable)
            val base = statsPts + 1.0 * tierPts + 1.0 * flex
            
            val reliability = frame.r.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: 0.0
            val baseSpread = EngineConfig.SD_BASE_WEIGHT * model.referenceSd * (1.0 - reliability)
            val tierAmbiguity = EngineConfig.TIER_AMBIGUITY
            val baseVariance = max(0.0, baseSpread * baseSpread + tierAmbiguity * tierAmbiguity)

            var weightedCounter = 0.0
            var counterVariance = 0.0
            val counterEvidence = ArrayList<Evidence>(enemies.size)
            for ((enemyId, enemyLane, omega) in enemyOmegas) {
                val edge = model.counterEdge(heroId, enemyId)
                val contribution = omega * edge.value
                weightedCounter += contribution
                counterVariance += (omega * edge.sigma).pow(2)
                counterEvidence.add(
                    Evidence(
                        type = "counter",
                        heroId = enemyId,
                        heroName = bundle.byId[enemyId]?.name ?: "#$enemyId",
                        lane = enemyLane,
                        value = edge.value,
                        used = contribution,
                        source = edge.source,
                        known = edge.known,
                    ),
                )
            }
            val cTerm = EngineConfig.COUNTER_CAP * tanh(weightedCounter / EngineConfig.COUNTER_CAP)

            val phi = if (allies.isEmpty()) 0.0 else (allies.size + 1) / 5.0
            val comp = model.compositionPenalty(
                allies.map { it.heroId } + heroId,
                enemies.map { it.heroId },
                phi,
                EngineConfig.COMP_CLAMP_SUGGESTION,
                openLanes = openLanesAfterPick,
            )
            val risk = riskFor(
                model, heroId, pool, poolNorm, kEnemyRemaining,
                if (kEnemyRemaining > 0) available else emptyList(),
            )
            val riskTerm = -EngineConfig.RISK_WEIGHT * risk.risk

            val assignmentResults = ArrayList<AssignmentResult>(mix.size)
            for (item in mix) {
                var synergySum = 0.0
                var synergyVariance = 0.0
                val synergyEvidence = ArrayList<Evidence>(allies.size)
                for (ally in allies) {
                    val la = item.map[ally.heroId] ?: continue
                    val edge = model.synergyEdge(heroId, ally.heroId)
                    val g = edge.value * model.synergyDiscount(heroId, ally.heroId, edge.value, targetLane, la)
                    val relevance = EngineConfig.RS[la][targetLane]
                    synergySum += relevance * g
                    synergyVariance += (0.6 * relevance * edge.sigma).pow(2)
                    synergyEvidence.add(
                        Evidence(
                            type = "synergy",
                            heroId = ally.heroId,
                            heroName = bundle.byId[ally.heroId]?.name ?: "#${ally.heroId}",
                            lane = la,
                            value = edge.value,
                            used = relevance * g,
                            source = edge.source,
                            known = edge.known,
                        ),
                    )
                }
                val y = EngineConfig.SYNERGY_CAP * tanh(synergySum / EngineConfig.SYNERGY_CAP)
                val variance = counterVariance + synergyVariance
                val score = base + cTerm + 0.6 * y + 0.8 * comp.k + riskTerm
                assignmentResults.add(AssignmentResult(item.score, score, y, variance, synergyVariance, synergyEvidence))
            }
            val weightSum = assignmentResults.sumOf { it.weight }.takeIf { it > 0 } ?: 1.0
            val score = assignmentResults.sumOf { it.weight * it.score } / weightSum
            val edgeVariance = assignmentResults.sumOf { it.weight * it.variance } / weightSum
            val synergyVarianceMixed = assignmentResults.sumOf { it.weight * it.synergyVariance } / weightSum
            
            val variance = baseVariance + edgeVariance
            val sd = sqrt(max(0.0, variance))
            termSigmas[heroId] = TermSigmas(
                base = sqrt(max(0.0, baseVariance)),
                counter = sqrt(max(0.0, counterVariance)),
                synergy = sqrt(max(0.0, synergyVarianceMixed)),
            )
            val yBar = assignmentResults.sumOf { it.weight * it.y } / weightSum
            val bestAssignment = assignmentResults.maxByOrNull { it.weight }

            val connections = allies.size + enemies.size
            val knownConnections = enemies.count { model.counterEdge(heroId, it.heroId).known } +
                allies.count { model.synergyEdge(heroId, it.heroId).known }
            val coverage = if (connections > 0) knownConnections.toDouble() / connections else 0.0
            val sigmaSum = enemies.sumOf { model.counterEdge(heroId, it.heroId).sigma } +
                allies.sumOf { model.synergyEdge(heroId, it.heroId).sigma }
            val meanSigma = if (connections > 0) sigmaSum / connections else 0.0
            val confidence = confidenceLabel(coverage, meanSigma, connections)
            val evidence = counterEvidence + (bestAssignment?.synergyEvidence ?: emptyList())
            val suggestion = Suggestion(
                heroId = heroId,
                name = frame.name,
                lane = targetLane,
                laneName = laneName,
                tier = placement,
                offMeta = placement == null,
                score = score,
                bandLo = score - 1.28 * sd,
                bandHi = score + 1.28 * sd,
                sd = sd,
                confidence = confidence,
                coverage = coverage,
                meanSigma = meanSigma,
                components = Components(base, cTerm, 0.6 * yBar, 0.8 * comp.k, riskTerm, risk.risk),
                baseParts = baseParts,
                composition = comp,
                risk = risk,
                evidence = evidence,
                stats = SuggestionStats(frame.wr, frame.pickRate, frame.banRate, frame.r, frame.trend),
                tossUp = false,
                pTop3 = 0.0,
                reason = "",
            )
            results.add(suggestion.copy(reason = reasonFor(suggestion, frame, placement, laneName)))
        }

        results.sortWith(
            compareByDescending<Suggestion> { it.score }
                .thenByDescending { it.components.counter }
                .thenByDescending { CONFIDENCE_RANK[it.confidence] ?: 0 }
                .thenBy { it.components.riskRaw }
                .thenBy { it.heroId },
        )
        val pTop3 = computePTop3(results, termSigmas)
        for (i in results.indices) {
            val p = pTop3[i].takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: 0.0
            results[i] = results[i].copy(pTop3 = p)
        }
        
        val tossFlags = BooleanArray(results.size)
        for (i in 0 until results.size - 1) {
            val a = results[i]
            val b = results[i + 1]
            val threshold = 0.5 * sqrt(max(0.0, a.sd * a.sd + b.sd * b.sd))
            if (Math.abs(a.score - b.score) < threshold) {
                tossFlags[i] = true
                tossFlags[i + 1] = true
            }
        }
        for (i in results.indices) {
            if (tossFlags[i]) results[i] = results[i].copy(tossUp = true)
        }
        if (enemies.isEmpty()) warnings.add("no enemies: counters inactive")
        if (allies.isEmpty()) warnings.add("no allies: synergy inactive")
        if (kEnemyRemaining == 0) warnings.add("all enemies known: risk zero")
        return LaneSuggestion(targetLane, laneName, results.take(limit), results.size, warnings.distinct())
    }

    private data class RiskPoolItem(
        val heroId: Int,
        val lane: Int,
        val tau: Double,
        val weight: Double,
        val omega: Double,
    )

    private fun riskFor(
        model: LensModel,
        candidateId: Int,
        pool: List<RiskPoolItem>,
        norm: Double,
        kEnemyRemaining: Int,
        available: List<Int>,
    ): RiskInfo {
        if (kEnemyRemaining <= 0) return RiskInfo(0.0, 0, emptyList())
        if (kEnemyRemaining >= 5) return RiskInfo(0.0, 0, emptyList())
        if (norm <= 0 || pool.isEmpty()) return RiskInfo(0.0, 0, emptyList())
        var outlookRaw = 0.0
        val threats = ArrayList<RiskThreat>()
        for (h in pool) {
            if (h.heroId == candidateId) continue
            val edge = model.counterEdge(h.heroId, candidateId)
            val edgeValue = edge.value.takeIf { it.isFinite() } ?: continue
            if (edgeValue == 0.0) continue
            val omega = h.omega.takeIf { it.isFinite() } ?: continue
            val share = h.weight / norm
            val pickProbability = 1.0 - (1.0 - share).pow(kEnemyRemaining.toDouble())
            
            
            val contribution = pickProbability * omega * edgeValue
            if (!contribution.isFinite()) continue
            outlookRaw += contribution
            if (contribution > 0) {
                threats.add(
                    RiskThreat(
                        heroId = h.heroId,
                        name = bundle.byId[h.heroId]?.name ?: "#${h.heroId}",
                        lane = h.lane,
                        probability = pickProbability,
                        omega = h.omega,
                        edge = edgeValue,
                        contribution = contribution,
                    ),
                )
            }
        }
        threats.sortByDescending { it.contribution }
        val cap = EngineConfig.RISK_CAP
        val outlook = if (outlookRaw.isFinite()) cap * tanh(outlookRaw / cap) else 0.0
        return RiskInfo(outlook, pool.size, threats.take(5))
    }

    private data class AssignmentResult(
        val weight: Double,
        val score: Double,
        val y: Double,
        val variance: Double,
        val synergyVariance: Double,
        val synergyEvidence: List<Evidence>,
    )

    
    private data class TermSigmas(
        val base: Double,
        val counter: Double,
        val synergy: Double,
    )

    




    private fun computePTop3(
        results: List<Suggestion>,
        sigmas: Map<Int, TermSigmas>,
    ): DoubleArray {
        val n = results.size
        if (n == 0) return DoubleArray(0)
        val draws = EngineConfig.TOP3_DRAWS
        if (draws <= 0) return DoubleArray(n) { 0.0 }
        if (n <= 3) return DoubleArray(n) { 1.0 }
        val counts = IntArray(n)
        val rng = Mulberry32(EngineConfig.TOP3_SEED)
        val drawn = DoubleArray(n)
        for (d in 0 until draws) {
            for (i in 0 until n) {
                val s = results[i]
                val t = sigmas[s.heroId] ?: TermSigmas(s.sd, 0.0, 0.0)
                var v = s.score
                if (t.base > 0.0 && t.base.isFinite()) v += gaussian(rng) * t.base
                if (t.counter > 0.0 && t.counter.isFinite()) v += gaussian(rng) * t.counter
                if (t.synergy > 0.0 && t.synergy.isFinite()) v += gaussian(rng) * t.synergy
                drawn[i] = if (v.isFinite()) v else s.score
            }
            var b0 = -1
            var b1 = -1
            var b2 = -1
            for (i in 0 until n) {
                val v = drawn[i]
                if (b0 < 0 || v > drawn[b0]) {
                    b2 = b1
                    b1 = b0
                    b0 = i
                } else if (b1 < 0 || v > drawn[b1]) {
                    b2 = b1
                    b1 = i
                } else if (b2 < 0 || v > drawn[b2]) {
                    b2 = i
                }
            }
            counts[b0] += 1
            counts[b1] += 1
            counts[b2] += 1
        }
        return DoubleArray(n) { counts[it].toDouble() / draws }
    }

    private fun confidenceLabel(coverage: Double, meanSigma: Double, selectedCount: Int): String {
        if (selectedCount < 1) return "meta pick only"
        if (coverage >= EngineConfig.HIGH_COVERAGE && meanSigma <= EngineConfig.HIGH_MEAN_SIGMA) return "high"
        if (coverage >= EngineConfig.MEDIUM_COVERAGE) return "medium"
        return "low"
    }

    private fun reasonFor(s: Suggestion, frame: Frame, placement: TierPlacement?, laneName: String): String {
        val topCounter = s.evidence.filter { it.type == "counter" && it.used > 0.6 }.maxByOrNull { it.used }
        if (topCounter != null) return "counters ${topCounter.heroName} +${fmt1(topCounter.used)}"
        val topSynergy = s.evidence.filter { it.type == "synergy" && it.used > 0.4 }.maxByOrNull { it.used }
        if (topSynergy != null) return "synergy +${fmt1(topSynergy.used)}"
        val threat = s.risk.threats.firstOrNull()
        if (threat != null && threat.contribution > 0.8) return "exposed: ${threat.name}"
        if (placement?.tierRank == 0) return "BEST $laneName"
        if (frame.banPercentile > 0.85) return "high ban"
        if (frame.trend > 0.15) return "rising"
        if (s.offMeta) return "off-meta"
        return "safe pick"
    }

    

    fun suggestComp(
        state: DraftState,
        lens: Int?,
        beamWidth: Int = 3,
        branch: Int = 3,
    ): CompResult {
        val model = model(lens)
        val draft = normalizeForState(state, model)
        val warnings = ArrayList(draft.warnings)
        model.tierFreshnessWarning?.let { if (it !in warnings) warnings.add(it) }
        var initial = draft.allies.toMutableList()
        if (initial.any { it.lane == null }) {
            val fixed = initial.mapNotNull { p -> p.lane?.let { p.heroId to it } }.toMap()
            val best = enumerateAssignments(initial.map { it.heroId }, EngineConfig.LANE_IDS, model::logPrior, fixed).firstOrNull()
            if (best != null) {
                initial = initial.map { p -> p.copy(lane = p.lane ?: best.map[p.heroId]) }.toMutableList()
            } else {
                warnings.add("contradictory lane tags")
            }
        }
        val cache = HashMap<String, LaneSuggestion>()
        fun evaluate(lane: Int, allies: List<DraftPick>, limit: Int): LaneSuggestion {
            val key = "$lane|${allies.sortedBy { it.heroId }.joinToString { "${it.heroId}@${it.lane}" }}|" +
                "${draft.enemies.sortedBy { it.heroId }.joinToString { "${it.heroId}@${it.lane}" }}|" +
                "${draft.bans.sorted().joinToString(",")}|$limit"
            return cache.getOrPut(key) {
                evaluateLane(model, lane, allies, draft.enemies, draft.bans.toSet(), false, limit)
            }
        }

        data class CompState(val allies: List<DraftPick>, val picks: List<CompPick>, val score: Double)
        var states = listOf(CompState(initial.toList(), emptyList(), 0.0))
        var guard = 0
        while (states.firstOrNull()?.allies?.size ?: 5 < 5 && guard < 8) {
            guard += 1
            val next = ArrayList<CompState>()
            for (state in states) {
                val open = EngineConfig.LANE_IDS.filter { l -> state.allies.none { it.lane == l } }
                if (open.isEmpty()) {
                    next.add(state)
                    continue
                }
                for (lane in open) {
                    val entry = evaluate(lane, state.allies, branch)
                    for (pick in entry.results.take(branch)) {
                        next.add(
                            CompState(
                                allies = state.allies + DraftPick(pick.heroId, lane),
                                picks = state.picks + CompPick(pick.heroId, pick.name, lane, pick.laneName, pick.score, pick.confidence),
                                score = state.score + pick.score,
                            ),
                        )
                    }
                }
            }
            if (next.isEmpty()) break
            val byKey = HashMap<String, CompState>()
            for (s in next) {
                val key = s.allies.sortedBy { it.heroId }.joinToString { "${it.heroId}@${it.lane}" }
                val prev = byKey[key]
                if (prev == null || prev.score < s.score) byKey[key] = s
            }
            states = byKey.values.sortedByDescending { it.score }.take(beamWidth)
        }
        val best = states.firstOrNull() ?: CompState(emptyList(), emptyList(), 0.0)
        var finalScore: Double? = null
        if (best.allies.size == 5) {
            val last = best.allies.last()
            val entry = evaluate(last.lane!!, best.allies.dropLast(1), 500)
            finalScore = entry.results.firstOrNull { it.heroId == last.heroId }?.score
        }
        if (best.allies.size < 5) warnings.add("could not fill every lane")
        return CompResult(best.allies, best.picks, finalScore, warnings.distinct())
    }

    

    






    fun banCandidates(state: DraftState, lens: Int?, limit: Int = 3): List<BanCandidate> {
        val model = model(lens)
        val draft = normalizeForState(state, model)
        val picked = (draft.allies.map { it.heroId } + draft.enemies.map { it.heroId }).toSet()
        val banned = draft.bans.toSet()
        val pool = model.ids.filter { it !in picked && it !in banned }
        if (pool.isEmpty()) return emptyList()

        val remainingPicks = (EngineConfig.BAN_ENEMY_PICKS - draft.enemies.size).coerceAtLeast(0)
        val share = HashMap<Int, Double>(pool.size)
        var shareSum = 0.0
        if (remainingPicks > 0) {
            for (id in pool) {
                val frame = model.frameOf(id)
                val s = max(0.0, frame.pickRate) + max(0.0, frame.banRate) / EngineConfig.BAN_SLOTS
                if (s.isFinite() && s > 0.0) {
                    share[id] = s
                    shareSum += s
                }
            }
        }

        val out = ArrayList<BanCandidate>(pool.size)
        for (id in pool) {
            val frame = model.frameOf(id)
            val p = if (remainingPicks > 0 && shareSum > 0.0) {
                (remainingPicks * (share[id] ?: 0.0) / shareSum).coerceIn(0.0, 1.0)
            } else 0.0
            val advantage = model.banAdvantage(id)
            val threat = draft.allies.maxOfOrNull { model.counterEdge(id, it.heroId).value } ?: 0.0
            val positiveThreat = if (threat.isFinite() && threat > 0.0) {
                EngineConfig.COUNTER_CAP * tanh(threat / EngineConfig.COUNTER_CAP)
            } else {
                0.0
            }
            val score = p * advantage + positiveThreat
            val reason = when {
                threat > 1.5 && draft.allies.isNotEmpty() -> {
                    val target = draft.allies.maxByOrNull { model.counterEdge(id, it.heroId).value }
                    "counters ${bundle.byId[target?.heroId ?: 0]?.name ?: "ally"}"
                }
                else -> "ban ${(frame.banRate * 100).toInt()}%"
            }
            out.add(BanCandidate(id, frame.name, if (score.isFinite()) score else positiveThreat, frame.banRate, reason))
        }
        return out.sortedWith(
            compareByDescending<BanCandidate> { it.score }
                .thenByDescending { it.banRate }
                .thenBy { it.heroId },
        ).take(limit)
    }

    fun threatLines(state: DraftState, lens: Int?): List<ThreatLine> {
        val model = model(lens)
        val draft = normalizeForState(state, model)
        val out = ArrayList<ThreatLine>()
        for (enemy in draft.enemies) {
            val best = draft.allies.maxByOrNull { model.counterEdge(enemy.heroId, it.heroId).value }
            val edge = best?.let { model.counterEdge(enemy.heroId, it.heroId).value } ?: 0.0
            if (best != null && edge > 0.3) {
                out.add(
                    ThreatLine(
                        enemy.heroId,
                        bundle.byId[enemy.heroId]?.name ?: "#${enemy.heroId}",
                        "${bundle.byId[enemy.heroId]?.name ?: "#${enemy.heroId}"} beats ${bundle.byId[best.heroId]?.name ?: "#${best.heroId}"} +${fmt1(edge)}",
                        best.lane,
                        edge,
                    ),
                )
            } else {
                val lane = enemy.lane ?: EngineConfig.LANE_IDS.maxByOrNull { model.prior(enemy.heroId)[it] }
                out.add(
                    ThreatLine(
                        enemy.heroId,
                        bundle.byId[enemy.heroId]?.name ?: "#${enemy.heroId}",
                        "${bundle.byId[enemy.heroId]?.name ?: "#${enemy.heroId}"} → ${EngineConfig.laneName(lane ?: 1)}",
                        lane,
                        0.0,
                    ),
                )
            }
        }
        return out.take(5)
    }

    fun teamShape(state: DraftState, lens: Int?): TeamShape {
        val model = model(lens)
        val draft = normalizeForState(state, model)
        val lanes = draft.allies.map { p ->
            p.lane ?: EngineConfig.LANE_IDS.maxByOrNull { model.prior(p.heroId)[it] }
        }
        val coverage = lanes.filterNotNull().toSet().size
        val c = model.roleCounts(draft.allies.map { it.heroId })
        val identity = ArrayList<String>()
        if ((c[1] ?: 0.0) + (c[2] ?: 0.0) >= 1) identity.add("frontline")
        if ((c[1] ?: 0.0) + (c[6] ?: 0.0) >= 1) identity.add("engage")
        if ((c[3] ?: 0.0) >= 1) identity.add("pick")
        if ((c[4] ?: 0.0) + (c[5] ?: 0.0) >= 2) identity.add("poke")
        if ((c[6] ?: 0.0) >= 1) identity.add("sustain")
        if ((c[4] ?: 0.0) >= 1) identity.add("burst")
        if ((c[5] ?: 0.0) >= 1) identity.add("dps")
        val warnings = ArrayList<String>()
        val openLanes = EngineConfig.LANE_IDS.filter { it !in lanes }.toSet()
        val comp = model.compositionPenalty(
            draft.allies.map { it.heroId },
            draft.enemies.map { it.heroId },
            openLanes = openLanes,
        )
        comp.rules.forEach { warnings.add(it.label) }
        if (draft.allies.mapNotNull { it.lane }.size != draft.allies.mapNotNull { it.lane }.toSet().size) {
            warnings.add("lane conflict")
        }
        return TeamShape(coverage, identity.take(3).ifEmpty { listOf("open") }, warnings)
    }

    

    fun analyze(state: DraftState, lens: Int?, limit: Int = 10, offMeta: Boolean = false): DraftAnalysis {
        val model = model(lens)
        val draft = normalizeForState(state, model)
        val suggest = suggest(state, lens, limit, offMeta)
        val focus = state.focusLane
        val suggestions = if (focus != null) {
            suggest.lanes.firstOrNull()?.results ?: emptyList()
        } else {
            suggest.lanes.flatMap { it.results }
                .groupBy { it.heroId }
                .map { (_, list) -> list.maxBy { it.score } }
                .sortedByDescending { it.score }
                .take(limit)
        }
        val win = if (draft.allies.size == 5 && draft.enemies.size == 5) {
            winProbability(draft.allies, draft.enemies, lens)
        } else null
        val warnings = (suggest.warnings + (win?.warnings ?: emptyList())).distinct()
        return DraftAnalysis(
            suggestions = suggestions,
            lanes = suggest.lanes,
            win = win,
            bans = banCandidates(state, lens),
            threats = threatLines(state, lens),
            shape = teamShape(state, lens),
            warnings = warnings,
            lensLabel = model.lensLabel,
        )
    }

    

    fun winProbability(
        allies: List<DraftPick>,
        enemies: List<DraftPick>,
        lens: Int?,
        samples: Int = EngineConfig.MC_SAMPLES,
    ): WinResult? {
        val model = model(lens)
        val a = normalize(allies, emptyList(), emptyList(), model)
        val b = normalize(enemies, emptyList(), emptyList(), model)
        val idsA = a.allies.map { it.heroId }
        val idsB = b.allies.map { it.heroId }
        if (idsA.size != 5 || idsB.size != 5) return null
        if ((idsA + idsB).toSet().size != 10) return null
        val tagA = a.allies.mapNotNull { p -> p.lane?.let { p.heroId to it } }.toMap()
        val tagB = b.allies.mapNotNull { p -> p.lane?.let { p.heroId to it } }.toMap()
        val assignA = enumerateAssignments(idsA, EngineConfig.LANE_IDS, model::teamLaneScore, tagA)
        val assignB = enumerateAssignments(idsB, EngineConfig.LANE_IDS, model::teamLaneScore, tagB)
        if (assignA.isEmpty() || assignB.isEmpty()) return null
        val bestA = assignA.first()
        val bestB = assignB.first()
        val laneOfA = bestA.map
        val laneOfB = bestB.map
        val warnings = ArrayList<String>()
        model.tierFreshnessWarning?.let { warnings.add(it) }
        if (assignA.size > 1 && bestA.score - assignA[1].score < 0.3) warnings.add("ally lanes ambiguous")
        if (assignB.size > 1 && bestB.score - assignB[1].score < 0.3) warnings.add("enemy lanes ambiguous")

        fun strength(heroId: Int, laneId: Int): Double {
            val f = model.frameOf(heroId)
            return 0.8 * (f.wrAdj - 50.0) + 0.3 * f.trend + 0.5 * model.tierPoints(heroId, laneId)
        }
        val sA = idsA.associateWith { strength(it, laneOfA[it] ?: 1) }
        val sB = idsB.associateWith { strength(it, laneOfB[it] ?: 1) }
        val dStr = idsA.sumOf { sA[it] ?: 0.0 } - idsB.sumOf { sB[it] ?: 0.0 }
        
        val baseSdA = idsA.map { it to heroBaseSd(model, it) }
        val baseSdB = idsB.map { it to heroBaseSd(model, it) }

        var counterDelta = 0.0
        val counterPairs = ArrayList<CounterPair>()
        for (heroA in idsA) {
            for (heroB in idsB) {
                val la = laneOfA[heroA] ?: 1
                val lb = laneOfB[heroB] ?: 1
                val relevance = EngineConfig.R[la][lb]
                val edge = model.counterEdge(heroA, heroB)
                val contribution = relevance * edge.value
                counterDelta += contribution
                counterPairs.add(CounterPair(heroA, heroB, la, lb, relevance, edge, contribution))
            }
        }
        val dCtr = EngineConfig.WIN_COUNTER_CAP * tanh(counterDelta / EngineConfig.WIN_COUNTER_CAP)

        val synA = teamSynergy(model, idsA, laneOfA)
        val synB = teamSynergy(model, idsB, laneOfB)
        val dSyn = EngineConfig.WIN_SYNERGY_CAP * tanh((synA.total - synB.total) / EngineConfig.WIN_SYNERGY_CAP)

        val compA = model.compositionPenalty(idsA, idsB, 1.0, EngineConfig.COMP_CLAMP_TEAM)
        val compB = model.compositionPenalty(idsB, idsA, 1.0, EngineConfig.COMP_CLAMP_TEAM)
        val dComp = compA.k - compB.k

        val dTotal = dStr + dCtr + dSyn + dComp
        val z = EngineConfig.WIN_ETA * EngineConfig.WIN_LOGIT_SCALE * dTotal
        val rawPA = logistic(z)
        val mc = monteCarlo(
            model,
            counterPairs,
            synA.pairs,
            synB.pairs,
            baseSdA,
            baseSdB,
            dStr,
            dComp,
            samples.coerceIn(50, 20000),
        )
        
        val pA = mc.median
        val pB = 1.0 - pA
        val bandStraddles = mc.p10 < 0.5 && mc.p90 > 0.5
        var verdict = when {
            pA >= 0.6 -> "Team A clearly favored"
            pA >= 0.55 -> "Team A slightly favored"
            pA >= 0.45 -> "Toss-up"
            pA > 0.4 -> "Team B slightly favored"
            else -> "Team B clearly favored"
        }
        if (verdict == "Toss-up" && bandStraddles) verdict = "Toss-up · band crosses 50%"

        val laneDuels = ArrayList<LaneDuel>()
        for (lane in EngineConfig.LANE_IDS) {
            val heroA = idsA.firstOrNull { laneOfA[it] == lane } ?: continue
            val heroB = idsB.firstOrNull { laneOfB[it] == lane } ?: continue
            laneDuels.add(
                LaneDuel(
                    lane = lane,
                    laneName = EngineConfig.laneFull(lane),
                    type = "1v1",
                    a = listOf(heroA),
                    b = listOf(heroB),
                    aNames = listOf(bundle.byId[heroA]?.name ?: "#$heroA"),
                    bNames = listOf(bundle.byId[heroB]?.name ?: "#$heroB"),
                    strengthDiff = (sA[heroA] ?: 0.0) - (sB[heroB] ?: 0.0),
                    edge = model.counterEdge(heroA, heroB).value * EngineConfig.R[lane][lane],
                ),
            )
        }
        val duoLanes = listOf(5, 3)
        val aDuo = idsA.filter { laneOfA[it] in duoLanes }
        val bDuo = idsB.filter { laneOfB[it] in duoLanes }
        var duoEdge = 0.0
        for (heroA in aDuo) {
            for (heroB in bDuo) {
                duoEdge += EngineConfig.R[laneOfA[heroA] ?: 1][laneOfB[heroB] ?: 1] * model.counterEdge(heroA, heroB).value
            }
        }
        laneDuels.add(
            LaneDuel(
                lane = null,
                laneName = "Gold + Roam",
                type = "2v2",
                a = aDuo,
                b = bDuo,
                aNames = aDuo.map { bundle.byId[it]?.name ?: "#$it" },
                bNames = bDuo.map { bundle.byId[it]?.name ?: "#$it" },
                strengthDiff = aDuo.sumOf { sA[it] ?: 0.0 } - bDuo.sumOf { sB[it] ?: 0.0 },
                edge = duoEdge,
            ),
        )

        val topEdges = counterPairs.map {
            EdgeLine(
                a = it.a, b = it.b,
                aName = bundle.byId[it.a]?.name ?: "#${it.a}",
                bName = bundle.byId[it.b]?.name ?: "#${it.b}",
                edge = it.edge.value,
                contribution = it.contribution,
                source = it.edge.source,
            )
        }.sortedByDescending { Math.abs(it.contribution) }.take(5)

        val knownCounter = counterPairs.count { it.edge.known }
        val knownSynergy = (synA.pairs + synB.pairs).count { it.edge.known }
        val coverage = (knownCounter + knownSynergy) / 45.0
        val meanSigma = (counterPairs.sumOf { it.edge.sigma } + synA.pairs.sumOf { it.edge.sigma } + synB.pairs.sumOf { it.edge.sigma }) / 45.0
        val confidence = when {
            coverage >= EngineConfig.HIGH_COVERAGE && meanSigma <= EngineConfig.HIGH_MEAN_SIGMA -> "high"
            coverage >= EngineConfig.MEDIUM_COVERAGE -> "medium"
            else -> "low"
        }
        if (bandStraddles) warnings.add("90% band crosses 50%")
        return WinResult(
            pA = pA, pB = pB, rawPA = rawPA,
            band10 = mc.p10, band90 = mc.p90, median = mc.median,
            verdict = verdict,
            components = WinComponents(dStr, dCtr, dSyn, dComp, dTotal),
            laneDuels = laneDuels,
            topEdges = topEdges,
            confidence = confidence,
            coverage = coverage,
            meanSigma = meanSigma,
            lanesA = idsA.map { LaneAssignment(it, bundle.byId[it]?.name ?: "#$it", laneOfA[it] ?: 1, sA[it] ?: 0.0) },
            lanesB = idsB.map { LaneAssignment(it, bundle.byId[it]?.name ?: "#$it", laneOfB[it] ?: 1, sB[it] ?: 0.0) },
            warnings = warnings,
            compA = compA, compB = compB,
            synergyTotalA = synA.total, synergyTotalB = synB.total,
        )
    }

    private data class CounterPair(
        val a: Int, val b: Int, val la: Int, val lb: Int,
        val relevance: Double, val edge: Edge, val contribution: Double,
    )

    private data class SynergyPair(
        val a: Int, val b: Int, val lanes: Pair<Int?, Int?>,
        val relevance: Double, val edge: Edge, val value: Double, val known: Boolean,
        val discount: Double,
    )

    private data class TeamSynergy(val total: Double, val pairs: List<SynergyPair>)

    private fun teamSynergy(model: LensModel, ids: List<Int>, laneOf: Map<Int, Int>): TeamSynergy {
        var total = 0.0
        val pairs = ArrayList<SynergyPair>()
        for (i in ids.indices) {
            for (j in i + 1 until ids.size) {
                val p = ids[i]
                val q = ids[j]
                val lp = laneOf[p]
                val lq = laneOf[q]
                val edge = model.synergyEdge(p, q)
                
                val discount = model.synergyDiscount(p, q, edge.value, lp, lq)
                val g = edge.value * discount
                val relevance = if (lp != null && lq != null) EngineConfig.RS[lp][lq] else 0.0
                total += relevance * g
                pairs.add(SynergyPair(p, q, Pair(lp, lq), relevance, edge, g, edge.known, discount))
            }
        }
        return TeamSynergy(total, pairs)
    }

    private data class MonteCarlo(
        val median: Double,
        val p10: Double,
        val p90: Double,
        val rawMedian: Double,
    )

    
    private fun heroBaseSd(model: LensModel, heroId: Int): Double {
        val f = model.frameOf(heroId)
        val reliability = f.r.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: 0.0
        val spread = EngineConfig.SD_BASE_WEIGHT * model.referenceSd * (1.0 - reliability)
        val variance = max(0.0, spread * spread + EngineConfig.TIER_AMBIGUITY * EngineConfig.TIER_AMBIGUITY)
        return sqrt(variance)
    }

    private fun monteCarlo(
        model: LensModel,
        counterPairs: List<CounterPair>,
        synergyA: List<SynergyPair>,
        synergyB: List<SynergyPair>,
        baseSdA: List<Pair<Int, Double>>,
        baseSdB: List<Pair<Int, Double>>,
        dStr: Double,
        dComp: Double,
        samples: Int,
    ): MonteCarlo {
        val ps = DoubleArray(samples)
        for (s in 0 until samples) {
            
            var dStrDraw = dStr
            for ((id, sd) in baseSdA) if (sd > 0.0 && sd.isFinite()) dStrDraw += sd * baseNoise(id, s)
            for ((id, sd) in baseSdB) if (sd > 0.0 && sd.isFinite()) dStrDraw -= sd * baseNoise(id, s)
            var delta = 0.0
            for (pair in counterPairs) {
                val g = orderedPairNoise(NOISE_COUNTER, pair.a, pair.b, s)
                delta += pair.relevance * drawEdge(pair.edge, g)
            }
            val dCtr = EngineConfig.WIN_COUNTER_CAP * tanh(delta / EngineConfig.WIN_COUNTER_CAP)
            fun drawSyn(pairs: List<SynergyPair>): Double {
                var total = 0.0
                for (pair in pairs) {
                    val g = symmetricPairNoise(NOISE_SYNERGY, pair.a, pair.b, s)
                    
                    total += pair.relevance * pair.discount * drawEdge(pair.edge, g)
                }
                return total
            }
            val yA = drawSyn(synergyA)
            val yB = drawSyn(synergyB)
            val dSyn = EngineConfig.WIN_SYNERGY_CAP * tanh((yA - yB) / EngineConfig.WIN_SYNERGY_CAP)
            val d = dStrDraw + dCtr + dSyn + dComp
            ps[s] = logistic(EngineConfig.WIN_ETA * EngineConfig.WIN_LOGIT_SCALE * d)
        }
        ps.sort()
        val rawMedian = quantile(ps, 0.5)
        return MonteCarlo(
            median = rawMedian.coerceIn(0.05, 0.95),
            p10 = quantile(ps, 0.1).coerceIn(0.05, 0.95),
            p90 = quantile(ps, 0.9).coerceIn(0.05, 0.95),
            rawMedian = rawMedian,
        )
    }

    private fun drawEdge(edge: Edge, g: Double): Double {
        val sd = if (edge.sigma.isFinite() && edge.sigma > 0) edge.sigma else 0.0
        var value = if (sd > 0) edge.statValue + g * sd else edge.statValue
        if (!edge.known && edge.bounds != null) value = value.coerceIn(edge.bounds.first, edge.bounds.second)
        return value + edge.editorialOffset
    }

    private fun mix64(value: Long): Long {
        var z = value
        z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
        z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
        return z xor (z ushr 31)
    }

    
    private fun hashGaussian(key: Long): Double {
        val h1 = mix64(key)
        val u1 = ((h1 ushr 11) + 0.5) * (1.0 / 9007199254740992.0)
        val h2 = mix64(h1 + -0x61c8864680b583ebL)
        val u2 = ((h2 ushr 11) + 0.5) * (1.0 / 9007199254740992.0)
        return sqrt(-2.0 * ln(u1)) * cos(2.0 * PI * u2)
    }

    private fun noiseKey(kind: Int, a: Int, b: Int, sample: Int): Long =
        (EngineConfig.MC_SEED.toLong() * -0x61c8864680b583ebL) xor
            (kind.toLong() * -0x3c5d77b9c92a4a5dL) xor
            (a.toLong() * -0x6b2fb644ecceee15L) xor
            (b.toLong() * -0x40a7b892e31b1a47L) xor
            (sample.toLong() * -0x2e5c1a7f3d9b8c6dL)

    private fun baseNoise(heroId: Int, sample: Int): Double = hashGaussian(noiseKey(NOISE_BASE, heroId, 0, sample))

    private fun orderedPairNoise(kind: Int, a: Int, b: Int, sample: Int): Double =
        if (a <= b) hashGaussian(noiseKey(kind, a, b, sample))
        else -hashGaussian(noiseKey(kind, b, a, sample))

    private fun symmetricPairNoise(kind: Int, a: Int, b: Int, sample: Int): Double =
        hashGaussian(noiseKey(kind, min(a, b), max(a, b), sample))

    private class Mulberry32(seed: Int) {
        private var a: Int = seed
        fun next(): Double {
            a += 0x6D2B79F5
            var t = a
            t = (t xor (t ushr 15)) * (1 or t)
            t = (t + ((t xor (t ushr 7)) * (61 or t))) xor t
            val unsigned = ((t xor (t ushr 14)).toLong() and 0xFFFFFFFFL)
            return unsigned.toDouble() / 4294967296.0
        }
    }

    private fun gaussian(rng: Mulberry32): Double {
        var u = 0.0
        var v = 0.0
        while (u == 0.0) u = rng.next()
        while (v == 0.0) v = rng.next()
        return sqrt(-2.0 * ln(u)) * cos(2.0 * PI * v)
    }

    private fun quantile(sorted: DoubleArray, p: Double): Double {
        if (sorted.isEmpty()) return 0.0
        val pos = (sorted.size - 1) * p.coerceIn(0.0, 1.0)
        val lo = pos.toInt()
        val hi = kotlin.math.ceil(pos).toInt()
        if (lo == hi) return sorted[lo]
        return sorted[lo] + (sorted[hi] - sorted[lo]) * (pos - lo)
    }

    private fun logistic(z: Double): Double = 1.0 / (1.0 + exp(-z))

    private fun fmt1(x: Double): String = String.format(Locale.US, "%.1f", x)
}
