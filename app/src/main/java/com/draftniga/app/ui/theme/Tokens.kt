package com.draftniga.app.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color


@Immutable
class InkColors(
    val bg: Color,
    val surface: Color,
    val raised: Color,
    val hair: Color,
    val hairStrong: Color,
    val ink: Color,
    val ink2: Color,
    val ink3: Color,
    val accent: Color,
    val accentInk: Color,
    val onAccent: Color,
    val ember: Color,
    val onEmber: Color,
    val amber: Color,
    val dark: Boolean,
)

val DarkInk = InkColors(
    bg = Color(0xFF0E0D0C),
    surface = Color(0xFF161514),
    raised = Color(0xFF1E1C1A),
    hair = Color(0xFF2A2825),
    hairStrong = Color(0xFF3A3733),
    ink = Color(0xFFEFEBE3),
    ink2 = Color(0xFFABA59B),
    ink3 = Color(0xFF8A8478),
    accent = Color(0xFFD6F25C),
    accentInk = Color(0xFFD6F25C),
    onAccent = Color(0xFF12140A),
    ember = Color(0xFFFF6B3D),
    onEmber = Color(0xFF1A0A04),
    amber = Color(0xFFF0B84A),
    dark = true,
)

val LightInk = InkColors(
    bg = Color(0xFFF3F0E8),
    surface = Color(0xFFFBF9F4),
    raised = Color(0xFFFFFFFF),
    hair = Color(0xFFDDD8CC),
    hairStrong = Color(0xFFC9C3B5),
    ink = Color(0xFF161513),
    ink2 = Color(0xFF4F4A41),
    ink3 = Color(0xFF6B655B),
    accent = Color(0xFFCFEA45),
    accentInk = Color(0xFF4A5C00),
    onAccent = Color(0xFF161513),
    ember = Color(0xFFBC3A10),
    onEmber = Color(0xFFFFFFFF),
    amber = Color(0xFF8A5A00),
    dark = false,
)

val LocalInk = staticCompositionLocalOf { DarkInk }

object Ink {
    val c: InkColors
        @Composable
        @ReadOnlyComposable
        get() = LocalInk.current
}
