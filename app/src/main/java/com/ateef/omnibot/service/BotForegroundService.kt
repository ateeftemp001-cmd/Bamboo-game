package com.ateef.omnibot.service

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.IntentCompat
import com.ateef.omnibot.MainActivity
import com.ateef.omnibot.R
import com.ateef.omnibot.capture.ScreenCaptureManager
import com.ateef.omnibot.model.BotPrefs
import com.ateef.omnibot.model.BotStateRepository
import com.ateef.omnibot.model.StrategyType
import com.ateef.omnibot.strategy.GameStrategy
import com.ateef.omnibot.strategy.StickBridgeStrategy
import com.ateef.omnibot.strategy.UniversalColorTriggerStrategy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class BotForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var botLoopJob: Job? = null
    private var uiSyncJob: Job? = null

    private lateinit var windowManager: WindowManager
    private lateinit var captureManager: ScreenCaptureManager

    private var debugOverlayView: DebugOverlayView? = null
    private var isDebugOverlayAttached = false

    private var floatingHud: FloatingControlHud? = null
    private var isHudAttached = false

    private val stickBridgeStrategy = StickBridgeStrategy()
    private val universalColorStrategy = UniversalColorTriggerStrategy()

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        captureManager = ScreenCaptureManager(this)
        BotStateRepository.syncFromPrefs(this)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // CRITICAL ANDROID 14+ RULE:
        // Call ServiceCompat.startForeground with FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        // BEFORE obtaining MediaProjection via getMediaProjection().
        val notification = buildNotification()
        ServiceCompat.startForeground(
            this,
            NOTIF_ID,
            notification,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            } else {
                0
            },
        )

        when (intent?.action) {
            ACTION_STOP -> {
                stopBotAndSelf()
                return START_NOT_STICKY
            }

            ACTION_UPDATE_STRATEGY -> {
                val strategyId = intent.getStringExtra(EXTRA_STRATEGY_ID)
                BotStateRepository.setStrategy(this, StrategyType.fromId(strategyId))
                return START_NOT_STICKY
            }

            ACTION_START, null -> {
                val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                    ?: Activity.RESULT_CANCELED
                val resultData = intent?.let {
                    IntentCompat.getParcelableExtra(it, EXTRA_RESULT_DATA, Intent::class.java)
                }

                if (resultCode != Activity.RESULT_OK || resultData == null) {
                    BotStateRepository.updateStatus("Screen capture token missing or denied")
                    stopBotAndSelf()
                    return START_NOT_STICKY
                }

                val strategyId = intent.getStringExtra(EXTRA_STRATEGY_ID)
                if (strategyId != null) {
                    BotStateRepository.setStrategy(this, StrategyType.fromId(strategyId))
                }

                val projectionManager =
                    getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                val projection = try {
                    projectionManager.getMediaProjection(resultCode, resultData)
                } catch (_: Exception) {
                    null
                }

                if (projection == null) {
                    BotStateRepository.updateStatus("Failed to obtain MediaProjection")
                    stopBotAndSelf()
                    return START_NOT_STICKY
                }

                captureManager.start(projection) {
                    // System or user revoked projection from status bar
                    stopBotAndSelf()
                }

                attachOverlaysIfPermitted()
                BotStateRepository.setServiceRunning(
                    running = true,
                    width = captureManager.screenWidth,
                    height = captureManager.screenHeight,
                )
                BotStateRepository.setPlaying(false)

                startUiSyncObserver()
                startBotLoop()
            }
        }

        return START_NOT_STICKY
    }

    private fun attachOverlaysIfPermitted() {
        if (!Settings.canDrawOverlays(this)) {
            BotStateRepository.updateStatus("Overlay permission missing")
            return
        }

        removeOverlaysSafely()

        val debugParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        val debugView = DebugOverlayView(this)
        debugOverlayView = debugView
        try {
            windowManager.addView(debugView, debugParams)
            isDebugOverlayAttached = true
        } catch (_: Exception) {
            isDebugOverlayAttached = false
        }

        val hudParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 24
            y = 140
        }

        val hud = FloatingControlHud(
            context = this,
            layoutParams = hudParams,
            windowManager = windowManager,
            onTogglePlayPause = {
                val nextPlaying = !BotStateRepository.state.value.isBotPlaying
                if (nextPlaying && !BotAccessibilityService.isServiceEnabled(this)) {
                    BotStateRepository.updateStatus("Enable Accessibility Service first!")
                    BotStateRepository.setPlaying(false)
                } else {
                    BotStateRepository.setPlaying(nextPlaying)
                }
            },
            onAdjustMsPerPixel = { delta ->
                BotStateRepository.adjustMsPerPixel(this, delta)
            },
            onStopService = {
                stopBotAndSelf()
            },
        )
        floatingHud = hud
        try {
            windowManager.addView(hud.rootView, hudParams)
            isHudAttached = true
        } catch (_: Exception) {
            isHudAttached = false
        }
    }

    private fun startUiSyncObserver() {
        uiSyncJob?.cancel()
        uiSyncJob = serviceScope.launch(Dispatchers.Main.immediate) {
            BotStateRepository.state.collectLatest { state ->
                floatingHud?.render(state)
                debugOverlayView?.updateTelemetry(
                    turnStats = state.turnStats,
                    screenWidth = captureManager.screenWidth,
                    screenHeight = captureManager.screenHeight,
                    scanLineRatio = state.scanLineYRatio,
                )
            }
        }
    }

    private fun startBotLoop() {
        botLoopJob?.cancel()
        botLoopJob = serviceScope.launch {
            while (isActive) {
                val currentState = BotStateRepository.state.value
                if (!currentState.isBotPlaying) {
                    delay(150L)
                    continue
                }

                if (BotAccessibilityService.instance == null) {
                    BotStateRepository.setPlaying(false)
                    BotStateRepository.updateStatus("Accessibility disconnected — paused")
                    delay(300L)
                    continue
                }

                val bitmap = captureManager.captureLatestBitmap()
                if (bitmap == null) {
                    delay(60L)
                    continue
                }

                try {
                    val strategy: GameStrategy = when (currentState.selectedStrategy) {
                        StrategyType.STICK_BRIDGE -> stickBridgeStrategy
                        StrategyType.UNIVERSAL_COLOR_TRIGGER -> universalColorStrategy
                    }

                    val stats = strategy.executeTurn(
                        bitmap = bitmap,
                        screenW = captureManager.screenWidth,
                        screenH = captureManager.screenHeight,
                        msPerPx = BotPrefs.getMsPerPixel(this@BotForegroundService),
                    )

                    if (stats.holdMs <= 0L) {
                        delay(180L)
                    }
                } catch (_: Exception) {
                    delay(200L)
                } finally {
                    if (!bitmap.isRecycled) {
                        bitmap.recycle()
                    }
                }
            }
        }
    }

    private fun removeOverlaysSafely() {
        if (isHudAttached) {
            floatingHud?.rootView?.let { view ->
                try {
                    windowManager.removeViewImmediate(view)
                } catch (_: Exception) {
                }
            }
        }
        isHudAttached = false
        floatingHud = null

        if (isDebugOverlayAttached) {
            debugOverlayView?.let { view ->
                try {
                    windowManager.removeViewImmediate(view)
                } catch (_: Exception) {
                }
            }
        }
        isDebugOverlayAttached = false
        debugOverlayView = null
    }

    private fun stopBotAndSelf() {
        botLoopJob?.cancel()
        uiSyncJob?.cancel()
        removeOverlaysSafely()
        captureManager.release()
        BotStateRepository.setServiceRunning(false)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        botLoopJob?.cancel()
        uiSyncJob?.cancel()
        removeOverlaysSafely()
        captureManager.release()
        BotStateRepository.setServiceRunning(false)
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.notification_channel_desc)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingLaunch = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val stopIntent = Intent(this, BotForegroundService::class.java).apply {
            action = ACTION_STOP
        }
        val pendingStop = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(getString(R.string.notification_text))
            .setContentIntent(pendingLaunch)
            .setOngoing(true)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", pendingStop)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "omnibot_capture_channel"
        private const val NOTIF_ID = 1042

        const val ACTION_START = "com.ateef.omnibot.action.START"
        const val ACTION_STOP = "com.ateef.omnibot.action.STOP"
        const val ACTION_UPDATE_STRATEGY = "com.ateef.omnibot.action.UPDATE_STRATEGY"

        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"
        const val EXTRA_STRATEGY_ID = "extra_strategy_id"
    }
}
