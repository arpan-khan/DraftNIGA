package com.draftniga.app.data


data class BundleData(
    val heroes: List<Hero>,
    val byId: Map<Int, Hero>,
    val tierlist: TierListData,
    val stats: StatsData,
    val version: BundleVersion,
    val bundleHash: String,
    val fromUpdatedBundle: Boolean,
    val editorialOverride: Boolean = false,
)

data class Hero(
    val id: Int,
    val name: String,
    val channelId: Long?,
    val roleIds: List<Int>,
    val laneIds: List<Int>,
    val counters: List<Int>,
    val counteredBy: List<Int>,
    val compatible: List<Int>,
    val head: String,
    val card: String,
)

data class TierDef(val rank: Int, val name: String)

data class TierPlacement(
    val heroId: Int,
    val laneId: Int,
    val tier: String,
    val tierRank: Int,
)

data class TierRow(val rank: Int, val tier: String, val heroIds: List<Int>)

data class TierLane(val laneId: Int, val name: String, val tiers: List<TierRow>)

data class TierListMeta(
    val schema: String = "",
    val patch: String,
    val date: String,
    val reviewedAt: String,
    val scannedAt: String = "",
    val generatedAt: String,
    val source: String,
    val id: String,
    val note: String = "",
    val rule: String = "",
    val finalVerdict: Boolean = true,
    val placementCount: Int = 0,
    val heroCount: Int = 0,
)

data class TierListData(
    val meta: TierListMeta,
    val tiers: List<TierDef>,
    val lanes: List<TierLane>,
    
    val placements: List<TierPlacement>,
    
    val byHero: Map<Int, Map<Int, TierPlacement>>,
) {
    private val lanesById: Map<Int, TierLane> = lanes.associateBy { it.laneId }
    private val tiersByRank: Map<Int, String> = tiers.associate { it.rank to it.name }

    fun lane(laneId: Int): TierLane? = lanesById[laneId]

    fun laneName(laneId: Int): String = lanesById[laneId]?.name ?: "Lane $laneId"

    
    fun tierName(rank: Int?): String = rank?.let { tiersByRank[it] } ?: "UNTIERED"

    fun bestRank(heroId: Int): Int? =
        byHero[heroId]?.values?.minOfOrNull { it.tierRank }

    fun placement(heroId: Int, laneId: Int): TierPlacement? = byHero[heroId]?.get(laneId)
}

data class HeroStats(val winRate: Double, val pickRate: Double, val banRate: Double)

data class CounterObs(val a: Int, val b: Int, val value: Double)
data class SynergyObs(val a: Int, val b: Int, val value: Double)

data class StatsBracket(
    val heroes: Map<Int, HeroStats>,
    val counters: List<CounterObs>,
    val synergy: List<SynergyObs>,
)

data class StatsPeriod(
    val days: Int,
    val updatedAt: String,
    val brackets: Map<Int, StatsBracket>,
)

data class StatsData(
    val generatedAt: String,
    val brackets: List<Int>,
    val periods: List<Int>,
    val data: Map<Int, StatsPeriod>,
    val records: Int,
)

data class BundleCounts(
    val heroes: Int = 0,
    val periods: Int = 0,
    val brackets: Int = 0,
    val counterEdges: Int = 0,
    val synergyEdges: Int = 0,
    val images: Int = 0,
)

data class BundleVersion(
    val schema: String,
    val bundleHash: String,
    val generatedAt: String,
    val counts: BundleCounts,
    val fileHashes: Map<String, String>,
)

data class ManifestFile(val path: String, val bytes: Long, val sha256: String)

data class BundleManifest(
    val bundleHash: String,
    val generatedAt: String,
    val counts: BundleCounts,
    val files: List<ManifestFile>,
    val images: Map<Int, ManifestImage>,
)

data class ManifestImage(val head: String, val card: String)
