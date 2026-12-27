package com.draftniga.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round



















object OfficialDataUpdater {
    private const val API_ROOT = "https://api.gms.moontontech.com/api/gms/source/2669606"
    private const val CATALOG_SOURCE = "2756564"
    private const val PAGE_SIZE = 500
    private const val MAX_PAGES = 10
    private const val MAX_IMAGE_BYTES = 2_000_000

    private val QA_NAME = Regex(
        """^(reserved\b|test\b|qa\b|unused\b|super\s+paquito$)|(\bdummy\b|\bplaceholder\b)""",
        RegexOption.IGNORE_CASE,
    )

    
    private val SOURCES = linkedMapOf(
        7 to "2756569",
        15 to "2756565",
        30 to "2756570",
    )
    private val BRACKETS = listOf(4, 5, 6, 7, 8, 9, 101)

    internal data class LiveRecord(
        val id: Int,
        
        val campType: Int,
        val winRate: Double,
        val pickRate: Double,
        val banRate: Double,
        val subHero: List<Pair<Int, Double>>,
        val subHeroLast: List<Pair<Int, Double>>,
    )

    internal data class LivePeriod(
        val byBracket: Map<Int, List<LiveRecord>>,
        val records: Int,
        val bytes: Long,
        val updatedAt: Long,
    )

    internal data class HttpResponse(
        val code: Int,
        val bytes: ByteArray,
        val etag: String?,
        val lastModified: String?,
    )

    
    internal interface Backend {
        fun catalogRecords(): List<JSONObject>
        fun period(sourceId: String): LivePeriod
        fun image(url: String, etag: String?, lastModified: String?): HttpResponse?
        fun tierList(url: String, etag: String?, lastModified: String?): HttpResponse?
        fun now(): Long
    }

    private data class ImageValidator(val etag: String?, val lastModified: String?)

    internal data class CatalogMerge(
        val text: String?,
        val added: List<Int>,
        val images: Map<String, ByteArray>,
    )

    





    internal fun remoteCatalogEntry(record: JSONObject): JSONObject? {
        val data = record.optJSONObject("data") ?: return null
        val id = data.optInt("hero_id", -1)
        val channel = record.optLong("id", -1L)
        val hero = data.optJSONObject("hero")?.optJSONObject("data") ?: return null
        val name = hero.optString("name", "").trim()
        val headUrl = hero.optString("head", "").trim()
        val smallmap = hero.optString("smallmap", "").trim()
        val cardUrl = data.optString("head_big", "").trim().ifBlank { smallmap }
        val skills = hero.optJSONArray("heroskilllist")
        val roles = idList(hero.optJSONArray("sortid"), "sort_id", 1..6)
        val lanes = idList(hero.optJSONArray("roadsort"), "road_sort_id", 1..5)
        if (id <= 0 || channel <= 0 || name.isBlank() || QA_NAME.containsMatchIn(name)) return null
        if (headUrl.isBlank() || smallmap.isBlank() || cardUrl.isBlank()) return null
        if (roles.isEmpty() || lanes.isEmpty()) return null
        if (skills == null || skills.length() == 0) return null
        val relation = data.optJSONObject("relation")
        val counters = targetIds(relation?.optJSONObject("strong"), id)
        val counteredBy = targetIds(relation?.optJSONObject("weak"), id)
        val compatible = targetIds(relation?.optJSONObject("assist"), id)
        val headPath = imagePath("h", headUrl)
        val cardPath = imagePath("c", cardUrl)
        return JSONObject()
            .put("id", id)
            .put("name", name)
            .put("channelId", channel)
            .put("roles", JSONArray(roles))
            .put("lanes", JSONArray(lanes))
            .put(
                "relations",
                JSONObject()
                    .put("counters", JSONArray(counters))
                    .put("counteredBy", JSONArray(counteredBy))
                    .put("compatible", JSONArray(compatible)),
            )
            .put(
                "images",
                JSONObject()
                    .put("head", headPath)
                    .put("card", cardPath)
                    .put(
                        "sources",
                        JSONObject()
                            .put("head", headUrl)
                            .put("card", cardUrl),
                    ),
            )
    }

    




    internal fun mergeRemoteCatalog(
        baseText: String,
        records: List<JSONObject>,
        fetchImage: (String) -> ByteArray?,
    ): CatalogMerge {
        val base = runCatching { JSONObject(baseText) }.getOrNull()
            ?: return CatalogMerge(null, emptyList(), emptyMap())
        val arr = base.optJSONArray("heroes") ?: JSONArray()
        val existing = LinkedHashMap<Int, JSONObject>()
        for (i in 0 until arr.length()) {
            val h = arr.optJSONObject(i) ?: continue
            val id = h.optInt("id", -1)
            if (id > 0) existing[id] = h
        }
        val merged = LinkedHashMap<Int, JSONObject>()
        for ((id, entry) in existing) merged[id] = JSONObject(entry.toString())
        val added = ArrayList<Int>()
        val refreshed: LinkedHashMap<Int, JSONObject> = LinkedHashMap()
        for (record in records) {
            val entry = remoteCatalogEntry(record) ?: continue
            val id = entry.optInt("id", -1)
            if (id <= 0) continue
            if (!merged.containsKey(id)) added += id
            refreshed[id] = entry
        }
        for ((id, entry) in refreshed) merged[id] = entry
        if (refreshed.isEmpty()) return CatalogMerge(null, emptyList(), emptyMap())
        val images = LinkedHashMap<String, ByteArray>()
        var failed = false
        for (id in refreshed.keys.sorted()) {
            val imgs = refreshed[id]?.optJSONObject("images") ?: continue
            val sources = imgs.optJSONObject("sources") ?: continue
            val headPath = imgs.optString("head", "")
            val cardPath = imgs.optString("card", "")
            val headBytes = fetchImage(sources.optString("head", ""))?.takeIf { it.isNotEmpty() }
            val cardBytes = fetchImage(sources.optString("card", ""))?.takeIf { it.isNotEmpty() }
            if (headBytes != null) images[headPath] = headBytes
            if (cardBytes != null) images[cardPath] = cardBytes
            if (headBytes == null || cardBytes == null) failed = true
        }
        if (failed) {  }
        val combined = merged.values.sortedBy { it.optInt("id", Int.MAX_VALUE) }
        base.put("heroes", JSONArray(combined))
        return CatalogMerge(base.toString(), added.sorted(), images)
    }

    private fun idList(arr: JSONArray?, field: String, range: IntRange): List<Int> {
        if (arr == null) return emptyList()
        val out = LinkedHashSet<Int>()
        for (i in 0 until arr.length()) {
            val data = arr.optJSONObject(i)?.optJSONObject("data") ?: continue
            val id = data.optString(field, "").trim().toIntOrNull() ?: data.optInt(field, -1)
            if (id in range) out += id
        }
        return out.toList()
    }

    private fun targetIds(relation: JSONObject?, selfId: Int): List<Int> {
        val arr = relation?.optJSONArray("target_hero_id") ?: return emptyList()
        val out = LinkedHashSet<Int>()
        for (i in 0 until arr.length()) {
            val id = arr.optInt(i, -1)
            if (id > 0 && id != selfId) out += id
        }
        return out.toList()
    }

    private fun imagePath(prefix: String, url: String): String {
        val clean = url.substringBefore('?').substringBefore('#')
        val ext = clean.substringAfterLast('.', "").lowercase(Locale.ROOT)
            .takeIf { it == "png" || it == "jpg" || it == "jpeg" || it == "webp" } ?: "img"
        return "images/$prefix-${sha256(url).take(16)}.$ext"
    }

    suspend fun update(
        context: Context,
        onProgress: (BundleUpdater.Progress) -> Unit = {},
        forceImages: Boolean = false,
    ): BundleUpdater.Outcome = withContext(Dispatchers.IO) {
        updatePack(
            root = context.filesDir,
            settings = Prefs(context),
            backend = HttpBackend,
            onProgress = onProgress,
            forceImages = forceImages,
        )
    }

    internal fun updatePack(
        root: File,
        settings: SyncSettings,
        backend: Backend,
        onProgress: (BundleUpdater.Progress) -> Unit = {},
        forceImages: Boolean = false,
    ): BundleUpdater.Outcome {
        val staging = BundleRepository.stagingDir(root)
        fun cleanup() {
            runCatching { if (staging.exists()) staging.deleteRecursively() }
        }
        fun fail(message: String): BundleUpdater.Outcome {
            cleanup()
            return BundleUpdater.Outcome.Failed(message)
        }
        try {
            val nowMs = backend.now()
            val nowIso = iso(nowMs)
            val oldDir = BundleRepository.activeDir(root)
            val baseCatalogText = oldDir?.let {
                File(it, "catalog.json").takeIf { f -> f.isFile }?.readText(Charsets.UTF_8)
            }
            val oldRoot = baseCatalogText?.let { runCatching { JSONObject(it) }.getOrNull() }
            val oldEntries = LinkedHashMap<Int, JSONObject>()
            oldRoot?.optJSONArray("heroes")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val h = arr.optJSONObject(i) ?: continue
                    val id = h.optInt("id", -1)
                    if (id > 0) oldEntries[id] = h
                }
            }

            onProgress(BundleUpdater.Progress("catalog", 0, 1))
            val records = try {
                backend.catalogRecords()
            } catch (t: Throwable) {
                return fail("catalog download failed: ${t.message ?: t.javaClass.simpleName}")
            }
            val entries = LinkedHashMap<Int, JSONObject>()
            for ((id, entry) in oldEntries) entries[id] = JSONObject(entry.toString())
            var publishable = 0
            for (record in records) {
                val entry = remoteCatalogEntry(record) ?: continue
                val id = entry.optInt("id", -1)
                if (id <= 0) continue
                publishable++
                entries[id] = entry
            }
            if (publishable == 0 && entries.isEmpty()) return fail("official catalog has no heroes")
            if (entries.isEmpty()) return fail("official catalog has no heroes")

            if (staging.exists()) staging.deleteRecursively()
            if (!staging.mkdirs()) return fail("cannot create staging folder")
            oldDir?.let { old ->
                val oldImages = File(old, "images")
                if (oldImages.isDirectory) {
                    runCatching { oldImages.copyRecursively(File(staging, "images"), overwrite = true) }
                }
            }

            val validators = parseValidators(settings.imageValidators)
            var validatorsUnsupported = settings.imageValidatorsUnsupported
            var downloadedImageBytes = 0L
            val failedByHero = LinkedHashMap<Int, String>()
            val allowedMissing = HashSet<String>()
            val oldDirBase = oldDir

            fun recordFailure(entry: JSONObject, id: Int, name: String, kind: String, target: String) {
                failedByHero[id] = name
                if (target.isNotBlank()) allowedMissing += target
            }

            val totalImages = entries.size * 2
            var imageIndex = 0
            for (entry in entries.values.sortedBy { it.optInt("id", Int.MAX_VALUE) }) {
                val id = entry.optInt("id", -1)
                val name = entry.optString("name", "#$id")
                val images = entry.optJSONObject("images")
                    ?: JSONObject().also { entry.put("images", it) }
                val sources = images.optJSONObject("sources")
                    ?: JSONObject().also { images.put("sources", it) }
                val oldEntry = oldEntries[id]
                val oldImages = oldEntry?.optJSONObject("images")
                val oldSources = oldImages?.optJSONObject("sources")
                for (kind in listOf("head", "card")) {
                    onProgress(BundleUpdater.Progress("images", imageIndex, totalImages))
                    val prefix = if (kind == "head") "h" else "c"
                    val url = sources.optString(kind, "").trim()
                    val oldUrl = oldSources?.optString(kind, "")?.trim().orEmpty()
                    val oldPath = oldImages?.optString(kind, "")?.trim().orEmpty()
                    val computed = if (url.isNotBlank()) imagePath(prefix, url) else ""
                    val target = if (url.isNotBlank() && url == oldUrl && oldPath.isNotBlank()) {
                        oldPath
                    } else {
                        computed.ifBlank { oldPath }
                    }
                    val oldPathExists = oldDirBase != null && oldPath.isNotBlank() &&
                        File(oldDirBase, oldPath).let { it.isFile && it.length() > 0 }
                    val targetFile = if (target.isNotBlank()) File(staging, target) else null
                    val targetExists = targetFile != null && targetFile.isFile && targetFile.length() > 0
                    var ok = false
                    if (url.isNotBlank() && target.isNotBlank()) {
                        val validator = validators[url]
                        val conditional = !forceImages && validator != null && targetExists
                        val response = backend.image(
                            url,
                            if (conditional) validator?.etag else null,
                            if (conditional) validator?.lastModified else null,
                        )
                        if (response != null && response.code == 304 && targetExists) {
                            ok = true
                            if (response.etag != null || response.lastModified != null) {
                                validators[url] = ImageValidator(
                                    response.etag ?: validator?.etag,
                                    response.lastModified ?: validator?.lastModified,
                                )
                            }
                        } else if (response != null && response.code in 200..299 &&
                            response.bytes.isNotEmpty() && response.bytes.size <= MAX_IMAGE_BYTES
                        ) {
                            targetFile!!.parentFile?.mkdirs()
                            targetFile.writeBytes(response.bytes)
                            downloadedImageBytes += response.bytes.size
                            ok = true
                            val hasValidator = response.etag != null || response.lastModified != null
                            if (hasValidator) {
                                validators[url] = ImageValidator(response.etag, response.lastModified)
                            } else {
                                validators.remove(url)
                                validatorsUnsupported = true
                            }
                        }
                        if (!ok) {
                            
                            
                            recordFailure(entry, id, name, kind, target)
                            if (oldPathExists && oldPath.isNotBlank()) {
                                images.put(kind, oldPath)
                            } else {
                                images.put(kind, target)
                            }
                        } else {
                            images.put(kind, target)
                        }
                    } else if (oldPathExists && oldPath.isNotBlank()) {
                        images.put(kind, oldPath)
                    } else {
                        images.put(kind, target)
                        recordFailure(entry, id, name, kind, target)
                    }
                    imageIndex++
                }
                images.put("sources", sources)
            }

            
            
            val referenced = HashSet<String>()
            for (entry in entries.values) {
                val images = entry.optJSONObject("images") ?: continue
                for (kind in listOf("head", "card")) {
                    val path = images.optString(kind, "").trim()
                    if (path.isNotBlank()) referenced += path
                }
            }
            File(staging, "images").listFiles()?.forEach { file ->
                if (file.isFile) {
                    val rel = file.relativeTo(staging).invariantSeparatorsPath
                    if (rel !in referenced) runCatching { file.delete() }
                }
            }
            val presentImages = File(staging, "images").listFiles()
                ?.filter { it.isFile }?.sortedBy { it.name }.orEmpty()

            val entriesList = entries.values.sortedBy { it.optInt("id", Int.MAX_VALUE) }
            val entriesArray = JSONArray(entriesList)
            val sameEntries = oldRoot != null && oldRoot.has("lanes") && oldRoot.has("roles") &&
                canonical(oldRoot.optJSONArray("heroes")) == canonical(entriesArray)
            val generatedAt = if (sameEntries) oldRoot?.optString("generatedAt", nowIso) ?: nowIso else nowIso
            val catalogText = buildCatalogText(entriesList, generatedAt)
            val catalogIds = entries.keys

            
            val oldStats = oldDir?.let {
                runCatching { JSONObject(File(it, "stats.json").readText(Charsets.UTF_8)) }.getOrNull()
            } ?: JSONObject()
            val fingerprint = StringBuilder()
            val periodsObj = JSONObject()
            var recordsCount = 0
            var statsBytes = 0L
            var latest = 0L
            var counterEdges = 0
            var synergyEdges = 0
            val periods = SOURCES.keys.toList()
            for ((index, days) in periods.withIndex()) {
                onProgress(BundleUpdater.Progress("official", index, periods.size))
                val fetched = try {
                    backend.period(SOURCES.getValue(days))
                } catch (t: Throwable) {
                    return fail("official feed failed: ${t.message ?: t.javaClass.simpleName}")
                }
                recordsCount += fetched.records
                statsBytes += fetched.bytes
                latest = maxOf(latest, fetched.updatedAt)
                val bracketsObj = JSONObject()
                for (bracket in BRACKETS) {
                    val bracketRecords = fetched.byBracket[bracket].orEmpty()
                        .filter { it.id in catalogIds }
                        .sortedWith(compareBy({ it.id }, { it.campType }))
                    if (bracketRecords.isEmpty()) continue
                    val cell = buildCell(days, bracket, bracketRecords, fingerprint)
                    bracketsObj.put(bracket.toString(), cell)
                    counterEdges += cell.optJSONArray("counters")?.length() ?: 0
                    synergyEdges += cell.optJSONArray("synergy")?.length() ?: 0
                }
                if (bracketsObj.length() == 0) {
                    return fail("official feed has no data for $days days")
                }
                val pObj = JSONObject()
                pObj.put("updatedAt", iso(if (latest > 0) latest else nowMs))
                pObj.put("brackets", bracketsObj)
                periodsObj.put(days.toString(), pObj)
            }
            val statsGeneratedAt = iso(if (latest > 0) latest else nowMs)
            val statsText = buildStats(
                oldStats,
                statsGeneratedAt,
                periodsObj,
                recordsCount,
                counterEdges,
                synergyEdges,
            )
            val newFingerprint = sha256(fingerprint.toString())

            
            
            var tierText: String? = BundleRepository.readText(root, "tierlist.json")
                ?.takeIf { BundleRepository.validateTierList(it, catalogIds) == null }
            var tierResponse: HttpResponse? = null
            if (tierText == null) {
                onProgress(BundleUpdater.Progress("tierlist", 0, 1))
                val url = settings.tierListUrl.trim()
                if (url.isBlank()) return fail("tierlist.json: no URL")
                val response = backend.tierList(url, settings.tierListEtag, settings.tierListLastModified)
                    ?: return fail("tierlist.json download failed")
                if (response.code == HttpURLConnection.HTTP_NOT_MODIFIED) {
                    return fail("tierlist.json is not available")
                }
                if (response.code !in 200..299) {
                    return fail("tierlist.json: HTTP ${response.code}")
                }
                val text = String(response.bytes, Charsets.UTF_8)
                BundleRepository.validateTierList(text, catalogIds)?.let {
                    return fail("tierlist.json: $it")
                }
                tierText = text
                tierResponse = response
            }
            val tierFinal = tierText!!

            File(staging, "stats.json").writeText(statsText, Charsets.UTF_8)
            File(staging, "catalog.json").writeText(catalogText, Charsets.UTF_8)
            File(staging, "tierlist.json").writeText(tierFinal, Charsets.UTF_8)

            val fileHashes = linkedMapOf(
                "catalog.json" to sha256(catalogText),
                "stats.json" to sha256(statsText),
                "tierlist.json" to sha256(tierFinal),
            )
            val imageHashes = presentImages.map {
                val rel = it.relativeTo(staging).invariantSeparatorsPath
                rel to sha256(it.readBytes())
            }
            val hashInput = fileHashes.entries.joinToString("|") { "${it.key}:${it.value}" } +
                "|images:" + imageHashes.joinToString(",") { "${it.first}:${it.second}" }
            val bundleHash = sha256(hashInput).take(20)
            val oldVersion = oldDir?.let {
                runCatching { JSONObject(File(it, "version.json").readText(Charsets.UTF_8)) }.getOrNull()
            } ?: JSONObject()
            val versionText = buildVersion(
                oldVersion,
                bundleHash,
                statsGeneratedAt,
                entriesList.size,
                presentImages.size,
                counterEdges,
                synergyEdges,
                fileHashes,
            )
            File(staging, "version.json").writeText(versionText, Charsets.UTF_8)

            val problem = validate(staging, catalogIds, bundleHash, allowedMissing)
            if (problem != null) return fail(problem)

            val failedNames = failedByHero.values.distinct().sorted()
            val warning = if (failedNames.isNotEmpty()) {
                "images failed: ${failedNames.joinToString(", ")}"
            } else {
                null
            }
            val installed = oldDir?.let { dir ->
                runCatching {
                    JSONObject(File(dir, "version.json").readText(Charsets.UTF_8))
                        .optString("bundleHash", "")
                }.getOrNull()
            }
            val installedPackComplete = oldDir != null &&
                BundleRepository.hasUpdatedBundle(root) &&
                oldEntries.values.all { entry ->
                    val images = entry.optJSONObject("images")
                    listOf("head", "card").all { kind ->
                        val path = images?.optString(kind, "")?.trim().orEmpty()
                        path.isNotBlank() && BundleUpdater.isSafePackPath(path) &&
                            File(oldDir, path).let { it.isFile && it.length() > 0 }
                    }
                }
            val sameInstalled = installed != null && installed == bundleHash &&
                settings.officialBundleHash == bundleHash &&
                settings.officialFingerprint == newFingerprint &&
                installedPackComplete

            if (sameInstalled) {
                cleanup()
                settings.imageValidators = serializeValidators(validators)
                settings.imageValidatorsUnsupported = validatorsUnsupported
                settings.failedImages = failedNames.joinToString(", ")
                settings.officialCheckedAt = nowMs
                settings.lastSyncError = ""
                if (tierResponse != null) {
                    settings.tierListEtag = tierResponse.etag ?: settings.tierListEtag
                    settings.tierListLastModified = tierResponse.lastModified ?: settings.tierListLastModified
                    settings.tierListCheckedAt = nowMs
                }
                return BundleUpdater.Outcome.UpToDate(installed!!, warning)
            }

            onProgress(BundleUpdater.Progress("swap", 0, 1))
            if (!BundleUpdater.swapIn(root, staging)) {
                return fail("new data pack failed to install")
            }
            settings.officialFingerprint = newFingerprint
            settings.officialBundleHash = bundleHash
            settings.officialCheckedAt = nowMs
            settings.lastSyncError = ""
            settings.imageValidators = serializeValidators(validators)
            settings.imageValidatorsUnsupported = validatorsUnsupported
            settings.failedImages = failedNames.joinToString(", ")
            if (tierResponse != null) {
                settings.tierListEtag = tierResponse.etag ?: settings.tierListEtag
                settings.tierListLastModified = tierResponse.lastModified ?: settings.tierListLastModified
                settings.tierListCheckedAt = nowMs
            }
            return BundleUpdater.Outcome.Updated(
                bundleHash,
                4 + presentImages.size,
                statsBytes + downloadedImageBytes + (tierResponse?.bytes?.size ?: 0),
                warning,
            )
        } catch (t: Throwable) {
            return fail(t.message ?: t.javaClass.simpleName)
        }
    }

    private fun buildCatalogText(entries: List<JSONObject>, generatedAt: String): String {
        val lanes = JSONArray()
            .put(JSONObject().put("id", 1).put("name", "EXP Lane"))
            .put(JSONObject().put("id", 2).put("name", "Mid Lane"))
            .put(JSONObject().put("id", 3).put("name", "Roam"))
            .put(JSONObject().put("id", 4).put("name", "Jungle"))
            .put(JSONObject().put("id", 5).put("name", "Gold Lane"))
        val roles = JSONArray()
            .put(JSONObject().put("id", 1).put("name", "Tank"))
            .put(JSONObject().put("id", 2).put("name", "Fighter"))
            .put(JSONObject().put("id", 3).put("name", "Assassin"))
            .put(JSONObject().put("id", 4).put("name", "Mage"))
            .put(JSONObject().put("id", 5).put("name", "Marksman"))
            .put(JSONObject().put("id", 6).put("name", "Support"))
        return JSONObject()
            .put("schema", "mlbb-catalog-v1")
            .put("generatedAt", generatedAt)
            .put(
                "source",
                JSONObject()
                    .put("sourceId", CATALOG_SOURCE.toInt())
                    .put("updatedAt", generatedAt)
                    .put("catalogMax", entries.size),
            )
            .put("lanes", lanes)
            .put("roles", roles)
            .put("heroes", JSONArray(entries))
            .toString()
    }

    private fun buildCell(
        days: Int,
        bracket: Int,
        records: List<LiveRecord>,
        fingerprint: StringBuilder,
    ): JSONObject {
        val heroMap = JSONObject()
        val counterMap = HashMap<Long, Double>(records.size * 10)
        val synergyMap = HashMap<Long, Double>(records.size * 10)
        val writtenHeroes = HashSet<Int>(records.size)
        for (record in records) {
            if (writtenHeroes.add(record.id)) {
                heroMap.put(
                    record.id.toString(),
                    JSONArray().put(record.winRate).put(record.pickRate).put(record.banRate),
                )
            }
            fingerprint.append(days).append('|').append(bracket).append('|')
                .append(record.id).append('|').append(record.campType).append('|')
                .append(record.winRate).append('|').append(record.pickRate).append('|')
                .append(record.banRate).append('\n')
            if (record.campType == 0) {
                for ((other, delta) in record.subHero) {
                    if (delta > 0) addCounter(counterMap, record.id, other, delta)
                }
                for ((other, delta) in record.subHeroLast) {
                    if (delta < 0) addCounter(counterMap, other, record.id, -delta)
                }
            } else {
                for ((other, delta) in record.subHero) {
                    if (delta > 0) addSynergy(synergyMap, record.id, other, delta)
                }
                for ((other, delta) in record.subHeroLast) {
                    if (delta < 0) addSynergy(synergyMap, record.id, other, delta)
                }
            }
        }
        val counters = edgesJson(counterMap, 'c', fingerprint)
        val synergy = edgesJson(synergyMap, 's', fingerprint)
        return JSONObject()
            .put("heroes", heroMap)
            .put("counters", counters)
            .put("synergy", synergy)
    }

    private fun edgesJson(edges: Map<Long, Double>, tag: Char, fingerprint: StringBuilder): JSONArray {
        val out = JSONArray()
        for ((key, value) in edges.entries.sortedBy { it.key }) {
            val a = (key / 1000L).toInt()
            val b = (key % 1000L).toInt()
            val rounded = round2(value)
            out.put(JSONArray().put(a).put(b).put(rounded))
            fingerprint.append(tag).append(a).append(',').append(b).append('=').append(rounded).append('\n')
        }
        return out
    }

    private fun buildStats(
        old: JSONObject,
        generatedAt: String,
        periodsObj: JSONObject,
        records: Int,
        counterEdges: Int,
        synergyEdges: Int,
    ): String {
        val source = JSONObject()
        source.put("brackets", JSONArray(BRACKETS))
        source.put("matchTypes", JSONArray(listOf(0, 1)))
        source.put("periods", JSONArray(SOURCES.keys.toList()))
        source.put("records", records)
        source.put("counterEdges", counterEdges)
        source.put("synergyEdges", synergyEdges)
        val official = JSONObject()
        for ((days, id) in SOURCES) official.put(days.toString(), id)
        source.put("official", official)
        val root = JSONObject()
        root.put("schema", old.optString("schema", "mlbb-stats-v1"))
        root.put("generatedAt", generatedAt)
        root.put("source", source)
        root.put("periods", periodsObj)
        return root.toString()
    }

    private fun buildVersion(
        old: JSONObject,
        bundleHash: String,
        generatedAt: String,
        heroes: Int,
        images: Int,
        counterEdges: Int,
        synergyEdges: Int,
        fileHashes: Map<String, String>,
    ): String {
        val counts = JSONObject()
        counts.put("heroes", heroes)
        counts.put("periods", SOURCES.size)
        counts.put("brackets", BRACKETS.size)
        counts.put("counterEdges", counterEdges)
        counts.put("synergyEdges", synergyEdges)
        counts.put("images", images)
        val files = JSONObject()
        for ((name, hash) in fileHashes) files.put(name, hash.take(16))
        val root = JSONObject()
        root.put("schema", old.optString("schema", "mlbb-app-version-v1"))
        root.put("bundleHash", bundleHash)
        root.put("generatedAt", generatedAt)
        root.put("counts", counts)
        root.put("files", files)
        return root.toString()
    }

    



    private fun addCounter(edges: HashMap<Long, Double>, a: Int, b: Int, value: Double) {
        if (a == b || a <= 0 || b <= 0 || value == 0.0) return
        val key = a.toLong() * 1000L + b.toLong()
        val reverseKey = b.toLong() * 1000L + a.toLong()
        val previous = edges[key]
        if (previous != null && abs(previous) >= abs(value)) return
        val reverse = edges[reverseKey]
        if (reverse != null) {
            if (abs(reverse) > abs(value)) return
            edges.remove(reverseKey)
        }
        edges[key] = value
    }

    
    private fun addSynergy(edges: HashMap<Long, Double>, a: Int, b: Int, value: Double) {
        if (a == b || a <= 0 || b <= 0 || value == 0.0) return
        val lo = min(a, b)
        val hi = max(a, b)
        val key = lo.toLong() * 1000L + hi.toLong()
        val previous = edges[key]
        if (previous == null || abs(value) > abs(previous)) edges[key] = value
    }

    private fun parseValidators(text: String): HashMap<String, ImageValidator> {
        val out = HashMap<String, ImageValidator>()
        if (text.isBlank()) return out
        val root = runCatching { JSONObject(text) }.getOrNull() ?: return out
        for (key in root.keys()) {
            val obj = root.optJSONObject(key) ?: continue
            val etag = obj.optString("etag", "").takeIf { it.isNotBlank() }
            val lastModified = obj.optString("lastModified", "").takeIf { it.isNotBlank() }
            if (etag != null || lastModified != null) out[key] = ImageValidator(etag, lastModified)
        }
        return out
    }

    private fun serializeValidators(validators: Map<String, ImageValidator>): String {
        val root = JSONObject()
        for ((url, v) in validators.toSortedMap()) {
            val obj = JSONObject()
            v.etag?.let { obj.put("etag", it) }
            v.lastModified?.let { obj.put("lastModified", it) }
            root.put(url, obj)
        }
        return root.toString()
    }

    private fun canonical(v: Any?): String = when (v) {
        is JSONObject -> {
            val keys = v.keys().asSequence().toList().sorted()
            keys.joinToString(",", "{", "}") { k ->
                JSONObject.quote(k) + ":" + canonical(v.opt(k))
            }
        }
        is JSONArray -> (0 until v.length()).joinToString(",", "[", "]") { canonical(v.opt(it)) }
        is String -> JSONObject.quote(v)
        is Number, is Boolean -> v.toString()
        null, JSONObject.NULL -> "null"
        else -> JSONObject.quote(v.toString())
    }

    private fun validate(
        staging: File,
        catalogIds: Set<Int>,
        expectedHash: String,
        allowedMissing: Set<String>,
    ): String? {
        if (!BundleRepository.requiredFiles.all {
                File(staging, it).isFile && File(staging, it).length() > 0
            }
        ) {
            return "candidate pack is incomplete"
        }
        val catalog = runCatching {
            JSONObject(File(staging, "catalog.json").readText(Charsets.UTF_8))
        }.getOrNull() ?: return "catalog.json is invalid"
        val heroes = catalog.optJSONArray("heroes") ?: return "catalog.json has no heroes"
        if (heroes.length() == 0) return "catalog.json has no heroes"
        val ids = HashSet<Int>()
        for (i in 0 until heroes.length()) {
            val h = heroes.optJSONObject(i) ?: return "catalog hero entry is invalid"
            val id = h.optInt("id", -1)
            if (id <= 0 || !ids.add(id)) return "catalog has duplicate or invalid hero id"
            val images = h.optJSONObject("images") ?: return "hero $id has no images"
            for (kind in listOf("head", "card")) {
                val path = images.optString(kind, "").trim()
                if (path.isBlank()) return "hero $id has no $kind image"
                if (!BundleUpdater.isSafePackPath(path)) return "hero $id has unsafe image path"
                val file = File(staging, path)
                if (!(file.isFile && file.length() > 0) && path !in allowedMissing) {
                    return "hero $id is missing $kind image"
                }
            }
        }
        if (ids != catalogIds) return "catalog ids changed during build"
        val tierText = runCatching { File(staging, "tierlist.json").readText() }.getOrNull()
            ?: return "tierlist.json unreadable"
        BundleRepository.validateTierList(tierText, catalogIds)?.let { return "tierlist.json: $it" }
        val stats = runCatching {
            JSONObject(File(staging, "stats.json").readText(Charsets.UTF_8))
        }.getOrNull() ?: return "stats.json is invalid"
        val periods = stats.optJSONObject("periods") ?: return "stats.json has no periods"
        for (days in SOURCES.keys) {
            val brackets = periods.optJSONObject(days.toString())?.optJSONObject("brackets")
                ?: return "stats.json is missing $days days"
            var heroCount = 0
            for (bracket in BRACKETS) {
                val cell = brackets.optJSONObject(bracket.toString()) ?: continue
                heroCount += cell.optJSONObject("heroes")?.length() ?: 0
            }
            if (heroCount < catalogIds.size) return "stats.json has too few heroes for $days days"
        }
        val version = runCatching {
            JSONObject(File(staging, "version.json").readText(Charsets.UTF_8))
        }.getOrNull() ?: return "version.json is invalid"
        val hash = version.optString("bundleHash", "")
        if (hash.isBlank()) return "version.json has no bundleHash"
        if (hash != expectedHash) return "version.json hash mismatch"
        return null
    }

    private fun fetchCatalogRecords(): List<JSONObject> {
        val out = ArrayList<JSONObject>()
        var page = 1
        var fetched = 0
        var total = -1
        while (page <= MAX_PAGES) {
            val body = JSONObject()
                .put("pageIndex", page)
                .put("pageSize", PAGE_SIZE)
            val response = postJson("$API_ROOT/$CATALOG_SOURCE", body.toString())
            val root = JSONObject(String(response.bytes, Charsets.UTF_8))
            val data = root.optJSONObject("data") ?: break
            total = data.optInt("total", -1)
            val records = data.optJSONArray("records") ?: break
            if (records.length() == 0) break
            for (i in 0 until records.length()) {
                records.optJSONObject(i)?.let { out += it }
            }
            fetched += records.length()
            page++
            if (total > 0 && fetched >= total) break
            if (total <= 0 && records.length() < PAGE_SIZE) break
        }
        return out
    }

    private fun fetchPeriod(source: String): LivePeriod {
        val byBracket = HashMap<Int, MutableList<LiveRecord>>()
        var page = 1
        var fetched = 0
        var total = -1
        var bytes = 0L
        var updatedAt = 0L
        while (page <= MAX_PAGES) {
            val body = JSONObject()
            body.put("pageIndex", page)
            body.put("pageSize", PAGE_SIZE)
            val filters = JSONArray()
            filters.put(
                JSONObject()
                    .put("field", "bigrank")
                    .put("operator", "in")
                    .put("value", JSONArray(BRACKETS)),
            )
            body.put("filters", filters)
            body.put(
                "fields",
                JSONArray(
                    listOf(
                        "_updatedAt",
                        "bigrank",
                        "camp_type",
                        "match_type",
                        "main_heroid",
                        "main_hero_win_rate",
                        "main_hero_appearance_rate",
                        "main_hero_ban_rate",
                        "sub_hero.heroid",
                        "sub_hero.increase_win_rate",
                        "sub_hero_last.heroid",
                        "sub_hero_last.increase_win_rate",
                    ),
                ),
            )
            val response = postJson("$API_ROOT/$source", body.toString())
            bytes += response.bytes.size
            val root = JSONObject(String(response.bytes, Charsets.UTF_8))
            val data = root.optJSONObject("data") ?: break
            total = data.optInt("total", -1)
            val records = data.optJSONArray("records") ?: break
            if (records.length() == 0) break
            for (i in 0 until records.length()) {
                val record = records.optJSONObject(i) ?: continue
                updatedAt = maxOf(updatedAt, record.optLong("_updatedAt", 0L))
                val dataObj = record.optJSONObject("data") ?: continue
                val bracket = dataObj.optString("bigrank", "").toIntOrNull() ?: continue
                val live = parseRecord(dataObj) ?: continue
                byBracket.getOrPut(bracket) { ArrayList() }.add(live)
            }
            fetched += records.length()
            page++
            if (total > 0 && fetched >= total) break
            if (total <= 0 && records.length() < PAGE_SIZE) break
        }
        return LivePeriod(byBracket, fetched, bytes, updatedAt)
    }

    private fun parseRecord(data: JSONObject): LiveRecord? {
        val id = data.optInt("main_heroid", -1)
        if (id <= 0) return null
        val win = data.optDouble("main_hero_win_rate", Double.NaN)
        val pick = data.optDouble("main_hero_appearance_rate", Double.NaN)
        val ban = data.optDouble("main_hero_ban_rate", Double.NaN)
        if (!win.isFinite() || !pick.isFinite() || !ban.isFinite()) return null
        return LiveRecord(
            id = id,
            campType = data.optInt("camp_type", 1),
            winRate = win,
            pickRate = pick,
            banRate = ban,
            subHero = pairs(data.optJSONArray("sub_hero")),
            subHeroLast = pairs(data.optJSONArray("sub_hero_last")),
        )
    }

    private fun pairs(array: JSONArray?): List<Pair<Int, Double>> {
        if (array == null || array.length() == 0) return emptyList()
        val out = ArrayList<Pair<Int, Double>>(array.length())
        for (i in 0 until array.length()) {
            val entry = array.optJSONObject(i) ?: continue
            val other = entry.optInt("heroid", -1)
                .takeIf { it > 0 }
                ?: entry.optJSONObject("hero")
                    ?.optJSONObject("data")
                    ?.optInt("heroid", -1)
                ?: -1
            if (other <= 0) continue
            val increase = entry.optDouble("increase_win_rate", Double.NaN)
            if (!increase.isFinite()) continue
            out.add(other to increase * 100.0)
        }
        return out
    }

    private fun getHttp(
        url: String,
        etag: String?,
        lastModified: String?,
        accept: String,
    ): HttpResponse? {
        if (!url.startsWith("https://") && !url.startsWith("http://")) return null
        var current = url
        repeat(6) {
            val conn = (URL(current).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 45_000
                requestMethod = "GET"
                instanceFollowRedirects = true
                setRequestProperty("Accept", accept)
                setRequestProperty("User-Agent", "DraftNIGA-OfficialSync/1.0")
                setRequestProperty("Cache-Control", "no-cache")
                if (!etag.isNullOrBlank()) setRequestProperty("If-None-Match", etag)
                if (!lastModified.isNullOrBlank()) setRequestProperty("If-Modified-Since", lastModified)
            }
            try {
                val code = conn.responseCode
                if (code == HttpURLConnection.HTTP_NOT_MODIFIED) {
                    return HttpResponse(
                        code = code,
                        bytes = ByteArray(0),
                        etag = conn.getHeaderField("ETag"),
                        lastModified = conn.getHeaderField("Last-Modified"),
                    )
                }
                if (code in 300..399) {
                    val location = conn.getHeaderField("Location")
                    if (location.isNullOrBlank()) {
                        return HttpResponse(code, ByteArray(0), conn.getHeaderField("ETag"), conn.getHeaderField("Last-Modified"))
                    }
                    current = if (location.startsWith("http")) {
                        location
                    } else {
                        URL(URL(current), location).toString()
                    }
                    return@repeat
                }
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val body = if (code in 200..299) stream?.use { it.readBytes() } ?: ByteArray(0) else ByteArray(0)
                return HttpResponse(
                    code = code,
                    bytes = body,
                    etag = conn.getHeaderField("ETag"),
                    lastModified = conn.getHeaderField("Last-Modified"),
                )
            } finally {
                conn.disconnect()
            }
        }
        return null
    }

    private object HttpBackend : Backend {
        override fun catalogRecords(): List<JSONObject> = fetchCatalogRecords()
        override fun period(sourceId: String): LivePeriod = fetchPeriod(sourceId)
        override fun image(url: String, etag: String?, lastModified: String?): HttpResponse? =
            runCatching { getHttp(url, etag, lastModified, "image/*,*/*") }.getOrNull()
        override fun tierList(url: String, etag: String?, lastModified: String?): HttpResponse? =
            runCatching { getHttp(url, etag, lastModified, "application/json, text/plain, */*") }.getOrNull()
        override fun now(): Long = System.currentTimeMillis()
    }

    private fun postJson(url: String, body: String): HttpResponse {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 90_000
            requestMethod = "POST"
            doOutput = true
            instanceFollowRedirects = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Accept-Encoding", "identity")
            setRequestProperty("User-Agent", "DraftNIGA-OfficialSync/1.0")
        }
        try {
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val bytes = stream?.use { it.readBytes() } ?: ByteArray(0)
            if (code !in 200..299) error("official feed returned HTTP $code")
            return HttpResponse(code, bytes, conn.getHeaderField("ETag"), conn.getHeaderField("Last-Modified"))
        } finally {
            conn.disconnect()
        }
    }

    private fun round2(value: Double): Double = round(value * 100.0) / 100.0

    private fun iso(ms: Long): String =
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(Date(ms))

    private fun sha256(text: String): String = sha256(text.toByteArray(Charsets.UTF_8))

    private fun sha256(data: ByteArray): String =
        MessageDigest.getInstance("SHA-256")
            .digest(data)
            .joinToString("") { "%02x".format(it) }
}
