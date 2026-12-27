@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.draftniga.app.overlay

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.draftniga.app.data.BundleData
import com.draftniga.app.draft.DraftState
import com.draftniga.app.scoring.EngineConfig
import com.draftniga.app.scoring.LensModel
import com.draftniga.app.ui.components.Button
import com.draftniga.app.ui.components.ButtonKind
import com.draftniga.app.ui.components.Delta
import com.draftniga.app.ui.components.HeroHead
import com.draftniga.app.ui.components.Icn
import com.draftniga.app.ui.components.IconBtn
import com.draftniga.app.ui.components.Label
import com.draftniga.app.ui.components.LocalBundle
import com.draftniga.app.ui.components.TierText
import com.draftniga.app.ui.components.formatScore
import com.draftniga.app.ui.components.formatSigned
import com.draftniga.app.ui.components.tap
import com.draftniga.app.ui.theme.Corners
import com.draftniga.app.ui.theme.Ink
import com.draftniga.app.ui.theme.Radius
import com.draftniga.app.ui.theme.Sizes
import com.draftniga.app.ui.theme.Space
import com.draftniga.app.ui.theme.T

@Composable
internal fun HeroSheet(
    bundle: BundleData,
    model: LensModel,
    heroId: Int,
    state: DraftState,
    actions: PanelActions,
    onClose: () -> Unit,
) {
    val hero = bundle.byId[heroId] ?: return
    val frame = model.frameOf(heroId)
    val tier = bundle.tierlist.bestRank(heroId)
    val inDraft = heroId in state.pickedIds || heroId in state.bannedIds
    val counters = remember(heroId, model) { topCounter(model, bundle, heroId, positive = true) }
    val weakTo = remember(heroId, model) { topCounter(model, bundle, heroId, positive = false) }
    val synergy = remember(heroId, model) { topSynergy(model, bundle, heroId) }

    val hair = Ink.c.hair
    val surface = Ink.c.surface
    Box(Modifier.fillMaxSize().background(Ink.c.bg.copy(alpha = 0.62f))) {
        Box(Modifier.fillMaxSize().tap { onClose() })
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .widthIn(max = Sizes.maxDraftWidth)
                .fillMaxHeight(0.94f)
                .padding(Space.s12)
                .clip(Corners.r12)
                .background(surface)
                .drawBehind {
                    val stroke = 1.dp.toPx()
                    drawRoundRect(
                        color = hair,
                        topLeft = Offset(stroke / 2f, stroke / 2f),
                        size = Size(size.width - stroke, size.height - stroke),
                        cornerRadius = CornerRadius(Radius.r12.toPx()),
                        style = Stroke(stroke),
                    )
                }
                .pointerInput(Unit) { detectTapGestures { } },
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(Space.s12),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HeroHead(heroId = heroId, size = Sizes.sheetHead, shape = Corners.r12)
                Spacer(Modifier.width(Space.s8))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = hero.name,
                        style = T.name,
                        color = Ink.c.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Space.s8),
                    ) {
                        TierText(rank = tier)
                        hero.roleIds.take(2).forEach { role ->
                            Label(text = (EngineConfig.ROLE_NAMES[role] ?: "?").lowercase())
                        }
                    }
                }
                IconBtn(icon = Icn.Close, desc = "Close hero", onClick = onClose)
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Space.s12),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.s8),
            ) {
                StatText("wr ${formatScore(frame.wr)}")
                StatText("pick ${formatScore(frame.pickRate * 100)}")
                StatText("ban ${formatScore(frame.banRate * 100)}")
                if (frame.trend != 0.0) {
                    StatText("trend ${formatSigned(frame.trend, 2)}")
                }
            }
            Spacer(Modifier.height(Space.s4))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Space.s12),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.s8),
            ) {
                Label("lanes")
                hero.laneIds.forEach { lane ->
                    Text(
                        text = EngineConfig.laneName(lane).lowercase(),
                        style = T.label,
                        color = Ink.c.ink2,
                        maxLines = 1,
                    )
                }
            }
            Spacer(Modifier.height(Space.s8))
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Space.s12),
                verticalArrangement = Arrangement.spacedBy(Space.s8),
            ) {
                HeroEdgeSection("counters", counters, actions.inspect)
                HeroEdgeSection("weak to", weakTo, actions.inspect)
                HeroEdgeSection("synergy", synergy, actions.inspect)
                Spacer(Modifier.height(Space.s4))
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(Space.s12),
                horizontalArrangement = Arrangement.spacedBy(Space.s8),
                verticalArrangement = Arrangement.spacedBy(Space.s8),
            ) {
                Button(
                    kind = ButtonKind.Primary,
                    text = "Ally",
                    onClick = {
                        actions.add(heroId, AddTarget.ALLY, null)
                        onClose()
                    },
                    compact = true,
                )
                Button(
                    kind = ButtonKind.Outline,
                    text = "Enemy",
                    onClick = {
                        actions.add(heroId, AddTarget.ENEMY, null)
                        onClose()
                    },
                    compact = true,
                )
                Button(
                    kind = ButtonKind.Danger,
                    text = "Ban",
                    onClick = {
                        actions.add(heroId, AddTarget.BAN, null)
                        onClose()
                    },
                    compact = true,
                )
                if (inDraft) {
                    Button(
                        kind = ButtonKind.Text,
                        text = "Remove",
                        onClick = {
                            actions.remove(heroId)
                            onClose()
                        },
                        compact = true,
                    )
                }
                Button(
                    kind = ButtonKind.Text,
                    text = "Close",
                    onClick = onClose,
                    compact = true,
                )
            }
        }
    }
}

@Composable
private fun StatText(text: String) {
    Text(text = text, style = T.numM, color = Ink.c.ink2, maxLines = 1)
}

@Composable
private fun HeroEdgeSection(
    title: String,
    entries: List<Pair<Int, Double>>,
    onInspect: (Int) -> Unit,
) {
    val names = LocalBundle.current?.byId
    Column(verticalArrangement = Arrangement.spacedBy(Space.s4)) {
        Label(text = title)
        if (entries.isEmpty()) {
            Label(text = "none")
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Space.s4),
            ) {
                entries.forEach { (id, value) ->
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(Corners.r8)
                            .background(Ink.c.raised)
                            .tap { onInspect(id) }
                            .padding(Space.s4),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Space.s4),
                    ) {
                        HeroHead(heroId = id, size = Sizes.miniHead)
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = names?.get(id)?.name ?: "#$id",
                                style = T.label,
                                color = Ink.c.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Delta(value = value, style = T.label)
                        }
                    }
                }
            }
        }
    }
}

private fun topCounter(
    model: LensModel,
    bundle: BundleData,
    heroId: Int,
    positive: Boolean,
): List<Pair<Int, Double>> =
    bundle.heroes.asSequence()
        .map { it.id }
        .filter { it != heroId }
        .map { id ->
            val raw = model.counterEdge(heroId, id).value
            id to if (positive) raw else -raw
        }
        .filter { it.second > 0.25 }
        .sortedByDescending { it.second }
        .take(4)
        .toList()

private fun topSynergy(
    model: LensModel,
    bundle: BundleData,
    heroId: Int,
): List<Pair<Int, Double>> =
    bundle.heroes.asSequence()
        .map { it.id }
        .filter { it != heroId }
        .map { id -> id to model.synergyEdge(heroId, id).value }
        .filter { it.second > 0.25 }
        .sortedByDescending { it.second }
        .take(4)
        .toList()
