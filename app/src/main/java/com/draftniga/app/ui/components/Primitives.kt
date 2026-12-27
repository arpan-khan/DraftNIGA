@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.draftniga.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog as PlatformDialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import android.view.ViewTreeObserver
import com.draftniga.app.scoring.EngineConfig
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
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt




fun Modifier.tap(enabled: Boolean = true, onClick: () -> Unit): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val wash = Ink.c.ink.copy(alpha = 0.10f)
    val washAlpha by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = Motion.instant(),
        label = "tapWash",
    )
    this.drawBehind {
        if (washAlpha > 0f) drawRect(wash.copy(alpha = wash.alpha * washAlpha))
    }.clickable(interactionSource = source, indication = null, enabled = enabled, onClick = onClick)
}


@Composable
fun rememberTick(): () -> Unit {
    val haptics = LocalHapticFeedback.current
    return remember(haptics) {
        { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
    }
}

@Composable
fun Hairline(modifier: Modifier = Modifier) {
    val color = Ink.c.hair
    Canvas(modifier.fillMaxWidth().height(1.dp)) { drawRect(color) }
}

@Composable
fun Label(text: String, modifier: Modifier = Modifier, color: Color = Ink.c.ink3) {
    Text(text, modifier = modifier, color = color, style = T.label, maxLines = 1)
}


@Composable
fun ListRow(
    modifier: Modifier = Modifier,
    height: Dp = Sizes.settingsRow,
    onClick: (() -> Unit)? = null,
    showHairline: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    Column(modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = height)
                .then(if (onClick != null) Modifier.tap { onClick() } else Modifier)
                .padding(horizontal = Space.screenH),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.s12),
            content = content,
        )
        if (showHairline) {
            Box(Modifier.padding(horizontal = Space.screenH)) { Hairline() }
        }
    }
}




@Composable
fun Tide(
    pA: Float?,
    modifier: Modifier = Modifier,
    height: Dp = 4.dp,
    replayOnEnter: Boolean = false,
) {
    val reduced = LocalReducedMotion.current
    var entered by remember { mutableStateOf(!replayOnEnter) }
    LaunchedEffect(replayOnEnter) {
        if (replayOnEnter && !entered) entered = true
    }
    val target = if (entered) pA else 0.5f
    val frac by animateFloatAsState(
        targetValue = target ?: 0.5f,
        animationSpec = if (reduced) snap() else Motion.emphasized(),
        label = "tide",
    )
    val track = Ink.c.hair
    val accent = Ink.c.accent
    val ember = Ink.c.ember
    val bg = Ink.c.bg
    Canvas(modifier.fillMaxWidth().height(height)) {
        drawRect(track)
        if (pA != null) {
            val split = size.width * frac
            drawRect(accent, size = Size(split, size.height))
            drawRect(ember, topLeft = Offset(split, 0f), size = Size(size.width - split, size.height))
            drawRect(bg, topLeft = Offset(split - 1.dp.toPx(), 0f), size = Size(2.dp.toPx(), size.height))
        }
    }
}





@Composable
fun HeroHead(
    heroId: Int,
    size: Dp,
    modifier: Modifier = Modifier,
    shape: Shape = Corners.r8,
    dim: Boolean = false,
    useCard: Boolean = false,
) {
    val bundle = LocalBundle.current
    val hero = bundle?.byId?.get(heroId)
    val path = if (useCard) hero?.card else hero?.head
    val context = LocalContext.current
    val bitmap by key(path) {
        produceState<ImageBitmap?>(HeroImages.peek(path), path) {
            if (value == null) {
                value = withContext(Dispatchers.IO) { HeroImages.load(context, path) }
            }
        }
    }
    val label = hero?.name ?: "hero $heroId"
    Box(
        modifier = modifier
            .size(size)
            .alpha(if (dim) 0.4f else 1f)
            .clip(shape)
            .background(Ink.c.raised)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        val image = bitmap
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                text = hero?.name?.take(1)?.uppercase() ?: "?",
                style = T.numM,
                color = Ink.c.ink3,
            )
        }
    }
}

private fun laneShortCode(lane: Int?): String = when (lane) {
    null -> "auto"
    else -> {
        val name = EngineConfig.laneName(lane).lowercase()
        when (name) {
            "jungle" -> "jg"
            else -> name
        }
    }
}


@Composable
fun LaneCode(lane: Int?, pinned: Boolean = lane != null, modifier: Modifier = Modifier) {
    val color = when {
        lane == null -> Ink.c.ink3
        pinned -> Ink.c.ink
        else -> Ink.c.ink3
    }
    Text(
        text = laneShortCode(lane),
        modifier = modifier,
        style = T.label,
        color = color,
        maxLines = 1,
    )
}


@Composable
fun TierText(rank: Int?, modifier: Modifier = Modifier) {
    val bundle = LocalBundle.current
    val raw = rank?.let { bundle?.tierlist?.tierName(it) }
    val text = if (rank == null || raw == null || raw.equals("untiered", ignoreCase = true)) {
        "-"
    } else {
        raw.lowercase()
    }
    val color = when (rank) {
        0 -> Ink.c.accentInk
        1, 2 -> Ink.c.ink2
        else -> Ink.c.ink3
    }
    Text(
        text = text,
        modifier = modifier,
        style = T.label,
        color = color,
        maxLines = 1,
    )
}


@Composable
fun Pips(confidence: String, modifier: Modifier = Modifier) {
    val filled = when (confidence) {
        "high" -> 3
        "medium" -> 2
        "low" -> 1
        else -> 0
    }
    val desc = "confidence ${confidence.ifBlank { "unknown" }}"
    val ink = Ink.c.ink
    val ink3 = Ink.c.ink3
    Canvas(
        modifier
            .size(width = 21.dp, height = 5.dp)
            .semantics { contentDescription = desc },
    ) {
        val r = 2.5.dp.toPx()
        val gap = 3.dp.toPx()
        val stroke = 1.dp.toPx()
        val cy = size.height / 2f
        for (i in 0 until 3) {
            val cx = r + i * (r * 2f + gap)
            val center = Offset(cx, cy)
            if (i < filled) {
                drawCircle(ink, radius = r, center = center)
            } else {
                drawCircle(ink3, radius = r, center = center, style = Stroke(width = stroke))
            }
        }
    }
}


@Composable
fun Score(
    value: Double,
    modifier: Modifier = Modifier,
    style: TextStyle = T.numL,
    animated: Boolean = false,
) {
    val reduced = LocalReducedMotion.current
    val target = value.toFloat()
    val anim = remember { Animatable(target) }
    LaunchedEffect(target, animated, reduced) {
        if (!animated || reduced) {
            anim.snapTo(target)
        } else if (abs(target - anim.value) >= 0.1f) {
            anim.animateTo(target, tween(200, easing = Motion.EaseOut))
        } else {
            anim.snapTo(target)
        }
    }
    val text = String.format(Locale.US, "%.1f", anim.value.toDouble()).replace('-', '\u2212')
    Text(text = text, modifier = modifier, style = style, color = Ink.c.ink, maxLines = 1)
}


@Composable
fun Delta(value: Double, modifier: Modifier = Modifier, style: TextStyle = T.numM) {
    val color = when {
        value > 0 -> Ink.c.accentInk
        value < 0 -> Ink.c.ember
        else -> Ink.c.ink3
    }
    val body = String.format(Locale.US, "%.1f", abs(value))
    val text = when {
        value > 0 -> "+$body"
        value < 0 -> "\u2212$body"
        else -> body
    }
    Text(text = text, modifier = modifier, style = style, color = color, maxLines = 1)
}




@Composable
fun TextTabs(
    items: List<String>,
    selected: String?,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 44.dp,
) {
    val reduced = LocalReducedMotion.current
    val density = LocalDensity.current
    val boxes = remember { mutableStateMapOf<String, Pair<Int, Int>>() }
    val bounds = selected?.let { boxes[it] }
    val x by animateIntAsState(
        targetValue = bounds?.first ?: 0,
        animationSpec = if (reduced) snap() else Motion.standard(),
        label = "tabsX",
    )
    val w by animateIntAsState(
        targetValue = bounds?.second ?: 0,
        animationSpec = if (reduced) snap() else Motion.standard(),
        label = "tabsW",
    )
    Box(modifier) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = height),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEach { item ->
                val isSelected = item == selected
                Box(
                    modifier = Modifier
                        .onGloballyPositioned { c ->
                            boxes[item] = c.positionInParent().x.roundToInt() to c.size.width
                        }
                        .heightIn(min = height)
                        .semantics { this.selected = isSelected }
                        .tap { onSelect(item) }
                        .padding(horizontal = Space.s4),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = item,
                        style = T.nameS,
                        color = if (isSelected) Ink.c.ink else Ink.c.ink3,
                        maxLines = 1,
                    )
                }
            }
        }
        if (w > 0) {
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .offset { IntOffset(x, 0) }
                    .width(with(density) { w.toDp() })
                    .height(2.dp)
                    .background(Ink.c.accent),
            )
        }
    }
}





@Composable
fun TextChoice(
    items: List<String>,
    selected: String?,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(Space.s4),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEach { item ->
            val isSelected = item == selected
            val outlineColor = Ink.c.hairStrong
            Column(
                modifier = Modifier
                    .heightIn(min = Sizes.touch)
                    .clip(Corners.r8)
                    .background(if (isSelected) Ink.c.raised else Color.Transparent)
                    .then(
                        if (isSelected) {
                            Modifier.drawBehind {
                                val stroke = 1.dp.toPx()
                                drawRoundRect(
                                    color = outlineColor,
                                    topLeft = Offset(stroke / 2f, stroke / 2f),
                                    size = Size(size.width - stroke, size.height - stroke),
                                    cornerRadius = CornerRadius(Radius.r8.toPx()),
                                    style = Stroke(width = stroke),
                                )
                            }
                        } else {
                            Modifier
                        },
                    )
                    .semantics { this.selected = isSelected }
                    .tap { onSelect(item) }
                    .padding(horizontal = Space.s12),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    modifier = Modifier.width(IntrinsicSize.Min),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = item,
                        style = T.label,
                        color = if (isSelected) Ink.c.ink else Ink.c.ink2,
                        maxLines = 1,
                    )
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(if (isSelected) Ink.c.accent else Color.Transparent),
                    )
                }
            }
        }
    }
}


@Composable
fun Toggle(
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val reduced = LocalReducedMotion.current
    val offset by animateDpAsState(
        targetValue = if (checked) 18.dp else 2.dp,
        animationSpec = if (reduced) snap() else Motion.quick(),
        label = "toggleThumb",
    )
    val state = if (checked) "On" else "Off"
    val track = when {
        !enabled -> Ink.c.hair.copy(alpha = 0.5f)
        checked -> Ink.c.accent
        else -> Ink.c.hairStrong
    }
    val thumb = when {
        !enabled -> Ink.c.ink3.copy(alpha = 0.4f)
        checked -> Ink.c.onAccent
        else -> Ink.c.ink2
    }
    Box(
        modifier = modifier
            .size(Sizes.touch)
            .semantics {
                role = Role.Switch
                stateDescription = state
                if (!enabled) disabled()
            }
            .tap(enabled) { onChange(!checked) },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(width = 36.dp, height = 20.dp)
                .clip(Corners.r8)
                .background(track),
        ) {
            Box(
                Modifier
                    .offset(x = offset, y = 3.dp)
                    .size(14.dp)
                    .clip(Corners.circle)
                    .background(thumb),
            )
        }
    }
}



enum class ButtonKind { Primary, Outline, Danger, Text }


@Composable
fun Button(
    kind: ButtonKind,
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    compact: Boolean = false,
    contentColor: Color? = null,
) {
    val height = if (compact) Sizes.buttonCompact else Sizes.button
    val labelColor = contentColor?.copy(alpha = if (enabled) 1f else 0.4f) ?: when (kind) {
        ButtonKind.Primary -> if (enabled) Ink.c.onAccent else Ink.c.ink3
        ButtonKind.Outline -> if (enabled) Ink.c.ink else Ink.c.ink3
        ButtonKind.Danger -> if (enabled) Ink.c.ember else Ink.c.ink3
        ButtonKind.Text -> if (enabled) Ink.c.ink2 else Ink.c.ink3.copy(alpha = 0.6f)
    }
    val background = when (kind) {
        ButtonKind.Primary -> if (enabled) Ink.c.accent else Ink.c.hair
        else -> Color.Transparent
    }
    val outline = when {
        !enabled && kind != ButtonKind.Text -> Ink.c.hair
        kind == ButtonKind.Outline -> Ink.c.hairStrong
        kind == ButtonKind.Danger -> Ink.c.ember
        else -> null
    }
    Box(
        modifier = modifier
            .heightIn(min = height)
            .clip(Corners.r8)
            .background(background, Corners.r8)
            .then(
                if (outline != null) {
                    Modifier.drawBehind {
                        val stroke = 1.dp.toPx()
                        drawRoundRect(
                            color = outline,
                            topLeft = Offset(stroke / 2f, stroke / 2f),
                            size = Size(size.width - stroke, size.height - stroke),
                            cornerRadius = CornerRadius(Radius.r8.toPx()),
                            style = Stroke(width = stroke),
                        )
                    }
                } else {
                    Modifier
                },
            )
            .semantics {
                role = Role.Button
                if (!enabled) disabled()
            }
            .tap(enabled, onClick)
            .padding(horizontal = if (compact) Space.s12 else Space.s16, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, style = T.nameS, color = labelColor, maxLines = 1)
    }
}


@Composable
fun IconBtn(
    icon: ImageVector,
    desc: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    selected: Boolean = false,
) {
    val isSelected = selected
    val outlineColor = Ink.c.hairStrong
    val tint = when {
        !enabled -> Ink.c.ink3.copy(alpha = 0.4f)
        isSelected -> Ink.c.ink
        else -> Ink.c.ink2
    }
    Box(
        modifier = modifier
            .size(Sizes.touch)
            .clip(Corners.r8)
            .background(
                when {
                    !enabled -> Color.Transparent
                    isSelected -> Ink.c.raised
                    else -> Color.Transparent
                },
            )
            .then(
                if (isSelected && enabled) {
                    Modifier.drawBehind {
                        val stroke = 1.dp.toPx()
                        drawRoundRect(
                            color = outlineColor,
                            topLeft = Offset(stroke / 2f, stroke / 2f),
                            size = Size(size.width - stroke, size.height - stroke),
                            cornerRadius = CornerRadius(Radius.r8.toPx()),
                            style = Stroke(width = stroke),
                        )
                    }
                } else {
                    Modifier
                },
            )
            .semantics { if (isSelected) this.selected = true }
            .tap(enabled, onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = desc,
            tint = tint,
            modifier = Modifier.size(20.dp),
        )
    }
}


@Composable
fun Field(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = Icn.Search,
    trailing: (@Composable () -> Unit)? = null,
    autoFocus: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val view = LocalView.current
    var windowFocused by remember { mutableStateOf(view.hasWindowFocus()) }
    DisposableEffect(view) {
        val listener = ViewTreeObserver.OnWindowFocusChangeListener { hasFocus ->
            windowFocused = hasFocus
        }
        view.viewTreeObserver.addOnWindowFocusChangeListener(listener)
        windowFocused = view.hasWindowFocus()
        onDispose {
            view.viewTreeObserver.removeOnWindowFocusChangeListener(listener)
        }
    }
    LaunchedEffect(autoFocus, windowFocused) {
        if (autoFocus) runCatching { focusRequester.requestFocus() }
    }
    LaunchedEffect(autoFocus, windowFocused, focused) {
        if (autoFocus && windowFocused && focused) {
            runCatching { keyboard?.show() }
        }
    }
    LaunchedEffect(source, autoFocus) {
        if (autoFocus) {
            source.interactions.collect { interaction ->
                if (interaction is PressInteraction.Press) {
                    runCatching { focusRequester.requestFocus() }
                    runCatching { keyboard?.show() }
                }
            }
        }
    }
    val textStyle = T.body.copy(color = Ink.c.ink)
    val hintColor = Ink.c.ink3
    val lineColor = Ink.c.hair
    val focusColor = Ink.c.accent
    Column(modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.s8),
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = hintColor,
                    modifier = Modifier.size(18.dp),
                )
            }
            Box(Modifier.weight(1f)) {
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = textStyle,
                    cursorBrush = SolidColor(focusColor),
                    interactionSource = source,
                    keyboardOptions = keyboardOptions,
                    keyboardActions = keyboardActions,
                    modifier = Modifier.focusRequester(focusRequester).fillMaxWidth(),
                    decorationBox = { inner ->
                        Box {
                            if (value.isEmpty()) {
                                Text(text = hint, style = T.body, color = hintColor, maxLines = 1)
                            }
                            inner()
                        }
                    },
                )
            }
            trailing?.invoke()
        }
        Spacer(Modifier.height(6.dp))
        Canvas(Modifier.fillMaxWidth().height(2.dp)) {
            if (focused) {
                drawRect(focusColor)
            } else {
                val h = 1.dp.toPx()
                drawRect(lineColor, topLeft = Offset(0f, size.height - h), size = Size(size.width, h))
            }
        }
    }
}




@Composable
fun Sheet(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    handle: Boolean = false,
    dragToDismiss: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val reduced = LocalReducedMotion.current
    val density = LocalDensity.current
    val ink = Ink.c
    val scrimColor = Color.Black.copy(alpha = if (ink.dark) 0.55f else 0.32f)
    val surface = ink.surface
    val hair = ink.hair
    var closing by remember { mutableStateOf(false) }
    var dragY by remember { mutableStateOf(0f) }
    val dismissThreshold = with(density) { Sizes.sheetDrag.toPx() }
    val progress = remember { Animatable(if (reduced) 0f else 1f) }
    val alphaIn = remember { Animatable(if (reduced) 0f else 1f) }
    val scope = rememberCoroutineScope()
    fun close() {
        if (closing) return
        closing = true
        scope.launch {
            if (reduced) {
                alphaIn.animateTo(0f, Motion.instant())
            } else {
                progress.animateTo(1f, tween(160, easing = Motion.EaseOut))
            }
            onDismiss()
        }
    }
    LaunchedEffect(Unit) {
        if (reduced) alphaIn.animateTo(1f, Motion.instant()) else progress.animateTo(0f, tween(240, easing = Motion.EaseOut))
    }
    val dragModifier = if (handle && dragToDismiss) {
        Modifier.pointerInput(Unit) {
            detectVerticalDragGestures(
                onVerticalDrag = { change, dragAmount ->
                    change.consume()
                    dragY = (dragY + dragAmount).coerceAtLeast(0f)
                },
                onDragEnd = {
                    if (dragY > dismissThreshold) {
                        close()
                    } else {
                        val start = dragY
                        scope.launch {
                            val anim = Animatable(start)
                            anim.animateTo(0f, Motion.quick()) { dragY = value }
                        }
                    }
                },
                onDragCancel = {
                    val start = dragY
                    scope.launch {
                        val anim = Animatable(start)
                        anim.animateTo(0f, Motion.quick()) { dragY = value }
                    }
                },
            )
        }
    } else {
        Modifier
    }
    PlatformDialog(
        onDismissRequest = { close() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val maxSheetHeight = maxHeight * 0.9f
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = if (reduced) alphaIn.value else 1f - progress.value }
                    .background(scrimColor)
                    .tap { close() },
            )
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .heightIn(max = maxSheetHeight)
                    .then(modifier)
                    .graphicsLayer {
                        alpha = if (reduced) alphaIn.value else 1f
                        translationY = if (reduced) dragY else maxOf(progress.value * size.height, dragY)
                    }
                    .clip(Corners.sheetTop)
                    .background(surface)
                    .pointerInput(Unit) { detectTapGestures { } }
                    .navigationBarsPadding(),
            ) {
                if (handle) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = Space.s24)
                            .then(dragModifier),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier
                                .width(36.dp)
                                .height(3.dp)
                                .background(hair, Corners.r4),
                        )
                    }
                }
                content()
            }
        }
    }
}


@Composable
fun Dialog(
    onDismiss: () -> Unit,
    title: String,
    text: String? = null,
    modifier: Modifier = Modifier,
    content: (@Composable ColumnScope.() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit,
) {
    val surface = Ink.c.surface
    val hair = Ink.c.hair
    PlatformDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(Space.s24)
                .pointerInput(Unit) { detectTapGestures { onDismiss() } },
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = modifier
                    .widthIn(max = 360.dp)
                    .fillMaxWidth()
                    .clip(Corners.r12)
                    .background(surface)
                    .drawBehind {
                        val stroke = 1.dp.toPx()
                        drawRoundRect(
                            color = hair,
                            topLeft = Offset(stroke / 2f, stroke / 2f),
                            size = Size(size.width - stroke, size.height - stroke),
                            cornerRadius = CornerRadius(Radius.r12.toPx()),
                            style = Stroke(width = stroke),
                        )
                    }
                    .pointerInput(Unit) { detectTapGestures { } }
                    .padding(Space.s24),
            ) {
                Text(text = title, style = T.name, color = Ink.c.ink)
                if (text != null) {
                    Spacer(Modifier.height(Space.s8))
                    Text(text = text, style = T.body, color = Ink.c.ink2)
                }
                content?.invoke(this)
                Spacer(Modifier.height(Space.s16))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Space.s8, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                    content = actions,
                )
            }
        }
    }
}


@Composable
fun Menu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (!expanded) return
    val surface = Ink.c.surface
    val hair = Ink.c.hair
    Popup(
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true),
    ) {
        Column(
            modifier = modifier
                .widthIn(min = 208.dp)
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
                .padding(vertical = Space.s4),
            content = content,
        )
    }
}


@Composable
fun MenuRow(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    selected: Boolean = false,
    destructive: Boolean = false,
    enabled: Boolean = true,
) {
    val isSelected = selected
    val color = when {
        !enabled -> Ink.c.ink3.copy(alpha = 0.5f)
        destructive -> Ink.c.ember
        isSelected -> Ink.c.ink
        else -> Ink.c.ink2
    }
    val background = if (isSelected && enabled) Ink.c.raised else Color.Transparent
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clip(Corners.r8)
            .background(background)
            .semantics { if (isSelected) this.selected = true }
            .tap(enabled, onClick)
            .padding(horizontal = Space.s12),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s12),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(18.dp),
            )
        }
        Text(
            text = text,
            style = T.body,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (isSelected) {
            Icon(Icn.Check, contentDescription = null, tint = Ink.c.accentInk, modifier = Modifier.size(16.dp))
        }
    }
}


@Composable
fun Banner(
    text: String,
    action: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        Hairline()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .padding(horizontal = Space.s16),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.s12),
        ) {
            Text(
                text = text,
                style = T.small,
                color = Ink.c.amber,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (action != null && onAction != null) {
                Text(
                    text = action,
                    style = T.nameS,
                    color = Ink.c.amber,
                    maxLines = 1,
                    modifier = Modifier
                        .semantics { role = Role.Button }
                        .tap { onAction() }
                        .padding(horizontal = Space.s4, vertical = Space.s8),
                )
            }
        }
        Hairline()
    }
}


@Composable
fun Skeleton(modifier: Modifier = Modifier) {
    val color = Ink.c.raised.copy(alpha = 0.6f)
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Space.s8),
    ) {
        repeat(3) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(color))
        }
    }
}
