package com.ateef.omnibot

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout

class AimOverlayService : Service() {

    private lateinit var wm: WindowManager
    private lateinit var laserView: QuarterCircleCanvasView
    private lateinit var gripView: GripHandleView
    private lateinit var gripParams: WindowManager.LayoutParams
    private lateinit var barView: LinearLayout

    private var anchorX = 300f
    private var anchorY = 1400f
    private var isLocked = false
    private var bandStep = 50f

    private val gripOffsetX = -110
    private val gripOffsetY = 55
    private val gripSize = 110

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startAsForeground()

        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val dm = resources.displayMetrics
        val prefs = getSharedPreferences("bamboo_laser_prefs", Context.MODE_PRIVATE)
        anchorX = prefs.getFloat("ax", dm.widthPixels * 0.26f)
        anchorY = prefs.getFloat("ay", dm.heightPixels * 0.63f)
        bandStep = prefs.getFloat("step", 50f)

        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        laserView = QuarterCircleCanvasView(this)
        val laserParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }
        wm.addView(laserView, laserParams)

        gripView = GripHandleView(this)
        gripParams = WindowManager.LayoutParams(
            gripSize,
            gripSize,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (anchorX + gripOffsetX).toInt()
            y = (anchorY + gripOffsetY).toInt()
        }
        setupGripDrag()
        wm.addView(gripView, gripParams)

        barView = buildControlBar()
        val barParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = 70
        }
        wm.addView(barView, barParams)
    }

    private fun startAsForeground() {
        val channelId = "bamboo_laser_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                channelId,
                "1/4 Circle Aim Overlay",
                NotificationManager.IMPORTANCE_LOW
            )
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(ch)
        }
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, channelId)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        val notif = builder
            .setContentTitle("Bamboo 1/4 Circle Aim Active")
            .setContentText("Match target pillar color band to bamboo tip")
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .build()

        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(101, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(101, notif)
        }
    }

    private fun updateAnchor(newX: Float, newY: Float) {
        val dm = resources.displayMetrics
        anchorX = newX.coerceIn(20f, dm.widthPixels - 20f)
        anchorY = newY.coerceIn(120f, dm.heightPixels - 40f)
        gripParams.x = (anchorX + gripOffsetX).toInt()
        gripParams.y = (anchorY + gripOffsetY).toInt()
        try {
            wm.updateViewLayout(gripView, gripParams)
        } catch (_: Exception) {}
        laserView.invalidate()
        getSharedPreferences("bamboo_laser_prefs", Context.MODE_PRIVATE)
            .edit().putFloat("ax", anchorX).putFloat("ay", anchorY).apply()
    }

    private fun setupGripDrag() {
        var startRawX = 0f
        var startRawY = 0f
        var origAnchorX = 0f
        var origAnchorY = 0f

        gripView.setOnTouchListener { _, event ->
            if (isLocked) return@setOnTouchListener false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startRawX = event.rawX
                    startRawY = event.rawY
                    origAnchorX = anchorX
                    origAnchorY = anchorY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    updateAnchor(
                        origAnchorX + (event.rawX - startRawX),
                        origAnchorY + (event.rawY - startRawY)
                    )
                    true
                }
                else -> true
            }
        }
    }

    private fun buildControlBar(): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.argb(215, 15, 23, 42))
            setPadding(14, 8, 14, 8)
        }

        fun makeBtn(label: String, bg: Int, fg: Int = Color.WHITE): Button {
            return Button(this).apply {
                text = label
                textSize = 11f
                setBackgroundColor(bg)
                setTextColor(fg)
                minWidth = 0
                minimumWidth = 0
                minHeight = 0
                minimumHeight = 0
                setPadding(18, 10, 18, 10)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(5, 0, 5, 0) }
            }
        }

        val nudgeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        nudgeRow.addView(makeBtn("◀", Color.DKGRAY).apply { setOnClickListener { updateAnchor(anchorX - 2f, anchorY) } })
        nudgeRow.addView(makeBtn("▲", Color.DKGRAY).apply { setOnClickListener { updateAnchor(anchorX, anchorY - 2f) } })
        nudgeRow.addView(makeBtn("▼", Color.DKGRAY).apply { setOnClickListener { updateAnchor(anchorX, anchorY + 2f) } })
        nudgeRow.addView(makeBtn("▶", Color.DKGRAY).apply { setOnClickListener { updateAnchor(anchorX + 2f, anchorY) } })

        val ringBtn = makeBtn("RING \${bandStep.toInt()}", Color.parseColor("#0284C7"))
        ringBtn.setOnClickListener {
            bandStep = when (bandStep.toInt()) {
                38 -> 50f
                50 -> 65f
                else -> 38f
            }
            ringBtn.text = "RING \${bandStep.toInt()}"
            getSharedPreferences("bamboo_laser_prefs", Context.MODE_PRIVATE)
                .edit().putFloat("step", bandStep).apply()
            laserView.invalidate()
        }

        val lockBtn = makeBtn("🔓 LOCK", Color.parseColor("#00C853"), Color.BLACK)
        lockBtn.setOnClickListener {
            isLocked = !isLocked
            if (isLocked) {
                lockBtn.text = "🔒 UNLOCK"
                lockBtn.setBackgroundColor(Color.parseColor("#F59E0B"))
                gripView.visibility = View.GONE
                nudgeRow.visibility = View.GONE
            } else {
                lockBtn.text = "🔓 LOCK"
                lockBtn.setBackgroundColor(Color.parseColor("#00C853"))
                gripView.visibility = View.VISIBLE
                nudgeRow.visibility = View.VISIBLE
            }
        }

        val closeBtn = makeBtn("✕", Color.parseColor("#DC2626"))
        closeBtn.setOnClickListener { stopSelf() }

        row.addView(lockBtn)
        row.addView(ringBtn)
        row.addView(nudgeRow)
        row.addView(closeBtn)
        return row
    }

    override fun onDestroy() {
        super.onDestroy()
        listOf(laserView, gripView, barView).forEach {
            try { wm.removeView(it) } catch (_: Exception) {}
        }
    }

    inner class GripHandleView(ctx: Context) : View(ctx) {
        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(215, 255, 193, 7)
            style = Paint.Style.FILL
        }
        private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = 4f
        }
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 44f
            textAlign = Paint.Align.CENTER
        }

        override fun onDraw(canvas: Canvas) {
            val cx = width / 2f
            val cy = height / 2f
            val r = (width / 2f) - 6f
            canvas.drawCircle(cx, cy, r, bgPaint)
            canvas.drawCircle(cx, cy, r, ringPaint)
            canvas.drawText("✥", cx, cy + 15f, textPaint)
        }
    }

    inner class QuarterCircleCanvasView(ctx: Context) : View(ctx) {
        private val bandPath = Path()
        private val innerOval = RectF()
        private val outerOval = RectF()

        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3.5f
        }
        private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        private val axisPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(180, 255, 255, 255)
            strokeWidth = 2.5f
            style = Paint.Style.STROKE
            pathEffect = DashPathEffect(floatArrayOf(12f, 10f), 0f)
        }
        private val originPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FF3B30")
            strokeWidth = 4.5f
            style = Paint.Style.STROKE
        }
        private val pointerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(190, 255, 193, 7)
            strokeWidth = 3f
            style = Paint.Style.STROKE
        }

        // 8 distinct bright/light colors so adjacent 1/4-circle gaps never blend
        private val palette = arrayOf(
            intArrayOf(0, 229, 255),    // Light Cyan
            intArrayOf(118, 255, 3),    // Light Lime Green
            intArrayOf(255, 214, 0),    // Light Warm Yellow
            intArrayOf(255, 110, 64),   // Light Coral Orange
            intArrayOf(255, 64, 129),   // Light Pink Magenta
            intArrayOf(179, 136, 255),  // Light Lavender
            intArrayOf(29, 233, 182),   // Light Mint Teal
            intArrayOf(64, 196, 255)    // Light Sky Blue
        )

        override fun onDraw(canvas: Canvas) {
            val maxR = minOf(width - anchorX, anchorY - 40f).coerceAtLeast(80f)

            var r1 = 0f
            var idx = 0
            while (r1 < maxR) {
                val r2 = (r1 + bandStep).coerceAtMost(maxR)
                val rgb = palette[idx % palette.size]

                fillPaint.color = Color.argb(56, rgb[0], rgb[1], rgb[2])
                arcPaint.color = Color.argb(215, rgb[0], rgb[1], rgb[2])
                dotPaint.color = Color.argb(245, rgb[0], rgb[1], rgb[2])

                outerOval.set(anchorX - r2, anchorY - r2, anchorX + r2, anchorY + r2)
                bandPath.reset()
                if (r1 <= 0.5f) {
                    bandPath.moveTo(anchorX, anchorY)
                    bandPath.arcTo(outerOval, 270f, 90f, false)
                    bandPath.close()
                } else {
                    innerOval.set(anchorX - r1, anchorY - r1, anchorX + r1, anchorY + r1)
                    bandPath.arcTo(outerOval, 270f, 90f, true)
                    bandPath.lineTo(anchorX + r1, anchorY)
                    bandPath.arcTo(innerOval, 360f, -90f, false)
                    bandPath.close()
                }

                // 1. Fill the exact gap between r1 and r2 with a light translucent color
                canvas.drawPath(bandPath, fillPaint)

                // 2. Draw crisp 1/4-circle arc along the outer edge of this band
                canvas.drawArc(outerOval, 270f, 90f, false, arcPaint)

                // 3. Matching color dots on vertical bamboo axis & horizontal target pillar axis
                canvas.drawCircle(anchorX, anchorY - r2, 5.5f, dotPaint)
                canvas.drawCircle(anchorX + r2, anchorY, 5.5f, dotPaint)

                r1 += bandStep
                idx++
            }

            // Vertical bamboo axis & horizontal pillar-top baseline
            canvas.drawLine(anchorX, anchorY, anchorX, (anchorY - maxR - 30f).coerceAtLeast(10f), axisPaint)
            canvas.drawLine(0f, anchorY, width.toFloat(), anchorY, axisPaint)

            // Exact origin crosshair (⊕) at bamboo root
            canvas.drawCircle(anchorX, anchorY, 16f, originPaint)
            canvas.drawLine(anchorX - 24f, anchorY, anchorX + 24f, anchorY, originPaint)
            canvas.drawLine(anchorX, anchorY - 24f, anchorX, anchorY + 24f, originPaint)

            if (!isLocked) {
                val gx = anchorX + gripOffsetX + (gripSize / 2f)
                val gy = anchorY + gripOffsetY + (gripSize / 2f)
                canvas.drawLine(gx, gy, anchorX, anchorY, pointerPaint)
            }
        }
    }
}
