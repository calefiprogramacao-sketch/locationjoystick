package com.locationjoystick.core.overlay

import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.util.DisplayMetrics
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import com.locationjoystick.core.common.constants.AppConstants
import com.locationjoystick.core.common.util.LocaleContextWrapper

/** Safe system-bar and display-cutout insets in pixels around the overlay's draggable area. */
data class OverlayInsets(
    val left: Int = 0,
    val top: Int = 0,
    val right: Int = 0,
    val bottom: Int = 0,
)

/**
 * Clamps an overlay's top-left `(x, y)` inside the usable display area after subtracting
 * system-bar and cutout [insets]. If the view exceeds the safe span on an axis, pins it to the
 * leading/top safe edge (`minX`/`minY`).
 */
internal fun clampOverlayPosition(
    x: Int,
    y: Int,
    viewWidth: Int,
    viewHeight: Int,
    screenWidth: Int,
    screenHeight: Int,
    insets: OverlayInsets = OverlayInsets(),
): Pair<Int, Int> {
    val minX = insets.left.coerceAtLeast(0)
    val minY = insets.top.coerceAtLeast(0)
    val maxX = (screenWidth - insets.right.coerceAtLeast(0) - viewWidth.coerceAtLeast(0)).coerceAtLeast(minX)
    val maxY = (screenHeight - insets.bottom.coerceAtLeast(0) - viewHeight.coerceAtLeast(0)).coerceAtLeast(minY)
    return Pair(
        x.coerceIn(minX, maxX),
        y.coerceIn(minY, maxY),
    )
}

/**
 * Base service for creating and managing floating overlay views on top of all apps.
 *
 * Uses TYPE_APPLICATION_OVERLAY which requires SYSTEM_ALERT_WINDOW permission.
 * Subclasses implement [createOverlayView] to provide their specific UI.
 *
 * Key lifecycle:
 * - onCreate: initializes WindowManager
 * - onStartCommand: creates and adds overlay view
 * - onDestroy: removes overlay view to prevent leaks
 *
 * @see JoystickOverlayService
 * @see FloatingWidgetService
 */
abstract class OverlayService : Service() {
    private val tag: String get() = this::class.java.simpleName

    companion object {
        val ACTION_OVERLAY_HIDE = AppConstants.ServiceConstants.ACTION_OVERLAY_HIDE
        val ACTION_OVERLAY_SHOW = AppConstants.ServiceConstants.ACTION_OVERLAY_SHOW
        private const val PRIVATE_FLAG_NO_MOVE_ANIMATION = 0x40
    }

    protected lateinit var windowManager: WindowManager
        private set

    protected var overlayView: View? = null

    protected var currentParams: WindowManager.LayoutParams? = null

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleContextWrapper.wrap(newBase))
    }

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        ensureOverlayCreated()
        if (showOverlayOnStart()) {
            showOverlay()
        } else {
            Log.d(tag, "Overlay view created but not shown (showOverlayOnStart=false)")
        }
        return START_STICKY
    }

    /**
     * Override to return false if the overlay should start hidden.
     * Callers can later use [showOverlay] / [toggleOverlay] to show it.
     */
    protected open fun showOverlayOnStart(): Boolean = true

    override fun onDestroy() {
        removeOverlayView()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val params = currentParams ?: return
        val view = overlayView ?: return
        if (!view.isAttachedToWindow) return
        // Re-clamp to the new screen dimensions so the overlay never ends up off-screen after rotation.
        updateOverlayPosition(params.x, params.y)
    }

    abstract fun createOverlayView(): View

    open fun getWindowManagerParams(view: View): WindowManager.LayoutParams =
        WindowManager
            .LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.CENTER_VERTICAL or Gravity.START
                x = 0
                y = 0
            }

    private fun clampPosition(
        x: Int,
        y: Int,
        width: Int,
        height: Int,
    ): Pair<Int, Int> {
        val (w, h) = screenSize()
        return clampOverlayPosition(
            x = x,
            y = y,
            viewWidth = width,
            viewHeight = height,
            screenWidth = w,
            screenHeight = h,
            insets = safeOverlayInsets(),
        )
    }

    // WindowManager#currentWindowMetrics requires API 30 — fall back to the deprecated
    // real-metrics query below that, same values.
    @Suppress("DEPRECATION")
    protected fun screenSize(): Pair<Int, Int> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.currentWindowMetrics.bounds
            Pair(bounds.width(), bounds.height())
        } else {
            val metrics = DisplayMetrics()
            windowManager.defaultDisplay.getRealMetrics(metrics)
            Pair(metrics.widthPixels, metrics.heightPixels)
        }

    /**
     * System-bar and cutout margins that the overlay must stay clear of on all edges, even while
     * a fullscreen game hides the status or navigation bars.
     */
    protected fun safeOverlayInsets(): OverlayInsets =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val insets =
                windowManager.currentWindowMetrics.windowInsets.getInsetsIgnoringVisibility(
                    WindowInsets.Type.statusBars() or
                        WindowInsets.Type.navigationBars() or
                        WindowInsets.Type.displayCutout(),
                )
            OverlayInsets(
                left = insets.left,
                top = insets.top,
                right = insets.right,
                bottom = insets.bottom,
            )
        } else {
            OverlayInsets(
                top = systemDimenPx("status_bar_height"),
                bottom = systemDimenPx("navigation_bar_height"),
            )
        }

    // API 28-29 has no WindowMetrics.windowInsets API; querying framework dimen names is the only fallback.
    @SuppressLint("InternalInsetResource", "DiscouragedApi")
    private fun systemDimenPx(name: String): Int {
        val resId = resources.getIdentifier(name, "dimen", "android")
        return if (resId > 0) resources.getDimensionPixelSize(resId) else 0
    }

    /**
     * Moves the overlay to [x], [y], clamped for the size it has now. Returns true only when that changed
     * its position.
     */
    protected fun updateOverlayPosition(
        x: Int,
        y: Int,
    ): Boolean {
        val view = overlayView ?: return false
        val params = currentParams ?: return false
        val (cx, cy) = clampPosition(x, y, view.width, view.height)
        if (cx == params.x && cy == params.y) return false
        params.x = cx
        params.y = cy
        // Not shown yet: addView reads the params.
        if (view.parent == null) return false
        return try {
            windowManager.updateViewLayout(view, params)
            true
        } catch (e: Exception) {
            Log.e(tag, "Failed to update overlay position", e)
            false
        }
    }

    /**
     * Uses physical display coordinates for top-anchored overlays so [clampPosition] enforces
     * [safeOverlayInsets] consistently across normal apps and immersive fullscreen games without
     * WindowManager double-offsetting or creating a drag dead zone.
     */
    private fun configureCoordinateSpace(params: WindowManager.LayoutParams) {
        if ((params.gravity and Gravity.VERTICAL_GRAVITY_MASK) != Gravity.TOP) return
        params.flags = params.flags or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        params.layoutInDisplayCutoutMode =
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            params.fitInsetsTypes = 0
        }
    }

    /**
     * By default Android slides a window to its new place, so an overlay that changes size and moves drifts
     * across the screen. Without the slide, newer versions also apply the size and the position together.
     */
    private fun disableMoveAnimation(params: WindowManager.LayoutParams) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            params.setCanPlayMoveAnimation(false)
            return
        }
        try {
            // No public API before 34. The platform keeps this field open to apps (UnsupportedAppUsage).
            val privateFlags = WindowManager.LayoutParams::class.java.getField("privateFlags")
            privateFlags.setInt(params, privateFlags.getInt(params) or PRIVATE_FLAG_NO_MOVE_ANIMATION)
        } catch (e: ReflectiveOperationException) {
            Log.w(tag, "Overlay moves stay animated on this device", e)
        }
    }

    /**
     * Creates the overlay view if this service was bound without [onStartCommand]
     * (BIND_AUTO_CREATE). Joystick starts hidden and is shown later from the widget eye/lock.
     */
    private fun ensureOverlayCreated() {
        if (overlayView != null) return
        try {
            val view = createOverlayView()
            val params = getWindowManagerParams(view).also(::configureCoordinateSpace).also(::disableMoveAnimation)
            overlayView = view
            currentParams = params
            Log.d(tag, "Overlay view created")
        } catch (e: Exception) {
            overlayView = null
            currentParams = null
            Log.e(tag, "Failed to create overlay view", e)
        }
    }

    fun showOverlay() {
        ensureOverlayCreated()
        val view = overlayView ?: return
        val params = currentParams ?: return

        try {
            if (!view.isAttachedToWindow) {
                windowManager.addView(view, params)
                Log.d(tag, "Overlay view shown")
            }
        } catch (e: Exception) {
            Log.e(tag, "Failed to show overlay view", e)
        }
    }

    fun hideOverlay() {
        val view = overlayView ?: return

        try {
            if (view.isAttachedToWindow) {
                windowManager.removeViewImmediate(view)
                Log.d(tag, "Overlay view hidden")
            }
        } catch (e: Exception) {
            Log.e(tag, "Failed to hide overlay view", e)
        }
    }

    private fun removeOverlayView() {
        val view = overlayView ?: return

        try {
            if (view.isAttachedToWindow) {
                windowManager.removeViewImmediate(view)
                Log.d(tag, "Overlay view removed from WindowManager")
            }
        } catch (e: Exception) {
            Log.e(tag, "Failed to remove overlay view from WindowManager", e)
        } finally {
            overlayView = null
            currentParams = null
        }
    }
}
