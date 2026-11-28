package com.ateef.omnibot.strategy

import android.graphics.Bitmap
import android.graphics.Color
import com.ateef.omnibot.model.TurnStats
import com.ateef.omnibot.service.BotAccessibilityService
import kotlinx.coroutines.delay

class StickBridgeStrategy : GameStrategy {

    override suspend fun executeTurn(
        bitmap: Bitmap,
        screenW: Int,
        screenH: Int,
        msPerPx: Float,
    ): TurnStats {
        val scanTop = (screenH * 0.45f).toInt().coerceIn(0, bitmap.height - 1)
        val scanBottom = (screenH * 0.82f).toInt().coerceIn(scanTop + 1, bitmap.height - 1)
        val minTargetX = (screenW * 0.22f).toInt()
        val maxTargetX = (screenW * 0.96f).toInt().coerceAtMost(bitmap.width - 1)

        var sumYellowX = 0L
        var sumYellowY = 0L
        var yellowCount = 0
        val hsv = FloatArray(3)

        for (y in scanTop until scanBottom step 2) {
            for (x in minTargetX until maxTargetX step 2) {
                val pixel = bitmap.getPixel(x, y)
                Color.colorToHSV(pixel, hsv)
                if (hsv[0] in 32f..62f && hsv[1] > 0.55f && hsv[2] > 0.65f) {
                    sumYellowX += x
                    sumYellowY += y
                    yellowCount++
                }
            }
        }

        if (yellowCount < 4) {
            delay(350L)
            return TurnStats(startX = -1, targetX = -1, holdMs = 0L, targetY = -1)
        }

        val targetX = (sumYellowX / yellowCount).toInt()
        val yellowCenterY = (sumYellowY / yellowCount).toInt()

        val pillarBodyY = (yellowCenterY + 14).coerceIn(0, bitmap.height - 1)
        val leftScanStart = (screenW * 0.03f).toInt()
        val leftScanEnd = (targetX - 35).coerceAtMost((screenW * 0.55f).toInt())

        var startX = -1
        var insidePillar = false

        for (x in leftScanStart until leftScanEnd) {
            val pixel = bitmap.getPixel(x, pillarBodyY)
            val brightness = (Color.red(pixel) + Color.green(pixel) + Color.blue(pixel)) / 3
            if (brightness < 95) {
                insidePillar = true
                startX = x
            } else if (insidePillar && brightness > 120) {
                break
            }
        }

        if (startX <= 0 || targetX <= startX + 20) {
            delay(350L)
            return TurnStats(startX = startX, targetX = targetX, holdMs = 0L, targetY = yellowCenterY)
        }

        val distancePx = targetX - startX
        val holdMs = (distancePx * msPerPx).toLong().coerceIn(60L, 2600L)

        BotAccessibilityService.performHold(
            x = screenW * 0.5f,
            y = screenH * 0.78f,
            durationMs = holdMs,
        )

        delay(holdMs + 2350L)

        return TurnStats(
            startX = startX,
            targetX = targetX,
            holdMs = holdMs,
            targetY = yellowCenterY,
        )
    }
}
