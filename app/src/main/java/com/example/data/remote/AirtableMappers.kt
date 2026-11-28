package com.example.data.remote

import com.example.data.model.AppLinksInfo
import com.example.data.model.SportsMatch
import com.example.data.model.StreamPlayerType
import com.example.data.model.StreamServer
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import java.net.URLDecoder
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

object AirtableMappers {

    const val PROXY_BASE = "https://sltvbd.live/proxy.php"

    private val moshi = Moshi.Builder().build()
    private val mapAdapter = moshi.adapter<Map<String, Any?>>(
        Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
    )

    private fun Map<String, Any?>.str(key: String): String {
        val value = this[key] ?: return ""
        return when (value) {
            is String -> value.trim()
            is Double -> if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()
            is Number -> value.toString()
            is Boolean -> value.toString()
            else -> value.toString().trim()
        }
    }

    private fun Map<String, Any?>.firstNonBlank(vararg keys: String): String {
        for (k in keys) {
            val v = str(k)
            if (v.isNotBlank()) return v
        }
        return ""
    }

    fun mapRecordToMatch(record: AirtableRecordDto): SportsMatch? {
        val f = record.fields
        val title = f.str("match_title")
        if (title.isBlank()) return null

        val category = f.str("category")
        val league = f.str("league")
        val kickoffRaw = f.str("kickoff_time")
        val kickoffMs = parseKickoffMs(kickoffRaw)
        val durationMs = computeMatchDurationMs(category, league)

        val inlineStreams = buildList {
            addInlineIfPresent(
                id = "${record.id}_jw",
                label = "Server 1",
                type = StreamPlayerType.PLYR,
                rawUrl = f.str("jw_url"),
            )
            addInlineIfPresent(
                id = "${record.id}_custom",
                label = "Server 2",
                type = StreamPlayerType.CUSTOM,
                rawUrl = f.str("custom_url"),
                keyId = f.str("custom_keyid"),
                key = f.str("custom_key"),
            )
            addInlineIfPresent(
                id = "${record.id}_fluid",
                label = "Server 3",
                type = StreamPlayerType.JW,
                rawUrl = f.str("fluid_url"),
                referer = f.str("fluid_referer"),
                origin = f.str("fluid_origin"),
                userAgent = f.str("fluid_useragent"),
                cookie = f.str("fluid_cookie"),
            )
            addInlineIfPresent(
                id = "${record.id}_shaka",
                label = "Server 4",
                type = StreamPlayerType.SHAKA,
                rawUrl = f.str("shaka_url"),
                referer = f.str("shaka_referer"),
                origin = f.str("shaka_origin"),
                userAgent = f.str("shaka_useragent"),
                cookie = f.str("shaka_cookie"),
                keyId = f.str("shaka_keyid"),
                key = f.str("shaka_key"),
            )
            addInlineIfPresent(
                id = "${record.id}_jwplayer",
                label = "Server 5",
                type = StreamPlayerType.JWPLAYER,
                rawUrl = f.str("jwplayer_url"),
            )
            addInlineIfPresent(
                id = "${record.id}_iframe",
                label = "Server 6",
                type = StreamPlayerType.IFRAME,
                rawUrl = f.str("iframe_url"),
            )
            addInlineIfPresent(
                id = "${record.id}_proxy",
                label = "Server 7",
                type = StreamPlayerType.PROXY,
                rawUrl = f.str("proxy_url"),
                referer = f.firstNonBlank("proxy_referer", "shaka_referer"),
            )
        }

        return SportsMatch(
            id = f.firstNonBlank("db_id", "id"),
            airtableId = record.id,
            title = title,
            category = category,
            league = league,
            team1Name = f.str("team1_name").ifBlank { "Team 1" },
            team1FlagUrl = f.str("team1_flag_url"),
            team2Name = f.str("team2_name").ifBlank { "Team 2" },
            team2FlagUrl = f.str("team2_flag_url"),
            kickoffTimeRaw = kickoffRaw,
            kickoffMs = kickoffMs,
            durationMs = durationMs,
            dbStatus = f.str("status").ifBlank { "Upcoming" },
            inlineStreams = inlineStreams,
        )
    }

    private fun MutableList<StreamServer>.addInlineIfPresent(
        id: String,
        label: String,
        type: StreamPlayerType,
        rawUrl: String,
        referer: String = "",
        origin: String = "",
        userAgent: String = "",
        cookie: String = "",
        keyId: String = "",
        key: String = "",
    ) {
        if (rawUrl.isBlank()) return
        add(
            parseStreamWithPipeHeaders(
                id = id,
                label = label,
                playerType = type,
                rawUrl = rawUrl,
                baseHeaders = mapOf(
                    "referer" to referer,
                    "origin" to origin,
                    "useragent" to userAgent,
                    "cookie" to cookie,
                    "keyid" to keyId,
                    "key" to key,
                ),
            )
        )
    }

    fun mapRecordToStream(record: AirtableRecordDto, index: Int): StreamServer? {
        val f = record.fields
        val rawUrl = f.str("url")
        if (rawUrl.isBlank()) return null

        val colHeaders = normalizeExtraMap(
            mapOf(
                "referer" to f.firstNonBlank("referer", "Referer", "referrer"),
                "origin" to f.firstNonBlank("origin", "Origin"),
                "useragent" to f.firstNonBlank("useragent", "user_agent", "User_Agent"),
                "cookie" to f.firstNonBlank("cookie", "Cookie"),
                "keyid" to f.firstNonBlank("keyid", "key_id"),
                "key" to f.str("key"),
            )
        )
        val extraParsed = parseExtraData(f["extra_data"])
        val mergedHeaders = colHeaders + extraParsed

        val label = f.str("label").ifBlank { "Server ${index + 1}" }
        val playerType = StreamPlayerType.fromRaw(f.str("player_type"))

        return parseStreamWithPipeHeaders(
            id = record.id.ifBlank { "dyn_$index" },
            label = label,
            playerType = playerType,
            rawUrl = rawUrl,
            baseHeaders = mergedHeaders,
        )
    }

    fun parseStreamWithPipeHeaders(
        id: String,
        label: String,
        playerType: StreamPlayerType,
        rawUrl: String,
        baseHeaders: Map<String, String> = emptyMap(),
    ): StreamServer {
        val trimmed = rawUrl.trim()
        val pipeIdx = trimmed.indexOf('|')
        val cleanUrl: String
        val pipeHeaders: Map<String, String>

        if (pipeIdx > 0) {
            cleanUrl = trimmed.substring(0, pipeIdx).trim()
            val headerPart = trimmed.substring(pipeIdx + 1)
            val rawMap = mutableMapOf<String, String>()
            headerPart.split(Regex("&(?=[A-Za-z\\-_]+=)")).forEach { pair ->
                val eq = pair.indexOf('=')
                if (eq > 0) {
                    val k = pair.substring(0, eq).trim()
                    val v = pair.substring(eq + 1).trim()
                    val decoded = runCatching { URLDecoder.decode(v, "UTF-8") }.getOrDefault(v)
                    rawMap[k] = decoded
                }
            }
            pipeHeaders = normalizeExtraMap(rawMap)
        } else {
            cleanUrl = trimmed
            pipeHeaders = emptyMap()
        }

        val combined = pipeHeaders + baseHeaders.filterValues { it.isNotBlank() }

        return StreamServer(
            id = id,
            label = label,
            playerType = playerType,
            url = cleanUrl,
            referer = combined["referer"].orEmpty(),
            origin = combined["origin"].orEmpty(),
            userAgent = combined["useragent"].orEmpty(),
            cookie = combined["cookie"].orEmpty(),
            keyId = combined["keyid"].orEmpty().lowercase(),
            key = combined["key"].orEmpty().lowercase(),
        )
    }

    fun buildProxyUrl(server: StreamServer): String {
        val sb = StringBuilder(PROXY_BASE)
        sb.append("?url=").append(encodeParam(server.url))
        if (server.referer.isNotBlank()) sb.append("&ref=").append(encodeParam(server.referer))
        if (server.origin.isNotBlank()) sb.append("&ori=").append(encodeParam(server.origin))
        if (server.userAgent.isNotBlank()) sb.append("&ua=").append(encodeParam(server.userAgent))
        if (server.cookie.isNotBlank()) sb.append("&ck=").append(encodeParam(server.cookie))
        return sb.toString()
    }

    private fun encodeParam(value: String): String =
        runCatching { URLEncoder.encode(value, "UTF-8") }.getOrDefault(value)

    fun mapRecordToAppLinks(record: AirtableRecordDto): AppLinksInfo {
        val f = record.fields
        return AppLinksInfo(
            playstore = f.str("playstore"),
            appstore = f.str("appstore"),
            direct = f.str("direct"),
            bannerLink = f.str("banner_link"),
            bannerTitle = f.str("banner_title"),
            bannerDesc = f.str("banner_desc"),
        )
    }

    private fun normalizeExtraMap(raw: Map<String, Any?>): Map<String, String> {
        val out = mutableMapOf<String, String>()
        raw.forEach { (k, v) ->
            val strVal = v?.toString()?.trim().orEmpty()
            if (strVal.isBlank()) return@forEach
            val norm = k.lowercase().replace(Regex("[^a-z]"), "")
            val targetKey = when (norm) {
                "referer", "referrer", "ref", "shakareferer" -> "referer"
                "origin", "shakaorigin" -> "origin"
                "useragent", "ua", "shakauseragent" -> "useragent"
                "cookie", "cookies", "shakacookie" -> "cookie"
                "keyid", "kid", "shakakeyid" -> "keyid"
                "key", "clearkey", "shakakey" -> "key"
                else -> null
            }
            if (targetKey != null) out[targetKey] = strVal
        }
        return out
    }

    private fun parseExtraData(raw: Any?): Map<String, String> {
        if (raw == null) return emptyMap()
        if (raw is Map<*, *>) {
            val mapped = raw.entries.associate { (k, v) -> k.toString() to v }
            return normalizeExtraMap(mapped)
        }
        val text = raw.toString().trim()
        if (text.isBlank()) return emptyMap()

        // Try JSON object via Moshi
        val normalizedQuotes = text
            .replace('\u201C', '"')
            .replace('\u201D', '"')
            .replace('\u2018', '\'')
            .replace('\u2019', '\'')
        runCatching {
            val parsedMap = mapAdapter.fromJson(normalizedQuotes)
            if (parsedMap != null) return normalizeExtraMap(parsedMap)
        }

        // Plain URL treated as referer
        if (text.startsWith("http://", ignoreCase = true) || text.startsWith("https://", ignoreCase = true)) {
            return mapOf("referer" to text)
        }

        // Line / semicolon separated key:value or key=value
        val kv = mutableMapOf<String, Any?>()
        val lineRegex = Regex("^\\s*([A-Za-z_\\- ]+?)\\s*[:=]\\s*(.+?)\\s*$")
        text.split(Regex("[\\n;]+")).forEach { line ->
            val match = lineRegex.find(line)
            if (match != null) {
                kv[match.groupValues[1]] = match.groupValues[2]
            }
        }
        return normalizeExtraMap(kv)
    }

    fun computeMatchDurationMs(category: String, league: String): Long {
        val cat = category.lowercase()
        val lge = league.lowercase()
        val minutes = when {
            cat.contains("football") -> 150L
            cat.contains("cricket") || cat.contains("odi") || cat.contains("t20") -> {
                if (cat.contains("odi") || lge.contains("odi")) 510L else 240L
            }
            else -> 210L
        }
        return minutes * 60_000L
    }

    fun parseKickoffMs(raw: String): Long {
        if (raw.isBlank()) return 0L
        val normalized = raw.trim().replace(' ', 'T')
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm'Z'",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mmXXX",
            "yyyy-MM-dd'T'HH:mm:ss",
            "yyyy-MM-dd'T'HH:mm",
        )
        for (pattern in patterns) {
            runCatching {
                val sdf = SimpleDateFormat(pattern, Locale.US)
                if (!pattern.contains("XXX")) {
                    sdf.timeZone = TimeZone.getTimeZone("UTC")
                }
                sdf.isLenient = true
                val date = sdf.parse(normalized)
                if (date != null) return date.time
            }
        }
        return 0L
    }
}
