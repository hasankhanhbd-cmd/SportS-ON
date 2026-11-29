package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.BallMid
import com.example.ui.theme.BallRim
import com.example.ui.theme.BallShadow
import com.example.ui.theme.BallWhite
import com.example.ui.theme.GrassDark
import com.example.ui.theme.GrassGlow
import com.example.ui.theme.GrassHighlight
import com.example.ui.theme.GrassLight
import com.example.ui.theme.GrassMid
import com.example.ui.theme.HoleCore
import com.example.ui.theme.HoleRimBrown
import com.example.ui.theme.HoleRimGold
import com.example.ui.theme.HoleRimOuter
import com.example.ui.theme.InterFontFamily
import com.example.ui.theme.PointerWhite
import com.example.ui.theme.SpaceGroteskFontFamily
import com.example.ui.theme.StadiumBeamBlue
import com.example.ui.theme.StadiumChalkLine
import com.example.ui.theme.StadiumPitchDeep
import com.example.ui.theme.StadiumPitchMid
import com.example.ui.theme.StadiumPitchTop
import com.example.ui.theme.StadiumSkyDeep
import com.example.ui.theme.StadiumSkyMid
import com.example.ui.theme.StadiumSkyTop
import com.example.ui.theme.StadiumTealGlow
import com.example.ui.theme.SubstatusBlue
import com.example.ui.theme.TrackBgDark
import com.example.ui.theme.TrackBorderBlue
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
fun AppLaunchLoadingOverlay(
    visible: Boolean,
    isDataLoading: Boolean,
    onLoadingFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var progress by remember { mutableFloatStateOf(1f) }
    val latestIsDataLoading by rememberUpdatedState(isDataLoading)
    val latestOnFinished by rememberUpdatedState(onLoadingFinished)

    LaunchedEffect(visible) {
        if (!visible) return@LaunchedEffect
        val startMs = System.currentTimeMillis()
        val minShowcaseMs = 2_400L

        while (progress < 100f) {
            val elapsed = System.currentTimeMillis() - startMs
            val dataReady = (!latestIsDataLoading && elapsed >= minShowcaseMs) || elapsed >= 12_000L
            progress = if (dataReady) {
                (progress + 3.2f).coerceAtMost(100f)
            } else {
                // Smoothly climb toward 88% while data is loading or showcasing
                val cap = if (latestIsDataLoading) 88f else 94f
                val step = if (progress < 60f) 1.35f else 0.45f
                (progress + step).coerceAtMost(cap)
            }
            delay(16L)
        }
        // Hold briefly at 100% ("Ready to Play") before dismissing
        delay(500L)
        latestOnFinished()
    }

    AnimatedVisibility(
        visible = visible,
        exit = fadeOut(animationSpec = tween(durationMillis = 450)),
        modifier = modifier
            .fillMaxSize()
            .testTag("app_launch_loading_overlay"),
    ) {
        val percentInt = progress.roundToInt().coerceIn(1, 100)
        val isReady = percentInt >= 100

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(StadiumSkyDeep)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
            contentAlignment = Alignment.Center,
        ) {
            // Stadium Sky, Spotlights, Arch & Turf Pitch Canvas
            StadiumBackdropCanvas(modifier = Modifier.fillMaxSize())

            // Center Foreground Content
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .offset(y = (-12).dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Image(
                    painter = painterResource(id = R.drawable.sportson_header_logo),
                    contentDescription = stringResource(R.string.app_name),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .height(34.dp)
                        .widthIn(max = 170.dp)
                        .clip(RoundedCornerShape(8.dp)),
                )

                Spacer(modifier = Modifier.height(22.dp))

                Text(
                    text = "$percentInt%",
                    style = TextStyle(
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 44.sp,
                        letterSpacing = (-1.5).sp,
                        fontFeatureSettings = "tnum",
                        color = Color.White,
                    ),
                    modifier = Modifier.testTag("launch_loading_percent"),
                )

                Spacer(modifier = Modifier.height(10.dp))

                // Downward Pointer Triangle
                Canvas(modifier = Modifier.size(width = 20.dp, height = 14.dp)) {
                    val path = Path().apply {
                        moveTo(0f, 0f)
                        lineTo(size.width, 0f)
                        lineTo(size.width / 2f, size.height)
                        close()
                    }
                    drawPath(path = path, color = PointerWhite)
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Glowing Grass Progress Track with Hole & Rolling Ball
                GrassProgressTrack(
                    progress = progress,
                    modifier = Modifier
                        .fillMaxWidth(0.92f)
                        .widthIn(max = 560.dp),
                )

                Spacer(modifier = Modifier.height(26.dp))

                Text(
                    text = stringResource(if (isReady) R.string.ready_status else R.string.loading_status),
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 26.sp,
                    letterSpacing = 1.4.sp,
                    color = Color.White.copy(alpha = 0.94f),
                    textAlign = TextAlign.Center,
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = stringResource(if (isReady) R.string.ready_substatus else R.string.loading_substatus).uppercase(),
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.sp,
                    letterSpacing = 2.2.sp,
                    color = SubstatusBlue.copy(alpha = 0.68f),
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun StadiumBackdropCanvas(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height

        // Base sky vertical/radial gradient
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(StadiumSkyTop, StadiumSkyMid, StadiumSkyDeep),
                center = Offset(w * 0.5f, 0f),
                radius = h * 0.95f,
            ),
            size = size,
        )

        // Center teal atmospheric glow behind progress bar
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(StadiumTealGlow.copy(alpha = 0.52f), Color.Transparent),
                center = Offset(w * 0.5f, h * 0.65f),
                radius = w * 0.68f,
            ),
            radius = w * 0.68f,
            center = Offset(w * 0.5f, h * 0.65f),
        )

        // Left & right stadium floodlight glows
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.85f),
                    StadiumBeamBlue.copy(alpha = 0.34f),
                    Color.Transparent,
                ),
                center = Offset(w * 0.04f, h * 0.14f),
                radius = w * 0.36f,
            ),
            radius = w * 0.36f,
            center = Offset(w * 0.04f, h * 0.14f),
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.85f),
                    StadiumBeamBlue.copy(alpha = 0.34f),
                    Color.Transparent,
                ),
                center = Offset(w * 0.96f, h * 0.14f),
                radius = w * 0.36f,
            ),
            radius = w * 0.36f,
            center = Offset(w * 0.96f, h * 0.14f),
        )

        // Stadium roof arch rim
        drawArc(
            color = StadiumBeamBlue.copy(alpha = 0.18f),
            startAngle = 195f,
            sweepAngle = 150f,
            useCenter = false,
            topLeft = Offset(-w * 0.1f, h * 0.20f),
            size = Size(w * 1.2f, h * 0.36f),
            style = Stroke(width = 2.dp.toPx()),
        )

        // Lower stands shadow band
        drawRect(
            color = Color.Black.copy(alpha = 0.22f),
            topLeft = Offset(0f, h * 0.58f),
            size = Size(w, h * 0.42f),
        )

        // Bottom turf pitch
        val pitchTop = h * 0.79f
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(StadiumPitchTop, StadiumPitchMid, StadiumPitchDeep),
                startY = pitchTop,
                endY = h,
            ),
            topLeft = Offset(0f, pitchTop),
            size = Size(w, h - pitchTop),
        )

        // Diagonal mowed grass stripes on the pitch
        val stripeStep = 28.dp.toPx()
        var x = -h * 0.25f
        while (x < w + h * 0.25f) {
            drawLine(
                color = Color.White.copy(alpha = 0.04f),
                start = Offset(x, pitchTop),
                end = Offset(x - 16.dp.toPx(), h),
                strokeWidth = 3.dp.toPx(),
            )
            x += stripeStep
        }

        // Chalk touchline near top of turf pitch
        val chalkY = pitchTop + (h - pitchTop) * 0.16f
        drawLine(
            color = StadiumChalkLine.copy(alpha = 0.55f),
            start = Offset(0f, chalkY),
            end = Offset(w, chalkY),
            strokeWidth = 2.dp.toPx(),
        )
    }
}

@Composable
private fun GrassProgressTrack(
    progress: Float,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val trackHeight = 50.dp
    val ballSize = 38.dp
    val holeSize = 32.dp
    val fraction = (progress / 100f).coerceIn(0.01f, 1f)

    BoxWithConstraints(
        modifier = modifier
            .height(trackHeight)
            .semantics {
                progressBarRangeInfo = ProgressBarRangeInfo(
                    current = progress.coerceIn(1f, 100f),
                    range = 1f..100f,
                )
            }
            .shadow(
                elevation = 16.dp,
                shape = RoundedCornerShape(999.dp),
                ambientColor = GrassGlow.copy(alpha = 0.5f),
                spotColor = GrassGlow.copy(alpha = 0.5f),
            )
            .clip(RoundedCornerShape(999.dp))
            .background(TrackBgDark.copy(alpha = 0.78f))
            .border(
                width = 2.dp,
                color = TrackBorderBlue.copy(alpha = 0.72f),
                shape = RoundedCornerShape(999.dp),
            ),
    ) {
        val trackWidthPx = with(density) { maxWidth.toPx() }
        val ballDiameterPx = with(density) { ballSize.toPx() }
        val ballRadiusPx = ballDiameterPx / 2f
        val holeSpacePx = with(density) { 22.dp.toPx() }
        val minFillPx = with(density) { 34.dp.toPx() }
        val fillWidthPx = (trackWidthPx * fraction).coerceAtLeast(minFillPx)

        // Grass Fill Canvas
        Canvas(
            modifier = Modifier
                .fillMaxHeight()
                .width(with(density) { fillWidthPx.toDp() })
                .clip(RoundedCornerShape(999.dp)),
        ) {
            // Base rich grass vertical gradient
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(GrassLight, GrassMid, GrassDark),
                ),
                cornerRadius = CornerRadius(size.height / 2f, size.height / 2f),
            )

            // Diagonal grass blade texture strokes
            val bladeGap = 9.dp.toPx()
            var bx = -size.height
            while (bx < size.width + size.height) {
                drawLine(
                    color = GrassHighlight.copy(alpha = 0.35f),
                    start = Offset(bx, size.height),
                    end = Offset(bx + 10.dp.toPx(), 0f),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = GrassDark.copy(alpha = 0.45f),
                    start = Offset(bx + 4.dp.toPx(), size.height),
                    end = Offset(bx + 13.dp.toPx(), 0f),
                    strokeWidth = 2.dp.toPx(),
                )
                bx += bladeGap
            }

            // Glossy upper rim highlight
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color.White.copy(alpha = 0.28f), Color.Transparent),
                    startY = 0f,
                    endY = size.height * 0.45f,
                ),
                size = Size(size.width, size.height * 0.45f),
            )
        }

        // Cup / Hole near right end
        Canvas(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 6.dp)
                .size(holeSize),
        ) {
            val r = size.minDimension / 2f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(HoleCore, HoleCore, HoleRimBrown, HoleRimGold, HoleRimOuter),
                    center = Offset(r, r * 0.92f),
                    radius = r,
                ),
                radius = r,
            )
        }

        // Rolling White Dimpled Ball
        val ballCenterX = ballRadiusPx +
            (trackWidthPx - ballDiameterPx - holeSpacePx).coerceAtLeast(0f) * fraction
        val ballLeftPx = (ballCenterX - ballRadiusPx).roundToInt()

        Canvas(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .offset { IntOffset(x = ballLeftPx, y = 0) }
                .size(ballSize)
                .shadow(elevation = 6.dp, shape = CircleShape),
        ) {
            val r = size.minDimension / 2f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(BallWhite, BallMid, BallRim, BallShadow),
                    center = Offset(size.width * 0.32f, size.height * 0.25f),
                    radius = size.minDimension * 0.85f,
                ),
                radius = r,
            )

            // Subtle rotating dimple pattern as ball rolls
            rotate(degrees = progress * 8f) {
                val step = 6.dp.toPx()
                var dy = -r * 0.55f
                while (dy <= r * 0.55f) {
                    var dx = -r * 0.55f
                    while (dx <= r * 0.55f) {
                        if (dx * dx + dy * dy <= (r * 0.62f) * (r * 0.62f)) {
                            drawCircle(
                                color = BallShadow.copy(alpha = 0.35f),
                                radius = 1.2.dp.toPx(),
                                center = Offset(r + dx, r + dy),
                            )
                        }
                        dx += step
                    }
                    dy += step
                }
            }
        }
    }
}
