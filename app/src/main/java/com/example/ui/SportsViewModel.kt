package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.PreferencesRepository
import com.example.data.model.AppLinksInfo
import com.example.data.model.MatchCategory
import com.example.data.model.MatchStatus
import com.example.data.model.SportsMatch
import com.example.data.model.StreamServer
import com.example.data.model.VideoQualityOption
import com.example.data.repository.SportsRepository
import com.example.player.ExoPlayerController
import com.example.player.PlayerPlaybackState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SportsUiState(
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val isOffline: Boolean = false,
    val matches: List<SportsMatch> = emptyList(),
    val filteredMatches: List<SportsMatch> = emptyList(),
    val selectedCategory: MatchCategory = MatchCategory.ALL,
    val searchQuery: String = "",
    val isSearchVisible: Boolean = false,
    val selectedMatch: SportsMatch? = null,
    val servers: List<StreamServer> = emptyList(),
    val activeServer: StreamServer? = null,
    val isLoadingStreams: Boolean = false,
    val liveCount: Int = 0,
    val nowMs: Long = System.currentTimeMillis(),
    val isDarkTheme: Boolean = true,
    val appLinks: AppLinksInfo? = null,
    val isFullscreen: Boolean = false,
    val isAspectZoom: Boolean = false,
    val showQualityDialog: Boolean = false,
    val showLinksSheet: Boolean = false,
    val playerPlaybackState: PlayerPlaybackState = PlayerPlaybackState(),
)

class SportsViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = PreferencesRepository(application)
    private val repository = SportsRepository(prefs)
    val playerController = ExoPlayerController(application)

    private val _isLoading = MutableStateFlow(true)
    private val _isRefreshing = MutableStateFlow(false)
    private val _isOffline = MutableStateFlow(false)
    private val _matches = MutableStateFlow<List<SportsMatch>>(emptyList())
    private val _selectedCategory = MutableStateFlow(MatchCategory.ALL)
    private val _searchQuery = MutableStateFlow("")
    private val _isSearchVisible = MutableStateFlow(false)
    private val _selectedMatch = MutableStateFlow<SportsMatch?>(null)
    private val _servers = MutableStateFlow<List<StreamServer>>(emptyList())
    private val _activeServer = MutableStateFlow<StreamServer?>(null)
    private val _isLoadingStreams = MutableStateFlow(false)
    private val _nowMs = MutableStateFlow(System.currentTimeMillis())
    private val _appLinks = MutableStateFlow<AppLinksInfo?>(null)
    private val _isFullscreen = MutableStateFlow(false)
    private val _isAspectZoom = MutableStateFlow(false)
    private val _showQualityDialog = MutableStateFlow(false)
    private val _showLinksSheet = MutableStateFlow(false)

    private var autoOpenedFirstLive = false
    private var directLinkIndex = 0
    private var hasCompletedFirstAttempt = false

    companion object {
        val DIRECT_LINKS = listOf(
            "https://asiafilm.org/4/3f7147763e5456c4d3cb02e6252c46c2",
            "https://auctionr.org/4/c29ce89e6e80738a145fc0d35a44b33b",
            "https://auctionr.org/4/937da38eb98f62482e6c2db1be43457c",
        )
    }

    @Suppress("UNCHECKED_CAST")
    val uiState: StateFlow<SportsUiState> = combine(
        _isLoading,
        _isRefreshing,
        _isOffline,
        _matches,
        _selectedCategory,
        _searchQuery,
        _isSearchVisible,
        _selectedMatch,
        _servers,
        _activeServer,
        _isLoadingStreams,
        _nowMs,
        prefs.isDarkTheme,
        _appLinks,
        _isFullscreen,
        _isAspectZoom,
        _showQualityDialog,
        _showLinksSheet,
        playerController.playbackState,
    ) { values ->
        val isLoading = values[0] as Boolean
        val isRefreshing = values[1] as Boolean
        val isOffline = values[2] as Boolean
        val matches = values[3] as List<SportsMatch>
        val category = values[4] as MatchCategory
        val query = values[5] as String
        val searchVisible = values[6] as Boolean
        val selectedMatch = values[7] as SportsMatch?
        val servers = values[8] as List<StreamServer>
        val activeServer = values[9] as StreamServer?
        val isLoadingStreams = values[10] as Boolean
        val nowMs = values[11] as Long
        val isDarkTheme = values[12] as Boolean
        val appLinks = values[13] as AppLinksInfo?
        val isFullscreen = values[14] as Boolean
        val isAspectZoom = values[15] as Boolean
        val showQualityDialog = values[16] as Boolean
        val showLinksSheet = values[17] as Boolean
        val playbackState = values[18] as PlayerPlaybackState

        val sorted = repository.sortMatches(matches, nowMs)
        val liveCount = sorted.count { it.computeStatus(nowMs) == MatchStatus.LIVE }
        val q = query.trim().lowercase()
        val filtered = sorted.filter { match ->
            val catOk = when (category) {
                MatchCategory.ALL -> true
                MatchCategory.LIVE -> match.computeStatus(nowMs) == MatchStatus.LIVE
                MatchCategory.FOOTBALL -> match.category.equals("football", ignoreCase = true)
                MatchCategory.CRICKET -> match.category.contains("cricket", ignoreCase = true)
            }
            val queryOk = q.isEmpty() ||
                match.title.lowercase().contains(q) ||
                match.league.lowercase().contains(q) ||
                match.team1Name.lowercase().contains(q) ||
                match.team2Name.lowercase().contains(q)
            catOk && queryOk
        }

        SportsUiState(
            isLoading = isLoading,
            isRefreshing = isRefreshing,
            isOffline = isOffline,
            matches = sorted,
            filteredMatches = filtered,
            selectedCategory = category,
            searchQuery = query,
            isSearchVisible = searchVisible,
            selectedMatch = selectedMatch,
            servers = servers,
            activeServer = activeServer,
            isLoadingStreams = isLoadingStreams,
            liveCount = liveCount,
            nowMs = nowMs,
            isDarkTheme = isDarkTheme,
            appLinks = appLinks,
            isFullscreen = isFullscreen,
            isAspectZoom = isAspectZoom,
            showQualityDialog = showQualityDialog,
            showLinksSheet = showLinksSheet,
            playerPlaybackState = playbackState,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SportsUiState(),
    )

    init {
        startCountdownTicker()
        loadInitialData()
    }

    private fun startCountdownTicker() {
        viewModelScope.launch {
            while (true) {
                delay(1_000L)
                _nowMs.value = System.currentTimeMillis()
            }
        }
    }

    private fun loadInitialData() {
        viewModelScope.launch {
            _isLoading.value = true
            val result = repository.fetchMatches()
            _matches.value = result.matches
            _isOffline.value = result.isFromCache && result.matches.isNotEmpty()
            _isLoading.value = false

            if (!autoOpenedFirstLive && result.matches.isNotEmpty()) {
                autoOpenedFirstLive = true
                val now = System.currentTimeMillis()
                val firstLive = result.matches.firstOrNull {
                    it.computeStatus(now) == MatchStatus.LIVE && it.hasAnyPossibleStream
                }
                if (firstLive != null) {
                    selectMatch(firstLive)
                }
            }
        }

        viewModelScope.launch {
            _appLinks.value = repository.fetchAppLinks()
        }
    }

    fun refreshMatches() {
        viewModelScope.launch {
            _isRefreshing.value = true
            val result = repository.fetchMatches()
            _matches.value = result.matches
            _isOffline.value = result.isFromCache
            _isRefreshing.value = false
        }
    }

    fun selectCategory(category: MatchCategory) {
        _selectedCategory.value = category
    }

    fun toggleSearchVisibility() {
        val next = !_isSearchVisible.value
        _isSearchVisible.value = next
        if (!next) _searchQuery.value = ""
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun toggleTheme() {
        viewModelScope.launch {
            val current = uiState.value.isDarkTheme
            prefs.setDarkTheme(!current)
        }
    }

    fun onMatchClicked(match: SportsMatch): String? {
        val status = match.computeStatus(_nowMs.value)
        if (status == MatchStatus.LIVE || status == MatchStatus.UPCOMING) {
            if (!hasCompletedFirstAttempt) {
                hasCompletedFirstAttempt = true
                val directUrl = DIRECT_LINKS[directLinkIndex]
                directLinkIndex = (directLinkIndex + 1) % DIRECT_LINKS.size
                return directUrl
            }
            hasCompletedFirstAttempt = false
        }
        selectMatch(match)
        return null
    }

    fun selectMatch(match: SportsMatch) {
        _selectedMatch.value = match
        _servers.value = emptyList()
        _activeServer.value = null
        playerController.stopAndClear()

        val status = match.computeStatus(_nowMs.value)
        if (status == MatchStatus.ENDED) {
            _isLoadingStreams.value = false
            return
        }

        viewModelScope.launch {
            _isLoadingStreams.value = true
            val fetchedStreams = repository.fetchStreamsForMatch(match)
            // Ensure user hasn't switched matches while loading
            if (_selectedMatch.value?.airtableId == match.airtableId &&
                _selectedMatch.value?.id == match.id
            ) {
                _servers.value = fetchedStreams
                _isLoadingStreams.value = false
                fetchedStreams.firstOrNull()?.let { firstServer ->
                    selectServer(firstServer)
                }
            }
        }
    }

    fun selectServer(server: StreamServer) {
        _activeServer.value = server
        playerController.playServer(server)
    }

    fun tryNextServer() {
        val list = _servers.value
        if (list.isEmpty()) return
        val currentIdx = list.indexOfFirst { it.id == _activeServer.value?.id }
        val nextIdx = if (currentIdx < 0 || currentIdx + 1 >= list.size) 0 else currentIdx + 1
        selectServer(list[nextIdx])
    }

    fun closePlayer() {
        _isFullscreen.value = false
        _selectedMatch.value = null
        _servers.value = emptyList()
        _activeServer.value = null
        playerController.stopAndClear()
    }

    fun setFullscreen(fullscreen: Boolean) {
        _isFullscreen.value = fullscreen
    }

    fun toggleAspectZoom() {
        _isAspectZoom.value = !_isAspectZoom.value
    }

    fun setShowQualityDialog(show: Boolean) {
        _showQualityDialog.value = show
    }

    fun selectQuality(option: VideoQualityOption) {
        playerController.selectQuality(option)
        _showQualityDialog.value = false
    }

    fun setShowLinksSheet(show: Boolean) {
        _showLinksSheet.value = show
    }

    override fun onCleared() {
        super.onCleared()
        playerController.release()
    }
}
