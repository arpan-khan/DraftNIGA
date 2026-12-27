package com.draftniga.app.testutil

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
import com.draftniga.app.data.TierDef
import com.draftniga.app.data.TierLane
import com.draftniga.app.data.TierListData
import com.draftniga.app.data.TierListMeta
import com.draftniga.app.data.TierPlacement
import com.draftniga.app.data.TierRow
import java.io.File

object ProjectPaths {
    val root: File by lazy {
        var d = File(".").absoluteFile.normalize()
        while (!File(d, "settings.gradle.kts").isFile) {
            d = d.parentFile ?: error("project root (settings.gradle.kts) not found from ${File(".").absolutePath}")
        }
        d
    }
    val assets: File get() = File(root, "app/src/test/resources/mlbb")
    val reports: File get() = File(root, "build/reports")
}

private fun Map<*, *>?.obj(key: String): Map<*, *>? = this?.get(key) as? Map<*, *>
private fun Map<*, *>?.arr(key: String): List<*>? = this?.get(key) as? List<*>
private fun Map<*, *>?.str(key: String, def: String = ""): String = this?.get(key) as? String ?: def
private fun Map<*, *>?.int(key: String, def: Int = 0): Int = (this?.get(key) as? Number)?.toInt() ?: def

private fun Any?.asInt(def: Int = 0): Int = (this as? Number)?.toInt() ?: def
private fun Any?.asDouble(def: Double = 0.0): Double = (this as? Number)?.toDouble() ?: def

private fun intList(arr: List<*>?): List<Int> {
    if (arr == null) return emptyList()
    val out = ArrayList<Int>(arr.size)
    for (v in arr) {
        val x = v.asInt(-1)
        if (x > 0) out += x
    }
    return out
}


fun loadBundle(): BundleData {
    val dir = ProjectPaths.assets
    val catalogRoot = JsonParser(File(dir, "catalog.json").readText()).parse() as Map<*, *>
    val tierRoot = JsonParser(File(dir, "tierlist.json").readText()).parse() as Map<*, *>
    val statsRoot = JsonParser(File(dir, "stats.json").readText()).parse() as Map<*, *>
    val versionRoot = JsonParser(File(dir, "version.json").readText()).parse() as Map<*, *>

    val heroes = parseCatalog(catalogRoot)
    val byId = heroes.associateBy { it.id }
    val tierlist = parseTierList(tierRoot)
    val stats = parseStats(statsRoot)
    val version = parseVersion(versionRoot)
    return BundleData(
        heroes = heroes,
        byId = byId,
        tierlist = tierlist,
        stats = stats,
        version = version,
        bundleHash = version.bundleHash,
        fromUpdatedBundle = false,
        editorialOverride = false,
    )
}

private fun parseCatalog(root: Map<*, *>): List<Hero> {
    val out = ArrayList<Hero>()
    for (item in root.arr("heroes").orEmpty()) {
        val h = item as? Map<*, *> ?: continue
        val id = h["id"].asInt(-1)
        if (id <= 0) continue
        val images = h.obj("images")
        val relations = h.obj("relations")
        out += Hero(
            id = id,
            name = h.str("name", "#$id"),
            channelId = (h["channelId"] as? Number)?.toLong(),
            roleIds = intList(h.arr("roles")),
            laneIds = intList(h.arr("lanes")),
            counters = intList(relations.arr("counters")),
            counteredBy = intList(relations.arr("counteredBy")),
            compatible = intList(relations.arr("compatible")),
            head = images.str("head", ""),
            card = images.str("card", ""),
        )
    }
    return out.sortedBy { it.id }
}

private fun parseTierList(root: Map<*, *>): TierListData {
    val metaObj = root.obj("meta")
    val counts = metaObj.obj("counts")
    val meta = TierListMeta(
        schema = root.str("schema", ""),
        patch = metaObj.str("patch", ""),
        date = metaObj.str("date", ""),
        reviewedAt = metaObj.str("reviewedAt", ""),
        scannedAt = metaObj.str("scannedAt", ""),
        generatedAt = metaObj.str("generatedAt", ""),
        source = metaObj.str("source", ""),
        id = metaObj.str("id", ""),
        note = metaObj.str("note", ""),
        rule = metaObj.str("rule", ""),
        finalVerdict = (metaObj?.get("finalVerdict") as? Boolean) ?: true,
        placementCount = counts.int("placements", 0),
        heroCount = counts.int("heroes", 0),
    )
    val tiers = ArrayList<TierDef>()
    root.arr("tiers")?.forEachIndexed { i, item ->
        val t = item as? Map<*, *> ?: return@forEachIndexed
        tiers += TierDef(t.int("rank", i), t.str("name", ""))
    }
    val tierNames = tiers.associate { it.rank to it.name }
    val lanes = ArrayList<TierLane>()
    val byHero = LinkedHashMap<Int, LinkedHashMap<Int, TierPlacement>>()
    root.arr("lanes")?.forEachIndexed { i, item ->
        val laneObj = item as? Map<*, *> ?: return@forEachIndexed
        val laneId = laneObj.int("laneId", i + 1)
        val rows = ArrayList<TierRow>()
        laneObj.arr("tiers")?.forEachIndexed { j, rowItem ->
            val rowObj = rowItem as? Map<*, *> ?: return@forEachIndexed
            val rank = rowObj.int("rank", j)
            val tier = rowObj.str("tier", tierNames[rank] ?: "")
            val ids = ArrayList<Int>()
            rowObj.arr("heroes")?.forEach { heroItem ->
                val ho = heroItem as? Map<*, *> ?: return@forEach
                val heroId = ho.int("heroId", -1)
                if (heroId <= 0) return@forEach
                ids += heroId
                val map = byHero.getOrPut(heroId) { LinkedHashMap() }
                val prev = map[laneId]
                if (prev == null || rank < prev.tierRank) {
                    map[laneId] = TierPlacement(heroId, laneId, tier, rank)
                }
            }
            rows += TierRow(rank, tier, ids)
        }
        lanes += TierLane(laneId, laneObj.str("name", "Lane $laneId"), rows)
    }
    val placements = ArrayList<TierPlacement>()
    root.arr("heroes")?.forEach { item ->
        val ho = item as? Map<*, *> ?: return@forEach
        val heroId = ho.int("heroId", -1)
        val laneId = ho.int("laneId", -1)
        if (heroId <= 0 || laneId <= 0) return@forEach
        val rank = ho.int("tierRank", -1)
        if (rank < 0) return@forEach
        placements += TierPlacement(heroId, laneId, ho.str("tier", tierNames[rank] ?: ""), rank)
    }
    if (placements.isEmpty()) {
        for (laneMap in byHero.values) placements += laneMap.values
    }
    return TierListData(meta, tiers, lanes, placements, byHero)
}

private fun parseStats(root: Map<*, *>): StatsData {
    val source = root.obj("source")
    val brackets = intList(source.arr("brackets"))
    val periods = intList(source.arr("periods"))
    val records = source.int("records", 0)
    val data = HashMap<Int, StatsPeriod>()
    val periodsObj = root.obj("periods") ?: emptyMap<String, Any?>()
    for (k in periodsObj.keys) {
        val days = (k as? String)?.toIntOrNull() ?: continue
        val pObj = periodsObj[k] as? Map<*, *> ?: continue
        val bracketMap = HashMap<Int, StatsBracket>()
        val bObj = pObj.obj("brackets") ?: emptyMap<String, Any?>()
        for (bk in bObj.keys) {
            val bracketId = (bk as? String)?.toIntOrNull() ?: continue
            val cell = bObj[bk] as? Map<*, *> ?: continue
            val heroMap = HashMap<Int, HeroStats>()
            val heroesObj = cell.obj("heroes") ?: emptyMap<String, Any?>()
            for (hk in heroesObj.keys) {
                val heroId = (hk as? String)?.toIntOrNull() ?: continue
                val rates = heroesObj[hk] as? List<*> ?: continue
                if (rates.size < 3) continue
                heroMap[heroId] = HeroStats(rates[0].asDouble(0.5), rates[1].asDouble(0.0), rates[2].asDouble(0.0))
            }
            val counters = ArrayList<CounterObs>()
            cell.arr("counters")?.forEach { e ->
                val arr = e as? List<*> ?: return@forEach
                if (arr.size < 3) return@forEach
                counters += CounterObs(arr[0].asInt(0), arr[1].asInt(0), arr[2].asDouble(0.0))
            }
            val synergy = ArrayList<SynergyObs>()
            cell.arr("synergy")?.forEach { e ->
                val arr = e as? List<*> ?: return@forEach
                if (arr.size < 3) return@forEach
                synergy += SynergyObs(arr[0].asInt(0), arr[1].asInt(0), arr[2].asDouble(0.0))
            }
            bracketMap[bracketId] = StatsBracket(heroMap, counters, synergy)
        }
        data[days] = StatsPeriod(days, pObj.str("updatedAt", ""), bracketMap)
    }
    return StatsData(
        generatedAt = root.str("generatedAt", ""),
        brackets = brackets.ifEmpty { data.values.flatMap { it.brackets.keys }.distinct().sorted() },
        periods = periods.ifEmpty { data.keys.sorted() },
        data = data,
        records = records,
    )
}

private fun parseVersion(root: Map<*, *>): BundleVersion {
    val countsObj = root.obj("counts")
    val counts = BundleCounts(
        heroes = countsObj.int("heroes", 0),
        periods = countsObj.int("periods", 0),
        brackets = countsObj.int("brackets", 0),
        counterEdges = countsObj.int("counterEdges", 0),
        synergyEdges = countsObj.int("synergyEdges", 0),
        images = countsObj.int("images", 0),
    )
    val hashes = HashMap<String, String>()
    root.obj("files")?.keys?.forEach { k ->
        if (k is String) hashes[k] = root.obj("files").str(k, "")
    }
    return BundleVersion(
        schema = root.str("schema", ""),
        bundleHash = root.str("bundleHash", ""),
        generatedAt = root.str("generatedAt", ""),
        counts = counts,
        fileHashes = hashes,
    )
}
