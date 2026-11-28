package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.SportsViewModel
import com.example.ui.screens.LiveSportsScreen
import com.example.ui.theme.SltvbdTheme

class MainActivity : ComponentActivity() {

    private val viewModel: SportsViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val lifecycleOwner = LocalLifecycleOwner.current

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
                LiveSportsScreen(
                    uiState = uiState,
                    viewModel = viewModel,
                    exoPlayer = viewModel.playerController.player,
                )
            }
        }
    }
}
