package com.ateef.omnibot.service

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Typeface
import android.view.View
import com.ateef.omnibot.model.TurnStats

class DebugOverlayView(context: Context) : View(context) {

    private var stats: TurnStats = TurnStats()
    private var scanYRatio: Float = 0.62f
    private var screenW: Int = 0
    private var screenH: Int = 0

    private val stripBandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(18, 0, 229, 255)
        style = Paint.Style.FILL
    }

    private val stripEdgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(95, 0, 229, 255)
        style = Paint.Style.STROKE
        strokeWidth = 1.5f
        pathEffect = DashPathEffect(floatArrayOf(10f, 10f), 0f)
    }

    private val scanLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(220, 0, 229, 255)
        style = Paint.Style.STROKE
        strokeWidth = 3f
    }

    private val startMarkerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(0, 230, 118) // Emerald Green
        style = Paint.Style.STROKE
        strokeWidth = 5f
    }

    private val startFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(0, 230, 118)
        style = Paint.Style.FILL
    }

    private val targetMarkerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(255, 214, 0) // Gold Yellow
        style = Paint.Style.STROKE
        strokeWidth = 5f
    }

    private val targetFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(255, 214, 0)
        style = Paint.Style.FILL
    }

    private val spanPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(210, 255, 255, 255)
        style = Paint.Style.STROKE
        strokeWidth = 3f
        pathEffect = DashPathEffect(floatArrayOf(12f, 8f), 0f)
    }

    private val labelBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(190, 9, 13, 20)
        style = Paint.Style.FILL
    }

    private val labelTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 28f
        typeface = Typeface.MONOSPACE
    }

    fun updateTelemetry(
        turnStats: TurnStats,
        screenWidth: Int,
        screenHeight: Int,
        scanLineRatio: Float = 0.62f,
    ) {
        stats = turnStats
        screenW = screenWidth
        screenH = screenHeight
        scanYRatio = scanLineRatio
        postInvalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = if (width > 0) width else screenW
        val h = if (height > 0) height else screenH
        if (w <= 0 || h <= 0) return

        val scanY = h * scanYRatio
        val stripTop = h * 0.58f
        val stripBottom = h * 0.66f

        // 1. Scan strip & thin cyan scan line at y = screenHeight * 0.62f
        canvas.drawRect(0f, stripTop, w.toFloat(), stripBottom, stripBandPaint)
        canvas.drawLine(0f, stripTop, w.toFloat(), stripTop, stripEdgePaint)
        canvas.drawLine(0f, stripBottom, w.toFloat(), stripBottom, stripEdgePaint)
        canvas.drawLine(0f, scanY, w.toFloat(), scanY, scanLinePaint)

        val tickHalf = (h * 0.045f).coerceAtLeast(36f)
        val targetY = if (stats.targetY > 0) stats.targetY.toFloat() else scanY

        // 2. Green marker at detected startX
        if (stats.startX >= 0) {
            val sx = stats.startX.toFloat().coerceIn(0f, w.toFloat())
            canvas.drawLine(sx, scanY - tickHalf, sx, scanY + tickHalf, startMarkerPaint)
            canvas.drawCircle(sx, scanY, 12f, startFillPaint)
            drawTag(canvas, "START $sx", sx, scanY - tickHalf - 16f, Color.rgb(0, 230, 118))
        }

        // 3. Yellow marker at detected targetX
        if (stats.targetX >= 0) {
            val tx = stats.targetX.toFloat().coerceIn(0f, w.toFloat())
            canvas.drawLine(tx, targetY - tickHalf, tx, targetY + tickHalf, targetMarkerPaint)
            canvas.drawCircle(tx, targetY, 12f, targetFillPaint)
            drawTag(canvas, "TARGET ${stats.targetX}", tx, targetY + tickHalf + 40f, Color.rgb(255, 214, 0))
        }

        // 4. Span connector when both startX and targetX are detected
        if (stats.startX >= 0 && stats.targetX > stats.startX) {
            val sx = stats.startX.toFloat()
            val tx = stats.targetX.toFloat()
            canvas.drawLine(sx, scanY, tx, targetY, spanPaint)
            if (stats.holdMs > 0L) {
                val midX = (sx + tx) / 2f
                drawTag(
                    canvas,
                    "Δ${stats.targetX - stats.startX}px • ${stats.holdMs}ms",
                    midX,
                    scanY - 22f,
                    Color.rgb(0, 229, 255),
                )
            }
        }
    }

    private fun drawTag(canvas: Canvas, text: String, centerX: Float, baselineY: Float, accentColor: Int) {
        labelTextPaint.color = accentColor
        val textWidth = labelTextPaint.measureText(text)
        val padH = 12f
        val padV = 8f
        val left = (centerX - textWidth / 2f - padH).coerceIn(8f, (width - textWidth - padH * 2f - 8f).coerceAtLeast(8f))
        val top = baselineY - 26f - padV
        val right = left + textWidth + padH * 2f
        val bottom = baselineY + padV
        canvas.drawRoundRect(left, top, right, bottom, 10f, 10f, labelBgPaint)
        canvas.drawText(text, left + padH, baselineY, labelTextPaint)
    }
}
