package com.example.data.model

import com.squareup.moshi.JsonClass

enum class MatchCategory {
    ALL,
    LIVE,
    FOOTBALL,
    CRICKET,
}

enum class MatchStatus {
    LIVE,
    UPCOMING,
    ENDED,
}

enum class StreamPlayerType(val raw: String) {
    PLYR("plyr"),
    CUSTOM("custom"),
    JW("jw"),
    SHAKA("shaka"),
    JWPLAYER("jwplayer"),
    IFRAME("iframe"),
    PROXY("proxy");

    companion object {
        fun fromRaw(raw: String?): StreamPlayerType {
            val normalized = raw?.trim()?.lowercase() ?: return PLYR
            return entries.firstOrNull { it.raw == normalized } ?: PLYR
        }
    }
}

@JsonClass(generateAdapter = true)
data class StreamServer(
    val id: String,
    val label: String,
    val playerType: StreamPlayerType,
    val url: String,
    val referer: String = "",
    val origin: String = "",
    val userAgent: String = "",
    val cookie: String = "",
    val keyId: String = "",
    val key: String = "",
) {
    val hasCustomHeaders: Boolean
        get() = referer.isNotBlank() || origin.isNotBlank() || userAgent.isNotBlank() || cookie.isNotBlank()

    val hasClearKeyDrm: Boolean
        get() = keyId.isNotBlank() && key.isNotBlank()

    val badgeLabel: String
        get() = when {
            playerType == StreamPlayerType.IFRAME -> "WEB"
            hasClearKeyDrm -> "DRM"
            url.contains(".mpd", ignoreCase = true) -> "DASH"
            playerType == StreamPlayerType.PROXY -> "PROXY"
            else -> "HLS"
        }
}

@JsonClass(generateAdapter = true)
data class SportsMatch(
    val id: String,
    val airtableId: String,
    val title: String,
    val category: String,
    val league: String,
    val team1Name: String,
    val team1FlagUrl: String,
    val team2Name: String,
    val team2FlagUrl: String,
    val kickoffTimeRaw: String,
    val kickoffMs: Long,
    val durationMs: Long,
    val dbStatus: String,
    val inlineStreams: List<StreamServer> = emptyList(),
) {
    fun computeStatus(nowMs: Long = System.currentTimeMillis()): MatchStatus {
        val upper = dbStatus.trim().uppercase()
        val isLiveDb = upper == "LIVE"
        val isEndedDb = upper == "ENDED"
        val isTimeOver = kickoffMs > 0L && nowMs >= (kickoffMs + durationMs)

        return when {
            isEndedDb || (!isLiveDb && isTimeOver) -> MatchStatus.ENDED
            isLiveDb || (kickoffMs > 0L && nowMs >= kickoffMs && nowMs < (kickoffMs + durationMs)) -> MatchStatus.LIVE
            else -> MatchStatus.UPCOMING
        }
    }

    val hasAnyPossibleStream: Boolean
        get() = inlineStreams.isNotEmpty() || id.isNotBlank() || airtableId.isNotBlank()
}

@JsonClass(generateAdapter = true)
data class AppLinksInfo(
    val playstore: String = "",
    val appstore: String = "",
    val direct: String = "",
    val bannerLink: String = "",
    val bannerTitle: String = "",
    val bannerDesc: String = "",
) {
    val hasAnyLink: Boolean
        get() = playstore.isNotBlank() || appstore.isNotBlank() || direct.isNotBlank() || bannerLink.isNotBlank()
}

data class VideoQualityOption(
    val id: String,
    val label: String,
    val width: Int = 0,
    val height: Int = 0,
    val bitrate: Int = 0,
    val isAuto: Boolean = false,
)
