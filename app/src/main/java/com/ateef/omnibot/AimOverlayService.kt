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
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class AimOverlayService : Service() {

    private lateinit var wm: WindowManager
    private lateinit var laserView: QuarterCircleCanvasView
    private lateinit var gripView: GripHandleView
    private lateinit var gripParams: WindowManager.LayoutParams
    private lateinit var barView: LinearLayout
    private lateinit var dockView: LinearLayout
    private lateinit var dockParams: WindowManager.LayoutParams
    private lateinit var xyBtn: Button
    private var editorView: LinearLayout? = null

    private var anchorX = 300f
    private var anchorY = 1400f
    private var isLocked = false
    private var isEditMode = false
    private var isHolding = false
    private var bandStep = 65f

    private val gripOffsetX = -135
    private val gripOffsetY = 55
    private val gripSize = 100
    private val uiHandler = Handler(Looper.getMainLooper())

    private val colorNames = arrayOf(
        "Cyan", "Lime", "Yellow", "Orange", "Pink", "Lavender", "Mint", "Blue"
    )
    private val palette = arrayOf(
        intArrayOf(0, 229, 255),    // 0: Cyan (Ring #1)
        intArrayOf(118, 255, 3),    // 1: Lime Green (Ring #2)
        intArrayOf(255, 214, 0),    // 2: Yellow (Ring #3)
        intArrayOf(255, 110, 64),   // 3: Orange (Ring #4)
        intArrayOf(255, 64, 129),   // 4: Pink (Ring #5)
        intArrayOf(179, 136, 255),  // 5: Lavender (Ring #6)
        intArrayOf(29, 233, 182),   // 6: Mint (Ring #7)
        intArrayOf(64, 196, 255)    // 7: Sky Blue (Ring #8)
    )
    private val defaultHoldMs = longArrayOf(160L, 280L, 400L, 520L, 640L, 760L, 880L, 1000L)
    private val holdTimes = LongArray(8)
    private val colorBtns = arrayOfNulls<Button>(8)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startAsForeground()

        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val dm = resources.displayMetrics
        val prefs = getSharedPreferences("bamboo_laser_prefs", Context.MODE_PRIVATE)
        anchorX = prefs.getFloat("ax", dm.widthPixels * 0.26f)
        anchorY = prefs.getFloat("ay", dm.heightPixels * 0.63f)
        bandStep = prefs.getFloat("step_v2", 65f)

        for (i in 0 until 8) {
            holdTimes[i] = prefs.getLong("hold_$i", defaultHoldMs[i])
        }

        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        // 1. Pass-through 1/4-circle rainbow bands (65 ring default)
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
        ).apply { gravity = Gravity.TOP or Gravity.START }
        wm.addView(laserView, laserParams)

        // 2. Draggable anchor grip for ⊕ crosshair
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

        // 3. Top control bar with 📍 X, Y button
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
            y = 65
        }
        wm.addView(barView, barParams)

        // 4. Horizontal 8-color button row aligned right at the bottom edge of the 65-ring 1/4 circle
        dockView = buildColorDock()
        dockParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = calcDockX(dm.widthPixels)
            y = calcDockY(dm.heightPixels)
        }
        wm.addView(dockView, dockParams)
    }

    private fun calcDockX(screenW: Int): Int {
        val desired = (anchorX - 36f).toInt()
        return desired.coerceIn(6, (screenW - 566).coerceAtLeast(6))
    }

    private fun calcDockY(screenH: Int): Int {
        val desired = (anchorY + 22f).toInt()
        return desired.coerceIn(120, (screenH - 90).coerceAtLeast(120))
    }

    private fun startAsForeground() {
        val channelId = "bamboo_laser_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(channelId, "1/4 Circle Color Hold", NotificationManager.IMPORTANCE_LOW)
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(ch)
        }
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, channelId)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        val notif = builder
            .setContentTitle("Bamboo Color Hold Active")
            .setContentText("Horizontal color buttons aligned to 65-ring edge")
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
        anchorY = newY.coerceIn(120f, dm.heightPixels - 110f)
        gripParams.x = (anchorX + gripOffsetX).toInt()
        gripParams.y = (anchorY + gripOffsetY).toInt()
        try { wm.updateViewLayout(gripView, gripParams) } catch (_: Exception) {}

        if (::dockParams.isInitialized && ::dockView.isInitialized) {
            dockParams.x = calcDockX(dm.widthPixels)
            dockParams.y = calcDockY(dm.heightPixels)
            try { wm.updateViewLayout(dockView, dockParams) } catch (_: Exception) {}
        }

        laserView.invalidate()
        if (::xyBtn.isInitialized) {
            xyBtn.text = "📍 ${anchorX.toInt()},${anchorY.toInt()}"
        }
        getSharedPreferences("bamboo_laser_prefs", Context.MODE_PRIVATE)
            .edit().putFloat("ax", anchorX).putFloat("ay", anchorY).apply()
    }

    private fun setupGripDrag() {
        var startRawX = 0f; var startRawY = 0f
        var origX = 0f; var origY = 0f
        gripView.setOnTouchListener { _, event ->
            if (isLocked) return@setOnTouchListener false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startRawX = event.rawX; startRawY = event.rawY
                    origX = anchorX; origY = anchorY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    updateAnchor(origX + (event.rawX - startRawX), origY + (event.rawY - startRawY))
                    true
                }
                else -> true
            }
        }
    }

    private fun formatShortMs(ms: Long): String {
        return if (ms >= 1000L && ms % 100L == 0L) "${ms / 1000.0}s" else "${ms}"
    }

    private fun buildColorDock(): LinearLayout {
        val dock = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.argb(210, 13, 17, 23))
                cornerRadius = 38f
                setStroke(2, Color.argb(130, 255, 255, 255))
            }
            setPadding(6, 6, 6, 6)
        }

        val dragTab = TextView(this).apply {
            text = "⋮⋮"
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.LTGRAY)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(30, 56)
        }
        var dStartRawX = 0f; var dStartRawY = 0f
        var dOrigX = 0; var dOrigY = 0
        dragTab.setOnTouchListener { _, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    dStartRawX = ev.rawX; dStartRawY = ev.rawY
                    dOrigX = dockParams.x; dOrigY = dockParams.y
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    dockParams.x = dOrigX + (ev.rawX - dStartRawX).toInt()
                    dockParams.y = dOrigY + (ev.rawY - dStartRawY).toInt()
                    try { wm.updateViewLayout(dockView, dockParams) } catch (_: Exception) {}
                    true
                }
                else -> true
            }
        }
        dock.addView(dragTab)

        // 8 horizontal buttons with 65px pitch (59px width + 6px margins) matching each 65-ring band
        for (i in 0 until 8) {
            val rgb = palette[i]
            val fillCol = Color.rgb(rgb[0], rgb[1], rgb[2])
            val btn = Button(this).apply {
                text = formatShortMs(holdTimes[i])
                textSize = 9.5f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.BLACK)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(fillCol)
                    setStroke(2, Color.WHITE)
                }
                minWidth = 0; minimumWidth = 0
                minHeight = 0; minimumHeight = 0
                setPadding(0, 0, 0, 0)
                layoutParams = LinearLayout.LayoutParams(59, 59).apply {
                    setMargins(3, 0, 3, 0)
                }
                setOnClickListener {
                    if (isEditMode) {
                        openTimeEditor(i)
                    } else {
                        triggerColorHold(i)
                    }
                }
                setOnLongClickListener {
                    openTimeEditor(i)
                    true
                }
            }
            colorBtns[i] = btn
            dock.addView(btn)
        }

        return dock
    }

    private fun triggerColorHold(idx: Int) {
        val acc = HoldAccessibilityService.instance
        if (acc == null) {
            Toast.makeText(this, "Pehle Settings > Accessibility > OmniBot ON karo", Toast.LENGTH_LONG).show()
            try {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
            } catch (_: Exception) {}
            return
        }
        if (isHolding) return
        isHolding = true
        val ms = holdTimes[idx]
        val dm = resources.displayMetrics
        val tapX = dm.widthPixels * 0.50f
        val tapY = dm.heightPixels * 0.85f

        colorBtns[idx]?.alpha = 0.45f
        val started = acc.performHold(tapX, tapY, ms) {
            uiHandler.post {
                isHolding = false
                colorBtns[idx]?.alpha = 1.0f
            }
        }
        if (!started) {
            isHolding = false
            colorBtns[idx]?.alpha = 1.0f
        }
    }

    private fun openTimeEditor(idx: Int) {
        closeTimeEditor()
        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val rgb = palette[idx]
        val ringColor = Color.rgb(rgb[0], rgb[1], rgb[2])
        var currentVal = holdTimes[idx]

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = GradientDrawable().apply {
                setColor(Color.argb(245, 15, 23, 42))
                cornerRadius = 28f
                setStroke(4, ringColor)
            }
            setPadding(36, 28, 36, 28)
        }

        val header = TextView(this).apply {
            text = "Ring #${idx + 1} (${colorNames[idx]}) Hold Time (ms)"
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(ringColor)
            setPadding(0, 0, 0, 18)
        }

        val input = EditText(this).apply {
            setText(currentVal.toString())
            inputType = InputType.TYPE_CLASS_NUMBER
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#1E293B"))
            gravity = Gravity.CENTER
            setPadding(24, 14, 24, 14)
            setSelection(text.length)
        }

        fun adjust(delta: Long) {
            val parsed = input.text.toString().toLongOrNull() ?: currentVal
            currentVal = (parsed + delta).coerceIn(10L, 10000L)
            input.setText(currentVal.toString())
            input.setSelection(input.text.length)
        }

        val stepRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 16, 0, 16)
        }
        val deltas = longArrayOf(-50L, -10L, -1L, 1L, 10L, 50L)
        for (d in deltas) {
            val label = if (d > 0) "+$d" else "$d"
            val b = Button(this).apply {
                text = label
                textSize = 11f
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.parseColor("#334155"))
                minWidth = 0; minimumWidth = 0
                minHeight = 0; minimumHeight = 0
                setPadding(14, 12, 14, 12)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(4, 0, 4, 0) }
                setOnClickListener { adjust(d) }
            }
            stepRow.addView(b)
        }

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val saveBtn = Button(this).apply {
            text = "SAVE"
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setBackgroundColor(ringColor)
            setTextColor(Color.BLACK)
            setPadding(32, 14, 32, 14)
            setOnClickListener {
                val finalMs = (input.text.toString().toLongOrNull() ?: currentVal).coerceIn(10L, 10000L)
                holdTimes[idx] = finalMs
                colorBtns[idx]?.text = formatShortMs(finalMs)
                getSharedPreferences("bamboo_laser_prefs", Context.MODE_PRIVATE)
                    .edit().putLong("hold_$idx", finalMs).apply()
                Toast.makeText(this@AimOverlayService, "${colorNames[idx]} = ${finalMs}ms", Toast.LENGTH_SHORT).show()
                closeTimeEditor()
            }
        }
        val cancelBtn = Button(this).apply {
            text = "CANCEL"
            textSize = 13f
            setBackgroundColor(Color.DKGRAY)
            setTextColor(Color.WHITE)
            setPadding(24, 14, 24, 14)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(16, 0, 0, 0) }
            setOnClickListener { closeTimeEditor() }
        }
        btnRow.addView(saveBtn)
        btnRow.addView(cancelBtn)

        card.addView(header)
        card.addView(input, LinearLayout.LayoutParams(340, LinearLayout.LayoutParams.WRAP_CONTENT))
        card.addView(stepRow)
        card.addView(btnRow)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.CENTER }
        editorView = card
        wm.addView(card, params)
    }

    private fun openXYCoordinatesEditor() {
        closeTimeEditor()
        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = GradientDrawable().apply {
                setColor(Color.argb(248, 15, 23, 42))
                cornerRadius = 24f
                setStroke(3, Color.parseColor("#38BDF8"))
            }
            setPadding(36, 28, 36, 28)
        }

        val header = TextView(this).apply {
            text = "Set Anchor X, Y Coordinates"
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#38BDF8"))
            setPadding(0, 0, 0, 16)
        }

        val editRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 20)
        }

        val xInput = EditText(this).apply {
            setText(anchorX.toInt().toString())
            inputType = InputType.TYPE_CLASS_NUMBER
            textSize = 16f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#1E293B"))
            gravity = Gravity.CENTER
            setPadding(14, 10, 14, 10)
            layoutParams = LinearLayout.LayoutParams(150, LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(0, 0, 16, 0) }
        }

        val yInput = EditText(this).apply {
            setText(anchorY.toInt().toString())
            inputType = InputType.TYPE_CLASS_NUMBER
            textSize = 16f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#1E293B"))
            gravity = Gravity.CENTER
            setPadding(14, 10, 14, 10)
            layoutParams = LinearLayout.LayoutParams(150, LinearLayout.LayoutParams.WRAP_CONTENT)
        }

        editRow.addView(TextView(this).apply { text = "X: "; setTextColor(Color.LTGRAY); textSize = 15f })
        editRow.addView(xInput)
        editRow.addView(TextView(this).apply { text = "Y: "; setTextColor(Color.LTGRAY); textSize = 15f })
        editRow.addView(yInput)

        val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        val saveBtn = Button(this).apply {
            text = "APPLY"
            textSize = 12.5f
            setTypeface(null, Typeface.BOLD)
            setBackgroundColor(Color.parseColor("#38BDF8"))
            setTextColor(Color.BLACK)
            setPadding(28, 12, 28, 12)
            setOnClickListener {
                val nx = xInput.text.toString().toFloatOrNull() ?: anchorX
                val ny = yInput.text.toString().toFloatOrNull() ?: anchorY
                updateAnchor(nx, ny)
                closeTimeEditor()
            }
        }
        val cancelBtn = Button(this).apply {
            text = "CANCEL"
            textSize = 12.5f
            setBackgroundColor(Color.DKGRAY)
            setTextColor(Color.WHITE)
            setPadding(20, 12, 20, 12)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(12, 0, 0, 0) }
            setOnClickListener { closeTimeEditor() }
        }
        btnRow.addView(saveBtn)
        btnRow.addView(cancelBtn)

        card.addView(header)
        card.addView(editRow)
        card.addView(btnRow)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.CENTER }
        editorView = card
        wm.addView(card, params)
    }

    private fun closeTimeEditor() {
        editorView?.let {
            try { wm.removeView(it) } catch (_: Exception) {}
        }
        editorView = null
    }

    private fun buildControlBar(): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.argb(215, 15, 23, 42))
            setPadding(10, 8, 10, 8)
        }

        fun makeBtn(label: String, bg: Int, fg: Int = Color.WHITE): Button {
            return Button(this).apply {
                text = label
                textSize = 10f
                setBackgroundColor(bg)
                setTextColor(fg)
                minWidth = 0; minimumWidth = 0
                minHeight = 0; minimumHeight = 0
                setPadding(13, 10, 13, 10)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(3, 0, 3, 0) }
            }
        }

        xyBtn = makeBtn("📍 ${anchorX.toInt()},${anchorY.toInt()}", Color.parseColor("#1E293B"), Color.parseColor("#38BDF8"))
        xyBtn.setOnClickListener { openXYCoordinatesEditor() }

        val lockBtn = makeBtn("🔓 LOCK", Color.parseColor("#00C853"), Color.BLACK)
        lockBtn.setOnClickListener {
            isLocked = !isLocked
            if (isLocked) {
                lockBtn.text = "🔒"
                lockBtn.setBackgroundColor(Color.parseColor("#F59E0B"))
                gripView.visibility = View.GONE
            } else {
                lockBtn.text = "🔓 LOCK"
                lockBtn.setBackgroundColor(Color.parseColor("#00C853"))
                gripView.visibility = View.VISIBLE
            }
        }

        val ringBtn = makeBtn("RING ${bandStep.toInt()}", Color.parseColor("#0284C7"))
        ringBtn.setOnClickListener {
            bandStep = when (bandStep.toInt()) {
                65 -> 50f
                50 -> 38f
                else -> 65f
            }
            ringBtn.text = "RING ${bandStep.toInt()}"
            getSharedPreferences("bamboo_laser_prefs", Context.MODE_PRIVATE)
                .edit().putFloat("step_v2", bandStep).apply()
            updateAnchor(anchorX, anchorY)
        }

        val editBtn = makeBtn("EDIT MS", Color.parseColor("#7C3AED"))
        editBtn.setOnClickListener {
            isEditMode = !isEditMode
            if (isEditMode) {
                editBtn.text = "DONE MS"
                editBtn.setBackgroundColor(Color.parseColor("#EC4899"))
            } else {
                editBtn.text = "EDIT MS"
                editBtn.setBackgroundColor(Color.parseColor("#7C3AED"))
            }
        }

        val nudgeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        nudgeRow.addView(makeBtn("◀", Color.DKGRAY).apply { setOnClickListener { updateAnchor(anchorX - 2f, anchorY) } })
        nudgeRow.addView(makeBtn("▲", Color.DKGRAY).apply { setOnClickListener { updateAnchor(anchorX, anchorY - 2f) } })
        nudgeRow.addView(makeBtn("▼", Color.DKGRAY).apply { setOnClickListener { updateAnchor(anchorX, anchorY + 2f) } })
        nudgeRow.addView(makeBtn("▶", Color.DKGRAY).apply { setOnClickListener { updateAnchor(anchorX + 2f, anchorY) } })

        val closeBtn = makeBtn("✕", Color.parseColor("#DC2626"))
        closeBtn.setOnClickListener { stopSelf() }

        row.addView(lockBtn)
        row.addView(xyBtn)
        row.addView(ringBtn)
        row.addView(editBtn)
        row.addView(nudgeRow)
        row.addView(closeBtn)
        return row
    }

    override fun onDestroy() {
        super.onDestroy()
        closeTimeEditor()
        listOf(laserView, gripView, barView, dockView).forEach {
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
            textSize = 40f
            textAlign = Paint.Align.CENTER
        }

        override fun onDraw(canvas: Canvas) {
            val cx = width / 2f; val cy = height / 2f; val r = (width / 2f) - 6f
            canvas.drawCircle(cx, cy, r, bgPaint)
            canvas.drawCircle(cx, cy, r, ringPaint)
            canvas.drawText("✥", cx, cy + 14f, textPaint)
        }
    }

    inner class QuarterCircleCanvasView(ctx: Context) : View(ctx) {
        private val bandPath = Path()
        private val innerOval = RectF()
        private val outerOval = RectF()
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3.5f }
        private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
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

                canvas.drawPath(bandPath, fillPaint)
                canvas.drawArc(outerOval, 270f, 90f, false, arcPaint)
                canvas.drawCircle(anchorX, anchorY - r2, 5.5f, dotPaint)
                canvas.drawCircle(anchorX + r2, anchorY, 5.5f, dotPaint)

                r1 += bandStep
                idx++
            }

            canvas.drawLine(anchorX, anchorY, anchorX, (anchorY - maxR - 30f).coerceAtLeast(10f), axisPaint)
            canvas.drawLine(0f, anchorY, width.toFloat(), anchorY, axisPaint)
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
