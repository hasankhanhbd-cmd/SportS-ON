package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.FavoriteMatch
import com.example.data.model.FirestoreUiState
import com.example.data.model.SportsMatch
import com.example.data.model.UserProfile
import com.example.data.model.toFavoriteMatchKey
import com.example.data.repository.FirestoreWatchlistRepository
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class WatchlistViewModel(
    private val repository: FirestoreWatchlistRepository,
    private val currentUserId: String,
) : ViewModel() {

    val favoritesState: StateFlow<FirestoreUiState<List<FavoriteMatch>>> =
        repository.observeFavorites(currentUserId)
            .map<List<FavoriteMatch>, FirestoreUiState<List<FavoriteMatch>>> { items ->
                val sorted = items.sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                FirestoreUiState.Success(sorted)
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing favorites", rootError)
                emit(FirestoreUiState.Error(rootError.message ?: "Failed to sync saved matches"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = FirestoreUiState.Loading,
            )

    val userProfileState: StateFlow<FirestoreUiState<UserProfile?>> =
        repository.observeUserProfile(currentUserId)
            .map<UserProfile?, FirestoreUiState<UserProfile?>> { FirestoreUiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing profile", rootError)
                emit(FirestoreUiState.Error(rootError.message ?: "Failed to sync profile"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = FirestoreUiState.Loading,
            )

    private val _actionError = MutableStateFlow<String?>(null)
    val actionError: StateFlow<String?> = _actionError.asStateFlow()

    private val _isSaving = MutableStateFlow(false)
    val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

    fun syncProfileOnSignIn(displayName: String, photoUrl: String?) {
        viewModelScope.launch {
            repository.ensureUserProfile(
                userId = currentUserId,
                displayName = displayName,
                photoUrl = photoUrl,
            ).onFailure { error ->
                _actionError.value = error.localizedMessage ?: "Failed to sync profile"
            }
        }
    }

    fun syncPreferredCategory(categoryName: String) {
        viewModelScope.launch {
            repository.updatePreferredCategory(currentUserId, categoryName)
                .onFailure { error ->
                    Log.w(TAG, "Category preference sync failed", error)
                }
        }
    }

    fun toggleFavorite(match: SportsMatch) {
        val currentFavorites = (favoritesState.value as? FirestoreUiState.Success)?.data.orEmpty()
        val matchKey = match.toFavoriteMatchKey()
        val alreadySaved = currentFavorites.any { it.matchKey == matchKey }

        viewModelScope.launch {
            _isSaving.value = true
            _actionError.value = null
            val result = if (alreadySaved) {
                repository.removeFavoriteMatch(currentUserId, matchKey)
            } else {
                repository.saveFavoriteMatch(currentUserId, match)
            }
            _isSaving.value = false
            result.onFailure { error ->
                _actionError.value = error.localizedMessage ?: "Unable to update saved match"
            }
        }
    }

    fun updateNote(matchKey: String, note: String) {
        viewModelScope.launch {
            _isSaving.value = true
            _actionError.value = null
            repository.updateFavoriteNote(currentUserId, matchKey, note)
                .onFailure { error ->
                    _actionError.value = error.localizedMessage ?: "Unable to update note"
                }
            _isSaving.value = false
        }
    }

    fun removeFavorite(matchKey: String) {
        viewModelScope.launch {
            _isSaving.value = true
            _actionError.value = null
            repository.removeFavoriteMatch(currentUserId, matchKey)
                .onFailure { error ->
                    _actionError.value = error.localizedMessage ?: "Unable to remove saved match"
                }
            _isSaving.value = false
        }
    }

    fun clearActionError() {
        _actionError.value = null
    }

    private companion object {
        const val TAG = "WatchlistVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
