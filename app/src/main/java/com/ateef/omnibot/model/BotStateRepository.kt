package com.ateef.omnibot.model

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.roundToInt

data class BotUiState(
    val isServiceRunning: Boolean = false,
    val isBotPlaying: Boolean = false,
    val selectedStrategy: StrategyType = StrategyType.STICK_BRIDGE,
    val msPerPixel: Float = BotPrefs.DEFAULT_MS_PER_PIXEL,
    val turnStats: TurnStats = TurnStats(),
    val statusMessage: String = "Idle — awaiting launch",
    val screenWidth: Int = 0,
    val screenHeight: Int = 0,
    val scanLineYRatio: Float = 0.62f,
)

object BotStateRepository {
    private val _state = MutableStateFlow(BotUiState())
    val state: StateFlow<BotUiState> = _state.asStateFlow()

    fun syncFromPrefs(context: Context) {
        val msPerPx = BotPrefs.getMsPerPixel(context)
        val strategy = BotPrefs.getStrategy(context)
        _state.update {
            it.copy(
                msPerPixel = msPerPx,
                selectedStrategy = strategy,
            )
        }
    }

    fun setServiceRunning(running: Boolean, width: Int = 0, height: Int = 0) {
        _state.update {
            it.copy(
                isServiceRunning = running,
                isBotPlaying = if (running) it.isBotPlaying else false,
                screenWidth = if (width > 0) width else it.screenWidth,
                screenHeight = if (height > 0) height else it.screenHeight,
                turnStats = if (running) it.turnStats else TurnStats(),
                statusMessage = if (running) "Overlay active (Paused)" else "Idle — awaiting launch",
            )
        }
    }

    fun setPlaying(playing: Boolean) {
        _state.update {
            it.copy(
                isBotPlaying = playing,
                statusMessage = if (playing) "Scanning live frames..." else "Paused",
            )
        }
    }

    fun setStrategy(context: Context, strategy: StrategyType) {
        BotPrefs.setStrategy(context, strategy)
        _state.update {
            it.copy(
                selectedStrategy = strategy,
                turnStats = TurnStats(),
            )
        }
    }

    fun adjustMsPerPixel(context: Context, delta: Float): Float {
        val current = _state.value.msPerPixel
        val rounded = (((current + delta) * 100f).roundToInt() / 100f)
            .coerceIn(BotPrefs.MIN_MS_PER_PIXEL, BotPrefs.MAX_MS_PER_PIXEL)
        BotPrefs.setMsPerPixel(context, rounded)
        _state.update { it.copy(msPerPixel = rounded) }
        return rounded
    }

    fun updateTurnStats(stats: TurnStats, message: String? = null) {
        _state.update {
            it.copy(
                turnStats = stats,
                statusMessage = message ?: it.statusMessage,
            )
        }
    }

    fun updateStatus(message: String) {
        _state.update { it.copy(statusMessage = message) }
    }
}
