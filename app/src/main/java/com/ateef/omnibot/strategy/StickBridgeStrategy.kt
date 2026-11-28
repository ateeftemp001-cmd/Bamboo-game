package com.ateef.omnibot.strategy

import android.graphics.Bitmap
import android.graphics.Color
import android.os.SystemClock
import com.ateef.omnibot.model.BotStateRepository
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
        if (bitmap.isRecycled || screenW <= 0 || screenH <= 0) {
            return TurnStats()
        }

        val yStart = (screenH * 0.58).toInt().coerceIn(0, bitmap.height - 1)
        val yEnd = (screenH * 0.66).toInt().coerceIn(yStart + 1, bitmap.height)
        val stripHeight = yEnd - yStart
        val stripWidth = bitmap.width.coerceAtMost(screenW)

        if (stripHeight <= 0 || stripWidth <= 0) {
            return TurnStats()
        }

        val pixels = IntArray(stripWidth * stripHeight)
        bitmap.getPixels(pixels, 0, stripWidth, 0, yStart, stripWidth, stripHeight)

        // 1. Find startX: rightmost edge of the dark pillar on the left (x in 5%..45% of screenW, brightness < 90).
        val minPillarX = (stripWidth * 0.05).toInt().coerceAtLeast(0)
        val maxPillarX = (stripWidth * 0.45).toInt().coerceAtMost(stripWidth - 1)
        val darkColumnThreshold = (stripHeight * 0.40f).toInt().coerceAtLeast(1)

        var startX = -1
        var currentRunLength = 0
        var lastValidRunEnd = -1
        var rightmostSingleDarkX = -1

        for (x in minPillarX..maxPillarX) {
            var darkCount = 0
            for (row in 0 until stripHeight) {
                val pixel = pixels[row * stripWidth + x]
                val r = (pixel shr 16) and 0xFF
                val g = (pixel shr 8) and 0xFF
                val b = pixel and 0xFF
                val brightness = (r * 299 + g * 587 + b * 114) / 1000
                if (brightness < 90) {
                    darkCount++
                }
            }
            if (darkCount >= darkColumnThreshold) {
                rightmostSingleDarkX = x
                currentRunLength++
                if (currentRunLength >= 4) {
                    lastValidRunEnd = x
                }
            } else {
                currentRunLength = 0
            }
        }

        startX = if (lastValidRunEnd > 0) lastValidRunEnd else rightmostSingleDarkX

        if (startX <= 0) {
            BotStateRepository.updateTurnStats(TurnStats(), "Stick Bridge: waiting for left pillar...")
            return TurnStats()
        }

        // 2. Find targetX: center X of bright yellow/gold Double-Score square
        //    (x > startX + 40, HSV Hue in 32f..62f, Saturation > 0.55f, Value > 0.65f)
        val searchStartX = (startX + 41).coerceAtMost(stripWidth - 1)
        val searchEndX = (stripWidth - 4).coerceAtLeast(searchStartX)
        val hsv = FloatArray(3)
        val goldColumnCounts = IntArray(stripWidth)

        for (x in searchStartX..searchEndX) {
            var matches = 0
            for (row in 0 until stripHeight) {
                val pixel = pixels[row * stripWidth + x]
                Color.colorToHSV(pixel, hsv)
                val hue = hsv[0]
                val sat = hsv[1]
                val value = hsv[2]
                if (hue in 32f..62f && sat > 0.55f && value > 0.65f) {
                    matches++
                }
            }
            goldColumnCounts[x] = matches
        }

        // Cluster contiguous gold columns (allowing up to 3px internal gap) and pick the strongest cluster.
        var bestClusterStart = -1
        var bestClusterEnd = -1
        var bestClusterWeight = 0

        var curStart = -1
        var curEnd = -1
        var curWeight = 0
        var gap = 0

        for (x in searchStartX..searchEndX) {
            val count = goldColumnCounts[x]
            if (count > 0) {
                if (curStart == -1) {
                    curStart = x
                }
                curEnd = x
                curWeight += count
                gap = 0
            } else if (curStart != -1) {
                gap++
                if (gap > 3) {
                    if (curWeight > bestClusterWeight) {
                        bestClusterWeight = curWeight
                        bestClusterStart = curStart
                        bestClusterEnd = curEnd
                    }
                    curStart = -1
                    curEnd = -1
                    curWeight = 0
                    gap = 0
                }
            }
        }
        if (curStart != -1 && curWeight > bestClusterWeight) {
            bestClusterWeight = curWeight
            bestClusterStart = curStart
            bestClusterEnd = curEnd
        }

        val targetX = if (bestClusterStart > startX + 40 && bestClusterWeight >= 2) {
            (bestClusterStart + bestClusterEnd) / 2
        } else {
            -1
        }

        if (targetX <= startX + 40) {
            val partial = TurnStats(
                startX = startX,
                targetX = -1,
                holdMs = 0L,
                targetY = (screenH * 0.62f).toInt(),
            )
            BotStateRepository.updateTurnStats(partial, "Stick Bridge: pillar @ $startX, scanning gold target...")
            return partial
        }

        // 3. Calculate holdMs and execute gesture
        val holdMs = ((targetX - startX) * msPerPx).toLong().coerceIn(20L, 3000L)
        val detectedStats = TurnStats(
            startX = startX,
            targetX = targetX,
            holdMs = holdMs,
            targetY = (screenH * 0.62f).toInt(),
        )
        BotStateRepository.updateTurnStats(
            detectedStats,
            "Holding ${holdMs}ms (Δ=${targetX - startX}px)",
        )

        val dispatchTime = SystemClock.elapsedRealtime()
        BotAccessibilityService.performHold(
            x = screenW * 0.5f,
            y = screenH * 0.78f,
            durationMs = holdMs,
        )

        val totalTurnDelay = holdMs + 2300L
        val elapsed = SystemClock.elapsedRealtime() - dispatchTime
        val remainingDelay = (totalTurnDelay - elapsed).coerceAtLeast(0L)
        if (remainingDelay > 0L) {
            delay(remainingDelay)
        }

        return TurnStats(startX = startX, targetX = targetX, holdMs = holdMs, targetY = (screenH * 0.62f).toInt())
    }
}
