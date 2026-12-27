@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.draftniga.app.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import com.draftniga.app.data.Hero
import com.draftniga.app.data.StatsBracket
import com.draftniga.app.data.StatsData
import com.draftniga.app.scoring.Edge
import com.draftniga.app.scoring.EngineConfig
import com.draftniga.app.ui.components.Button
import com.draftniga.app.ui.components.ButtonKind
import com.draftniga.app.ui.components.Delta
import com.draftniga.app.ui.components.Hairline
import com.draftniga.app.ui.components.HeroHead
import com.draftniga.app.ui.components.Icn
import com.draftniga.app.ui.components.IconBtn
import com.draftniga.app.ui.components.Label
import com.draftniga.app.ui.components.LaneCode
import com.draftniga.app.ui.components.LocalBundle
import com.draftniga.app.ui.components.LocalEngine
import com.draftniga.app.ui.components.TextChoice
import com.draftniga.app.ui.components.TierText
import com.draftniga.app.ui.components.bestTierRank
import com.draftniga.app.ui.components.formatScore
import com.draftniga.app.ui.components.formatSigned
import com.draftniga.app.ui.components.tap
import com.draftniga.app.ui.theme.Ink
import com.draftniga.app.ui.theme.Sizes
import com.draftniga.app.ui.theme.Space
import com.draftniga.app.ui.theme.T
import java.util.Locale

@Composable
fun HeroDetailScreen(
    heroId: Int,
    lens: Int?,
    onBack: () -> Unit,
    onOpenHero: (Int) -> Unit,
    onPick: (Int, Int) -> Unit,
) {
    val bundle = LocalBundle.current ?: return
    val engine = LocalEngine.current ?: return
    val hero = bundle.byId[heroId] ?: return
    val model = remember(lens, engine) { engine.model(lens) }
    val frame = model.frameOf(heroId)
    val placements = remember(heroId, lens, model) { model.placementsOf(heroId) }

    val periodChoices = remember(bundle) {
        listOf(7, 15, 30).filter { it in bundle.stats.data.keys }.ifEmpty { listOf(7, 15, 30) }
    }
    var statPeriod by rememberSaveable {
        mutableIntStateOf(if (30 in bundle.stats.data) 30 else periodChoices.maxOrNull() ?: 30)
    }
    var linksOpen by rememberSaveable { mutableStateOf(false) }
    var modelOpen by rememberSaveable { mutableStateOf(false) }
    val statBracket = lens ?: 101

    val counterResult = remember(heroId, statPeriod, statBracket, bundle) {
        resolveEdges(bundle.stats, statBracket, statPeriod) { cell ->
            cell.counters
                .asSequence()
                .filter { it.a == heroId && it.value > 0.0 }
                .sortedByDescending { it.value }
                .take(5)
                .mapNotNull { obs -> bundle.byId[obs.b]?.let { it to officialEdge(obs.a, obs.b, obs.value) } }
                .toList()
        }
    }
    val weakToResult = remember(heroId, statPeriod, statBracket, bundle) {
        resolveEdges(bundle.stats, statBracket, statPeriod) { cell ->
            cell.counters
                .asSequence()
                .filter { it.b == heroId && it.value > 0.0 }
                .sortedByDescending { it.value }
                .take(5)
                .mapNotNull { obs -> bundle.byId[obs.a]?.let { it to officialEdge(obs.a, obs.b, -obs.value) } }
                .toList()
        }
    }
    val synergyResult = remember(heroId, statPeriod, statBracket, bundle) {
        resolveEdges(bundle.stats, statBracket, statPeriod) { cell ->
            cell.synergy
                .asSequence()
                .filter { (it.a == heroId || it.b == heroId) && it.value > 0.0 }
                .sortedByDescending { it.value }
                .take(5)
                .mapNotNull { obs ->
                    val other = if (obs.a == heroId) obs.b else obs.a
                    bundle.byId[other]?.let { it to officialEdge(heroId, other, obs.value) }
                }
                .toList()
        }
    }
    val counters = counterResult.items
    val weakTo = weakToResult.items
    val synergy = synergyResult.items

    val statLine = buildString {
        append("7d ")
        append(frame.wr7?.let { figure(it) } ?: "-")
        append("   30d ")
        append(frame.wr30?.let { figure(it) } ?: "-")
        append("   trend ")
        append(formatSigned(frame.trend))
    }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().widthIn(max = Sizes.maxContentWidth),
            contentPadding = PaddingValues(horizontal = Space.screenH, vertical = Space.s12),
            verticalArrangement = Arrangement.spacedBy(Space.s16),
        ) {
            item(key = "header") {
                Column(Modifier.fillMaxWidth()) {
                    IconBtn(Icn.Back, "Back", onBack)
                    Spacer(Modifier.height(Space.s4))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = hero.name,
                                style = T.display,
                                color = Ink.c.ink,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(Space.s8))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(Space.s8),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TierText(bestTierRank(bundle.tierlist, heroId))
                                hero.laneIds.take(3).forEach { lane ->
                                    LaneCode(lane = lane, pinned = true)
                                }
                            }
                            if (hero.roleIds.isNotEmpty()) {
                                Spacer(Modifier.height(Space.s4))
                                Text(
                                    text = hero.roleIds
                                        .mapNotNull { EngineConfig.ROLE_NAMES[it] }
                                        .joinToString(" / ") { it.lowercase() },
                                    style = T.label,
                                    color = Ink.c.ink3,
                                    maxLines = 1,
                                )
                            }
                        }
                        Spacer(Modifier.width(Space.s12))
                        HeroHead(heroId = heroId, size = Sizes.heroCard, useCard = true)
                    }
                }
            }

            item(key = "stats") {
                Column(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth()) {
                        StatBlock("win", if (frame.hasStats) figure(frame.wr) else "-", Modifier.weight(1f))
                        StatBlock("pick", if (frame.hasStats) figure(frame.pickRate * 100) else "-", Modifier.weight(1f))
                        StatBlock("ban", if (frame.hasStats) figure(frame.banRate * 100) else "-", Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(Space.s12))
                    Text(
                        text = statLine,
                        style = T.numM,
                        color = Ink.c.ink2,
                        maxLines = 1,
                    )
                }
            }

            item(key = "actions") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s8)) {
                    Button(ButtonKind.Outline, "Ally", { onPick(0, heroId) }, Modifier.weight(1f))
                    Button(ButtonKind.Danger, "Enemy", { onPick(1, heroId) }, Modifier.weight(1f))
                    Button(ButtonKind.Outline, "Ban", { onPick(2, heroId) }, Modifier.weight(1f), contentColor = Ink.c.ink3)
                }
            }

            item(key = "official") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Space.s12),
                ) {
                    Label("official")
                    TextChoice(
                        items = periodChoices.map { "${it}d" },
                        selected = "${statPeriod}d",
                        onSelect = { label ->
                            statPeriod = label.dropLast(1).toIntOrNull() ?: statPeriod
                        },
                    )
                    Spacer(Modifier.weight(1f))
                    Label(EngineConfig.bracketLabel(statBracket).lowercase())
                }
            }

            item(key = "tier-by-lane") {
                DetailSection("tier by lane") {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s8)) {
                        EngineConfig.LANE_IDS.forEach { lane ->
                            val placement = placements[lane]
                            Column(Modifier.weight(1f)) {
                                LaneCode(lane = lane, pinned = true)
                                Spacer(Modifier.height(Space.s4))
                                TierText(placement?.tierRank)
                                if (placement != null) {
                                    Spacer(Modifier.height(Space.s4))
                                    Text(
                                        text = formatScore(model.tierPoints(heroId, lane)),
                                        style = T.numM,
                                        color = Ink.c.ink3,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item(key = "counters") {
                DetailSection("counters · ${counterResult.period}d") {
                    EdgeStrip(counters, onOpenHero)
                }
            }

            item(key = "weak-to") {
                DetailSection("weak to · ${weakToResult.period}d") {
                    EdgeStrip(weakTo, onOpenHero)
                }
            }

            item(key = "synergy") {
                DetailSection("synergy · ${synergyResult.period}d") {
                    EdgeStrip(synergy, onOpenHero)
                }
            }

            item(key = "official-links") {
                DetailSection(
                    title = "official links",
                    trailing = {
                        IconBtn(
                            icon = Icn.ChevronDown,
                            desc = if (linksOpen) "Collapse official links" else "Expand official links",
                            onClick = { linksOpen = !linksOpen },
                        )
                    },
                ) {
                    if (linksOpen) {
                        if (hero.counters.isEmpty() && hero.counteredBy.isEmpty() && hero.compatible.isEmpty()) {
                            Text("none", style = T.small, color = Ink.c.ink3)
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(Space.s8)) {
                                if (hero.counters.isNotEmpty()) EditorialRow("counters", hero.counters)
                                if (hero.counteredBy.isNotEmpty()) EditorialRow("careful", hero.counteredBy)
                                if (hero.compatible.isNotEmpty()) EditorialRow("pairs", hero.compatible)
                            }
                        }
                    }
                }
            }

            item(key = "model") {
                DetailSection(
                    title = "model",
                    trailing = {
                        IconBtn(
                            icon = Icn.ChevronDown,
                            desc = if (modelOpen) "Collapse model" else "Expand model",
                            onClick = { modelOpen = !modelOpen },
                        )
                    },
                ) {
                    if (modelOpen) {
                        Column(verticalArrangement = Arrangement.spacedBy(Space.s8)) {
                            ModelLine("u", formatScore(frame.u))
                            ModelLine("r", formatScore(frame.r))
                            ModelLine("adj", formatScore(frame.wrAdj))
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(Space.s8)) }
        }
    }
}

private data class PeriodEdges<T>(val period: Int, val items: List<T>)


private fun <T> resolveEdges(
    stats: StatsData,
    bracket: Int,
    selectedPeriod: Int,
    extract: (StatsBracket) -> List<T>,
): PeriodEdges<T> {
    val order = (listOf(selectedPeriod) + listOf(30, 15, 7)).distinct()
    for (period in order) {
        val cell = stats.data[period]?.brackets?.get(bracket) ?: continue
        val items = extract(cell)
        if (items.isNotEmpty()) return PeriodEdges(period, items)
    }
    return PeriodEdges(selectedPeriod, emptyList())
}

private fun figure(value: Double): String = String.format(Locale.US, "%.1f", value)

@Composable
private fun StatBlock(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(text = value, style = T.numXL, color = Ink.c.ink, maxLines = 1)
        Spacer(Modifier.height(Space.s4))
        Label(label)
    }
}

@Composable
private fun DetailSection(
    title: String,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = Sizes.touch),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Label(title, Modifier.weight(1f))
            trailing?.invoke()
        }
        Hairline()
        Spacer(Modifier.height(Space.s12))
        content()
    }
}

@Composable
private fun EdgeStrip(edges: List<Pair<Hero, Edge>>, onOpen: (Int) -> Unit) {
    if (edges.isEmpty()) {
        Text("none", style = T.small, color = Ink.c.ink3)
        return
    }
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(Space.s12),
    ) {
        edges.take(5).forEach { (hero, edge) ->
            Column(
                modifier = Modifier.width(Sizes.edgeHead).tap { onOpen(hero.id) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                HeroHead(heroId = hero.id, size = Sizes.edgeHead)
                Spacer(Modifier.height(Space.s4))
                Delta(value = edge.value, style = T.numM)
            }
        }
    }
}

@Composable
private fun EditorialRow(label: String, ids: List<Int>) {
    val bundle = LocalBundle.current ?: return
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Label(label, Modifier.width(Sizes.detailLabel))
        Spacer(Modifier.width(Space.s8))
        FlowRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(Space.s12),
            verticalArrangement = Arrangement.spacedBy(Space.s8),
        ) {
            ids.take(6).forEach { id ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    HeroHead(heroId = id, size = Sizes.miniHead)
                    Spacer(Modifier.width(Space.s4))
                    Text(
                        text = bundle.byId[id]?.name ?: "#$id",
                        style = T.small,
                        color = Ink.c.ink2,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun ModelLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Label(label, Modifier.width(Sizes.tierLabel))
        Text(text = value, style = T.numM, color = Ink.c.ink2, maxLines = 1)
    }
}


private fun officialEdge(a: Int, b: Int, value: Double) = Edge(
    a = a,
    b = b,
    value = value,
    sigma = 0.0,
    known = true,
    statValue = value,
    editorialOffset = 0.0,
    source = "official",
    raw = value,
    w = 1.0,
    zeta = 1.0,
    bounds = null,
)
