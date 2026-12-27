package com.draftniga.app.scoring

import com.draftniga.app.data.TierPlacement

data class DraftPick(val heroId: Int, val lane: Int? = null)

data class Frame(
    val heroId: Int,
    val name: String,
    val hasStats: Boolean,
    val wr: Double,
    val wr7: Double?,
    val wr30: Double?,
    val pickRate: Double,
    val banRate: Double,
    val u: Double,
    val r: Double,
    val wrAdj: Double,
    val trend: Double,
    val banPercentile: Double,
)

data class Edge(
    val a: Int,
    val b: Int,
    val value: Double,
    val sigma: Double,
    val known: Boolean,
    val statValue: Double,
    val editorialOffset: Double,
    val source: String,
    val raw: Double?,
    val w: Double?,
    val zeta: Double?,
    val bounds: Pair<Double, Double>?,
)

data class BaseParts(
    val wrAdj: Double,
    val wr: Double,
    val trend: Double,
    val tierPoints: Double,
    val banPoints: Double,
    val flex: Double,
    val nViableLanes: Int,
)

data class Components(
    val base: Double,
    val counter: Double,
    val synergy: Double,
    val composition: Double,
    val risk: Double,
    val riskRaw: Double,
)

data class CompRule(val code: String, val penalty: Double, val label: String)

data class CompPenalty(
    val k: Double,
    val raw: Double,
    val clamped: Double,
    val phi: Double,
    val counts: Map<Int, Double>,
    val enemyCounts: Map<Int, Double>,
    val rules: List<CompRule>,
)

data class RiskThreat(
    val heroId: Int,
    val name: String,
    val lane: Int?,
    val probability: Double,
    val omega: Double,
    val edge: Double,
    val contribution: Double,
)

data class RiskInfo(
    val risk: Double,
    val poolSize: Int,
    val threats: List<RiskThreat>,
)

data class Evidence(
    val type: String,
    val heroId: Int,
    val heroName: String,
    val lane: Int?,
    val value: Double,
    val used: Double,
    val source: String,
    val known: Boolean,
)

data class SuggestionStats(
    val winRate: Double,
    val pickRate: Double,
    val banRate: Double,
    val reliability: Double,
    val trend: Double,
)

data class Suggestion(
    val heroId: Int,
    val name: String,
    val lane: Int,
    val laneName: String,
    val tier: TierPlacement?,
    val offMeta: Boolean,
    val score: Double,
    val bandLo: Double,
    val bandHi: Double,
    val sd: Double,
    val confidence: String,
    val coverage: Double,
    val meanSigma: Double,
    val components: Components,
    val baseParts: BaseParts,
    val composition: CompPenalty,
    val risk: RiskInfo,
    val evidence: List<Evidence>,
    val stats: SuggestionStats,
    val tossUp: Boolean,
    val pTop3: Double,
    val reason: String,
)

data class LaneSuggestion(
    val lane: Int,
    val laneName: String,
    val results: List<Suggestion>,
    val totalCandidates: Int,
    val warnings: List<String>,
)

data class SuggestResult(
    val lanes: List<LaneSuggestion>,
    val warnings: List<String>,
) {
    val top: List<Suggestion> get() = lanes.flatMap { it.results }.sortedByDescending { it.score }
}

data class CompPick(
    val heroId: Int,
    val name: String,
    val lane: Int,
    val laneName: String,
    val score: Double,
    val confidence: String,
)

data class CompResult(
    val allies: List<DraftPick>,
    val picks: List<CompPick>,
    val finalScore: Double?,
    val warnings: List<String>,
)

data class BanCandidate(
    val heroId: Int,
    val name: String,
    val score: Double,
    val banRate: Double,
    val reason: String,
)

data class ThreatLine(
    val enemyId: Int,
    val enemyName: String,
    val text: String,
    val lane: Int?,
    val edge: Double,
)

data class TeamShape(
    val coverage: Int,
    val identity: List<String>,
    val warnings: List<String>,
)

data class LaneAssignment(val heroId: Int, val name: String, val lane: Int, val strength: Double)

data class LaneDuel(
    val lane: Int?,
    val laneName: String,
    val type: String,
    val a: List<Int>,
    val b: List<Int>,
    val aNames: List<String>,
    val bNames: List<String>,
    val strengthDiff: Double,
    val edge: Double,
)

data class EdgeLine(
    val a: Int,
    val b: Int,
    val aName: String,
    val bName: String,
    val edge: Double,
    val contribution: Double,
    val source: String,
)

data class WinComponents(
    val strength: Double,
    val counter: Double,
    val synergy: Double,
    val composition: Double,
    val total: Double,
)

data class WinResult(
    val pA: Double,
    val pB: Double,
    val rawPA: Double,
    val band10: Double,
    val band90: Double,
    val median: Double,
    val verdict: String,
    val components: WinComponents,
    val laneDuels: List<LaneDuel>,
    val topEdges: List<EdgeLine>,
    val confidence: String,
    val coverage: Double,
    val meanSigma: Double,
    val lanesA: List<LaneAssignment>,
    val lanesB: List<LaneAssignment>,
    val warnings: List<String>,
    val compA: CompPenalty,
    val compB: CompPenalty,
    val synergyTotalA: Double,
    val synergyTotalB: Double,
)

data class DraftAnalysis(
    val suggestions: List<Suggestion>,
    val lanes: List<LaneSuggestion>,
    val win: WinResult?,
    val bans: List<BanCandidate>,
    val threats: List<ThreatLine>,
    val shape: TeamShape,
    val warnings: List<String>,
    val lensLabel: String,
)
