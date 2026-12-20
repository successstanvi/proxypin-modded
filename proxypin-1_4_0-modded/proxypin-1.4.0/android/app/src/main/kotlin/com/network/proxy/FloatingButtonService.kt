package com.network.proxy

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.net.VpnService
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.core.app.NotificationCompat
import com.network.proxy.plugin.VpnServicePlugin

/**
 * A free-floating on/off button that is drawn above every other app.
 *
 *  - drag it anywhere, it remembers its position
 *  - tap = same action as the big button inside the app (start / stop capture)
 *  - runs as a foreground service so Android keeps the whole app process alive in the background
 */
class FloatingButtonService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var windowManager: WindowManager? = null
    private var root: FrameLayout? = null
    private var icon: ImageView? = null
    private var params: WindowManager.LayoutParams? = null

    private val sizePx: Int by lazy { dp(52) }

    companion object {
        private const val TAG = "FloatingButton"

        const val ACTION_SHOW = "com.network.proxy.floating.SHOW"
        const val ACTION_HIDE = "com.network.proxy.floating.HIDE"
        const val ACTION_EXIT = "com.network.proxy.floating.EXIT"

        const val EXTRA_START_VPN = "com.network.proxy.floating.START_VPN"

        private const val CHANNEL_ID = "floating-button"
        private const val NOTIFICATION_ID = 9528

        private const val PREFS = "floating_button"
        private const val KEY_X = "x"
        private const val KEY_Y = "y"

        private const val COLOR_RUNNING = 0xFF1F8B4C.toInt()
        private const val COLOR_STOPPED = 0xFF546E7A.toInt()

        @Volatile
        var isShowing = false

        fun canDrawOverlays(context: Context): Boolean =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(context)

        fun show(context: Context) {
            val intent = Intent(context, FloatingButtonService::class.java).setAction(ACTION_SHOW)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun hide(context: Context) {
            context.startService(Intent(context, FloatingButtonService::class.java).setAction(ACTION_HIDE))
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_HIDE -> {
                removeButton()
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_EXIT -> {
                exitEverything()
                return START_NOT_STICKY
            }
        }

        // ACTION_SHOW, or a sticky restart after the system killed us (intent == null)
        startInForeground()
        if (!canDrawOverlays(this)) {
            Log.w(TAG, "overlay permission missing, nothing to draw")
            return START_STICKY
        }
        addButton()
        return START_STICKY
    }

    override fun onDestroy() {
        removeButton()
        super.onDestroy()
    }

    /** The user swiped the app out of the recent list: keep running. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        Log.i(TAG, "task removed, floating service keeps running")
    }

    // ------------------------------------------------------------------ button

    @SuppressLint("ClickableViewAccessibility")
    private fun addButton() {
        if (root != null) {
            refreshState(ProxyVpnService.isRunning)
            return
        }

        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        windowManager = wm

        val circle = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(COLOR_STOPPED)
            setStroke(dp(2), Color.argb(90, 255, 255, 255))
        }
        val image = ImageView(this).apply {
            val pad = dp(13)
            setPadding(pad, pad, pad, pad)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        val container = FrameLayout(this).apply {
            background = circle
            elevation = dp(6).toFloat()
            alpha = 0.92f
            addView(image, FrameLayout.LayoutParams(sizePx, sizePx))
            contentDescription = "ProxyPin on/off"
        }

        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        val lp = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            val prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val metrics = resources.displayMetrics
            x = prefs.getInt(KEY_X, metrics.widthPixels - sizePx - dp(12))
            y = prefs.getInt(KEY_Y, (metrics.heightPixels * 0.35f).toInt())
        }

        container.setOnTouchListener(DragListener(wm, lp))

        try {
            wm.addView(container, lp)
        } catch (e: Exception) {
            Log.e(TAG, "addView failed", e)
            return
        }

        root = container
        icon = image
        params = lp
        isShowing = true

        ProxyVpnService.stateListener = { running -> handler.post { refreshState(running) } }
        refreshState(ProxyVpnService.isRunning)
    }

    private fun removeButton() {
        ProxyVpnService.stateListener = null
        val view = root ?: run { isShowing = false; return }
        try {
            windowManager?.removeView(view)
        } catch (e: Exception) {
            Log.w(TAG, "removeView failed", e)
        }
        root = null
        icon = null
        params = null
        isShowing = false
    }

    private fun refreshState(running: Boolean) {
        (root?.background as? GradientDrawable)?.setColor(if (running) COLOR_RUNNING else COLOR_STOPPED)
        icon?.setImageResource(
            if (running) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
        )
    }

    /** Same effect as pressing the big start/stop button inside the app. */
    private fun onTap() {
        if (ProxyVpnService.isRunning) {
            // Stopping needs neither Flutter nor an Activity.
            startService(ProxyVpnService.stopVpnIntent(this))
            VpnServicePlugin.notifyDart("overlayState", false)
            return
        }

        val channel = VpnServicePlugin.channel
        val permissionGranted = VpnService.prepare(this) == null
        if (channel != null && permissionGranted) {
            // Let the Dart side run the exact same start code as the in-app button
            // (local IP, remote device, app filters ...).
            channel.invokeMethod("overlayToggle", null)
        } else {
            // App/engine is not up yet or the VPN permission dialog is needed: bring the app up.
            startActivity(
                Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra(EXTRA_START_VPN, true)
            )
        }
    }

    private inner class DragListener(
        private val wm: WindowManager,
        private val lp: WindowManager.LayoutParams
    ) : View.OnTouchListener {
        private val slop = ViewConfiguration.get(this@FloatingButtonService).scaledTouchSlop
        private var startX = 0
        private var startY = 0
        private var downRawX = 0f
        private var downRawY = 0f
        private var dragging = false

        override fun onTouch(v: View, event: MotionEvent): Boolean {
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = lp.x
                    startY = lp.y
                    downRawX = event.rawX
                    downRawY = event.rawY
                    dragging = false
                    v.alpha = 1f
                    return true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (!dragging && (kotlin.math.abs(dx) > slop || kotlin.math.abs(dy) > slop)) {
                        dragging = true
                    }
                    if (dragging) {
                        val m = resources.displayMetrics
                        lp.x = (startX + dx).toInt().coerceIn(0, (m.widthPixels - sizePx).coerceAtLeast(0))
                        lp.y = (startY + dy).toInt().coerceIn(0, (m.heightPixels - sizePx).coerceAtLeast(0))
                        try {
                            wm.updateViewLayout(v, lp)
                        } catch (_: Exception) {
                        }
                    }
                    return true
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.alpha = 0.92f
                    if (dragging) {
                        getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                            .putInt(KEY_X, lp.x).putInt(KEY_Y, lp.y).apply()
                    } else if (event.action == MotionEvent.ACTION_UP) {
                        onTap()
                    }
                    return true
                }
            }
            return false
        }
    }

    // ------------------------------------------------------------ foreground

    private fun startInForeground() {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "ProxyPin floating button", NotificationManager.IMPORTANCE_LOW)
            )
        }

        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val hide = PendingIntent.getService(
            this, 1, Intent(this, FloatingButtonService::class.java).setAction(ACTION_HIDE),
            PendingIntent.FLAG_IMMUTABLE
        )
        val exit = PendingIntent.getService(
            this, 2, Intent(this, FloatingButtonService::class.java).setAction(ACTION_EXIT),
            PendingIntent.FLAG_IMMUTABLE
        )

        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("ProxyPin is running in the background")
            .setContentText("Floating button is active. Tap to open the app.")
            .setContentIntent(open)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, "Hide button", hide)
            .addAction(0, "Exit ProxyPin", exit)
            .build()

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            Log.e(TAG, "startForeground failed", e)
        }
    }

    private fun stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
    }

    /** Notification action "Exit ProxyPin": stop capture, remove button, end the process. */
    private fun exitEverything() {
        if (ProxyVpnService.isRunning) {
            startService(ProxyVpnService.stopVpnIntent(this))
        }
        removeButton()
        stopForegroundCompat()
        stopSelf()
        // give the VPN service a moment to tear down its interface, then end the process
        handler.postDelayed({ android.os.Process.killProcess(android.os.Process.myPid()) }, 600)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
