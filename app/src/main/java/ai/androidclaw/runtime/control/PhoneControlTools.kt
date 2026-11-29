package ai.androidclaw.runtime.control

import ai.androidclaw.runtime.tools.ToolArgumentSpec
import ai.androidclaw.runtime.tools.ToolDescriptor
import ai.androidclaw.runtime.tools.ToolExecutionResult
import ai.androidclaw.runtime.tools.ToolRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * Phone-control tool entries registered into the ToolRegistry.
 *
 * All tools interact with [AndroidClawAccessibilityService] which must be
 * enabled in Settings → Accessibility before phone control works.
 */
fun phoneControlToolEntries(): List<ToolRegistry.Entry> = listOf(

    // ── read_screen ─────────────────────────────────────────────────────────
    ToolRegistry.Entry(
        descriptor = ToolDescriptor(
            name = "read_screen",
            description = "Reads all visible UI elements on the current screen and returns a " +
                "text description of every button, label, and input field. " +
                "Call this before tapping to find the right element names.",
            arguments = emptyList(),
        ),
        handler = { _, _ ->
            val service = AndroidClawAccessibilityService.instance.value
                ?: return@Entry ToolExecutionResult.failure(
                    summary = "Accessibility service not connected. Enable AndroidClaw in " +
                        "Settings → Accessibility → Installed Services → AndroidClaw.",
                    errorCode = "ACCESSIBILITY_NOT_CONNECTED",
                    payload = buildJsonObject { put("errorCode", "ACCESSIBILITY_NOT_CONNECTED") },
                )
            val screen = withContext(Dispatchers.Main) { service.readScreen() }
            ToolExecutionResult.success(
                summary = "Screen read successfully.",
                payload = buildJsonObject { put("screen", screen) },
            )
        },
    ),

    // ── open_app ────────────────────────────────────────────────────────────
    ToolRegistry.Entry(
        descriptor = ToolDescriptor(
            name = "open_app",
            description = "Opens an installed app by its display name (e.g. 'YouTube', " +
                "'WhatsApp', 'Chrome'). Use list_installed_apps if unsure of the exact name.",
            arguments = listOf(
                ToolArgumentSpec(name = "app_name", description = "Display name of the app.", required = true),
            ),
        ),
        handler = { _, args ->
            val appName = args["app_name"]?.jsonPrimitive?.content
                ?: return@Entry ToolExecutionResult.failure(
                    summary = "app_name is required.",
                    errorCode = "MISSING_ARG",
                    payload = buildJsonObject { put("errorCode", "MISSING_ARG") },
                )
            val service = AndroidClawAccessibilityService.instance.value
                ?: return@Entry ToolExecutionResult.failure(
                    summary = "Accessibility service not connected.",
                    errorCode = "ACCESSIBILITY_NOT_CONNECTED",
                    payload = buildJsonObject { put("errorCode", "ACCESSIBILITY_NOT_CONNECTED") },
                )
            val packageName = withContext(Dispatchers.Main) { service.findPackageByName(appName) }
                ?: return@Entry ToolExecutionResult.failure(
                    summary = "No installed app named '$appName'. Try list_installed_apps.",
                    errorCode = "APP_NOT_FOUND",
                    payload = buildJsonObject {
                        put("errorCode", "APP_NOT_FOUND")
                        put("app_name", appName)
                    },
                )
            val success = withContext(Dispatchers.Main) { service.launchApp(packageName) }
            if (success) {
                delay(1500) // give the app time to launch
                ToolExecutionResult.success(
                    summary = "Opened $appName.",
                    payload = buildJsonObject {
                        put("opened_app", appName)
                        put("package", packageName)
                    },
                )
            } else {
                ToolExecutionResult.failure(
                    summary = "Failed to open $appName.",
                    errorCode = "LAUNCH_FAILED",
                    payload = buildJsonObject {
                        put("errorCode", "LAUNCH_FAILED")
                        put("app_name", appName)
                    },
                )
            }
        },
    ),

    // ── tap_element ─────────────────────────────────────────────────────────
    ToolRegistry.Entry(
        descriptor = ToolDescriptor(
            name = "tap_element",
            description = "Taps a UI element by its visible text or accessibility label. " +
                "Call read_screen first to see available element names.",
            arguments = listOf(
                ToolArgumentSpec(name = "text", description = "Visible text or label of the element to tap.", required = true),
            ),
        ),
        handler = { _, args ->
            val text = args["text"]?.jsonPrimitive?.content
                ?: return@Entry ToolExecutionResult.failure(
                    summary = "text is required.",
                    errorCode = "MISSING_ARG",
                    payload = buildJsonObject { put("errorCode", "MISSING_ARG") },
                )
            val service = AndroidClawAccessibilityService.instance.value
                ?: return@Entry ToolExecutionResult.failure(
                    summary = "Accessibility service not connected.",
                    errorCode = "ACCESSIBILITY_NOT_CONNECTED",
                    payload = buildJsonObject { put("errorCode", "ACCESSIBILITY_NOT_CONNECTED") },
                )
            val success = withContext(Dispatchers.Main) { service.tapByText(text) }
            delay(500)
            if (success) {
                ToolExecutionResult.success(
                    summary = "Tapped '$text'.",
                    payload = buildJsonObject { put("tapped", text) },
                )
            } else {
                ToolExecutionResult.failure(
                    summary = "Could not find a tappable element with text '$text'. Try read_screen.",
                    errorCode = "ELEMENT_NOT_FOUND",
                    payload = buildJsonObject {
                        put("errorCode", "ELEMENT_NOT_FOUND")
                        put("text", text)
                    },
                )
            }
        },
    ),

    // ── type_text ───────────────────────────────────────────────────────────
    ToolRegistry.Entry(
        descriptor = ToolDescriptor(
            name = "type_text",
            description = "Types text into the currently focused input field. " +
                "Tap the input field with tap_element first, then call type_text.",
            arguments = listOf(
                ToolArgumentSpec(name = "text", description = "Text to type into the focused field.", required = true),
            ),
        ),
        handler = { _, args ->
            val text = args["text"]?.jsonPrimitive?.content
                ?: return@Entry ToolExecutionResult.failure(
                    summary = "text is required.",
                    errorCode = "MISSING_ARG",
                    payload = buildJsonObject { put("errorCode", "MISSING_ARG") },
                )
            val service = AndroidClawAccessibilityService.instance.value
                ?: return@Entry ToolExecutionResult.failure(
                    summary = "Accessibility service not connected.",
                    errorCode = "ACCESSIBILITY_NOT_CONNECTED",
                    payload = buildJsonObject { put("errorCode", "ACCESSIBILITY_NOT_CONNECTED") },
                )
            val success = withContext(Dispatchers.Main) { service.typeText(text) }
            delay(300)
            if (success) {
                ToolExecutionResult.success(
                    summary = "Typed '$text'.",
                    payload = buildJsonObject { put("typed", text) },
                )
            } else {
                ToolExecutionResult.failure(
                    summary = "Could not type text. Focus an input field with tap_element first.",
                    errorCode = "TYPE_FAILED",
                    payload = buildJsonObject { put("errorCode", "TYPE_FAILED") },
                )
            }
        },
    ),

    // ── scroll ──────────────────────────────────────────────────────────────
    ToolRegistry.Entry(
        descriptor = ToolDescriptor(
            name = "scroll",
            description = "Scrolls the current screen. direction: 'up' or 'down'.",
            arguments = listOf(
                ToolArgumentSpec(name = "direction", description = "'up' or 'down'.", required = true),
            ),
        ),
        handler = { _, args ->
            val dir = args["direction"]?.jsonPrimitive?.content?.lowercase()
                ?: return@Entry ToolExecutionResult.failure(
                    summary = "direction is required ('up' or 'down').",
                    errorCode = "MISSING_ARG",
                    payload = buildJsonObject { put("errorCode", "MISSING_ARG") },
                )
            val service = AndroidClawAccessibilityService.instance.value
                ?: return@Entry ToolExecutionResult.failure(
                    summary = "Accessibility service not connected.",
                    errorCode = "ACCESSIBILITY_NOT_CONNECTED",
                    payload = buildJsonObject { put("errorCode", "ACCESSIBILITY_NOT_CONNECTED") },
                )
            val direction = when (dir) {
                "up" -> ScrollDirection.Up
                "down" -> ScrollDirection.Down
                else -> return@Entry ToolExecutionResult.failure(
                    summary = "direction must be 'up' or 'down', got '$dir'.",
                    errorCode = "INVALID_ARG",
                    payload = buildJsonObject { put("errorCode", "INVALID_ARG") },
                )
            }
            val success = withContext(Dispatchers.Main) { service.scroll(direction) }
            delay(400)
            if (success) {
                ToolExecutionResult.success(
                    summary = "Scrolled $dir.",
                    payload = buildJsonObject { put("direction", dir) },
                )
            } else {
                ToolExecutionResult.failure(
                    summary = "Scroll failed — no scrollable area found.",
                    errorCode = "SCROLL_FAILED",
                    payload = buildJsonObject { put("errorCode", "SCROLL_FAILED") },
                )
            }
        },
    ),

    // ── go_back ─────────────────────────────────────────────────────────────
    ToolRegistry.Entry(
        descriptor = ToolDescriptor(
            name = "go_back",
            description = "Presses the Android back button.",
            arguments = emptyList(),
        ),
        handler = { _, _ ->
            val service = AndroidClawAccessibilityService.instance.value
                ?: return@Entry ToolExecutionResult.failure(
                    summary = "Accessibility service not connected.",
                    errorCode = "ACCESSIBILITY_NOT_CONNECTED",
                    payload = buildJsonObject { put("errorCode", "ACCESSIBILITY_NOT_CONNECTED") },
                )
            withContext(Dispatchers.Main) { service.pressBack() }
            delay(400)
            ToolExecutionResult.success(
                summary = "Pressed back.",
                payload = buildJsonObject { put("action", "back") },
            )
        },
    ),

    // ── go_home ─────────────────────────────────────────────────────────────
    ToolRegistry.Entry(
        descriptor = ToolDescriptor(
            name = "go_home",
            description = "Goes to the Android home screen.",
            arguments = emptyList(),
        ),
        handler = { _, _ ->
            val service = AndroidClawAccessibilityService.instance.value
                ?: return@Entry ToolExecutionResult.failure(
                    summary = "Accessibility service not connected.",
                    errorCode = "ACCESSIBILITY_NOT_CONNECTED",
                    payload = buildJsonObject { put("errorCode", "ACCESSIBILITY_NOT_CONNECTED") },
                )
            withContext(Dispatchers.Main) { service.pressHome() }
            delay(500)
            ToolExecutionResult.success(
                summary = "Went to home screen.",
                payload = buildJsonObject { put("action", "home") },
            )
        },
    ),

    // ── wait ────────────────────────────────────────────────────────────────
    ToolRegistry.Entry(
        descriptor = ToolDescriptor(
            name = "wait",
            description = "Waits for N seconds. Use after opening an app or tapping " +
                "something that takes time to load before reading the screen again.",
            arguments = listOf(
                ToolArgumentSpec(name = "seconds", description = "Seconds to wait (1–10).", required = true),
            ),
        ),
        handler = { _, args ->
            val secs = args["seconds"]?.jsonPrimitive?.content?.toIntOrNull()?.coerceIn(1, 10) ?: 2
            delay(secs * 1000L)
            ToolExecutionResult.success(
                summary = "Waited $secs second(s).",
                payload = buildJsonObject { put("waited_seconds", JsonPrimitive(secs)) },
            )
        },
    ),

    // ── list_installed_apps ─────────────────────────────────────────────────
    ToolRegistry.Entry(
        descriptor = ToolDescriptor(
            name = "list_installed_apps",
            description = "Lists all installed apps with their display names. " +
                "Use this when you're not sure of an app's exact name before calling open_app.",
            arguments = emptyList(),
        ),
        handler = { _, _ ->
            val service = AndroidClawAccessibilityService.instance.value
                ?: return@Entry ToolExecutionResult.failure(
                    summary = "Accessibility service not connected.",
                    errorCode = "ACCESSIBILITY_NOT_CONNECTED",
                    payload = buildJsonObject { put("errorCode", "ACCESSIBILITY_NOT_CONNECTED") },
                )
            val apps = withContext(Dispatchers.Main) {
                val pm = service.packageManager
                val intent = android.content.Intent(android.content.Intent.ACTION_MAIN).apply {
                    addCategory(android.content.Intent.CATEGORY_LAUNCHER)
                }
                pm.queryIntentActivities(intent, 0)
                    .map { info ->
                        pm.getApplicationLabel(info.activityInfo.applicationInfo).toString()
                    }
                    .sorted()
                    .joinToString("\n")
            }
            ToolExecutionResult.success(
                summary = "Listed installed apps.",
                payload = buildJsonObject { put("apps", apps) },
            )
        },
    ),

    // ── tap_at_coordinates ──────────────────────────────────────────────────
    ToolRegistry.Entry(
        descriptor = ToolDescriptor(
            name = "tap_at_coordinates",
            description = "Taps the screen at exact pixel coordinates (x, y). " +
                "Use this when tap_element fails because the element is not directly clickable " +
                "(e.g. tapping a list row whose child has the text but the row itself is the clickable area). " +
                "Get coordinates from read_screen output which shows [cx,cy] for each element.",
            arguments = listOf(
                ToolArgumentSpec(name = "x", description = "Horizontal pixel coordinate.", required = true),
                ToolArgumentSpec(name = "y", description = "Vertical pixel coordinate.", required = true),
            ),
        ),
        handler = { _, args ->
            val service = AndroidClawAccessibilityService.instance.value
                ?: return@Entry ToolExecutionResult.failure(
                    summary = "Accessibility service not connected.",
                    errorCode = "ACCESSIBILITY_NOT_CONNECTED",
                    payload = buildJsonObject { put("errorCode", "ACCESSIBILITY_NOT_CONNECTED") },
                )
            val x = args["x"]?.jsonPrimitive?.content?.toFloatOrNull()
                ?: return@Entry ToolExecutionResult.failure(
                    summary = "x coordinate is required.",
                    errorCode = "MISSING_ARG",
                    payload = buildJsonObject { put("errorCode", "MISSING_ARG") },
                )
            val y = args["y"]?.jsonPrimitive?.content?.toFloatOrNull()
                ?: return@Entry ToolExecutionResult.failure(
                    summary = "y coordinate is required.",
                    errorCode = "MISSING_ARG",
                    payload = buildJsonObject { put("errorCode", "MISSING_ARG") },
                )
            val success = withContext(Dispatchers.Main) { service.tapAt(x, y) }
            delay(400)
            if (success) {
                ToolExecutionResult.success(
                    summary = "Tapped at ($x, $y).",
                    payload = buildJsonObject { put("x", JsonPrimitive(x)); put("y", JsonPrimitive(y)) },
                )
            } else {
                ToolExecutionResult.failure(
                    summary = "Gesture tap at ($x, $y) failed.",
                    errorCode = "TAP_FAILED",
                    payload = buildJsonObject { put("errorCode", "TAP_FAILED") },
                )
            }
        },
    ),

    // ── focus_input ─────────────────────────────────────────────────────────
    ToolRegistry.Entry(
        descriptor = ToolDescriptor(
            name = "focus_input",
            description = "Finds and focuses the first available text input field on screen. " +
                "Call this before type_text if tapping an input field by name didn't work. " +
                "Useful for message boxes, search bars, and compose fields.",
            arguments = emptyList(),
        ),
        handler = { _, _ ->
            val service = AndroidClawAccessibilityService.instance.value
                ?: return@Entry ToolExecutionResult.failure(
                    summary = "Accessibility service not connected.",
                    errorCode = "ACCESSIBILITY_NOT_CONNECTED",
                    payload = buildJsonObject { put("errorCode", "ACCESSIBILITY_NOT_CONNECTED") },
                )
            val success = withContext(Dispatchers.Main) {
                val node = service.findEditableNode()
                if (node != null) {
                    node.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS)
                    node.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_FOCUS)
                    // Also tap the centre of the node to trigger keyboard
                    val bounds = android.graphics.Rect()
                    node.getBoundsInScreen(bounds)
                    node.recycle()
                    if (!bounds.isEmpty) {
                        service.tapAt(bounds.exactCenterX(), bounds.exactCenterY())
                    }
                    true
                } else {
                    false
                }
            }
            delay(500)
            if (success) {
                ToolExecutionResult.success(
                    summary = "Input field focused. You can now call type_text.",
                    payload = buildJsonObject { put("focused", true) },
                )
            } else {
                ToolExecutionResult.failure(
                    summary = "No input field found on screen. Try read_screen to see what's available.",
                    errorCode = "NO_INPUT_FIELD",
                    payload = buildJsonObject { put("errorCode", "NO_INPUT_FIELD") },
                )
            }
        },
    ),

    // ── vision_tap ──────────────────────────────────────────────────────────
    //
    // The primary interaction tool: uses MAI-UI-2B vision model to locate
    // any UI element from a screenshot and tap it at precise pixel coordinates.
    // This is how a human sees and taps — no accessibility tree parsing needed.
    //
    ToolRegistry.Entry(
        descriptor = ToolDescriptor(
            name = "vision_tap",
            description = "Takes a screenshot and uses the MAI-UI-2B vision model to locate and tap " +
                "a UI element described in natural language. This is the PREFERRED way to tap elements " +
                "because it sees the screen like a human, not just accessibility text. " +
                "Use this instead of tap_element when: the element name is visual/contextual " +
                "(e.g. 'the Bhawna chat row', 'the send button', 'the blue compose button'), " +
                "or when tap_element fails. " +
                "Describe what you see or want to click in plain English.",
            arguments = listOf(
                ToolArgumentSpec(
                    name = "instruction",
                    description = "Natural-language description of the element to tap. " +
                        "Be specific — e.g. 'Tap the chat row for Bhawna', 'Tap the Send button', " +
                        "'Tap the search bar at the top', 'Tap the floating compose button'.",
                    required = true,
                ),
                ToolArgumentSpec(
                    name = "mai_ui_url",
                    description = "Optional: base URL of the MAI-UI LM Studio server. " +
                        "Defaults to http://10.110.0.116:1234",
                    required = false,
                ),
            ),
        ),
        handler = { _, args ->
            val service = AndroidClawAccessibilityService.instance.value
                ?: return@Entry ToolExecutionResult.failure(
                    summary = "Accessibility service not connected.",
                    errorCode = "ACCESSIBILITY_NOT_CONNECTED",
                    payload = buildJsonObject { put("errorCode", "ACCESSIBILITY_NOT_CONNECTED") },
                )

            val instruction = args["instruction"]?.jsonPrimitive?.content
                ?: return@Entry ToolExecutionResult.failure(
                    summary = "instruction is required.",
                    errorCode = "MISSING_ARG",
                    payload = buildJsonObject { put("errorCode", "MISSING_ARG") },
                )

            val maiUiUrl = args["mai_ui_url"]?.jsonPrimitive?.content?.trimEnd('/')
                ?: "http://10.110.0.116:1234"

            // 1. Take screenshot
            val screenshot = withContext(Dispatchers.Main) { service.takeScreenshotNow() }
                ?: return@Entry ToolExecutionResult.failure(
                    summary = "Could not take screenshot. Android 11+ required for screenshot API.",
                    errorCode = "SCREENSHOT_FAILED",
                    payload = buildJsonObject { put("errorCode", "SCREENSHOT_FAILED") },
                )

            // 2. Ask MAI-UI to ground the instruction on the screenshot
            val groundingService = MaiUiGroundingService(baseUrl = maiUiUrl)
            val result = groundingService.ground(screenshot, instruction)
                ?: return@Entry ToolExecutionResult.failure(
                    summary = "MAI-UI could not locate '$instruction' on screen. " +
                        "Try describing the element differently or use read_screen first.",
                    errorCode = "GROUNDING_FAILED",
                    payload = buildJsonObject { put("errorCode", "GROUNDING_FAILED") },
                )

            // 3. Tap at the grounded pixel coordinates
            val tapped = withContext(Dispatchers.Main) {
                service.tapAt(result.pixelX.toFloat(), result.pixelY.toFloat())
            }
            delay(600)

            if (tapped) {
                ToolExecutionResult.success(
                    summary = "Tapped '$instruction' at screen position (${result.pixelX}, ${result.pixelY})." +
                        if (result.thinking != null) " Model reasoning: ${result.thinking}" else "",
                    payload = buildJsonObject {
                        put("instruction", instruction)
                        put("pixel_x", JsonPrimitive(result.pixelX))
                        put("pixel_y", JsonPrimitive(result.pixelY))
                        put("normalized_x", JsonPrimitive(result.normalizedX))
                        put("normalized_y", JsonPrimitive(result.normalizedY))
                        result.thinking?.let { put("thinking", it) }
                    },
                )
            } else {
                ToolExecutionResult.failure(
                    summary = "MAI-UI located '$instruction' at (${result.pixelX},${result.pixelY}) " +
                        "but gesture tap failed. Try tap_at_coordinates with x=${result.pixelX} y=${result.pixelY}.",
                    errorCode = "TAP_GESTURE_FAILED",
                    payload = buildJsonObject {
                        put("errorCode", "TAP_GESTURE_FAILED")
                        put("pixel_x", JsonPrimitive(result.pixelX))
                        put("pixel_y", JsonPrimitive(result.pixelY))
                    },
                )
            }
        },
    ),
)
