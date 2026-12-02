package com.example.ui.components

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.media.AudioManager
import android.provider.Settings
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.BrightnessHigh
import androidx.compose.material.icons.filled.BrightnessLow
import androidx.compose.material.icons.filled.BrightnessMedium
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.outlined.TvOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.R
import com.example.data.model.MatchStatus
import com.example.data.model.SportsMatch
import com.example.data.model.StreamPlayerType
import com.example.data.model.StreamServer
import com.example.player.PlayerPlaybackState
import com.example.ui.theme.ChampionshipGold
import com.example.ui.theme.LiveCrimson
import com.example.ui.theme.ServerPurpleAccent
import com.example.ui.theme.ServerPurpleContainer
import com.example.ui.theme.SpaceGroteskFontFamily
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private enum class PlayerGestureType {
    BRIGHTNESS,
    VOLUME,
}

@OptIn(UnstableApi::class)
@Composable
fun VideoPlayerSurface(
    match: SportsMatch,
    nowMs: Long,
    exoPlayer: ExoPlayer,
    playbackState: PlayerPlaybackState,
    activeServer: StreamServer?,
    servers: List<StreamServer>,
    isLoadingStreams: Boolean,
    isFullscreen: Boolean,
    isAspectZoom: Boolean,
    onTogglePlayPause: () -> Unit,
    onToggleMute: () -> Unit,
    onSetMuted: (Boolean) -> Unit,
    onToggleAspectZoom: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onOpenQualityDialog: () -> Unit,
    onRetry: () -> Unit,
    onNextServer: () -> Unit,
    onClosePlayer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val audioManager = remember(context) {
        context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }
    val status = match.computeStatus(nowMs)
    var controlsVisible by remember { mutableStateOf(true) }
    var activeGestureType by remember { mutableStateOf<PlayerGestureType?>(null) }
    var gestureValue by remember { mutableFloatStateOf(0f) }
    var isDraggingGesture by remember { mutableStateOf(false) }

    val latestIsMuted by rememberUpdatedState(playbackState.isMuted)
    val latestOnSetMuted by rememberUpdatedState(onSetMuted)

    val matchIdentity = match.airtableId.ifBlank { match.id }
    var lastConnectedServerId by remember(matchIdentity) { mutableStateOf<String?>(null) }
    var serverSwitchNonce by remember(matchIdentity) { mutableStateOf(0) }
    LaunchedEffect(matchIdentity, activeServer?.id) {
        val nextId = activeServer?.id
        if (nextId != null) {
            if (lastConnectedServerId != null && lastConnectedServerId != nextId) {
                serverSwitchNonce += 1
            }
            lastConnectedServerId = nextId
        }
    }
    val loaderResetKey = "${matchIdentity}_$serverSwitchNonce"
    var isIframeLoading by remember(activeServer?.id, activeServer?.url) {
        mutableStateOf(activeServer?.playerType == StreamPlayerType.IFRAME)
    }

    LaunchedEffect(controlsVisible, playbackState.isPlaying, activeServer?.id) {
        if (controlsVisible && playbackState.isPlaying) {
            delay(3_500L)
            controlsVisible = false
        }
    }

    LaunchedEffect(isDraggingGesture, activeGestureType, gestureValue) {
        if (!isDraggingGesture && activeGestureType != null) {
            delay(850L)
            activeGestureType = null
        }
    }

    val stageModifier = if (isFullscreen) {
        modifier
            .fillMaxSize()
            .background(Color.Black)
    } else {
        modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .background(Color.Black)
    }

    Box(
        modifier = stageModifier
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { controlsVisible = !controlsVisible },
                )
            }
            .pointerInput(status) {
                if (status == MatchStatus.ENDED) return@pointerInput

                var dragMode: PlayerGestureType? = null
                var dragProgress = 0f
                var lastAppliedVolume = -1

                detectVerticalDragGestures(
                    onDragStart = { offset ->
                        isDraggingGesture = true
                        val isLeftSide = offset.x < (size.width / 2f)
                        if (isLeftSide) {
                            dragMode = PlayerGestureType.BRIGHTNESS
                            val windowBrightness = activity?.window?.attributes?.screenBrightness ?: -1f
                            dragProgress = if (windowBrightness >= 0f) {
                                windowBrightness.coerceIn(0f, 1f)
                            } else {
                                val sysBrightness = runCatching {
                                    Settings.System.getInt(
                                        context.contentResolver,
                                        Settings.System.SCREEN_BRIGHTNESS,
                                    )
                                }.getOrDefault(128)
                                (sysBrightness / 255f).coerceIn(0.05f, 1f)
                            }
                        } else {
                            dragMode = PlayerGestureType.VOLUME
                            val maxVol = audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                                ?.coerceAtLeast(1) ?: 15
                            val curVol = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0
                            if (latestIsMuted) {
                                dragProgress = 0f
                                lastAppliedVolume = -1
                            } else {
                                dragProgress = (curVol.toFloat() / maxVol.toFloat()).coerceIn(0f, 1f)
                                lastAppliedVolume = curVol
                            }
                        }
                        activeGestureType = dragMode
                        gestureValue = dragProgress
                    },
                    onDragEnd = {
                        dragMode = null
                        isDraggingGesture = false
                    },
                    onDragCancel = {
                        dragMode = null
                        isDraggingGesture = false
                    },
                    onVerticalDrag = { change, dragAmount ->
                        change.consume()
                        val mode = dragMode ?: return@detectVerticalDragGestures
                        val travelRange = (size.height.toFloat() * 0.78f).coerceAtLeast(220f)
                        val delta = -dragAmount / travelRange
                        dragProgress = (dragProgress + delta).coerceIn(0f, 1f)
                        gestureValue = dragProgress
                        activeGestureType = mode

                        when (mode) {
                            PlayerGestureType.BRIGHTNESS -> {
                                activity?.window?.let { win ->
                                    val lp = win.attributes
                                    lp.screenBrightness = dragProgress.coerceIn(0.01f, 1f)
                                    win.attributes = lp
                                }
                            }

                            PlayerGestureType.VOLUME -> {
                                val maxVol = audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                                    ?.coerceAtLeast(1) ?: 15
                                val targetVol = (dragProgress * maxVol).roundToInt().coerceIn(0, maxVol)
                                if (targetVol > 0 && latestIsMuted) {
                                    latestOnSetMuted(false)
                                }
                                if (targetVol != lastAppliedVolume) {
                                    lastAppliedVolume = targetVol
                                    audioManager?.setStreamVolume(
                                        AudioManager.STREAM_MUSIC,
                                        targetVol,
                                        0,
                                    )
                                }
                            }
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        when {
            status == MatchStatus.ENDED -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(16.dp),
                ) {
                    Text(
                        text = stringResource(R.string.match_ended_banner).uppercase(),
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 24.sp,
                        letterSpacing = 2.sp,
                        color = LiveCrimson,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = match.title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.75f),
                        textAlign = TextAlign.Center,
                    )
                }
            }

            activeServer?.playerType == StreamPlayerType.IFRAME -> {
                IframeWebPlayer(
                    url = activeServer.url,
                    onLoadingChanged = { isIframeLoading = it },
                    modifier = Modifier.fillMaxSize(),
                )
            }

            activeServer != null -> {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            useController = false
                            keepScreenOn = true
                            setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            )
                            player = exoPlayer
                        }
                    },
                    update = { view ->
                        view.player = exoPlayer
                        view.resizeMode = if (isAspectZoom) {
                            AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                        } else {
                            AspectRatioFrameLayout.RESIZE_MODE_FIT
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }

            isLoadingStreams -> {
                // Handled by StreamLoadingOverlay below for seamless transition to playback
                Box(modifier = Modifier.fillMaxSize())
            }

            else -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(20.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.TvOff,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.65f),
                        modifier = Modifier.size(36.dp),
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.no_streams),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.8f),
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }

        // Animated Live Stream Connecting Overlay (stream fetch, ExoPlayer buffering, & Iframe loading)
        val hasStreamError = status == MatchStatus.ENDED ||
            (activeServer != null && activeServer.playerType != StreamPlayerType.IFRAME && playbackState.errorMessage != null)
        val isStreamConnecting = !hasStreamError &&
            (
                (activeServer == null && isLoadingStreams) ||
                    (activeServer?.playerType == StreamPlayerType.IFRAME && isIframeLoading) ||
                    (activeServer != null && activeServer.playerType != StreamPlayerType.IFRAME && playbackState.isBuffering)
                )
        StreamLoadingOverlay(
            isConnecting = isStreamConnecting,
            hasError = hasStreamError,
            resetKey = loaderResetKey,
            modifier = Modifier.fillMaxSize(),
        )

        // Stream Error Overlay
        if (activeServer != null &&
            activeServer.playerType != StreamPlayerType.IFRAME &&
            playbackState.errorMessage != null &&
            status != MatchStatus.ENDED
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.82f))
                    .padding(16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.ErrorOutline,
                        contentDescription = null,
                        tint = LiveCrimson,
                        modifier = Modifier.size(34.dp),
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.stream_error_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = onRetry,
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.5f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                            modifier = Modifier.testTag("player_retry_button"),
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.retry))
                        }
                        if (servers.size > 1) {
                            Button(
                                onClick = onNextServer,
                                colors = ButtonDefaults.buttonColors(containerColor = LiveCrimson),
                                modifier = Modifier.testTag("player_next_server_button"),
                            ) {
                                Icon(Icons.Filled.SkipNext, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.try_next_server))
                            }
                        }
                    }
                }
            }
        }

        // Interactive Player HUD Overlay
        AnimatedVisibility(
            visible = controlsVisible || playbackState.errorMessage != null || status == MatchStatus.ENDED,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Top scrim
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.78f), Color.Transparent)
                            )
                        )
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f),
                    ) {
                        if (status == MatchStatus.LIVE) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(LiveCrimson)
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                            ) {
                                Text(
                                    text = "LIVE",
                                    color = Color.White,
                                    fontFamily = SpaceGroteskFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                        } else if (status == MatchStatus.UPCOMING && match.kickoffMs > 0L) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color.Black.copy(alpha = 0.65f))
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                            ) {
                                Text(
                                    text = TimeFormatters.formatCountdown(match.kickoffMs, nowMs),
                                    color = ChampionshipGold,
                                    fontFamily = SpaceGroteskFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                        }

                        Text(
                            text = match.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    IconButton(
                        onClick = if (isFullscreen) onToggleFullscreen else onClosePlayer,
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("player_close_button"),
                    ) {
                        Icon(
                            imageVector = if (isFullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Close,
                            contentDescription = stringResource(R.string.cd_close_player),
                            tint = Color.White,
                        )
                    }
                }

                // Center Play/Pause button for ExoPlayer
                if (activeServer != null &&
                    activeServer.playerType != StreamPlayerType.IFRAME &&
                    !playbackState.isBuffering &&
                    playbackState.errorMessage == null &&
                    status != MatchStatus.ENDED
                ) {
                    Surface(
                        onClick = onTogglePlayPause,
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(56.dp)
                            .testTag("player_play_pause_button"),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (playbackState.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = stringResource(R.string.cd_play_pause),
                                tint = Color.White,
                                modifier = Modifier.size(30.dp),
                            )
                        }
                    }
                }

                // Bottom Controls Bar
                if (activeServer != null && status != MatchStatus.ENDED) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter)
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
                                )
                            )
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (activeServer.playerType != StreamPlayerType.IFRAME) {
                                IconButton(
                                    onClick = onToggleMute,
                                    modifier = Modifier.testTag("player_mute_button"),
                                ) {
                                    Icon(
                                        imageVector = if (playbackState.isMuted) {
                                            Icons.AutoMirrored.Filled.VolumeOff
                                        } else {
                                            Icons.AutoMirrored.Filled.VolumeUp
                                        },
                                        contentDescription = stringResource(R.string.cd_mute),
                                        tint = Color.White,
                                    )
                                }

                                val currentQLabel = playbackState.availableQualities
                                    .firstOrNull { it.id == playbackState.selectedQualityId }
                                    ?.label ?: "Auto"

                                Surface(
                                    onClick = onOpenQualityDialog,
                                    shape = RoundedCornerShape(8.dp),
                                    color = Color.White.copy(alpha = 0.16f),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("player_quality_button"),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.HighQuality,
                                            contentDescription = stringResource(R.string.cd_quality),
                                            tint = Color.White,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = currentQLabel,
                                            color = Color.White,
                                            fontFamily = SpaceGroteskFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 11.sp,
                                        )
                                    }
                                }
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (activeServer.playerType != StreamPlayerType.IFRAME) {
                                IconButton(
                                    onClick = onToggleAspectZoom,
                                    modifier = Modifier.testTag("player_aspect_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.AspectRatio,
                                        contentDescription = stringResource(R.string.cd_aspect),
                                        tint = if (isAspectZoom) ChampionshipGold else Color.White,
                                    )
                                }
                            }

                            IconButton(
                                onClick = onToggleFullscreen,
                                modifier = Modifier.testTag("player_fullscreen_button"),
                            ) {
                                Icon(
                                    imageVector = if (isFullscreen) {
                                        Icons.Filled.FullscreenExit
                                    } else {
                                        Icons.Filled.Fullscreen
                                    },
                                    contentDescription = stringResource(R.string.cd_fullscreen),
                                    tint = Color.White,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Brightness / Volume Gesture HUD Indicator
        AnimatedVisibility(
            visible = activeGestureType != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center),
        ) {
            val currentType = activeGestureType
            if (currentType != null) {
                PlayerGestureHudPill(
                    gestureType = currentType,
                    value = gestureValue,
                )
            }
        }
    }
}

@Composable
private fun PlayerGestureHudPill(
    gestureType: PlayerGestureType,
    value: Float,
) {
    val percent = (value * 100f).roundToInt().coerceIn(0, 100)
    val isBrightness = gestureType == PlayerGestureType.BRIGHTNESS
    val icon = when {
        isBrightness && percent < 33 -> Icons.Filled.BrightnessLow
        isBrightness && percent < 68 -> Icons.Filled.BrightnessMedium
        isBrightness -> Icons.Filled.BrightnessHigh
        percent == 0 -> Icons.AutoMirrored.Filled.VolumeOff
        else -> Icons.AutoMirrored.Filled.VolumeUp
    }
    val label = stringResource(
        if (isBrightness) R.string.gesture_brightness else R.string.gesture_volume
    )
    val accentColor = if (isBrightness) ChampionshipGold else LiveCrimson

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color.Black.copy(alpha = 0.80f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
        modifier = Modifier
            .width(196.dp)
            .testTag("player_gesture_hud"),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        tint = accentColor,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White,
                    )
                }
                Text(
                    text = "$percent%",
                    fontFamily = SpaceGroteskFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = accentColor,
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { value.coerceIn(0f, 1f) },
                color = accentColor,
                trackColor = Color.White.copy(alpha = 0.20f),
                strokeCap = StrokeCap.Round,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp),
            )
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun IframeWebPlayer(
    url: String,
    onLoadingChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    LaunchedEffect(url) {
        onLoadingChanged(true)
    }

    DisposableEffect(url) {
        onDispose {
            webViewRef?.apply {
                stopLoading()
                loadUrl("about:blank")
                destroy()
            }
            webViewRef = null
        }
    }

    Box(modifier = modifier.background(Color.Black)) {
        AndroidView(
            factory = { ctx ->
                WebView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                    setBackgroundColor(android.graphics.Color.BLACK)
                    settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        mediaPlaybackRequiresUserGesture = false
                        loadWithOverviewMode = true
                        useWideViewPort = true
                        mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                    }
                    webChromeClient = WebChromeClient()
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?,
                        ): Boolean = false

                        override fun onPageFinished(view: WebView?, url: String?) {
                            onLoadingChanged(false)
                        }
                    }
                    loadUrl(url)
                    webViewRef = this
                }
            },
            update = { view ->
                if (view.url != url) {
                    onLoadingChanged(true)
                    view.loadUrl(url)
                }
            },
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
fun ServerSelectorSection(
    servers: List<StreamServer>,
    activeServer: StreamServer?,
    isLoadingStreams: Boolean,
    onSelectServer: (StreamServer) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
    ) {
        Text(
            text = stringResource(R.string.select_server).uppercase(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            letterSpacing = 1.4.sp,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Spacer(modifier = Modifier.height(8.dp))

        if (isLoadingStreams && servers.isEmpty()) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Loading stream servers...",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else if (servers.isEmpty()) {
            Text(
                text = stringResource(R.string.no_streams),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        } else {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(servers, key = { it.id }) { server ->
                    val isSelected = server.id == activeServer?.id
                    val bgColor = if (isSelected) {
                        ServerPurpleContainer
                    } else {
                        MaterialTheme.colorScheme.surface
                    }
                    val txtColor = if (isSelected) {
                        ServerPurpleAccent
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                    val borderColor = if (isSelected) {
                        ServerPurpleAccent
                    } else {
                        MaterialTheme.colorScheme.outline
                    }

                    Surface(
                        onClick = { onSelectServer(server) },
                        shape = RoundedCornerShape(12.dp),
                        color = bgColor,
                        border = BorderStroke(1.2.dp, borderColor),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("server_chip_${server.id}"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = server.label,
                                style = MaterialTheme.typography.labelLarge,
                                color = txtColor,
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(
                                        if (isSelected) {
                                            ServerPurpleAccent.copy(alpha = 0.2f)
                                        } else {
                                            MaterialTheme.colorScheme.surfaceVariant
                                        }
                                    )
                                    .padding(horizontal = 5.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = server.badgeLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isSelected) {
                                        ServerPurpleAccent
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

