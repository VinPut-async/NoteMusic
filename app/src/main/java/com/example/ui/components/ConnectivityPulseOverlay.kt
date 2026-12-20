package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import kotlinx.coroutines.delay

/**
 * Displays a soft translucent top-to-bottom gradient pulse when connectivity changes
 * (Green for Online, Red for Offline), then after 95ms (within 87ms–102ms) pops a compact
 * rounded cloud pill below the status bar / display cutout.
 */
@Composable
fun ConnectivityPulseOverlay(
    isOnline: Boolean,
    modifier: Modifier = Modifier
) {
    var initialized by remember { mutableStateOf(false) }
    var lastObservedState by remember { mutableStateOf(isOnline) }
    var activeOnline by remember { mutableStateOf(isOnline) }
    var showPill by remember { mutableStateOf(false) }
    val pulseAlpha = remember { Animatable(0f) }
    val pulseSweep = remember { Animatable(0f) }
    var eventCounter by remember { mutableStateOf(0) }

    LaunchedEffect(isOnline) {
        if (!initialized) {
            initialized = true
            lastObservedState = isOnline
            // Briefly show initial offline alert if launching without internet
            if (!isOnline) {
                activeOnline = false
                eventCounter++
            }
            return@LaunchedEffect
        }
        if (isOnline != lastObservedState) {
            lastObservedState = isOnline
            activeOnline = isOnline
            eventCounter++
        }
    }

    LaunchedEffect(eventCounter) {
        if (eventCounter == 0) return@LaunchedEffect
        showPill = false
        pulseSweep.snapTo(0f)
        pulseAlpha.snapTo(0.88f)

        // Start top-to-bottom translucent sweep pulse immediately
        pulseSweep.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 95, easing = FastOutSlowInEasing)
        )
        // Reveal rounded pill right after 95ms (between 87ms and 102ms)
        showPill = true

        // Gently breathe down the translucent wash
        delay(550L)
        pulseAlpha.animateTo(
            targetValue = 0f,
            animationSpec = tween(durationMillis = 900, easing = FastOutSlowInEasing)
        )
        delay(1250L)
        showPill = false
    }

    val pulseColor = if (activeOnline) Color(0xFF10B981) else Color(0xFFEF4444)
    val pillBg = if (activeOnline) Color(0xE60B2B22) else Color(0xE6361214)
    val pillBorder = pulseColor.copy(alpha = 0.65f)
    val topInsets = WindowInsets.statusBars.union(WindowInsets.displayCutout)

    Box(modifier = modifier.fillMaxSize()) {
        // Translucent top-to-bottom pulse gradient
        if (pulseAlpha.value > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height((160 + 280 * pulseSweep.value).dp)
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.0f to pulseColor.copy(alpha = 0.36f * pulseAlpha.value),
                                0.35f to pulseColor.copy(alpha = 0.16f * pulseAlpha.value),
                                0.72f to pulseColor.copy(alpha = 0.05f * pulseAlpha.value),
                                1.0f to Color.Transparent
                            )
                        )
                    )
            )
        }

        // Small rounded pill with Material Cloud icon on left and Online / Offline on right
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(topInsets)
                .padding(top = 12.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            AnimatedVisibility(
                visible = showPill,
                enter = fadeIn(tween(150)) +
                    slideInVertically(
                        animationSpec = spring(dampingRatio = 0.66f, stiffness = Spring.StiffnessMedium)
                    ) { -it } +
                    scaleIn(initialScale = 0.86f, animationSpec = spring(dampingRatio = 0.68f)),
                exit = fadeOut(tween(220)) +
                    slideOutVertically(tween(200)) { -it / 2 } +
                    scaleOut(targetScale = 0.90f, animationSpec = tween(200))
            ) {
                Row(
                    modifier = Modifier
                        .shadow(10.dp, RoundedCornerShape(999.dp))
                        .clip(RoundedCornerShape(999.dp))
                        .background(pillBg)
                        .border(1.dp, pillBorder, RoundedCornerShape(999.dp))
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (activeOnline) Icons.Rounded.CloudDone else Icons.Rounded.CloudOff,
                        contentDescription = stringResource(
                            if (activeOnline) R.string.cd_cloud_online else R.string.cd_cloud_offline
                        ),
                        tint = pulseColor,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (activeOnline) "Online" else "Offline",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White
                    )
                }
            }
        }
    }
}
