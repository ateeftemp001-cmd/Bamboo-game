package com.ateef.omnibot.service

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.ateef.omnibot.model.BotUiState
import java.util.Locale

class FloatingControlHud(
    private val context: Context,
    private val layoutParams: WindowManager.LayoutParams,
    private val windowManager: WindowManager,
    private val onTogglePlayPause: () -> Unit,
    private val onAdjustMsPerPixel: (Float) -> Unit,
    private val onStopService: () -> Unit,
) {
    private val statusBadge: TextView
    private val strategyLabel: TextView
    private val telemetryText: TextView
    private val playPauseButton: TextView
    private val msPerPxText: TextView

    val rootView: LinearLayout

    init {
        val density = context.resources.displayMetrics.density
        fun dp(value: Int): Int = (value * density).toInt()

        rootView = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = GradientDrawable().apply {
                setColor(Color.argb(235, 13, 18, 28))
                cornerRadius = dp(16).toFloat()
                setStroke(dp(1), Color.argb(110, 0, 229, 255))
            }
        }

        // Top drag header
        val headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(6))
        }

        val titleText = TextView(context).apply {
            text = "≡ OMNIBOT"
            setTextColor(Color.rgb(0, 229, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }

        strategyLabel = TextView(context).apply {
            text = "STICK BRIDGE"
            setTextColor(Color.rgb(148, 163, 184))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            typeface = Typeface.MONOSPACE
            setPadding(dp(8), 0, dp(8), 0)
        }

        statusBadge = TextView(context).apply {
            text = "PAUSED"
            setTextColor(Color.rgb(255, 214, 0))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setPadding(dp(8), dp(2), dp(8), dp(2))
            background = GradientDrawable().apply {
                setColor(Color.argb(40, 255, 214, 0))
                cornerRadius = dp(8).toFloat()
            }
        }

        val spacer = View(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        }

        headerRow.addView(titleText)
        headerRow.addView(strategyLabel)
        headerRow.addView(spacer)
        headerRow.addView(statusBadge)

        // Live telemetry readout
        telemetryText = TextView(context).apply {
            text = "StartX: --- | TargetX: --- | Hold: 000ms"
            setTextColor(Color.rgb(241, 245, 249))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.MONOSPACE
            setPadding(dp(8), dp(6), dp(8), dp(6))
            background = GradientDrawable().apply {
                setColor(Color.argb(200, 9, 13, 20))
                cornerRadius = dp(10).toFloat()
                setStroke(1, Color.argb(80, 37, 50, 71))
            }
        }

        // Control buttons row
        val controlsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, 0)
        }

        playPauseButton = createPillButton(
            label = "PLAY",
            bgColor = Color.rgb(0, 230, 118),
            textColor = Color.rgb(9, 13, 20),
            dp = ::dp,
            minW = 74,
        ).apply {
            setOnClickListener { onTogglePlayPause() }
        }

        val minusButton = createPillButton(
            label = "−",
            bgColor = Color.rgb(23, 32, 48),
            textColor = Color.rgb(241, 245, 249),
            dp = ::dp,
            minW = 42,
        ).apply {
            setOnClickListener { onAdjustMsPerPixel(-0.02f) }
        }

        msPerPxText = TextView(context).apply {
            text = "1.20"
            setTextColor(Color.rgb(0, 229, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(6), 0, dp(6), 0)
        }

        val plusButton = createPillButton(
            label = "+",
            bgColor = Color.rgb(23, 32, 48),
            textColor = Color.rgb(241, 245, 249),
            dp = ::dp,
            minW = 42,
        ).apply {
            setOnClickListener { onAdjustMsPerPixel(0.02f) }
        }

        val stopButton = createPillButton(
            label = "STOP",
            bgColor = Color.rgb(255, 82, 82),
            textColor = Color.WHITE,
            dp = ::dp,
            minW = 64,
        ).apply {
            setOnClickListener { onStopService() }
        }

        fun gapView(): View = View(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(6), 1)
        }

        controlsRow.addView(playPauseButton)
        controlsRow.addView(gapView())
        controlsRow.addView(minusButton)
        controlsRow.addView(msPerPxText)
        controlsRow.addView(plusButton)
        controlsRow.addView(gapView())
        controlsRow.addView(stopButton)

        rootView.addView(headerRow)
        rootView.addView(telemetryText)
        rootView.addView(controlsRow)

        attachDragHandler(headerRow)
        attachDragHandler(telemetryText)
    }

    private fun createPillButton(
        label: String,
        bgColor: Int,
        textColor: Int,
        dp: (Int) -> Int,
        minW: Int,
    ): TextView = TextView(context).apply {
        text = label
        setTextColor(textColor)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        gravity = Gravity.CENTER
        minWidth = dp(minW)
        minHeight = dp(38)
        setPadding(dp(10), dp(6), dp(10), dp(6))
        isClickable = true
        isFocusable = true
        background = GradientDrawable().apply {
            setColor(bgColor)
            cornerRadius = dp(10).toFloat()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachDragHandler(target: View) {
        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f

        target.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = layoutParams.x
                    initialY = layoutParams.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    layoutParams.x = initialX + (event.rawX - initialTouchX).toInt()
                    layoutParams.y = initialY + (event.rawY - initialTouchY).toInt()
                    try {
                        windowManager.updateViewLayout(rootView, layoutParams)
                    } catch (_: Exception) {
                    }
                    true
                }

                else -> false
            }
        }
    }

    fun render(state: BotUiState) {
        rootView.post {
            val startStr = if (state.turnStats.startX >= 0) {
                String.format(Locale.US, "%03d", state.turnStats.startX)
            } else {
                "---"
            }
            val targetStr = if (state.turnStats.targetX >= 0) {
                String.format(Locale.US, "%03d", state.turnStats.targetX)
            } else {
                "---"
            }
            val holdStr = String.format(Locale.US, "%03d", state.turnStats.holdMs)
            telemetryText.text = "StartX: $startStr | TargetX: $targetStr | Hold: ${holdStr}ms"

            msPerPxText.text = String.format(Locale.US, "%.2f", state.msPerPixel)
            strategyLabel.text = state.selectedStrategy.title.uppercase(Locale.US)

            if (state.isBotPlaying) {
                statusBadge.text = "ACTIVE"
                statusBadge.setTextColor(Color.rgb(0, 230, 118))
                (statusBadge.background as? GradientDrawable)?.setColor(Color.argb(40, 0, 230, 118))
                playPauseButton.text = "PAUSE"
                (playPauseButton.background as? GradientDrawable)?.setColor(Color.rgb(255, 214, 0))
            } else {
                statusBadge.text = "PAUSED"
                statusBadge.setTextColor(Color.rgb(255, 214, 0))
                (statusBadge.background as? GradientDrawable)?.setColor(Color.argb(40, 255, 214, 0))
                playPauseButton.text = "PLAY"
                (playPauseButton.background as? GradientDrawable)?.setColor(Color.rgb(0, 230, 118))
            }
        }
    }
}
