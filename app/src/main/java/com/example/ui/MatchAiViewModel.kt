package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.MatchStatus
import com.example.data.model.SportsMatch
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

sealed interface MatchAiUiState {
    data object Idle : MatchAiUiState
    data object Loading : MatchAiUiState
    data class Streaming(val text: String, val promptLabel: String) : MatchAiUiState
    data class Success(val text: String, val promptLabel: String) : MatchAiUiState
    data class Error(val message: String, val promptLabel: String) : MatchAiUiState
}

class MatchAiViewModel : ViewModel() {

    private val model by lazy {
        Firebase.ai.generativeModel("gemini-3.8-flash")
    }

    private val _uiState = MutableStateFlow<MatchAiUiState>(MatchAiUiState.Idle)
    val uiState: StateFlow<MatchAiUiState> = _uiState.asStateFlow()

    private var activeJob: Job? = null

    fun analyzeMatch(
        match: SportsMatch?,
        presetPrompt: String,
        promptLabel: String,
    ) {
        val contextSection = if (match != null) {
            val status = match.computeStatus()
            val statusLabel = when (status) {
                MatchStatus.LIVE -> "Currently LIVE"
                MatchStatus.UPCOMING -> "Upcoming fixture (${match.kickoffTimeRaw})"
                MatchStatus.ENDED -> "Completed / Ended"
            }
            """
            Match context:
            - Title: ${match.title}
            - Sport: ${match.category.ifBlank { "Sports" }}
            - League / Tournament: ${match.league.ifBlank { "International" }}
            - Teams: ${match.team1Name} vs ${match.team2Name}
            - Status: $statusLabel
            """.trimIndent()
        } else {
            "SportS ON general sports companion mode."
        }

        val fullPrompt = """
            You are SportS ON's concise live sports analyst. Keep answers sharp, well-structured with short bullet points, accurate about general team/sport context, and avoid inventing live scores you cannot verify.
            
            $contextSection
            
            Request: $presetPrompt
        """.trimIndent()

        runStreamingInference(fullPrompt = fullPrompt, promptLabel = promptLabel)
    }

    fun askCustomQuestion(match: SportsMatch?, question: String) {
        val trimmed = question.trim()
        if (trimmed.isEmpty()) return
        analyzeMatch(
            match = match,
            presetPrompt = trimmed,
            promptLabel = trimmed,
        )
    }

    fun reset() {
        activeJob?.cancel()
        _uiState.value = MatchAiUiState.Idle
    }

    private fun runStreamingInference(fullPrompt: String, promptLabel: String) {
        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            _uiState.value = MatchAiUiState.Loading
            val accumulated = StringBuilder()
            try {
                withTimeout(TIMEOUT_MS) {
                    model.generateContentStream(fullPrompt).collect { chunk ->
                        val chunkText = chunk.text.orEmpty()
                        if (chunkText.isNotEmpty()) {
                            accumulated.append(chunkText)
                            _uiState.value = MatchAiUiState.Streaming(
                                text = accumulated.toString(),
                                promptLabel = promptLabel,
                            )
                        }
                    }
                }
                val finalText = accumulated.toString().trim()
                if (finalText.isNotEmpty()) {
                    _uiState.value = MatchAiUiState.Success(
                        text = finalText,
                        promptLabel = promptLabel,
                    )
                } else {
                    _uiState.value = MatchAiUiState.Error(
                        message = "Gemini returned an empty response. Please try again.",
                        promptLabel = promptLabel,
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Gemini streaming timed out", e)
                _uiState.value = MatchAiUiState.Error(
                    message = "Request timed out after 60 seconds. Please check your connection and retry.",
                    promptLabel = promptLabel,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Firebase AI generation failed", e)
                _uiState.value = MatchAiUiState.Error(
                    message = e.localizedMessage ?: "AI analysis failed. Please try again.",
                    promptLabel = promptLabel,
                )
            }
        }
    }

    private companion object {
        const val TAG = "MatchAiVM"
        const val TIMEOUT_MS = 60_000L
    }
}
