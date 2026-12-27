package com.draftniga.app.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogSyncTest {
    private val baseCatalog = """
        {"schema":"mlbb-catalog-v1","heroes":[
          {"id":1,"name":"Miya","channelId":2667597,"roles":[5],"lanes":[5],
           "relations":{"counters":[3],"counteredBy":[52],"compatible":[6]},
           "images":{"head":"images/h-old.webp","card":"images/c-old.webp","sources":{}}}
        ]}
    """.trimIndent()

    private fun doriRecord(
        heroName: String = "Dori",
        includeSkills: Boolean = true,
        head: String = "https://akmweb.youngjoygame.com/web/svnres/img/test/homepage_2_2_38_1258_1/100_85508d0fc419b16bc58e9e52db4ff44f.png",
    ): JSONObject {
        val skill = if (includeSkills) {
            """[{"skilllist":[{"skillid":13440,"skillname":"Merry Mark"}]}]"""
        } else {
            "[]"
        }
        val json = """
            {
              "id": 3771457,
              "data": {
                "hero_id": 134,
                "head": "https://akmweb.youngjoygame.com/web/gms/image/0a1667c684bba5429766cdd9c7e537cb.jpg",
                "head_big": "https://akmweb.youngjoygame.com/web/gms/image/5c00cd79a3f6e48bf10802e7b26ce1b8.jpg",
                "hero": {
                  "data": {
                    "name": "$heroName",
                    "head": "$head",
                    "smallmap": "https://akmweb.youngjoygame.com/web/svnres/img/test/homepage_2_2_38_1258_1/100_3807ff51bbe5c55921c0f926447524f1.png",
                    "sortlabel": ["Mage", ""],
                    "sortid": [{"data":{"sort_id":"4"}}, ""],
                    "roadsortlabel": ["Mid Lane", ""],
                    "roadsort": [{"data":{"road_sort_id":"2"}}, ""],
                    "heroskilllist": $skill
                  }
                },
                "relation": {
                  "strong": {"target_hero_id": [23, 121, 52, 0]},
                  "weak": {"target_hero_id": [25, 3, 0]},
                  "assist": {"target_hero_id": [6, 19, 0]}
                }
              }
            }
        """.trimIndent()
        return JSONObject(json)
    }

    @Test
    fun doriRecordMapsToCatalogEntry() {
        val entry = OfficialDataUpdater.remoteCatalogEntry(doriRecord())
        assertNotNull(entry)
        entry!!
        assertEquals(134, entry.getInt("id"))
        assertEquals("Dori", entry.getString("name"))
        assertEquals(3771457L, entry.getLong("channelId"))
        assertEquals(listOf(4), entry.getJSONArray("roles").let { a -> List(a.length()) { a.getInt(it) } })
        assertEquals(listOf(2), entry.getJSONArray("lanes").let { a -> List(a.length()) { a.getInt(it) } })
        val rel = entry.getJSONObject("relations")
        assertEquals(listOf(23, 121, 52), rel.getJSONArray("counters").let { a -> List(a.length()) { a.getInt(it) } })
        assertEquals(listOf(25, 3), rel.getJSONArray("counteredBy").let { a -> List(a.length()) { a.getInt(it) } })
        assertEquals(listOf(6, 19), rel.getJSONArray("compatible").let { a -> List(a.length()) { a.getInt(it) } })
        val imgs = entry.getJSONObject("images")
        assertTrue(imgs.getString("head").startsWith("images/h-"))
        assertTrue(imgs.getString("head").endsWith(".png"))
        assertTrue(imgs.getString("card").startsWith("images/c-"))
        assertTrue(imgs.getString("card").endsWith(".jpg"))
        assertEquals(
            "https://akmweb.youngjoygame.com/web/svnres/img/test/homepage_2_2_38_1258_1/100_85508d0fc419b16bc58e9e52db4ff44f.png",
            imgs.getJSONObject("sources").getString("head"),
        )
    }

    @Test
    fun incompleteAndPlaceholderRecordsAreRejected() {
        assertNull(OfficialDataUpdater.remoteCatalogEntry(doriRecord(includeSkills = false)))
        assertNull(OfficialDataUpdater.remoteCatalogEntry(doriRecord(heroName = "Reserved String")))
        assertNull(OfficialDataUpdater.remoteCatalogEntry(doriRecord(heroName = "Test Swordsman")))
        assertNull(OfficialDataUpdater.remoteCatalogEntry(doriRecord(head = "")))
    }

    @Test
    fun mergeAddsOnlyMissingPublishableHeroesAndTheirImages() {
        val fetched = ArrayList<String>()
        val result = OfficialDataUpdater.mergeRemoteCatalog(
            baseText = baseCatalog,
            records = listOf(doriRecord(), doriRecord(heroName = "Test Hero")),
        ) { url ->
            fetched += url
            ByteArray(32) { 7 }
        }
        assertNotNull(result.text)
        assertEquals(listOf(134), result.added)
        assertEquals(2, fetched.size)
        assertEquals(2, result.images.size)
        val merged = JSONObject(result.text!!)
        val heroes = merged.getJSONArray("heroes")
        assertEquals(2, heroes.length())
        assertEquals(1, heroes.getJSONObject(0).getInt("id"))
        assertEquals(134, heroes.getJSONObject(1).getInt("id"))
        assertEquals("Dori", heroes.getJSONObject(1).getString("name"))
        
        assertTrue(heroes.getJSONObject(0).getJSONObject("images").getString("head").startsWith("images/h-"))
    }

    @Test
    fun mergeRefreshesExistingHeroesAndTheirImages() {
        var calls = 0
        val existingMiya = doriRecord().put(
            "data",
            doriRecord().getJSONObject("data").put("hero_id", 1)
                .put("hero", JSONObject("""{"data":{"name":"Miya","head":"https://x/new_head.png","smallmap":"https://x/new_small.png","sortid":[{"data":{"sort_id":"5"}}],"roadsort":[{"data":{"road_sort_id":"5"}}],"heroskilllist":[{"skilllist":[{}]}]}}""")),
        )
        val result = OfficialDataUpdater.mergeRemoteCatalog(baseCatalog, listOf(existingMiya)) {
            calls++
            ByteArray(4)
        }
        assertNotNull(result.text)
        assertTrue(result.added.isEmpty())
        assertEquals(2, calls)
        assertEquals(2, result.images.size)
        val heroes = JSONObject(result.text!!).getJSONArray("heroes")
        assertEquals(1, heroes.length())
        val miya = heroes.getJSONObject(0)
        assertEquals("Miya", miya.getString("name"))
        assertTrue(miya.getJSONObject("images").getString("head").endsWith(".png"))
        assertEquals("https://x/new_head.png", miya.getJSONObject("images").getJSONObject("sources").getString("head"))
    }
}
