package com.draftniga.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.draftniga.app.draft.DraftStore
import com.draftniga.app.overlay.OverlayService
import com.draftniga.app.ui.components.Button
import com.draftniga.app.ui.components.ButtonKind
import com.draftniga.app.ui.components.Dialog
import com.draftniga.app.ui.components.Hairline
import com.draftniga.app.ui.components.Label
import com.draftniga.app.ui.components.LocalBundle
import com.draftniga.app.ui.components.LocalEngine
import com.draftniga.app.ui.components.LocalPrefs
import com.draftniga.app.ui.components.TextTabs
import com.draftniga.app.ui.components.rememberTick
import com.draftniga.app.ui.screens.DraftScreen
import com.draftniga.app.ui.screens.HeroDetailScreen
import com.draftniga.app.ui.screens.HeroesScreen
import com.draftniga.app.ui.screens.SettingsScreen
import com.draftniga.app.ui.theme.APP_FONT_SCALE
import com.draftniga.app.ui.theme.Corners
import com.draftniga.app.ui.theme.DarkInk
import com.draftniga.app.ui.theme.DraftNigaTheme
import com.draftniga.app.ui.theme.Ink
import com.draftniga.app.ui.theme.LocalReducedMotion
import com.draftniga.app.ui.theme.Motion
import com.draftniga.app.ui.theme.Radius
import com.draftniga.app.ui.theme.Sizes
import com.draftniga.app.ui.theme.Space
import com.draftniga.app.ui.theme.T
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: AppViewModel = viewModel()
            val theme by vm.theme.collectAsStateWithLifecycle()
            val reduced by vm.reducedMotion.collectAsStateWithLifecycle()
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(
                    density = density.density,
                    fontScale = density.fontScale * APP_FONT_SCALE,
                ),
            ) {
                DraftNigaTheme(themeMode = theme, reducedMotion = reduced) {
                    AppRoot(vm)
                }
            }
        }
    }
}

private enum class Dest(val label: String) {
    DRAFT("Draft"),
    HEROES("Heroes"),
    SETTINGS("Settings"),
}

private enum class OverlayStart { PANEL, BUBBLE }

@Composable
private fun AppRoot(vm: AppViewModel) {
    val bundle by vm.bundle.collectAsStateWithLifecycle()
    val engine by vm.engine.collectAsStateWithLifecycle()
    val loading by vm.loading.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val sync by vm.sync.collectAsStateWithLifecycle()
    val lens by vm.lens.collectAsStateWithLifecycle()
    val reduced = LocalReducedMotion.current
    var splashDone by remember { mutableStateOf(reduced) }
    LaunchedEffect(reduced) {
        if (reduced) {
            splashDone = true
        } else {
            delay(Motion.SPLASH_HOLD_MS)
            splashDone = true
        }
    }

    when {
        !splashDone -> LoadingScreen(sync, animateBrand = true)
        bundle == null -> {
            if (error != null && !loading && !sync.running) {
                ErrorScreen(error ?: "data load failed") { vm.retry() }
            } else {
                LoadingScreen(sync)
            }
        }
        engine == null -> LoadingScreen(sync)
        else -> {
            CompositionLocalProvider(
                LocalBundle provides bundle,
                LocalEngine provides engine,
                LocalPrefs provides vm.prefs,
            ) {
                AppShell(vm, lens, sync)
            }
        }
    }
}

private const val SPLASH_FULL_NAME = "Draft Navigation Interface for Gaming Assistance"
private const val SPLASH_SHORT_NAME = "DraftNIGA"


private fun collapsedBrand(progress: Float): String {
    val full = SPLASH_FULL_NAME
    val target = SPLASH_SHORT_NAME
    val keep = ArrayList<Int>(target.length)
    var t = 0
    for (i in full.indices) {
        if (t < target.length && full[i] == target[t]) {
            keep += i
            t++
        }
    }
    if (t < target.length) return target
    val keepSet = keep.toSet()
    val removeOrder = full.indices.filter { it !in keepSet }.sortedDescending()
    val removeCount = ((progress.coerceIn(0f, 1f)) * removeOrder.size).toInt()
        .coerceIn(0, removeOrder.size)
    if (removeCount == 0) return full
    if (removeCount >= removeOrder.size) return target
    val removed = removeOrder.take(removeCount).toHashSet()
    return buildString {
        for (i in full.indices) {
            if (i !in removed) append(full[i])
        }
    }
}

@Composable
private fun LoadingScreen(sync: SyncUiState, animateBrand: Boolean = false) {
    val reduced = LocalReducedMotion.current
    val animate = animateBrand && !reduced
    val appear = remember { Animatable(if (animate) 0f else 1f) }
    val collapse = remember { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(animateBrand, reduced) {
        if (animateBrand && !reduced) {
            appear.snapTo(0f)
            collapse.snapTo(0f)
            launch { appear.animateTo(1f, animationSpec = Motion.splashAppear()) }
            delay(Motion.SPLASH_STAGGER_MS)
            collapse.animateTo(1f, animationSpec = Motion.splashCollapse())
        } else {
            appear.snapTo(1f)
            collapse.snapTo(1f)
        }
    }
    val appearValue = appear.value.coerceIn(0f, 1f)
    val brandProgress = collapse.value.coerceIn(0f, 1f)
    val brand = if (animate) collapsedBrand(brandProgress) else SPLASH_SHORT_NAME
    val iconScale = 0.72f + 0.28f * appearValue
    val progress = sync.progress.coerceIn(0f, 1f)
    val shownProgress by animateFloatAsState(
        targetValue = progress,
        animationSpec = if (reduced) Motion.instant() else Motion.standard(),
        label = "splashProgress",
    )
    Box(
        Modifier.fillMaxSize().background(Ink.c.bg),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .size(Sizes.splashMark)
                    .graphicsLayer {
                        scaleX = iconScale
                        scaleY = iconScale
                        alpha = appearValue
                    }
                    .clip(Corners.circle)
                    .background(DarkInk.bg),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_launcher_foreground),
                    contentDescription = null,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = 1.42f
                            scaleY = 1.42f
                        },
                )
            }
            Spacer(Modifier.height(Space.s16))
            if (animate) {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = Space.s24),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = SPLASH_FULL_NAME,
                        style = T.wordmark,
                        color = Ink.c.ink,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.alpha(0f).clearAndSetSemantics {},
                    )
                    Text(
                        text = brand,
                        style = T.wordmark,
                        color = Ink.c.ink,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.graphicsLayer { alpha = appearValue },
                    )
                }
            } else {
                Text(SPLASH_SHORT_NAME, style = T.wordmark, color = Ink.c.ink)
            }
            Spacer(Modifier.height(Space.s24))
            Text(
                text = sync.label.ifBlank { "Preparing data…" },
                style = T.name,
                color = Ink.c.ink2,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(Space.s16))
            val track = Ink.c.hair
            val fill = Ink.c.accent
            Canvas(Modifier.width(Sizes.splashLine).height(Sizes.splashBar)) {
                drawRect(track)
                if (shownProgress > 0f) {
                    drawRect(fill, size = Size(size.width * shownProgress, size.height))
                }
            }
            if (progress > 0f) {
                Spacer(Modifier.height(Space.s8))
                Text("${(shownProgress * 100f).toInt().coerceIn(0, 100)}%", style = T.numL, color = Ink.c.ink3)
            }
        }
    }
}

@Composable
private fun LoadingLine(modifier: Modifier = Modifier) {
    val reduced = LocalReducedMotion.current
    if (reduced) {
        val track = Ink.c.hair
        val sweep = Ink.c.accent
        Canvas(modifier) {
            drawRect(track)
            drawRect(sweep, size = Size(size.width * 0.35f, size.height))
        }
    } else {
        val transition = rememberInfiniteTransition(label = "loading")
        val phase by transition.animateFloat(
            initialValue = -0.35f,
            targetValue = 1.35f,
            animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing)),
            label = "loadingSweep",
        )
        val track = Ink.c.hair
        val sweep = Ink.c.accent
        Canvas(modifier) {
            drawRect(track)
            val w = size.width * 0.35f
            val x = size.width * phase - w / 2f
            val left = x.coerceAtLeast(0f)
            val right = (x + w).coerceAtMost(size.width)
            if (right > left) {
                drawRect(sweep, topLeft = Offset(left, 0f), size = Size(right - left, size.height))
            }
        }
    }
}

@Composable
private fun ErrorScreen(message: String, retry: () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Ink.c.bg).padding(Space.s24),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Download failed", style = T.lead, color = Ink.c.ink, textAlign = TextAlign.Center)
            Spacer(Modifier.height(Space.s12))
            Text(message, color = Ink.c.ink2, style = T.body, textAlign = TextAlign.Center)
            Spacer(Modifier.height(Space.s16))
            Button(kind = ButtonKind.Text, text = "Retry", onClick = retry)
        }
    }
}

@Composable
private fun AppShell(vm: AppViewModel, lens: Int?, sync: SyncUiState) {
    val context = LocalContext.current
    var dest by rememberSaveable { mutableStateOf(Dest.DRAFT) }
    var backStack by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var detailHero by rememberSaveable { mutableStateOf<Int?>(null) }
    var overlayGranted by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var showOverlayInfo by remember { mutableStateOf(false) }
    var pendingOverlayStart by remember { mutableStateOf<OverlayStart?>(null) }
    var pendingStartAfterNotification by remember { mutableStateOf<(() -> Unit)?>(null) }

    fun go(target: Dest) {
        detailHero = null
        if (target == dest) return
        backStack = ArrayList((backStack + dest.name).takeLast(12))
        dest = target
    }

    BackHandler(enabled = detailHero != null || backStack.isNotEmpty() || dest != Dest.DRAFT) {
        when {
            detailHero != null -> detailHero = null
            backStack.isNotEmpty() -> {
                val previous = backStack.last()
                dest = Dest.entries.firstOrNull { it.name == previous } ?: Dest.DRAFT
                backStack = ArrayList(backStack.dropLast(1))
            }
            else -> dest = Dest.DRAFT
        }
    }

    fun launchOverlay(kind: OverlayStart) {
        when (kind) {
            OverlayStart.PANEL -> OverlayService.start(context, showPanel = true)
            OverlayStart.BUBBLE -> OverlayService.startBubble(context)
        }
    }

    val overlaySettings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        overlayGranted = Settings.canDrawOverlays(context)
        val pending = pendingOverlayStart
        if (pending != null && overlayGranted) {
            pendingOverlayStart = null
            launchOverlay(pending)
        }
    }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        pendingStartAfterNotification?.invoke()
        pendingStartAfterNotification = null
    }
    LaunchedEffect(sync.running) {
        if (!sync.running || vm.prefs.notificationAsked) return@LaunchedEffect
        if (Build.VERSION.SDK_INT >= 33) {
            vm.prefs.notificationAsked = true
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
        overlayGranted = Settings.canDrawOverlays(context)
        vm.syncLens()
    }

    fun overlaySettingsIntent() = Intent(
        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
        Uri.parse("package:${context.packageName}"),
    )

    fun startOverlayNow(kind: OverlayStart) {
        if (!Settings.canDrawOverlays(context)) {
            pendingOverlayStart = kind
            showOverlayInfo = true
            return
        }
        val action = { launchOverlay(kind) }
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingStartAfterNotification = action
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            action()
        }
    }

    fun requestOverlay(kind: OverlayStart) {
        if (Settings.canDrawOverlays(context)) {
            startOverlayNow(kind)
        } else {
            pendingOverlayStart = kind
            showOverlayInfo = true
        }
    }

    val openHero: (Int) -> Unit = { detailHero = it }
    val reduced = LocalReducedMotion.current
    val tick = rememberTick()
    val content: @Composable () -> Unit = {
        AnimatedContent(
            targetState = dest,
            transitionSpec = {
                val fade = tween<Float>(if (reduced) 80 else 160, easing = Motion.EaseOut)
                fadeIn(fade) togetherWith fadeOut(fade)
            },
            label = "screen",
        ) { targetDest ->
            val currentDetail = detailHero
            if (currentDetail != null) {
                HeroDetailScreen(
                    heroId = currentDetail,
                    lens = lens,
                    onBack = { detailHero = null },
                    onOpenHero = openHero,
                    onPick = { side, heroId ->
                        when (side) {
                            0 -> DraftStore.placeAlly(heroId)
                            1 -> DraftStore.placeEnemy(heroId)
                            else -> DraftStore.toggleBan(heroId)
                        }
                        tick()
                        detailHero = null
                        go(Dest.DRAFT)
                    },
                )
            } else {
                when (targetDest) {
                    Dest.DRAFT -> DraftScreen(
                        lens = lens,
                        onLens = vm::setLens,
                        onOpenHero = openHero,
                        onPopOut = { requestOverlay(OverlayStart.PANEL) },
                        onSync = vm::syncNow,
                    )
                    Dest.HEROES -> HeroesScreen(
                        lens = lens,
                        onLens = vm::setLens,
                        onOpenHero = openHero,
                    )
                    Dest.SETTINGS -> SettingsScreen(
                        vm = vm,
                        overlayGranted = overlayGranted,
                        onRequestOverlay = { requestOverlay(OverlayStart.PANEL) },
                        onTestBubble = { requestOverlay(OverlayStart.BUBBLE) },
                        onOpenSettings = { overlaySettings.launch(overlaySettingsIntent()) },
                    )
                }
            }
        }
    }
    val tabs: @Composable (Modifier) -> Unit = { modifier ->
        TextTabs(
            items = Dest.entries.map { it.label },
            selected = dest.label,
            onSelect = { label ->
                Dest.entries.firstOrNull { it.label == label }?.let { go(it) }
            },
            modifier = modifier,
        )
    }

    BoxWithConstraints(
        Modifier.fillMaxSize().background(Ink.c.bg),
    ) {
        val wide = maxWidth >= Sizes.wideBreakpoint
        if (wide) {
            Column(
                Modifier.fillMaxSize().background(Ink.c.bg).statusBarsPadding(),
            ) {
                Box(
                    Modifier.fillMaxWidth().heightIn(min = Sizes.topBar),
                    contentAlignment = Alignment.Center,
                ) {
                    tabs(Modifier.fillMaxWidth().widthIn(max = Sizes.maxContentWidth))
                }
                Hairline()
                Box(Modifier.weight(1f).fillMaxWidth().navigationBarsPadding()) { content() }
            }
        } else {
            Column(
                Modifier.fillMaxSize().background(Ink.c.bg).statusBarsPadding(),
            ) {
                Box(Modifier.weight(1f).fillMaxWidth()) { content() }
                Column(
                    Modifier.fillMaxWidth().background(Ink.c.bg).navigationBarsPadding(),
                ) {
                    Hairline()
                    Box(
                        Modifier.fillMaxWidth().heightIn(min = Sizes.tabBar),
                        contentAlignment = Alignment.Center,
                    ) {
                        tabs(Modifier.fillMaxWidth())
                    }
                }
            }
        }
        if (sync.running && sync.logs.isNotEmpty()) {
            SyncPopup(
                sync = sync,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = Space.s8),
            )
        }
    }

    if (showOverlayInfo) {
        Dialog(
            onDismiss = { showOverlayInfo = false },
            title = "Overlay access",
            text = "Shows a small panel over the game. It never reads the screen or controls the game.",
            actions = {
                Button(
                    kind = ButtonKind.Text,
                    text = "Settings",
                    onClick = {
                        showOverlayInfo = false
                        overlaySettings.launch(overlaySettingsIntent())
                    },
                )
                Button(
                    kind = ButtonKind.Text,
                    text = "Continue without",
                    onClick = { showOverlayInfo = false },
                )
            },
        )
    }
}

@Composable
private fun SyncPopup(sync: SyncUiState, modifier: Modifier = Modifier) {
    val progress = sync.progress.coerceIn(0f, 1f)
    val surface = Ink.c.surface
    val hair = Ink.c.hair
    Column(
        modifier = modifier
            .widthIn(max = 340.dp)
            .fillMaxWidth()
            .padding(horizontal = Space.s16)
            .clip(Corners.r8)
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
            .padding(horizontal = Space.s12, vertical = Space.s8),
        verticalArrangement = Arrangement.spacedBy(Space.s4),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Label("updating data", color = Ink.c.accentInk)
            Spacer(Modifier.weight(1f))
            if (progress > 0f) {
                Label("${(progress * 100f).toInt().coerceIn(0, 100)}%")
            }
        }
        Text(
            text = sync.label.ifBlank { "Working…" },
            style = T.small,
            color = Ink.c.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
        Box(Modifier.fillMaxWidth().height(2.dp).background(hair)) {
            Box(
                Modifier
                    .fillMaxWidth(progress.coerceAtLeast(0.03f))
                    .height(2.dp)
                    .background(Ink.c.accent),
            )
        }
    }
}
