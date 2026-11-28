package com.ateef.omnibot

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.ScreenshotMonitor
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.TrackChanges
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ateef.omnibot.model.BotPrefs
import com.ateef.omnibot.model.BotUiState
import com.ateef.omnibot.model.StrategyType
import com.ateef.omnibot.ui.theme.CoralAlert
import com.ateef.omnibot.ui.theme.CoralMuted
import com.ateef.omnibot.ui.theme.CyanMuted
import com.ateef.omnibot.ui.theme.CyanNeon
import com.ateef.omnibot.ui.theme.EmeraldActive
import com.ateef.omnibot.ui.theme.EmeraldMuted
import com.ateef.omnibot.ui.theme.GoldBeacon
import com.ateef.omnibot.ui.theme.GoldMuted
import com.ateef.omnibot.ui.theme.ObsidianBg
import com.ateef.omnibot.ui.theme.ObsidianBorder
import com.ateef.omnibot.ui.theme.ObsidianSurface
import com.ateef.omnibot.ui.theme.ObsidianSurfaceElevated
import com.ateef.omnibot.ui.theme.OmniBotTheme
import com.ateef.omnibot.ui.theme.TextMuted
import com.ateef.omnibot.ui.theme.TextPrimary
import com.ateef.omnibot.ui.theme.TextSecondary
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            OmniBotTheme {
                OmniBotDashboard()
            }
        }
    }
}

@Composable
fun OmniBotDashboard(
    viewModel: MainViewModel = viewModel(),
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val botState by viewModel.botState.collectAsStateWithLifecycle()
    val permissions by viewModel.permissions.collectAsStateWithLifecycle()

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPermissions()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {
        viewModel.refreshPermissions()
    }

    // CRITICAL ANDROID 14+ COMPLIANCE:
    // Never call getMediaProjection() inside MainActivity!
    // Pass resultCode + data Intent directly to BotForegroundService.
    val screenCaptureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            viewModel.startForegroundBotService(
                context = context,
                resultCode = result.resultCode,
                resultData = result.data!!,
            )
        } else {
            Toast.makeText(
                context,
                "Screen capture permission is required to launch OmniBot overlay.",
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    val launchScreenCaptureConsent: () -> Unit = {
        when {
            !permissions.overlayGranted -> {
                openOverlaySettings(context)
                Toast.makeText(
                    context,
                    "Please grant Overlay permission first.",
                    Toast.LENGTH_SHORT,
                ).show()
            }

            !permissions.accessibilityEnabled -> {
                openAccessibilitySettings(context)
                Toast.makeText(
                    context,
                    "Please enable OmniBot Accessibility Service first.",
                    Toast.LENGTH_SHORT,
                ).show()
            }

            else -> {
                val projectionManager =
                    context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                screenCaptureLauncher.launch(projectionManager.createScreenCaptureIntent())
            }
        }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg),
        containerColor = ObsidianBg,
        contentWindowInsets = WindowInsets.safeDrawing,
        bottomBar = {
            BottomLaunchBar(
                isServiceRunning = botState.isServiceRunning,
                readyForCapture = permissions.readyForCapture,
                onStartClick = launchScreenCaptureConsent,
                onStopClick = { viewModel.stopForegroundBotService(context) },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF0B1320),
                            ObsidianBg,
                            Color(0xFF070A10),
                        ),
                    ),
                )
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                HeroHeaderCard(botState = botState)

                SectionLabel(text = "PERMISSION CHECKLIST")

                PermissionItemCard(
                    title = "Overlay Permission",
                    subtitle = "Draws draggable floating HUD and scan-line debug markers over games.",
                    icon = Icons.Rounded.Layers,
                    isGranted = permissions.overlayGranted,
                    grantedText = "GRANTED",
                    pendingText = "REQUIRED",
                    actionLabel = if (permissions.overlayGranted) "Settings" else "Grant Overlay",
                    testTag = "btn_overlay_permission",
                    onActionClick = { openOverlaySettings(context) },
                )

                PermissionItemCard(
                    title = "Accessibility Service",
                    subtitle = "Dispatches precision hold and tap gestures via AccessibilityService.",
                    icon = Icons.Rounded.AccessibilityNew,
                    isGranted = permissions.accessibilityEnabled,
                    grantedText = "ACTIVE",
                    pendingText = "REQUIRED",
                    actionLabel = if (permissions.accessibilityEnabled) "Settings" else "Enable Service",
                    testTag = "btn_accessibility_permission",
                    onActionClick = { openAccessibilitySettings(context) },
                )

                PermissionItemCard(
                    title = "Screen Capture Permission",
                    subtitle = "Authorizes MediaProjection inside foreground service for real-time vision.",
                    icon = Icons.Rounded.ScreenshotMonitor,
                    isGranted = botState.isServiceRunning,
                    grantedText = "STREAMING",
                    pendingText = "ON LAUNCH",
                    actionLabel = if (botState.isServiceRunning) "Re-Capture" else "Authorize",
                    testTag = "btn_screen_capture_permission",
                    onActionClick = launchScreenCaptureConsent,
                )

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !permissions.notificationGranted) {
                    PermissionItemCard(
                        title = "Foreground Notification",
                        subtitle = "Displays active service controls in the Android status shade.",
                        icon = Icons.Rounded.NotificationsActive,
                        isGranted = false,
                        grantedText = "GRANTED",
                        pendingText = "OPTIONAL",
                        actionLabel = "Allow",
                        testTag = "btn_notification_permission",
                        onActionClick = {
                            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        },
                    )
                }

                SectionLabel(text = "AUTOMATION STRATEGY")

                StrategySelectorGroup(
                    selected = botState.selectedStrategy,
                    onSelect = { viewModel.selectStrategy(it) },
                )

                SectionLabel(text = "CALIBRATION & TELEMETRY")

                CalibrationAndTelemetryCard(
                    botState = botState,
                    onDecrease = { viewModel.adjustMsPerPixel(-BotPrefs.STEP_MS_PER_PIXEL) },
                    onIncrease = { viewModel.adjustMsPerPixel(BotPrefs.STEP_MS_PER_PIXEL) },
                )

                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun HeroHeaderCard(botState: BotUiState) {
    val badgeBg by animateColorAsState(
        targetValue = if (botState.isServiceRunning) EmeraldMuted else CyanMuted,
        label = "badgeBg",
    )
    val badgeFg by animateColorAsState(
        targetValue = if (botState.isServiceRunning) EmeraldActive else CyanNeon,
        label = "badgeFg",
    )

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = ObsidianSurface),
        border = BorderStroke(1.dp, ObsidianBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            Color(0xFF0E1D2F),
                            ObsidianSurface,
                        ),
                    ),
                )
                .padding(20.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(CyanMuted)
                                .border(1.dp, CyanNeon.copy(alpha = 0.45f), RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.TrackChanges,
                                contentDescription = "OmniBot reticle icon",
                                tint = CyanNeon,
                                modifier = Modifier.size(26.dp),
                            )
                        }
                        Column {
                            Text(
                                text = "OmniBot",
                                style = MaterialTheme.typography.headlineMedium,
                                color = TextPrimary,
                            )
                            Text(
                                text = "Android 14+ Vision & Gesture Engine",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                            )
                        }
                    }

                    Surface(
                        color = badgeBg,
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, badgeFg.copy(alpha = 0.5f)),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(badgeFg),
                            )
                            Text(
                                text = when {
                                    botState.isBotPlaying -> "RUNNING"
                                    botState.isServiceRunning -> "OVERLAY ON"
                                    else -> "STANDBY"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = badgeFg,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }

                Text(
                    text = botState.statusMessage,
                    style = MaterialTheme.typography.labelMedium,
                    color = CyanNeon,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = TextMuted,
        modifier = Modifier.padding(horizontal = 4.dp),
    )
}

@Composable
private fun PermissionItemCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    isGranted: Boolean,
    grantedText: String,
    pendingText: String,
    actionLabel: String,
    testTag: String,
    onActionClick: () -> Unit,
) {
    val statusColor = if (isGranted) EmeraldActive else CoralAlert
    val statusBg = if (isGranted) EmeraldMuted else CoralMuted

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = ObsidianSurface),
        border = BorderStroke(
            width = 1.dp,
            color = if (isGranted) EmeraldActive.copy(alpha = 0.35f) else ObsidianBorder,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(ObsidianSurfaceElevated),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = if (isGranted) EmeraldActive else CyanNeon,
                    modifier = Modifier.size(22.dp),
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                    )
                    Surface(
                        color = statusBg,
                        shape = RoundedCornerShape(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = if (isGranted) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = statusColor,
                                modifier = Modifier.size(12.dp),
                            )
                            Text(
                                text = if (isGranted) grantedText else pendingText,
                                style = MaterialTheme.typography.labelSmall,
                                color = statusColor,
                            )
                        }
                    }
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
            }

            OutlinedButton(
                onClick = onActionClick,
                modifier = Modifier
                    .height(48.dp)
                    .testTag(testTag),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(
                    1.dp,
                    if (isGranted) ObsidianBorder else CyanNeon.copy(alpha = 0.7f),
                ),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = if (isGranted) TextSecondary else CyanNeon,
                ),
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@Composable
private fun StrategySelectorGroup(
    selected: StrategyType,
    onSelect: (StrategyType) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        StrategyType.entries.forEach { strategy ->
            val isSelected = strategy == selected
            val testTag = when (strategy) {
                StrategyType.STICK_BRIDGE -> "strategy_stick_bridge"
                StrategyType.UNIVERSAL_COLOR_TRIGGER -> "strategy_universal_color"
            }

            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (isSelected) Color(0xFF102030) else ObsidianSurface,
                ),
                border = BorderStroke(
                    width = if (isSelected) 1.5.dp else 1.dp,
                    color = if (isSelected) CyanNeon else ObsidianBorder,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onSelect(strategy) }
                    .testTag(testTag),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    RadioButton(
                        selected = isSelected,
                        onClick = { onSelect(strategy) },
                        colors = RadioButtonDefaults.colors(
                            selectedColor = CyanNeon,
                            unselectedColor = TextMuted,
                        ),
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = strategy.title,
                                style = MaterialTheme.typography.titleMedium,
                                color = if (isSelected) CyanNeon else TextPrimary,
                            )
                            if (strategy == StrategyType.STICK_BRIDGE) {
                                Surface(
                                    color = GoldMuted,
                                    shape = RoundedCornerShape(6.dp),
                                ) {
                                    Text(
                                        text = "DAY 1",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = GoldBeacon,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                        Text(
                            text = strategy.subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CalibrationAndTelemetryCard(
    botState: BotUiState,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
) {
    val startStr = if (botState.turnStats.startX >= 0) {
        String.format(Locale.US, "%03d", botState.turnStats.startX)
    } else {
        "---"
    }
    val targetStr = if (botState.turnStats.targetX >= 0) {
        String.format(Locale.US, "%03d", botState.turnStats.targetX)
    } else {
        "---"
    }
    val holdStr = String.format(Locale.US, "%03d", botState.turnStats.holdMs)

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = ObsidianSurface),
        border = BorderStroke(1.dp, ObsidianBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = "Calibration",
                        tint = CyanNeon,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = "ms / Pixel Multiplier",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilledTonalIconButton(
                        onClick = onDecrease,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("btn_ms_decrease"),
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = ObsidianSurfaceElevated,
                            contentColor = TextPrimary,
                        ),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Remove,
                            contentDescription = "Decrease ms per pixel",
                        )
                    }

                    Text(
                        text = String.format(Locale.US, "%.2f", botState.msPerPixel),
                        style = MaterialTheme.typography.titleLarge,
                        color = CyanNeon,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )

                    FilledTonalIconButton(
                        onClick = onIncrease,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("btn_ms_increase"),
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = ObsidianSurfaceElevated,
                            contentColor = TextPrimary,
                        ),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Increase ms per pixel",
                        )
                    }
                }
            }

            Surface(
                color = ObsidianBg,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, ObsidianBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "StartX: $startStr | TargetX: $targetStr | Hold: ${holdStr}ms",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextPrimary,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                )
            }
        }
    }
}

@Composable
private fun BottomLaunchBar(
    isServiceRunning: Boolean,
    readyForCapture: Boolean,
    onStartClick: () -> Unit,
    onStopClick: () -> Unit,
) {
    Surface(
        color = ObsidianSurface.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, ObsidianBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (isServiceRunning) {
                Button(
                    onClick = onStopClick,
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("btn_stop_bot_overlay"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CoralAlert,
                        contentColor = Color.White,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Stop,
                        contentDescription = "Stop Bot Overlay",
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Stop Bot Overlay",
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            } else {
                Button(
                    onClick = onStartClick,
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("btn_start_bot_overlay"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (readyForCapture) CyanNeon else ObsidianSurfaceElevated,
                        contentColor = if (readyForCapture) ObsidianBg else TextPrimary,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = "Start Bot Overlay",
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Start Bot Overlay",
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
        }
    }
}

private fun openOverlaySettings(context: Context) {
    val intent = Intent(
        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
        Uri.parse("package:${context.packageName}"),
    ).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(intent)
}

private fun openAccessibilitySettings(context: Context) {
    val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(intent)
}
