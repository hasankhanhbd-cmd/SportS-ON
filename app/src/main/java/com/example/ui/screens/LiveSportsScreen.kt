package com.example.ui.screens

import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.exoplayer.ExoPlayer
import com.example.R
import com.example.data.model.FavoriteMatch
import com.example.data.model.FirestoreUiState
import com.example.data.model.SportsMatch
import com.example.data.model.toFavoriteMatchKey
import com.example.ui.MatchAiViewModel
import com.example.ui.SportsUiState
import com.example.ui.SportsViewModel
import com.example.ui.components.AboutAppDialog
import com.example.ui.components.AccountSyncBottomSheet
import com.example.ui.components.AppLinksBottomSheet
import com.example.ui.components.FilterChipsRow
import com.example.ui.components.MatchAiBottomSheet
import com.example.ui.components.MatchListCard
import com.example.ui.components.NoticeTickerBar
import com.example.ui.components.QualitySelectionDialog
import com.example.ui.components.ServerSelectorSection
import com.example.ui.components.TopBroadcastBar
import com.example.ui.components.VideoPlayerSurface
import com.example.ui.theme.LiveCrimson
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.launch

@Composable
fun LiveSportsScreen(
    uiState: SportsUiState,
    viewModel: SportsViewModel,
    exoPlayer: ExoPlayer,
    currentUser: FirebaseUser?,
    favoritesState: FirestoreUiState<List<FavoriteMatch>>,
    watchlistActionError: String?,
    onAuthSuccess: () -> Unit,
    onToggleFavorite: (SportsMatch) -> Unit,
    onUpdateFavoriteNote: (matchKey: String, note: String) -> Unit,
    onRemoveFavorite: (matchKey: String) -> Unit,
    onClearWatchlistError: () -> Unit,
    onCategorySynced: (String) -> Unit,
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val matchAiViewModel: MatchAiViewModel = viewModel()
    val aiUiState by matchAiViewModel.uiState.collectAsStateWithLifecycle()

    var showAboutDialog by rememberSaveable { mutableStateOf(false) }
    var showAiSheet by rememberSaveable { mutableStateOf(false) }
    var showAccountSheet by rememberSaveable { mutableStateOf(false) }
    var aiTargetMatch by remember { mutableStateOf<SportsMatch?>(null) }

    val favoriteKeys = remember(favoritesState) {
        when (favoritesState) {
            is FirestoreUiState.Success -> favoritesState.data.mapTo(HashSet()) { it.matchKey }
            else -> emptySet()
        }
    }

    // Fullscreen orientation & immersive system bars management
    LaunchedEffect(uiState.isFullscreen) {
        val window = activity?.window ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (uiState.isFullscreen) {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    LaunchedEffect(uiState.selectedMatch == null) {
        if (uiState.selectedMatch == null) {
            val window = activity?.window ?: return@LaunchedEffect
            val lp = window.attributes
            if (lp.screenBrightness != WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE) {
                lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                window.attributes = lp
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            val window = activity?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, window.decorView)
                    .show(WindowInsetsCompat.Type.systemBars())
                val lp = window.attributes
                lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                window.attributes = lp
            }
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    // Handle Android Back button gracefully: exit fullscreen first, then close player
    BackHandler(enabled = uiState.isFullscreen || uiState.selectedMatch != null) {
        if (uiState.isFullscreen) {
            viewModel.setFullscreen(false)
        } else if (uiState.selectedMatch != null) {
            viewModel.closePlayer()
        }
    }

    val handleMatchTap: (SportsMatch, Boolean) -> Unit = { match, scrollToTop ->
        val directUrl = viewModel.onMatchClicked(match)
        if (scrollToTop) {
            coroutineScope.launch { listState.animateScrollToItem(0) }
        }
        if (directUrl != null) {
            runCatching {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(directUrl)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            }
        }
    }

    val handleAskAiForMatch: (SportsMatch?) -> Unit = { target ->
        aiTargetMatch = target
        matchAiViewModel.reset()
        showAiSheet = true
    }

    val handleToggleFavoriteCard: (SportsMatch) -> Unit = { match ->
        if (currentUser == null) {
            showAccountSheet = true
        } else {
            onToggleFavorite(match)
        }
    }

    if (uiState.isFullscreen && uiState.selectedMatch != null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
            VideoPlayerSurface(
                match = uiState.selectedMatch,
                nowMs = uiState.nowMs,
                exoPlayer = exoPlayer,
                playbackState = uiState.playerPlaybackState,
                activeServer = uiState.activeServer,
                servers = uiState.servers,
                isLoadingStreams = uiState.isLoadingStreams,
                isFullscreen = true,
                isAspectZoom = uiState.isAspectZoom,
                onTogglePlayPause = viewModel.playerController::togglePlayPause,
                onToggleMute = viewModel.playerController::toggleMute,
                onSetMuted = viewModel.playerController::setMuted,
                onToggleAspectZoom = viewModel::toggleAspectZoom,
                onToggleFullscreen = { viewModel.setFullscreen(false) },
                onOpenQualityDialog = { viewModel.setShowQualityDialog(true) },
                onRetry = viewModel.playerController::retryCurrentServer,
                onNextServer = viewModel::tryNextServer,
                onClosePlayer = { viewModel.setFullscreen(false) },
            )
        }
    } else {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                TopBroadcastBar(
                    isDarkTheme = uiState.isDarkTheme,
                    isSearchVisible = uiState.isSearchVisible,
                    searchQuery = uiState.searchQuery,
                    isRefreshing = uiState.isRefreshing,
                    hasAppLinks = uiState.appLinks?.hasAnyLink == true,
                    isSignedIn = currentUser != null,
                    onToggleSearch = viewModel::toggleSearchVisibility,
                    onSearchQueryChange = viewModel::updateSearchQuery,
                    onRefresh = viewModel::refreshMatches,
                    onToggleTheme = viewModel::toggleTheme,
                    onOpenAiAnalyst = { handleAskAiForMatch(uiState.selectedMatch) },
                    onOpenAccountSync = { showAccountSheet = true },
                    onOpenLinks = { viewModel.setShowLinksSheet(true) },
                    onOpenAbout = { showAboutDialog = true },
                )
            },
        ) { innerPadding ->
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                val isWideScreen = maxWidth >= 840.dp

                if (isWideScreen && uiState.selectedMatch != null) {
                    // Expanded Tablet / Foldable 2-Pane Broadcast Layout
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .windowInsetsPadding(WindowInsets.navigationBars),
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(0.54f)
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState()),
                        ) {
                            NoticeTickerBar()
                            VideoPlayerSurface(
                                match = uiState.selectedMatch,
                                nowMs = uiState.nowMs,
                                exoPlayer = exoPlayer,
                                playbackState = uiState.playerPlaybackState,
                                activeServer = uiState.activeServer,
                                servers = uiState.servers,
                                isLoadingStreams = uiState.isLoadingStreams,
                                isFullscreen = false,
                                isAspectZoom = uiState.isAspectZoom,
                                onTogglePlayPause = viewModel.playerController::togglePlayPause,
                                onToggleMute = viewModel.playerController::toggleMute,
                                onSetMuted = viewModel.playerController::setMuted,
                                onToggleAspectZoom = viewModel::toggleAspectZoom,
                                onToggleFullscreen = { viewModel.setFullscreen(true) },
                                onOpenQualityDialog = { viewModel.setShowQualityDialog(true) },
                                onRetry = viewModel.playerController::retryCurrentServer,
                                onNextServer = viewModel::tryNextServer,
                                onClosePlayer = viewModel::closePlayer,
                            )
                            ServerSelectorSection(
                                servers = uiState.servers,
                                activeServer = uiState.activeServer,
                                isLoadingStreams = uiState.isLoadingStreams,
                                onSelectServer = viewModel::selectServer,
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                        }

                        Column(
                            modifier = Modifier
                                .weight(0.46f)
                                .fillMaxHeight(),
                        ) {
                            OfflineBanner(visible = uiState.isOffline)
                            FilterChipsRow(
                                selectedCategory = uiState.selectedCategory,
                                liveCount = uiState.liveCount,
                                onSelectCategory = { cat ->
                                    viewModel.selectCategory(cat)
                                    if (currentUser != null) onCategorySynced(cat.name)
                                },
                            )
                            MatchesListContent(
                                uiState = uiState,
                                listState = listState,
                                favoriteKeys = favoriteKeys,
                                onRefresh = viewModel::refreshMatches,
                                onSelectMatch = { match -> handleMatchTap(match, false) },
                                onToggleFavorite = handleToggleFavoriteCard,
                                onAskAi = { match -> handleAskAiForMatch(match) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                } else {
                    // Compact / Medium Phone Layout: Sticky Notice + Player above Match List
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .windowInsetsPadding(WindowInsets.navigationBars),
                    ) {
                        NoticeTickerBar()

                        AnimatedVisibility(
                            visible = uiState.selectedMatch != null,
                            enter = expandVertically(),
                            exit = shrinkVertically(),
                        ) {
                            val selected = uiState.selectedMatch
                            if (selected != null) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
                                ) {
                                    VideoPlayerSurface(
                                        match = selected,
                                        nowMs = uiState.nowMs,
                                        exoPlayer = exoPlayer,
                                        playbackState = uiState.playerPlaybackState,
                                        activeServer = uiState.activeServer,
                                        servers = uiState.servers,
                                        isLoadingStreams = uiState.isLoadingStreams,
                                        isFullscreen = false,
                                        isAspectZoom = uiState.isAspectZoom,
                                        onTogglePlayPause = viewModel.playerController::togglePlayPause,
                                        onToggleMute = viewModel.playerController::toggleMute,
                                        onSetMuted = viewModel.playerController::setMuted,
                                        onToggleAspectZoom = viewModel::toggleAspectZoom,
                                        onToggleFullscreen = { viewModel.setFullscreen(true) },
                                        onOpenQualityDialog = { viewModel.setShowQualityDialog(true) },
                                        onRetry = viewModel.playerController::retryCurrentServer,
                                        onNextServer = viewModel::tryNextServer,
                                        onClosePlayer = viewModel::closePlayer,
                                    )
                                    ServerSelectorSection(
                                        servers = uiState.servers,
                                        activeServer = uiState.activeServer,
                                        isLoadingStreams = uiState.isLoadingStreams,
                                        onSelectServer = viewModel::selectServer,
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                }
                            }
                        }

                        OfflineBanner(visible = uiState.isOffline)

                        FilterChipsRow(
                            selectedCategory = uiState.selectedCategory,
                            liveCount = uiState.liveCount,
                            onSelectCategory = { cat ->
                                viewModel.selectCategory(cat)
                                if (currentUser != null) onCategorySynced(cat.name)
                            },
                        )

                        MatchesListContent(
                            uiState = uiState,
                            listState = listState,
                            favoriteKeys = favoriteKeys,
                            onRefresh = viewModel::refreshMatches,
                            onSelectMatch = { match -> handleMatchTap(match, true) },
                            onToggleFavorite = handleToggleFavoriteCard,
                            onAskAi = { match -> handleAskAiForMatch(match) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }

    if (uiState.showQualityDialog) {
        QualitySelectionDialog(
            qualities = uiState.playerPlaybackState.availableQualities,
            selectedQualityId = uiState.playerPlaybackState.selectedQualityId,
            onSelectQuality = viewModel::selectQuality,
            onDismiss = { viewModel.setShowQualityDialog(false) },
        )
    }

    if (uiState.showLinksSheet && uiState.appLinks != null) {
        AppLinksBottomSheet(
            appLinks = uiState.appLinks,
            onDismiss = { viewModel.setShowLinksSheet(false) },
        )
    }

    if (showAboutDialog) {
        AboutAppDialog(
            onDismiss = { showAboutDialog = false },
        )
    }

    if (showAiSheet) {
        MatchAiBottomSheet(
            match = aiTargetMatch ?: uiState.selectedMatch,
            aiUiState = aiUiState,
            onRunPreset = { prompt, label ->
                matchAiViewModel.analyzeMatch(
                    match = aiTargetMatch ?: uiState.selectedMatch,
                    presetPrompt = prompt,
                    promptLabel = label,
                )
            },
            onAskQuestion = { question ->
                matchAiViewModel.askCustomQuestion(
                    match = aiTargetMatch ?: uiState.selectedMatch,
                    question = question,
                )
            },
            onReset = matchAiViewModel::reset,
            onDismiss = { showAiSheet = false },
        )
    }

    if (showAccountSheet) {
        AccountSyncBottomSheet(
            currentUser = currentUser,
            favoritesState = favoritesState,
            actionError = watchlistActionError,
            onAuthSuccess = onAuthSuccess,
            onUpdateNote = onUpdateFavoriteNote,
            onRemoveFavorite = onRemoveFavorite,
            onClearError = onClearWatchlistError,
            onDismiss = { showAccountSheet = false },
        )
    }
}

@Composable
private fun OfflineBanner(visible: Boolean) {
    AnimatedVisibility(visible = visible) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            shape = RoundedCornerShape(10.dp),
            color = LiveCrimson,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Filled.CloudOff,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.offline_banner),
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White,
                )
            }
        }
    }
}

@Composable
private fun MatchesListContent(
    uiState: SportsUiState,
    listState: androidx.compose.foundation.lazy.LazyListState,
    favoriteKeys: Set<String>,
    onRefresh: () -> Unit,
    onSelectMatch: (SportsMatch) -> Unit,
    onToggleFavorite: (SportsMatch) -> Unit,
    onAskAi: (SportsMatch) -> Unit,
    modifier: Modifier = Modifier,
) {
    when {
        uiState.isLoading && uiState.matches.isEmpty() -> {
            Box(
                modifier = modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = LiveCrimson)
            }
        }

        uiState.filteredMatches.isEmpty() -> {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Filled.SportsSoccer,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(48.dp),
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.no_matches),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(onClick = onRefresh) {
                        Text(stringResource(R.string.retry))
                    }
                }
            }
        }

        else -> {
            LazyColumn(
                state = listState,
                modifier = modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 4.dp,
                    bottom = 24.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(
                    items = uiState.filteredMatches,
                    key = { it.airtableId.ifBlank { "${it.id}_${it.title}" } },
                ) { match ->
                    val isSelected = uiState.selectedMatch != null &&
                        uiState.selectedMatch.airtableId == match.airtableId &&
                        uiState.selectedMatch.title == match.title
                    val isFavorite = favoriteKeys.contains(match.toFavoriteMatchKey())
                    MatchListCard(
                        match = match,
                        nowMs = uiState.nowMs,
                        isSelected = isSelected,
                        onClick = { onSelectMatch(match) },
                        isFavorite = isFavorite,
                        onToggleFavorite = { onToggleFavorite(match) },
                        onAskAi = { onAskAi(match) },
                    )
                }
            }
        }
    }
}
