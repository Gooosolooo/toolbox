package com.example.floatingclock

import android.content.Context
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat
import kotlin.math.abs
import kotlin.math.roundToInt

internal class HourglassOverlay(
    serviceContext: Context,
    private val store: HourglassStore,
) {
    private val context = windowContext(serviceContext)
    private val windows = context.getSystemService(WindowManager::class.java)
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var capsule: TextView? = null
    private var placement = store.capsulePosition()
    private var retryAfter = 0L
    private var dragging = false

    fun render(label: String?) {
        if (label == null || !Settings.canDrawOverlays(context)) {
            remove()
            retryAfter = 0L
            return
        }
        capsule?.let {
            if (it.text != label) it.text = label
            return
        }
        if (SystemClock.elapsedRealtime() < retryAfter) return
        val view = TextView(context).apply {
            text = label
            textSize = 13f
            minHeight = dp(48)
            gravity = Gravity.CENTER
            fontFeatureSettings = "tnum"
            setTextColor(context.getColor(R.color.ink))
            setPadding(dp(12), dp(5), dp(12), dp(5))
            background = GradientDrawable().apply {
                cornerRadius = dp(24).toFloat()
                setColor(context.getColor(R.color.tool_surface))
                setStroke(dp(1), context.getColor(R.color.tool_outline))
            }
            setOnLongClickListener { hideForCurrentUse() }
        }
        ViewCompat.replaceAccessibilityAction(
            view, AccessibilityActionCompat.ACTION_LONG_CLICK,
            context.getString(R.string.hourglass_hide_capsule),
        ) { _, _ -> hideForCurrentUse() }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            alpha = 0.78f
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                fitInsetsTypes = SAFE_INSETS
                isFitInsetsIgnoringVisibility = true
            }
        }
        installDrag(view, params)
        view.addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) reposition()
        }
        place(params, availableTravel(view))
        try {
            windows.addView(view, params)
            capsule = view
        } catch (exception: SecurityException) {
            deferRetry(exception)
        } catch (exception: WindowManager.BadTokenException) {
            deferRetry(exception)
        }
    }

    fun reposition() {
        val view = capsule ?: return
        if (dragging) return
        val params = view.layoutParams as WindowManager.LayoutParams
        if (place(params, availableTravel(view))) move(view, params)
    }

    private fun place(params: WindowManager.LayoutParams, travel: Point): Boolean {
        val x = (travel.x * placement.x).roundToInt()
        val y = (travel.y * placement.y).roundToInt() + dp(6)
        if (params.x == x && params.y == y) return false
        params.x = x
        params.y = y
        return true
    }

    private fun installDrag(view: TextView, params: WindowManager.LayoutParams) {
        var pointerX = 0f
        var pointerY = 0f
        var initialX = 0
        var initialY = 0
        view.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    pointerX = event.rawX
                    pointerY = event.rawY
                    initialX = params.x
                    initialY = params.y
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - pointerX
                    val dy = event.rawY - pointerY
                    if (!dragging && abs(dx) <= touchSlop && abs(dy) <= touchSlop) return@setOnTouchListener false
                    if (!dragging) {
                        dragging = true
                        view.cancelLongPress()
                        view.isPressed = false
                    }
                    val travel = availableTravel(view)
                    val top = dp(6)
                    params.x = (initialX + dx.roundToInt()).coerceIn(0, travel.x)
                    params.y = (initialY + dy.roundToInt()).coerceIn(top, top + travel.y)
                    move(view, params)
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (!dragging) return@setOnTouchListener false
                    dragging = false
                    val travel = availableTravel(view)
                    placement = HourglassPosition(
                        fraction(params.x, travel.x, placement.x),
                        fraction(params.y - dp(6), travel.y, placement.y),
                    )
                    store.saveCapsulePosition(placement)
                    reposition()
                    true
                }
                else -> dragging
            }
        }
    }

    private fun hideForCurrentUse(): Boolean {
        store.capsuleHidden.value = true
        remove()
        return true
    }

    private fun remove() {
        val view = capsule ?: return
        capsule = null
        dragging = false
        try {
            windows.removeViewImmediate(view)
        } catch (exception: IllegalArgumentException) {
            Log.d(TAG, "Time capsule was already detached", exception)
        }
    }

    private fun move(view: View, params: WindowManager.LayoutParams) {
        try {
            windows.updateViewLayout(view, params)
        } catch (exception: IllegalArgumentException) {
            remove()
            deferRetry(exception)
        } catch (exception: SecurityException) {
            remove()
            deferRetry(exception)
        }
    }

    private fun deferRetry(exception: RuntimeException) {
        retryAfter = SystemClock.elapsedRealtime() + RETRY_DELAY_MS
        Log.w(TAG, "Unable to display the time capsule", exception)
    }

    @Suppress("DEPRECATION") // Display sizing before WindowMetrics became available.
    private fun availableTravel(view: View): Point {
        val usable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val metrics = windows.currentWindowMetrics
            val insets = metrics.windowInsets.getInsetsIgnoringVisibility(SAFE_INSETS)
            Point(metrics.bounds.width() - insets.left - insets.right, metrics.bounds.height() - insets.top - insets.bottom)
        } else {
            Point().also(windows.defaultDisplay::getSize)
        }
        if (view.width == 0) {
            val widthSpec = View.MeasureSpec.makeMeasureSpec(usable.x.coerceAtLeast(0), View.MeasureSpec.AT_MOST)
            view.measure(widthSpec, View.MeasureSpec.UNSPECIFIED)
        }
        val width = if (view.width > 0) view.width else view.measuredWidth
        val height = if (view.height > 0) view.height else view.measuredHeight
        return Point((usable.x - width).coerceAtLeast(0), (usable.y - height - dp(12)).coerceAtLeast(0))
    }

    private fun fraction(offset: Int, range: Int, previous: Float): Float =
        if (range > 0) (offset.toFloat() / range).coerceIn(0f, 1f) else previous

    private fun dp(value: Int): Int = (value * context.resources.displayMetrics.density).roundToInt()

    private companion object {
        const val TAG = "HourglassOverlay"
        const val RETRY_DELAY_MS = 5_000L
        val SAFE_INSETS: Int
            get() = WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()

        fun windowContext(context: Context): Context {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return context
            val display = context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
                ?: return context
            return context.createDisplayContext(display)
                .createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
        }
    }
}
