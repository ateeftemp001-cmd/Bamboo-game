package com.ateef.omnibot.strategy

import android.graphics.Bitmap
import android.graphics.Color
import com.ateef.omnibot.model.BotStateRepository
import com.ateef.omnibot.model.TurnStats
import com.ateef.omnibot.service.BotAccessibilityService
import kotlinx.coroutines.delay

class UniversalColorTriggerStrategy : GameStrategy {

    override suspend fun executeTurn(
        bitmap: Bitmap,
        screenW: Int,
        screenH: Int,
        msPerPx: Float,
    ): TurnStats {
        if (bitmap.isRecycled || screenW <= 0 || screenH <= 0) {
            return TurnStats()
        }

        val width = bitmap.width.coerceAtMost(screenW)
        val height = bitmap.height.coerceAtMost(screenH)
        val xStart = (width * 0.12).toInt().coerceIn(0, width - 1)
        val xEnd = (width * 0.88).toInt().coerceIn(xStart + 1, width)
        val yStart = (height * 0.38).toInt().coerceIn(0, height - 1)
        val yEnd = (height * 0.74).toInt().coerceIn(yStart + 1, height)

        val regionW = xEnd - xStart
        val regionH = yEnd - yStart
        if (regionW <= 0 || regionH <= 0) return TurnStats()

        val pixels = IntArray(regionW * regionH)
        bitmap.getPixels(pixels, 0, regionW, xStart, yStart, regionW, regionH)

        val hsv = FloatArray(3)
        var sumX = 0L
        var sumY = 0L
        var count = 0

        // Sample every 4 pixels for fast real-time detection of vibrant high-contrast trigger targets.
        var y = 0
        while (y < regionH) {
            val rowOffset = y * regionW
            var x = 0
            while (x < regionW) {
                val pixel = pixels[rowOffset + x]
                Color.colorToHSV(pixel, hsv)
                val hue = hsv[0]
                val sat = hsv[1]
                val value = hsv[2]
                // Detect bright vivid triggers (yellow/gold, cyan, or magenta beacons)
                val isTargetHue = (hue in 32f..65f) || (hue in 170f..205f) || (hue in 290f..335f)
                if (isTargetHue && sat > 0.65f && value > 0.70f) {
                    sumX += (xStart + x)
                    sumY += (yStart + y)
                    count++
                }
                x += 4
            }
            y += 4
        }

        if (count < 8) {
            val idle = TurnStats(startX = width / 2, targetX = -1, holdMs = 0L)
            BotStateRepository.updateTurnStats(idle, "Color Trigger: scanning arena...")
            return idle
        }

        val targetX = (sumX / count).toInt()
        val targetY = (sumY / count).toInt()
        val cooldownMs = (380f * msPerPx).toLong().coerceIn(180L, 1800L)
        val stats = TurnStats(
            startX = width / 2,
            targetX = targetX,
            holdMs = 45L,
            targetY = targetY,
        )
        BotStateRepository.updateTurnStats(stats, "Trigger tap @ ($targetX, $targetY)")

        BotAccessibilityService.performTap(targetX.toFloat(), targetY.toFloat())
        delay(cooldownMs)

        return stats
    }
}
