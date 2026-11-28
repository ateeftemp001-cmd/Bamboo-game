package com.ateef.omnibot.model

import android.content.Context
import android.content.SharedPreferences

object BotPrefs {
    private const val PREFS_NAME = "omnibot_prefs"
    private const val KEY_MS_PER_PIXEL = "ms_per_pixel"
    private const val KEY_STRATEGY_ID = "selected_strategy"

    const val DEFAULT_MS_PER_PIXEL = 1.20f
    const val STEP_MS_PER_PIXEL = 0.02f
    const val MIN_MS_PER_PIXEL = 0.20f
    const val MAX_MS_PER_PIXEL = 5.00f

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getMsPerPixel(context: Context): Float =
        prefs(context)
            .getFloat(KEY_MS_PER_PIXEL, DEFAULT_MS_PER_PIXEL)
            .coerceIn(MIN_MS_PER_PIXEL, MAX_MS_PER_PIXEL)

    fun setMsPerPixel(context: Context, value: Float): Float {
        val clamped = ((value * 100f).toInt() / 100f).coerceIn(MIN_MS_PER_PIXEL, MAX_MS_PER_PIXEL)
        prefs(context).edit().putFloat(KEY_MS_PER_PIXEL, clamped).apply()
        return clamped
    }

    fun getStrategy(context: Context): StrategyType =
        StrategyType.fromId(prefs(context).getString(KEY_STRATEGY_ID, StrategyType.STICK_BRIDGE.id))

    fun setStrategy(context: Context, strategy: StrategyType) {
        prefs(context).edit().putString(KEY_STRATEGY_ID, strategy.id).apply()
    }
}
