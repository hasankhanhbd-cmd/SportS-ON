package com.example

import com.example.data.model.MatchStatus
import com.example.data.model.SportsMatch
import com.example.data.model.StreamPlayerType
import com.example.data.remote.AirtableMappers
import com.example.data.remote.AirtableRecordDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AirtableMappersTest {

    @Test
    fun parseStreamWithPipeHeaders_extractsCleanUrlAndHeaders() {
        val raw = "https://cdn.example.com/live/master.m3u8|Referer=https%3A%2F%2Fplayer.site%2F&User-Agent=CustomUA"
        val server = AirtableMappers.parseStreamWithPipeHeaders(
            id = "s1",
            label = "HD 1",
            playerType = StreamPlayerType.SHAKA,
            rawUrl = raw,
        )

        assertEquals("https://cdn.example.com/live/master.m3u8", server.url)
        assertEquals("https://player.site/", server.referer)
        assertEquals("CustomUA", server.userAgent)
        assertEquals("HLS", server.badgeLabel)
    }

    @Test
    fun mapRecordToStream_parsesExtraDataJsonAndClearKey() {
        val record = AirtableRecordDto(
            id = "recStream1",
            fields = mapOf(
                "label" to "Server 2",
                "player_type" to "custom",
                "url" to "https://cdn.example.com/stream.mpd",
                "extra_data" to """{"Referer": "https://ref.example.com/", "keyid": "0123456789abcdef0123456789abcdef", "key": "fedcba9876543210fedcba9876543210"}""",
            ),
        )

        val stream = AirtableMappers.mapRecordToStream(record, 0)!!
        assertEquals(StreamPlayerType.CUSTOM, stream.playerType)
        assertEquals("https://ref.example.com/", stream.referer)
        assertTrue(stream.hasClearKeyDrm)
        assertEquals("DRM", stream.badgeLabel)
    }

    @Test
    fun sportsMatch_computeStatus_respectsDbAndTimeWindows() {
        val now = 1_700_000_000_000L
        val footballDuration = AirtableMappers.computeMatchDurationMs("football", "Premier League")
        assertEquals(150L * 60_000L, footballDuration)

        val upcoming = SportsMatch(
            id = "1",
            airtableId = "rec1",
            title = "Team A vs Team B",
            category = "football",
            league = "EPL",
            team1Name = "Team A",
            team1FlagUrl = "",
            team2Name = "Team B",
            team2FlagUrl = "",
            kickoffTimeRaw = "",
            kickoffMs = now + 600_000L,
            durationMs = footballDuration,
            dbStatus = "Upcoming",
        )
        assertEquals(MatchStatus.UPCOMING, upcoming.computeStatus(now))

        val liveByTime = upcoming.copy(kickoffMs = now - 600_000L)
        assertEquals(MatchStatus.LIVE, liveByTime.computeStatus(now))

        val endedByTime = upcoming.copy(kickoffMs = now - footballDuration - 60_000L)
        assertEquals(MatchStatus.ENDED, endedByTime.computeStatus(now))
    }
}
