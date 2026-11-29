package ai.androidclaw.runtime.control

import ai.androidclaw.app.MainActivity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.IBinder
import android.util.DisplayMetrics
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.core.app.NotificationCompat

/**
 * Foreground service that hosts a floating chat bubble overlay.
 * The bubble stays visible on top of all apps.
 * Tap to expand a mini chat panel; drag to reposition.
 */
class FloatingChatService : Service() {

    private lateinit var windowManager: WindowManager
    private var bubbleView: View? = null
    private var panelView: View? = null
    private var isPanelVisible = false

    companion object {
        private const val TAG = "FloatingChat"
        private const val CHANNEL_ID = "androidclaw_floating"
        private const val NOTIFICATION_ID = 9001

        fun start(context: Context) {
            val intent = Intent(context, FloatingChatService::class.java)
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, FloatingChatService::class.java)
            context.stopService(intent)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        startForeground(NOTIFICATION_ID, buildNotification())
        addBubble()
    }

    override fun onDestroy() {
        super.onDestroy()
        bubbleView?.let { windowManager.removeView(it) }
        panelView?.let { windowManager.removeView(it) }
    }

    // ── Bubble ────────────────────────────────────────────────────────────────

    private fun addBubble() {
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 300
        }

        val bubble = FloatingBubbleView(this).apply {
            onTap = { togglePanel() }
            onDrag = { dx, dy ->
                params.x += dx.toInt()
                params.y += dy.toInt()
                windowManager.updateViewLayout(this, params)
            }
        }
        bubbleView = bubble
        windowManager.addView(bubble, params)
        
        FloatingChatBridge.statusListener = { status ->
            bubble.statusText = status
            if (status != null) {
                if (isPanelVisible) hidePanel() // Auto-hide when task starts
                params.flags = params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            } else {
                params.flags = params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
            }
            windowManager.updateViewLayout(bubble, params)
        }
    }

    // ── Chat panel ────────────────────────────────────────────────────────────

    private fun togglePanel() {
        if (isPanelVisible) {
            hidePanel()
        } else {
            showPanel()
        }
    }

    private fun showPanel() {
        if (panelView != null) return
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        windowManager.defaultDisplay.getMetrics(metrics)

        val params = WindowManager.LayoutParams(
            (metrics.widthPixels * 0.85f).toInt(),
            (metrics.heightPixels * 0.6f).toInt(),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = 80
        }

        val panel = FloatingChatPanelView(this).apply {
            onClose = { hidePanel() }
            onOpenMain = {
                hidePanel()
                val intent = Intent(context, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
                startActivity(intent)
            }
        }
        panelView = panel
        windowManager.addView(panel, params)
        isPanelVisible = true
    }

    private fun hidePanel() {
        panelView?.let {
            windowManager.removeView(it)
            panelView = null
        }
        isPanelVisible = false
    }

    // ── Notification ──────────────────────────────────────────────────────────

    private fun buildNotification(): Notification {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "AndroidClaw Floating Assistant",
                    NotificationManager.IMPORTANCE_LOW,
                ).apply { description = "Floating chat bubble overlay" },
            )
        }
        val tapIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_info_details)
            .setContentTitle("AndroidClaw Assistant")
            .setContentText("Floating assistant active. Tap to open.")
            .setContentIntent(tapIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }
}
