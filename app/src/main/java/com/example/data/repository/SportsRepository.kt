package com.example.data.repository

import com.example.BuildConfig
import com.example.data.local.PreferencesRepository
import com.example.data.model.AppLinksInfo
import com.example.data.model.MatchStatus
import com.example.data.model.SportsMatch
import com.example.data.model.StreamServer
import com.example.data.remote.AirtableApi
import com.example.data.remote.AirtableMappers
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.util.concurrent.TimeUnit

data class MatchesFetchResult(
    val matches: List<SportsMatch>,
    val isFromCache: Boolean,
)

class SportsRepository(
    private val prefs: PreferencesRepository,
) {
    private val baseId: String = BuildConfig.AIRTABLE_BASE_ID
    private val authHeader: String = "Bearer ${BuildConfig.AIRTABLE_TOKEN}"

    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val api: AirtableApi = Retrofit.Builder()
        .baseUrl("https://api.airtable.com/")
        .client(okHttpClient)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()
        .create(AirtableApi::class.java)

    suspend fun fetchMatches(): MatchesFetchResult = withContext(Dispatchers.IO) {
        val remoteMatches = runCatching {
            val response = api.getMatches(baseId = baseId, authHeader = authHeader)
            response.records.mapNotNull { AirtableMappers.mapRecordToMatch(it) }
        }.getOrNull()

        if (!remoteMatches.isNullOrEmpty()) {
            prefs.saveCachedMatches(remoteMatches)
            MatchesFetchResult(matches = sortMatches(remoteMatches), isFromCache = false)
        } else {
            val cached = prefs.getCachedMatches()
            MatchesFetchResult(matches = sortMatches(cached), isFromCache = true)
        }
    }

    suspend fun fetchStreamsForMatch(match: SportsMatch): List<StreamServer> = withContext(Dispatchers.IO) {
        val formula = when {
            match.airtableId.isNotBlank() -> "{match_airtable_id}='${match.airtableId}'"
            match.id.startsWith("rec") -> "{match_airtable_id}='${match.id}'"
            match.id.isNotBlank() -> "OR({match_db_id}='${match.id}', {match_db_id}=${match.id})"
            else -> ""
        }

        val dynamicStreams = if (formula.isNotBlank()) {
            runCatching {
                val sorted = runCatching {
                    api.getStreamsSorted(
                        baseId = baseId,
                        authHeader = authHeader,
                        filterByFormula = formula,
                    )
                }.getOrNull()
                val response = sorted ?: api.getStreamsUnsorted(
                    baseId = baseId,
                    authHeader = authHeader,
                    filterByFormula = formula,
                )
                response.records.mapIndexedNotNull { idx, rec ->
                    AirtableMappers.mapRecordToStream(rec, idx)
                }
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }

        (dynamicStreams + match.inlineStreams).distinctBy { "${it.label}|${it.url}" }
    }

    suspend fun fetchAppLinks(): AppLinksInfo? = withContext(Dispatchers.IO) {
        runCatching {
            val res = api.getAppLinks(baseId = baseId, authHeader = authHeader)
            res.records.firstOrNull()?.let { AirtableMappers.mapRecordToAppLinks(it) }
        }.getOrNull()
    }

    fun sortMatches(matches: List<SportsMatch>, nowMs: Long = System.currentTimeMillis()): List<SportsMatch> {
        return matches.sortedWith { a, b ->
            val statusA = a.computeStatus(nowMs)
            val statusB = b.computeStatus(nowMs)
            val pA = statusPriority(statusA)
            val pB = statusPriority(statusB)
            if (pA != pB) return@sortedWith pA - pB
            when (statusA) {
                MatchStatus.LIVE, MatchStatus.ENDED -> b.kickoffMs.compareTo(a.kickoffMs)
                MatchStatus.UPCOMING -> a.kickoffMs.compareTo(b.kickoffMs)
            }
        }
    }

    private fun statusPriority(status: MatchStatus): Int = when (status) {
        MatchStatus.LIVE -> 1
        MatchStatus.UPCOMING -> 2
        MatchStatus.ENDED -> 3
    }
}
