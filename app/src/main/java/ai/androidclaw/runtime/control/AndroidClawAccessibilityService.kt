package ai.androidclaw.runtime.control

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.util.DisplayMetrics
import android.util.Log
import android.view.Display
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.Executors
import kotlin.coroutines.resume

class AndroidClawAccessibilityService : AccessibilityService() {

    companion object {
        private const val TAG = "AClawA11y"
        private val _instance = MutableStateFlow<AndroidClawAccessibilityService?>(null)
        val instance: StateFlow<AndroidClawAccessibilityService?> = _instance.asStateFlow()

        /** Returns true if the accessibility service is currently connected. */
        fun isConnected(): Boolean = _instance.value != null
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        _instance.value = this
        val info = serviceInfo ?: AccessibilityServiceInfo()
        info.eventTypes = AccessibilityEvent.TYPES_ALL_MASK
        info.feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
        info.flags = AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or
            AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
            AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
        info.notificationTimeout = 100
        serviceInfo = info
        Log.i(TAG, "AccessibilityService connected")
    }

    override fun onInterrupt() {
        Log.w(TAG, "AccessibilityService interrupted")
    }

    override fun onDestroy() {
        super.onDestroy()
        _instance.value = null
        Log.i(TAG, "AccessibilityService disconnected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Events received but not needed for our command-driven approach
    }

    // ── Screen reading ────────────────────────────────────────────────────────

    /**
     * Returns a text description of all visible UI elements on screen,
     * structured for the AI to understand what it can interact with.
     */
    fun readScreen(): String {
        val root = rootInActiveWindow ?: return "Screen is empty or inaccessible."
        val sb = StringBuilder()
        sb.appendLine("=== SCREEN CONTENT ===")
        sb.appendLine("Package: ${root.packageName}")
        appendNodeInfo(root, sb, depth = 0)
        root.recycle()
        return sb.toString().take(4000) // limit to avoid overwhelming the AI
    }

    private fun appendNodeInfo(node: AccessibilityNodeInfo, sb: StringBuilder, depth: Int) {
        if (depth > 12) return
        val indent = "  ".repeat(depth)
        val text = node.text?.toString().orEmpty()
        val desc = node.contentDescription?.toString().orEmpty()
        val className = node.className?.toString()?.substringAfterLast('.').orEmpty()
        val isClickable = node.isClickable
        val isEditable = node.isEditable
        val isFocused = node.isFocused

        val label = when {
            text.isNotBlank() && desc.isNotBlank() -> "\"$text\" [$desc]"
            text.isNotBlank() -> "\"$text\""
            desc.isNotBlank() -> "[$desc]"
            else -> "<$className>"
        }

        val attrs = buildList {
            if (isClickable) add("clickable")
            if (isEditable) add("editable")
            if (isFocused) add("focused")
        }.joinToString(", ")

        // Include screen coordinates for clickable/editable elements so AI can tap by coordinates
        val coordStr = if (isClickable || isEditable) {
            val bounds = Rect()
            node.getBoundsInScreen(bounds)
            if (!bounds.isEmpty) " @[${bounds.centerX()},${bounds.centerY()}]" else ""
        } else ""

        if (text.isNotBlank() || desc.isNotBlank() || isClickable || isEditable) {
            sb.appendLine("$indent$label${if (attrs.isNotBlank()) " ($attrs)" else ""}$coordStr")
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            appendNodeInfo(child, sb, depth + 1)
            child.recycle()
        }
    }

    // ── Element finding ───────────────────────────────────────────────────────

    /** Finds a node by visible text (case-insensitive, partial match). */
    fun findNodeByText(text: String): AccessibilityNodeInfo? {
        val root = rootInActiveWindow ?: return null
        return findNodeByTextRecursive(root, text)
    }

    private fun findNodeByTextRecursive(
        node: AccessibilityNodeInfo,
        text: String,
    ): AccessibilityNodeInfo? {
        val nodeText = node.text?.toString().orEmpty()
        val nodeDesc = node.contentDescription?.toString().orEmpty()
        if (nodeText.contains(text, ignoreCase = true) ||
            nodeDesc.contains(text, ignoreCase = true)
        ) {
            return node
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val result = findNodeByTextRecursive(child, text)
            if (result != null) {
                if (result !== child) child.recycle()
                return result
            }
            child.recycle()
        }
        return null
    }

    /** Finds the first editable (input) field. */
    fun findEditableNode(): AccessibilityNodeInfo? {
        val root = rootInActiveWindow ?: return null
        return findEditableNodeRecursive(root)
    }

    private fun findEditableNodeRecursive(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isEditable) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val result = findEditableNodeRecursive(child)
            if (result != null) {
                if (result !== child) child.recycle()
                return result
            }
            child.recycle()
        }
        return null
    }

    // ── Actions ───────────────────────────────────────────────────────────────

    /**
     * Taps a UI element that contains the given text or content description.
     *
     * Strategy (generic — works for list rows, WhatsApp chats, etc.):
     *  1. Find the node that contains the text.
     *  2. If that node is itself clickable → click it directly.
     *  3. Otherwise walk UP the tree to find the nearest clickable ancestor
     *     (e.g. the RecyclerView row / FrameLayout that wraps the name label).
     *  4. If still nothing clickable found → tap at the node's screen-center
     *     coordinates using a real gesture (simulates a finger tap).
     */
    fun tapByText(text: String): Boolean {
        val node = findNodeByText(text) ?: run {
            Log.w(TAG, "tapByText: no node found for '$text'")
            return false
        }

        // Strategy 1: the matched node is itself clickable
        if (node.isClickable) {
            val result = node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            Log.d(TAG, "tapByText: clicked node directly for '$text', result=$result")
            node.recycle()
            return result
        }

        // Strategy 2: walk up to the nearest clickable ancestor
        val clickableAncestor = findClickableAncestor(node)
        if (clickableAncestor != null) {
            val result = clickableAncestor.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            Log.d(TAG, "tapByText: clicked ancestor for '$text', result=$result")
            clickableAncestor.recycle()
            node.recycle()
            return result
        }

        // Strategy 3: gesture tap at the node's centre on-screen (real touch event)
        val bounds = Rect()
        node.getBoundsInScreen(bounds)
        node.recycle()
        if (bounds.isEmpty) {
            Log.w(TAG, "tapByText: node has empty bounds for '$text'")
            return false
        }
        val cx = bounds.exactCenterX()
        val cy = bounds.exactCenterY()
        Log.d(TAG, "tapByText: gesture tap at ($cx,$cy) for '$text'")
        return tapAt(cx, cy)
    }

    /**
     * Walks up the accessibility tree from [node] to find the nearest
     * ancestor that has [AccessibilityNodeInfo.isClickable] == true.
     * Returns null (and does NOT recycle [node]) if none found.
     */
    private fun findClickableAncestor(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var current: AccessibilityNodeInfo? = node.parent
        var depth = 0
        while (current != null && depth < 10) {
            if (current.isClickable) return current
            val next = current.parent
            current.recycle()
            current = next
            depth++
        }
        current?.recycle()
        return null
    }

    /** Taps at specific screen coordinates. */
    fun tapAt(x: Float, y: Float): Boolean {
        val path = Path().apply { moveTo(x, y); lineTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0, 100)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        var result = false
        dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription) { result = true }
        }, null)
        Thread.sleep(200)
        return result
    }

    /** Long-presses at coordinates (500 ms hold). */
    fun longPressAt(x: Float, y: Float): Boolean {
        val path = Path().apply { moveTo(x, y); lineTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0, 500)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        var result = false
        dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription) { result = true }
        }, null)
        Thread.sleep(600)
        return result
    }

    /**
     * Swipes in [direction] starting from a given [x]/[y] point.
     * Used when MAI-UI provides a swipe with a coordinate anchor.
     */
    fun swipeAt(x: Float, y: Float, direction: String): Boolean {
        val (_, screenH) = getScreenSize()
        val dx = when (direction.lowercase()) {
            "left" -> -400f; "right" -> 400f; else -> 0f
        }
        val dy = when (direction.lowercase()) {
            "up" -> -400f; "down" -> 400f; else -> 0f
        }
        val path = Path().apply { moveTo(x, y); lineTo(x + dx, y + dy) }
        val stroke = GestureDescription.StrokeDescription(path, 0, 300)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        var result = false
        dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription) { result = true }
        }, null)
        Thread.sleep(400)
        return result
    }

    /**
     * Full-screen swipe in [direction]. Used when MAI-UI swipes without a coordinate.
     */
    fun swipe(direction: String): Boolean {
        val (w, h) = getScreenSize()
        val cx = w / 2f; val cy = h / 2f
        return swipeAt(cx, cy, direction)
    }

    /** Drags from one screen coordinate to another with a slow, deliberate motion for complex pickers. */
    fun dragGesture(startX: Float, startY: Float, endX: Float, endY: Float, durationMs: Long = 1200): Boolean {
        val path = Path().apply { moveTo(startX, startY); lineTo(endX, endY) }
        val stroke = GestureDescription.StrokeDescription(path, 0, durationMs)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        var result = false
        dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription) { result = true }
        }, null)
        Thread.sleep(durationMs + 200)
        return result
    }

    /** Double-taps at specific screen coordinates. */
    fun doubleTapAt(x: Float, y: Float): Boolean {
        tapAt(x, y)
        Thread.sleep(80)
        return tapAt(x, y)
    }

    /**
     * Sends an Android global key event.
     * e.g. KEYCODE_VOLUME_UP = 24, KEYCODE_BACK = 4, KEYCODE_HOME = 3
     */
    fun sendKeyEvent(keyCode: Int): Boolean {
        return when (keyCode) {
            android.view.KeyEvent.KEYCODE_BACK -> performGlobalAction(GLOBAL_ACTION_BACK)
            android.view.KeyEvent.KEYCODE_HOME -> performGlobalAction(GLOBAL_ACTION_HOME)
            android.view.KeyEvent.KEYCODE_APP_SWITCH -> performGlobalAction(GLOBAL_ACTION_RECENTS)
            else -> {
                Log.w(TAG, "sendKeyEvent: unsupported keyCode=$keyCode")
                false
            }
        }
    }

    /** Presses the IME Enter / Done key on the focused field. */
    fun pressEnter(): Boolean {
        // Try AccessibilityNodeInfo action first on the editable node
        val node = findEditableNode()
        if (node != null) {
            val args = Bundle().apply {
                putInt(
                    "action_argument_ime_action_code_int",
                    android.view.inputmethod.EditorInfo.IME_ACTION_DONE,
                )
            }
            val result = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            node.recycle()
            if (result) return true
        }
        // Fallback: press Enter via gesture on the keyboard area
        val (w, h) = getScreenSize()
        // Enter key is typically bottom-right of keyboard
        return tapAt(w * 0.92f, h * 0.93f)
    }

    /**
     * Types text into the focused / first editable field.
     * Falls back to finding the editable node and focusing it automatically.
     */
    fun typeText(text: String): Boolean {
        // First try an already-focused editable node
        var node = findEditableNode()
        if (node == null) {
            Log.w(TAG, "typeText: no editable node found, cannot type")
            return false
        }
        // Ensure the node has focus
        node.performAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS)
        node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putString(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        val result = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        node.recycle()
        Log.d(TAG, "typeText: result=$result for text='$text'")
        return result
    }

    /** Scrolls a scrollable container up or down. */
    fun scroll(direction: ScrollDirection): Boolean {
        val root = rootInActiveWindow ?: return false
        val scrollable = findScrollableNode(root)
        val action = when (direction) {
            ScrollDirection.Down -> AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
            ScrollDirection.Up -> AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        }
        val result = scrollable?.performAction(action) ?: false
        scrollable?.recycle()
        root.recycle()
        return result
    }

    private fun findScrollableNode(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isScrollable) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val result = findScrollableNode(child)
            if (result != null) {
                if (result !== child) child.recycle()
                return result
            }
            child.recycle()
        }
        return null
    }

    /** Clears text from the focused editable field. */
    fun clearText(): Boolean {
        val node = findEditableNode() ?: return false
        val args = Bundle().apply {
            putString(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "")
        }
        val result = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        node.recycle()
        return result
    }

    /** Presses the Android Back button. */
    fun pressBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)

    /** Goes to the Android Home screen. */
    fun pressHome(): Boolean = performGlobalAction(GLOBAL_ACTION_HOME)

    /** Opens the Recents / App Switcher screen. */
    fun pressRecents(): Boolean = performGlobalAction(GLOBAL_ACTION_RECENTS)

    /** Opens the notification shade. */
    fun openNotifications(): Boolean = performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)

    /**
     * Takes a screenshot of the current screen.
     * Requires API 30+. Returns null on older devices or on failure.
     *
     * Must be called from a coroutine (uses suspendCancellableCoroutine internally).
     */
    @Suppress("DEPRECATION")
    suspend fun takeScreenshotNow(): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            Log.w(TAG, "takeScreenshot requires API 30+")
            return null
        }
        return suspendCancellableCoroutine { cont ->
            val executor = Executors.newSingleThreadExecutor()
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                executor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(screenshotResult: ScreenshotResult) {
                        val hardware = screenshotResult.hardwareBuffer
                        val bitmap = Bitmap.wrapHardwareBuffer(hardware, null)
                            ?.copy(Bitmap.Config.ARGB_8888, false)
                        hardware.close()
                        cont.resume(bitmap)
                        executor.shutdown()
                    }
                    override fun onFailure(errorCode: Int) {
                        Log.e(TAG, "takeScreenshot failed with code $errorCode")
                        cont.resume(null)
                        executor.shutdown()
                    }
                },
            )
        }
    }

    /** Returns the current screen width and height in pixels. */
    fun getScreenSize(): Pair<Int, Int> {
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            Pair(bounds.width(), bounds.height())
        } else {
            @Suppress("DEPRECATION")
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(metrics)
            Pair(metrics.widthPixels, metrics.heightPixels)
        }
    }

    /**
     * Launches an app by its package name.
     * Uses the package manager to find the launch intent.
     */
    fun launchApp(packageName: String): Boolean {
        return try {
            val intent = packageManager.getLaunchIntentForPackage(packageName)
                ?: return false
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(intent)
            true
        } catch (e: Exception) {
            Log.e(TAG, "launchApp failed for $packageName", e)
            false
        }
    }

    /**
     * Finds the package name of an installed app by its display name.
     * E.g. "YouTube" → "com.google.android.youtube"
     */
    fun findPackageByName(appName: String): String? {
        val pm = packageManager
        val intent = Intent(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) }
        val apps = pm.queryIntentActivities(intent, 0)
        return apps.firstOrNull { info ->
            val label = pm.getApplicationLabel(info.activityInfo.applicationInfo).toString()
            label.contains(appName, ignoreCase = true)
        }?.activityInfo?.packageName
    }

    /** Gets the bounds of a UI element found by text. */
    fun getElementBounds(text: String): Rect? {
        val node = findNodeByText(text) ?: return null
        val rect = Rect()
        node.getBoundsInScreen(rect)
        node.recycle()
        return rect
    }
}

enum class ScrollDirection { Up, Down }
