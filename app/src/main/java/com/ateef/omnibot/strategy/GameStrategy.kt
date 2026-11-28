package com.ateef.omnibot.strategy

import android.graphics.Bitmap
import com.ateef.omnibot.model.TurnStats

interface GameStrategy {
    suspend fun executeTurn(
        bitmap: Bitmap,
        screenW: Int,
        screenH: Int,
        msPerPx: Float,
    ): TurnStats
}
