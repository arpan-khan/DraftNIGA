package com.draftniga.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.InputStream






object BundleRepository {
    private const val CURRENT_DIR = "bundle/current"
    private const val PREVIOUS_DIR = "bundle/previous"
    private const val STAGING_DIR = "bundle/staging"
    private const val EDITORIAL_DIR = "bundle/editorial"

    val requiredFiles = listOf("catalog.json", "stats.json", "tierlist.json", "version.json")

    fun currentDir(root: File): File = File(root, CURRENT_DIR)
    fun previousDir(root: File): File = File(root, PREVIOUS_DIR)
    fun stagingDir(root: File): File = File(root, STAGING_DIR)
    fun editorialDir(root: File): File = File(root, EDITORIAL_DIR)

    fun currentDir(context: Context): File = currentDir(context.filesDir)
    fun previousDir(context: Context): File = previousDir(context.filesDir)
    fun stagingDir(context: Context): File = stagingDir(context.filesDir)
    fun editorialDir(context: Context): File = editorialDir(context.filesDir)

    fun editorialFile(root: File): File = File(editorialDir(root), "tierlist.json")
    fun editorialFile(context: Context): File = editorialFile(context.filesDir)

    fun hasEditorialOverride(root: File): Boolean {
        val file = editorialFile(root)
        return file.isFile && file.length() > 0
    }

    fun hasEditorialOverride(context: Context): Boolean = hasEditorialOverride(context.filesDir)

    fun clearEditorialOverride(root: File) {
        runCatching { editorialFile(root).delete() }
    }

    fun clearEditorialOverride(context: Context) = clearEditorialOverride(context.filesDir)

    fun hasUpdatedBundle(root: File): Boolean {
        val dir = currentDir(root)
        return requiredFiles.all { File(dir, it).isFile && File(dir, it).length() > 0 }
    }

    fun hasUpdatedBundle(context: Context): Boolean = hasUpdatedBundle(context.filesDir)

    fun activeDir(root: File): File? = currentDir(root).takeIf { hasUpdatedBundle(root) }

    fun activeDir(context: Context): File? = activeDir(context.filesDir)

    fun readText(root: File, path: String): String? {
        return try {
            if (path == "tierlist.json" && hasEditorialOverride(root)) {
                editorialFile(root).readText(Charsets.UTF_8)
            } else {
                val file = File(currentDir(root), path)
                if (hasUpdatedBundle(root) && file.isFile) file.readText(Charsets.UTF_8) else null
            }
        } catch (_: Exception) {
            null
        }
    }

    fun readText(context: Context, path: String): String? = readText(context.filesDir, path)

    fun openImage(root: File, path: String?): InputStream? {
        if (path.isNullOrBlank()) return null
        return try {
            val file = File(currentDir(root), path)
            if (hasUpdatedBundle(root) && file.isFile) FileInputStream(file) else null
        } catch (_: Exception) {
            null
        }
    }

    fun openImage(context: Context, path: String?): InputStream? = openImage(context.filesDir, path)

    fun load(context: Context): BundleData = load(context.filesDir)

    fun load(root: File): BundleData {
        if (!hasUpdatedBundle(root)) error("No data pack downloaded yet")
        return parsePack(root, currentDir(root))
    }

    private fun parsePack(root: File, dir: File): BundleData {
        fun readRequired(path: String): String {
            val file = File(dir, path)
            if (file.isFile && file.length() > 0) return file.readText(Charsets.UTF_8)
            error("$path missing from data pack")
        }
        val catalogText = readRequired("catalog.json")
        val statsText = readRequired("stats.json")
        val versionText = readRequired("version.json")
        val baseTierText = readRequired("tierlist.json")

        val editorialText = if (hasEditorialOverride(root)) {
            runCatching { editorialFile(root).readText(Charsets.UTF_8) }.getOrNull()
        } else {
            null
        }
        var editorialUsed = false
        var tierText = baseTierText
        if (editorialText != null) {
            val valid = runCatching { parseTierList(JSONObject(editorialText)) }.getOrNull()
            if (valid != null && valid.placements.isNotEmpty()) {
                tierText = editorialText
                editorialUsed = true
            }
        }

        val heroes = parseCatalog(JSONObject(catalogText))
        if (heroes.isEmpty()) error("catalog has no heroes")
        val byId = heroes.associateBy { it.id }
        val tierlist = parseTierList(JSONObject(tierText))
        if (tierlist.placements.isEmpty()) error("tierlist has no placements")
        val stats = parseStats(JSONObject(statsText))
        if (stats.data.values.none { p -> p.brackets.values.any { it.heroes.isNotEmpty() } }) {
            error("stats has no hero records")
        }
        val version = parseVersion(JSONObject(versionText))
        return BundleData(
            heroes = heroes,
            byId = byId,
            tierlist = tierlist,
            stats = stats,
            version = version,
            bundleHash = version.bundleHash,
            fromUpdatedBundle = true,
            editorialOverride = editorialUsed,
        )
    }

    private fun parseCatalog(root: JSONObject): List<Hero> {
        val arr = root.optJSONArray("heroes") ?: JSONArray()
        val out = ArrayList<Hero>(arr.length())
        for (i in 0 until arr.length()) {
            val h = arr.optJSONObject(i) ?: continue
            val id = h.optInt("id", -1)
            if (id <= 0) continue
            val images = h.optJSONObject("images")
            val relations = h.optJSONObject("relations")
            out += Hero(
                id = id,
                name = h.optString("name", "#$id"),
                channelId = if (h.has("channelId")) h.optLong("channelId") else null,
                roleIds = intList(h.optJSONArray("roles")),
                laneIds = intList(h.optJSONArray("lanes")),
                counters = intList(relations?.optJSONArray("counters")),
                counteredBy = intList(relations?.optJSONArray("counteredBy")),
                compatible = intList(relations?.optJSONArray("compatible")),
                head = images?.optString("head", "") ?: "",
                card = images?.optString("card", "") ?: "",
            )
        }
        return out.sortedBy { it.id }
    }

    private fun intList(arr: JSONArray?): List<Int> {
        if (arr == null) return emptyList()
        val out = ArrayList<Int>(arr.length())
        for (i in 0 until arr.length()) {
            val v = arr.optInt(i, -1)
            if (v > 0) out += v
        }
        return out
    }

    
    private fun JSONObject.optText(name: String): String = if (isNull(name)) "" else optString(name, "")

    private fun parseTierList(root: JSONObject): TierListData {
        val metaObj = root.optJSONObject("meta")
        val counts = metaObj?.optJSONObject("counts")
        val meta = TierListMeta(
            schema = root.optText("schema"),
            patch = metaObj?.optText("patch") ?: "",
            date = metaObj?.optText("date") ?: "",
            reviewedAt = metaObj?.optText("reviewedAt") ?: "",
            scannedAt = metaObj?.optText("scannedAt") ?: "",
            
            generatedAt = metaObj?.optText("generatedAt")?.ifBlank { root.optText("generatedAt") }
                ?: root.optText("generatedAt"),
            source = metaObj?.optText("source") ?: "",
            id = metaObj?.optText("id") ?: "",
            note = metaObj?.optText("note") ?: "",
            rule = metaObj?.optText("rule") ?: "",
            finalVerdict = metaObj?.optBoolean("finalVerdict", true) ?: true,
            placementCount = counts?.optInt("placements", 0) ?: 0,
            heroCount = counts?.optInt("heroes", 0) ?: 0,
        )

        val tiers = ArrayList<TierDef>()
        root.optJSONArray("tiers")?.let { arr ->
            for (i in 0 until arr.length()) {
                val t = arr.optJSONObject(i) ?: continue
                tiers += TierDef(t.optInt("rank", i), t.optString("name", ""))
            }
        }
        val tierNames = tiers.associate { it.rank to it.name }

        val lanes = ArrayList<TierLane>()
        val byHero = LinkedHashMap<Int, LinkedHashMap<Int, TierPlacement>>()
        root.optJSONArray("lanes")?.let { arr ->
            for (i in 0 until arr.length()) {
                val laneObj = arr.optJSONObject(i) ?: continue
                val laneId = laneObj.optInt("laneId", i + 1)
                val rows = ArrayList<TierRow>()
                laneObj.optJSONArray("tiers")?.let { tierArr ->
                    for (j in 0 until tierArr.length()) {
                        val rowObj = tierArr.optJSONObject(j) ?: continue
                        val rank = rowObj.optInt("rank", j)
                        val tier = rowObj.optString("tier", tierNames[rank] ?: "")
                        val ids = ArrayList<Int>()
                        rowObj.optJSONArray("heroes")?.let { heroArr ->
                            for (k in 0 until heroArr.length()) {
                                val ho = heroArr.optJSONObject(k) ?: continue
                                val heroId = ho.optInt("heroId", -1)
                                if (heroId <= 0) continue
                                ids += heroId
                                val map = byHero.getOrPut(heroId) { LinkedHashMap() }
                                val prev = map[laneId]
                                if (prev == null || rank < prev.tierRank) {
                                    map[laneId] = TierPlacement(heroId, laneId, tier, rank)
                                }
                            }
                        }
                        rows += TierRow(rank, tier, ids)
                    }
                }
                lanes += TierLane(laneId, laneObj.optString("name", "Lane $laneId"), rows)
            }
        }

        
        
        val placements = ArrayList<TierPlacement>()
        root.optJSONArray("heroes")?.let { arr ->
            for (i in 0 until arr.length()) {
                val ho = arr.optJSONObject(i) ?: continue
                val heroId = ho.optInt("heroId", -1)
                val laneId = ho.optInt("laneId", -1)
                if (heroId <= 0 || laneId <= 0) continue
                val rank = ho.optInt("tierRank", -1)
                if (rank < 0) continue
                placements += TierPlacement(
                    heroId = heroId,
                    laneId = laneId,
                    tier = ho.optString("tier", tierNames[rank] ?: ""),
                    tierRank = rank,
                )
            }
        }
        if (placements.isEmpty()) {
            for (laneMap in byHero.values) placements += laneMap.values
        }
        return TierListData(meta, tiers, lanes, placements, byHero)
    }

    
    fun validateTierList(text: String, knownHeroIds: Set<Int> = emptySet()): String? {
        val root = runCatching { JSONObject(text) }.getOrElse { return "invalid JSON" }
        if (root.optString("schema") != TierListSource.SCHEMA) return "schema mismatch"
        val lanes = root.optJSONArray("lanes") ?: return "no lanes"
        val tiers = root.optJSONArray("tiers") ?: return "no tiers"
        if (lanes.length() == 0 || tiers.length() == 0) return "empty export"
        if (knownHeroIds.isNotEmpty()) {
            var total = 0
            var known = 0
            for (i in 0 until lanes.length()) {
                val lane = lanes.optJSONObject(i) ?: continue
                val rows = lane.optJSONArray("tiers") ?: continue
                for (j in 0 until rows.length()) {
                    val row = rows.optJSONObject(j) ?: continue
                    val heroes = row.optJSONArray("heroes") ?: continue
                    for (k in 0 until heroes.length()) {
                        val id = heroes.optJSONObject(k)?.optInt("heroId", -1) ?: -1
                        if (id <= 0) continue
                        total++
                        if (id in knownHeroIds) known++
                    }
                }
            }
            if (total == 0) return "no placements"
            
            
            if (known == 0) return "no known heroes"
        }
        return null
    }

    private fun parseStats(root: JSONObject): StatsData {
        val source = root.optJSONObject("source")
        val brackets = intList(source?.optJSONArray("brackets"))
        val periods = intList(source?.optJSONArray("periods"))
        val records = source?.optInt("records", 0) ?: 0
        val data = HashMap<Int, StatsPeriod>()
        val periodsObj = root.optJSONObject("periods") ?: JSONObject()
        for (pKey in periodsObj.keys()) {
            val days = pKey.toIntOrNull() ?: continue
            val pObj = periodsObj.optJSONObject(pKey) ?: continue
            val bracketMap = HashMap<Int, StatsBracket>()
            val bObj = pObj.optJSONObject("brackets") ?: JSONObject()
            for (bKey in bObj.keys()) {
                val bracketId = bKey.toIntOrNull() ?: continue
                val cell = bObj.optJSONObject(bKey) ?: continue
                val heroMap = HashMap<Int, HeroStats>()
                val heroesObj = cell.optJSONObject("heroes") ?: JSONObject()
                for (hKey in heroesObj.keys()) {
                    val heroId = hKey.toIntOrNull() ?: continue
                    val rates = heroesObj.optJSONArray(hKey) ?: continue
                    if (rates.length() < 3) continue
                    heroMap[heroId] = HeroStats(
                        winRate = rates.optDouble(0, 0.5),
                        pickRate = rates.optDouble(1, 0.0),
                        banRate = rates.optDouble(2, 0.0),
                    )
                }
                val counters = ArrayList<CounterObs>()
                cell.optJSONArray("counters")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val e = arr.optJSONArray(i) ?: continue
                        if (e.length() < 3) continue
                        counters += CounterObs(e.optInt(0), e.optInt(1), e.optDouble(2, 0.0))
                    }
                }
                val synergy = ArrayList<SynergyObs>()
                cell.optJSONArray("synergy")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val e = arr.optJSONArray(i) ?: continue
                        if (e.length() < 3) continue
                        synergy += SynergyObs(e.optInt(0), e.optInt(1), e.optDouble(2, 0.0))
                    }
                }
                bracketMap[bracketId] = StatsBracket(heroMap, counters, synergy)
            }
            data[days] = StatsPeriod(days, pObj.optText("updatedAt"), bracketMap)
        }
        return StatsData(
            generatedAt = root.optText("generatedAt"),
            brackets = brackets.ifEmpty { data.values.flatMap { it.brackets.keys }.distinct().sorted() },
            periods = periods.ifEmpty { data.keys.sorted() },
            data = data,
            records = records,
        )
    }

    private fun parseVersion(root: JSONObject): BundleVersion {
        val countsObj = root.optJSONObject("counts")
        val counts = BundleCounts(
            heroes = countsObj?.optInt("heroes", 0) ?: 0,
            periods = countsObj?.optInt("periods", 0) ?: 0,
            brackets = countsObj?.optInt("brackets", 0) ?: 0,
            counterEdges = countsObj?.optInt("counterEdges", 0) ?: 0,
            synergyEdges = countsObj?.optInt("synergyEdges", 0) ?: 0,
            images = countsObj?.optInt("images", 0) ?: 0,
        )
        val hashes = HashMap<String, String>()
        root.optJSONObject("files")?.let { files ->
            for (k in files.keys()) hashes[k] = files.optString(k, "")
        }
        return BundleVersion(
            schema = root.optString("schema", ""),
            bundleHash = root.optString("bundleHash", ""),
            generatedAt = root.optString("generatedAt", ""),
            counts = counts,
            fileHashes = hashes,
        )
    }

    fun parseManifest(text: String): BundleManifest {
        val root = JSONObject(text)
        val countsObj = root.optJSONObject("counts")
        val counts = BundleCounts(
            heroes = countsObj?.optInt("heroes", 0) ?: 0,
            periods = countsObj?.optInt("periods", 0) ?: 0,
            brackets = countsObj?.optInt("brackets", 0) ?: 0,
            counterEdges = countsObj?.optInt("counterEdges", 0) ?: 0,
            synergyEdges = countsObj?.optInt("synergyEdges", 0) ?: 0,
            images = countsObj?.optInt("images", 0) ?: 0,
        )
        val files = ArrayList<ManifestFile>()
        root.optJSONArray("files")?.let { arr ->
            for (i in 0 until arr.length()) {
                val f = arr.optJSONObject(i) ?: continue
                val path = f.optString("path", "")
                if (path.isBlank()) continue
                files += ManifestFile(path, f.optLong("bytes", 0L), f.optString("sha256", ""))
            }
        }
        val images = HashMap<Int, ManifestImage>()
        root.optJSONObject("images")?.let { obj ->
            for (k in obj.keys()) {
                val id = k.toIntOrNull() ?: continue
                val io = obj.optJSONObject(k) ?: continue
                images[id] = ManifestImage(io.optString("head", ""), io.optString("card", ""))
            }
        }
        return BundleManifest(
            bundleHash = root.optString("bundleHash", ""),
            generatedAt = root.optString("generatedAt", ""),
            counts = counts,
            files = files,
            images = images,
        )
    }
}
