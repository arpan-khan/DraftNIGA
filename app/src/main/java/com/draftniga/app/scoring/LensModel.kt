package com.draftniga.app.scoring

import com.draftniga.app.data.BundleData
import com.draftniga.app.data.Hero
import com.draftniga.app.data.TierPlacement
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.math.tanh

object EngineConfig {
    val LANE_IDS = listOf(1, 2, 3, 4, 5)
    val LANE_NAMES = mapOf(1 to "EXP", 2 to "MID", 3 to "ROAM", 4 to "JUNGLE", 5 to "GOLD")
    val LANE_FULL = mapOf(1 to "EXP Lane", 2 to "Mid Lane", 3 to "Roam", 4 to "Jungle", 5 to "Gold Lane")
    val ROLE_NAMES = mapOf(1 to "Tank", 2 to "Fighter", 3 to "Assassin", 4 to "Mage", 5 to "Marksman", 6 to "Support")
    val TIER_POINTS = doubleArrayOf(3.0, 2.1, 1.2, 0.4, -0.4, -1.0)
    
    var TIER_SCALE = 1.0
    
    var STATS_CAP = 1.0
    
    var OFF_ROLE_TRUST = 0.4
    
    var TIER_STALE_DAYS = 14
    
    var SNAPSHOT_WEIGHTS = mapOf(7 to 1.0, 15 to 0.7, 30 to 0.5)
    var AUTO_WEIGHTS = mapOf(4 to 0.05, 5 to 0.08, 6 to 0.12, 7 to 0.25, 8 to 0.22, 9 to 0.18, 101 to 0.10)
    val BRACKET_LABELS = mapOf(
        4 to "Grandmaster", 5 to "Epic", 6 to "Legend", 7 to "Mythic",
        8 to "Mythical Honor", 9 to "Mythical Glory+", 101 to "All ranks",
    )
    val BRACKET_POSITION = mapOf(4 to 1.0, 5 to 2.0, 6 to 3.0, 7 to 4.0, 8 to 5.0, 9 to 6.0, 101 to 4.25)
    val UI_BRACKETS = listOf(101, 5, 6, 7, 8, 9)

    var LANE_DECAY = 0.35
    var OFF_META_TIER_PENALTY = -2.5
    var PAIR_KAPPA = 0.5
    
    
    var PAIR_SHRINK_K = 0.007
    
    var PAIR_W_FLOOR = 0.15
    
    var COUNTER_CLAMP = 3.0
    var SYNERGY_CLAMP = 3.5
    
    var EDITORIAL_COUNTER = 0.6
    var EDITORIAL_ASSIST = 0.4
    var EDITORIAL_DISAGREEMENT = 0.7
    
    var CROSS_RANK_MIN_WEIGHT = 0.2
    var CROSS_RANK_EXTRA_SIGMA = 1.5
    var COUNTER_CAP = 8.0
    var SYNERGY_CAP = 6.0
    var COMP_CLAMP_SUGGESTION = -2.5
    var COMP_CLAMP_TEAM = -4.0
    var ROLE_CLASH_DISCOUNT = 0.4
    
    var RISK_WEIGHT = 0.5
    var RISK_CAP = 8.0
    
    var BAN_SLOTS = 10.0
    
    var BAN_ENEMY_PICKS = 5
    var BAN_REPLACEMENTS = 5
    var BAN_WR_WEIGHT = 0.6
    var KERNEL_SIGMA_DOWN = 0.8
    var KERNEL_SIGMA_UP = 1.4
    var KERNEL_FLOOR = 0.02
    var UPWARD_TILT = 1.05
    var AGGREGATE_WEIGHT = 0.1
    var REFERENCE_SD = 3.0
    
    
    var SD_BASE_WEIGHT = 0.6
    var TIER_AMBIGUITY = 0.45
    
    const val TOP3_DRAWS = 400
    const val TOP3_SEED = 987654321
    var CONFLICT_SHARE = 0.25
    var HIGH_COVERAGE = 0.6
    var MEDIUM_COVERAGE = 0.3
    var HIGH_MEAN_SIGMA = 2.0
    var WIN_ETA = 0.7
    var WIN_LOGIT_SCALE = 0.04
    var WIN_COUNTER_CAP = 15.0
    var WIN_SYNERGY_CAP = 10.0
    const val MC_SAMPLES = 2000
    const val MC_SEED = 123456789

    val R = arrayOf(
        doubleArrayOf(0.0, 0.0, 0.0, 0.0, 0.0, 0.0),
        doubleArrayOf(0.0, 1.0, 0.5, 0.6, 0.6, 0.4),
        doubleArrayOf(0.0, 0.5, 1.0, 0.6, 0.7, 0.5),
        doubleArrayOf(0.0, 0.6, 0.6, 0.8, 0.7, 0.8),
        doubleArrayOf(0.0, 0.6, 0.7, 0.7, 1.0, 0.6),
        doubleArrayOf(0.0, 0.4, 0.5, 0.8, 0.6, 1.0),
    )
    val RS = arrayOf(
        doubleArrayOf(0.0, 0.0, 0.0, 0.0, 0.0, 0.0),
        doubleArrayOf(0.0, 0.0, 0.5, 0.7, 0.7, 0.4),
        doubleArrayOf(0.0, 0.5, 0.0, 0.8, 0.9, 0.5),
        doubleArrayOf(0.0, 0.7, 0.8, 0.0, 0.9, 1.0),
        doubleArrayOf(0.0, 0.7, 0.9, 0.9, 0.0, 0.7),
        doubleArrayOf(0.0, 0.4, 0.5, 1.0, 0.7, 0.0),
    )

    fun laneName(lane: Int): String = LANE_NAMES[lane] ?: "LANE $lane"
    fun laneFull(lane: Int): String = LANE_FULL[lane] ?: "Lane $lane"
    fun bracketLabel(bracket: Int): String = BRACKET_LABELS[bracket] ?: "Bracket $bracket"
}

class LensModel(val bundle: BundleData, val lens: Int?) {
    val ids: List<Int> = bundle.heroes.map { it.id }
    val published: Set<Int> = ids.toSet()
    val frame: Map<Int, Frame>
    val counter: Map<Long, Edge>
    val synergy: Map<Long, Edge>
    val bracketWeights: Map<Int, Double>
    val referenceSd: Double
    val lensLabel: String
    val tierFreshnessWarning: String?

    private val statsPeriods = EngineConfig.SNAPSHOT_WEIGHTS.keys.toList()
    private val placements = bundle.tierlist.byHero
    private val priorCache = HashMap<Long, DoubleArray>()
    private val sdCache = HashMap<Int, Double>()
    
    private val lanePools: Map<Int, List<Hero>> by lazy {
        EngineConfig.LANE_IDS.associateWith { lane -> bundle.heroes.filter { lane in it.laneIds } }
    }
    private val roleShareCache = HashMap<Long, Double>()
    
    private val agreement: Map<Long, Double> by lazy { computeAgreement() }

    init {
        bracketWeights = computeWeights()
        referenceSd = computeReferenceSd()
        frame = buildFrame()
        val (counterEdges, synergyEdges) = buildEdges()
        counter = counterEdges
        synergy = synergyEdges
        lensLabel = if (lens == null) "AUTO" else EngineConfig.bracketLabel(lens).uppercase()
        tierFreshnessWarning = computeTierFreshnessWarning()
    }

    private fun orderedKey(a: Int, b: Int): Long = a.toLong() * 1000L + b.toLong()
    private fun symKey(a: Int, b: Int): Long = if (a <= b) orderedKey(a, b) else orderedKey(b, a)

    fun frameOf(id: Int): Frame = frame[id] ?: Frame(
        heroId = id, name = bundle.byId[id]?.name ?: "#$id", hasStats = false,
        wr = 50.0, wr7 = null, wr30 = null, pickRate = 0.0, banRate = 0.0,
        u = 0.0, r = 0.0, wrAdj = 50.0, trend = 0.0, banPercentile = 0.5,
    )

    




    fun counterEdge(a: Int, b: Int): Edge {
        if (a == b) return emptyCounterEdge(a, b)
        val lo = min(a, b)
        val hi = max(a, b)
        val base = counter[orderedKey(lo, hi)] ?: return emptyCounterEdge(a, b)
        if (a == lo) return base
        return base.copy(
            a = a,
            b = b,
            value = -base.value,
            statValue = -base.statValue,
            editorialOffset = -base.editorialOffset,
            bounds = base.bounds?.let { (low, high) -> -high to -low },
        )
    }

    private fun emptyCounterEdge(a: Int, b: Int) = Edge(
        a, b, 0.0, 1.5, false, 0.0, 0.0, "unknown", null, null, null, null,
    )

    fun synergyEdge(a: Int, b: Int): Edge = synergy[symKey(a, b)] ?: Edge(
        a, b, 0.0, 2.0, false, 0.0, 0.0, "unknown", null, null, null, null,
    )

    

    private fun computeWeights(): Map<Int, Double> {
        val available = bundle.stats.brackets.filter { b ->
            statsPeriods.any { bundle.stats.data[it]?.brackets?.containsKey(b) == true }
        }
        if (available.isEmpty()) return mapOf(101 to 1.0)
        val base = if (lens == null) {
            available.associateWith { b -> EngineConfig.AUTO_WEIGHTS[b] ?: 0.0 }.filterValues { it > 0 }
        } else if (lens == 101) {
            mapOf(101 to 1.0)
        } else {
            val centre = EngineConfig.BRACKET_POSITION[lens] ?: 4.0
            available.associateWith { b ->
                if (b == 101) EngineConfig.AGGREGATE_WEIGHT
                else {
                    val pos = EngineConfig.BRACKET_POSITION[b] ?: centre
                    val sigma = if (pos > centre) EngineConfig.KERNEL_SIGMA_UP else EngineConfig.KERNEL_SIGMA_DOWN
                    val z = (pos - centre) / sigma
                    var w = max(EngineConfig.KERNEL_FLOOR, exp(-(z * z)))
                    if (pos > centre) w *= EngineConfig.UPWARD_TILT
                    w
                }
            }.filterValues { it > 0 }
        }
        if (base.isEmpty()) return mapOf(101 to 1.0)
        
        
        val weighted = base.mapNotNull { (b, w) ->
            val coverage = bracketCoverage(b)
            if (coverage > 0) b to w * coverage else null
        }.toMap()
        if (weighted.isEmpty()) {
            val fallback = (if (101 in available && bracketCoverage(101) > 0) 101 else null)
                ?: available.filter { bracketCoverage(it) > 0 }.maxOrNull()
            return if (fallback != null) mapOf(fallback to 1.0) else mapOf(101 to 1.0)
        }
        val total = weighted.values.sum()
        return weighted.mapValues { it.value / total }
    }

    
    private fun bracketCoverage(b: Int): Double {
        if (ids.isEmpty()) return 0.0
        var num = 0.0
        var count = 0
        for (p in statsPeriods) {
            val cell = bundle.stats.data[p]?.brackets?.get(b) ?: continue
            num += cell.heroes.size.toDouble() / ids.size
            count += 1
        }
        return if (count > 0) (num / count).coerceIn(0.0, 1.0) else 0.0
    }

    private fun computeReferenceSd(): Double {
        var num = 0.0
        var den = 0.0
        for ((b, chi) in bracketWeights) {
            num += chi * bracketSdFor(b)
            den += chi
        }
        return (if (den > 0) num / den else EngineConfig.REFERENCE_SD).coerceIn(2.0, 5.0)
    }

    
    private fun pooledDeviation(id: Int, onlyPeriod: Int? = null, usePsi: Boolean = false): Double? {
        var num = 0.0
        var den = 0.0
        for ((b, chi) in bracketWeights) {
            val sd = bracketSdFor(b)
            var pNum = 0.0
            var pDen = 0.0
            for (p in statsPeriods) {
                if (onlyPeriod != null && p != onlyPeriod) continue
                val rec = bundle.stats.data[p]?.brackets?.get(b)?.heroes?.get(id) ?: continue
                val w = if (usePsi) EngineConfig.SNAPSHOT_WEIGHTS[p] ?: 0.5 else 1.0
                val z = ((rec.winRate * 100.0) - 50.0) / sd
                pNum += w * z
                pDen += w
            }
            if (pDen > 0) {
                num += chi * (pNum / pDen)
                den += chi
            }
        }
        return if (den > 0) referenceSd * (num / den) else null
    }

    private fun bracketSdFor(b: Int): Double {
        return sdCache.getOrPut(b) {
            var values: List<Double> = emptyList()
            for (p in statsPeriods) {
                val heroes = bundle.stats.data[p]?.brackets?.get(b)?.heroes ?: continue
                if (heroes.isNotEmpty()) {
                    values = heroes.values.map { it.winRate * 100.0 }
                    break
                }
            }
            if (values.size < 2) EngineConfig.REFERENCE_SD else {
                val m = values.average()
                sqrt(values.sumOf { (it - m) * (it - m) } / values.size)
            }.takeIf { it > 0.01 } ?: EngineConfig.REFERENCE_SD
        }
    }

    private fun pooledLevel(id: Int, field: (com.draftniga.app.data.HeroStats) -> Double): Double {
        var num = 0.0
        var den = 0.0
        for ((b, chi) in bracketWeights) {
            var pNum = 0.0
            var pDen = 0
            for (p in statsPeriods) {
                val rec = bundle.stats.data[p]?.brackets?.get(b)?.heroes?.get(id) ?: continue
                pNum += field(rec)
                pDen += 1
            }
            if (pDen > 0) {
                num += chi * (pNum / pDen)
                den += chi
            }
        }
        return if (den > 0) num / den else 0.0
    }

    private fun buildFrame(): Map<Int, Frame> {
        val pickRates = HashMap<Int, Double>()
        val banRates = HashMap<Int, Double>()
        val devs = HashMap<Int, Double>()
        val withStats = HashSet<Int>()
        for (id in ids) {
            pickRates[id] = pooledLevel(id) { it.pickRate }
            banRates[id] = pooledLevel(id) { it.banRate }
            devs[id] = pooledDeviation(id) ?: 0.0
            if (hasRecord(id)) withStats += id
        }
        val medianPick = median(withStats.map { pickRates[it] ?: 0.0 }).takeIf { it > 0 } ?: 1e-9
        val banValues = withStats.map { banRates[it] ?: 0.0 }
        val out = HashMap<Int, Frame>(ids.size)
        for (id in ids) {
            val pick = pickRates[id] ?: 0.0
            val ban = banRates[id] ?: 0.0
            val dev = devs[id] ?: 0.0
            val dev7 = pooledDeviation(id, 7, usePsi = true)
            val dev30 = pooledDeviation(id, 30, usePsi = true)
            val u = pick / medianPick
            val r = u / (u + EngineConfig.PAIR_KAPPA)
            val wr = 50.0 + dev
            val wrAdj = 50.0 + dev * r
            val wr7 = dev7?.let { 50.0 + it }
            val wr30 = dev30?.let { 50.0 + it }
            val trend = if (wr7 != null && wr30 != null) (0.5 * (wr7 - wr30) * r).coerceIn(-1.0, 1.0) else 0.0
            out[id] = Frame(
                heroId = id,
                name = bundle.byId[id]?.name ?: "#$id",
                hasStats = id in withStats,
                wr = wr,
                wr7 = wr7,
                wr30 = wr30,
                pickRate = pick,
                banRate = ban,
                u = u,
                r = r,
                wrAdj = wrAdj,
                trend = trend,
                banPercentile = percentileOf(banValues, ban),
            )
        }
        return out
    }

    private fun hasRecord(id: Int): Boolean = bracketWeights.keys.any { b ->
        statsPeriods.any { p ->
            bundle.stats.data[p]?.brackets?.get(b)?.heroes?.containsKey(id) == true
        }
    }

    

    private data class Accum(var sum: Double = 0.0, var count: Int = 0, var pos: Boolean = false, var neg: Boolean = false) {
        fun add(v: Double) {
            sum += v; count += 1
            if (v > 0) pos = true else if (v < 0) neg = true
        }
    }

    private data class Cell(
        val bracket: Int,
        val period: Int,
        val counter: Map<Long, Double>,
        val synergy: Map<Long, Double>,
        val conflict: Set<Long>,
        val counterRaw: List<com.draftniga.app.data.CounterObs>,
    )

    private data class BracketAcc(var sum: Double = 0.0, var count: Int = 0)
    private data class Entry(
        val brackets: HashMap<Int, BracketAcc> = HashMap(),
        val periods: HashSet<Int> = HashSet(),
        var observations: Int = 0,
    )

    private data class Consensus(
        val value: Double,
        val count: Int,
        val periodCount: Int,
        val bracketCount: Int,
        val zeta: Double,
        val conflict: Boolean,
        val brackets: Set<Int>,
        val periods: Set<Int>,
    )

    private fun buildCells(): List<Cell> {
        val cells = ArrayList<Cell>()
        for (b in bracketWeights.keys) {
            for (p in statsPeriods) {
                val cell = bundle.stats.data[p]?.brackets?.get(b) ?: continue
                val cm = HashMap<Long, Accum>()
                for (o in cell.counters) {
                    if (o.a == o.b || !published.contains(o.a) || !published.contains(o.b) || o.value == 0.0) continue
                    val lo = min(o.a, o.b)
                    val hi = max(o.a, o.b)
                    val canonical = if (o.a == lo) o.value else -o.value
                    cm.getOrPut(orderedKey(lo, hi)) { Accum() }.add(canonical)
                }
                val sm = HashMap<Long, Accum>()
                for (o in cell.synergy) {
                    if (o.a == o.b || !published.contains(o.a) || !published.contains(o.b) || o.value == 0.0) continue
                    sm.getOrPut(symKey(o.a, o.b)) { Accum() }.add(o.value)
                }
                val conflict = HashSet<Long>()
                for ((k, a) in cm) if (a.pos && a.neg) conflict.add(k)
                for ((k, a) in sm) if (a.pos && a.neg) conflict.add(k)
                cells += Cell(
                    bracket = b,
                    period = p,
                    counter = cm.mapValues { it.value.sum / it.value.count },
                    synergy = sm.mapValues { it.value.sum / it.value.count },
                    conflict = conflict,
                    counterRaw = cell.counters,
                )
            }
        }
        return cells
    }

    fun bracketAgreement(a: Int, b: Int): Double {
        if (a == b) return 1.0
        return agreement[orderedKey(min(a, b), max(a, b))] ?: 0.0
    }

    private fun pearson(xs: List<Double>, ys: List<Double>): Double {
        val n = xs.size
        if (n < 3) return 0.0
        var mx = 0.0
        var my = 0.0
        for (i in 0 until n) {
            mx += xs[i]
            my += ys[i]
        }
        mx /= n
        my /= n
        var sxy = 0.0
        var sxx = 0.0
        var syy = 0.0
        for (i in 0 until n) {
            val dx = xs[i] - mx
            val dy = ys[i] - my
            sxy += dx * dy
            sxx += dx * dx
            syy += dy * dy
        }
        if (!(sxx > 0.0) || !(syy > 0.0)) return 0.0
        val den = sqrt(sxx * syy)
        if (!(den > 0.0)) return 0.0
        return (sxy / den).coerceIn(-1.0, 1.0)
    }

    
    private fun computeAgreement(): Map<Long, Double> {
        val period = statsPeriods.firstOrNull { p ->
            bundle.stats.data[p]?.brackets?.isNotEmpty() == true
        } ?: return emptyMap()
        val cellsByBracket = bundle.stats.data[period]?.brackets ?: return emptyMap()
        val byBracket = HashMap<Int, Map<Long, Double>>()
        for ((b, cell) in cellsByBracket) {
            val sums = HashMap<Long, Double>()
            val counts = HashMap<Long, Int>()
            for (o in cell.counters) {
                if (o.a == o.b || !published.contains(o.a) || !published.contains(o.b) || o.value == 0.0) continue
                val lo = min(o.a, o.b)
                val hi = max(o.a, o.b)
                val canonical = if (o.a == lo) o.value else -o.value
                val k = orderedKey(lo, hi)
                sums[k] = (sums[k] ?: 0.0) + canonical
                counts[k] = (counts[k] ?: 0) + 1
            }
            byBracket[b] = sums.mapValues { (k, s) -> s / (counts[k] ?: 1) }
        }
        val keys = byBracket.keys.sorted()
        val out = HashMap<Long, Double>()
        for (i in keys.indices) {
            for (j in i + 1 until keys.size) {
                val b1 = keys[i]
                val b2 = keys[j]
                val m1 = byBracket.getValue(b1)
                val m2 = byBracket.getValue(b2)
                val xs = ArrayList<Double>()
                val ys = ArrayList<Double>()
                for ((k, v1) in m1) {
                    val v2 = m2[k] ?: continue
                    xs.add(v1)
                    ys.add(v2)
                }
                out[orderedKey(b1, b2)] = pearson(xs, ys)
            }
        }
        return out
    }

    private fun consensus(
        cells: List<Cell>,
        counter: Boolean,
        include: (Int) -> Boolean,
        weightOf: (Int) -> Double,
    ): Map<Long, Consensus> {
        val byPair = HashMap<Long, Entry>()
        for (cell in cells) {
            if (!include(cell.bracket)) continue
            val wt = weightOf(cell.bracket)
            if (!(wt > 0.0) || !wt.isFinite()) continue
            val pairs = if (counter) cell.counter else cell.synergy
            for ((key, value) in pairs) {
                val entry = byPair.getOrPut(key) { Entry() }
                val acc = entry.brackets.getOrPut(cell.bracket) { BracketAcc() }
                acc.sum += value
                acc.count += 1
                entry.observations += 1
                entry.periods.add(cell.period)
            }
        }
        val out = HashMap<Long, Consensus>()
        for ((key, entry) in byPair) {
            var weighted = 0.0
            var chiSum = 0.0
            var posChi = 0.0
            var negChi = 0.0
            var posBrackets = 0
            var negBrackets = 0
            val observed = HashSet<Int>()
            for ((b, acc) in entry.brackets) {
                if (acc.count == 0) continue
                val chi = weightOf(b)
                if (!(chi > 0.0) || !chi.isFinite()) continue
                
                val bracketValue = acc.sum / acc.count
                weighted += chi * bracketValue
                chiSum += chi
                if (bracketValue > 0) {
                    posChi += chi
                    posBrackets += 1
                } else if (bracketValue < 0) {
                    negChi += chi
                    negBrackets += 1
                }
                observed.add(b)
            }
            if (observed.isEmpty() || chiSum <= 0) continue
            val value = weighted / chiSum
            val totalSign = posChi + negChi
            val minority = if (totalSign > 0) min(posChi, negChi) / totalSign else 0.0
            val conflict = minority > EngineConfig.CONFLICT_SHARE
            val allSameSign = observed.size >= 2 &&
                (posBrackets == observed.size || negBrackets == observed.size)
            val zeta = when {
                conflict -> 0.5
                allSameSign -> 1.1
                else -> 1.0
            }
            out[key] = Consensus(value, entry.observations, entry.periods.size, observed.size, zeta, conflict, observed, entry.periods)
        }
        return out
    }

    
    private fun primaryBrackets(): Set<Int> {
        if (lens == null) return emptySet()
        if (lens == 101) return setOf(101)
        val centre = EngineConfig.BRACKET_POSITION[lens] ?: return emptySet()
        val out = HashSet<Int>()
        for (b in bracketWeights.keys) {
            if (b == 101) continue
            val pos = EngineConfig.BRACKET_POSITION[b] ?: continue
            if (abs(pos - centre) <= 1.0 + 1e-9) out.add(b)
        }
        return out
    }

    private data class Bounds(val top5: Double?, val last5: Double?, val fullTop: Boolean, val fullLast: Boolean)

    





    private fun buildBounds(cells: List<Cell>): Map<Int, Bounds> {
        val topByHero = HashMap<Int, MutableList<Double>>()
        val lastByHero = HashMap<Int, MutableList<Double>>()
        val posCount = HashMap<Int, Int>()
        val negCount = HashMap<Int, Int>()
        for (cell in cells) {
            val pos = HashMap<Int, MutableList<Double>>()
            val neg = HashMap<Int, MutableList<Double>>()
            for (o in cell.counterRaw) {
                if (o.a == o.b || o.value == 0.0) continue
                if (!published.contains(o.a) || !published.contains(o.b)) continue
                val winner: Int
                val loser: Int
                val mag: Double
                if (o.value > 0) {
                    winner = o.a
                    loser = o.b
                    mag = o.value
                } else {
                    winner = o.b
                    loser = o.a
                    mag = -o.value
                }
                if (!mag.isFinite() || mag <= 0.0) continue
                pos.getOrPut(winner) { ArrayList() }.add(mag)
                neg.getOrPut(loser) { ArrayList() }.add(-mag)
                posCount[winner] = (posCount[winner] ?: 0) + 1
                negCount[loser] = (negCount[loser] ?: 0) + 1
            }
            for ((id, values) in pos) {
                values.sortDescending()
                val threshold = if (values.size >= 5) values[4] else values.last()
                topByHero.getOrPut(id) { ArrayList() }.add(threshold)
            }
            for ((id, values) in neg) {
                values.sort()
                val threshold = if (values.size >= 5) values[4] else values.last()
                lastByHero.getOrPut(id) { ArrayList() }.add(threshold)
            }
        }
        val out = HashMap<Int, Bounds>()
        for (id in ids) {
            val topCells = topByHero[id]
            val lastCells = lastByHero[id]
            out[id] = Bounds(
                top5 = if (topCells != null && topCells.isNotEmpty()) median(topCells) else null,
                last5 = if (lastCells != null && lastCells.isNotEmpty()) median(lastCells) else null,
                fullTop = (posCount[id] ?: 0) >= 5,
                fullLast = (negCount[id] ?: 0) >= 5,
            )
        }
        return out
    }

    private fun knownSigma(w: Double): Double {
        if (!(w > 0)) return 50.0
        return min(50.0, 1.5 * sqrt((1.0 - w) / w))
    }

    private fun pairReliability(a: Int, b: Int): Double {
        val fa = frame[a] ?: return 0.0
        val fb = frame[b] ?: return 0.0
        val s2 = max(0.0, fa.pickRate) * max(0.0, fb.pickRate)
        val k2 = EngineConfig.PAIR_SHRINK_K * EngineConfig.PAIR_SHRINK_K
        return s2 / (s2 + k2)
    }

    private fun shrinkEdge(raw: Double, w: Double, zeta: Double, cap: Double): Double {
        val v = w * raw * zeta
        return cap * tanh(v / cap)
    }

    private fun buildEdges(): Pair<Map<Long, Edge>, Map<Long, Edge>> {
        val cells = buildCells()
        val primary = if (lens == null) null else primaryBrackets()
        val counterCons = HashMap<Long, Consensus>()
        val synergyCons = HashMap<Long, Consensus>()
        val counterCross = HashSet<Long>()
        val synergyCross = HashSet<Long>()
        if (primary == null) {
            
            counterCons.putAll(consensus(cells, true, { true }, { bracketWeights[it] ?: 0.0 }))
            synergyCons.putAll(consensus(cells, false, { true }, { bracketWeights[it] ?: 0.0 }))
        } else {
            val chiW: (Int) -> Double = { bracketWeights[it] ?: 0.0 }
            val inPrimary: (Int) -> Boolean = { it in primary }
            val outside: (Int) -> Boolean = { it !in primary }
            val primaryCounter = consensus(cells, true, inPrimary, chiW)
            val primarySynergy = consensus(cells, false, inPrimary, chiW)
            counterCons.putAll(primaryCounter)
            synergyCons.putAll(primarySynergy)
            val l = lens!!
            
            val crossW: (Int) -> Double = { b ->
                val c = bracketAgreement(l, b)
                val w = if (c > 0.0) c * c else 0.0
                if (w >= EngineConfig.CROSS_RANK_MIN_WEIGHT) w else 0.0
            }
            for ((k, v) in consensus(cells, true, outside, crossW)) {
                if (k !in primaryCounter) {
                    counterCons[k] = v
                    counterCross.add(k)
                }
            }
            for ((k, v) in consensus(cells, false, outside, crossW)) {
                if (k !in primarySynergy) {
                    synergyCons[k] = v
                    synergyCross.add(k)
                }
            }
        }
        val bounds = buildBounds(cells)

        val counterStat = HashMap<Long, Pair<Double, Consensus>>()
        for ((key, c) in counterCons) {
            val a = (key / 1000L).toInt()
            val b = (key % 1000L).toInt()
            if (frame[a] == null || frame[b] == null) continue
            val w = pairReliability(a, b)
            if (w < EngineConfig.PAIR_W_FLOOR) continue
            val value = shrinkEdge(c.value, w, c.zeta, EngineConfig.COUNTER_CLAMP)
            counterStat[key] = Pair(value, c)
        }
        val synergyStat = HashMap<Long, Pair<Double, Consensus>>()
        for ((key, c) in synergyCons) {
            val a = (key / 1000L).toInt()
            val b = (key % 1000L).toInt()
            if (frame[a] == null || frame[b] == null) continue
            val w = pairReliability(a, b)
            if (w < EngineConfig.PAIR_W_FLOOR) continue
            val value = shrinkEdge(c.value, w, c.zeta, EngineConfig.SYNERGY_CLAMP)
            synergyStat[key] = Pair(value, c)
        }

        val strong = HashMap<Int, HashSet<Int>>()
        val weak = HashMap<Int, HashSet<Int>>()
        val assist = HashMap<Int, HashSet<Int>>()
        for (hero in bundle.heroes) {
            strong[hero.id] = hero.counters.filter { published.contains(it) }.toHashSet()
            weak[hero.id] = hero.counteredBy.filter { published.contains(it) }.toHashSet()
            assist[hero.id] = hero.compatible.filter { published.contains(it) }.toHashSet()
        }
        fun editorialCounter(a: Int, b: Int): Int {
            val pos = strong[a]?.contains(b) == true || weak[b]?.contains(a) == true
            val neg = weak[a]?.contains(b) == true || strong[b]?.contains(a) == true
            if (pos && neg) return 0
            return if (pos) 1 else if (neg) -1 else 0
        }
        fun editorialSynergy(a: Int, b: Int): Int =
            if (assist[a]?.contains(b) == true || assist[b]?.contains(a) == true) 1 else 0

        fun unknownCounter(a: Int, b: Int): Pair<Double, Pair<Double, Pair<Double, Double>?>> {
            val A = bounds[a]
            val B = bounds[b]
            if (A == null || B == null || !A.fullTop || !A.fullLast || !B.fullTop || !B.fullLast) {
                return Pair(0.0, Pair(1.5, null))
            }
            val at = A.top5
            val al = A.last5
            val bt = B.top5
            val bl = B.last5
            if (at == null || al == null || bt == null || bl == null) return Pair(0.0, Pair(1.5, null))
            val lo = max(al, -bt)
            val hi = min(at, -bl)
            if (!lo.isFinite() || !hi.isFinite() || hi < lo) return Pair(0.0, Pair(1.5, null))
            return Pair(
                (0.0).coerceIn(lo, hi),
                Pair(max(0.0, (hi - lo) / 4.0), Pair(lo, hi)),
            )
        }

        
        
        val counter = HashMap<Long, Edge>(ids.size * ids.size / 2)
        for (a in ids) {
            for (b in ids) {
                if (a >= b) continue
                val key = orderedKey(a, b)
                val stat = counterStat[key]
                val ed = editorialCounter(a, b)
                val unknown = if (stat == null) unknownCounter(a, b) else null
                var statValue = stat?.first ?: unknown?.first ?: 0.0
                val boundsForEdge = unknown?.second?.second
                val statCons = stat?.second
                val known = statCons != null
                if (known && ed != 0 && statValue != 0.0 && Math.signum(statValue) != Math.signum(ed.toDouble())) {
                    statValue *= EngineConfig.EDITORIAL_DISAGREEMENT
                }
                
                
                val rawOffset = EngineConfig.EDITORIAL_COUNTER * ed
                val offset = when {
                    known || ed == 0 -> 0.0
                    boundsForEdge != null -> rawOffset.coerceIn(boundsForEdge.first, boundsForEdge.second)
                    else -> rawOffset
                }
                val w = if (known) pairReliability(a, b) else null
                val baseSigma = (w?.let { knownSigma(it) }
                    ?: unknown?.second?.first ?: 1.5).let { if (!it.isFinite() || it < 0) 1.5 else it }
                val cross = known && key in counterCross
                val extra = EngineConfig.CROSS_RANK_EXTRA_SIGMA
                val sigma = if (cross) min(50.0, sqrt(baseSigma * baseSigma + extra * extra)) else baseSigma
                counter[key] = Edge(
                    a = a, b = b,
                    value = statValue + offset,
                    sigma = sigma,
                    known = known,
                    statValue = statValue,
                    editorialOffset = offset,
                    source = if (known) (if (cross) "cross-rank" else "statistical") else if (ed != 0) "editorial" else "unknown",
                    raw = statCons?.value,
                    w = w,
                    zeta = statCons?.zeta,
                    bounds = boundsForEdge,
                )
            }
        }

        val synergy = HashMap<Long, Edge>(ids.size * ids.size / 2)
        for (a in ids) {
            for (b in ids) {
                if (a >= b) continue
                val key = symKey(a, b)
                val stat = synergyStat[key]
                val ed = editorialSynergy(a, b)
                val known = stat != null
                var statValue = stat?.first ?: 0.0
                if (known && ed != 0 && statValue != 0.0 && Math.signum(statValue) != Math.signum(ed.toDouble())) {
                    statValue *= EngineConfig.EDITORIAL_DISAGREEMENT
                }
                val offset = if (known) 0.0 else EngineConfig.EDITORIAL_ASSIST * ed
                val w = stat?.let { pairReliability(a, b) }
                val baseSigma = w?.let { knownSigma(it) } ?: 2.0
                val cross = stat != null && key in synergyCross
                val extra = EngineConfig.CROSS_RANK_EXTRA_SIGMA
                val sigma = if (cross) min(50.0, sqrt(baseSigma * baseSigma + extra * extra)) else baseSigma
                synergy[key] = Edge(
                    a = a, b = b,
                    value = statValue + offset,
                    sigma = sigma,
                    known = known,
                    statValue = statValue,
                    editorialOffset = offset,
                    source = if (known) (if (cross) "cross-rank" else "statistical") else if (ed != 0) "editorial" else "unknown",
                    raw = stat?.second?.value,
                    w = w,
                    zeta = stat?.second?.zeta,
                    bounds = null,
                )
            }
        }
        return Pair(counter, synergy)
    }

    

    fun placementsOf(heroId: Int): Map<Int, TierPlacement> = placements[heroId] ?: emptyMap()

    private fun rawTierPoints(heroId: Int, laneId: Int): Double {
        val placed = placementsOf(heroId)
        val p = placed[laneId]
        if (p != null) return EngineConfig.TIER_POINTS.getOrElse(p.tierRank) { 0.0 }
        
        if (placed.isEmpty()) return EngineConfig.OFF_META_TIER_PENALTY
        val hero = bundle.byId[heroId]
        if (hero?.laneIds?.contains(laneId) == true) return EngineConfig.OFF_META_TIER_PENALTY
        return 0.0
    }

    
    fun tierPoints(heroId: Int, laneId: Int): Double = EngineConfig.TIER_SCALE * rawTierPoints(heroId, laneId)

    



    fun hasBetterTierElsewhere(heroId: Int, laneId: Int): Boolean {
        val placed = placementsOf(heroId)
        if (placed.isEmpty()) return false
        val here = placed[laneId]?.tierRank
        return placed.any { (lane, p) -> lane != laneId && (here == null || p.tierRank < here) }
    }

    private fun parseTierDate(raw: String): LocalDate? {
        val s = raw.trim()
        if (s.isEmpty()) return null
        return try {
            LocalDate.parse(s)
        } catch (_: Exception) {
            try {
                Instant.parse(s).atZone(ZoneOffset.UTC).toLocalDate()
            } catch (_: Exception) {
                try {
                    OffsetDateTime.parse(s).atZoneSameInstant(ZoneOffset.UTC).toLocalDate()
                } catch (_: Exception) {
                    null
                }
            }
        }
    }

    private fun computeTierFreshnessWarning(): String? {
        val tierDate = parseTierDate(bundle.tierlist.meta.date) ?: return null
        val statsDate = parseTierDate(bundle.stats.generatedAt) ?: return null
        val days = ChronoUnit.DAYS.between(tierDate, statsDate)
        return if (days > EngineConfig.TIER_STALE_DAYS) "tier list is $days days older than stats" else null
    }

    




    fun roleShare(laneId: Int, roles: Set<Int>): Double {
        if (laneId !in EngineConfig.LANE_IDS || roles.isEmpty()) return 0.0
        var mask = 0
        for (r in roles) if (r in 1..6) mask = mask or (1 shl r)
        if (mask == 0) return 0.0
        val key = laneId.toLong() * 1000L + mask.toLong()
        return roleShareCache.getOrPut(key) {
            val pool = lanePools[laneId] ?: return@getOrPut 0.0
            if (pool.isEmpty()) 0.0 else {
                val count = pool.count { h ->
                    h.roleIds.any { it in roles } &&
                        (placementsOf(h.id)[laneId]?.tierRank?.let { it <= 3 } == true)
                }
                (count.toDouble() / pool.size).coerceIn(0.0, 1.0)
            }
        }
    }

    fun viableLanes(heroId: Int): List<Int> =
        placementsOf(heroId).filterValues { it.tierRank <= 3 }.keys.sorted()

    fun nViableLanes(heroId: Int): Int = viableLanes(heroId).size

    fun shareViableLane(a: Int, b: Int): Boolean {
        val va = viableLanes(a)
        if (va.isEmpty()) return false
        val vb = viableLanes(b).toSet()
        return va.any { it in vb }
    }

    




    fun synergyDiscount(a: Int, b: Int, edgeValue: Double, laneA: Int?, laneB: Int?): Double =
        if (edgeValue.isFinite() && edgeValue < 0.0 && laneA != laneB && shareViableLane(a, b)) {
            EngineConfig.ROLE_CLASH_DISCOUNT
        } else {
            1.0
        }

    

    private val banLaneOrder = HashMap<Int, List<Int>>()
    private val banReplacementCache = HashMap<Long, Double>()

    
    fun bestLane(heroId: Int): Int? =
        placementsOf(heroId).entries
            .filter { it.key in EngineConfig.LANE_IDS }
            .minWithOrNull(compareBy<Map.Entry<Int, TierPlacement>>({ it.value.tierRank }, { it.key }))?.key

    
    private fun banLaneStrength(heroId: Int, laneId: Int): Double =
        EngineConfig.BAN_WR_WEIGHT * (frameOf(heroId).wrAdj - 50.0) + tierPoints(heroId, laneId)

    private fun banLaneOrdering(laneId: Int): List<Int> = banLaneOrder.getOrPut(laneId) {
        ids.filter { placementsOf(it).containsKey(laneId) }
            .sortedWith(compareByDescending<Int> { banLaneStrength(it, laneId) }.thenBy { it })
    }

    
    private fun banReplacement(heroId: Int, laneId: Int): Double {
        val key = heroId.toLong() * 100L + laneId
        return banReplacementCache.getOrPut(key) {
            val order = banLaneOrdering(laneId)
            val idx = order.indexOf(heroId)
            if (idx < 0 || order.size <= 1) return@getOrPut 0.0
            val count = min(EngineConfig.BAN_REPLACEMENTS, order.size - 1)
            if (count <= 0) return@getOrPut 0.0
            var sum = 0.0
            for (step in 1..count) sum += banLaneStrength(order[(idx + step) % order.size], laneId)
            sum / count
        }
    }

    
    fun banAdvantage(heroId: Int): Double {
        val lane = bestLane(heroId)
        val frame = frameOf(heroId)
        val adv = if (lane == null) {
            
            EngineConfig.BAN_WR_WEIGHT * (frame.wrAdj - 50.0) + tierPoints(heroId, 1)
        } else {
            banLaneStrength(heroId, lane) - banReplacement(heroId, lane)
        }
        return if (adv.isFinite()) adv else 0.0
    }

    fun prior(heroId: Int, tagLane: Int? = null): DoubleArray {
        val key = heroId.toLong() * 10L + (tagLane ?: 0).toLong()
        priorCache[key]?.let { return it }
        val out = DoubleArray(6)
        if (tagLane != null && tagLane in EngineConfig.LANE_IDS) {
            out[tagLane] = 1.0
            priorCache[key] = out
            return out
        }
        val hero = bundle.byId[heroId]
        val laneSet = (placementsOf(heroId).keys + (hero?.laneIds ?: emptyList())).toSet()
        if (laneSet.isEmpty()) {
            for (l in EngineConfig.LANE_IDS) out[l] = 0.2
            priorCache[key] = out
            return out
        }
        var sum = 0.0
        for (lane in laneSet) {
            val p = placementsOf(heroId)[lane]
            val v = if (p != null) exp(-EngineConfig.LANE_DECAY * p.tierRank) else exp(-EngineConfig.LANE_DECAY * 6.0)
            out[lane] = v
            sum += v
        }
        if (sum > 0) for (l in EngineConfig.LANE_IDS) out[l] /= sum
        priorCache[key] = out
        return out
    }

    fun omega(targetLane: Int, enemyHeroId: Int, enemyTagLane: Int? = null): Double {
        val p = prior(enemyHeroId, enemyTagLane)
        var sum = 0.0
        for (l in EngineConfig.LANE_IDS) sum += p[l] * EngineConfig.R[targetLane][l]
        return sum
    }

    fun logPrior(heroId: Int, laneId: Int): Double = ln(max(prior(heroId)[laneId], 1e-12))
    fun teamLaneScore(heroId: Int, laneId: Int): Double =
        0.5 * tierPoints(heroId, laneId) + ln(max(prior(heroId)[laneId], 1e-12))

    

    fun roleCounts(teamIds: List<Int>): Map<Int, Double> {
        val counts = HashMap<Int, Double>()
        for (r in 1..6) counts[r] = 0.0
        for (id in teamIds) {
            val hero = bundle.byId[id] ?: continue
            hero.roleIds.forEachIndexed { index, roleId ->
                if (roleId in 1..6) counts[roleId] = (counts[roleId] ?: 0.0) + if (index == 0) 1.0 else 0.5
            }
        }
        return counts
    }

    fun compositionPenalty(
        teamIds: List<Int>,
        enemyIds: List<Int>,
        phi: Double = 1.0,
        clampLo: Double = EngineConfig.COMP_CLAMP_SUGGESTION,
        openLanes: Set<Int> = emptySet(),
    ): CompPenalty {
        val c = roleCounts(teamIds)
        val e = roleCounts(enemyIds)
        val rules = ArrayList<CompRule>()
        fun add(code: String, penalty: Double, label: String) = rules.add(CompRule(code, penalty, label))
        
        fun missingFactor(roles: Set<Int>): Double {
            var miss = 1.0
            for (lane in openLanes) {
                if (lane !in EngineConfig.LANE_IDS) continue
                val share = roleShare(lane, roles).takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: 0.0
                miss *= 1.0 - share
            }
            return miss.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: 1.0
        }
        fun addMissing(code: String, basePenalty: Double, label: String, roles: Set<Int>) {
            val p = basePenalty * missingFactor(roles)
            add(code, if (p.isFinite()) p else basePenalty, label)
        }
        if ((c[1] ?: 0.0) + (c[2] ?: 0.0) < 1) addMissing("no_frontline", -1.0, "no frontline", setOf(1, 2))
        if ((c[1] ?: 0.0) + (c[6] ?: 0.0) < 1) addMissing("no_engage", -0.6, "no engage", setOf(1, 6))
        if ((c[4] ?: 0.0) == 0.0) addMissing("no_mage", -0.8, "no mage", setOf(4))
        if ((c[4] ?: 0.0) >= 3) add("too_many_mages", -0.6, "3+ mages")
        if ((c[5] ?: 0.0) >= 2) add("too_many_marksmen", -1.5, "2+ marksmen")
        if ((c[5] ?: 0.0) == 0.0) addMissing("no_marksman", -0.4, "no marksman", setOf(5))
        if ((c[4] ?: 0.0) + (c[5] ?: 0.0) + (c[3] ?: 0.0) >= 4) add("too_many_damage", -1.0, "damage overload")
        if ((e[3] ?: 0.0) >= 2 && (c[1] ?: 0.0) + (c[6] ?: 0.0) < 1) add("enemy_assassins", -0.6, "enemy assassins")
        if ((e[1] ?: 0.0) + (e[2] ?: 0.0) >= 3 && (c[5] ?: 0.0) + (c[4] ?: 0.0) < 1) add("enemy_frontline", -0.6, "enemy frontline")
        val raw = rules.sumOf { it.penalty }
        val clamped = min(0.0, max(clampLo, raw))
        return CompPenalty(phi * phi * clamped, raw, clamped, phi, c, e, rules)
    }
}

fun median(values: List<Double>): Double {
    if (values.isEmpty()) return 0.0
    val s = values.sorted()
    val m = s.size / 2
    return if (s.size % 2 == 1) s[m] else (s[m - 1] + s[m]) / 2.0
}

fun percentileOf(values: List<Double>, x: Double): Double {
    if (values.isEmpty()) return 0.5
    var below = 0
    var equal = 0
    for (v in values) {
        if (v < x) below += 1 else if (v == x) equal += 1
    }
    if (values.size == 1) return 0.5
    val avgRank = below + (equal - 1) / 2.0
    return (avgRank / (values.size - 1)).coerceIn(0.0, 1.0)
}

fun clamp(x: Double, lo: Double, hi: Double): Double = min(hi, max(lo, x))
