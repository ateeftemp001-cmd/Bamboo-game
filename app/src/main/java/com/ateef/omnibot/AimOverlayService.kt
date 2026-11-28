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
import android.graphics.PixelFormat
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
    private lateinit var laserView: LaserCanvasView
    private lateinit var gripView: GripHandleView
    private lateinit var gripParams: WindowManager.LayoutParams
    private lateinit var barView: LinearLayout

    private var anchorX = 300f
    private var anchorY = 1400f
    private var isLocked = false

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

        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        // 1. Full-screen pass-through 45-degree geometry laser canvas
        laserView = LaserCanvasView(this)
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

        // 2. Offset thumb drag grip (so finger never covers the pillar corner)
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

        // 3. Top floating mini control pill (Lock / Fine-tune / Close)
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
                "45° Laser Aim Overlay",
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
            .setContentTitle("Bamboo 45° Aim Active")
            .setContentText("Align ⊕ to pillar edge & tap Lock")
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
            setPadding(16, 8, 16, 8)
        }

        fun makeBtn(label: String, bg: Int, fg: Int = Color.WHITE): Button {
            return Button(this).apply {
                text = label
                textSize = 12f
                setBackgroundColor(bg)
                setTextColor(fg)
                minWidth = 0
                minimumWidth = 0
                minHeight = 0
                minimumHeight = 0
                setPadding(20, 10, 20, 10)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(6, 0, 6, 0) }
            }
        }

        val nudgeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        nudgeRow.addView(makeBtn("◀", Color.DKGRAY).apply { setOnClickListener { updateAnchor(anchorX - 2f, anchorY) } })
        nudgeRow.addView(makeBtn("▲", Color.DKGRAY).apply { setOnClickListener { updateAnchor(anchorX, anchorY - 2f) } })
        nudgeRow.addView(makeBtn("▼", Color.DKGRAY).apply { setOnClickListener { updateAnchor(anchorX, anchorY + 2f) } })
        nudgeRow.addView(makeBtn("▶", Color.DKGRAY).apply { setOnClickListener { updateAnchor(anchorX + 2f, anchorY) } })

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
            color = Color.argb(210, 255, 193, 7)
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

    inner class LaserCanvasView(ctx: Context) : View(ctx) {
        private val laserPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#00FF88")
            strokeWidth = 5f
            style = Paint.Style.STROKE
        }
        private val axisPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(170, 0, 229, 255)
            strokeWidth = 3f
            style = Paint.Style.STROKE
            pathEffect = DashPathEffect(floatArrayOf(14f, 10f), 0f)
        }
        private val hGridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(135, 255, 255, 255)
            strokeWidth = 2.5f
            style = Paint.Style.STROKE
            pathEffect = DashPathEffect(floatArrayOf(10f, 10f), 0f)
        }
        private val vDropPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(95, 0, 255, 136)
            strokeWidth = 2f
            style = Paint.Style.STROKE
            pathEffect = DashPathEffect(floatArrayOf(8f, 12f), 0f)
        }
        private val nodePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FFD166")
            style = Paint.Style.FILL
        }
        private val originPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FF3B30")
            strokeWidth = 5f
            style = Paint.Style.STROKE
        }
        private val pointerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(190, 255, 193, 7)
            strokeWidth = 3f
            style = Paint.Style.STROKE
        }

        override fun onDraw(canvas: Canvas) {
            val maxSpan = (width - anchorX).coerceAtLeast(100f)

            // 1. Vertical axis straight up where the bamboo grows
            canvas.drawLine(anchorX, anchorY, anchorX, (anchorY - maxSpan - 80f).coerceAtLeast(0f), axisPaint)

            // 2. Horizontal base reference line across pillar tops
            canvas.drawLine(0f, anchorY, width.toFloat(), anchorY, axisPaint)

            // 3. Step grid along exact 45-degree slope (dx == dy)
            val step = 60f
            var d = step
            while (d <= maxSpan) {
                val px = anchorX + d
                val py = anchorY - d
                if (py < 40f) break

                // Horizontal release level line from 45° node leftwards to growing bamboo axis
                canvas.drawLine(anchorX, py, px, py, hGridPaint)

                // Vertical alignment drop line down to target pillar center
                canvas.drawLine(px, py, px, (anchorY + 140f).coerceAtMost(height.toFloat()), vDropPaint)

                // Intersection node dot on the 45° laser
                canvas.drawCircle(px, py, 6f, nodePaint)
                d += step
            }

            // 4. Main 45-degree diagonal laser line
            val endSpan = minOf(maxSpan, anchorY - 40f).coerceAtLeast(40f)
            canvas.drawLine(anchorX, anchorY, anchorX + endSpan, anchorY - endSpan, laserPaint)

            // 5. Exact origin crosshair (⊕) at bamboo root
            canvas.drawCircle(anchorX, anchorY, 18f, originPaint)
            canvas.drawLine(anchorX - 28f, anchorY, anchorX + 28f, anchorY, originPaint)
            canvas.drawLine(anchorX, anchorY - 28f, anchorX, anchorY + 28f, originPaint)

            // 6. Connector line from offset drag grip to origin crosshair when unlocked
            if (!isLocked) {
                val gx = anchorX + gripOffsetX + (gripSize / 2f)
                val gy = anchorY + gripOffsetY + (gripSize / 2f)
                canvas.drawLine(gx, gy, anchorX, anchorY, pointerPaint)
            }
        }
    }
}
