package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LoaderBgNavy
import com.example.ui.theme.LoaderDotCrimson
import com.example.ui.theme.LoaderDotGold
import com.example.ui.theme.LoaderDotOrange
import kotlin.math.cos
import kotlin.math.PI
import kotlin.math.min

private const val DOT_COUNT = 7
private const val CYCLE_DURATION_MS = 1_500f
private const val STAGGER_DELAY_MS = 200f

private fun easeInOut(t: Float): Float {
    val clamped = t.coerceIn(0f, 1f)
    return 0.5f * (1f - cos(PI.toFloat() * clamped))
}

private fun evaluateDotFrame(elapsedMs: Float, delayMs: Float): Pair<Float, Color> {
    val localMs = elapsedMs - delayMs
    if (localMs < 0f) {
        return 0.2f to LoaderDotCrimson
    }
    val t = (localMs % CYCLE_DURATION_MS) / CYCLE_DURATION_MS
    return when {
        t < 0.40f -> {
            val e = easeInOut(t / 0.40f)
            val scale = 0.2f + (1.0f - 0.2f) * e
            val color = lerp(LoaderDotCrimson, LoaderDotOrange, e)
            scale to color
        }
        t < 0.50f -> {
            val e = easeInOut((t - 0.40f) / 0.10f)
            val color = lerp(LoaderDotOrange, LoaderDotGold, e)
            1.0f to color
        }
        else -> {
            val e = easeInOut((t - 0.50f) / 0.50f)
            val scale = 1.0f + (0.2f - 1.0f) * e
            val color = lerp(LoaderDotGold, LoaderDotCrimson, e)
            scale to color
        }
    }
}

@Composable
fun StreamLoadingOverlay(
    isConnecting: Boolean,
    hasError: Boolean = false,
    resetKey: Any?,
    modifier: Modifier = Modifier,
) {
    val isVisible = isConnecting && !hasError
    var startTimeNs by remember(resetKey) { mutableLongStateOf(0L) }
    var elapsedMs by remember(resetKey) { mutableLongStateOf(0L) }

    LaunchedEffect(isVisible, resetKey) {
        if (!isVisible) {
            startTimeNs = 0L
            elapsedMs = 0L
            return@LaunchedEffect
        }
        startTimeNs = 0L
        while (true) {
            withFrameNanos { frameTimeNs ->
                if (startTimeNs == 0L) {
                    startTimeNs = frameTimeNs
                }
                elapsedMs = (frameTimeNs - startTimeNs) / 1_000_000L
            }
        }
    }

    AnimatedVisibility(
        visible = isVisible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier
            .fillMaxSize()
            .testTag("stream_loading_overlay"),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(LoaderBgNavy),
            contentAlignment = Alignment.Center,
        ) {
            val minDimDp = min(maxWidth.value, maxHeight.value)
            val dotSize = (minDimDp * 0.042f).coerceIn(7f, 11f).dp
            val dotSpacing = (dotSize.value * 0.4f).coerceIn(3f, 5f).dp
            val elapsedFloat = elapsedMs.toFloat()

            Row(
                horizontalArrangement = Arrangement.spacedBy(dotSpacing),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.testTag("stream_loading_dots_row"),
            ) {
                for (index in 0 until DOT_COUNT) {
                    val (scale, color) = evaluateDotFrame(
                        elapsedMs = elapsedFloat,
                        delayMs = index * STAGGER_DELAY_MS,
                    )
                    Box(
                        modifier = Modifier
                            .size(dotSize)
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                            }
                            .clip(CircleShape)
                            .background(color),
                    )
                }
            }
        }
    }
}
