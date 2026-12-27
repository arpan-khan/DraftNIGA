package com.draftniga.app.overlay

import com.draftniga.app.data.BundleCounts
import com.draftniga.app.data.BundleData
import com.draftniga.app.data.BundleVersion
import com.draftniga.app.data.Hero
import com.draftniga.app.data.StatsData
import com.draftniga.app.data.TierListData
import com.draftniga.app.data.TierListMeta
import com.draftniga.app.data.TierPlacement
import com.draftniga.app.testutil.loadBundle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SlotSearchTest {

    private fun hero(
        id: Int,
        name: String,
        roles: List<Int> = emptyList(),
        lanes: List<Int> = emptyList(),
    ) = Hero(id, name, null, roles, lanes, emptyList(), emptyList(), emptyList(), "", "")

    private fun testBundle(heroes: List<Hero>, ranks: Map<Int, Int>): BundleData {
        val placements = ArrayList<TierPlacement>()
        val byHero = HashMap<Int, Map<Int, TierPlacement>>()
        for (h in heroes) {
            val rank = ranks[h.id] ?: 9
            val placement = TierPlacement(h.id, 1, "T$rank", rank)
            placements += placement
            byHero[h.id] = mapOf(1 to placement)
        }
        val tierlist = TierListData(
            meta = TierListMeta(patch = "", date = "", reviewedAt = "", generatedAt = "", source = "", id = ""),
            tiers = emptyList(),
            lanes = emptyList(),
            placements = placements,
            byHero = byHero,
        )
        val stats = StatsData("", emptyList(), emptyList(), emptyMap(), 0)
        val version = BundleVersion("", "", "", BundleCounts(), emptyMap())
        return BundleData(heroes, heroes.associateBy { it.id }, tierlist, stats, version, "", false)
    }

    @Test
    fun punctuationAndCaseAreIgnored() {
        val bundle = loadBundle()
        assertEquals("X.Borg", matchHeroes(bundle, "xborg", emptySet()).first().name)
        assertEquals("X.Borg", matchHeroes(bundle, "X BORG", emptySet()).first().name)
        assertEquals("Chang'e", matchHeroes(bundle, "change", emptySet()).first().name)
        assertEquals("Chang'e", matchHeroes(bundle, "chang.e", emptySet()).first().name)
    }

    @Test
    fun yiAndZhongFindTheRightHeroes() {
        val bundle = loadBundle()
        val yi = matchHeroes(bundle, "yi", emptySet())
        assertEquals(setOf("Yi Sun-shin", "Yin"), yi.take(2).map { it.name }.toSet())
        assertTrue(yi.any { it.name == "Luo Yi" })
        val zhong = matchHeroes(bundle, "zhong", emptySet())
        assertEquals("Yu Zhong", zhong.first().name)
    }

    @Test
    fun groupsRanksTakenAndRoleLaneOrdering() {
        val bundle = testBundle(
            heroes = listOf(
                hero(1, "Gamma", roles = listOf(1)),
                hero(2, "Gamma X", roles = listOf(1)),
                hero(3, "X Gamma"),
                hero(4, "XGamma"),
                hero(5, "Zeta", roles = listOf(4)),
                hero(6, "Omega", lanes = listOf(4)),
            ),
            ranks = mapOf(1 to 2, 2 to 0, 3 to 0, 4 to 0, 5 to 0, 6 to 0),
        )
        assertEquals(
            listOf("Gamma X", "Gamma", "X Gamma", "XGamma"),
            matchHeroes(bundle, "gamma", emptySet()).map { it.name },
        )
        val withTaken = matchHeroes(bundle, "gamma", setOf(2))
        assertEquals(
            listOf("Gamma", "X Gamma", "XGamma", "Gamma X"),
            withTaken.map { it.name },
        )
        assertFalse(withTaken.last().available)
        assertEquals(listOf("Zeta"), matchHeroes(bundle, "mage", emptySet()).map { it.name })
        assertEquals(listOf("Omega"), matchHeroes(bundle, "jungle", emptySet()).map { it.name })
        assertTrue(matchHeroes(bundle, "zzzz", emptySet()).isEmpty())
    }
}
