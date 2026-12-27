package com.draftniga.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.draftniga.app.data.Hero
import com.draftniga.app.scoring.EngineConfig
import com.draftniga.app.ui.theme.Ink
import com.draftniga.app.ui.theme.Sizes
import com.draftniga.app.ui.theme.Space
import com.draftniga.app.ui.theme.T

@Composable
fun HeroPickerDialog(
    title: String,
    onDismiss: () -> Unit,
    onPick: (Int) -> Unit,
    exclude: Set<Int> = emptySet(),
    laneFilter: Int? = null,
) {
    val bundle = LocalBundle.current ?: return
    val tierlist = bundle.tierlist
    var query by remember { mutableStateOf("") }
    var lane by remember { mutableStateOf(laneFilter) }
    val heroes = remember(query, exclude, lane, bundle) {
        val q = query.trim().lowercase()
        bundle.heroes.filter { h ->
            (lane == null || h.laneIds.contains(lane)) &&
                (q.isBlank() || h.name.lowercase().contains(q) || h.id.toString() == q ||
                    h.roleIds.any { EngineConfig.ROLE_NAMES[it]?.lowercase()?.contains(q) == true } ||
                    h.laneIds.any { EngineConfig.LANE_NAMES[it]?.lowercase()?.contains(q) == true })
        }.sortedWith(
            compareBy<Hero> { bestTierRank(tierlist, it.id) ?: 9 }.thenBy { it.name },
        )
    }
    Sheet(
        onDismiss = onDismiss,
        modifier = Modifier.fillMaxHeight(0.9f),
        handle = true,
    ) {
        Column(
            Modifier.fillMaxWidth().fillMaxHeight().padding(horizontal = Space.s16)
                .padding(bottom = Space.s24),
        ) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = Sizes.touch),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Label(title, modifier = Modifier.weight(1f))
                IconBtn(Icn.Close, "Close", onClick = onDismiss)
            }
            Field(
                value = query,
                onValueChange = { query = it },
                hint = "Search",
                modifier = Modifier.fillMaxWidth(),
                autoFocus = true,
            )
            Spacer(Modifier.height(Space.s8))
            val laneItems = listOf("all") + EngineConfig.LANE_IDS.map(::laneChoice)
            TextChoice(
                items = laneItems,
                selected = lane?.let(::laneChoice) ?: "all",
                onSelect = { item ->
                    lane = if (item == "all") {
                        null
                    } else {
                        EngineConfig.LANE_IDS.firstOrNull { laneChoice(it) == item }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(Space.s8))
            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                modifier = Modifier.fillMaxWidth().weight(1f),
                horizontalArrangement = Arrangement.spacedBy(Space.s8),
                verticalArrangement = Arrangement.spacedBy(Space.s12),
            ) {
                items(heroes, key = { it.id }) { hero ->
                    PickerHeroItem(hero, used = hero.id in exclude) { onPick(hero.id) }
                }
            }
        }
    }
}

private fun laneChoice(lane: Int): String = when (val name = EngineConfig.laneName(lane).lowercase()) {
    "jungle" -> "jg"
    else -> name
}

@Composable
private fun PickerHeroItem(hero: Hero, used: Boolean, onClick: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().tap(enabled = !used) { onClick() }.padding(vertical = Space.s4),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        HeroHead(hero.id, Sizes.pickerHead, dim = used)
        Spacer(Modifier.height(Space.s4))
        Text(
            text = hero.name,
            style = T.label,
            color = if (used) Ink.c.ink3 else Ink.c.ink2,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

fun bestTierRank(tierlist: com.draftniga.app.data.TierListData?, heroId: Int): Int? =
    tierlist?.bestRank(heroId)

fun roleLabels(roleIds: List<Int>): String =
    roleIds.mapNotNull { EngineConfig.ROLE_NAMES[it] }.joinToString(" · ")

fun laneLabels(laneIds: List<Int>): String =
    laneIds.mapNotNull { EngineConfig.LANE_NAMES[it] }.joinToString(" · ")
