package com.example.data.remote

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Path
import retrofit2.http.Query

@JsonClass(generateAdapter = true)
data class AirtableListResponse(
    @Json(name = "records") val records: List<AirtableRecordDto> = emptyList(),
    @Json(name = "offset") val offset: String? = null,
)

@JsonClass(generateAdapter = true)
data class AirtableRecordDto(
    @Json(name = "id") val id: String = "",
    @Json(name = "fields") val fields: Map<String, Any?> = emptyMap(),
)

interface AirtableApi {

    @GET("v0/{baseId}/Matches")
    suspend fun getMatches(
        @Path("baseId") baseId: String,
        @Header("Authorization") authHeader: String,
        @Query("maxRecords") maxRecords: Int = 200,
    ): AirtableListResponse

    @GET("v0/{baseId}/Streams")
    suspend fun getStreamsSorted(
        @Path("baseId") baseId: String,
        @Header("Authorization") authHeader: String,
        @Query("filterByFormula") filterByFormula: String,
        @Query("sort[0][field]") sortField: String = "sort_order",
        @Query("sort[0][direction]") sortDirection: String = "asc",
    ): AirtableListResponse

    @GET("v0/{baseId}/Streams")
    suspend fun getStreamsUnsorted(
        @Path("baseId") baseId: String,
        @Header("Authorization") authHeader: String,
        @Query("filterByFormula") filterByFormula: String,
    ): AirtableListResponse

    @GET("v0/{baseId}/AppLinks")
    suspend fun getAppLinks(
        @Path("baseId") baseId: String,
        @Header("Authorization") authHeader: String,
        @Query("maxRecords") maxRecords: Int = 1,
    ): AirtableListResponse
}
