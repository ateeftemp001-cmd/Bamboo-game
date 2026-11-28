package com.ateef.omnibot.capture

import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.view.WindowManager

class ScreenCaptureManager(context: Context) {

    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())

    val screenWidth: Int
    val screenHeight: Int
    val densityDpi: Int

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var projectionCallback: MediaProjection.Callback? = null

    init {
        val bounds = resolveScreenBounds(windowManager)
        screenWidth = bounds.first.coerceAtLeast(1)
        screenHeight = bounds.second.coerceAtLeast(1)
        densityDpi = context.resources.displayMetrics.densityDpi
    }

    fun start(projection: MediaProjection, onProjectionStopped: () -> Unit) {
        release()

        mediaProjection = projection
        val callback = object : MediaProjection.Callback() {
            override fun onStop() {
                mainHandler.post {
                    onProjectionStopped()
                }
            }
        }
        projectionCallback = callback

        // CRITICAL ANDROID 14+ RULE: Register MediaProjection.Callback BEFORE createVirtualDisplay()
        projection.registerCallback(callback, mainHandler)

        val reader = ImageReader.newInstance(
            screenWidth,
            screenHeight,
            PixelFormat.RGBA_8888,
            2,
        )
        imageReader = reader

        virtualDisplay = projection.createVirtualDisplay(
            "OmniBotVirtualDisplay",
            screenWidth,
            screenHeight,
            densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            mainHandler,
        )
    }

    fun captureLatestBitmap(): Bitmap? {
        val reader = imageReader ?: return null
        val image = try {
            reader.acquireLatestImage()
        } catch (_: IllegalStateException) {
            null
        } ?: return null

        try {
            val planes = image.planes
            if (planes.isEmpty()) return null

            val plane = planes[0]
            val buffer = plane.buffer
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            if (pixelStride <= 0) return null

            val width = image.width
            val height = image.height
            val rowPadding = rowStride - pixelStride * width
            val paddedWidth = width + rowPadding / pixelStride

            val paddedBitmap = Bitmap.createBitmap(
                paddedWidth.coerceAtLeast(width),
                height,
                Bitmap.Config.ARGB_8888,
            )
            paddedBitmap.copyPixelsFromBuffer(buffer)

            return if (paddedBitmap.width == screenWidth && paddedBitmap.height == screenHeight) {
                paddedBitmap
            } else {
                val cropW = screenWidth.coerceAtMost(paddedBitmap.width)
                val cropH = screenHeight.coerceAtMost(paddedBitmap.height)
                val cropped = Bitmap.createBitmap(paddedBitmap, 0, 0, cropW, cropH)
                paddedBitmap.recycle()
                cropped
            }
        } catch (_: Exception) {
            return null
        } finally {
            // CRITICAL RULE: Always close Image in finally to prevent ImageReader buffer exhaustion.
            try {
                image.close()
            } catch (_: Exception) {
            }
        }
    }

    fun release() {
        try {
            virtualDisplay?.release()
        } catch (_: Exception) {
        }
        virtualDisplay = null

        try {
            imageReader?.close()
        } catch (_: Exception) {
        }
        imageReader = null

        val projection = mediaProjection
        val callback = projectionCallback
        if (projection != null) {
            if (callback != null) {
                try {
                    projection.unregisterCallback(callback)
                } catch (_: Exception) {
                }
            }
            try {
                projection.stop()
            } catch (_: Exception) {
            }
        }
        projectionCallback = null
        mediaProjection = null
    }

    companion object {
        fun resolveScreenBounds(windowManager: WindowManager): Pair<Int, Int> {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val bounds = windowManager.currentWindowMetrics.bounds
                bounds.width() to bounds.height()
            } else {
                val metrics = DisplayMetrics()
                @Suppress("DEPRECATION")
                windowManager.defaultDisplay.getRealMetrics(metrics)
                metrics.widthPixels to metrics.heightPixels
            }
        }
    }
}
