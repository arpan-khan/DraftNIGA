package com.draftniga.app.overlay

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.draftniga.app.R
import com.draftniga.app.data.BundleData
import com.draftniga.app.draft.DraftState
import com.draftniga.app.draft.DraftStore
import com.draftniga.app.draft.Phase
import com.draftniga.app.scoring.CompResult
import com.draftniga.app.scoring.DraftAnalysis
import com.draftniga.app.scoring.EngineConfig
import com.draftniga.app.scoring.LensModel
import com.draftniga.app.scoring.ScoringEngine
import com.draftniga.app.scoring.WinResult
import com.draftniga.app.ui.components.Button
import com.draftniga.app.ui.components.ButtonKind
import com.draftniga.app.ui.components.Hairline
import com.draftniga.app.ui.components.HeroHead
import com.draftniga.app.ui.components.Icn
import com.draftniga.app.ui.components.IconBtn
import com.draftniga.app.ui.components.Label
import com.draftniga.app.ui.components.MenuRow
import com.draftniga.app.ui.components.Skeleton
import com.draftniga.app.ui.components.TextTabs
import com.draftniga.app.ui.components.rememberTick
import com.draftniga.app.ui.components.Tide
import com.draftniga.app.ui.components.tap
import com.draftniga.app.ui.theme.Corners as ThemeCorners
import com.draftniga.app.ui.theme.Ink
import com.draftniga.app.ui.theme.LocalReducedMotion
import com.draftniga.app.ui.theme.Motion
import com.draftniga.app.ui.theme.Radius
import com.draftniga.app.ui.theme.Sizes
import com.draftniga.app.ui.theme.Space
import com.draftniga.app.ui.theme.T
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

internal fun overlayLaneCode(lane: Int?): String = when (lane) {
    null -> "all"
    else -> when (val name = EngineConfig.laneName(lane).lowercase()) {
        "jungle" -> "jg"
        else -> name
    }
}





@Composable
fun OverlayBubble(
    pA: Float?,
    pickCount: Int,
    topSuggestionKey: String?,
    onTap: () -> Unit,
    onDrag: (Float, Float) -> Unit,
    onDragEnd: () -> Unit,
) {
    val reduced = LocalReducedMotion.current
    val ink = Ink.c
    var touchCount by remember { mutableIntStateOf(0) }
    val idleAlpha = remember { Animatable(1f) }
    LaunchedEffect(touchCount, reduced) {
        idleAlpha.snapTo(1f)
        delay(3000)
        idleAlpha.animateTo(
            targetValue = 0.6f,
            animationSpec = if (reduced) Motion.instant() else tween(400, easing = Motion.EaseOut),
        )
    }

    val ping = remember { Animatable(0f) }
    var lastKey by remember { mutableStateOf(topSuggestionKey) }
    LaunchedEffect(topSuggestionKey, reduced) {
        val next = topSuggestionKey
        if (next != null && next != lastKey && !reduced) {
            ping.snapTo(0f)
            ping.animateTo(1f, tween(400, easing = Motion.EaseOut))
        }
        lastKey = next
    }

    fun touch() {
        touchCount += 1
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = idleAlpha.value }
            .semantics { contentDescription = "Open DraftNIGA"; role = Role.Button }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { touch() },
                    onDragEnd = { onDragEnd() },
                    onDragCancel = { onDragEnd() },
                ) { change, drag ->
                    change.consume()
                    onDrag(drag.x, drag.y)
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = { touch() },
                    onTap = { onTap() },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        val accent = ink.accent
        Canvas(Modifier.fillMaxSize()) {
            val progress = ping.value
            if (progress > 0f && progress < 1f) {
                val minDim = size.minDimension
                val start = minDim * (Sizes.bubble.value / 60f) / 2f
                val radius = start + Sizes.bubblePing.toPx() * progress
                drawCircle(
                    color = accent.copy(alpha = (1f - progress) * 0.6f),
                    radius = radius,
                    style = Stroke(width = 1.5.dp.toPx()),
                )
            }
        }
        val surface = ink.surface.copy(alpha = 0.94f)
        val track = ink.hair
        val ember = ink.ember
        Box(
            modifier = Modifier
                .size(Sizes.bubble)
                .clip(ThemeCorners.circle),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = 1.5.dp.toPx()
                val inset = stroke / 2f
                val arcSize = Size(size.width - stroke, size.height - stroke)
                val topLeft = Offset(inset, inset)
                drawCircle(color = surface, radius = size.minDimension / 2f)
                drawArc(
                    color = track,
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke),
                )
                if (pA != null) {
                    val clamped = pA.coerceIn(0f, 1f)
                    val sweep = clamped * 360f
                    drawArc(
                        color = accent,
                        startAngle = -90f,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = stroke, cap = StrokeCap.Butt),
                    )
                    if (sweep < 360f) {
                        drawArc(
                            color = ember,
                            startAngle = -90f + sweep,
                            sweepAngle = 360f - sweep,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = stroke, cap = StrokeCap.Butt),
                        )
                    }
                }
            }
            if (pA != null) {
                val pct = (pA.coerceIn(0f, 1f) * 100f).roundToInt()
                Text(
                    text = "$pct",
                    style = T.numM.copy(fontWeight = FontWeight.Medium),
                    color = ink.ink,
                    maxLines = 1,
                )
            } else {
                Text(
                    text = "${pickCount.coerceIn(0, 10)}/10",
                    style = T.label,
                    color = ink.ink2,
                    maxLines = 1,
                )
            }
        }
    }
}





internal enum class AddTarget(val label: String) {
    ALLY("ally"),
    ENEMY("enemy"),
    BAN("ban"),
}

internal enum class OverlayTab(val label: String) {
    BOARD("Board"),
    PICKS("Picks"),
    HEROES("Heroes"),
    INTEL("Intel"),
}

internal class PanelActions(
    val add: (Int, AddTarget, Int?) -> Unit,
    val addWithLane: (Int, Int) -> Unit,
    val inspect: (Int) -> Unit,
    val remove: (Int) -> Unit,
    val cycleLane: (Boolean, Int) -> Unit,
    val clearTeam: (Boolean) -> Unit,
    val clearBans: () -> Unit,
    val focusLane: (Int?) -> Unit,
    val pickSlot: (AddTarget, Int) -> Unit,
    val buildComp: () -> Unit,
    val applyComp: (CompResult) -> Unit,
    val dismissComp: () -> Unit,
)





@Composable
fun OverlayPanel(
    bundle: BundleData?,
    engine: ScoringEngine?,
    lens: Int?,
    onLensChange: (Int?) -> Unit = {},
    onMinimize: () -> Unit,
    onClose: () -> Unit,
    onOpenApp: () -> Unit,
    onDrag: (Float, Float) -> Unit,
    onDragEnd: () -> Unit,
    onSearchModeChange: (Boolean) -> Unit = {},
) {
    val reduced = LocalReducedMotion.current
    val enter = remember { Animatable(0f) }
    var lensMenuOpen by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        enter.animateTo(
            targetValue = 1f,
            animationSpec = if (reduced) Motion.instant() else Motion.quick(),
        )
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = enter.value
                val scale = if (reduced) 1f else 0.98f + 0.02f * enter.value
                scaleX = scale
                scaleY = scale
            },
        contentAlignment = Alignment.Center,
    ) {
        val shape = ThemeCorners.r12
        val surface = Ink.c.surface.copy(alpha = 0.96f)
        val hair = Ink.c.hair
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .clip(shape)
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
                },
        ) {
            val onLensClick = { lensMenuOpen = true }
            if (bundle == null || engine == null) {
                LoadingPanel(lens, onLensClick, onMinimize, onClose, onOpenApp, onDrag, onDragEnd)
            } else {
                PanelContent(
                    bundle,
                    engine,
                    lens,
                    onLensClick,
                    onMinimize,
                    onClose,
                    onOpenApp,
                    onDrag,
                    onDragEnd,
                    onSearchModeChange,
                )
            }
            if (lensMenuOpen) {
                LensMenuOverlay(
                    lens = lens,
                    maxHeight = (maxHeight - Sizes.panelHeader - Space.s8).coerceAtLeast(0.dp),
                    onDismiss = { lensMenuOpen = false },
                    onPick = { picked ->
                        lensMenuOpen = false
                        onLensChange(picked)
                    },
                )
            }
        }
    }
}

@Composable
private fun LensMenuOverlay(
    lens: Int?,
    maxHeight: androidx.compose.ui.unit.Dp,
    onDismiss: () -> Unit,
    onPick: (Int?) -> Unit,
) {
    val surface = Ink.c.surface
    val hair = Ink.c.hair
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) { detectTapGestures { onDismiss() } },
        )
        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = Space.s12, end = Space.s12, top = Sizes.panelHeader + Space.s4)
                .widthIn(min = 180.dp, max = 220.dp)
                .heightIn(max = maxHeight)
                .clip(ThemeCorners.r8)
                .background(surface)
                .drawBehind {
                    val stroke = 1.dp.toPx()
                    drawRoundRect(
                        color = hair,
                        topLeft = Offset(stroke / 2f, stroke / 2f),
                        size = Size(size.width - stroke, size.height - stroke),
                        cornerRadius = CornerRadius(Radius.r8.toPx()),
                        style = Stroke(width = stroke),
                    )
                }
                .verticalScroll(rememberScrollState())
                .padding(vertical = Space.s4),
        ) {
            MenuRow(
                text = "auto",
                onClick = { onPick(null) },
                selected = lens == null,
            )
            EngineConfig.UI_BRACKETS.forEach { bracket ->
                MenuRow(
                    text = EngineConfig.bracketLabel(bracket),
                    onClick = { onPick(bracket) },
                    selected = lens == bracket,
                )
            }
        }
    }
}

@Composable
private fun LoadingPanel(
    lens: Int?,
    onLensClick: () -> Unit,
    onMinimize: () -> Unit,
    onClose: () -> Unit,
    onOpenApp: () -> Unit,
    onDrag: (Float, Float) -> Unit,
    onDragEnd: () -> Unit,
) {
    val state by DraftStore.state.collectAsState()
    Column(Modifier.fillMaxSize()) {
        PanelHeader(
            state = state,
            lens = lens,
            onLensClick = onLensClick,
            win = null,
            showIntel = false,
            intelActive = false,
            onIntel = {},
            onMinimize = onMinimize,
            onClose = onClose,
            onOpenApp = onOpenApp,
            onDrag = onDrag,
            onDragEnd = onDragEnd,
        )
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(
                modifier = Modifier.width(Sizes.leadLine),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Skeleton()
                Spacer(Modifier.height(Space.s12))
                Label("loading")
            }
        }
    }
}

@Composable
private fun PanelContent(
    bundle: BundleData,
    engine: ScoringEngine,
    lens: Int?,
    onLensClick: () -> Unit,
    onMinimize: () -> Unit,
    onClose: () -> Unit,
    onOpenApp: () -> Unit,
    onDrag: (Float, Float) -> Unit,
    onDragEnd: () -> Unit,
    onSearchModeChange: (Boolean) -> Unit,
) {
    val reduced = LocalReducedMotion.current
    val state by DraftStore.state.collectAsState()
    val scope = rememberCoroutineScope()
    val tick = rememberTick()
    val model = remember(lens, engine) { engine.model(lens) }

    var tab by remember { mutableStateOf(OverlayTab.PICKS) }
    var target by remember { mutableStateOf(AddTarget.ALLY) }
    var targetSlot by remember { mutableStateOf<Int?>(null) }
    var query by remember { mutableStateOf("") }
    var laneFilter by remember { mutableStateOf<Int?>(null) }
    var availableOnly by remember { mutableStateOf(true) }
    var searchTarget by remember { mutableStateOf<SlotTarget?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var searchBrowseAll by remember { mutableStateOf(false) }
    var searchLaneFilter by remember { mutableStateOf<Int?>(null) }
    var searchAvailableOnly by remember { mutableStateOf(true) }
    var landscapeIntel by remember { mutableStateOf(false) }
    var rightBans by remember { mutableStateOf(false) }
    var inspectId by remember { mutableStateOf<Int?>(null) }
    var lastInspect by remember { mutableStateOf(0) }
    var toastText by remember { mutableStateOf<String?>(null) }
    var toastId by remember { mutableIntStateOf(0) }
    var comp by remember { mutableStateOf<CompResult?>(null) }
    var compBusy by remember { mutableStateOf(false) }

    LaunchedEffect(toastId) {
        if (toastText != null) {
            delay(1500)
            toastText = null
        }
    }
    LaunchedEffect(inspectId) {
        inspectId?.let { lastInspect = it }
    }

    val analysis by produceState<DraftAnalysis?>(
        initialValue = null,
        state.allies,
        state.enemies,
        state.bans,
        state.focusLane,
        lens,
        engine,
    ) {
        value = withContext(Dispatchers.Default) {
            runCatching { engine.analyze(state, lens, 10) }.getOrNull()
        }
    }

    fun notify(message: String) {
        toastText = message
        toastId += 1
    }

    fun add(id: Int, side: AddTarget, slot: Int?) {
        val hero = bundle.byId[id] ?: return
        if (id in state.pickedIds || id in state.bannedIds) {
            notify("${hero.name} is already in the draft")
            return
        }
        when (side) {
            AddTarget.ALLY -> {
                val index = slot?.takeIf { it in 0..4 } ?: state.nextAllySlot()
                if (index < 0) {
                    notify("Ally team is full")
                    return
                }
                DraftStore.placeAlly(id, index)
                notify("${hero.name} > ally ${index + 1}")
            }
            AddTarget.ENEMY -> {
                val index = slot?.takeIf { it in 0..4 } ?: state.nextEnemySlot()
                if (index < 0) {
                    notify("Enemy team is full")
                    return
                }
                DraftStore.placeEnemy(id, index)
                notify("${hero.name} > enemy ${index + 1}")
            }
            AddTarget.BAN -> {
                val index = slot?.takeIf { it in 0..9 } ?: state.nextBanSlot()
                if (index < 0) {
                    notify("All bans are used")
                    return
                }
                DraftStore.placeBan(id, index)
                notify("${hero.name} > ban ${index + 1}")
            }
        }
        tick()
        if (slot != null) targetSlot = null
    }

    fun openSlotSearch(side: AddTarget, slot: Int) {
        target = side
        targetSlot = slot
        searchTarget = SlotTarget(side, slot)
        searchQuery = ""
        searchBrowseAll = false
        searchLaneFilter = null
        searchAvailableOnly = true
        rightBans = side == AddTarget.BAN
        landscapeIntel = false
        onSearchModeChange(true)
    }

    fun closeSlotSearch() {
        if (searchTarget == null) return
        searchTarget = null
        searchQuery = ""
        searchBrowseAll = false
        onSearchModeChange(false)
    }

    fun pickSearchHero(heroId: Int, lane: Int?) {
        val slotTarget = searchTarget ?: return
        val hero = bundle.byId[heroId] ?: return
        if (heroId in state.pickedIds || heroId in state.bannedIds) {
            notify("${hero.name} is already in the draft")
            return
        }
        val slot = slotTarget.slot
        when (slotTarget.side) {
            AddTarget.ALLY -> {
                if (slot !in 0..4) {
                    notify("Ally team is full")
                    return
                }
                if (lane != null) DraftStore.placeAllyWithLane(heroId, slot, lane)
                else DraftStore.placeAlly(heroId, slot)
                notify(
                    "${hero.name} > ally ${slot + 1}" +
                        if (lane != null) " · ${EngineConfig.laneName(lane).lowercase()}" else "",
                )
            }
            AddTarget.ENEMY -> {
                if (slot !in 0..4) {
                    notify("Enemy team is full")
                    return
                }
                DraftStore.placeEnemy(heroId, slot)
                notify("${hero.name} > enemy ${slot + 1}")
            }
            AddTarget.BAN -> {
                if (slot !in 0..9) {
                    notify("All bans are used")
                    return
                }
                DraftStore.placeBan(heroId, slot)
                notify("${hero.name} > ban ${slot + 1}")
            }
        }
        tick()
        targetSlot = null
        closeSlotSearch()
    }

    val actions = PanelActions(
        add = { id, side, slot -> add(id, side, slot) },
        addWithLane = { id, lane ->
            val hero = bundle.byId[id]
            when {
                hero == null -> Unit
                id in state.pickedIds || id in state.bannedIds -> notify("${hero.name} is already in the draft")
                else -> {
                    val index = state.nextAllySlot()
                    if (index < 0) {
                        notify("Ally team is full")
                    } else {
                        DraftStore.placeAllyWithLane(id, index, lane)
                        tick()
                        notify("${hero.name} > ally ${index + 1} · ${EngineConfig.laneName(lane).lowercase()}")
                    }
                }
            }
        },
        inspect = { inspectId = it },
        remove = { id ->
            val name = bundle.byId[id]?.name ?: "#$id"
            val ally = state.allies.indexOf(id)
            val enemy = state.enemies.indexOf(id)
            val ban = state.bans.indexOf(id)
            when {
                ally >= 0 -> DraftStore.clearAlly(ally)
                enemy >= 0 -> DraftStore.clearEnemy(enemy)
                ban >= 0 -> DraftStore.clearBan(ban)
            }
            if (ally >= 0 || enemy >= 0 || ban >= 0) {
                tick()
                notify("$name removed")
            }
        },
        cycleLane = { ally, index ->
            val current = if (ally) state.allyLanes.getOrNull(index) else state.enemyLanes.getOrNull(index)
            val next = when (current) {
                null -> 1
                5 -> null
                else -> current + 1
            }
            DraftStore.pinLane(ally, index, next)
        },
        clearTeam = { ally ->
            DraftStore.mutate { s ->
                if (ally) s.copy(allies = List(5) { null }, allyLanes = List(5) { null })
                else s.copy(enemies = List(5) { null }, enemyLanes = List(5) { null })
            }
            tick()
            notify(if (ally) "Ally team cleared" else "Enemy team cleared")
        },
        clearBans = {
            DraftStore.mutate { it.copy(bans = List(10) { null }) }
            tick()
            notify("Bans cleared")
        },
        focusLane = { DraftStore.setFocusLane(it) },
        pickSlot = { side, slot ->
            openSlotSearch(side, slot)
        },
        buildComp = {
            if (!compBusy) {
                compBusy = true
                scope.launch {
                    val result = withContext(Dispatchers.Default) {
                        runCatching { engine.suggestComp(state, lens) }.getOrNull()
                    }
                    comp = result
                    compBusy = false
                    when {
                        result == null -> notify("Comp build failed")
                        result.picks.isEmpty() -> notify("No comp found")
                    }
                }
            }
        },
        applyComp = { result ->
            DraftStore.applyComp(result.picks.map { it.heroId to it.lane })
            tick()
            comp = null
            notify("Auto comp applied")
        },
        dismissComp = { comp = null },
    )

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val landscape = maxWidth > maxHeight
        Column(Modifier.fillMaxSize()) {
            PanelHeader(
                state = state,
                lens = lens,
                onLensClick = onLensClick,
                win = analysis?.win,
                showIntel = landscape,
                intelActive = landscapeIntel,
                onIntel = {
                    landscapeIntel = !landscapeIntel
                },
                onMinimize = onMinimize,
                onClose = onClose,
                onOpenApp = onOpenApp,
                onDrag = onDrag,
                onDragEnd = onDragEnd,
            )
            PanelBody(
                bundle = bundle,
                model = model,
                state = state,
                analysis = analysis,
                tab = tab,
                onTab = { tab = it },
                target = target,
                targetSlot = targetSlot,
                onTarget = {
                    target = it
                    targetSlot = null
                },
                onClearSlot = { targetSlot = null },
                query = query,
                onQuery = { query = it },
                laneFilter = laneFilter,
                onLaneFilter = { laneFilter = it },
                availableOnly = availableOnly,
                onAvailableOnly = { availableOnly = it },
                comp = comp,
                compBusy = compBusy,
                actions = actions,
                landscape = landscape,
                showIntel = landscapeIntel,
                rightBans = rightBans,
                onRightBans = { rightBans = it },
                modifier = Modifier.weight(1f),
            )
        }

        searchTarget?.let { target ->
            SlotSearch(
                bundle = bundle,
                model = model,
                state = state,
                analysis = analysis,
                target = target,
                query = searchQuery,
                onQuery = { searchQuery = it },
                browseAll = searchBrowseAll,
                onBrowseAll = { searchBrowseAll = true },
                laneFilter = searchLaneFilter,
                onLaneFilter = { searchLaneFilter = it },
                availableOnly = searchAvailableOnly,
                onAvailableOnly = { searchAvailableOnly = it },
                onPick = { heroId, lane -> pickSearchHero(heroId, lane) },
                onInspect = { inspectId = it },
                onClose = { closeSlotSearch() },
            )
        }

        AnimatedVisibility(
            visible = inspectId != null,
            enter = fadeIn(tween(if (reduced) 80 else 160, easing = Motion.EaseOut)),
            exit = fadeOut(tween(if (reduced) 80 else 120, easing = Motion.EaseOut)),
        ) {
            if (lastInspect != 0) {
                HeroSheet(
                    bundle = bundle,
                    model = model,
                    heroId = lastInspect,
                    state = state,
                    actions = actions,
                    onClose = { inspectId = null },
                )
            }
        }

        OverlayToast(
            message = toastText,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = Space.s12),
        )
    }
}





@Composable
private fun PanelHeader(
    state: DraftState,
    lens: Int?,
    onLensClick: () -> Unit,
    win: WinResult?,
    showIntel: Boolean,
    intelActive: Boolean,
    onIntel: () -> Unit,
    onMinimize: () -> Unit,
    onClose: () -> Unit,
    onOpenApp: () -> Unit,
    onDrag: (Float, Float) -> Unit,
    onDragEnd: () -> Unit,
) {
    val lensLabel = when (lens) {
        null -> "auto"
        else -> EngineConfig.bracketLabel(lens).lowercase()
    }
    val info = "lens  $lensLabel · ${state.allyCount}a ${state.enemyCount}e ${state.banCount}b"
    val counts = "${state.allyCount}a ${state.enemyCount}e ${state.banCount}b"
    Box(Modifier.fillMaxWidth().height(Sizes.panelHeader)) {
        Row(
            modifier = Modifier.fillMaxSize().padding(start = Space.s12),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragEnd = { onDragEnd() },
                            onDragCancel = { onDragEnd() },
                        ) { change, drag ->
                            change.consume()
                            onDrag(drag.x, drag.y)
                        }
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_launcher_monochrome),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(Ink.c.ink),
                    modifier = Modifier.size(Sizes.panelMark),
                )
                Spacer(Modifier.width(Space.s8))
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .semantics { role = Role.Button }
                        .tap { onLensClick() }
                        .padding(horizontal = Space.s4),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = lensLabel,
                        style = T.label,
                        color = Ink.c.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.width(Space.s4))
                    Icon(
                        imageVector = Icn.ChevronDown,
                        contentDescription = null,
                        tint = Ink.c.ink3,
                        modifier = Modifier.size(12.dp),
                    )
                    Spacer(Modifier.width(Space.s8))
                    Text(
                        text = counts,
                        style = T.label,
                        color = Ink.c.ink2,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
            }
            if (win != null) {
                val allyPct = (win.pA * 100).roundToInt().coerceIn(0, 100)
                val enemyPct = 100 - allyPct
                Spacer(Modifier.width(Space.s8))
                Text(text = "$allyPct", style = T.numM, color = Ink.c.accentInk, maxLines = 1)
                Spacer(Modifier.width(Space.s8))
                Text(text = "$enemyPct", style = T.numM, color = Ink.c.ember, maxLines = 1)
            }
            HeaderAction(
                icon = Icn.Undo,
                desc = "Undo",
                onClick = { DraftStore.undo() },
                enabled = DraftStore.canUndo,
            )
            if (showIntel) {
                Button(
                    kind = ButtonKind.Text,
                    text = if (intelActive) "draft" else "intel",
                    onClick = onIntel,
                    compact = true,
                    contentColor = if (intelActive) Ink.c.ink else Ink.c.ink2,
                )
            }
            HeaderAction(Icn.External, "Open app", onOpenApp)
            HeaderAction(Icn.ChevronDown, "Minimize", onMinimize)
            HeaderAction(Icn.Close, "Close overlay", onClose)
        }
        Tide(
            pA = win?.pA?.toFloat(),
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
            height = Sizes.panelTide,
        )
    }
}

@Composable
private fun HeaderAction(
    icon: ImageVector,
    desc: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    val tint = if (enabled) Ink.c.ink2 else Ink.c.ink3.copy(alpha = 0.4f)
    Box(
        modifier = Modifier
            .size(Sizes.headerAction)
            .semantics {
                contentDescription = desc
                role = Role.Button
            }
            .tap(enabled) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(Sizes.panelGlyph),
        )
    }
}





@Composable
private fun PanelBody(
    bundle: BundleData,
    model: LensModel,
    state: DraftState,
    analysis: DraftAnalysis?,
    tab: OverlayTab,
    onTab: (OverlayTab) -> Unit,
    target: AddTarget,
    targetSlot: Int?,
    onTarget: (AddTarget) -> Unit,
    onClearSlot: () -> Unit,
    query: String,
    onQuery: (String) -> Unit,
    laneFilter: Int?,
    onLaneFilter: (Int?) -> Unit,
    availableOnly: Boolean,
    onAvailableOnly: (Boolean) -> Unit,
    comp: CompResult?,
    compBusy: Boolean,
    actions: PanelActions,
    landscape: Boolean,
    showIntel: Boolean,
    rightBans: Boolean,
    onRightBans: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val boardWidth = (maxWidth * 0.42f).coerceIn(268.dp, 348.dp)
        val visibleTabs = OverlayTab.entries.toList()
        val activeTab = if (tab in visibleTabs) tab else visibleTabs.first()

        val tabBar: @Composable () -> Unit = {
            TextTabs(
                items = visibleTabs.map { it.label },
                selected = activeTab.label,
                onSelect = { label ->
                    visibleTabs.firstOrNull { it.label == label }?.let(onTab)
                },
                modifier = Modifier.fillMaxWidth().padding(horizontal = Space.overlay),
                height = Sizes.panelTabs,
            )
        }
        val content: @Composable (Modifier) -> Unit = { contentModifier ->
            TabContent(
                activeTab = activeTab,
                bundle = bundle,
                model = model,
                state = state,
                analysis = analysis,
                target = target,
                targetSlot = targetSlot,
                onTarget = onTarget,
                onClearSlot = onClearSlot,
                query = query,
                onQuery = onQuery,
                laneFilter = laneFilter,
                onLaneFilter = onLaneFilter,
                availableOnly = availableOnly,
                onAvailableOnly = onAvailableOnly,
                comp = comp,
                compBusy = compBusy,
                actions = actions,
                modifier = contentModifier,
            )
        }

        if (landscape) {
            val rightWidth = maxWidth - boardWidth - 1.dp
            Row(Modifier.fillMaxSize()) {
                BoardPane(
                    bundle = bundle,
                    state = state,
                    win = analysis?.win,
                    actions = actions,
                    modifier = Modifier.width(boardWidth).fillMaxHeight(),
                )
                Box(Modifier.width(1.dp).fillMaxHeight().background(Ink.c.hair))
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    if (showIntel) {
                        IntelTab(
                            bundle = bundle,
                            model = model,
                            state = state,
                            analysis = analysis,
                            actions = actions,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        PicksBansSwitch(
                            selected = if (rightBans) "bans" else "picks",
                            onSelect = { onRightBans(it == "bans") },
                            modifier = Modifier.fillMaxWidth().padding(horizontal = Space.overlay),
                        )
                        if (rightBans) {
                            BansTab(
                                state = state,
                                analysis = analysis,
                                actions = actions,
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                            )
                        } else {
                            PicksTab(
                                bundle = bundle,
                                model = model,
                                state = state,
                                analysis = analysis,
                                comp = comp,
                                compBusy = compBusy,
                                actions = actions,
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                compact = true,
                                narrow = rightWidth < 300.dp,
                            )
                        }
                    }
                }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                tabBar()
                content(Modifier.weight(1f).fillMaxWidth())
            }
        }
    }
}

@Composable
private fun TabContent(
    activeTab: OverlayTab,
    bundle: BundleData,
    model: LensModel,
    state: DraftState,
    analysis: DraftAnalysis?,
    target: AddTarget,
    targetSlot: Int?,
    onTarget: (AddTarget) -> Unit,
    onClearSlot: () -> Unit,
    query: String,
    onQuery: (String) -> Unit,
    laneFilter: Int?,
    onLaneFilter: (Int?) -> Unit,
    availableOnly: Boolean,
    onAvailableOnly: (Boolean) -> Unit,
    comp: CompResult?,
    compBusy: Boolean,
    actions: PanelActions,
    modifier: Modifier = Modifier,
) {
    val reduced = LocalReducedMotion.current
    AnimatedContent(
        targetState = activeTab,
        modifier = modifier,
        transitionSpec = {
            val fade = tween<Float>(if (reduced) 80 else 160, easing = Motion.EaseOut)
            fadeIn(fade) togetherWith fadeOut(fade)
        },
        label = "overlay-tab",
    ) { tab ->
        when (tab) {
            OverlayTab.BOARD -> BoardPane(
                bundle = bundle,
                state = state,
                win = analysis?.win,
                actions = actions,
                modifier = Modifier.fillMaxSize(),
            )
            OverlayTab.PICKS -> PicksTab(
                bundle = bundle,
                model = model,
                state = state,
                analysis = analysis,
                comp = comp,
                compBusy = compBusy,
                actions = actions,
                modifier = Modifier.fillMaxSize(),
            )
            OverlayTab.HEROES -> HeroesTab(
                bundle = bundle,
                model = model,
                state = state,
                target = target,
                targetSlot = targetSlot,
                query = query,
                onQuery = onQuery,
                laneFilter = laneFilter,
                onLaneFilter = onLaneFilter,
                availableOnly = availableOnly,
                onAvailableOnly = onAvailableOnly,
                onTarget = onTarget,
                onClearSlot = onClearSlot,
                actions = actions,
                modifier = Modifier.fillMaxSize(),
            )
            OverlayTab.INTEL -> IntelTab(
                bundle = bundle,
                model = model,
                state = state,
                analysis = analysis,
                actions = actions,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}





@Composable
private fun BoardPane(
    bundle: BundleData,
    state: DraftState,
    win: WinResult?,
    actions: PanelActions,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .verticalScroll(rememberScrollState())
            .padding(Space.overlay),
        verticalArrangement = Arrangement.spacedBy(Space.s12),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconBtn(
                icon = Icn.Undo,
                desc = "Undo",
                onClick = { DraftStore.undo() },
                enabled = DraftStore.canUndo,
            )
            IconBtn(
                icon = Icn.Redo,
                desc = "Redo",
                onClick = { DraftStore.redo() },
                enabled = DraftStore.canRedo,
            )
            Spacer(Modifier.weight(1f))
            Button(
                kind = ButtonKind.Text,
                text = "Reset",
                onClick = { DraftStore.reset() },
                compact = true,
            )
        }

        BansSection(bundle = bundle, state = state, actions = actions)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Space.s8),
        ) {
            TeamColumn(
                bundle = bundle,
                state = state,
                ally = true,
                actions = actions,
                modifier = Modifier.weight(1f),
            )
            TeamColumn(
                bundle = bundle,
                state = state,
                ally = false,
                actions = actions,
                modifier = Modifier.weight(1f),
            )
        }

        Hairline()
        WinMini(win = win, state = state)
    }
}

@Composable
private fun BansSection(
    bundle: BundleData,
    state: DraftState,
    actions: PanelActions,
) {
    Column(verticalArrangement = Arrangement.spacedBy(Space.s8)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Label("bans")
            Spacer(Modifier.weight(1f))
            Label("${state.banCount}/10")
            Spacer(Modifier.width(Space.s8))
            Button(
                kind = ButtonKind.Text,
                text = "Clear",
                onClick = actions.clearBans,
                compact = true,
            )
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val gap = Space.s4
            val slot = ((maxWidth - gap * 4) / 5).coerceAtMost(Sizes.slot)
            Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                for (row in 0 until 2) {
                    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                        for (column in 0 until 5) {
                            val index = row * 5 + column
                            val id = state.bans.getOrNull(index)
                            if (id == null) {
                                EmptyBanSlot(
                                    slot = slot,
                                    index = index,
                                    onClick = { actions.pickSlot(AddTarget.BAN, index) },
                                )
                            } else {
                                FilledBanSlot(
                                    heroId = id,
                                    name = bundle.byId[id]?.name ?: "#$id",
                                    slot = slot,
                                    onClick = { actions.inspect(id) },
                                    onRemove = { DraftStore.clearBan(index) },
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
private fun EmptyBanSlot(slot: androidx.compose.ui.unit.Dp, index: Int, onClick: () -> Unit) {
    val hair = Ink.c.hair
    val ink3 = Ink.c.ink3
    Box(
        modifier = Modifier
            .size(slot)
            .semantics {
                contentDescription = "Add ban ${index + 1}"
                role = Role.Button
            }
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
    name: String,
    slot: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit,
    onRemove: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(slot)
            .semantics {
                contentDescription = "Ban $name"
                role = Role.Button
            },
    ) {
        Box(
            modifier = Modifier.fillMaxSize().tap { onClick() },
        ) {
            HeroHead(heroId = heroId, size = slot, shape = ThemeCorners.circle)
            val ember = Ink.c.ember
            Canvas(Modifier.fillMaxSize().clip(ThemeCorners.circle)) {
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
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .size(Sizes.overlayTap)
                .semantics {
                    contentDescription = "Clear ban $name"
                    role = Role.Button
                }
                .tap { onRemove() },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(Space.s16)
                    .clip(ThemeCorners.circle)
                    .background(Ink.c.bg.copy(alpha = 0.9f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icn.Close,
                    contentDescription = null,
                    tint = Ink.c.ink2,
                    modifier = Modifier.size(Space.s8),
                )
            }
        }
    }
}

@Composable
private fun TeamColumn(
    bundle: BundleData,
    state: DraftState,
    ally: Boolean,
    actions: PanelActions,
    modifier: Modifier = Modifier,
) {
    val active = state.phase == if (ally) Phase.ALLY else Phase.ENEMY
    val nextSlot = when {
        !active -> -1
        ally -> state.nextAllySlot()
        else -> state.nextEnemySlot()
    }
    val ids = if (ally) state.allies else state.enemies
    val lanes = if (ally) state.allyLanes else state.enemyLanes
    val count = ids.count { it != null }
    val title = "${if (ally) "ally" else "enemy"} $count/5"
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Space.s4)) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = Sizes.rankHead),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Label(
                text = title,
                color = if (active) Ink.c.ink else Ink.c.ink3,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .semantics {
                        contentDescription = if (ally) "Clear ally team" else "Clear enemy team"
                        role = Role.Button
                    }
                    .tap { actions.clearTeam(ally) }
                    .padding(horizontal = Space.s4, vertical = Space.s4),
            ) {
                Label(text = "clear", color = Ink.c.ink3)
            }
        }
        for (index in 0 until 5) {
            val heroId = ids.getOrNull(index)
            TeamSlot(
                bundle = bundle,
                ally = ally,
                index = index,
                heroId = heroId,
                lane = lanes.getOrNull(index),
                isNext = index == nextSlot,
                onEmpty = { actions.pickSlot(if (ally) AddTarget.ALLY else AddTarget.ENEMY, index) },
                onOpenHero = { actions.inspect(it) },
                onClear = { if (ally) DraftStore.clearAlly(index) else DraftStore.clearEnemy(index) },
                onCycleLane = { actions.cycleLane(ally, index) },
            )
        }
    }
}

@Composable
private fun TeamSlot(
    bundle: BundleData,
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
    val enter = if (reduced) fadeIn(tween(80)) else fadeIn(tween(160, easing = Motion.EaseOut)) + scaleIn(initialScale = 0.94f, animationSpec = tween(160, easing = Motion.EaseOut))
    val exit = fadeOut(tween(if (reduced) 80 else 120, easing = Motion.EaseOut))
    AnimatedContent(
        targetState = heroId,
        modifier = Modifier.fillMaxWidth().height(Sizes.slot),
        transitionSpec = { enter togetherWith exit },
        label = "overlay-slot",
    ) { id ->
        if (id == null) {
            EmptyTeamSlot(
                ally = ally,
                index = index,
                isNext = isNext,
                onClick = onEmpty,
            )
        } else {
            FilledTeamSlot(
                heroId = id,
                name = bundle.byId[id]?.name ?: "#$id",
                lane = lane,
                onOpenHero = { onOpenHero(id) },
                onClear = onClear,
                onCycleLane = onCycleLane,
            )
        }
    }
}

@Composable
private fun EmptyTeamSlot(
    ally: Boolean,
    index: Int,
    isNext: Boolean,
    onClick: () -> Unit,
) {
    val reduced = LocalReducedMotion.current
    val outlineAlpha = remember { Animatable(0f) }
    LaunchedEffect(isNext, reduced) {
        if (isNext) {
            if (reduced) outlineAlpha.snapTo(1f) else outlineAlpha.animateTo(1f, Motion.quick())
        } else {
            outlineAlpha.snapTo(0f)
        }
    }
    val hair = Ink.c.hair
    val ink3 = Ink.c.ink3
    val highlight = if (ally) Ink.c.accent else Ink.c.ember
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(Sizes.slot)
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
private fun FilledTeamSlot(
    heroId: Int,
    name: String,
    lane: Int?,
    onOpenHero: () -> Unit,
    onClear: () -> Unit,
    onCycleLane: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().height(Sizes.slot),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .height(Sizes.slot)
                .tap { onOpenHero() },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HeroHead(heroId = heroId, size = Sizes.overlaySlotHead)
            Spacer(Modifier.width(Space.s4))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = name,
                    style = T.nameS,
                    color = Ink.c.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Box(
                    modifier = Modifier
                        .tap { onCycleLane() }
                        .padding(horizontal = Space.s4, vertical = Space.s4),
                ) {
                    Label(text = if (lane == null) "auto" else overlayLaneCode(lane), color = Ink.c.ink3)
                }
            }
        }
        Box(
            modifier = Modifier
                .size(Sizes.overlayTap)
                .semantics {
                    contentDescription = "Remove $name"
                    role = Role.Button
                }
                .tap { onClear() },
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
}

@Composable
private fun WinMini(win: WinResult?, state: DraftState) {
    Column(verticalArrangement = Arrangement.spacedBy(Space.s4)) {
        Tide(pA = win?.pA?.toFloat(), modifier = Modifier.fillMaxWidth(), height = Sizes.tideSheet)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Label("win")
            Spacer(Modifier.weight(1f))
            if (win == null) {
                Label("${state.allyCount}/5 vs ${state.enemyCount}/5")
            } else {
                val allyPct = (win.pA * 100).roundToInt().coerceIn(0, 100)
                val enemyPct = 100 - allyPct
                Text(text = "$allyPct", style = T.numM, color = Ink.c.accentInk, maxLines = 1)
                Spacer(Modifier.width(Space.s8))
                Text(text = "$enemyPct", style = T.numM, color = Ink.c.ember, maxLines = 1)
            }
        }
        if (win == null) {
            Label("pick more heroes")
        } else {
            Text(text = win.verdict, style = T.small, color = Ink.c.ink2, maxLines = 2)
        }
    }
}





@Composable
private fun OverlayToast(message: String?, modifier: Modifier = Modifier) {
    var last by remember { mutableStateOf("") }
    LaunchedEffect(message) {
        if (message != null) last = message
    }
    val reduced = LocalReducedMotion.current
    AnimatedVisibility(
        visible = message != null,
        modifier = modifier,
        enter = fadeIn(tween(if (reduced) 80 else 160, easing = Motion.EaseOut)),
        exit = fadeOut(tween(if (reduced) 80 else 120, easing = Motion.EaseOut)),
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = Sizes.maxDraftWidth)
                .fillMaxWidth()
                .padding(horizontal = Space.overlay)
                .clip(ThemeCorners.r8)
                .background(Ink.c.surface)
                .padding(horizontal = Space.s12, vertical = Space.s8),
        ) {
            Text(
                text = last,
                style = T.body,
                color = Ink.c.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
