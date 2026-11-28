package com.ateef.omnibot

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import com.ateef.omnibot.model.BotStateRepository
import com.ateef.omnibot.model.BotUiState
import com.ateef.omnibot.model.StrategyType
import com.ateef.omnibot.service.BotAccessibilityService
import com.ateef.omnibot.service.BotForegroundService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class PermissionChecklistState(
    val overlayGranted: Boolean = false,
    val accessibilityEnabled: Boolean = false,
    val notificationGranted: Boolean = true,
) {
    val readyForCapture: Boolean
        get() = overlayGranted && accessibilityEnabled
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    val botState: StateFlow<BotUiState> = BotStateRepository.state

    private val _permissions = MutableStateFlow(PermissionChecklistState())
    val permissions: StateFlow<PermissionChecklistState> = _permissions.asStateFlow()

    init {
        BotStateRepository.syncFromPrefs(application)
        refreshPermissions()
    }

    fun refreshPermissions() {
        val context = getApplication<Application>()
        val overlayOk = Settings.canDrawOverlays(context)
        val accessibilityOk = BotAccessibilityService.isServiceEnabled(context)
        val notifOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        _permissions.update {
            PermissionChecklistState(
                overlayGranted = overlayOk,
                accessibilityEnabled = accessibilityOk,
                notificationGranted = notifOk,
            )
        }
    }

    fun selectStrategy(strategy: StrategyType) {
        val context = getApplication<Application>()
        BotStateRepository.setStrategy(context, strategy)
        if (BotStateRepository.state.value.isServiceRunning) {
            val updateIntent = Intent(context, BotForegroundService::class.java).apply {
                action = BotForegroundService.ACTION_UPDATE_STRATEGY
                putExtra(BotForegroundService.EXTRA_STRATEGY_ID, strategy.id)
            }
            context.startService(updateIntent)
        }
    }

    fun adjustMsPerPixel(delta: Float) {
        BotStateRepository.adjustMsPerPixel(getApplication(), delta)
    }

    fun startForegroundBotService(context: Context, resultCode: Int, resultData: Intent) {
        val strategy = botState.value.selectedStrategy
        val serviceIntent = Intent(context, BotForegroundService::class.java).apply {
            action = BotForegroundService.ACTION_START
            putExtra(BotForegroundService.EXTRA_RESULT_CODE, resultCode)
            putExtra(BotForegroundService.EXTRA_RESULT_DATA, resultData)
            putExtra(BotForegroundService.EXTRA_STRATEGY_ID, strategy.id)
        }
        ContextCompat.startForegroundService(context, serviceIntent)
    }

    fun stopForegroundBotService(context: Context) {
        val stopIntent = Intent(context, BotForegroundService::class.java).apply {
            action = BotForegroundService.ACTION_STOP
        }
        context.startService(stopIntent)
    }
}
