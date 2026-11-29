package ai.androidclaw.runtime.maiui

import ai.androidclaw.runtime.control.AndroidClawAccessibilityService
import android.graphics.Bitmap
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64
import java.util.concurrent.TimeUnit

// ── Event types for UI progress reporting ─────────────────────────────────────

sealed interface MaiUiTurnEvent {
    /** Model decided on an action — shown in chat as progress */
    data class ActionDecided(val action: String, val thinking: String?) : MaiUiTurnEvent
    /** Action was executed successfully */
    data class ActionExecuted(val summary: String) : MaiUiTurnEvent
    /** Streaming text from the model (for UI display) */
    data class TextDelta(val text: String) : MaiUiTurnEvent
    /** Task finished (either success or failure) */
    data class Completed(val status: String, val summary: String) : MaiUiTurnEvent
    /** Unrecoverable error */
    data class Failed(val reason: String) : MaiUiTurnEvent
}

// ── MAI-UI system prompt (from MAI-UI repo prompt.py) ────────────────────────

private val MAI_UI_SYSTEM_PROMPT = """
You are a GUI agent. You are given a task and your action history, with screenshots. You need to perform the next action to complete the task.

## Output Format
For each function call, return the thinking process in <thinking> </thinking> tags, and a json object with function name and arguments within <tool_call></tool_call> XML tags:
```
<thinking>
...
</thinking>
<tool_call>
{"name": "mobile_use", "arguments": <args-json-object>}
</tool_call>
```

## Action Space

{"action": "click", "coordinate": [x, y]}
{"action": "double_tap", "coordinate": [x, y]}
{"action": "long_press", "coordinate": [x, y]}
{"action": "type", "text": ""}
{"action": "swipe", "direction": "up or down or left or right", "coordinate": [x, y]}
{"action": "open", "text": "app_name"}
{"action": "drag", "start_coordinate": [x1, y1], "end_coordinate": [x2, y2]}
{"action": "scroll", "direction": "up or down", "coordinate": [x, y]}
{"action": "key_event", "key": "back or home or recents or enter"}
{"action": "system_button", "button": "button_name"}
{"action": "wait"}
{"action": "terminate", "status": "success or fail"}

## Note
- Write a small plan and finally summarize your next action (with its target element) in one sentence in <thinking></thinking> part.
- Coordinates are in range [0, 999] — they will be scaled to actual screen pixels.
- Use "open" action to launch apps as it is the fastest way.
- system_button / key_event options: back, home, recents, enter
- Use "drag" with a slow deliberate motion for clock pickers, sliders, and seek bars.
- Use "double_tap" for elements that require double-click activation.
- Use "scroll" to scroll lists up or down without swiping off-screen.""".trimIndent()

// ── History step ─────────────────────────────────────────────────────────────

private data class HistoryStep(
    val screenshotBase64: String,
    val thinking: String?,
    val actionJson: Map<String, Any>,
)

// ── Main runner ───────────────────────────────────────────────────────────────

/**
 * MAI-UI Navigation Agent Runner
 *
 * Replaces the NVIDIA NIM agent loop entirely. This runner:
 * 1. Takes a screenshot via AccessibilityService
 * 2. Sends it + task + history to MAI-UI-2B running on LM Studio
 * 3. Parses the model's action (click / type / swipe / open / system_button / wait / terminate)
 * 4. Executes the action
 * 5. Loops until the model calls "terminate" or max steps reached
 *
 * All progress is emitted as [MaiUiTurnEvent] for the UI to observe.
 */
class MaiUiAgentRunner(
    private val baseUrl: String = "http://10.110.0.116:1234",
    private val modelName: String = "mai-ui-2b",
    private val maxSteps: Int = 20,
    private val historyN: Int = 3,
    private val useOllamaOptions: Boolean = false,
    private val context: android.content.Context? = null,
    private val localModelProvider: ai.androidclaw.runtime.providers.LocalModelProvider? = null,
) {
    companion object {
        private const val TAG = "MaiUiRunner"
        private const val SCALE = 999.0
        private const val MAX_IMAGE_LONG_EDGE = 768
        private const val IMAGE_QUALITY = 55
    }

    /**
     * Canonical chat completions endpoint.
     * Strips any trailing /v1 the user may have added to the base URL
     * (since OpenAiCompatibleProvider stores it as …/v1) then appends
     * the full /v1/chat/completions path. This prevents double-/v1 errors.
     */
    private val chatCompletionsUrl: String =
        baseUrl.trimEnd('/').removeSuffix("/v1").let { "$it/v1/chat/completions" }

    private val json = Json { ignoreUnknownKeys = true }
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    /**
     * Run the full agentic loop for [task].
     * Emits [MaiUiTurnEvent] as the agent works through steps.
     */
    fun runTask(task: String): Flow<MaiUiTurnEvent> = flow {
        val service = AndroidClawAccessibilityService.instance.value
        if (service == null) {
            emit(MaiUiTurnEvent.Failed("Accessibility service not connected. Enable AndroidClaw in Settings → Accessibility."))
            return@flow
        }

        val history = mutableListOf<HistoryStep>()
        var stepCount = 0

        while (stepCount < maxSteps) {
            stepCount++
            Log.i(TAG, "=== Step $stepCount/$maxSteps ===")

            // On the very first step, go to the home screen so the model has a clean starting point
            if (stepCount == 1) {
                withContext(Dispatchers.Main) { service.pressHome() }
                delay(1000) // Wait for launcher to render
            }

            // 1. Take screenshot
            val t0 = System.currentTimeMillis()
            val screenshot = withContext(Dispatchers.Main) { service.takeScreenshotNow() }
            if (screenshot == null) {
                emit(MaiUiTurnEvent.Failed("Cannot take screenshot (Android 11+ required)."))
                return@flow
            }
            val tScreenshot = System.currentTimeMillis() - t0

            val t1 = System.currentTimeMillis()
            val (screenW, screenH) = withContext(Dispatchers.Main) { service.getScreenSize() }
            val maxEdge = maxOf(screenshot.width, screenshot.height)
            
            val isLocal = localModelProvider != null && context != null
            val targetMaxEdge = if (isLocal) MAX_IMAGE_LONG_EDGE else 1280
            val targetQuality = if (isLocal) IMAGE_QUALITY else 85

            val scaledScreenshot = if (maxEdge > targetMaxEdge) {
                val scale = targetMaxEdge.toDouble() / maxEdge
                Bitmap.createScaledBitmap(screenshot, (screenshot.width * scale).toInt(), (screenshot.height * scale).toInt(), true)
            } else {
                screenshot
            }
            val tScale = System.currentTimeMillis() - t1

            val t2 = System.currentTimeMillis()
            val screenshotBase64 = bitmapToBase64(scaledScreenshot, targetQuality)
            val tBase64 = System.currentTimeMillis() - t2

            emit(MaiUiTurnEvent.TextDelta("🤔 Thinking (step $stepCount)..."))

            val responseText = if (localModelProvider != null && context != null) {
                try {
                    val t3 = System.currentTimeMillis()
                    // Further scale down for on-device CPU execution (e.g. 448px)
                    // This reduces visual patches/tokens by ~3x, accelerating prefill.
                    val localMaxEdge = 448
                    val localScaled = if (maxOf(screenshot.width, screenshot.height) > localMaxEdge) {
                        val maxEdgeLocal = maxOf(screenshot.width, screenshot.height)
                        val scale = localMaxEdge.toDouble() / maxEdgeLocal
                        Bitmap.createScaledBitmap(screenshot, (screenshot.width * scale).toInt(), (screenshot.height * scale).toInt(), true)
                    } else {
                        screenshot
                    }
                    val tempFile = saveBitmapToCache(context, localScaled)
                    val tCache = System.currentTimeMillis() - t3

                    val prompt = buildLocalPrompt(task, history)
                    val t4 = System.currentTimeMillis()
                    val result = withContext(Dispatchers.IO) {
                        localModelProvider.generateWithImage(prompt, tempFile)
                    }
                    val tInference = System.currentTimeMillis() - t4

                    Log.i(TAG, "Step $stepCount Perf Metrics: screenshot=${tScreenshot}ms, scale=${tScale}ms, base64=${tBase64}ms, cacheCompress=${tCache}ms, inference=${tInference}ms")
                    result
                } catch (e: Exception) {
                    Log.e(TAG, "Local model inference failed", e)
                    emit(MaiUiTurnEvent.Failed("Local model inference failed: ${e.localizedMessage}"))
                    return@flow
                }
            } else {
                // 2. Build messages and call MAI-UI
                val messages = buildMessages(task, screenshotBase64, history)
                val payload = buildPayload(messages)
                callModel(payload)
            }

            if (responseText == null) {
                emit(MaiUiTurnEvent.Failed("MAI-UI model call failed after retries."))
                return@flow
            }

            // 3. Parse response
            val parsed = parseActionResponse(responseText)
            if (parsed == null) {
                emit(MaiUiTurnEvent.Failed("Could not parse model response (length=${responseText.length}). Raw response:\n\n$responseText"))
                return@flow
            }
            val (thinking, actionMap) = parsed
            val actionType = actionMap["action"] as? String ?: "unknown"

            Log.i(TAG, "Action: $actionType | Thinking: $thinking")
            emit(MaiUiTurnEvent.ActionDecided(
                action = describeAction(actionMap),
                thinking = thinking,
            ))

            // 4. Handle terminate
            if (actionType == "terminate") {
                val status = actionMap["status"] as? String ?: "success"
                history.add(HistoryStep(screenshotBase64, thinking, actionMap))
                emit(MaiUiTurnEvent.Completed(
                    status = status,
                    summary = if (status == "success") "✅ Task completed successfully." else "❌ Task failed.",
                ))
                return@flow
            }

            // 5. Execute action
            val execResult = executeAction(service, actionMap, screenW, screenH)
            history.add(HistoryStep(screenshotBase64, thinking, actionMap))
            emit(MaiUiTurnEvent.ActionExecuted(execResult))

            // Small pause between steps for screen to settle
            delay(800)
        }

        emit(MaiUiTurnEvent.Completed(
            status = "fail",
            summary = "⚠️ Reached $maxSteps step limit without completing the task.",
        ))
    }

    // ── Message builder ───────────────────────────────────────────────────────

    private fun buildMessages(
        task: String,
        currentScreenshotBase64: String,
        history: List<HistoryStep>,
    ): List<Map<String, Any>> {
        val messages = mutableListOf<Map<String, Any>>()

        // System message
        messages.add(mapOf(
            "role" to "system",
            "content" to MAI_UI_SYSTEM_PROMPT,
        ))

        // Task
        messages.add(mapOf(
            "role" to "user",
            "content" to listOf(mapOf("type" to "text", "text" to task)),
        ))

        // History (last historyN - 1 steps with screenshots)
        val startIdx = maxOf(0, history.size - (historyN - 1))
        for (i in history.indices) {
            val step = history[i]
            val includeImage = i >= startIdx

            if (includeImage) {
                messages.add(mapOf(
                    "role" to "user",
                    "content" to listOf(mapOf(
                        "type" to "image_url",
                        "image_url" to mapOf("url" to "data:image/png;base64,${step.screenshotBase64}"),
                    )),
                ))
            }

            // Re-encode action back to [0,999] scale for history
            val actionForHistory = reencodeCoords(step.actionJson)
            val toolCallJson = """{"name":"mobile_use","arguments":${mapToJson(actionForHistory)}}"""
            messages.add(mapOf(
                "role" to "assistant",
                "content" to "<thinking>\n${step.thinking ?: ""}\n</thinking>\n<tool_call>\n$toolCallJson\n</tool_call>",
            ))
        }

        // Current screenshot
        messages.add(mapOf(
            "role" to "user",
            "content" to listOf(mapOf(
                "type" to "image_url",
                "image_url" to mapOf("url" to "data:image/png;base64,$currentScreenshotBase64"),
            )),
        ))

        return messages
    }

    // ── API call ──────────────────────────────────────────────────────────────

    private fun buildPayload(messages: List<Map<String, Any>>): String {
        val messagesJson = messages.joinToString(",", "[", "]") { msg ->
            val role = msg["role"] as String
            val content = msg["content"]
            val contentJson = when (content) {
                is List<*> -> (content as List<Map<String, Any>>).joinToString(",", "[", "]") { item ->
                    mapToJson(item)
                }
                is String -> json.encodeToString(kotlinx.serialization.json.JsonPrimitive(content))
                else -> "[]"
            }
            """{"role":"$role","content":$contentJson}"""
        }
        val ollamaOptions = if (useOllamaOptions) ",\"options\":{\"num_ctx\":32768}" else ""
        return """{"model":"$modelName","max_tokens":1024,"temperature":0.0$ollamaOptions,"messages":$messagesJson}"""
    }

    private suspend fun callModel(payload: String): String? = withContext(Dispatchers.IO) {
        for (attempt in 1..3) {
            try {
                val body = payload.toRequestBody("application/json".toMediaType())
                val request = Request.Builder()
                    .url(chatCompletionsUrl)
                    .post(body)
                    .build()
                val response = http.newCall(request).execute()
                if (!response.isSuccessful) {
                    Log.w(TAG, "HTTP ${response.code} on attempt $attempt")
                    continue
                }
                val responseBody = response.body?.string() ?: continue
                val parsed = json.decodeFromString<ChatCompletionResponse>(responseBody)
                val content = parsed.choices.firstOrNull()?.message?.content
                if (content != null) return@withContext content
            } catch (e: Exception) {
                Log.w(TAG, "Attempt $attempt failed: ${e.message}")
            }
        }
        null
    }

    // ── Response parsing ──────────────────────────────────────────────────────

    @Suppress("UNCHECKED_CAST")
    private fun parseActionResponse(text: String): Pair<String?, Map<String, Any>>? {
        Log.i(TAG, "Raw model response (length=${text.length}):\n$text")
        return try {
            // Handle <think>...</think> format (some models)
            val normalizedText = if ("</think>" in text && "</thinking>" !in text) {
                "<thinking>" + text.replace("</think>", "</thinking>")
            } else text

            val thinking = Regex("<thinking>(.*?)</thinking>", RegexOption.DOT_MATCHES_ALL)
                .find(normalizedText)?.groupValues?.get(1)?.trim()

            val toolCallStr = Regex("<tool_call>(.*?)</tool_call>", RegexOption.DOT_MATCHES_ALL)
                .find(normalizedText)?.groupValues?.get(1)?.trim()
                ?: Regex("```json\\s*(\\{.*?\\})\\s*```", RegexOption.DOT_MATCHES_ALL)
                    .find(normalizedText)?.groupValues?.get(1)?.trim() // Fallback 1: markdown json
                ?: Regex("(\\{.*?\\})", RegexOption.DOT_MATCHES_ALL)
                    .find(normalizedText)?.groupValues?.get(1)?.trim() // Fallback 2: raw json
                ?: return null

            val toolCallJson = json.parseToJsonElement(toolCallStr).jsonObject
            val argumentsElement = toolCallJson["arguments"] ?: toolCallJson
            val arguments = try {
                json.decodeFromString<Map<String, kotlinx.serialization.json.JsonElement>>(argumentsElement.toString())
            } catch (e: Exception) { return null }

            // Convert JsonElement map to plain Any map, normalizing coords [0,999] → [0.0, 1.0]
            val actionMap = mutableMapOf<String, Any>()
            for ((k, v) in arguments) {
                when (k) {
                    "coordinate", "start_coordinate", "end_coordinate" -> {
                        val arr = v.jsonArray
                        val norm = arr.map { it.jsonPrimitive.double / SCALE }
                        actionMap[k] = norm
                    }
                    else -> actionMap[k] = v.jsonPrimitive.content
                }
            }

            Pair(thinking, actionMap)
        } catch (e: Exception) {
            Log.e(TAG, "Parse error: ${e.message}\nRaw: ${text.take(300)}")
            null
        }
    }

    // ── Action execution ──────────────────────────────────────────────────────

    @Suppress("UNCHECKED_CAST")
    private suspend fun executeAction(
        service: AndroidClawAccessibilityService,
        action: Map<String, Any>,
        screenW: Int,
        screenH: Int,
    ): String {
        val type = action["action"] as? String ?: return "Unknown action"
        delay(150)
        return when (type) {
            "click" -> {
                val (x, y) = normCoordToPixel(action["coordinate"], screenW, screenH)
                withContext(Dispatchers.Main) { service.tapAt(x.toFloat(), y.toFloat()) }
                delay(500)
                "Tapped at ($x, $y)"
            }
            "double_tap" -> {
                val (x, y) = normCoordToPixel(action["coordinate"], screenW, screenH)
                withContext(Dispatchers.Main) { service.doubleTapAt(x.toFloat(), y.toFloat()) }
                delay(500)
                "Double-tapped at ($x, $y)"
            }
            "long_press" -> {
                val (x, y) = normCoordToPixel(action["coordinate"], screenW, screenH)
                withContext(Dispatchers.Main) { service.longPressAt(x.toFloat(), y.toFloat()) }
                delay(600)
                "Long-pressed at ($x, $y)"
            }
            "type" -> {
                val text = action["text"] as? String ?: ""
                val success = withContext(Dispatchers.Main) { service.typeText(text) }
                delay(400)
                if (success) "Typed: \"$text\"" else "Type failed — no input field found"
            }
            "swipe" -> {
                val direction = action["direction"] as? String ?: "up"
                val coordRaw = action["coordinate"]
                val success = if (coordRaw != null) {
                    val (cx, cy) = normCoordToPixel(coordRaw, screenW, screenH)
                    withContext(Dispatchers.Main) { service.swipeAt(cx.toFloat(), cy.toFloat(), direction) }
                } else {
                    withContext(Dispatchers.Main) { service.swipe(direction) }
                }
                delay(600)
                "Swiped $direction"
            }
            "open" -> {
                val appName = action["text"] as? String ?: ""
                val pkg = withContext(Dispatchers.Main) { service.findPackageByName(appName) }
                if (pkg != null) {
                    withContext(Dispatchers.Main) { service.launchApp(pkg) }
                    delay(2000)
                    "Opened $appName"
                } else {
                    "App '$appName' not found"
                }
            }
            "drag" -> {
                val (sx, sy) = normCoordToPixel(action["start_coordinate"], screenW, screenH)
                val (ex, ey) = normCoordToPixel(action["end_coordinate"], screenW, screenH)
                withContext(Dispatchers.Main) {
                    service.dragGesture(sx.toFloat(), sy.toFloat(), ex.toFloat(), ey.toFloat())
                }
                delay(800)
                "Dragged ($sx,$sy) → ($ex,$ey)"
            }
            "system_button" -> {
                val button = action["button"] as? String ?: ""
                withContext(Dispatchers.Main) {
                    when (button.lowercase()) {
                        "back" -> service.pressBack()
                        "home" -> service.pressHome()
                        "enter" -> service.pressEnter()
                        else -> false
                    }
                }
                delay(400)
                "Pressed $button"
            }
            "wait" -> {
                delay(2000)
                "Waited 2 seconds"
            }
            "key_event" -> {
                val key = action["key"] as? String ?: ""
                withContext(Dispatchers.Main) {
                    when (key.lowercase()) {
                        "back" -> service.pressBack()
                        "home" -> service.pressHome()
                        "recents" -> service.pressRecents()
                        "enter" -> service.pressEnter()
                        else -> false
                    }
                }
                delay(400)
                "Key event: $key"
            }
            "scroll" -> {
                val direction = action["direction"] as? String ?: "down"
                val coordRaw = action["coordinate"]
                val success = if (coordRaw != null) {
                    val (cx, cy) = normCoordToPixel(coordRaw, screenW, screenH)
                    withContext(Dispatchers.Main) { service.swipeAt(cx.toFloat(), cy.toFloat(), direction) }
                } else {
                    withContext(Dispatchers.Main) { service.swipe(direction) }
                }
                delay(600)
                "Scrolled $direction"
            }
            else -> "Unrecognised action: $type"
        }
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    @Suppress("UNCHECKED_CAST")
    private fun normCoordToPixel(coord: Any?, w: Int, h: Int): Pair<Int, Int> {
        val list = coord as? List<Double> ?: return Pair(w / 2, h / 2)
        val x = (list[0] * w).toInt().coerceIn(0, w - 1)
        val y = (list[1] * h).toInt().coerceIn(0, h - 1)
        return Pair(x, y)
    }

    /** Re-encode normalized [0,1] coords back to [0,999] for history replay */
    @Suppress("UNCHECKED_CAST")
    private fun reencodeCoords(action: Map<String, Any>): Map<String, Any> {
        val result = action.toMutableMap()
        for (key in listOf("coordinate", "start_coordinate", "end_coordinate")) {
            val v = result[key] as? List<Double> ?: continue
            result[key] = v.map { (it * SCALE).toInt() }
        }
        return result
    }

    private fun describeAction(action: Map<String, Any>): String {
        return when (val type = action["action"] as? String) {
            "click" -> "Click ${action["coordinate"]}"
            "double_tap" -> "Double-tap ${action["coordinate"]}"
            "type" -> "Type \"${action["text"]}\""
            "swipe" -> "Swipe ${action["direction"]}"
            "scroll" -> "Scroll ${action["direction"]}"
            "open" -> "Open app \"${action["text"]}\""
            "system_button" -> "Press ${action["button"]}"
            "key_event" -> "Key: ${action["key"]}"
            "long_press" -> "Long press ${action["coordinate"]}"
            "drag" -> "Drag ${action["start_coordinate"]} → ${action["end_coordinate"]}"
            "wait" -> "Wait"
            "terminate" -> "Terminate (${action["status"]})"
            else -> type ?: "unknown"
        }
    }

    private fun bitmapToBase64(bitmap: Bitmap, quality: Int): String {
        val stream = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, quality, stream)
        return Base64.getEncoder().encodeToString(stream.toByteArray())
    }

    /** Minimal map → JSON string (handles String, Int, Double, List, Map) */
    @Suppress("UNCHECKED_CAST")
    private fun mapToJson(map: Map<String, Any>): String =
        map.entries.joinToString(",", "{", "}") { (k, v) ->
            "\"$k\":${valueToJson(v)}"
        }

    @Suppress("UNCHECKED_CAST")
    private fun valueToJson(v: Any?): String = when (v) {
        null -> "null"
        is String -> json.encodeToString(kotlinx.serialization.json.JsonPrimitive(v))
        is Number -> v.toString()
        is Boolean -> v.toString()
        is List<*> -> v.joinToString(",", "[", "]") { valueToJson(it) }
        is Map<*, *> -> (v as Map<String, Any>).entries.joinToString(",", "{", "}") { (k, val2) ->
            "\"$k\":${valueToJson(val2)}"
        }
        else -> "\"$v\""
    }

    private fun saveBitmapToCache(ctx: android.content.Context, bitmap: Bitmap): File {
        val file = File(ctx.cacheDir, "temp_screenshot.jpg")
        file.outputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
        }
        return file
    }

    private fun buildLocalPrompt(task: String, history: List<HistoryStep>): String {
        return buildString {
            append("<|im_start|>system\n$MAI_UI_SYSTEM_PROMPT<|im_end|>\n")
            append("<|im_start|>user\n$task<|im_end|>\n")
            for (step in history) {
                val actionForHistory = reencodeCoords(step.actionJson)
                val toolCallJson = """{"name":"mobile_use","arguments":${mapToJson(actionForHistory)}}"""
                append("<|im_start|>assistant\n<thinking>\n${step.thinking ?: ""}\n</thinking>\n<tool_call>\n$toolCallJson\n</tool_call><|im_end|>\n")
            }
            append("<|im_start|>user\n<__media__><|im_end|>\n")
            append("<|im_start|>assistant\n")
        }
    }

    // ── Serialization models ──────────────────────────────────────────────────

    @Serializable
    private data class ChatCompletionResponse(val choices: List<Choice> = emptyList())

    @Serializable
    private data class Choice(val message: Message)

    @Serializable
    private data class Message(val content: String? = null)
}
