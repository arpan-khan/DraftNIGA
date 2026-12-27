package com.draftniga.app.overlay

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.draftniga.app.data.BundleData
import com.draftniga.app.data.Hero
import com.draftniga.app.draft.DraftState
import com.draftniga.app.scoring.DraftAnalysis
import com.draftniga.app.scoring.EngineConfig
import com.draftniga.app.scoring.LensModel
import com.draftniga.app.ui.components.Button
import com.draftniga.app.ui.components.ButtonKind
import com.draftniga.app.ui.components.Field
import com.draftniga.app.ui.components.Hairline
import com.draftniga.app.ui.components.HeroHead
import com.draftniga.app.ui.components.Icn
import com.draftniga.app.ui.components.IconBtn
import com.draftniga.app.ui.components.Label
import com.draftniga.app.ui.components.tap
import com.draftniga.app.ui.theme.Ink
import com.draftniga.app.ui.theme.Sizes
import com.draftniga.app.ui.theme.Space
import com.draftniga.app.ui.theme.T
import java.util.Locale

internal data class SlotTarget(val side: AddTarget, val slot: Int)

internal data class HeroMatch(
    val heroId: Int,
    val name: String,
    val available: Boolean,
)

private data class SlotEntry(
    val heroId: Int,
    val name: String,
    val lane: Int?,
    val available: Boolean,
)

private fun normalizeSearchText(value: String): String {
    val out = StringBuilder(value.length)
    for (ch in value.lowercase(Locale.ROOT)) {
        if (ch.isLetterOrDigit()) out.append(ch)
    }
    return out.toString()
}

private fun searchWords(value: String): List<String> {
    val out = ArrayList<String>()
    val word = StringBuilder()
    for (ch in value.lowercase(Locale.ROOT)) {
        if (ch.isLetterOrDigit()) {
            word.append(ch)
        } else if (word.isNotEmpty()) {
            out += word.toString()
            word.clear()
        }
    }
    if (word.isNotEmpty()) out += word.toString()
    return out
}









internal fun matchHeroes(
    bundle: BundleData,
    query: String,
    taken: Set<Int>,
): List<HeroMatch> {
    val q = normalizeSearchText(query)
    if (q.isEmpty()) return emptyList()
    data class Ranked(val hero: Hero, val group: Int, val available: Boolean)

    val ranked = bundle.heroes.mapNotNull { hero ->
        val name = normalizeSearchText(hero.name)
        val group = when {
            name.startsWith(q) -> 0
            searchWords(hero.name).drop(1).any { it.startsWith(q) } -> 1
            name.contains(q) -> 2
            hero.roleIds.any { normalizeSearchText(EngineConfig.ROLE_NAMES[it] ?: "").contains(q) } ||
                hero.laneIds.any { normalizeSearchText(EngineConfig.LANE_NAMES[it] ?: "").contains(q) } -> 3
            else -> -1
        }
        if (group < 0) null else Ranked(hero, group, hero.id !in taken)
    }
    return ranked
        .sortedWith(
            compareBy<Ranked> { if (it.available) 0 else 1 }
                .thenBy { it.group }
                .thenBy { bundle.tierlist.bestRank(it.hero.id) ?: Int.MAX_VALUE }
                .thenBy { it.hero.name.lowercase(Locale.ROOT) },
        )
        .map { HeroMatch(it.hero.id, it.hero.name, it.available) }
}

@Composable
internal fun SlotSearch(
    bundle: BundleData,
    model: LensModel,
    state: DraftState,
    analysis: DraftAnalysis?,
    target: SlotTarget,
    query: String,
    onQuery: (String) -> Unit,
    browseAll: Boolean,
    onBrowseAll: () -> Unit,
    laneFilter: Int?,
    onLaneFilter: (Int?) -> Unit,
    availableOnly: Boolean,
    onAvailableOnly: (Boolean) -> Unit,
    onPick: (Int, Int?) -> Unit,
    onInspect: (Int) -> Unit,
    onClose: () -> Unit,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val taken = state.pickedIds + state.bannedIds
    val slotLabel = "${target.side.label} ${target.slot + 1}"

    val entries = remember(query, analysis, target, taken, bundle) {
        if (query.isEmpty()) {
            when (target.side) {
                AddTarget.ALLY -> analysis?.suggestions.orEmpty()
                    .distinctBy { it.heroId }
                    .map { SlotEntry(it.heroId, it.name, it.lane, it.heroId !in taken) }
                AddTarget.BAN -> analysis?.bans.orEmpty()
                    .map { SlotEntry(it.heroId, it.name, null, it.heroId !in taken) }
                AddTarget.ENEMY -> bundle.heroes.asSequence()
                    .filter { it.id !in taken }
                    .sortedWith(compareBy<Hero> { bundle.tierlist.bestRank(it.id) ?: Int.MAX_VALUE }.thenBy { it.name })
                    .map { SlotEntry(it.id, it.name, null, true) }
                    .toList()
            }
        } else {
            matchHeroes(bundle, query, taken).map { SlotEntry(it.heroId, it.name, null, it.available) }
        }
    }

    fun suggestedLane(heroId: Int): Int? =
        if (target.side == AddTarget.ALLY) {
            analysis?.suggestions?.firstOrNull { it.heroId == heroId }?.lane
        } else {
            null
        }

    fun pick(heroId: Int, lane: Int? = null) {
        keyboard?.hide()
        onPick(heroId, lane ?: suggestedLane(heroId))
    }

    if (browseAll) {
        Box(Modifier.fillMaxSize().background(Ink.c.surface)) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = Sizes.touch)
                        .padding(horizontal = Space.overlay),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(text = slotLabel, style = T.nameS, color = Ink.c.ink, maxLines = 1)
                    Spacer(Modifier.weight(1f))
                    IconBtn(
                        icon = Icn.Close,
                        desc = "Close search",
                        onClick = {
                            keyboard?.hide()
                            onClose()
                        },
                    )
                }
                HeroGridBrowser(
                    bundle = bundle,
                    model = model,
                    state = state,
                    query = query,
                    onQuery = onQuery,
                    laneFilter = laneFilter,
                    onLaneFilter = onLaneFilter,
                    availableOnly = availableOnly,
                    onAvailableOnly = onAvailableOnly,
                    onPickHero = { heroId -> pick(heroId) },
                    onInspect = { heroId ->
                        keyboard?.hide()
                        onInspect(heroId)
                    },
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    tapTakenInspects = false,
                )
            }
        }
        return
    }

    Box(Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) { detectTapGestures { } },
        )
        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .background(Ink.c.surface),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = Sizes.touch)
                    .padding(horizontal = Space.overlay),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.s8),
            ) {
                Text(text = slotLabel, style = T.nameS, color = Ink.c.ink, maxLines = 1)
                Field(
                    value = query,
                    onValueChange = onQuery,
                    hint = "Search",
                    modifier = Modifier.weight(1f),
                    leadingIcon = Icn.Search,
                    autoFocus = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (query.isNotEmpty()) {
                                entries.firstOrNull { it.available }?.let { pick(it.heroId, it.lane) }
                            }
                            keyboard?.hide()
                        },
                    ),
                )
                Button(
                    kind = ButtonKind.Text,
                    text = "browse all",
                    onClick = {
                        keyboard?.hide()
                        onBrowseAll()
                    },
                    compact = true,
                )
                IconBtn(
                    icon = Icn.Close,
                    desc = "Close search",
                    onClick = {
                        keyboard?.hide()
                        onClose()
                    },
                )
            }
            val listState = rememberLazyListState()
            LaunchedEffect(query, entries.isNotEmpty()) {
                if (entries.isNotEmpty()) runCatching { listState.scrollToItem(0) }
            }
            if (entries.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = Sizes.slotSearchRow)
                        .padding(horizontal = Space.overlay),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Label("no hero found")
                }
            } else {
                LazyRow(
                    state = listState,
                    modifier = Modifier.fillMaxWidth().heightIn(min = Sizes.slotSearchRow),
                    contentPadding = PaddingValues(horizontal = Space.overlay, vertical = Space.s4),
                    horizontalArrangement = Arrangement.spacedBy(Space.s4),
                ) {
                    items(entries, key = { it.heroId }) { entry ->
                        SlotSearchHero(
                            entry = entry,
                            onTap = { pick(entry.heroId, entry.lane) },
                            onLongPress = {
                                keyboard?.hide()
                                onInspect(entry.heroId)
                            },
                        )
                    }
                }
            }
            Hairline()
        }
    }
}

@Composable
private fun SlotSearchHero(
    entry: SlotEntry,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
) {
    Column(
        modifier = Modifier
            .width(Sizes.slotSearchTile)
            .semantics {
                contentDescription = if (entry.available) "${entry.name}, add" else "${entry.name}, in draft"
                role = Role.Button
            }
            .pointerInput(entry.heroId, entry.available) {
                detectTapGestures(
                    onTap = { if (entry.available) onTap() },
                    onLongPress = { onLongPress() },
                )
            }
            .padding(vertical = Space.s4),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Space.s4),
    ) {
        HeroHead(heroId = entry.heroId, size = Sizes.rowHead, dim = !entry.available)
        Text(
            text = entry.name,
            style = T.label,
            color = if (entry.available) Ink.c.ink else Ink.c.ink3,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
