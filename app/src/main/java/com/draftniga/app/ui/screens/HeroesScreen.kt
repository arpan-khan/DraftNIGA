@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.draftniga.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.draftniga.app.data.BundleData
import com.draftniga.app.data.Hero
import com.draftniga.app.data.HeroStats
import com.draftniga.app.data.TierListData
import com.draftniga.app.data.TierRow
import com.draftniga.app.scoring.EngineConfig
import com.draftniga.app.scoring.Frame
import com.draftniga.app.ui.components.EmptyState
import com.draftniga.app.ui.components.Field
import com.draftniga.app.ui.components.Hairline
import com.draftniga.app.ui.components.HeroHead
import com.draftniga.app.ui.components.Icn
import com.draftniga.app.ui.components.IconBtn
import com.draftniga.app.ui.components.Label
import com.draftniga.app.ui.components.LensPicker
import com.draftniga.app.ui.components.LocalBundle
import com.draftniga.app.ui.components.LocalEngine
import com.draftniga.app.ui.components.LocalPrefs
import com.draftniga.app.ui.components.TextChoice
import com.draftniga.app.ui.components.TextTabs
import com.draftniga.app.ui.components.TierText
import com.draftniga.app.ui.components.ageLabel
import com.draftniga.app.ui.components.statsAgeDays
import com.draftniga.app.ui.components.tierListAgeDays
import com.draftniga.app.ui.components.bestTierRank
import com.draftniga.app.ui.components.formatSigned
import com.draftniga.app.ui.components.tap
import com.draftniga.app.ui.theme.Corners
import com.draftniga.app.ui.theme.Ink
import com.draftniga.app.ui.theme.Sizes
import com.draftniga.app.ui.theme.Space
import com.draftniga.app.ui.theme.T
import java.util.Locale

private enum class HeroMode(val label: String, val key: String) {
    ALL("all", "all"),
    TIERS("tiers", "tiers"),
    RANK("rank", "rank"),
}

private enum class HeroSort(val label: String) {
    TIER("tier"),
    WIN("win"),
    PICK("pick"),
    BAN("ban"),
    NAME("a-z"),
}

private enum class RankSort(val label: String, val defaultAsc: Boolean) {
    HERO("hero", true),
    WIN("wr", false),
    PICK("pick", false),
    BAN("ban", false),
    TREND("trend", false),
}

internal data class TierRowGroup(val rank: Int, val ids: List<Int>)

internal data class TierLaneGroup(
    val laneId: Int,
    val name: String,
    val rows: List<TierRowGroup>,
)





internal fun buildTierLanes(
    tierlist: TierListData,
    queryIds: Set<Int>?,
    lane: Int?,
    nameOf: (Int) -> String = { "" },
): List<TierLaneGroup> {
    fun idsFor(raw: Collection<Int>): List<Int> = raw
        .filter { queryIds == null || it in queryIds }
        .distinct()
        .sortedBy(nameOf)

    fun rowsFor(rows: List<TierRow>): List<TierRowGroup> = rows
        .sortedBy { it.rank }
        .mapNotNull { row ->
            val ids = idsFor(row.heroIds)
            if (ids.isEmpty()) null else TierRowGroup(row.rank, ids)
        }

    if (lane != null) {
        return tierlist.lanes
            .filter { it.laneId == lane }
            .map { laneData ->
                TierLaneGroup(laneData.laneId, laneData.name, rowsFor(laneData.tiers))
            }
            .filter { it.rows.isNotEmpty() }
    }

    val merged = LinkedHashMap<Int, LinkedHashSet<Int>>()
    tierlist.lanes.sortedBy { it.laneId }.forEach { laneData ->
        laneData.tiers.forEach { row ->
            merged.getOrPut(row.rank) { LinkedHashSet() }.addAll(row.heroIds)
        }
    }
    val rows = merged.entries
        .sortedBy { it.key }
        .mapNotNull { (rank, ids) ->
            val filtered = idsFor(ids)
            if (filtered.isEmpty()) null else TierRowGroup(rank, filtered)
        }
    return if (rows.isEmpty()) {
        emptyList()
    } else {
        listOf(TierLaneGroup(0, "all lanes", rows))
    }
}

private fun matchesHeroQuery(hero: Hero, search: String): Boolean {
    if (search.isBlank()) return true
    return hero.name.lowercase().contains(search) ||
        hero.id.toString() == search ||
        hero.roleIds.any { EngineConfig.ROLE_NAMES[it]?.lowercase()?.contains(search) == true } ||
        hero.laneIds.any { EngineConfig.LANE_NAMES[it]?.lowercase()?.contains(search) == true }
}

private fun initialMode(saved: String?): HeroMode = when (saved) {
    "rank" -> HeroMode.RANK
    "tiers" -> HeroMode.TIERS
    else -> HeroMode.ALL
}

private fun shortLane(lane: Int): String = when (val name = EngineConfig.laneName(lane).lowercase()) {
    "jungle" -> "jg"
    else -> name
}

private fun figure(value: Double): String = String.format(Locale.US, "%.1f", value)

@Composable
fun HeroesScreen(lens: Int?, onLens: (Int?) -> Unit, onOpenHero: (Int) -> Unit) {
    val bundle = LocalBundle.current ?: return
    val engine = LocalEngine.current ?: return
    val prefs = LocalPrefs.current
    val context = LocalContext.current
    val model = remember(lens, engine) { engine.model(lens) }
    val tierlist = bundle.tierlist

    var mode by rememberSaveable { mutableStateOf(initialMode(prefs?.lastMetaView)) }
    var query by rememberSaveable { mutableStateOf("") }
    var lane by rememberSaveable { mutableStateOf<Int?>(null) }
    var sort by rememberSaveable { mutableStateOf(HeroSort.TIER) }
    var rankSort by rememberSaveable { mutableStateOf(RankSort.WIN) }
    var rankAsc by rememberSaveable { mutableStateOf(false) }
    var rankPeriod by rememberSaveable { mutableStateOf(bundle.stats.periods.minOrNull() ?: 7) }

    val search = query.trim().lowercase()
    val filteredHeroes = remember(bundle, search, lane) {
        bundle.heroes.filter { hero ->
            val laneOk = lane == null || hero.laneIds.contains(lane)
            laneOk && matchesHeroQuery(hero, search)
        }
    }
    val allowedIds = remember(filteredHeroes) { filteredHeroes.map { it.id }.toSet() }
    val queryIds = remember(bundle, search) {
        if (search.isBlank()) null else bundle.heroes.filter { matchesHeroQuery(it, search) }.map { it.id }.toSet()
    }

    val sortedHeroes = remember(filteredHeroes, sort, model, tierlist) {
        filteredHeroes.sortedWith(
            when (sort) {
                HeroSort.TIER -> compareBy<Hero> { bestTierRank(tierlist, it.id) ?: 9 }
                    .thenByDescending { model.frameOf(it.id).wrAdj }
                HeroSort.WIN -> compareByDescending { model.frameOf(it.id).wrAdj }
                HeroSort.PICK -> compareByDescending { model.frameOf(it.id).pickRate }
                HeroSort.BAN -> compareByDescending { model.frameOf(it.id).banRate }
                HeroSort.NAME -> compareBy { it.name }
            },
        )
    }

    val tierLanes = remember(bundle, queryIds, tierlist, lane) {
        buildTierLanes(tierlist, queryIds, lane) { id -> bundle.byId[id]?.name ?: "" }
    }

    val bracket = lens ?: 101
    val cell = bundle.stats.data[rankPeriod]?.brackets?.get(bracket)
        ?: bundle.stats.data[rankPeriod]?.brackets?.get(101)
    val rankRows = remember(allowedIds, cell, rankSort, rankAsc, bundle, model) {
        val base = cell?.heroes?.entries?.filter { it.key in allowedIds }.orEmpty()
        val comparator: Comparator<Map.Entry<Int, HeroStats>> = when (rankSort) {
            RankSort.HERO -> compareBy { (bundle.byId[it.key]?.name ?: "#${it.key}").lowercase() }
            RankSort.WIN -> compareBy { it.value.winRate }
            RankSort.PICK -> compareBy { it.value.pickRate }
            RankSort.BAN -> compareBy { it.value.banRate }
            RankSort.TREND -> compareBy { model.frameOf(it.key).trend }
        }
        val ordered = base.sortedWith(comparator)
        if (rankAsc) ordered else ordered.asReversed()
    }

    fun applySort(next: RankSort) {
        if (rankSort == next) {
            rankAsc = !rankAsc
        } else {
            rankSort = next
            rankAsc = next.defaultAsc
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val wide = maxWidth >= Sizes.wideBreakpoint
        Column(Modifier.fillMaxSize().widthIn(max = Sizes.maxContentWidth)) {
            Column(Modifier.fillMaxWidth().padding(horizontal = Space.screenH, vertical = Space.s12)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextTabs(
                        items = HeroMode.entries.map { it.label },
                        selected = mode.label,
                        onSelect = { label ->
                            val next = HeroMode.entries.firstOrNull { it.label == label } ?: HeroMode.ALL
                            mode = next
                            prefs?.lastMetaView = next.key
                        },
                        modifier = Modifier.weight(1f),
                    )
                    LensPicker(lens, onLens)
                }
                Spacer(Modifier.height(Space.s8))
                Field(
                    value = query,
                    onValueChange = { query = it },
                    hint = "Search",
                    modifier = Modifier.fillMaxWidth(),
                    trailing = {
                        if (query.isNotEmpty()) {
                            IconBtn(Icn.Close, "Clear search", { query = "" })
                        }
                    },
                )
                Spacer(Modifier.height(Space.s8))
                TextChoice(
                    items = listOf("all") + EngineConfig.LANE_IDS.map { shortLane(it) },
                    selected = lane?.let { shortLane(it) } ?: "all",
                    onSelect = { label ->
                        lane = if (label == "all") {
                            null
                        } else {
                            EngineConfig.LANE_IDS.firstOrNull { shortLane(it) == label }
                        }
                    },
                )
                Spacer(Modifier.height(Space.s4))
                AgeLine(bundle)
                when (mode) {
                    HeroMode.ALL -> {
                        Spacer(Modifier.height(Space.s8))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f)) {
                                TextChoice(
                                    items = HeroSort.entries.map { it.label },
                                    selected = sort.label,
                                    onSelect = { label ->
                                        sort = HeroSort.entries.firstOrNull { it.label == label } ?: sort
                                    },
                                )
                            }
                            Label("${sortedHeroes.size} of ${bundle.heroes.size}")
                        }
                    }
                    HeroMode.RANK -> {
                        Spacer(Modifier.height(Space.s8))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextChoice(
                                items = bundle.stats.periods.sorted().map { "${it}d" },
                                selected = "${rankPeriod}d",
                                onSelect = { label ->
                                    rankPeriod = label.dropLast(1).toIntOrNull() ?: rankPeriod
                                },
                            )
                            Spacer(Modifier.weight(1f))
                            Label(EngineConfig.bracketLabel(bracket).lowercase())
                        }
                    }
                    HeroMode.TIERS -> {
                        Spacer(Modifier.height(Space.s4))
                        Text(
                            text = "tier list credit: u/hmmsucks on Reddit",
                            style = T.numM,
                            color = Ink.c.accentInk,
                            maxLines = 1,
                            modifier = Modifier
                                .heightIn(min = Sizes.touch)
                                .tap {
                                    runCatching {
                                        context.startActivity(
                                            Intent(
                                                Intent.ACTION_VIEW,
                                                Uri.parse("https://www.reddit.com/user/hmmsucks/"),
                                            ),
                                        )
                                    }
                                }
                                .padding(vertical = Space.s12),
                        )
                    }
                }
            }
            Hairline()
            when (mode) {
                HeroMode.ALL -> {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(if (wide) 4 else 3),
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        contentPadding = PaddingValues(horizontal = Space.screenH, vertical = Space.s12),
                        horizontalArrangement = Arrangement.spacedBy(Space.s12),
                        verticalArrangement = Arrangement.spacedBy(Space.s12),
                    ) {
                        items(sortedHeroes, key = { it.id }) { hero ->
                            HeroGridItem(
                                hero = hero,
                                frame = model.frameOf(hero.id),
                                tier = bestTierRank(tierlist, hero.id),
                                onClick = { onOpenHero(hero.id) },
                            )
                        }
                    }
                }
                HeroMode.TIERS -> {
                    if (tierLanes.isEmpty()) {
                        EmptyState("No heroes match this filter")
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth().weight(1f),
                            contentPadding = PaddingValues(horizontal = Space.screenH, vertical = Space.s8),
                        ) {
                            items(tierLanes, key = { it.laneId }) { laneGroup ->
                                TierLaneBlock(laneGroup, tierlist, onOpenHero)
                            }
                        }
                    }
                }
                HeroMode.RANK -> {
                    if (rankRows.isEmpty()) {
                        EmptyState("No stats for this bracket")
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth().weight(1f),
                            contentPadding = PaddingValues(horizontal = Space.screenH, vertical = Space.s8),
                        ) {
                            item(key = "rank-header") {
                                RankHeader(rankSort, rankAsc, ::applySort)
                            }
                            itemsIndexed(rankRows, key = { _, entry -> entry.key }) { index, entry ->
                                RankRow(
                                    rank = index + 1,
                                    heroId = entry.key,
                                    stats = entry.value,
                                    name = bundle.byId[entry.key]?.name ?: "#${entry.key}",
                                    trend = model.frameOf(entry.key).trend,
                                    onClick = { onOpenHero(entry.key) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AgeLine(bundle: BundleData) {
    val tierAge = tierListAgeDays(bundle.tierlist.meta)
    val statsAge = statsAgeDays(bundle.stats)
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(Space.s12),
    ) {
        Text(
            "patch ${bundle.tierlist.meta.patch.ifBlank { "-" }}",
            style = T.numM,
            color = Ink.c.ink3,
            maxLines = 1,
        )
        Text(
            "tiers ${ageLabel(tierAge)}",
            style = T.numM,
            color = if ((tierAge ?: 99) > 30) Ink.c.amber else Ink.c.ink3,
            maxLines = 1,
        )
        Text(
            "stats ${ageLabel(statsAge)}",
            style = T.numM,
            color = if ((statsAge ?: 99) > 7) Ink.c.amber else Ink.c.ink3,
            maxLines = 1,
        )
        if (bundle.editorialOverride) {
            Text("remote tiers", style = T.numM, color = Ink.c.accentInk, maxLines = 1)
        }
    }
}

@Composable
private fun HeroGridItem(hero: Hero, frame: Frame, tier: Int?, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().tap { onClick() }) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(Modifier.width(Sizes.heroCard).height(Sizes.heroCard)) {
                HeroHead(
                    heroId = hero.id,
                    size = Sizes.heroCard,
                )
                if (tier != null) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(Space.s4)
                            .clip(Corners.r4)
                            .background(Ink.c.bg.copy(alpha = 0.7f))
                            .padding(horizontal = Space.s4, vertical = Space.s4),
                    ) {
                        TierText(tier)
                    }
                }
            }
        }
        Spacer(Modifier.height(Space.s8))
        Text(
            text = hero.name,
            style = T.nameS,
            color = Ink.c.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(Space.s4))
        Text(
            text = if (frame.hasStats) "${figure(frame.wr)}  ${figure(frame.pickRate * 100)}" else "-",
            style = T.numM,
            color = Ink.c.ink2,
            maxLines = 1,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun TierLaneBlock(group: TierLaneGroup, tierlist: TierListData, onOpenHero: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Text(
            text = group.name.lowercase(),
            style = T.name,
            color = Ink.c.ink,
            modifier = Modifier.padding(top = Space.s12, bottom = Space.s4),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        group.rows.forEach { row ->
            Row(Modifier.fillMaxWidth().padding(vertical = Space.s8)) {
                Column(Modifier.width(Sizes.tierLabel)) {
                    Text(
                        text = tierlist.tierName(row.rank).lowercase(),
                        style = T.name,
                        color = if (row.rank == 0) Ink.c.accentInk else Ink.c.ink,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                FlowRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(Space.s8),
                    verticalArrangement = Arrangement.spacedBy(Space.s8),
                ) {
                    row.ids.forEach { id ->
                        HeroHead(
                            heroId = id,
                            size = Sizes.slot,
                            modifier = Modifier.tap { onOpenHero(id) },
                        )
                    }
                }
            }
            Hairline()
        }
    }
}

@Composable
private fun RankHeader(sort: RankSort, ascending: Boolean, onSort: (RankSort) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "#",
                style = T.label,
                color = Ink.c.ink3,
                modifier = Modifier.width(Sizes.rankCol),
                maxLines = 1,
            )
            Spacer(Modifier.width(Sizes.rankHead + Space.s8))
            RankHeaderCell(
                label = RankSort.HERO.label,
                active = sort == RankSort.HERO,
                ascending = ascending,
                modifier = Modifier.weight(1f),
                onClick = { onSort(RankSort.HERO) },
            )
            RankHeaderCell(
                label = RankSort.WIN.label,
                active = sort == RankSort.WIN,
                ascending = ascending,
                modifier = Modifier.width(Sizes.rankFigure),
                alignEnd = true,
                onClick = { onSort(RankSort.WIN) },
            )
            RankHeaderCell(
                label = RankSort.PICK.label,
                active = sort == RankSort.PICK,
                ascending = ascending,
                modifier = Modifier.width(Sizes.rankFigure),
                alignEnd = true,
                onClick = { onSort(RankSort.PICK) },
            )
            RankHeaderCell(
                label = RankSort.BAN.label,
                active = sort == RankSort.BAN,
                ascending = ascending,
                modifier = Modifier.width(Sizes.rankFigure),
                alignEnd = true,
                onClick = { onSort(RankSort.BAN) },
            )
            RankHeaderCell(
                label = RankSort.TREND.label,
                active = sort == RankSort.TREND,
                ascending = ascending,
                modifier = Modifier.width(Sizes.rankFigure),
                alignEnd = true,
                onClick = { onSort(RankSort.TREND) },
            )
        }
        Hairline()
    }
}

@Composable
private fun RankHeaderCell(
    label: String,
    active: Boolean,
    ascending: Boolean,
    modifier: Modifier = Modifier,
    alignEnd: Boolean = false,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .heightIn(min = Sizes.touch)
            .tap { onClick() }
            .padding(horizontal = Space.s4),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start,
    ) {
        Text(
            text = if (active) "$label ${if (ascending) "↑" else "↓"}" else label,
            style = T.label,
            color = if (active) Ink.c.ink else Ink.c.ink3,
            maxLines = 1,
        )
        if (active) {
            Box(
                Modifier
                    .padding(top = Space.s4)
                    .width(Sizes.rankCol)
                    .height(1.dp)
                    .background(Ink.c.accent),
            )
        }
    }
}

@Composable
private fun RankRow(
    rank: Int,
    heroId: Int,
    stats: HeroStats,
    name: String,
    trend: Double,
    onClick: () -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().height(Sizes.tableRow).tap { onClick() },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "$rank",
                style = T.numM,
                color = if (rank <= 3) Ink.c.accentInk else Ink.c.ink3,
                modifier = Modifier.width(Sizes.rankCol),
                maxLines = 1,
            )
            HeroHead(heroId = heroId, size = Sizes.rankHead)
            Spacer(Modifier.width(Space.s8))
            Text(
                text = name,
                style = T.nameS,
                color = Ink.c.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Figure(figure(stats.winRate * 100))
            Figure(figure(stats.pickRate * 100))
            Figure(figure(stats.banRate * 100))
            Text(
                text = formatSigned(trend),
                style = T.numM,
                color = when {
                    trend > 0 -> Ink.c.accentInk
                    trend < 0 -> Ink.c.ember
                    else -> Ink.c.ink3
                },
                textAlign = TextAlign.End,
                maxLines = 1,
                modifier = Modifier.width(Sizes.rankFigure),
            )
        }
        Hairline()
    }
}

@Composable
private fun Figure(text: String) {
    Text(
        text = text,
        style = T.numM,
        color = Ink.c.ink2,
        textAlign = TextAlign.End,
        maxLines = 1,
        modifier = Modifier.width(Sizes.rankFigure),
    )
}
