@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.draftniga.app.ui.screens

import android.content.Intent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.draftniga.app.draft.DraftState
import com.draftniga.app.draft.DraftStore
import com.draftniga.app.draft.Phase
import com.draftniga.app.scoring.BanCandidate
import com.draftniga.app.scoring.CompResult
import com.draftniga.app.scoring.DraftAnalysis
import com.draftniga.app.scoring.EngineConfig
import com.draftniga.app.scoring.LensModel
import com.draftniga.app.scoring.Suggestion
import com.draftniga.app.scoring.WinResult
import com.draftniga.app.ui.components.Banner
import com.draftniga.app.ui.components.Button
import com.draftniga.app.ui.components.ButtonKind
import com.draftniga.app.ui.components.Delta
import com.draftniga.app.ui.components.Hairline
import com.draftniga.app.ui.components.HeroHead
import com.draftniga.app.ui.components.HeroPickerDialog
import com.draftniga.app.ui.components.Icn
import com.draftniga.app.ui.components.IconBtn
import com.draftniga.app.ui.components.Label
import com.draftniga.app.ui.components.LaneCode
import com.draftniga.app.ui.components.LensPicker
import com.draftniga.app.ui.components.LocalBundle
import com.draftniga.app.ui.components.LocalEngine
import com.draftniga.app.ui.components.Menu
import com.draftniga.app.ui.components.MenuRow
import com.draftniga.app.ui.components.Pips
import com.draftniga.app.ui.components.Score
import com.draftniga.app.ui.components.Sheet
import com.draftniga.app.ui.components.Skeleton
import com.draftniga.app.ui.components.TextChoice
import com.draftniga.app.ui.components.Tide
import com.draftniga.app.ui.components.TierText
import com.draftniga.app.ui.components.ageLabel
import com.draftniga.app.ui.components.statsAgeDays
import com.draftniga.app.ui.components.tierListAgeDays
import com.draftniga.app.ui.components.formatScore
import com.draftniga.app.ui.components.formatSigned
import com.draftniga.app.ui.components.rememberTick
import com.draftniga.app.ui.components.tap
import com.draftniga.app.ui.theme.Corners
import com.draftniga.app.ui.theme.Ink
import com.draftniga.app.ui.theme.LocalReducedMotion
import com.draftniga.app.ui.theme.Motion
import com.draftniga.app.ui.theme.Radius
import com.draftniga.app.ui.theme.Sizes
import com.draftniga.app.ui.theme.Space
import com.draftniga.app.ui.theme.T
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun DraftScreen(
    lens: Int?,
    onLens: (Int?) -> Unit,
    onOpenHero: (Int) -> Unit,
    onPopOut: () -> Unit,
    onSync: () -> Unit,
) {
    val bundle = LocalBundle.current ?: return
    val engine = LocalEngine.current ?: return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by DraftStore.state.collectAsStateWithLifecycle()
    val model = remember(lens, engine) { engine.model(lens) }
    val tick = rememberTick()

    var picker by remember { mutableStateOf<PickerTarget?>(null) }
    var offMeta by remember { mutableStateOf(false) }
    var expandedKey by remember { mutableStateOf<String?>(null) }
    var showAll by remember { mutableStateOf(false) }
    var comp by remember { mutableStateOf<CompResult?>(null) }
    var compBusy by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var showAnalysis by remember { mutableStateOf(false) }
    var shareOpen by remember { mutableStateOf(false) }
    val sharePalette = sharePalette(Ink.c)

    val analysis by produceState<DraftAnalysis?>(
        null,
        state.allies,
        state.enemies,
        state.bans,
        state.focusLane,
        lens,
        offMeta,
    ) {
        value = withContext(Dispatchers.Default) {
            runCatching { engine.analyze(state, lens, 8, offMeta) }.getOrNull()
        }
    }

    val win = analysis?.win

    val statsAge = statsAgeDays(bundle.stats)
    val tierAge = tierListAgeDays(bundle.tierlist.meta)
    val staleParts = buildList {
        if (statsAge != null && statsAge > 7) add("Data ${ageLabel(statsAge)} old")
        if (tierAge != null && tierAge > 30) add("Tier list ${ageLabel(tierAge)} old")
    }
    val staleText = when {
        staleParts.isNotEmpty() -> staleParts.joinToString(" · ")
        statsAge == null -> "Data age unknown"
        tierAge == null -> "Tier list age unknown"
        else -> null
    }

    fun shareText() {
        val text = draftShareText(bundle, state, win, LocalDate.now())
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        runCatching { context.startActivity(Intent.createChooser(intent, "Share draft")) }
    }

    fun shareImage() {
        scope.launch {
            val uri = withContext(Dispatchers.IO) {
                runCatching {
                    val bitmap = renderDraftShareImage(context, bundle, state, win, sharePalette, LocalDate.now())
                    val file = saveShareImage(context, bitmap)
                    bitmap.recycle()
                    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                }.getOrNull()
            }
            if (uri != null) {
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "image/png"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                runCatching { context.startActivity(Intent.createChooser(intent, "Share draft")) }
            }
        }
    }

    val buildComp: () -> Unit = {
        compBusy = true
        scope.launch {
            comp = withContext(Dispatchers.Default) {
                runCatching { engine.suggestComp(state, lens) }.getOrNull()
            }
            compBusy = false
        }
    }
    val pickSuggestion: (Suggestion) -> Unit = { s ->
        val slot = state.nextAllySlot()
        if (slot >= 0) {
            DraftStore.placeAllyWithLane(s.heroId, slot, s.lane)
            tick()
        }
    }
    val banTop: () -> Unit = {
        analysis?.bans?.firstOrNull()?.let {
            DraftStore.toggleBan(it.heroId)
            tick()
        }
    }
    val toggleBan: (Int) -> Unit = { heroId ->
        DraftStore.toggleBan(heroId)
        tick()
    }
    val toggleRow: (String) -> Unit = { key ->
        expandedKey = if (expandedKey == key) null else key
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= Sizes.wideBreakpoint
        if (wide) {
            Row(Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .width(Sizes.widePane)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = Space.s16, vertical = Space.s12),
                    verticalArrangement = Arrangement.spacedBy(Space.s12),
                ) {
                    DraftTopBar(
                        lens = lens,
                        onLens = onLens,
                        canUndo = DraftStore.canUndo,
                        canRedo = DraftStore.canRedo,
                        menuOpen = menuOpen,
                        onMenuOpen = { menuOpen = it },
                        onShare = { shareOpen = true },
                        onPopOut = onPopOut,
                        offMeta = offMeta,
                        onToggleOffMeta = { offMeta = !offMeta },
                    )
                    if (staleText != null) {
                        Banner(text = staleText, action = "Refresh", onAction = onSync)
                    }
                    BansRow(
                        bans = state.bans,
                        onAdd = { slot -> picker = PickerTarget.Ban(slot) },
                        onOpenHero = onOpenHero,
                    )
                    DraftBoard(
                        state = state,
                        onOpenHero = onOpenHero,
                        onEmpty = { ally, slot ->
                            picker = if (ally) PickerTarget.Ally(slot) else PickerTarget.Enemy(slot)
                        },
                    )
                    TideBlock(win = win, onClick = { showAnalysis = true })
                }
                Box(Modifier.width(1.dp).fillMaxHeight().background(Ink.c.hair))
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    contentPadding = PaddingValues(horizontal = Space.s16, vertical = Space.s12),
                    verticalArrangement = Arrangement.spacedBy(Space.s12),
                ) {
                    draftRightItems(
                        analysis = analysis,
                        state = state,
                        model = model,
                        offMeta = offMeta,
                        showAll = showAll,
                        onShowAll = { showAll = true },
                        expandedKey = expandedKey,
                        onToggleRow = toggleRow,
                        onOpenHero = onOpenHero,
                        onPick = pickSuggestion,
                        comp = comp,
                        compBusy = compBusy,
                        onBuildComp = buildComp,
                        onDismissComp = { comp = null },
                        onApplyComp = { result ->
                            DraftStore.applyComp(result.picks.map { it.heroId to it.lane })
                            comp = null
                            tick()
                        },
                        onBanTop = banTop,
                        onToggleBan = toggleBan,
                    )
                }
            }
        } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().widthIn(max = Sizes.maxDraftWidth),
                    contentPadding = PaddingValues(horizontal = Space.s16, vertical = Space.s12),
                    verticalArrangement = Arrangement.spacedBy(Space.s12),
                ) {
                    item(key = "topbar") {
                        DraftTopBar(
                            lens = lens,
                            onLens = onLens,
                            canUndo = DraftStore.canUndo,
                            canRedo = DraftStore.canRedo,
                            menuOpen = menuOpen,
                            onMenuOpen = { menuOpen = it },
                            onShare = { shareOpen = true },
                            onPopOut = onPopOut,
                            offMeta = offMeta,
                            onToggleOffMeta = { offMeta = !offMeta },
                        )
                    }
                    if (staleText != null) {
                        item(key = "stale") {
                            Banner(text = staleText, action = "Refresh", onAction = onSync)
                        }
                    }
                    item(key = "bans") {
                        BansRow(
                            bans = state.bans,
                            onAdd = { slot -> picker = PickerTarget.Ban(slot) },
                            onOpenHero = onOpenHero,
                        )
                    }
                    item(key = "board") {
                        DraftBoard(
                            state = state,
                            onOpenHero = onOpenHero,
                            onEmpty = { ally, slot ->
                                picker = if (ally) PickerTarget.Ally(slot) else PickerTarget.Enemy(slot)
                            },
                        )
                    }
                    item(key = "tide") {
                        TideBlock(win = win, onClick = { showAnalysis = true })
                    }
                    draftRightItems(
                        analysis = analysis,
                        state = state,
                        model = model,
                        offMeta = offMeta,
                        showAll = showAll,
                        onShowAll = { showAll = true },
                        expandedKey = expandedKey,
                        onToggleRow = toggleRow,
                        onOpenHero = onOpenHero,
                        onPick = pickSuggestion,
                        comp = comp,
                        compBusy = compBusy,
                        onBuildComp = buildComp,
                        onDismissComp = { comp = null },
                        onApplyComp = { result ->
                            DraftStore.applyComp(result.picks.map { it.heroId to it.lane })
                            comp = null
                            tick()
                        },
                        onBanTop = banTop,
                        onToggleBan = toggleBan,
                    )
                }
            }
        }
    }

    picker?.let { target ->
        val exclude = state.pickedIds + state.bannedIds
        HeroPickerDialog(
            title = when (target) {
                is PickerTarget.Ally -> "ally ${target.slot + 1}"
                is PickerTarget.Enemy -> "enemy ${target.slot + 1}"
                is PickerTarget.Ban -> "ban ${target.slot + 1}"
            },
            onDismiss = { picker = null },
            exclude = exclude,
            onPick = { heroId ->
                when (target) {
                    is PickerTarget.Ally -> DraftStore.placeAlly(heroId, target.slot)
                    is PickerTarget.Enemy -> DraftStore.placeEnemy(heroId, target.slot)
                    is PickerTarget.Ban -> DraftStore.placeBan(heroId, target.slot)
                }
                tick()
                picker = null
            },
        )
    }

    if (showAnalysis) {
        AnalysisSheet(analysis = analysis, onDismiss = { showAnalysis = false })
    }

    if (shareOpen) {
        Sheet(onDismiss = { shareOpen = false }, handle = true, dragToDismiss = true) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Space.s16)
                    .padding(top = Space.s8, bottom = Space.s16),
                verticalArrangement = Arrangement.spacedBy(Space.s12),
            ) {
                Label("share draft")
                Button(
                    kind = ButtonKind.Primary,
                    text = "Summary as text",
                    onClick = {
                        shareOpen = false
                        shareText()
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    kind = ButtonKind.Outline,
                    text = "Summary as image",
                    onClick = {
                        shareOpen = false
                        shareImage()
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    kind = ButtonKind.Text,
                    text = "Cancel",
                    onClick = { shareOpen = false },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

private sealed interface PickerTarget {
    data class Ally(val slot: Int) : PickerTarget
    data class Enemy(val slot: Int) : PickerTarget
    data class Ban(val slot: Int) : PickerTarget
}

@Composable
private fun DraftTopBar(
    lens: Int?,
    onLens: (Int?) -> Unit,
    canUndo: Boolean,
    canRedo: Boolean,
    menuOpen: Boolean,
    onMenuOpen: (Boolean) -> Unit,
    onShare: () -> Unit,
    onPopOut: () -> Unit,
    offMeta: Boolean,
    onToggleOffMeta: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = Sizes.topBar),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LensPicker(lens = lens, onLens = onLens, label = "lens")
        Spacer(Modifier.weight(1f))
        Button(
            kind = ButtonKind.Primary,
            text = "Overlay",
            onClick = onPopOut,
            compact = true,
        )
        Spacer(Modifier.width(Space.s4))
        IconBtn(
            icon = Icn.Undo,
            desc = "Undo",
            onClick = { DraftStore.undo() },
            enabled = canUndo,
        )
        if (canRedo) {
            IconBtn(
                icon = Icn.Redo,
                desc = "Redo",
                onClick = { DraftStore.redo() },
            )
        }
        Box {
            IconBtn(
                icon = Icn.More,
                desc = "More options",
                onClick = { onMenuOpen(true) },
            )
            Menu(expanded = menuOpen, onDismiss = { onMenuOpen(false) }) {
                MenuRow(
                    text = "Reset draft",
                    icon = Icn.Reset,
                    onClick = {
                        onMenuOpen(false)
                        DraftStore.reset()
                    },
                    destructive = true,
                )
                Hairline(Modifier.padding(vertical = Space.s4))
                MenuRow(
                    text = "Share draft",
                    icon = Icn.Share,
                    onClick = {
                        onMenuOpen(false)
                        onShare()
                    },
                )
                MenuRow(
                    text = "Open overlay",
                    icon = Icn.Overlay,
                    onClick = {
                        onMenuOpen(false)
                        onPopOut()
                    },
                )
                MenuRow(
                    text = "Off-meta picks",
                    icon = Icn.OffMeta,
                    onClick = {
                        onToggleOffMeta()
                        onMenuOpen(false)
                    },
                    selected = offMeta,
                )
            }
        }
    }
}

private fun laneChoice(lane: Int): String = when (val name = EngineConfig.laneName(lane).lowercase()) {
    "jungle" -> "jg"
    else -> name
}

private fun suggestionKey(s: Suggestion): String = "${s.heroId}-${s.lane}"

private fun LazyListScope.draftRightItems(
    analysis: DraftAnalysis?,
    state: DraftState,
    model: LensModel,
    offMeta: Boolean,
    showAll: Boolean,
    onShowAll: () -> Unit,
    expandedKey: String?,
    onToggleRow: (String) -> Unit,
    onOpenHero: (Int) -> Unit,
    onPick: (Suggestion) -> Unit,
    comp: CompResult?,
    compBusy: Boolean,
    onBuildComp: () -> Unit,
    onDismissComp: () -> Unit,
    onApplyComp: (CompResult) -> Unit,
    onBanTop: () -> Unit,
    onToggleBan: (Int) -> Unit,
) {
    item(key = "nextHeader") {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = Sizes.nextHeader),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Label(
                text = if (state.allyCount == 0) "meta picks" else "next pick",
                color = Ink.c.ink3,
            )
            Spacer(Modifier.weight(1f))
            Label(
                text = analysis?.lensLabel?.lowercase() ?: "auto",
                color = Ink.c.ink3,
            )
        }
    }

    item(key = "laneRow") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val laneItems = listOf("all") + EngineConfig.LANE_IDS.map(::laneChoice)
            TextChoice(
                items = laneItems,
                selected = state.focusLane?.let(::laneChoice) ?: "all",
                onSelect = { item ->
                    val target = if (item == "all") {
                        null
                    } else {
                        EngineConfig.LANE_IDS.firstOrNull { laneChoice(it) == item }
                    }
                    DraftStore.setFocusLane(target)
                },
                modifier = Modifier.weight(1f),
            )
            if (offMeta) {
                Spacer(Modifier.width(Space.s8))
                Label(text = "off-meta", color = Ink.c.amber)
            }
        }
    }

    if (analysis == null) {
        item(key = "skeleton") { Skeleton() }
    } else {
        val suggestions = analysis.suggestions
        if (suggestions.isEmpty()) {
            item(key = "empty") {
                Label(
                    text = if (state.allyCount >= 5) "team full" else "none",
                    color = Ink.c.ink3,
                )
            }
        } else {
            val shown = suggestions.take(if (showAll) 8 else 5)
            itemsIndexed(shown, key = { _, s -> "line-${s.heroId}-${s.lane}" }) { index, s ->
                val key = suggestionKey(s)
                val expanded = expandedKey == key
                val reduced = LocalReducedMotion.current
                val rowModifier = Modifier.animateItem(
                    placementSpec = if (reduced) null else Motion.reorder(),
                    fadeInSpec = if (reduced) Motion.instant() else tween(160, easing = Motion.EaseOut),
                    fadeOutSpec = if (reduced) Motion.instant() else tween(120, easing = Motion.EaseOut),
                )
                if (index == 0) {
                    LeadSuggestionRow(
                        suggestion = s,
                        model = model,
                        expanded = expanded,
                        onToggle = { onToggleRow(key) },
                        onOpenHero = onOpenHero,
                        onPick = { onPick(s) },
                        modifier = rowModifier,
                    )
                } else {
                    OtherSuggestionRow(
                        rank = index + 1,
                        suggestion = s,
                        model = model,
                        expanded = expanded,
                        onToggle = { onToggleRow(key) },
                        onOpenHero = onOpenHero,
                        onPick = { onPick(s) },
                        modifier = rowModifier,
                    )
                }
            }
            if (!showAll && suggestions.size > 5) {
                item(key = "showMore") {
                    Button(
                        kind = ButtonKind.Text,
                        text = "Show ${minOf(3, suggestions.size - 5)} more",
                        onClick = onShowAll,
                    )
                }
            }
        }
    }

    item(key = "tools") {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = Sizes.touch),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.s8),
        ) {
            Button(
                kind = ButtonKind.Text,
                text = if (compBusy) "Building" else "Build comp",
                onClick = onBuildComp,
                enabled = !compBusy && state.allyCount < 5,
            )
            Button(
                kind = ButtonKind.Text,
                text = "Ban top",
                onClick = onBanTop,
                enabled = analysis?.bans?.isNotEmpty() == true,
            )
        }
    }

    comp?.let { result ->
        item(key = "comp") {
            CompBlock(
                result = result,
                onApply = { onApplyComp(result) },
                onDismiss = onDismissComp,
            )
        }
    }

    val bans = analysis?.bans ?: emptyList()
    if (bans.isNotEmpty()) {
        item(key = "bansLine") {
            BansLine(
                bans = bans.take(3),
                onToggle = { heroId -> onToggleBan(heroId) },
            )
        }
    }
}

@Composable
private fun LeadSuggestionRow(
    suggestion: Suggestion,
    model: LensModel,
    expanded: Boolean,
    onToggle: () -> Unit,
    onOpenHero: (Int) -> Unit,
    onPick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val reduced = LocalReducedMotion.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(Corners.r12)
            .background(Ink.c.surface)
            .tap { onToggle() }
            .animateContentSize(if (reduced) snap<IntSize>() else Motion.expand<IntSize>()),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().height(Sizes.leadLine).padding(end = Space.s12),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(Sizes.rule).fillMaxHeight().background(Ink.c.accent))
            Spacer(Modifier.width(Space.s12))
            HeroHead(heroId = suggestion.heroId, size = Sizes.leadHead)
            Spacer(Modifier.width(Space.s12))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = suggestion.name,
                        style = T.lead,
                        color = Ink.c.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Spacer(Modifier.width(Space.s8))
                    LaneCode(lane = suggestion.lane)
                    Spacer(Modifier.width(Space.s8))
                    TierText(rank = suggestion.tier?.tierRank)
                    if (suggestion.offMeta) {
                        Spacer(Modifier.width(Space.s8))
                        Label(text = "off", color = Ink.c.amber)
                    }
                }
                Spacer(Modifier.height(Space.s4))
                Text(
                    text = suggestion.reason,
                    style = T.body,
                    color = Ink.c.ink2,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(Space.s8))
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.padding(vertical = Space.s4),
            ) {
                Score(value = suggestion.score, style = T.numXL, animated = true)
                Pips(confidence = suggestion.confidence)
                Spacer(Modifier.height(Space.s4))
                Button(
                    kind = ButtonKind.Primary,
                    text = "Pick",
                    onClick = onPick,
                    compact = true,
                )
            }
        }
        if (expanded) {
            ExpandedContent(
                suggestion = suggestion,
                model = model,
                onOpenHero = onOpenHero,
                modifier = Modifier.padding(start = Sizes.indent, end = Space.s12, bottom = Space.s12),
            )
        }
    }
}

@Composable
private fun OtherSuggestionRow(
    rank: Int,
    suggestion: Suggestion,
    model: LensModel,
    expanded: Boolean,
    onToggle: () -> Unit,
    onOpenHero: (Int) -> Unit,
    onPick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val reduced = LocalReducedMotion.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .tap { onToggle() }
            .animateContentSize(if (reduced) snap<IntSize>() else Motion.expand<IntSize>()),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = Sizes.line),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "$rank",
                style = T.label,
                color = Ink.c.ink3,
                modifier = Modifier.width(Sizes.rankCol),
                maxLines = 1,
            )
            HeroHead(heroId = suggestion.heroId, size = Sizes.rowHead)
            Spacer(Modifier.width(Space.s12))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = suggestion.name,
                        style = T.name,
                        color = Ink.c.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Spacer(Modifier.width(Space.s8))
                    LaneCode(lane = suggestion.lane)
                    if (suggestion.offMeta) {
                        Spacer(Modifier.width(Space.s8))
                        Label(text = "off", color = Ink.c.amber)
                    }
                }
                Text(
                    text = suggestion.reason,
                    style = T.small,
                    color = Ink.c.ink2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(Space.s8))
            Column(horizontalAlignment = Alignment.End) {
                Score(value = suggestion.score, style = T.numL, animated = true)
                Pips(confidence = suggestion.confidence)
            }
            IconBtn(
                icon = Icn.Add,
                desc = "Pick ${suggestion.name}",
                onClick = onPick,
            )
        }
        if (expanded) {
            ExpandedContent(
                suggestion = suggestion,
                model = model,
                onOpenHero = onOpenHero,
                modifier = Modifier.padding(start = Sizes.indent, end = Space.s12, bottom = Space.s12),
            )
        }
        Hairline()
    }
}

@Composable
private fun ExpandedContent(
    suggestion: Suggestion,
    model: LensModel,
    onOpenHero: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Space.s4),
    ) {
        val bars = listOf(
            "base" to suggestion.components.base,
            "counter" to suggestion.components.counter,
            "synergy" to suggestion.components.synergy,
            "comp" to suggestion.components.composition,
            "risk" to -suggestion.components.risk,
        )
        val scale = bars.maxOfOrNull { abs(it.second) }?.coerceAtLeast(1.0) ?: 1.0
        bars.forEach { (label, value) ->
            DivergingBarRow(label = label, value = value, scale = scale)
        }
        Spacer(Modifier.height(Space.s4))
        val evidence = suggestion.evidence.take(4)
        if (evidence.isEmpty()) {
            Text(
                text = "No direct evidence",
                style = T.small,
                color = Ink.c.ink3,
            )
        } else {
            evidence.forEach { e ->
                Text(
                    text = "${e.type}  ${e.heroName}  ${formatSigned(e.used)}" + if (!e.known) " ~" else "",
                    style = T.small,
                    color = Ink.c.ink2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (suggestion.composition.rules.isNotEmpty()) {
            Text(
                text = suggestion.composition.rules.joinToString(" / ") { it.label },
                style = T.small,
                color = Ink.c.ink2,
            )
        }
        val frame = model.frameOf(suggestion.heroId)
        val tierName = suggestion.tier?.tier?.lowercase() ?: "-"
        val mono = "wr ${formatScore(frame.wr)}   " +
            "pick ${formatScore(frame.pickRate * 100)}   " +
            "tier $tierName   " +
            "cov ${(suggestion.coverage * 100).roundToInt()}%   " +
            "band ${formatScore(suggestion.bandLo)}-${formatScore(suggestion.bandHi)}"
        Text(
            text = mono,
            style = T.numM,
            color = Ink.c.ink2,
        )
        Button(
            kind = ButtonKind.Text,
            text = "Open hero",
            onClick = { onOpenHero(suggestion.heroId) },
        )
    }
}

@Composable
private fun CompBlock(result: CompResult, onApply: () -> Unit, onDismiss: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(Corners.r12)
            .background(Ink.c.surface)
            .padding(Space.s12),
        verticalArrangement = Arrangement.spacedBy(Space.s8),
    ) {
        result.finalScore?.let { score ->
            Text(
                text = "comp  ${formatScore(score)}",
                style = T.label,
                color = Ink.c.ink3,
            )
        }
        if (result.picks.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Space.s8),
            ) {
                result.picks.forEach { pick ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        HeroHead(heroId = pick.heroId, size = Sizes.rowHead)
                        Spacer(Modifier.height(Space.s4))
                        LaneCode(lane = pick.lane)
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Space.s8),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (result.picks.isNotEmpty()) {
                Button(
                    kind = ButtonKind.Primary,
                    text = "Apply",
                    onClick = onApply,
                    compact = true,
                )
            }
            Button(
                kind = ButtonKind.Text,
                text = "Dismiss",
                onClick = onDismiss,
            )
        }
        result.warnings.firstOrNull()?.let { warning ->
            Text(text = warning, style = T.small, color = Ink.c.amber)
        }
    }
}

@Composable
private fun BansLine(bans: List<BanCandidate>, onToggle: (Int) -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Space.s4),
    ) {
        Label(text = "ban")
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Space.s12),
        ) {
            bans.forEach { candidate ->
                Column(
                    modifier = Modifier.weight(1f).tap { onToggle(candidate.heroId) },
                    verticalArrangement = Arrangement.spacedBy(Space.s4),
                ) {
                    HeroHead(heroId = candidate.heroId, size = Sizes.rowHead)
                    Text(
                        text = candidate.name,
                        style = T.label,
                        color = Ink.c.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = candidate.reason,
                        style = T.label,
                        color = Ink.c.ember,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun BansRow(
    bans: List<Int?>,
    onAdd: (Int) -> Unit,
    onOpenHero: (Int) -> Unit,
) {
    val tick = rememberTick()
    BoxWithConstraints(Modifier.fillMaxWidth().heightIn(min = Sizes.banRow)) {
        val gap = Space.s4
        val remaining = maxWidth - Sizes.banLabel - gap * bans.size
        val slot = (remaining / bans.size.toFloat()).coerceIn(0.dp, Sizes.banSlotMax)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(gap),
        ) {
            Box(Modifier.width(Sizes.banLabel), contentAlignment = Alignment.CenterStart) {
                Label("bans")
            }
            bans.forEachIndexed { index, heroId ->
                if (heroId == null) {
                    EmptyBanSlot(slot = slot, index = index, onClick = { onAdd(index) })
                } else {
                    FilledBanSlot(
                        heroId = heroId,
                        slot = slot,
                        onClick = { onOpenHero(heroId) },
                        onRemove = {
                            tick()
                            DraftStore.clearBan(index)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyBanSlot(slot: Dp, index: Int, onClick: () -> Unit) {
    val hair = Ink.c.hair
    val ink3 = Ink.c.ink3
    Box(
        modifier = Modifier
            .size(slot)
            .semantics { contentDescription = "Add ban ${index + 1}"; role = Role.Button }
            .tap { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 1.dp.toPx()
            drawCircle(
                color = hair,
                radius = size.minDimension / 2f - stroke / 2f,
                style = Stroke(stroke),
            )
            val half = 3.dp.toPx()
            val cx = size.width / 2f
            val cy = size.height / 2f
            drawLine(ink3, Offset(cx - half, cy), Offset(cx + half, cy), strokeWidth = stroke)
            drawLine(ink3, Offset(cx, cy - half), Offset(cx, cy + half), strokeWidth = stroke)
        }
    }
}

@Composable
private fun FilledBanSlot(
    heroId: Int,
    slot: Dp,
    onClick: () -> Unit,
    onRemove: () -> Unit,
) {
    val bundle = LocalBundle.current
    val name = bundle?.byId?.get(heroId)?.name ?: "#$heroId"
    Box(
        modifier = Modifier
            .size(slot)
            .semantics { contentDescription = "Ban $name"; role = Role.Button }
            .pointerInput(heroId) {
                detectTapGestures(
                    onTap = { onClick() },
                    onLongPress = { onRemove() },
                )
            },
    ) {
        HeroHead(heroId = heroId, size = slot, shape = Corners.circle)
        val ember = Ink.c.ember
        Canvas(Modifier.fillMaxSize().clip(Corners.circle)) {
            val stroke = 1.5.dp.toPx()
            val pad = size.minDimension * 0.16f
            drawLine(
                color = ember,
                start = Offset(pad, pad),
                end = Offset(size.width - pad, size.height - pad),
                strokeWidth = stroke,
            )
        }
    }
}

@Composable
private fun DraftBoard(
    state: DraftState,
    onOpenHero: (Int) -> Unit,
    onEmpty: (Boolean, Int) -> Unit,
) {
    val activeAlly = state.phase == Phase.ALLY
    val activeEnemy = state.phase == Phase.ENEMY
    val nextAlly = if (activeAlly) state.nextAllySlot() else -1
    val nextEnemy = if (activeEnemy) state.nextEnemySlot() else -1

    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        Column(Modifier.weight(1f).padding(end = Space.s4)) {
            Box(
                Modifier.fillMaxWidth().heightIn(min = Sizes.boardHeader),
                contentAlignment = Alignment.CenterStart,
            ) {
                Label(
                    text = "ally ${state.allyCount}/5",
                    color = if (activeAlly) Ink.c.ink else Ink.c.ink3,
                )
            }
            for (index in 0 until 5) {
                BoardSlot(
                    ally = true,
                    index = index,
                    heroId = state.allies[index],
                    lane = state.allyLanes[index],
                    isNext = index == nextAlly,
                    onEmpty = { onEmpty(true, index) },
                    onOpenHero = onOpenHero,
                    onClear = { DraftStore.clearAlly(index) },
                    onCycleLane = {
                        val next = when (state.allyLanes[index]) {
                            null -> 1
                            5 -> null
                            else -> state.allyLanes[index]!! + 1
                        }
                        DraftStore.pinLane(true, index, next)
                    },
                )
            }
        }
        Box(Modifier.width(1.dp).fillMaxHeight().background(Ink.c.hair))
        Column(Modifier.weight(1f).padding(start = Space.s4)) {
            Box(
                Modifier.fillMaxWidth().heightIn(min = Sizes.boardHeader),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Label(
                    text = "enemy ${state.enemyCount}/5",
                    color = if (activeEnemy) Ink.c.ink else Ink.c.ink3,
                )
            }
            for (index in 0 until 5) {
                BoardSlot(
                    ally = false,
                    index = index,
                    heroId = state.enemies[index],
                    lane = state.enemyLanes[index],
                    isNext = index == nextEnemy,
                    onEmpty = { onEmpty(false, index) },
                    onOpenHero = onOpenHero,
                    onClear = { DraftStore.clearEnemy(index) },
                    onCycleLane = {
                        val next = when (state.enemyLanes[index]) {
                            null -> 1
                            5 -> null
                            else -> state.enemyLanes[index]!! + 1
                        }
                        DraftStore.pinLane(false, index, next)
                    },
                )
            }
        }
    }
}

@Composable
private fun BoardSlot(
    ally: Boolean,
    index: Int,
    heroId: Int?,
    lane: Int?,
    isNext: Boolean,
    onEmpty: () -> Unit,
    onOpenHero: (Int) -> Unit,
    onClear: () -> Unit,
    onCycleLane: () -> Unit,
) {
    val reduced = LocalReducedMotion.current
    val tick = rememberTick()
    val names = LocalBundle.current?.byId
    val enter = if (reduced) {
        fadeIn(tween(80))
    } else {
        fadeIn(tween(160, easing = Motion.EaseOut)) +
            scaleIn(initialScale = 0.94f, animationSpec = tween(160, easing = Motion.EaseOut))
    }
    val exit = fadeOut(tween(if (reduced) 80 else 120, easing = Motion.EaseOut))
    AnimatedContent(
        targetState = heroId,
        modifier = Modifier.fillMaxWidth(),
        transitionSpec = { enter togetherWith exit },
        label = "board-slot",
    ) { id ->
        if (id == null) {
            EmptyBoardSlot(
                ally = ally,
                index = index,
                isNext = isNext,
                onClick = onEmpty,
            )
        } else {
            val name = names?.get(id)?.name ?: "#$id"
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = Sizes.slot),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (ally) {
                    FilledSlotMain(
                        ally = true,
                        heroId = id,
                        name = name,
                        lane = lane,
                        onOpenHero = onOpenHero,
                        onCycleLane = onCycleLane,
                        modifier = Modifier.weight(1f),
                    )
                    IconBtn(
                        icon = Icn.Close,
                        desc = "Clear ally ${index + 1}",
                        onClick = {
                            tick()
                            onClear()
                        },
                    )
                } else {
                    IconBtn(
                        icon = Icn.Close,
                        desc = "Clear enemy ${index + 1}",
                        onClick = {
                            tick()
                            onClear()
                        },
                    )
                    FilledSlotMain(
                        ally = false,
                        heroId = id,
                        name = name,
                        lane = lane,
                        onOpenHero = onOpenHero,
                        onCycleLane = onCycleLane,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyBoardSlot(
    ally: Boolean,
    index: Int,
    isNext: Boolean,
    onClick: () -> Unit,
) {
    val reduced = LocalReducedMotion.current
    val outlineAlpha = remember { Animatable(0f) }
    val highlight = if (ally) Ink.c.accent else Ink.c.ember
    LaunchedEffect(isNext, reduced) {
        if (isNext) {
            if (reduced) outlineAlpha.snapTo(1f) else outlineAlpha.animateTo(1f, Motion.quick())
        } else {
            outlineAlpha.snapTo(0f)
        }
    }
    val hair = Ink.c.hair
    val ink3 = Ink.c.ink3
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = Sizes.slot)
            .semantics {
                contentDescription = if (ally) "Add ally ${index + 1}" else "Add enemy ${index + 1}"
                role = Role.Button
            }
            .tap { onClick() }
            .drawBehind {
                if (isNext) {
                    val stroke = 1.5.dp.toPx()
                    val inset = stroke / 2f
                    drawRoundRect(
                        color = highlight.copy(alpha = outlineAlpha.value),
                        topLeft = Offset(inset, inset),
                        size = Size(size.width - stroke, size.height - stroke),
                        cornerRadius = CornerRadius(Radius.r8.toPx()),
                        style = Stroke(stroke),
                    )
                } else {
                    val stroke = 1.dp.toPx()
                    val inset = stroke / 2f
                    drawRoundRect(
                        color = hair,
                        topLeft = Offset(inset, inset),
                        size = Size(size.width - stroke, size.height - stroke),
                        cornerRadius = CornerRadius(Radius.r8.toPx()),
                        style = Stroke(stroke),
                    )
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icn.Add,
            contentDescription = null,
            tint = ink3,
            modifier = Modifier.size(Space.s16),
        )
    }
}

@Composable
private fun FilledSlotMain(
    ally: Boolean,
    heroId: Int,
    name: String,
    lane: Int?,
    onOpenHero: (Int) -> Unit,
    onCycleLane: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.heightIn(min = Sizes.slot).tap { onOpenHero(heroId) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (ally) Arrangement.Start else Arrangement.End,
    ) {
        if (ally) {
            HeroHead(heroId = heroId, size = Sizes.boardHead)
            Spacer(Modifier.width(Space.s8))
        }
        Column(
            modifier = Modifier.weight(1f),
            horizontalAlignment = if (ally) Alignment.Start else Alignment.End,
        ) {
            Text(
                text = name,
                style = T.nameS,
                color = Ink.c.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = if (ally) TextAlign.Start else TextAlign.End,
            )
            Box(
                modifier = Modifier
                    .tap { onCycleLane() }
                    .padding(horizontal = Space.s4, vertical = 2.dp),
            ) {
                LaneCode(lane = lane)
            }
        }
        if (!ally) {
            Spacer(Modifier.width(Space.s8))
            HeroHead(heroId = heroId, size = Sizes.boardHead)
        }
    }
}

@Composable
private fun TideBlock(win: WinResult?, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = Sizes.tideBlock)
            .tap(enabled = win != null) { onClick() },
    ) {
        Tide(pA = win?.pA?.toFloat(), modifier = Modifier.fillMaxWidth(), height = Space.s4)
        Spacer(Modifier.height(Space.s4))
        if (win == null) {
            Text(
                text = "pick more heroes",
                style = T.label,
                color = Ink.c.ink3,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(vertical = Space.s4),
            )
        } else {
            val allyPct = (win.pA * 100).roundToInt().coerceIn(0, 100)
            val enemyPct = 100 - allyPct
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = Space.s4),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = "$allyPct", style = T.numM, color = Ink.c.accentInk, maxLines = 1)
                Text(
                    text = shortVerdict(win.verdict),
                    style = T.label,
                    color = Ink.c.ink2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f).padding(horizontal = Space.s8),
                )
                Text(text = "$enemyPct", style = T.numM, color = Ink.c.ember, maxLines = 1)
            }
        }
    }
}

private fun shortVerdict(verdict: String): String {
    val lower = verdict.lowercase()
    return if (lower.length > 14) lower.take(13) + "…" else lower
}

@Composable
private fun AnalysisSheet(analysis: DraftAnalysis?, onDismiss: () -> Unit) {
    val win = analysis?.win
    Sheet(onDismiss = onDismiss, handle = true, dragToDismiss = true) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Space.s16)
                .padding(top = Space.s16, bottom = Space.s24),
            verticalArrangement = Arrangement.spacedBy(Space.s12),
        ) {
            if (win == null) {
                Label("pick more heroes")
            } else {
                Label("win")
                val allyPct = (win.pA * 100).roundToInt().coerceIn(0, 100)
                val enemyPct = 100 - allyPct
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Space.s8),
                ) {
                    Text(text = "$allyPct", style = T.numXL, color = Ink.c.accentInk, maxLines = 1)
                    Text(text = "$enemyPct", style = T.numXL, color = Ink.c.ember, maxLines = 1)
                }
                Tide(
                    pA = win.pA.toFloat(),
                    modifier = Modifier.fillMaxWidth(),
                    height = Sizes.tideSheet,
                    replayOnEnter = true,
                )
                Text(text = win.verdict, style = T.name, color = Ink.c.ink)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "10-90  ${(win.band10 * 100).roundToInt()}–${(win.band90 * 100).roundToInt()}",
                        style = T.label,
                        color = Ink.c.ink2,
                    )
                    Spacer(Modifier.weight(1f))
                    Pips(win.confidence)
                    Spacer(Modifier.width(Space.s8))
                    Label("${(win.coverage * 100).roundToInt()}% coverage")
                }

                Hairline()
                Label("why")
                val components = listOf(
                    "strength" to win.components.strength,
                    "counter" to win.components.counter,
                    "synergy" to win.components.synergy,
                    "comp" to win.components.composition,
                )
                val maxAbs = components.maxOfOrNull { abs(it.second) }?.coerceAtLeast(1.0) ?: 1.0
                components.forEach { (label, value) ->
                    DivergingBarRow(label = label, value = value, scale = maxAbs)
                }

                if (win.laneDuels.isNotEmpty()) {
                    Hairline()
                    Label("lanes")
                    win.laneDuels.forEach { duel ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Space.s8),
                        ) {
                            duel.a.firstOrNull()?.let { HeroHead(it, Sizes.miniHead) }
                            if (duel.lane != null) {
                                LaneCode(duel.lane)
                            } else {
                                Text(
                                    text = duel.laneName.lowercase(),
                                    style = T.label,
                                    color = Ink.c.ink3,
                                    maxLines = 1,
                                )
                            }
                            duel.b.firstOrNull()?.let { HeroHead(it, Sizes.miniHead) }
                            Spacer(Modifier.weight(1f))
                            Delta(value = duel.edge, style = T.numM)
                        }
                    }
                }

                val threats = analysis.threats
                if (threats.isNotEmpty()) {
                    Hairline()
                    Label("threats")
                    threats.forEach { threat ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Space.s8),
                        ) {
                            HeroHead(threat.enemyId, Sizes.miniHead)
                            Text(
                                text = threat.text,
                                style = T.small,
                                color = Ink.c.ink2,
                                modifier = Modifier.weight(1f),
                            )
                            threat.lane?.let { LaneCode(it) }
                        }
                    }
                }

                Hairline()
                Label("shape")
                val shape = analysis.shape
                Text(
                    text = "${shape.identity.joinToString(" ")}  ${shape.coverage}/5",
                    style = T.label,
                    color = Ink.c.ink2,
                )

                val notes = (analysis.warnings + win.warnings).distinct()
                if (notes.isNotEmpty()) {
                    Hairline()
                    Label("notes")
                    notes.forEach { note ->
                        Text(text = note, style = T.small, color = Ink.c.amber)
                    }
                }
            }
        }
    }
}

@Composable
private fun DivergingBarRow(label: String, value: Double, scale: Double) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s8),
    ) {
        Text(
            text = label,
            style = T.label,
            color = Ink.c.ink3,
            maxLines = 1,
            modifier = Modifier.width(Sizes.barLabel),
        )
        val accent = Ink.c.accent
        val ember = Ink.c.ember
        val hair = Ink.c.hair
        Canvas(Modifier.weight(1f).height(Space.s4)) {
            val centerX = size.width / 2f
            drawLine(
                color = hair,
                start = Offset(centerX, 0f),
                end = Offset(centerX, size.height),
                strokeWidth = 1.dp.toPx(),
            )
            val frac = (abs(value) / scale).coerceIn(0.0, 1.0).toFloat()
            val len = centerX * frac
            if (value >= 0) {
                drawRect(accent, topLeft = Offset(centerX, 0f), size = Size(len, size.height))
            } else {
                drawRect(ember, topLeft = Offset(centerX - len, 0f), size = Size(len, size.height))
            }
        }
        Box(Modifier.width(Sizes.figureCol), contentAlignment = Alignment.CenterEnd) {
            Delta(value = value, style = T.numM)
        }
    }
}
