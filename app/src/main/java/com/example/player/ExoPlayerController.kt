package com.example.player

import android.content.Context
import android.util.Base64
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.drm.DefaultDrmSessionManager
import androidx.media3.exoplayer.drm.FrameworkMediaDrm
import androidx.media3.exoplayer.drm.LocalMediaDrmCallback
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.example.data.model.StreamPlayerType
import com.example.data.model.StreamServer
import com.example.data.model.VideoQualityOption
import com.example.data.remote.AirtableMappers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class PlayerPlaybackState(
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val isMuted: Boolean = false,
    val errorMessage: String? = null,
    val isUsingProxyFallback: Boolean = false,
    val availableQualities: List<VideoQualityOption> = listOf(
        VideoQualityOption(id = "auto", label = "Auto", isAuto = true)
    ),
    val selectedQualityId: String = "auto",
)

@OptIn(UnstableApi::class)
class ExoPlayerController(context: Context) {

    @Volatile
    private var headerReferer: String = ""

    @Volatile
    private var headerOrigin: String = ""

    @Volatile
    private var headerUserAgent: String = ""

    @Volatile
    private var headerCookie: String = ""

    private var currentServer: StreamServer? = null
    private var triedProxyFallback: Boolean = false

    @Volatile
    private var isLaunchOverlayActive: Boolean = true

    @Volatile
    private var isAppInForeground: Boolean = true

    private val _playbackState = MutableStateFlow(PlayerPlaybackState())
    val playbackState: StateFlow<PlayerPlaybackState> = _playbackState.asStateFlow()

    private val headerInterceptor = Interceptor { chain ->
        val builder = chain.request().newBuilder()
        val ref = headerReferer
        val ori = headerOrigin
        val ua = headerUserAgent
        val ck = headerCookie

        if (ref.isNotBlank()) builder.header("Referer", ref)
        if (ori.isNotBlank()) builder.header("Origin", ori)
        if (ua.isNotBlank()) builder.header("User-Agent", ua)
        if (ck.isNotBlank()) builder.header("Cookie", ck)
        chain.proceed(builder.build())
    }

    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(headerInterceptor)
        .followRedirects(true)
        .followSslRedirects(true)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val dataSourceFactory = OkHttpDataSource.Factory(okHttpClient)

    private val mediaAudioAttributes: AudioAttributes = AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
        .build()

    val player: ExoPlayer = ExoPlayer.Builder(context.applicationContext)
        .setAudioAttributes(mediaAudioAttributes, true)
        .build()
        .apply {
            playWhenReady = true
            volume = 0f
            addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    _playbackState.value = _playbackState.value.copy(isPlaying = isPlaying)
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    val buffering = playbackState == Player.STATE_BUFFERING
                    val ready = playbackState == Player.STATE_READY
                    _playbackState.value = _playbackState.value.copy(
                        isBuffering = buffering,
                        errorMessage = if (ready) null else _playbackState.value.errorMessage,
                    )
                    if (ready) {
                        applyVolume()
                        if (isAppInForeground && playWhenReady && !isPlaying) {
                            play()
                        }
                    }
                }

                override fun onTracksChanged(tracks: Tracks) {
                    updateQualitiesFromTracks(tracks)
                }

                override fun onPlayerError(error: PlaybackException) {
                    val server = currentServer
                    if (server != null &&
                        !triedProxyFallback &&
                        server.playerType != StreamPlayerType.IFRAME &&
                        server.playerType != StreamPlayerType.PROXY
                    ) {
                        triedProxyFallback = true
                        playStreamInternal(server, viaProxy = true)
                    } else {
                        _playbackState.value = _playbackState.value.copy(
                            isBuffering = false,
                            errorMessage = error.localizedMessage ?: "Unable to play this stream server.",
                        )
                    }
                }
            })
        }

    fun playServer(server: StreamServer) {
        currentServer = server
        triedProxyFallback = server.playerType == StreamPlayerType.PROXY

        if (server.playerType == StreamPlayerType.IFRAME) {
            stopAndClear()
            return
        }

        val startViaProxy = server.playerType == StreamPlayerType.PROXY
        playStreamInternal(server, viaProxy = startViaProxy)
    }

    private fun playStreamInternal(server: StreamServer, viaProxy: Boolean) {
        if (viaProxy) {
            headerReferer = ""
            headerOrigin = ""
            headerUserAgent = ""
            headerCookie = ""
        } else {
            headerReferer = server.referer
            headerOrigin = server.origin
            headerUserAgent = server.userAgent
            headerCookie = server.cookie
        }

        val playUrl = if (viaProxy) AirtableMappers.buildProxyUrl(server) else server.url
        val mimeType = inferMimeType(server.url, viaProxy)

        _playbackState.value = _playbackState.value.copy(
            isBuffering = true,
            errorMessage = null,
            isUsingProxyFallback = viaProxy,
            selectedQualityId = "auto",
            availableQualities = listOf(VideoQualityOption(id = "auto", label = "Auto", isAuto = true)),
        )

        val mediaItemBuilder = MediaItem.Builder().setUri(playUrl)
        if (mimeType != null) {
            mediaItemBuilder.setMimeType(mimeType)
        }
        val mediaItem = mediaItemBuilder.build()

        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)
        if (server.hasClearKeyDrm) {
            val clearKeyBytes = buildClearKeyJwkBytes(server.keyId, server.key)
            if (clearKeyBytes != null) {
                val drmCallback = LocalMediaDrmCallback(clearKeyBytes)
                val drmManager = DefaultDrmSessionManager.Builder()
                    .setUuidAndExoMediaDrmProvider(
                        C.CLEARKEY_UUID,
                        FrameworkMediaDrm.DEFAULT_PROVIDER,
                    )
                    .setMultiSession(true)
                    .build(drmCallback)
                mediaSourceFactory.setDrmSessionManagerProvider { drmManager }
            }
        }

        // Reset any previous quality override when switching servers
        player.trackSelectionParameters = player.trackSelectionParameters
            .buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
            .build()

        val mediaSource = mediaSourceFactory.createMediaSource(mediaItem)
        applyVolume()
        player.setMediaSource(mediaSource)
        player.prepare()
        if (isAppInForeground) {
            player.playWhenReady = true
            player.play()
        } else {
            player.playWhenReady = false
        }
    }

    fun setLaunchOverlayActive(active: Boolean) {
        isLaunchOverlayActive = active
        applyVolume()
        if (!active &&
            isAppInForeground &&
            currentServer != null &&
            currentServer?.playerType != StreamPlayerType.IFRAME
        ) {
            player.playWhenReady = true
            if (!player.isPlaying) {
                player.play()
            }
        }
    }

    fun onForegroundStateChanged(inForeground: Boolean) {
        isAppInForeground = inForeground
        if (!inForeground) {
            player.playWhenReady = false
            player.pause()
        } else if (currentServer != null && currentServer?.playerType != StreamPlayerType.IFRAME) {
            applyVolume()
            player.playWhenReady = true
            player.play()
        }
    }

    fun retryCurrentServer() {
        val server = currentServer ?: return
        playServer(server)
    }

    fun togglePlayPause() {
        if (player.isPlaying) {
            player.playWhenReady = false
            player.pause()
        } else {
            applyVolume()
            player.playWhenReady = true
            player.play()
        }
    }

    fun toggleMute() {
        setMuted(!_playbackState.value.isMuted)
    }

    fun setMuted(muted: Boolean) {
        _playbackState.value = _playbackState.value.copy(isMuted = muted)
        applyVolume()
    }

    private fun applyVolume() {
        player.volume = if (isLaunchOverlayActive || _playbackState.value.isMuted) 0f else 1f
    }

    fun selectQuality(option: VideoQualityOption) {
        if (option.isAuto) {
            player.trackSelectionParameters = player.trackSelectionParameters
                .buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                .build()
            _playbackState.value = _playbackState.value.copy(selectedQualityId = "auto")
            return
        }

        val videoGroup = player.currentTracks.groups.firstOrNull {
            it.type == C.TRACK_TYPE_VIDEO && it.isSupported
        } ?: return

        for (i in 0 until videoGroup.length) {
            val format = videoGroup.getTrackFormat(i)
            val id = "${format.height}_${format.bitrate}"
            if (id == option.id) {
                val override = TrackSelectionOverride(videoGroup.mediaTrackGroup, listOf(i))
                player.trackSelectionParameters = player.trackSelectionParameters
                    .buildUpon()
                    .setOverrideForType(override)
                    .build()
                _playbackState.value = _playbackState.value.copy(selectedQualityId = option.id)
                return
            }
        }
    }

    fun stopAndClear() {
        player.stop()
        player.clearMediaItems()
        _playbackState.value = _playbackState.value.copy(
            isPlaying = false,
            isBuffering = false,
            errorMessage = null,
        )
    }

    fun release() {
        player.release()
    }

    private fun updateQualitiesFromTracks(tracks: Tracks) {
        val options = mutableListOf(VideoQualityOption(id = "auto", label = "Auto", isAuto = true))
        val seenHeights = mutableSetOf<Int>()

        tracks.groups
            .filter { it.type == C.TRACK_TYPE_VIDEO && it.isSupported }
            .forEach { group ->
                for (i in 0 until group.length) {
                    if (!group.isTrackSupported(i)) continue
                    val format = group.getTrackFormat(i)
                    if (format.height > 0 && seenHeights.add(format.height)) {
                        options.add(
                            VideoQualityOption(
                                id = "${format.height}_${format.bitrate}",
                                label = "${format.height}p",
                                width = format.width,
                                height = format.height,
                                bitrate = format.bitrate,
                            )
                        )
                    }
                }
            }

        val sorted = listOf(options.first()) + options.drop(1).sortedByDescending { it.height }
        _playbackState.value = _playbackState.value.copy(availableQualities = sorted)
    }

    private fun inferMimeType(url: String, viaProxy: Boolean): String? {
        val lower = url.lowercase()
        return when {
            lower.contains(".mpd") -> MimeTypes.APPLICATION_MPD
            lower.contains(".m3u8") || viaProxy -> MimeTypes.APPLICATION_M3U8
            else -> null
        }
    }

    private fun buildClearKeyJwkBytes(keyIdHex: String, keyHex: String): ByteArray? {
        val kidBytes = hexToBytes(keyIdHex) ?: return null
        val keyBytes = hexToBytes(keyHex) ?: return null
        val kidB64 = Base64.encodeToString(kidBytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
        val keyB64 = Base64.encodeToString(keyBytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)

        val keyObj = JSONObject().apply {
            put("kty", "oct")
            put("k", keyB64)
            put("kid", kidB64)
        }
        val root = JSONObject().apply {
            put("keys", JSONArray().put(keyObj))
            put("type", "temporary")
        }
        return root.toString().toByteArray(Charsets.UTF_8)
    }

    private fun hexToBytes(hex: String): ByteArray? {
        val clean = hex.replace("-", "").replace(" ", "").trim()
        if (clean.isEmpty() || clean.length % 2 != 0) return null
        return runCatching {
            ByteArray(clean.length / 2) { idx ->
                clean.substring(idx * 2, idx * 2 + 2).toInt(16).toByte()
            }
        }.getOrNull()
    }
}
