package com.draftniga.app.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween


object Motion {
    val EaseOut = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
    val EaseInOut = CubicBezierEasing(0.65f, 0f, 0.35f, 1f)

    fun <T> instant(): TweenSpec<T> = tween(80, easing = LinearEasing)
    fun <T> quick(): TweenSpec<T> = tween(160, easing = EaseOut)
    fun <T> standard(): TweenSpec<T> = tween(240, easing = EaseOut)
    fun <T> emphasized(): TweenSpec<T> = tween(360, easing = EaseOut)
    fun <T> expand(): TweenSpec<T> = tween(200, easing = EaseOut)
    fun <T> reorder(): SpringSpec<T> = spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow)

    
    const val SPLASH_HOLD_MS = 2300L
    const val SPLASH_STAGGER_MS = 250L
    fun <T> splashAppear(): TweenSpec<T> = tween(650, easing = EaseOut)
    fun <T> splashCollapse(): TweenSpec<T> = tween(1500, easing = EaseInOut)
}
