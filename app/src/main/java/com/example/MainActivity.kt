package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.model.FirestoreUiState
import com.example.data.repository.FirestoreWatchlistRepository
import com.example.firebase.attemptAutoSignIn
import com.example.firebase.authStateFlow
import com.example.firebase.configureAppCheck
import com.example.ui.SportsViewModel
import com.example.ui.WatchlistViewModel
import com.example.ui.components.AppLaunchLoadingOverlay
import com.example.ui.screens.LiveSportsScreen
import com.example.ui.theme.SltvbdTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {

    private val viewModel: SportsViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent before any UI or Firebase operations.
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        setContent {
            val context = LocalContext.current
            val scope = rememberCoroutineScope()
            val credentialManager = remember(context) { CredentialManager.create(context) }
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val currentUser by Firebase.auth.authStateFlow()
                .collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)
            val lifecycleOwner = LocalLifecycleOwner.current
            var showLaunchOverlay by rememberSaveable { mutableStateOf(true) }

            LaunchedEffect(Unit) {
                attemptAutoSignIn(
                    context = context,
                    credentialManager = credentialManager,
                    onAuthSuccess = {},
                    onUnauthenticated = {},
                    scope = scope,
                )
            }

            LaunchedEffect(showLaunchOverlay, uiState.playerPlaybackState.isMuted) {
                viewModel.playerController.player.volume =
                    if (showLaunchOverlay || uiState.playerPlaybackState.isMuted) 0f else 1f
            }

            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_STOP -> {
                            viewModel.playerController.player.pause()
                        }
                        Lifecycle.Event.ON_START -> {
                            if (uiState.activeServer != null && uiState.selectedMatch != null) {
                                viewModel.playerController.player.playWhenReady = true
                            }
                        }
                        else -> Unit
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose {
                    lifecycleOwner.lifecycle.removeObserver(observer)
                }
            }

            SltvbdTheme(darkTheme = uiState.isDarkTheme) {
                Box(modifier = Modifier.fillMaxSize()) {
                    val user = currentUser
                    if (user == null) {
                        LiveSportsScreen(
                            uiState = uiState,
                            viewModel = viewModel,
                            exoPlayer = viewModel.playerController.player,
                            currentUser = null,
                            favoritesState = FirestoreUiState.Success(emptyList()),
                            watchlistActionError = null,
                            onAuthSuccess = {},
                            onToggleFavorite = {},
                            onUpdateFavoriteNote = { _, _ -> },
                            onRemoveFavorite = {},
                            onClearWatchlistError = {},
                            onCategorySynced = {},
                        )
                    } else {
                        // Gate Firestore ViewModel & snapshot listeners strictly behind authenticated UID
                        key(user.uid) {
                            val watchlistViewModel: WatchlistViewModel = viewModel(
                                key = user.uid,
                                factory = viewModelFactory {
                                    initializer {
                                        val app = checkNotNull(this[APPLICATION_KEY]) {
                                            "APPLICATION_KEY missing from CreationExtras"
                                        }
                                        val dbId = app.getString(R.string.firestore_database_id)
                                        val db = FirebaseFirestore.getInstance(dbId)
                                        WatchlistViewModel(
                                            repository = FirestoreWatchlistRepository(db),
                                            currentUserId = user.uid,
                                        )
                                    }
                                },
                            )
                            val favoritesState by watchlistViewModel.favoritesState.collectAsStateWithLifecycle()
                            val actionError by watchlistViewModel.actionError.collectAsStateWithLifecycle()

                            LaunchedEffect(user.uid) {
                                watchlistViewModel.syncProfileOnSignIn(
                                    displayName = user.displayName ?: user.email ?: getString(R.string.signed_in_fan),
                                    photoUrl = user.photoUrl?.toString(),
                                )
                            }

                            LiveSportsScreen(
                                uiState = uiState,
                                viewModel = viewModel,
                                exoPlayer = viewModel.playerController.player,
                                currentUser = user,
                                favoritesState = favoritesState,
                                watchlistActionError = actionError,
                                onAuthSuccess = {},
                                onToggleFavorite = watchlistViewModel::toggleFavorite,
                                onUpdateFavoriteNote = watchlistViewModel::updateNote,
                                onRemoveFavorite = watchlistViewModel::removeFavorite,
                                onClearWatchlistError = watchlistViewModel::clearActionError,
                                onCategorySynced = watchlistViewModel::syncPreferredCategory,
                            )
                        }
                    }

                    AppLaunchLoadingOverlay(
                        visible = showLaunchOverlay,
                        isDataLoading = uiState.isLoading,
                        onLoadingFinished = { showLaunchOverlay = false },
                    )
                }
            }
        }
    }
}
