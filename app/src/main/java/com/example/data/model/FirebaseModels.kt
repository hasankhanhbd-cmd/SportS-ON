package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val photoUrl: String? = null,
    val preferredCategory: String = "ALL",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class FavoriteMatch(
    @DocumentId val id: String = "",
    val userId: String = "",
    val matchKey: String = "",
    val matchTitle: String = "",
    val league: String = "",
    val category: String = "",
    val team1Name: String = "",
    val team2Name: String = "",
    val note: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

sealed interface FirestoreUiState<out T> {
    data object Loading : FirestoreUiState<Nothing>
    data class Success<T>(val data: T) : FirestoreUiState<T>
    data class Error(val message: String) : FirestoreUiState<Nothing>
}

fun SportsMatch.toFavoriteMatchKey(): String {
    val raw = airtableId.ifBlank { id }.ifBlank { title }
    val sanitized = raw
        .trim()
        .replace(Regex("[^a-zA-Z0-9_-]"), "_")
        .replace(Regex("_+"), "_")
        .trim('_')
        .take(120)
    return sanitized.ifBlank { "match_${raw.hashCode().toUInt()}" }
}
