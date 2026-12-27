package com.draftniga.app.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

private fun tierJson(): String = JSONObject()
    .put("schema", TierListSource.SCHEMA)
    .put("meta", JSONObject().put("patch", "1.0").put("generatedAt", "2026-01-01T00:00:00.000Z"))
    .put("tiers", JSONArray().put(JSONObject().put("rank", 0).put("name", "BEST")))
    .put(
        "lanes",
        JSONArray().put(
            JSONObject()
                .put("laneId", 1)
                .put("name", "EXP Lane")
                .put(
                    "tiers",
                    JSONArray().put(
                        JSONObject()
                            .put("rank", 0)
                            .put("tier", "BEST")
                            .put(
                                "heroes",
                                JSONArray()
                                    .put(JSONObject().put("heroId", 1).put("name", "Miya"))
                                    .put(JSONObject().put("heroId", 134).put("name", "Dori")),
                            ),
                    ),
                ),
        ),
    )
    .toString()

class OfficialDataUpdaterTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val miyaHead = "https://img.test/miya-head.png"
    private val miyaCard = "https://img.test/miya-card.jpg"
    private val doriHead = "https://img.test/dori-head.png"
    private val doriCard = "https://img.test/dori-card.jpg"

    private fun record(
        id: Int,
        name: String,
        head: String,
        card: String,
        roles: List<Int> = listOf(5),
        lanes: List<Int> = listOf(5),
        counters: List<Int> = emptyList(),
        counteredBy: List<Int> = emptyList(),
        compatible: List<Int> = emptyList(),
    ): JSONObject {
        fun ids(values: List<Int>) = JSONArray().also { arr -> values.forEach { arr.put(JSONObject().put("data", JSONObject().put("sort_id", it.toString()))) } }
        fun laneIds(values: List<Int>) = JSONArray().also { arr -> values.forEach { arr.put(JSONObject().put("data", JSONObject().put("road_sort_id", it.toString()))) } }
        fun targets(values: List<Int>) = JSONArray().also { arr -> values.forEach { arr.put(it) } }
        return JSONObject()
            .put("id", 3_700_000L + id)
            .put(
                "data",
                JSONObject()
                    .put("hero_id", id)
                    .put("head_big", card)
                    .put(
                        "hero",
                        JSONObject().put(
                            "data",
                            JSONObject()
                                .put("name", name)
                                .put("head", head)
                                .put("smallmap", "https://img.test/$id-small.png")
                                .put("sortid", ids(roles))
                                .put("roadsort", laneIds(lanes))
                                .put(
                                    "heroskilllist",
                                    JSONArray().put(JSONObject().put("skilllist", JSONArray().put(JSONObject().put("skillid", 1)))),
                                ),
                        ),
                    )
                    .put(
                        "relation",
                        JSONObject()
                            .put("strong", JSONObject().put("target_hero_id", targets(counters)))
                            .put("weak", JSONObject().put("target_hero_id", targets(counteredBy)))
                            .put("assist", JSONObject().put("target_hero_id", targets(compatible))),
                    ),
            )
    }

    private fun miyaRecord(
        name: String = "Miya",
        head: String = miyaHead,
        card: String = miyaCard,
        roles: List<Int> = listOf(5),
        lanes: List<Int> = listOf(5),
        counters: List<Int> = listOf(3),
    ) = record(1, name, head, card, roles, lanes, counters, listOf(52), listOf(6))

    private fun doriRecord(head: String = doriHead, card: String = doriCard) =
        record(134, "Dori", head, card, listOf(4), listOf(2), listOf(23, 121), listOf(25), listOf(19))

    private class MemorySettings : SyncSettings {
        override var officialFingerprint: String = ""
        override var officialBundleHash: String = ""
        override var officialCheckedAt: Long = 0L
        override var lastSyncError: String = ""
        override var imageValidators: String = ""
        override var imageValidatorsUnsupported: Boolean = false
        override var failedImages: String = ""
        override var tierListUrl: String = "https://tier.test/tierlist.json"
        override var tierListEtag: String? = null
        override var tierListLastModified: String? = null
        override var tierListCheckedAt: Long = 0L
        override var lastSyncAt: Long = 0L
    }

    private class FakeBackend : OfficialDataUpdater.Backend {
        var records: List<JSONObject> = emptyList()
        var failCatalog = false
        var failPeriod = false
        var failTier = false
        var periodUpdatedAt = 1_700_000_000_000L
        var winRate = 0.52
        var imageValidators = true
        var tierRequests = 0
        val imageRequests = ArrayList<Triple<String, String?, String?>>()
        val imageBodies = HashMap<String, ByteArray>()
        val imageEtags = HashMap<String, String>()
        val imageLastModified = HashMap<String, String>()
        val failImageUrls = HashSet<String>()
        private var responseCount = 0

        fun seedImage(url: String, bytes: ByteArray, etag: String = "\"v1\"", lastModified: String = "lm-v1") {
            imageBodies[url] = bytes
            if (imageValidators) {
                imageEtags[url] = etag
                imageLastModified[url] = lastModified
            }
        }

        override fun catalogRecords(): List<JSONObject> {
            if (failCatalog) error("offline: catalog")
            return records
        }

        override fun period(sourceId: String): OfficialDataUpdater.LivePeriod {
            if (failPeriod) error("offline: period")
            val ids = records.mapNotNull { it.optJSONObject("data")?.optInt("hero_id", -1) }.filter { it > 0 }
            val live = ids.sorted().map {
                OfficialDataUpdater.LiveRecord(
                    id = it,
                    campType = 0,
                    winRate = winRate,
                    pickRate = 0.1,
                    banRate = 0.05,
                    subHero = emptyList(),
                    subHeroLast = emptyList(),
                )
            }
            return OfficialDataUpdater.LivePeriod(
                byBracket = mapOf(4 to live),
                records = live.size,
                bytes = 100L,
                updatedAt = periodUpdatedAt,
            )
        }

        override fun image(url: String, etag: String?, lastModified: String?): OfficialDataUpdater.HttpResponse? {
            imageRequests += Triple(url, etag, lastModified)
            if (url in failImageUrls) return OfficialDataUpdater.HttpResponse(500, ByteArray(0), null, null)
            val body = imageBodies[url] ?: return null
            val currentEtag = if (imageValidators) imageEtags[url] else null
            val currentLm = if (imageValidators) imageLastModified[url] else null
            val notModified = (currentEtag != null && etag == currentEtag) ||
                (currentLm != null && lastModified == currentLm)
            if (notModified) {
                return OfficialDataUpdater.HttpResponse(304, ByteArray(0), currentEtag, currentLm)
            }
            responseCount++
            return OfficialDataUpdater.HttpResponse(200, body, currentEtag, currentLm)
        }

        override fun tierList(url: String, etag: String?, lastModified: String?): OfficialDataUpdater.HttpResponse? {
            tierRequests++
            if (failTier) return null
            return OfficialDataUpdater.HttpResponse(200, tierJson().toByteArray(), "\"tier1\"", "lm-tier1")
        }

        override fun now(): Long = 1_700_000_000_500L
    }

    private fun backend(): FakeBackend = FakeBackend().apply {
        seedImage(miyaHead, "miya-head-v1".toByteArray())
        seedImage(miyaCard, "miya-card-v1".toByteArray())
        seedImage(doriHead, "dori-head-v1".toByteArray())
        seedImage(doriCard, "dori-card-v1".toByteArray())
    }

    private fun current(root: File): File = BundleRepository.currentDir(root)

    private fun catalog(root: File): JSONObject =
        JSONObject(File(current(root), "catalog.json").readText(Charsets.UTF_8))

    private fun hero(root: File, id: Int): JSONObject {
        val arr = catalog(root).getJSONArray("heroes")
        for (i in 0 until arr.length()) {
            val h = arr.getJSONObject(i)
            if (h.getInt("id") == id) return h
        }
        error("hero $id missing")
    }

    private fun imagePath(root: File, id: Int, kind: String): String =
        hero(root, id).getJSONObject("images").getString(kind)

    private fun imageFile(root: File, id: Int, kind: String): File =
        File(current(root), imagePath(root, id, kind))

    @Test
    fun emptyInstallBuildsCatalogDownloadsTierAndImages() {
        val root = temp.newFolder("empty")
        val settings = MemorySettings()
        val backend = backend().apply { records = listOf(miyaRecord(), doriRecord()) }

        val outcome = OfficialDataUpdater.updatePack(root, settings, backend)

        assertTrue(outcome is BundleUpdater.Outcome.Updated)
        assertTrue(BundleRepository.hasUpdatedBundle(root))
        val cat = catalog(root)
        assertEquals("mlbb-catalog-v1", cat.getString("schema"))
        assertTrue(cat.has("lanes") && cat.has("roles") && cat.has("source") && cat.has("generatedAt"))
        assertEquals(2, cat.getJSONArray("heroes").length())
        assertEquals(1, backend.tierRequests)
        assertTrue(File(current(root), "tierlist.json").isFile)
        for (id in listOf(1, 134)) {
            for (kind in listOf("head", "card")) {
                assertTrue("hero $id $kind", imageFile(root, id, kind).let { it.isFile && it.length() > 0 })
            }
        }
        assertTrue(settings.failedImages.isBlank())
        assertTrue(settings.officialBundleHash.isNotBlank())
    }

    @Test
    fun offlineFirstLaunchThenRetryLeavesNoHalfPack() {
        val root = temp.newFolder("offline")
        val settings = MemorySettings()
        val backend = backend().apply {
            records = listOf(miyaRecord(), doriRecord())
            failCatalog = true
        }
        val first = OfficialDataUpdater.updatePack(root, settings, backend)
        assertTrue(first is BundleUpdater.Outcome.Failed)
        assertFalse(BundleRepository.hasUpdatedBundle(root))

        backend.failCatalog = false
        val retry = OfficialDataUpdater.updatePack(root, settings, backend)
        assertTrue(retry is BundleUpdater.Outcome.Updated)
        assertTrue(BundleRepository.hasUpdatedBundle(root))
        assertEquals(2, catalog(root).getJSONArray("heroes").length())
    }

    @Test
    fun heroAddedByServerAppearsWithImagesAndExistingImagesSurvive() {
        val root = temp.newFolder("added")
        val settings = MemorySettings()
        val backend = backend().apply { records = listOf(miyaRecord()) }
        assertTrue(OfficialDataUpdater.updatePack(root, settings, backend) is BundleUpdater.Outcome.Updated)
        val miyaHeadPath = imagePath(root, 1, "head")
        val miyaCardPath = imagePath(root, 1, "card")

        backend.records = listOf(miyaRecord(), doriRecord())
        val second = OfficialDataUpdater.updatePack(root, settings, backend)
        assertTrue(second is BundleUpdater.Outcome.Updated)
        assertEquals(2, catalog(root).getJSONArray("heroes").length())
        assertEquals(miyaHeadPath, imagePath(root, 1, "head"))
        assertEquals(miyaCardPath, imagePath(root, 1, "card"))
        assertEquals("miya-head-v1", imageFile(root, 1, "head").readText())
        assertEquals("miya-card-v1", imageFile(root, 1, "card").readText())
        assertEquals("dori-head-v1", imageFile(root, 134, "head").readText())
        assertEquals("dori-card-v1", imageFile(root, 134, "card").readText())
        
        val miyaHeadRequest = backend.imageRequests.last { it.first == miyaHead }
        assertEquals("\"v1\"", miyaHeadRequest.second)
    }

    @Test
    fun existingHeroFieldsAreRefreshed() {
        val root = temp.newFolder("refresh")
        val settings = MemorySettings()
        val backend = backend().apply { records = listOf(miyaRecord()) }
        assertTrue(OfficialDataUpdater.updatePack(root, settings, backend) is BundleUpdater.Outcome.Updated)

        backend.records = listOf(
            miyaRecord(
                name = "Miya Prime",
                roles = listOf(4),
                lanes = listOf(2),
                counters = listOf(134),
            ),
        )
        val outcome = OfficialDataUpdater.updatePack(root, settings, backend)
        assertTrue(outcome is BundleUpdater.Outcome.Updated)
        val miya = hero(root, 1)
        assertEquals("Miya Prime", miya.getString("name"))
        assertEquals(listOf(4), miya.getJSONArray("roles").let { a -> List(a.length()) { a.getInt(it) } })
        assertEquals(listOf(2), miya.getJSONArray("lanes").let { a -> List(a.length()) { a.getInt(it) } })
        assertEquals(listOf(134), miya.getJSONObject("relations").getJSONArray("counters").let { a -> List(a.length()) { a.getInt(it) } })
    }

    @Test
    fun twoUpdatesWithChangedStatsKeepDoriAndAllImages() {
        val root = temp.newFolder("stats")
        val settings = MemorySettings()
        val backend = backend().apply { records = listOf(miyaRecord(), doriRecord()) }
        assertTrue(OfficialDataUpdater.updatePack(root, settings, backend) is BundleUpdater.Outcome.Updated)

        backend.winRate = 0.57
        backend.periodUpdatedAt += 60_000L
        val second = OfficialDataUpdater.updatePack(root, settings, backend)
        assertTrue(second is BundleUpdater.Outcome.Updated)
        for (id in listOf(1, 134)) {
            for (kind in listOf("head", "card")) {
                val file = imageFile(root, id, kind)
                assertTrue("$id $kind kept", file.isFile && file.length() > 0)
                val owner = if (id == 1) "miya" else "dori"
                assertEquals("$owner-$kind-v1", file.readText())
            }
        }
    }

    @Test
    fun failedDownloadKeepsOldPackLive() {
        val root = temp.newFolder("oldpack")
        val settings = MemorySettings()
        val backend = backend().apply { records = listOf(miyaRecord(), doriRecord()) }
        assertTrue(OfficialDataUpdater.updatePack(root, settings, backend) is BundleUpdater.Outcome.Updated)
        val oldHash = settings.officialBundleHash
        val oldStats = File(current(root), "stats.json").readText()
        val oldCatalog = File(current(root), "catalog.json").readText()

        backend.failPeriod = true
        val failed = OfficialDataUpdater.updatePack(root, settings, backend)
        assertTrue(failed is BundleUpdater.Outcome.Failed)
        assertEquals(oldHash, settings.officialBundleHash)
        assertEquals(oldStats, File(current(root), "stats.json").readText())
        assertEquals(oldCatalog, File(current(root), "catalog.json").readText())
        assertTrue(BundleRepository.hasUpdatedBundle(root))
    }

    @Test
    fun changedImageUrlDownloadsNewFileAndFailedNewUrlKeepsOldUntilRetry() {
        val root = temp.newFolder("url")
        val settings = MemorySettings()
        val backend = backend().apply { records = listOf(miyaRecord(), doriRecord()) }
        assertTrue(OfficialDataUpdater.updatePack(root, settings, backend) is BundleUpdater.Outcome.Updated)
        val oldCardPath = imagePath(root, 1, "card")

        val newUrl = "https://img.test/miya-card-v2.jpg"
        backend.seedImage(newUrl, "miya-card-v2".toByteArray(), "\"v2\"", "lm-v2")
        backend.failImageUrls += newUrl
        backend.records = listOf(miyaRecord(card = newUrl), doriRecord())
        val failedNew = OfficialDataUpdater.updatePack(root, settings, backend)
        assertTrue(failedNew is BundleUpdater.Outcome.Updated)
        val failedUpdate = failedNew as BundleUpdater.Outcome.Updated
        assertTrue(failedUpdate.warning?.contains("Miya") == true)
        assertEquals(oldCardPath, imagePath(root, 1, "card"))
        assertEquals("miya-card-v1", imageFile(root, 1, "card").readText())
        assertTrue(settings.failedImages.contains("Miya"))
        assertEquals(newUrl, hero(root, 1).getJSONObject("images").getJSONObject("sources").getString("card"))

        backend.failImageUrls.remove(newUrl)
        val retried = OfficialDataUpdater.updatePack(root, settings, backend)
        assertTrue(retried is BundleUpdater.Outcome.Updated)
        val retriedUpdate = retried as BundleUpdater.Outcome.Updated
        assertEquals(null, retriedUpdate.warning)
        assertEquals("miya-card-v2", imageFile(root, 1, "card").readText())
        assertTrue(settings.failedImages.isBlank())

        val thirdUrl = "https://img.test/miya-card-v3.jpg"
        backend.seedImage(thirdUrl, "miya-card-v3".toByteArray(), "\"v3\"", "lm-v3")
        backend.records = listOf(miyaRecord(card = thirdUrl), doriRecord())
        val changed = OfficialDataUpdater.updatePack(root, settings, backend)
        assertTrue(changed is BundleUpdater.Outcome.Updated)
        assertNotEquals(oldCardPath, imagePath(root, 1, "card"))
        assertEquals("miya-card-v3", imageFile(root, 1, "card").readText())
    }

    @Test
    fun replacedImageAtSameUrlWithUnchangedStatsUpdatesAndThenReturns304() {
        val root = temp.newFolder("replace")
        val settings = MemorySettings()
        val backend = backend().apply { records = listOf(miyaRecord(), doriRecord()) }
        assertTrue(OfficialDataUpdater.updatePack(root, settings, backend) is BundleUpdater.Outcome.Updated)
        val path = imagePath(root, 1, "head")
        assertEquals("miya-head-v1", imageFile(root, 1, "head").readText())

        backend.seedImage(miyaHead, "miya-head-v2".toByteArray(), "\"v2\"", "lm-v2")
        val replaced = OfficialDataUpdater.updatePack(root, settings, backend)
        assertTrue(replaced is BundleUpdater.Outcome.Updated)
        assertEquals("miya-head-v2", imageFile(root, 1, "head").readText())
        assertEquals(path, imagePath(root, 1, "head"))
        val request = backend.imageRequests.last { it.first == miyaHead }
        assertEquals("\"v1\"", request.second)
        assertEquals("lm-v1", request.third)

        val currentHash = settings.officialBundleHash
        val unchanged = OfficialDataUpdater.updatePack(root, settings, backend)
        assertTrue(unchanged is BundleUpdater.Outcome.UpToDate)
        assertEquals(currentHash, (unchanged as BundleUpdater.Outcome.UpToDate).hash)
        val lastRequest = backend.imageRequests.last { it.first == miyaHead }
        assertEquals("\"v2\"", lastRequest.second)
        assertEquals("lm-v2", lastRequest.third)
    }

    @Test
    fun forceImagesDownloadsAgainWhenServerSupportsConditionalRequests() {
        val root = temp.newFolder("force")
        val settings = MemorySettings()
        val backend = backend().apply { records = listOf(miyaRecord()) }
        assertTrue(OfficialDataUpdater.updatePack(root, settings, backend) is BundleUpdater.Outcome.Updated)
        val before = backend.imageRequests.size

        val forced = OfficialDataUpdater.updatePack(root, settings, backend, forceImages = true)
        assertTrue(forced is BundleUpdater.Outcome.UpToDate || forced is BundleUpdater.Outcome.Updated)
        val headRequests = backend.imageRequests.drop(before).filter { it.first == miyaHead }
        assertEquals(1, headRequests.size)
        assertEquals(null, headRequests.single().second)
        assertEquals(null, headRequests.single().third)
    }

    @Test
    fun missingImageInExistingPackIsRepairedOnNextUpdate() {
        val root = temp.newFolder("repair")
        val settings = MemorySettings()
        val backend = backend().apply { records = listOf(miyaRecord(), doriRecord()) }
        assertTrue(OfficialDataUpdater.updatePack(root, settings, backend) is BundleUpdater.Outcome.Updated)
        val card = imageFile(root, 1, "card")
        assertTrue(card.delete())
        assertFalse(card.exists())

        val repaired = OfficialDataUpdater.updatePack(root, settings, backend)
        assertTrue(repaired is BundleUpdater.Outcome.Updated)
        assertTrue(card.isFile)
        assertEquals("miya-card-v1", card.readText())
        
        val request = backend.imageRequests.last { it.first == miyaCard }
        assertEquals(null, request.second)
    }

    @Test
    fun failedImageOnFirstInstallIsReportedAndRetriedWhenStatsStaySame() {
        val root = temp.newFolder("failedimg")
        val settings = MemorySettings()
        val backend = backend().apply {
            records = listOf(miyaRecord(), doriRecord())
            failImageUrls += doriCard
        }
        val first = OfficialDataUpdater.updatePack(root, settings, backend)
        assertTrue(first is BundleUpdater.Outcome.Updated)
        val firstUpdate = first as BundleUpdater.Outcome.Updated
        assertTrue(firstUpdate.warning?.contains("Dori") == true)
        assertTrue(settings.failedImages.contains("Dori"))
        assertTrue(BundleRepository.hasUpdatedBundle(root))
        assertTrue(imageFile(root, 134, "head").isFile)
        assertFalse(imageFile(root, 134, "card").exists())

        backend.failImageUrls.clear()
        val retried = OfficialDataUpdater.updatePack(root, settings, backend)
        assertTrue(retried is BundleUpdater.Outcome.Updated)
        val retriedUpdate = retried as BundleUpdater.Outcome.Updated
        assertEquals(null, retriedUpdate.warning)
        assertTrue(settings.failedImages.isBlank())
        assertTrue(imageFile(root, 134, "card").isFile)
        assertEquals("dori-card-v1", imageFile(root, 134, "card").readText())
    }
}
