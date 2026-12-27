package com.draftniga.app.overlay

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.draftniga.app.data.BundleData
import com.draftniga.app.data.Hero
import com.draftniga.app.draft.DraftState
import com.draftniga.app.draft.DraftStore
import com.draftniga.app.scoring.BanCandidate
import com.draftniga.app.scoring.CompResult
import com.draftniga.app.scoring.DraftAnalysis
import com.draftniga.app.scoring.EngineConfig
import com.draftniga.app.scoring.LensModel
import com.draftniga.app.scoring.Suggestion
import com.draftniga.app.scoring.TeamShape
import com.draftniga.app.scoring.WinResult
import com.draftniga.app.ui.components.Button
import com.draftniga.app.ui.components.ButtonKind
import com.draftniga.app.ui.components.Delta
import com.draftniga.app.ui.components.Field
import com.draftniga.app.ui.components.Hairline
import com.draftniga.app.ui.components.HeroHead
import com.draftniga.app.ui.components.Icn
import com.draftniga.app.ui.components.IconBtn
import com.draftniga.app.ui.components.Label
import com.draftniga.app.ui.components.LaneCode
import com.draftniga.app.ui.components.Pips
import com.draftniga.app.ui.components.Score
import com.draftniga.app.ui.components.Skeleton
import com.draftniga.app.ui.components.TextChoice
import com.draftniga.app.ui.components.Tide
import com.draftniga.app.ui.components.TierText
import com.draftniga.app.ui.components.formatScore
import com.draftniga.app.ui.components.formatSigned
import com.draftniga.app.ui.components.tap
import com.draftniga.app.ui.theme.Corners
import com.draftniga.app.ui.theme.Ink
import com.draftniga.app.ui.theme.LocalReducedMotion
import com.draftniga.app.ui.theme.Motion
import com.draftniga.app.ui.theme.Sizes
import com.draftniga.app.ui.theme.Space
import com.draftniga.app.ui.theme.T
import kotlin.math.abs
import kotlin.math.roundToInt





private fun suggestionKey(s: Suggestion): String = "${s.heroId}-${s.lane}"

@Composable
internal fun PicksTab(
    bundle: BundleData,
    model: LensModel,
    state: DraftState,
    analysis: DraftAnalysis?,
    comp: CompResult?,
    compBusy: Boolean,
    actions: PanelActions,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    narrow: Boolean = false,
) {
    val reduced = LocalReducedMotion.current
    var showAll by remember { mutableStateOf(false) }
    var expandedKey by remember { mutableStateOf<String?>(null) }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = Space.overlay, vertical = Space.s8),
        verticalArrangement = Arrangement.spacedBy(Space.s8),
    ) {
        item(key = "header") {
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = Sizes.touch),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Label("best picks")
                Spacer(Modifier.weight(1f))
                Label(analysis?.lensLabel?.lowercase() ?: "auto")
                Spacer(Modifier.width(Space.s8))
                Button(
                    kind = ButtonKind.Text,
                    text = if (compBusy) "Building" else "Build comp",
                    onClick = { if (!compBusy) actions.buildComp() },
                    enabled = !compBusy,
                    compact = true,
                )
            }
        }
        item(key = "lanes") {
            val laneItems = listOf("all") + EngineConfig.LANE_IDS.map { overlayLaneCode(it) }
            TextChoice(
                items = laneItems,
                selected = state.focusLane?.let { overlayLaneCode(it) } ?: "all",
                onSelect = { item ->
                    val target = if (item == "all") {
                        null
                    } else {
                        EngineConfig.LANE_IDS.firstOrNull { overlayLaneCode(it) == item }
                    }
                    DraftStore.setFocusLane(target)
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        comp?.let { result ->
            item(key = "comp") {
                CompBlock(
                    result = result,
                    onApply = { actions.applyComp(result) },
                    onDismiss = actions.dismissComp,
                )
            }
        }
        if (analysis == null) {
            item(key = "skeleton") { Skeleton() }
        } else {
            val suggestions = analysis.suggestions
            if (suggestions.isEmpty()) {
                item(key = "empty") {
                    Label(if (state.allyCount >= 5) "team full" else "none")
                }
            } else {
                val shown = suggestions.take(if (showAll) 8 else 5)
                itemsIndexed(shown, key = { _, s -> "line-${s.heroId}-${s.lane}" }) { index, s ->
                    val key = suggestionKey(s)
                    val expanded = expandedKey == key
                    val rowModifier = Modifier.animateItem(
                        placementSpec = if (reduced) null else Motion.reorder(),
                        fadeInSpec = if (reduced) Motion.instant() else tween(160, easing = Motion.EaseOut),
                        fadeOutSpec = if (reduced) Motion.instant() else tween(120, easing = Motion.EaseOut),
                    )
                    val onToggle = { expandedKey = if (expanded) null else key }
                    if (compact) {
                        CompactSuggestionRow(
                            suggestion = s,
                            model = model,
                            narrow = narrow,
                            expanded = expanded,
                            onToggle = onToggle,
                            onOpenHero = { actions.inspect(it) },
                            onPick = { actions.addWithLane(s.heroId, s.lane) },
                            modifier = rowModifier,
                        )
                    } else if (index == 0) {
                        LeadSuggestionRow(
                            suggestion = s,
                            model = model,
                            expanded = expanded,
                            onToggle = onToggle,
                            onOpenHero = { actions.inspect(it) },
                            onPick = { actions.addWithLane(s.heroId, s.lane) },
                            modifier = rowModifier,
                        )
                    } else {
                        OtherSuggestionRow(
                            rank = index + 1,
                            suggestion = s,
                            model = model,
                            expanded = expanded,
                            onToggle = onToggle,
                            onOpenHero = { actions.inspect(it) },
                            onPick = { actions.addWithLane(s.heroId, s.lane) },
                            modifier = rowModifier,
                        )
                    }
                }
                if (!showAll && suggestions.size > 5) {
                    item(key = "showMore") {
                        Button(
                            kind = ButtonKind.Text,
                            text = "Show ${minOf(3, suggestions.size - 5)} more",
                            onClick = { showAll = true },
                        )
                    }
                }
            }
        }
        item(key = "bottom") { Spacer(Modifier.height(Space.s8)) }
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
            .animateContentSize(if (reduced) snap<androidx.compose.ui.unit.IntSize>() else Motion.expand<androidx.compose.ui.unit.IntSize>()),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().height(Sizes.overlayLeadLine).padding(end = Space.s8),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(Sizes.rule).fillMaxHeight().background(Ink.c.accent))
            Spacer(Modifier.width(Space.s8))
            HeroHead(heroId = suggestion.heroId, size = Sizes.rowHead)
            Spacer(Modifier.width(Space.s8))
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
                    Spacer(Modifier.width(Space.s8))
                    TierText(rank = suggestion.tier?.tierRank)
                    if (suggestion.offMeta) {
                        Spacer(Modifier.width(Space.s4))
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
            Spacer(Modifier.width(Space.s4))
            Column(horizontalAlignment = Alignment.End) {
                Score(value = suggestion.score, style = T.numL, animated = true)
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
                modifier = Modifier.padding(start = Sizes.indent, end = Space.s8, bottom = Space.s8),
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
            .animateContentSize(if (reduced) snap<androidx.compose.ui.unit.IntSize>() else Motion.expand<androidx.compose.ui.unit.IntSize>()),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = Sizes.overlayLine),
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
            Spacer(Modifier.width(Space.s8))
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
                        Spacer(Modifier.width(Space.s4))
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
            Spacer(Modifier.width(Space.s4))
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
                modifier = Modifier.padding(start = Sizes.indent, end = Space.s8, bottom = Space.s8),
            )
        }
        Hairline()
    }
}

@Composable
private fun CompactSuggestionRow(
    suggestion: Suggestion,
    model: LensModel,
    narrow: Boolean,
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
            .animateContentSize(if (reduced) snap<androidx.compose.ui.unit.IntSize>() else Motion.expand<androidx.compose.ui.unit.IntSize>()),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = Sizes.overlayCompactLine)
                .padding(horizontal = Space.s4),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.s8),
        ) {
            HeroHead(heroId = suggestion.heroId, size = Sizes.rowHead)
            if (narrow) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = suggestion.name,
                        style = T.nameS,
                        color = Ink.c.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Space.s4),
                    ) {
                        LaneCode(lane = suggestion.lane)
                        if (suggestion.offMeta) Label(text = "off", color = Ink.c.amber)
                    }
                }
            } else {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = suggestion.name,
                            style = T.nameS,
                            color = Ink.c.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Spacer(Modifier.width(Space.s8))
                        LaneCode(lane = suggestion.lane)
                        if (suggestion.offMeta) {
                            Spacer(Modifier.width(Space.s4))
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
            }
            Score(value = suggestion.score, style = T.numM, animated = true)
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
                modifier = Modifier.padding(start = Sizes.indent, end = Space.s8, bottom = Space.s8),
            )
        }
        Hairline()
    }
}

@Composable
internal fun PicksBansSwitch(
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.height(Sizes.overlaySwitch),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s8),
    ) {
        listOf("picks", "bans").forEachIndexed { index, item ->
            if (index > 0) {
                Box(Modifier.width(1.dp).height(Space.s12).background(Ink.c.hair))
            }
            val isSelected = item == selected
            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(IntrinsicSize.Min)
                    .semantics { this.selected = isSelected }
                    .tap { onSelect(item) }
                    .padding(horizontal = Space.s4),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = item,
                    style = T.label,
                    color = if (isSelected) Ink.c.ink else Ink.c.ink3,
                    maxLines = 1,
                )
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(if (isSelected) Ink.c.ink else Color.Transparent),
                )
            }
        }
    }
}

@Composable
internal fun BansTab(
    state: DraftState,
    analysis: DraftAnalysis?,
    actions: PanelActions,
    modifier: Modifier = Modifier,
) {
    val nextSlot = state.nextBanSlot()
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = Space.overlay, vertical = Space.s8),
        verticalArrangement = Arrangement.spacedBy(Space.s4),
    ) {
        item(key = "head") {
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = Sizes.overlaySwitch),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Label("ban priority")
                Spacer(Modifier.weight(1f))
                Label("${state.banCount}/10")
            }
        }
        if (analysis == null) {
            item(key = "skeleton") { Skeleton() }
        } else {
            val bans = analysis.bans
            if (bans.isEmpty()) {
                item(key = "empty") { Label("none") }
            } else {
                items(bans, key = { "ban-${it.heroId}" }) { candidate ->
                    BanPriorityRow(
                        candidate = candidate,
                        canBan = nextSlot >= 0,
                        onInspect = { actions.inspect(candidate.heroId) },
                        onAdd = { actions.add(candidate.heroId, AddTarget.BAN, null) },
                    )
                }
            }
        }
        item(key = "bottom") { Spacer(Modifier.height(Space.s8)) }
    }
}

@Composable
private fun BanPriorityRow(
    candidate: BanCandidate,
    canBan: Boolean,
    onInspect: () -> Unit,
    onAdd: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = Sizes.overlayCompactLine),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s8),
    ) {
        Box(
            modifier = Modifier
                .semantics {
                    contentDescription = "Inspect ${candidate.name}"
                    role = Role.Button
                }
                .tap { onInspect() },
        ) {
            HeroHead(heroId = candidate.heroId, size = Sizes.overlaySlotHead)
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = candidate.name,
                style = T.nameS,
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
        Score(value = candidate.score, style = T.numM, animated = true)
        IconBtn(
            icon = Icn.Add,
            desc = "Ban ${candidate.name}",
            onClick = onAdd,
            enabled = canBan,
        )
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
            OverlayBarRow(label = label, value = value, scale = scale)
        }
        val evidence = suggestion.evidence.take(4)
        if (evidence.isEmpty()) {
            Text(text = "none", style = T.small, color = Ink.c.ink3)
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
        Text(text = mono, style = T.numM, color = Ink.c.ink2)
        Button(
            kind = ButtonKind.Text,
            text = "Open hero",
            onClick = { onOpenHero(suggestion.heroId) },
            compact = true,
        )
    }
}

@Composable
private fun OverlayBarRow(label: String, value: Double, scale: Double) {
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
        androidx.compose.foundation.Canvas(Modifier.weight(1f).height(Space.s4)) {
            val centerX = size.width / 2f
            drawLine(
                color = hair,
                start = androidx.compose.ui.geometry.Offset(centerX, 0f),
                end = androidx.compose.ui.geometry.Offset(centerX, size.height),
                strokeWidth = 1.dp.toPx(),
            )
            val frac = (abs(value) / scale).coerceIn(0.0, 1.0).toFloat()
            val len = centerX * frac
            if (value >= 0) {
                drawRect(
                    color = accent,
                    topLeft = androidx.compose.ui.geometry.Offset(centerX, 0f),
                    size = androidx.compose.ui.geometry.Size(len, size.height),
                )
            } else {
                drawRect(
                    color = ember,
                    topLeft = androidx.compose.ui.geometry.Offset(centerX - len, 0f),
                    size = androidx.compose.ui.geometry.Size(len, size.height),
                )
            }
        }
        Box(Modifier.width(Sizes.figureCol), contentAlignment = Alignment.CenterEnd) {
            Delta(value = value, style = T.numM)
        }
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
            Label(text = "comp  ${formatScore(score)}")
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
                compact = true,
            )
        }
        result.warnings.firstOrNull()?.let { warning ->
            Text(text = warning, style = T.small, color = Ink.c.amber)
        }
    }
}





@Composable
internal fun HeroesTab(
    bundle: BundleData,
    model: LensModel,
    state: DraftState,
    target: AddTarget,
    targetSlot: Int?,
    query: String,
    onQuery: (String) -> Unit,
    laneFilter: Int?,
    onLaneFilter: (Int?) -> Unit,
    availableOnly: Boolean,
    onAvailableOnly: (Boolean) -> Unit,
    onTarget: (AddTarget) -> Unit,
    onClearSlot: () -> Unit,
    actions: PanelActions,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Space.overlay, vertical = Space.s4),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.s8),
        ) {
            TextChoice(
                items = AddTarget.entries.map { it.label },
                selected = target.label,
                onSelect = { label ->
                    AddTarget.entries.firstOrNull { it.label == label }?.let(onTarget)
                },
                modifier = Modifier.weight(1f),
            )
            if (targetSlot != null) {
                Button(
                    kind = ButtonKind.Text,
                    text = "#${targetSlot + 1} ×",
                    onClick = onClearSlot,
                    compact = true,
                )
            }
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
            onPickHero = { id -> actions.add(id, target, targetSlot) },
            onInspect = actions.inspect,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        )
    }
}





internal fun filterHeroes(
    bundle: BundleData,
    model: LensModel,
    query: String,
    laneFilter: Int?,
    availableOnly: Boolean,
    taken: Set<Int>,
): List<Hero> {
    val laneOk: (Hero) -> Boolean = { hero ->
        laneFilter == null ||
            hero.laneIds.contains(laneFilter) ||
            model.placementsOf(hero.id).containsKey(laneFilter)
    }
    if (query.isEmpty()) {
        return bundle.heroes.asSequence()
            .filter(laneOk)
            .filter { hero -> !availableOnly || hero.id !in taken }
            .sortedWith(compareBy<Hero> { bundle.tierlist.bestRank(it.id) ?: Int.MAX_VALUE }.thenBy { it.name })
            .toList()
    }
    return matchHeroes(bundle, query, taken).asSequence()
        .mapNotNull { bundle.byId[it.heroId] }
        .filter(laneOk)
        .filter { hero -> !availableOnly || hero.id !in taken }
        .toList()
}

@Composable
internal fun HeroGridBrowser(
    bundle: BundleData,
    model: LensModel,
    state: DraftState,
    query: String,
    onQuery: (String) -> Unit,
    laneFilter: Int?,
    onLaneFilter: (Int?) -> Unit,
    availableOnly: Boolean,
    onAvailableOnly: (Boolean) -> Unit,
    onPickHero: (Int) -> Unit,
    onInspect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    autoFocus: Boolean = false,
    tapTakenInspects: Boolean = true,
) {
    val taken = state.pickedIds + state.bannedIds
    val heroes = remember(query, laneFilter, availableOnly, taken, bundle, model) {
        filterHeroes(bundle, model, query, laneFilter, availableOnly, taken)
    }
    Column(modifier.fillMaxSize()) {
        Field(
            value = query,
            onValueChange = onQuery,
            hint = "Search",
            modifier = Modifier.fillMaxWidth().padding(horizontal = Space.overlay),
            leadingIcon = Icn.Search,
            autoFocus = autoFocus,
            trailing = {
                if (query.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .size(Sizes.overlayTap)
                            .semantics {
                                contentDescription = "Clear search"
                                role = Role.Button
                            }
                            .tap { onQuery("") },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icn.Close,
                            contentDescription = null,
                            tint = Ink.c.ink3,
                            modifier = Modifier.size(Space.s16),
                        )
                    }
                }
            },
        )
        Spacer(Modifier.height(Space.s8))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Space.overlay),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.s8),
        ) {
            val laneItems = listOf("all") + EngineConfig.LANE_IDS.map { overlayLaneCode(it) }
            TextChoice(
                items = laneItems,
                selected = laneFilter?.let { overlayLaneCode(it) } ?: "all",
                onSelect = { item ->
                    val lane = if (item == "all") {
                        null
                    } else {
                        EngineConfig.LANE_IDS.firstOrNull { overlayLaneCode(it) == item }
                    }
                    onLaneFilter(lane)
                },
                modifier = Modifier.weight(1f),
            )
            TextChoice(
                items = listOf("free", "all"),
                selected = if (availableOnly) "free" else "all",
                onSelect = { onAvailableOnly(it == "free") },
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Space.overlay, vertical = Space.s4),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Label("${heroes.size} heroes")
            Spacer(Modifier.weight(1f))
            Label("tap add · hold info")
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(5),
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(horizontal = Space.overlay, vertical = Space.s4),
            horizontalArrangement = Arrangement.spacedBy(Space.s4),
            verticalArrangement = Arrangement.spacedBy(Space.s8),
        ) {
            items(heroes, key = { it.id }) { hero ->
                val isTaken = hero.id in taken
                HeroGridTile(
                    hero = hero,
                    tierRank = bundle.tierlist.bestRank(hero.id),
                    dim = isTaken,
                    onTap = {
                        if (isTaken) {
                            if (tapTakenInspects) onInspect(hero.id)
                        } else {
                            onPickHero(hero.id)
                        }
                    },
                    onLongPress = { onInspect(hero.id) },
                )
            }
        }
    }
}

@Composable
private fun HeroGridTile(
    hero: Hero,
    tierRank: Int?,
    dim: Boolean,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .semantics {
                contentDescription = if (dim) "${hero.name}, in draft" else "${hero.name}, add"
                role = Role.Button
            }
            .pointerInput(hero.id) {
                detectTapGestures(
                    onTap = { onTap() },
                    onLongPress = { onLongPress() },
                )
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        HeroHead(heroId = hero.id, size = Sizes.slot, dim = dim)
        Spacer(Modifier.height(Space.s4))
        Text(
            text = hero.name,
            style = T.label,
            color = if (dim) Ink.c.ink3 else Ink.c.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        if (tierRank != null) {
            TierText(rank = tierRank)
        }
    }
}





@Composable
internal fun IntelTab(
    bundle: BundleData,
    model: LensModel,
    state: DraftState,
    analysis: DraftAnalysis?,
    actions: PanelActions,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = Space.overlay, vertical = Space.s8),
        verticalArrangement = Arrangement.spacedBy(Space.s8),
    ) {
        item(key = "win") {
            WinSummary(analysis?.win, state)
        }
        analysis?.shape?.let { shape ->
            item(key = "shape") { ShapeSummary(shape) }
        }

        val enemies = state.enemies.filterNotNull()
        if (enemies.isNotEmpty()) {
            item(key = "counter-head") {
                Hairline()
                Spacer(Modifier.height(Space.s4))
                Label("counter picks")
            }
            items(enemies, key = { "counter-$it" }) { enemyId ->
                CounterPickRow(bundle, model, state, enemyId, actions)
            }
        }

        if (state.allyCount > 0) {
            item(key = "synergy-head") {
                Hairline()
                Spacer(Modifier.height(Space.s4))
                Label("best with your team")
            }
            item(key = "synergy") {
                SynergySummary(bundle, model, state, actions)
            }
        }

        analysis?.bans?.takeIf { it.isNotEmpty() }?.let { bans ->
            item(key = "ban-head") {
                Hairline()
                Spacer(Modifier.height(Space.s4))
                Label("ban priority")
            }
            items(bans.take(3), key = { "ban-${it.heroId}" }) { candidate ->
                BanSummaryRow(bundle, candidate, actions)
            }
        }

        analysis?.threats?.takeIf { it.isNotEmpty() }?.let { threats ->
            item(key = "threat-head") {
                Hairline()
                Spacer(Modifier.height(Space.s4))
                Label("threats")
            }
            items(threats, key = { "threat-${it.enemyId}-${it.lane}" }) { threat ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics {
                            contentDescription = "Inspect threat ${bundle.byId[threat.enemyId]?.name ?: threat.enemyId}"
                            role = Role.Button
                        }
                        .tap { actions.inspect(threat.enemyId) },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Space.s8),
                ) {
                    HeroHead(heroId = threat.enemyId, size = Sizes.miniHead)
                    Text(
                        text = threat.text,
                        style = T.small,
                        color = Ink.c.ink2,
                        modifier = Modifier.weight(1f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    threat.lane?.let { LaneCode(lane = it) }
                }
            }
        }

        analysis?.warnings?.takeIf { it.isNotEmpty() }?.let { warnings ->
            item(key = "warnings") {
                Text(
                    text = warnings.take(3).joinToString(" · "),
                    style = T.small,
                    color = Ink.c.amber,
                )
            }
        }
        item(key = "bottom") { Spacer(Modifier.height(Space.s8)) }
    }
}

@Composable
private fun WinSummary(win: WinResult?, state: DraftState) {
    Column(verticalArrangement = Arrangement.spacedBy(Space.s8)) {
        Label("win")
        if (win == null) {
            Tide(pA = null, modifier = Modifier.fillMaxWidth(), height = Sizes.tideSheet)
            Label("pick more heroes")
            Label("${state.allyCount}/5 vs ${state.enemyCount}/5")
            return@Column
        }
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
        Tide(pA = win.pA.toFloat(), modifier = Modifier.fillMaxWidth(), height = Sizes.tideSheet)
        Text(text = win.verdict, style = T.name, color = Ink.c.ink, maxLines = 2)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "10-90  ${(win.band10 * 100).roundToInt()}–${(win.band90 * 100).roundToInt()}",
                style = T.label,
                color = Ink.c.ink2,
                maxLines = 1,
            )
            Spacer(Modifier.weight(1f))
            Pips(confidence = win.confidence)
            Spacer(Modifier.width(Space.s8))
            Label("${(win.coverage * 100).roundToInt()}% coverage")
        }
        val components = listOf(
            "strength" to win.components.strength,
            "counter" to win.components.counter,
            "synergy" to win.components.synergy,
            "comp" to win.components.composition,
        )
        val maxAbs = components.maxOfOrNull { abs(it.second) }?.coerceAtLeast(1.0) ?: 1.0
        components.forEach { (label, value) ->
            OverlayBarRow(label = label, value = value, scale = maxAbs)
        }
    }
}

@Composable
private fun ShapeSummary(shape: TeamShape) {
    Column(verticalArrangement = Arrangement.spacedBy(Space.s4)) {
        Hairline()
        Spacer(Modifier.height(Space.s4))
        Label("shape")
        Text(
            text = "${shape.identity.joinToString(" ")}  ${shape.coverage}/5",
            style = T.label,
            color = Ink.c.ink2,
        )
        shape.warnings.firstOrNull()?.let { warning ->
            Text(text = warning, style = T.small, color = Ink.c.amber)
        }
    }
}

@Composable
private fun CounterPickRow(
    bundle: BundleData,
    model: LensModel,
    state: DraftState,
    enemyId: Int,
    actions: PanelActions,
) {
    val taken = state.pickedIds + state.bannedIds
    val candidates = remember(enemyId, taken, bundle, model) {
        bundle.heroes.asSequence()
            .map { it.id }
            .filter { it != enemyId && it !in taken }
            .map { it to model.counterEdge(it, enemyId).value }
            .filter { it.second > 0.25 }
            .sortedByDescending { it.second }
            .take(3)
            .toList()
    }
    val enemyName = bundle.byId[enemyId]?.name ?: "#$enemyId"
    Column(verticalArrangement = Arrangement.spacedBy(Space.s4)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .semantics {
                    contentDescription = "Inspect $enemyName"
                    role = Role.Button
                }
                .tap { actions.inspect(enemyId) },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.s8),
        ) {
            HeroHead(heroId = enemyId, size = Sizes.miniHead)
            Label("$enemyName is countered by", modifier = Modifier.weight(1f))
        }
        if (candidates.isEmpty()) {
            Label("none")
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Space.s4),
            ) {
                candidates.forEach { (id, value) ->
                    CandidateTile(
                        heroId = id,
                        name = bundle.byId[id]?.name ?: "#$id",
                        value = value,
                        onClick = { actions.add(id, AddTarget.ALLY, null) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun SynergySummary(
    bundle: BundleData,
    model: LensModel,
    state: DraftState,
    actions: PanelActions,
) {
    val allies = state.allies.filterNotNull()
    val taken = state.pickedIds + state.bannedIds
    val candidates = remember(allies, taken, bundle, model) {
        bundle.heroes.asSequence()
            .map { it.id }
            .filter { it !in taken }
            .map { id -> id to allies.sumOf { ally -> model.synergyEdge(id, ally).value } }
            .filter { it.second > 0.2 }
            .sortedByDescending { it.second }
            .take(3)
            .toList()
    }
    if (allies.isEmpty()) {
        Label("no allies")
        return
    }
    if (candidates.isEmpty()) {
        Label("none")
        return
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Space.s4),
    ) {
        candidates.forEach { (id, value) ->
            CandidateTile(
                heroId = id,
                name = bundle.byId[id]?.name ?: "#$id",
                value = value,
                onClick = { actions.add(id, AddTarget.ALLY, null) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun CandidateTile(
    heroId: Int,
    name: String,
    value: Double,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(Corners.r8)
            .background(Ink.c.raised)
            .semantics {
                contentDescription = "Pick $name"
                role = Role.Button
            }
            .tap { onClick() }
            .padding(Space.s4),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Space.s4),
    ) {
        HeroHead(heroId = heroId, size = Sizes.miniHead)
        Text(
            text = name,
            style = T.label,
            color = Ink.c.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Delta(value = value, style = T.label)
    }
}

@Composable
private fun BanSummaryRow(
    bundle: BundleData,
    candidate: BanCandidate,
    actions: PanelActions,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s8),
    ) {
        Box(
            modifier = Modifier
                .semantics {
                    contentDescription = "Inspect ${candidate.name}"
                    role = Role.Button
                }
                .tap { actions.inspect(candidate.heroId) },
        ) {
            HeroHead(heroId = candidate.heroId, size = Sizes.overlaySlotHead)
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = candidate.name,
                style = T.nameS,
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
        Button(
            kind = ButtonKind.Outline,
            text = "Ban",
            onClick = { actions.add(candidate.heroId, AddTarget.BAN, null) },
            compact = true,
        )
    }
}
