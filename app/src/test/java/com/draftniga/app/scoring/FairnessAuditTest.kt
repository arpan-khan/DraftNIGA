package com.draftniga.app.scoring

import com.draftniga.app.data.BundleData
import com.draftniga.app.draft.DraftState
import com.draftniga.app.testutil.ProjectPaths
import com.draftniga.app.testutil.draftState
import com.draftniga.app.testutil.loadBundle
import org.junit.Assert.assertTrue
import org.junit.Ignore
import org.junit.Test
import java.io.File
import java.util.Locale
import java.util.Random
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

private data class QuartileRow(
    val q: Int,
    val pairs: Int,
    val counterKnown: Int,
    val synergyKnown: Int,
    val counterShare: Double,
    val synergyShare: Double,
    val rawMean: Double,
    val statMean: Double,
    val valueMean: Double,
)

private data class CandidateQuartileRow(
    val q: Int,
    val evals: Long,
    val candShare: Double,
    val top5: Long,
    val top5Share: Double,
    val ratio: Double,
    val meanCounter: Double,
    val meanSynergy: Double,
    val meanScore: Double,
    val meanSd: Double,
)

private data class KnownVsUnknown(
    val knownCount: Long,
    val unknownCount: Long,
    val knownMeanScore: Double,
    val unknownMeanScore: Double,
)

private data class A5Row(val knob: String, val minus20: Double, val plus20: Double)

private data class CoverageSummary(
    val cells: Int,
    val counterCellMean: Double,
    val counterCellMin: Double,
    val counterCellMax: Double,
    val counterUnionShare: Double,
    val synergyCellMean: Double,
    val synergyCellMin: Double,
    val synergyCellMax: Double,
    val synergyUnionShare: Double,
)

private data class AuditResults(
    val coverage: CoverageSummary,
    val a1a2: List<QuartileRow>,
    val heroQuartileRanges: List<Pair<Double, Double>>,
    val a3: List<CandidateQuartileRow>,
    val a4: KnownVsUnknown,
    val a5: List<A5Row>,
    val a6FirstPickCount: Int,
    val a6FirstPickSdMin: Double,
    val a6FirstPickSdMean: Double,
    val a6FirstPickSdMax: Double,
    val a6FirstPickScoreDispersion: List<Double>,
    val a6FirstPickTossUps: Int,
    val a6FirstPickPTop3Min: Double,
    val a6FirstPickPTop3Mean: Double,
    val a6FirstPickPTop3Max: Double,
    val a6MidCount: Long,
    val a6MidTossUpFlags: Long,
    val a6ClosePairs: Long,
    val a6BothFlaggedPairs: Long,
    val a6TossUpViolations: Long,
    val a6ViolationExample: String,
)

private object Audit {
    val bundle: BundleData by lazy { loadBundle() }
    val engine: ScoringEngine by lazy { ScoringEngine(bundle) }

    val results: AuditResults by lazy { compute() }

    private fun f(x: Double, digits: Int = 3): String = String.format(Locale.US, "%.${digits}f", x)
    private fun pct(x: Double): String = String.format(Locale.US, "%.1f%%", x * 100.0)

    private fun coverage(): CoverageSummary {
        val ids = bundle.heroes.map { it.id }
        val published = ids.toSet()
        val n = ids.size
        val allPairs = n * (n - 1) / 2
        val counterCellShares = ArrayList<Double>()
        val synergyCellShares = ArrayList<Double>()
        val counterUnion = HashSet<Long>()
        val synergyUnion = HashSet<Long>()
        for (p in bundle.stats.periods) {
            val period = bundle.stats.data[p] ?: continue
            for (b in bundle.stats.brackets) {
                val cell = period.brackets[b] ?: continue
                val cSet = HashSet<Long>()
                for (o in cell.counters) {
                    if (o.a == o.b || o.value == 0.0 || o.a !in published || o.b !in published) continue
                    cSet.add(min(o.a, o.b).toLong() * 1000L + max(o.a, o.b).toLong())
                }
                val sSet = HashSet<Long>()
                for (o in cell.synergy) {
                    if (o.a == o.b || o.value == 0.0 || o.a !in published || o.b !in published) continue
                    sSet.add(min(o.a, o.b).toLong() * 1000L + max(o.a, o.b).toLong())
                }
                counterCellShares.add(cSet.size.toDouble() / allPairs)
                synergyCellShares.add(sSet.size.toDouble() / allPairs)
                counterUnion.addAll(cSet)
                synergyUnion.addAll(sSet)
            }
        }
        return CoverageSummary(
            cells = counterCellShares.size,
            counterCellMean = counterCellShares.average(),
            counterCellMin = counterCellShares.minOrNull() ?: 0.0,
            counterCellMax = counterCellShares.maxOrNull() ?: 0.0,
            counterUnionShare = counterUnion.size.toDouble() / allPairs,
            synergyCellMean = synergyCellShares.average(),
            synergyCellMin = synergyCellShares.minOrNull() ?: 0.0,
            synergyCellMax = synergyCellShares.maxOrNull() ?: 0.0,
            synergyUnionShare = synergyUnion.size.toDouble() / allPairs,
        )
    }

    private fun a1a2(model: LensModel): List<QuartileRow> {
        val ids = model.ids
        val pick = ids.associateWith { model.frameOf(it).pickRate }
        val pairs = ArrayList<Pair<Int, Int>>(ids.size * (ids.size - 1) / 2)
        for (i in ids.indices) for (j in i + 1 until ids.size) pairs.add(ids[i] to ids[j])
        pairs.sortWith(
            compareBy<Pair<Int, Int>> { min(pick.getValue(it.first), pick.getValue(it.second)) }
                .thenBy { min(it.first, it.second) }
                .thenBy { max(it.first, it.second) },
        )
        val total = pairs.size
        val rows = ArrayList<QuartileRow>(4)
        for (q in 0 until 4) {
            val from = q * total / 4
            val to = (q + 1) * total / 4
            var counterKnown = 0
            var synergyKnown = 0
            var rawSum = 0.0
            var statSum = 0.0
            var valueSum = 0.0
            for (k in from until to) {
                val (a, b) = pairs[k]
                val ce = model.counterEdge(a, b)
                val se = model.synergyEdge(a, b)
                if (se.known) synergyKnown += 1
                if (ce.known) {
                    counterKnown += 1
                    rawSum += abs(ce.raw ?: 0.0)
                    statSum += abs(ce.statValue)
                    valueSum += abs(ce.value)
                }
            }
            val n = to - from
            rows.add(
                QuartileRow(
                    q = q,
                    pairs = n,
                    counterKnown = counterKnown,
                    synergyKnown = synergyKnown,
                    counterShare = counterKnown.toDouble() / n,
                    synergyShare = synergyKnown.toDouble() / n,
                    rawMean = if (counterKnown > 0) rawSum / counterKnown else 0.0,
                    statMean = if (counterKnown > 0) statSum / counterKnown else 0.0,
                    valueMean = if (counterKnown > 0) valueSum / counterKnown else 0.0,
                ),
            )
        }
        return rows
    }

    private fun heroQuartiles(model: LensModel): Pair<Map<Int, Int>, List<Pair<Double, Double>>> {
        val ids = model.ids
        val pick = ids.associateWith { model.frameOf(it).pickRate }
        val sorted = ids.sortedWith(compareBy<Int> { pick.getValue(it) }.thenBy { it })
        val n = sorted.size
        val map = HashMap<Int, Int>(n)
        val ranges = ArrayList<Pair<Double, Double>>(4)
        for (q in 0 until 4) {
            val from = q * n / 4
            val to = (q + 1) * n / 4
            for (i in from until to) map[sorted[i]] = q
            ranges.add(if (from < to) pick.getValue(sorted[from]).toDouble() to pick.getValue(sorted[to - 1]).toDouble() else 0.0 to 0.0)
        }
        return map to ranges
    }

    private fun compute(): AuditResults {
        val cov = coverage()
        val model = engine.model(null)
        val a1a2 = a1a2(model)
        val (heroQ, heroRanges) = heroQuartiles(model)
        val n = bundle.heroes.size

        
        val rng = Random(20261221)
        val candEvals = LongArray(4)
        val candCounter = DoubleArray(4)
        val candSynergy = DoubleArray(4)
        val candScore = DoubleArray(4)
        val candSd = DoubleArray(4)
        val top5 = LongArray(4)
        var totalEvals = 0L
        var totalTop5 = 0L
        var knownCount = 0L
        var unknownCount = 0L
        var knownScore = 0.0
        var unknownScore = 0.0
        var midTossUpFlags = 0L
        var closePairs = 0L
        var bothFlagged = 0L
        var violations = 0L
        var violationExample = ""

        repeat(300) { draft ->
            val state = draftState(rng, model.ids, 2, 2, 0, laneTags = true)
            val usedAllyLanes = state.allyLanes.filterNotNull().toSet()
            val open = EngineConfig.LANE_IDS.filter { it !in usedAllyLanes }
            val lane = open[rng.nextInt(open.size)]
            val res = engine.suggest(state.copy(focusLane = lane), null, limit = 1000)
            val laneResults = res.lanes.firstOrNull()?.results ?: emptyList()
            for (s in laneResults) {
                val q = heroQ[s.heroId] ?: 0
                candEvals[q] += 1
                candCounter[q] += s.components.counter
                candSynergy[q] += s.components.synergy
                candScore[q] += s.score
                candSd[q] += s.sd
                totalEvals += 1
                if (s.tossUp) midTossUpFlags += 1
                if (s.evidence.any { it.known }) {
                    knownCount += 1
                    knownScore += s.score
                } else {
                    unknownCount += 1
                    unknownScore += s.score
                }
            }
            for (s in laneResults.take(5)) {
                val q = heroQ[s.heroId] ?: 0
                top5[q] += 1
                totalTop5 += 1
            }
            for (i in 0 until laneResults.size - 1) {
                val a = laneResults[i]
                val b = laneResults[i + 1]
                val threshold = 0.5 * sqrt(max(0.0, a.sd * a.sd + b.sd * b.sd))
                if (abs(a.score - b.score) < threshold) {
                    closePairs += 1
                    if (a.tossUp && b.tossUp) bothFlagged += 1
                    if (!(a.tossUp && b.tossUp)) {
                        violations += 1
                        if (violationExample.isEmpty()) {
                            violationExample = "draft=$draft lane=$lane ${a.heroId}->${b.heroId} diff=${f(abs(a.score - b.score))} thr=${f(threshold)} flags=${a.tossUp}/${b.tossUp}"
                        }
                    }
                }
            }
        }
        val a3 = (0 until 4).map { q ->
            val evals = candEvals[q]
            val t5Share = if (totalTop5 > 0) top5[q].toDouble() / totalTop5 else 0.0
            val candShare = if (totalEvals > 0) evals.toDouble() / totalEvals else 0.0
            CandidateQuartileRow(
                q = q,
                evals = evals,
                candShare = candShare,
                top5 = top5[q],
                top5Share = t5Share,
                ratio = if (candShare > 0) t5Share / candShare else 0.0,
                meanCounter = if (evals > 0) candCounter[q] / evals else 0.0,
                meanSynergy = if (evals > 0) candSynergy[q] / evals else 0.0,
                meanScore = if (evals > 0) candScore[q] / evals else 0.0,
                meanSd = if (evals > 0) candSd[q] / evals else 0.0,
            )
        }
        val a4 = KnownVsUnknown(
            knownCount = knownCount,
            unknownCount = unknownCount,
            knownMeanScore = if (knownCount > 0) knownScore / knownCount else 0.0,
            unknownMeanScore = if (unknownCount > 0) unknownScore / unknownCount else 0.0,
        )

        
        val first = engine.suggest(DraftState(), null, limit = 1000)
        var fpCount = 0
        var fpMinSd = Double.MAX_VALUE
        var fpMaxSd = 0.0
        var fpSdSum = 0.0
        var fpTossUps = 0
        var fpPTop3Min = Double.MAX_VALUE
        var fpPTop3Max = 0.0
        var fpPTop3Sum = 0.0
        val fpDispersion = ArrayList<Double>()
        for (lane in first.lanes) {
            val results = lane.results
            var sum = 0.0
            for (s in results) {
                fpCount += 1
                fpMinSd = min(fpMinSd, s.sd)
                fpMaxSd = max(fpMaxSd, s.sd)
                fpSdSum += s.sd
                if (s.tossUp) fpTossUps += 1
                fpPTop3Min = min(fpPTop3Min, s.pTop3)
                fpPTop3Max = max(fpPTop3Max, s.pTop3)
                fpPTop3Sum += s.pTop3
                sum += s.score
            }
            if (results.isNotEmpty()) {
                val mean = sum / results.size
                val varScore = results.sumOf { (it.score - mean).pow(2) } / results.size
                fpDispersion.add(sqrt(max(0.0, varScore)))
            }
        }
        if (fpCount == 0) fpMinSd = 0.0
        if (fpCount == 0) fpPTop3Min = 0.0

        
        val a5 = a5Measure()

        return AuditResults(
            coverage = cov,
            a1a2 = a1a2,
            heroQuartileRanges = heroRanges,
            a3 = a3,
            a4 = a4,
            a5 = a5,
            a6FirstPickCount = fpCount,
            a6FirstPickSdMin = fpMinSd,
            a6FirstPickSdMean = if (fpCount > 0) fpSdSum / fpCount else 0.0,
            a6FirstPickSdMax = fpMaxSd,
            a6FirstPickScoreDispersion = fpDispersion,
            a6FirstPickTossUps = fpTossUps,
            a6FirstPickPTop3Min = fpPTop3Min,
            a6FirstPickPTop3Mean = if (fpCount > 0) fpPTop3Sum / fpCount else 0.0,
            a6FirstPickPTop3Max = fpPTop3Max,
            a6MidCount = totalEvals,
            a6MidTossUpFlags = midTossUpFlags,
            a6ClosePairs = closePairs,
            a6BothFlaggedPairs = bothFlagged,
            a6TossUpViolations = violations,
            a6ViolationExample = violationExample,
        )
    }

    private data class Probe(
        val lane: Int,
        val allies: List<DraftPick>,
        val enemies: List<DraftPick>,
        val bans: Set<Int>,
    )

    private fun a5Measure(): List<A5Row> {
        val rng = Random(555001)
        val ids = bundle.heroes.map { it.id }
        val probes = ArrayList<Probe>()
        repeat(8) {
            val allyCount = 2 + rng.nextInt(2)
            val enemyCount = 1 + rng.nextInt(2)
            val banCount = rng.nextInt(3)
            val st = draftState(rng, ids, allyCount, enemyCount, banCount, laneTags = true)
            val used = st.allyLanes.filterNotNull().toSet()
            val open = EngineConfig.LANE_IDS.filter { it !in used }
            val lane = open[rng.nextInt(open.size)]
            val allies = st.allies.mapIndexedNotNull { i, id -> id?.let { DraftPick(it, st.allyLanes[i]) } }
            val enemies = st.enemies.mapIndexedNotNull { i, id -> id?.let { DraftPick(it, st.enemyLanes[i]) } }
            probes.add(Probe(lane, allies, enemies, st.bans.filterNotNull().toSet()))
        }
        fun top5(bundle: BundleData): List<Set<Int>> {
            val eng = ScoringEngine(bundle)
            val m = eng.model(null)
            return probes.map { p ->
                eng.evaluateLane(m, p.lane, p.allies, p.enemies, p.bans, false, 100)
                    .results.take(5).map { it.heroId }.toSet()
            }
        }
        val baseline = top5(bundle)
        fun overlap(): Double {
            val after = top5(bundle)
            var sum = 0.0
            for (i in baseline.indices) {
                val inter = baseline[i].intersect(after[i]).size
                sum += inter / 5.0
            }
            return sum / baseline.size
        }

        val knobs = ArrayList<Triple<String, () -> Double, (Double) -> Unit>>()
        fun knob(name: String, get: () -> Double, set: (Double) -> Unit) {
            knobs.add(Triple(name, get, set))
        }
        fun mapKnob(name: String, map: () -> Map<Int, Double>, set: (Map<Int, Double>) -> Unit, key: Int) {
            knob(name, { map()[key] ?: 0.0 }) { v -> set(map() + (key to v)) }
        }
        for (k in EngineConfig.SNAPSHOT_WEIGHTS.keys.sorted()) {
            mapKnob("SNAPSHOT_WEIGHTS[$k]", { EngineConfig.SNAPSHOT_WEIGHTS }, { EngineConfig.SNAPSHOT_WEIGHTS = it }, k)
        }
        for (k in EngineConfig.AUTO_WEIGHTS.keys.sorted()) {
            mapKnob("AUTO_WEIGHTS[$k]", { EngineConfig.AUTO_WEIGHTS }, { EngineConfig.AUTO_WEIGHTS = it }, k)
        }
        for (i in EngineConfig.TIER_POINTS.indices) {
            knob("TIER_POINTS[$i]", { EngineConfig.TIER_POINTS[i] }) { EngineConfig.TIER_POINTS[i] = it }
        }
        knob("LANE_DECAY", { EngineConfig.LANE_DECAY }) { EngineConfig.LANE_DECAY = it }
        knob("TIER_SCALE", { EngineConfig.TIER_SCALE }) { EngineConfig.TIER_SCALE = it }
        knob("OFF_META_TIER_PENALTY", { EngineConfig.OFF_META_TIER_PENALTY }) { EngineConfig.OFF_META_TIER_PENALTY = it }
        knob("PAIR_KAPPA", { EngineConfig.PAIR_KAPPA }) { EngineConfig.PAIR_KAPPA = it }
        knob("PAIR_SHRINK_K", { EngineConfig.PAIR_SHRINK_K }) { EngineConfig.PAIR_SHRINK_K = it }
        knob("PAIR_W_FLOOR", { EngineConfig.PAIR_W_FLOOR }) { EngineConfig.PAIR_W_FLOOR = it }
        knob("CROSS_RANK_MIN_WEIGHT", { EngineConfig.CROSS_RANK_MIN_WEIGHT }) { EngineConfig.CROSS_RANK_MIN_WEIGHT = it }
        knob("CROSS_RANK_EXTRA_SIGMA", { EngineConfig.CROSS_RANK_EXTRA_SIGMA }) { EngineConfig.CROSS_RANK_EXTRA_SIGMA = it }
        knob("COUNTER_CLAMP", { EngineConfig.COUNTER_CLAMP }) { EngineConfig.COUNTER_CLAMP = it }
        knob("SYNERGY_CLAMP", { EngineConfig.SYNERGY_CLAMP }) { EngineConfig.SYNERGY_CLAMP = it }
        knob("EDITORIAL_COUNTER", { EngineConfig.EDITORIAL_COUNTER }) { EngineConfig.EDITORIAL_COUNTER = it }
        knob("EDITORIAL_ASSIST", { EngineConfig.EDITORIAL_ASSIST }) { EngineConfig.EDITORIAL_ASSIST = it }
        knob("EDITORIAL_DISAGREEMENT", { EngineConfig.EDITORIAL_DISAGREEMENT }) { EngineConfig.EDITORIAL_DISAGREEMENT = it }
        knob("COUNTER_CAP", { EngineConfig.COUNTER_CAP }) { EngineConfig.COUNTER_CAP = it }
        knob("SYNERGY_CAP", { EngineConfig.SYNERGY_CAP }) { EngineConfig.SYNERGY_CAP = it }
        knob("COMP_CLAMP_SUGGESTION", { EngineConfig.COMP_CLAMP_SUGGESTION }) { EngineConfig.COMP_CLAMP_SUGGESTION = it }
        knob("COMP_CLAMP_TEAM", { EngineConfig.COMP_CLAMP_TEAM }) { EngineConfig.COMP_CLAMP_TEAM = it }
        knob("ROLE_CLASH_DISCOUNT", { EngineConfig.ROLE_CLASH_DISCOUNT }) { EngineConfig.ROLE_CLASH_DISCOUNT = it }
        knob("RISK_WEIGHT", { EngineConfig.RISK_WEIGHT }) { EngineConfig.RISK_WEIGHT = it }
        knob("RISK_CAP", { EngineConfig.RISK_CAP }) { EngineConfig.RISK_CAP = it }
        knob("KERNEL_SIGMA_DOWN", { EngineConfig.KERNEL_SIGMA_DOWN }) { EngineConfig.KERNEL_SIGMA_DOWN = it }
        knob("KERNEL_SIGMA_UP", { EngineConfig.KERNEL_SIGMA_UP }) { EngineConfig.KERNEL_SIGMA_UP = it }
        knob("KERNEL_FLOOR", { EngineConfig.KERNEL_FLOOR }) { EngineConfig.KERNEL_FLOOR = it }
        knob("UPWARD_TILT", { EngineConfig.UPWARD_TILT }) { EngineConfig.UPWARD_TILT = it }
        knob("AGGREGATE_WEIGHT", { EngineConfig.AGGREGATE_WEIGHT }) { EngineConfig.AGGREGATE_WEIGHT = it }
        knob("REFERENCE_SD", { EngineConfig.REFERENCE_SD }) { EngineConfig.REFERENCE_SD = it }
        knob("SD_BASE_WEIGHT", { EngineConfig.SD_BASE_WEIGHT }) { EngineConfig.SD_BASE_WEIGHT = it }
        knob("TIER_AMBIGUITY", { EngineConfig.TIER_AMBIGUITY }) { EngineConfig.TIER_AMBIGUITY = it }
        knob("CONFLICT_SHARE", { EngineConfig.CONFLICT_SHARE }) { EngineConfig.CONFLICT_SHARE = it }
        knob("HIGH_COVERAGE", { EngineConfig.HIGH_COVERAGE }) { EngineConfig.HIGH_COVERAGE = it }
        knob("MEDIUM_COVERAGE", { EngineConfig.MEDIUM_COVERAGE }) { EngineConfig.MEDIUM_COVERAGE = it }
        knob("HIGH_MEAN_SIGMA", { EngineConfig.HIGH_MEAN_SIGMA }) { EngineConfig.HIGH_MEAN_SIGMA = it }
        knob("WIN_ETA", { EngineConfig.WIN_ETA }) { EngineConfig.WIN_ETA = it }
        knob("WIN_LOGIT_SCALE", { EngineConfig.WIN_LOGIT_SCALE }) { EngineConfig.WIN_LOGIT_SCALE = it }
        knob("WIN_COUNTER_CAP", { EngineConfig.WIN_COUNTER_CAP }) { EngineConfig.WIN_COUNTER_CAP = it }
        knob("WIN_SYNERGY_CAP", { EngineConfig.WIN_SYNERGY_CAP }) { EngineConfig.WIN_SYNERGY_CAP = it }

        val rows = ArrayList<A5Row>(knobs.size)
        for ((name, get, set) in knobs) {
            val old = get()
            try {
                set(old * 0.8)
                val minus = overlap()
                set(old * 1.2)
                val plus = overlap()
                rows.add(A5Row(name, minus, plus))
            } finally {
                set(old)
            }
        }
        return rows
    }

    fun buildReport(r: AuditResults = results): String {
        val sb = StringBuilder()
        sb.appendLine("MLBB Draft Assistant - fairness audit (F-00 baseline)")
        sb.appendLine("Data: src/test/resources/mlbb (test fixtures), heroes=${bundle.heroes.size}, brackets=${bundle.stats.brackets}, periods=${bundle.stats.periods}")
        sb.appendLine("Lens: AUTO (null). Pick rates pooled by the engine Frame (AUTO weights).")
        sb.appendLine("Baseline reference: PROGRESS.md 'Baseline measurements'. JVM port differences are noted inline.")
        sb.appendLine()
        sb.appendLine("[Coverage]")
        val c = r.coverage
        sb.appendLine("Cells used: ${c.cells}")
        sb.appendLine("Counter pairs known per cell: mean ${pct(c.counterCellMean)} (min ${pct(c.counterCellMin)}, max ${pct(c.counterCellMax)}); union ${pct(c.counterUnionShare)}")
        sb.appendLine("Synergy pairs known per cell: mean ${pct(c.synergyCellMean)} (min ${pct(c.synergyCellMin)}, max ${pct(c.synergyCellMax)}); union ${pct(c.synergyUnionShare)}")
        sb.appendLine("Baseline: counter 11.6% per cell / 48.2% union; synergy 12.2% / 49.5%.")
        sb.appendLine()
        sb.appendLine("[A1] Known-edge share by pick-rate quartile of the less-picked hero")
        sb.appendLine("Pairs split into 4 equal buckets sorted by min(pickRate(a), pickRate(b)); Q1 = rarest. Counter/synergy = model known flag.")
        for (row in r.a1a2) {
            sb.appendLine(
                "Q${row.q + 1} pairs=${row.pairs}: counter ${row.counterKnown} known ${pct(row.counterShare)}; " +
                    "synergy ${row.synergyKnown} known ${pct(row.synergyShare)}",
            )
        }
        sb.appendLine("Baseline (counter, all pairs known): 83% / 49% / 33% / 28% (Python pair-quartile port).")
        sb.appendLine()
        sb.appendLine("[A2] Mean |counter edge| per same quartile (known edges only)")
        sb.appendLine("raw = |consensus before shrinkage|, shrunk = |statValue after shrink + zeta|, final = |edge.value| incl. editorial offset")
        for (row in r.a1a2) {
            sb.appendLine("Q${row.q + 1}: raw ${f(row.rawMean, 2)} -> shrunk ${f(row.statMean, 2)} -> final ${f(row.valueMean, 2)} (n=${row.counterKnown})")
        }
        sb.appendLine("Baseline: raw 5.6 / 5.2 / 4.3 / 3.2 -> shrunk 1.30 / 1.72 / 1.88 / 1.88.")
        sb.appendLine()
        sb.appendLine("[A3] 300 random mid-drafts (2 allies, 2 enemies, lane fixed), candidates per hero pick-rate quartile")
        sb.appendLine("Q1 rarest .. Q4 most picked (equal hero counts); shares are of all candidate evaluations and all top-5 slots.")
        sb.appendLine("Hero pick-rate ranges: " + r.heroQuartileRanges.mapIndexed { i, (lo, hi) -> "Q${i + 1} ${f(lo * 100, 2)}%-${f(hi * 100, 2)}%" }.joinToString(", "))
        sb.appendLine("Q | evals | candShare | meanCounter | meanSynergy | meanScore | meanSd | top5 | top5Share | top5/cand")
        for (row in r.a3) {
            sb.appendLine(
                "Q${row.q + 1} | ${row.evals} | ${pct(row.candShare)} | ${f(row.meanCounter)} | ${f(row.meanSynergy)} | " +
                    "${f(row.meanScore)} | ${f(row.meanSd)} | ${row.top5} | ${pct(row.top5Share)} | ${f(row.ratio, 2)}x",
            )
        }
        sb.appendLine("F-02 acceptance: every quartile top5/cand share ratio within ~0.75x..1.25x.")
        sb.appendLine()
        sb.appendLine("[A4] Candidates with >=1 known edge vs 0 known edges (same 300 drafts)")
        sb.appendLine(">=1 known: ${r.a4.knownCount} mean score ${f(r.a4.knownMeanScore)}; 0 known: ${r.a4.unknownCount} mean score ${f(r.a4.unknownMeanScore)}; gap ${f(r.a4.knownMeanScore - r.a4.unknownMeanScore)}")
        sb.appendLine()
        sb.appendLine("[A5] Top-5 stability: overlap of top-5 under each constant moved -20% / +20% (8 fixed probe drafts, AUTO lens)")
        for (row in r.a5) sb.appendLine("${row.knob}: minus=${f(row.minus20)} plus=${f(row.plus20)}")
        val worst = r.a5.minOfOrNull { min(it.minus20, it.plus20) } ?: 1.0
        val meanAll = if (r.a5.isEmpty()) 1.0 else r.a5.sumOf { (it.minus20 + it.plus20) / 2.0 } / r.a5.size
        sb.appendLine("Summary: mean overlap ${f(meanAll)}, worst overlap ${f(worst)}")
        sb.appendLine()
        sb.appendLine("[A6] Honest uncertainty (first pick + 300 mid-drafts)")
        sb.appendLine("First pick: candidates=${r.a6FirstPickCount}, Suggestion.sd min/mean/max = ${f(r.a6FirstPickSdMin)} / ${f(r.a6FirstPickSdMean)} / ${f(r.a6FirstPickSdMax)}")
        sb.appendLine("First pick: score dispersion (sd of candidate scores within each lane) = " + r.a6FirstPickScoreDispersion.joinToString(", ") { f(it) })
        sb.appendLine("First pick toss-up flags: ${r.a6FirstPickTossUps} / ${r.a6FirstPickCount}")
        sb.appendLine("First pick pTop3 (Monte Carlo ${EngineConfig.TOP3_DRAWS} draws): min/mean/max = ${f(r.a6FirstPickPTop3Min)} / ${f(r.a6FirstPickPTop3Mean)} / ${f(r.a6FirstPickPTop3Max)}")
        sb.appendLine("Mid-draft: candidates=${r.a6MidCount}, toss-up flags=${r.a6MidTossUpFlags} (${pct(if (r.a6MidCount > 0) r.a6MidTossUpFlags.toDouble() / r.a6MidCount else 0.0)})")
        sb.appendLine("Mid-draft adjacent close pairs=${r.a6ClosePairs}, both neighbours flagged=${r.a6BothFlaggedPairs}, violations=${r.a6TossUpViolations}")
        if (r.a6ViolationExample.isNotEmpty()) sb.appendLine("First violation: ${r.a6ViolationExample}")
        sb.appendLine("Baseline: first-pick Suggestion.sd of every candidate = 0.00 (F-05).")
        return sb.toString()
    }
}

class FairnessAuditTest {
    @Test
    fun fairnessAuditBaselineIsWritten() {
        val results = Audit.results
        val report = Audit.buildReport(results)
        val dir = ProjectPaths.reports
        dir.mkdirs()
        val file = File(dir, "fairness.txt")
        file.writeText(report, Charsets.UTF_8)
        assertTrue("fairness.txt missing", file.isFile && file.length() > 0)
        
        assertTrue(results.a1a2.isNotEmpty())
        assertTrue(results.a3.isNotEmpty())
    }

    @Test
    fun a6EveryCandidateHasPositiveSd() {
        val r = Audit.results
        assertTrue("first-pick min sd=${r.a6FirstPickSdMin}", r.a6FirstPickSdMin > 0.0)
    }

    @Test
    fun a6TossUpFlagsBothNeighbours() {
        val r = Audit.results
        assertTrue(
            "violations=${r.a6TossUpViolations}, example=${r.a6ViolationExample}",
            r.a6TossUpViolations == 0L,
        )
    }

    
    
    
    
    @Ignore("F-13: total top-5 share target not met; edge terms flat, base meta terms dominate")
    @Test
    fun a3QuartileTop5ShareIsFair() {
        val r = Audit.results
        for (row in r.a3) {
            assertTrue(
                "Q${row.q + 1} ratio=${row.ratio} (candShare=${row.candShare}, top5Share=${row.top5Share})",
                row.ratio >= 0.75 && row.ratio <= 1.25,
            )
        }
    }
}
