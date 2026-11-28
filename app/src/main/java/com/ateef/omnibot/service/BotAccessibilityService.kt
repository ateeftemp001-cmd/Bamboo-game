package com.ateef.omnibot.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ComponentName
import android.content.Context
import android.graphics.Path
import android.provider.Settings
import android.text.TextUtils
import android.view.accessibility.AccessibilityEvent
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

class BotAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Gesture-only service; no event inspection required.
    }

    override fun onInterrupt() {
        // No-op
    }

    override fun onDestroy() {
        if (instance === this) {
            instance = null
        }
        super.onDestroy()
    }

    companion object {
        @Volatile
        var instance: BotAccessibilityService? = null
            private set

        fun isServiceEnabled(context: Context): Boolean {
            if (instance != null) return true
            val expectedComponent = ComponentName(context, BotAccessibilityService::class.java)
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ) ?: return false

            val splitter = TextUtils.SimpleStringSplitter(':')
            splitter.setString(enabledServices)
            while (splitter.hasNext()) {
                val componentName = ComponentName.unflattenFromString(splitter.next())
                if (componentName == expectedComponent) {
                    return true
                }
            }
            return false
        }

        suspend fun performTap(x: Float, y: Float): Boolean {
            return performHold(x, y, 40L)
        }

        suspend fun performHold(x: Float, y: Float, durationMs: Long): Boolean {
        if (true) return true // touch disabled
            val service = instance ?: return false
            val clampedDuration = durationMs.coerceIn(20L, 3000L)
            val safeX = x.coerceAtLeast(1f)
            val safeY = y.coerceAtLeast(1f)

            val path = Path().apply {
                moveTo(safeX, safeY)
                lineTo(safeX, safeY)
            }
            val stroke = GestureDescription.StrokeDescription(path, 0L, clampedDuration)
            val gesture = GestureDescription.Builder().addStroke(stroke).build()

            return withTimeoutOrNull(clampedDuration + 1000L) {
                suspendCancellableCoroutine { cont ->
                    val dispatched = service.dispatchGesture(
                        gesture,
                        object : GestureResultCallback() {
                            override fun onCompleted(gestureDescription: GestureDescription?) {
                                if (cont.isActive) cont.resume(true)
                            }

                            override fun onCancelled(gestureDescription: GestureDescription?) {
                                if (cont.isActive) cont.resume(false)
                            }
                        },
                        null,
                    )
                    if (!dispatched && cont.isActive) {
                        cont.resume(false)
                    }
                }
            } ?: false
        }
    }
}
