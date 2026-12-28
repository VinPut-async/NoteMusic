package com.example.ui.theme

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.ui.unit.IntOffset
import com.example.data.MotionStyle

private val FruitEasing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)
private val HyperEasing = CubicBezierEasing(0.18f, 0.9f, 0.25f, 1.0f)
private val ExpressiveEasing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
private val LiquidEasing = CubicBezierEasing(0.22f, 1.25f, 0.36f, 1.0f)
val LiquidSpringSpec: FiniteAnimationSpec<Float> = spring(dampingRatio = 0.70f, stiffness = 340f)

fun tabSpringSpec(style: MotionStyle): FiniteAnimationSpec<Float> = when (style) {
    MotionStyle.BOUNCE -> spring(dampingRatio = 0.48f, stiffness = Spring.StiffnessMediumLow)
    MotionStyle.FRUIT_IOS -> spring(dampingRatio = 0.82f, stiffness = 360f)
    MotionStyle.HYPER_QUICK -> spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessHigh)
    MotionStyle.SLIDE -> tween(durationMillis = 220, easing = HyperEasing)
    MotionStyle.GOOGLE_EXPRESSIVE -> spring(dampingRatio = 0.68f, stiffness = 420f)
    MotionStyle.LIQUID_SPRING -> LiquidSpringSpec
}

fun offsetSpringSpec(style: MotionStyle): FiniteAnimationSpec<IntOffset> = when (style) {
    MotionStyle.BOUNCE -> spring(dampingRatio = 0.56f, stiffness = Spring.StiffnessMediumLow)
    MotionStyle.FRUIT_IOS -> spring(dampingRatio = 0.88f, stiffness = 320f)
    MotionStyle.HYPER_QUICK -> tween(durationMillis = 190, easing = HyperEasing)
    MotionStyle.SLIDE -> tween(durationMillis = 240, easing = FruitEasing)
    MotionStyle.GOOGLE_EXPRESSIVE -> spring(dampingRatio = 0.72f, stiffness = 380f)
    MotionStyle.LIQUID_SPRING -> spring(dampingRatio = 0.70f, stiffness = 340f)
}

fun screenContentTransform(style: MotionStyle, forward: Boolean): ContentTransform {
    val dir = if (forward) 1 else -1
    return when (style) {
        MotionStyle.BOUNCE -> {
            (fadeIn(tween(180)) + scaleIn(
                initialScale = 0.90f,
                animationSpec = spring(dampingRatio = 0.50f, stiffness = Spring.StiffnessMediumLow)
            ) + slideInVertically(
                animationSpec = spring(dampingRatio = 0.54f, stiffness = Spring.StiffnessMediumLow)
            ) { it / 18 }) togetherWith (fadeOut(tween(130)) + scaleOut(targetScale = 0.95f, animationSpec = tween(140)))
        }
        MotionStyle.FRUIT_IOS -> {
            (fadeIn(tween(260, easing = FruitEasing)) + slideInHorizontally(
                animationSpec = tween(320, easing = FruitEasing)
            ) { dir * (it / 5) } + scaleIn(
                initialScale = 0.965f,
                animationSpec = tween(320, easing = FruitEasing)
            )) togetherWith (fadeOut(tween(200, easing = FruitEasing)) + slideOutHorizontally(
                animationSpec = tween(280, easing = FruitEasing)
            ) { -dir * (it / 8) } + scaleOut(
                targetScale = 0.98f,
                animationSpec = tween(220, easing = FruitEasing)
            ))
        }
        MotionStyle.HYPER_QUICK -> {
            (fadeIn(tween(120, easing = HyperEasing)) + slideInHorizontally(
                animationSpec = tween(150, easing = HyperEasing)
            ) { dir * (it / 8) } + scaleIn(
                initialScale = 0.97f,
                animationSpec = tween(150, easing = HyperEasing)
            )) togetherWith (fadeOut(tween(90)) + slideOutHorizontally(
                animationSpec = tween(120, easing = HyperEasing)
            ) { -dir * (it / 10) })
        }
        MotionStyle.SLIDE -> {
            (slideInHorizontally(tween(250, easing = FruitEasing)) { dir * it } + fadeIn(tween(160))) togetherWith
                (slideOutHorizontally(tween(240, easing = FruitEasing)) { -dir * it / 2 } + fadeOut(tween(160)))
        }
        MotionStyle.GOOGLE_EXPRESSIVE -> {
            (fadeIn(tween(220, easing = ExpressiveEasing)) + scaleIn(
                initialScale = 0.94f,
                animationSpec = spring(dampingRatio = 0.68f, stiffness = 400f)
            ) + slideInVertically(
                animationSpec = spring(dampingRatio = 0.72f, stiffness = 400f)
            ) { it / 28 }) togetherWith (fadeOut(tween(140)) + scaleOut(
                targetScale = 0.97f,
                animationSpec = tween(140)
            ))
        }
        MotionStyle.LIQUID_SPRING -> {
            (fadeIn(tween(240, easing = LiquidEasing)) + scaleIn(
                initialScale = 0.93f,
                animationSpec = spring(dampingRatio = 0.70f, stiffness = 340f)
            ) + slideInHorizontally(
                animationSpec = spring(dampingRatio = 0.74f, stiffness = 340f)
            ) { dir * (it / 7) }) togetherWith (fadeOut(tween(160)) + scaleOut(
                targetScale = 0.975f,
                animationSpec = tween(180)
            ))
        }
    }
}

fun nowPlayingEnter(style: MotionStyle): EnterTransition = when (style) {
    MotionStyle.BOUNCE -> slideInVertically(
        animationSpec = spring(dampingRatio = 0.56f, stiffness = Spring.StiffnessMediumLow)
    ) { it } + fadeIn(tween(180))
    MotionStyle.FRUIT_IOS -> slideInVertically(
        animationSpec = spring(dampingRatio = 0.86f, stiffness = 310f)
    ) { it } + scaleIn(initialScale = 0.95f, animationSpec = tween(320, easing = FruitEasing)) + fadeIn(tween(220))
    MotionStyle.HYPER_QUICK -> slideInVertically(
        animationSpec = tween(190, easing = HyperEasing)
    ) { it } + fadeIn(tween(120))
    MotionStyle.SLIDE -> slideInHorizontally(
        animationSpec = tween(260, easing = FruitEasing)
    ) { it } + fadeIn(tween(180))
    MotionStyle.GOOGLE_EXPRESSIVE -> slideInVertically(
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 390f)
    ) { it } + scaleIn(initialScale = 0.96f, animationSpec = tween(260, easing = ExpressiveEasing)) + fadeIn(tween(200))
    MotionStyle.LIQUID_SPRING -> slideInVertically(
        animationSpec = spring(dampingRatio = 0.70f, stiffness = 340f)
    ) { it } + scaleIn(initialScale = 0.94f, animationSpec = tween(300, easing = LiquidEasing)) + fadeIn(tween(200))
}

fun nowPlayingExit(style: MotionStyle): ExitTransition = when (style) {
    MotionStyle.BOUNCE -> slideOutVertically(
        animationSpec = tween(210, easing = HyperEasing)
    ) { it } + fadeOut(tween(160))
    MotionStyle.FRUIT_IOS -> slideOutVertically(
        animationSpec = tween(260, easing = FruitEasing)
    ) { it } + fadeOut(tween(200))
    MotionStyle.HYPER_QUICK -> slideOutVertically(
        animationSpec = tween(150, easing = HyperEasing)
    ) { it } + fadeOut(tween(110))
    MotionStyle.SLIDE -> slideOutHorizontally(
        animationSpec = tween(220, easing = FruitEasing)
    ) { it } + fadeOut(tween(160))
    MotionStyle.GOOGLE_EXPRESSIVE -> slideOutVertically(
        animationSpec = tween(220, easing = ExpressiveEasing)
    ) { it } + fadeOut(tween(160))
    MotionStyle.LIQUID_SPRING -> slideOutVertically(
        animationSpec = tween(240, easing = FruitEasing)
    ) { it } + scaleOut(targetScale = 0.96f, animationSpec = tween(200)) + fadeOut(tween(180))
}
