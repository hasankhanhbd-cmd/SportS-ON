package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.model.FavoriteMatch
import com.example.data.model.SportsMatch
import com.example.data.model.UserProfile
import com.example.data.model.toFavoriteMatchKey
import com.example.firebase.OperationType
import com.example.firebase.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class FirestoreWatchlistRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireSignedInUid(expectedUserId: String): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
        check(uid == expectedUserId) { "Signed-in user changed; refusing cross-user Firestore access." }
        return uid
    }

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        require(userId.isNotBlank()) { "User ID must not be blank" }
        val docRef = db.collection("users").document(userId)
        emitAll(
            docRef.snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else {
                        null
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, docRef.path)
                    }
                    throw error
                }
        )
    }

    fun observeFavorites(userId: String): Flow<List<FavoriteMatch>> = flow {
        require(userId.isNotBlank()) { "User ID must not be blank" }
        val collectionPath = "users/$userId/favorites"
        emitAll(
            db.collection("users")
                .document(userId)
                .collection("favorites")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(FavoriteMatch::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, collectionPath)
                    }
                    throw error
                }
        )
    }

    suspend fun ensureUserProfile(
        userId: String,
        displayName: String,
        photoUrl: String?,
        preferredCategory: String = "ALL",
    ): Result<Unit> {
        val docPath = "users/$userId"
        return try {
            val uid = requireSignedInUid(userId)
            val safeName = displayName.trim().ifBlank { "SportS ON Fan" }.take(80)
            val safePhoto = photoUrl?.trim()?.takeIf { it.isNotBlank() }?.take(500)
            val safeCategory = if (preferredCategory in ALLOWED_CATEGORIES) preferredCategory else "ALL"
            val docRef = db.collection("users").document(uid)
            val existing = docRef.get().await()
            if (!existing.exists()) {
                val createPayload = mutableMapOf<String, Any>(
                    "userId" to uid,
                    "displayName" to safeName,
                    "preferredCategory" to safeCategory,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                if (safePhoto != null) {
                    createPayload["photoUrl"] = safePhoto
                }
                docRef.set(createPayload).await()
            } else {
                val updatePayload = mutableMapOf<String, Any>(
                    "displayName" to safeName,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                if (safePhoto != null) {
                    updatePayload["photoUrl"] = safePhoto
                }
                docRef.update(updatePayload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updatePreferredCategory(userId: String, preferredCategory: String): Result<Unit> {
        val docPath = "users/$userId"
        return try {
            val uid = requireSignedInUid(userId)
            val safeCategory = if (preferredCategory in ALLOWED_CATEGORIES) preferredCategory else "ALL"
            val docRef = db.collection("users").document(uid)
            if (docRef.get().await().exists()) {
                docRef.update(
                    mapOf(
                        "preferredCategory" to safeCategory,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveFavoriteMatch(
        userId: String,
        match: SportsMatch,
        note: String = "",
    ): Result<Unit> {
        val matchKey = match.toFavoriteMatchKey()
        val docPath = "users/$userId/favorites/$matchKey"
        return try {
            val uid = requireSignedInUid(userId)
            val safeTitle = match.title.trim().ifBlank {
                listOf(match.team1Name, match.team2Name).filter { it.isNotBlank() }.joinToString(" vs ")
            }.ifBlank { "Live Match" }.take(120)
            val safeNote = note.trim().take(240)
            val docRef = db.collection("users").document(uid).collection("favorites").document(matchKey)
            val existing = docRef.get().await()
            if (existing.exists()) {
                docRef.update(
                    mapOf(
                        "matchTitle" to safeTitle,
                        "league" to match.league.trim().take(80),
                        "category" to match.category.trim().take(40),
                        "team1Name" to match.team1Name.trim().take(60),
                        "team2Name" to match.team2Name.trim().take(60),
                        "note" to safeNote,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            } else {
                val payload = mapOf(
                    "userId" to uid,
                    "matchKey" to matchKey,
                    "matchTitle" to safeTitle,
                    "league" to match.league.trim().take(80),
                    "category" to match.category.trim().take(40),
                    "team1Name" to match.team1Name.trim().take(60),
                    "team2Name" to match.team2Name.trim().take(60),
                    "note" to safeNote,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateFavoriteNote(
        userId: String,
        matchKey: String,
        note: String,
    ): Result<Unit> {
        val docPath = "users/$userId/favorites/$matchKey"
        return try {
            val uid = requireSignedInUid(userId)
            require(matchKey.isNotBlank()) { "matchKey must not be blank" }
            db.collection("users")
                .document(uid)
                .collection("favorites")
                .document(matchKey)
                .update(
                    mapOf(
                        "note" to note.trim().take(240),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun removeFavoriteMatch(userId: String, matchKey: String): Result<Unit> {
        val docPath = "users/$userId/favorites/$matchKey"
        return try {
            val uid = requireSignedInUid(userId)
            require(matchKey.isNotBlank()) { "matchKey must not be blank" }
            db.collection("users")
                .document(uid)
                .collection("favorites")
                .document(matchKey)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    private companion object {
        val ALLOWED_CATEGORIES = setOf("ALL", "LIVE", "FOOTBALL", "CRICKET", "SAVED")
    }
}
