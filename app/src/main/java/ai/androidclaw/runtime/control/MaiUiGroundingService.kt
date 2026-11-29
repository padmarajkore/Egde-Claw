package ai.androidclaw.runtime.control

import android.graphics.Bitmap
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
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
import java.util.Base64
import java.util.concurrent.TimeUnit

/**
 * MAI-UI Grounding Service
 *
 * Sends a screenshot + natural-language instruction to the MAI-UI-2B vision model
 * running locally on LM Studio (OpenAI-compatible API) and returns the exact
 * pixel coordinates to tap.
 *
 * The model returns normalized coordinates in [0,999] range.
 * We convert them to actual screen pixels using the screenshot dimensions.
 *
 * API endpoint: http://10.110.0.116:1234/v1/chat/completions
 * Model: mai-ui-2b
 */
class MaiUiGroundingService(
    private val baseUrl: String = "http://10.110.0.116:1234",
    private val modelName: String = "mai-ui-2b",
) {
    companion object {
        private const val TAG = "MaiUiGrounding"
        private const val SCALE_FACTOR = 999.0
        private const val MAX_IMAGE_SIZE = 1344 // resize long edge to this for speed

        val GROUNDING_SYSTEM_PROMPT = """
You are a GUI grounding agent.
## Task
Given a screenshot and the user's grounding instruction. Your task is to accurately locate a UI element based on the user's instructions.
First, you should carefully examine the screenshot and analyze the user's instructions, translate the user's instruction into a effective reasoning process, and then provide the final coordinate.
## Output Format
Return a json object with a reasoning process in <grounding_think></grounding_think> tags, a [x,y] format coordinate within <answer></answer> XML tags:
<grounding_think>...</grounding_think>
<answer>
{"coordinate": [x,y]}
</answer>
        """.trimIndent()
    }

    private val json = Json { ignoreUnknownKeys = true }
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    data class GroundingResult(
        val pixelX: Int,
        val pixelY: Int,
        val thinking: String?,
        val normalizedX: Double,
        val normalizedY: Double,
    )

    /**
     * Given a screenshot bitmap and an instruction like "Tap on the Bhawna chat row",
     * asks MAI-UI to locate that element and returns pixel coordinates.
     *
     * @param screenshot  Current screen bitmap (from accessibility service)
     * @param instruction Natural-language description of what to tap
     * @return [GroundingResult] with pixel coordinates, or null on failure
     */
    suspend fun ground(
        screenshot: Bitmap,
        instruction: String,
    ): GroundingResult? = withContext(Dispatchers.IO) {
        try {
            val (resized, _, _) = resizeBitmap(screenshot)
            val base64Image = bitmapToBase64(resized)
            val screenW = screenshot.width
            val screenH = screenshot.height

            val payload = buildProperPayload(instruction, base64Image)
            val requestBody = payload.toRequestBody("application/json".toMediaType())
            val request = Request.Builder()
                .url("$baseUrl/v1/chat/completions")
                .post(requestBody)
                .header("Content-Type", "application/json")
                .build()

            val response = httpClient.newCall(request).execute()
            if (!response.isSuccessful) {
                Log.e(TAG, "MAI-UI API error: ${response.code} ${response.body?.string()}")
                return@withContext null
            }

            val responseBody = response.body?.string() ?: return@withContext null
            Log.d(TAG, "MAI-UI raw response: $responseBody")

            val parsed = json.decodeFromString<ChatCompletionResponse>(responseBody)
            val content = parsed.choices.firstOrNull()?.message?.content ?: return@withContext null

            parseGroundingResponse(content, screenW, screenH)
        } catch (e: Exception) {
            Log.e(TAG, "MAI-UI grounding failed", e)
            null
        }
    }

    private fun buildProperPayload(instruction: String, base64Image: String): String =
        """{"model":"$modelName","max_tokens":512,"temperature":0.0,"messages":[{"role":"system","content":[{"type":"text","text":${json.encodeToString(GROUNDING_SYSTEM_PROMPT)}}]},{"role":"user","content":[{"type":"text","text":${json.encodeToString("$instruction\n")}},{"type":"image_url","image_url":{"url":"data:image/png;base64,$base64Image"}}]}]}"""

    /**
     * Parses the MAI-UI response:
     * <grounding_think>...</grounding_think>
     * <answer>{"coordinate": [x, y]}</answer>
     *
     * Coordinates are in [0, 999] range — we convert to actual pixels.
     */
    private fun parseGroundingResponse(
        text: String,
        screenW: Int,
        screenH: Int,
    ): GroundingResult? {
        val thinking = Regex("<grounding_think>(.*?)</grounding_think>", RegexOption.DOT_MATCHES_ALL)
            .find(text)?.groupValues?.get(1)?.trim()

        val answerMatch = Regex("<answer>(.*?)</answer>", RegexOption.DOT_MATCHES_ALL)
            .find(text)?.groupValues?.get(1)?.trim() ?: run {
            Log.w(TAG, "No <answer> tag found in: $text")
            return null
        }

        return try {
            val answerJson = json.parseToJsonElement(answerMatch).jsonObject
            val coords = answerJson["coordinate"]?.jsonArray ?: return null
            val normX = coords[0].jsonPrimitive.double / SCALE_FACTOR
            val normY = coords[1].jsonPrimitive.double / SCALE_FACTOR

            val pixelX = (normX * screenW).toInt().coerceIn(0, screenW - 1)
            val pixelY = (normY * screenH).toInt().coerceIn(0, screenH - 1)

            Log.i(TAG, "Grounded '$thinking' → norm($normX,$normY) → pixel($pixelX,$pixelY)")
            GroundingResult(
                pixelX = pixelX,
                pixelY = pixelY,
                thinking = thinking,
                normalizedX = normX,
                normalizedY = normY,
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to parse answer JSON: $answerMatch", e)
            null
        }
    }

    private fun bitmapToBase64(bitmap: Bitmap): String {
        val stream = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 90, stream)
        return Base64.getEncoder().encodeToString(stream.toByteArray())
    }

    /**
     * Resize bitmap so its long edge ≤ MAX_IMAGE_SIZE (for speed over LAN).
     * Returns (resizedBitmap, scaleX, scaleY).
     */
    private fun resizeBitmap(bitmap: Bitmap): Triple<Bitmap, Double, Double> {
        val w = bitmap.width
        val h = bitmap.height
        val maxEdge = maxOf(w, h)
        if (maxEdge <= MAX_IMAGE_SIZE) return Triple(bitmap, 1.0, 1.0)

        val scale = MAX_IMAGE_SIZE.toDouble() / maxEdge
        val newW = (w * scale).toInt()
        val newH = (h * scale).toInt()
        val resized = Bitmap.createScaledBitmap(bitmap, newW, newH, true)
        return Triple(resized, scale, scale)
    }

    // ── Serialization models ──────────────────────────────────────────────────

    @Serializable
    private data class ChatCompletionResponse(
        val choices: List<Choice> = emptyList(),
    )

    @Serializable
    private data class Choice(
        val message: Message,
    )

    @Serializable
    private data class Message(
        val content: String? = null,
    )
}
