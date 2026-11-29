package ai.androidclaw.runtime.providers

import ai.androidclaw.data.ProviderSecretStore
import ai.androidclaw.data.ProviderType
import ai.androidclaw.data.SettingsDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException

/**
 * NVIDIA NIM provider.
 *
 * NIM's `/v1/chat/completions` endpoint is OpenAI-compatible and supports
 * tool calling. Reasoning/thinking models (e.g. nemotron-3-nano-30b-a3b)
 * return the assistant reply in `reasoning_content` instead of `content`
 * unless `enable_thinking` is set to `false` in `chat_template_kwargs`.
 *
 * This provider:
 *  1. Injects `chat_template_kwargs: {enable_thinking: false}` so `content`
 *     is always populated alongside `reasoning_content`.
 *  2. Falls back to `reasoning_content` when `content` is still null/blank.
 *  3. Strips any leaked `<think>…</think>` wrappers from content.
 *  4. Fully supports tool calling (same structure as OpenAI).
 */
class NvidiaNimProvider(
    private val settingsDataStore: SettingsDataStore,
    private val providerSecretStore: ProviderSecretStore,
    private val baseHttpClient: OkHttpClient,
    private val json: Json,
) : ModelProvider {

    override val id: String = ProviderType.NvidiaNim.providerId
    override val capabilities: ProviderCapabilities =
        ProviderCapabilities(
            supportsStreamingText = true,
            supportsStreamingToolCalls = true,
        )

    // ── Public API ────────────────────────────────────────────────────────────

    override suspend fun generate(request: ModelRequest): ModelResponse {
        val config = resolveConfig()
        val payload = buildRequest(config, request, stream = false)
        val httpRequest = buildHttpRequest(config, request.requestId, payload)

        return withContext(Dispatchers.IO) {
            try {
                config.httpClient.newCall(httpRequest).execute().use { response ->
                    val rawBody = response.body?.string().orEmpty()
                    if (!response.isSuccessful) throw mapFailure(response.code, rawBody)
                    parseBatchResponse(rawBody)
                }
            } catch (e: SocketTimeoutException) {
                throw timeoutFailure(config.endpointSettings, e)
            } catch (e: InterruptedIOException) {
                throw timeoutFailure(config.endpointSettings, e)
            } catch (e: IOException) {
                throw mapTransportFailure(e)
            }
        }
    }

    override fun streamGenerate(request: ModelRequest): Flow<ModelStreamEvent> =
        streamProviderEvents(
            buildContext = {
                val config = resolveConfig()
                val payload = buildRequest(config, request, stream = true)
                val httpRequest = buildHttpRequest(config, request.requestId, payload)
                val accumulator = NimStreamAccumulator(json)
                ProviderStreamContext(
                    endpointSettings = config.endpointSettings,
                    httpClient = config.httpClient,
                    request = httpRequest,
                    streamStarted = accumulator::hasSeenChunk,
                    canCompleteWithoutTerminalSignal = accumulator::canCompleteWithoutTerminalSignal,
                    buildResponse = accumulator::buildResponse,
                    handleDataEvent = { data, onEvent, onCompleted ->
                        handleNimSseData(data, accumulator, onEvent, onCompleted)
                    },
                )
            },
            mapHttpFailure = ::mapFailure,
            fallbackForHttpResponse = { statusCode, rawBody ->
                if (shouldFallbackFromStreaming(statusCode, rawBody)) generate(request) else null
            },
            fallbackForNonEventStream = { _, _ -> generate(request) },
        )

    // ── Config ────────────────────────────────────────────────────────────────

    private suspend fun resolveConfig(): ResolvedRequestConfig {
        val settings = settingsDataStore.settings.first()
        val endpointSettings = settings.endpointSettings(ProviderType.NvidiaNim)
        val apiKey = providerSecretStore.readApiKey(ProviderType.NvidiaNim)

        validateRemoteProviderSettings(endpointSettings, apiKey)

        val url =
            endpointSettings.baseUrl
                .toHttpUrlOrNull()
                ?.newBuilder()
                ?.addPathSegment("chat")
                ?.addPathSegment("completions")
                ?.build()
                ?: throw invalidEndpointFailure(endpointSettings.baseUrl)

        return ResolvedRequestConfig(
            endpointSettings = endpointSettings,
            apiKey = apiKey.orEmpty(),
            url = url,
            httpClient = baseHttpClient.withProviderTimeouts(endpointSettings),
        )
    }

    // ── Request building ──────────────────────────────────────────────────────

    private fun buildRequest(
        config: ResolvedRequestConfig,
        request: ModelRequest,
        stream: Boolean,
    ): NimChatCompletionsRequest =
        NimChatCompletionsRequest(
            model = config.endpointSettings.modelId,
            messages = buildMessages(request),
            tools = buildTools(request),
            stream = stream,
            streamOptions = if (stream) NimStreamOptions(includeUsage = true) else null,
            chatTemplateKwargs = NimChatTemplateKwargs(enableThinking = false),
        )

    private fun buildHttpRequest(
        config: ResolvedRequestConfig,
        requestId: String?,
        payload: NimChatCompletionsRequest,
    ): Request {
        val body =
            json
                .encodeToString(NimChatCompletionsRequest.serializer(), payload)
                .toRequestBody(PROVIDER_JSON_MEDIA_TYPE)
        return Request.Builder()
            .url(config.url)
            .header("Authorization", "Bearer ${config.apiKey}")
            .header("Content-Type", "application/json")
            .apply { requestId?.let { header("X-Request-Id", it) } }
            .post(body)
            .build()
    }

    private fun buildMessages(request: ModelRequest): List<NimChatMessage> {
        val messages = mutableListOf<NimChatMessage>()
        if (request.systemPrompt.isNotBlank()) {
            messages += NimChatMessage(role = "system", content = request.systemPrompt)
        }
        messages += request.messageHistory.map(::toNimMessage)
        return messages
    }

    private fun buildTools(request: ModelRequest): List<NimToolDefinition>? =
        request.toolDescriptors
            .takeIf { it.isNotEmpty() }
            ?.map { descriptor ->
                NimToolDefinition(
                    function = NimFunctionDefinition(
                        name = descriptor.name,
                        description = descriptor.description,
                        parameters = descriptor.inputSchema,
                    ),
                )
            }

    private fun toNimMessage(message: ModelMessage): NimChatMessage =
        when (message.role) {
            ModelMessageRole.System ->
                NimChatMessage(role = "system", content = message.content)

            ModelMessageRole.User ->
                NimChatMessage(role = "user", content = message.content)

            ModelMessageRole.Assistant ->
                NimChatMessage(
                    role = "assistant",
                    content = message.content.takeIf { it.isNotBlank() },
                    toolCalls = message.toolCalls
                        .takeIf { it.isNotEmpty() }
                        ?.map { toolCall ->
                            NimToolCall(
                                id = toolCall.id,
                                function = NimToolFunctionCall(
                                    name = toolCall.name,
                                    arguments = json.encodeToString(JsonObject.serializer(), toolCall.argumentsJson),
                                ),
                            )
                        },
                )

            ModelMessageRole.Tool ->
                NimChatMessage(
                    role = "tool",
                    content = message.content,
                    toolCallId = message.toolCallId ?: throw ModelProviderException(
                        kind = ModelProviderFailureKind.Response,
                        userMessage = "Provider request included a tool result without a tool call id.",
                    ),
                )
        }

    // ── Response parsing ──────────────────────────────────────────────────────

    private fun parseBatchResponse(rawBody: String): ModelResponse {
        val parsed =
            try {
                json.decodeFromString(NimChatCompletionsResponse.serializer(), rawBody)
            } catch (e: SerializationException) {
                throw ModelProviderException(
                    kind = ModelProviderFailureKind.Response,
                    userMessage = "NVIDIA NIM returned malformed JSON.",
                    details = rawBody.take(MAX_PROVIDER_ERROR_BODY_CHARS),
                    cause = e,
                )
            }

        val choice =
            parsed.choices.firstOrNull()
                ?: throw ModelProviderException(
                    kind = ModelProviderFailureKind.Response,
                    userMessage = "NVIDIA NIM response did not contain an assistant message.",
                    details = rawBody.take(MAX_PROVIDER_ERROR_BODY_CHARS),
                )

        val assistantText = resolveAssistantText(
            content = choice.message.content,
            reasoningContent = choice.message.reasoningContent,
        )

        val toolCalls = choice.message.toolCalls.orEmpty().map(::toProviderToolCall)

        if (toolCalls.isNotEmpty()) {
            return ModelResponse(
                text = assistantText,
                providerRequestId = parsed.id,
                finishReason = "tool_use",
                toolCalls = toolCalls,
                modelId = parsed.model,
                usage = parsed.usage?.toProviderUsage(),
            )
        }

        if (assistantText.isBlank()) {
            throw ModelProviderException(
                kind = ModelProviderFailureKind.Response,
                userMessage = "NVIDIA NIM response did not contain an assistant message.",
                details = rawBody.take(MAX_PROVIDER_ERROR_BODY_CHARS),
            )
        }

        return ModelResponse(
            text = assistantText,
            providerRequestId = parsed.id,
            finishReason = choice.finishReason ?: "stop",
            modelId = parsed.model,
            usage = parsed.usage?.toProviderUsage(),
        )
    }

    private fun toProviderToolCall(toolCall: NimToolCall): ProviderToolCall {
        val parsedArguments =
            try {
                if (toolCall.function.arguments.isBlank()) {
                    buildJsonObject {}
                } else {
                    json.parseToJsonElement(toolCall.function.arguments).jsonObject
                }
            } catch (e: Exception) {
                throw ModelProviderException(
                    kind = ModelProviderFailureKind.Response,
                    userMessage = "NVIDIA NIM returned malformed tool arguments.",
                    details = toolCall.function.arguments.take(MAX_PROVIDER_ERROR_BODY_CHARS),
                    cause = e,
                )
            }
        return ProviderToolCall(
            id = toolCall.id,
            name = toolCall.function.name,
            argumentsJson = parsedArguments,
        )
    }

    private fun mapFailure(statusCode: Int, rawBody: String): ModelProviderException {
        val errorMessage =
            runCatching {
                json.decodeFromString(NimErrorEnvelope.serializer(), rawBody).error?.message
            }.getOrNull().orEmpty()

        val detail = errorMessage.ifBlank { rawBody.take(MAX_PROVIDER_ERROR_BODY_CHARS) }

        return when (statusCode) {
            401, 403 ->
                ModelProviderException(
                    kind = ModelProviderFailureKind.Authentication,
                    userMessage = "NVIDIA NIM authentication failed. Check your API key. ($detail)",
                    details = detail,
                )
            else ->
                ModelProviderException(
                    kind = ModelProviderFailureKind.Server,
                    userMessage = "NVIDIA NIM HTTP $statusCode: $detail",
                    details = detail,
                )
        }
    }

    private fun shouldFallbackFromStreaming(statusCode: Int, rawBody: String): Boolean {
        if (statusCode in setOf(404, 405, 501)) return true
        if (statusCode !in setOf(400, 415, 422)) return false
        val normalized = rawBody.lowercase()
        return normalized.contains("stream") &&
            (normalized.contains("unsupported") ||
                normalized.contains("not implemented") ||
                normalized.contains("not support"))
    }
}

// ── resolve assistant text ─────────────────────────────────────────────────────

/**
 * NIM thinking models may return null `content` with the reply in `reasoning_content`.
 * When `enable_thinking=false` is sent both fields are populated — prefer `content`.
 * Also strips any leaked `<think>…</think>` wrappers.
 */
private fun resolveAssistantText(
    content: String?,
    reasoningContent: String?,
): String {
    val text = content?.trim().takeIf { !it.isNullOrBlank() }
        ?: reasoningContent?.trim().orEmpty()
    return THINK_TAG_REGEX.replace(text, "").trim()
}

private val THINK_TAG_REGEX = Regex("""<think>[\s\S]*?</think>\s*""", RegexOption.IGNORE_CASE)

// ── SSE streaming ──────────────────────────────────────────────────────────────

private class NimStreamAccumulator(private val json: Json) {
    private val assistantText = StringBuilder()
    private val reasoningText = StringBuilder()
    private val toolCalls = linkedMapOf<Int, NimToolCallAccumulator>()
    private var providerRequestId: String? = null
    private var modelId: String? = null
    private var finishReason: String? = null
    private var usage: ProviderUsage? = null
    private var sawChunk = false

    fun applyChunk(rawChunk: String): List<ModelStreamEvent> {
        val chunk =
            try {
                json.decodeFromString(NimChunkResponse.serializer(), rawChunk)
            } catch (e: SerializationException) {
                throw ModelProviderException(
                    kind = ModelProviderFailureKind.Response,
                    userMessage = "NVIDIA NIM returned malformed SSE chunk.",
                    details = rawChunk.take(MAX_PROVIDER_ERROR_BODY_CHARS),
                    cause = e,
                )
            }

        sawChunk = true
        providerRequestId = chunk.id ?: providerRequestId
        modelId = chunk.model ?: modelId
        usage = chunk.usage?.toProviderUsage() ?: usage

        return buildList {
            chunk.choices.forEach { choice ->
                // Text: prefer content; fall back to reasoning_content
                val textPart = choice.delta.content?.takeIf { it.isNotEmpty() }
                    ?: choice.delta.reasoningContent?.takeIf { it.isNotEmpty() }

                textPart?.let { part ->
                    if (!part.startsWith("<think>") && !part.startsWith("</think>")) {
                        assistantText.append(part)
                        add(ModelStreamEvent.TextDelta(part))
                    } else {
                        reasoningText.append(part)
                    }
                }

                // Tool call deltas
                choice.delta.toolCalls.orEmpty().forEach { delta ->
                    val acc = toolCalls.getOrPut(delta.index) { NimToolCallAccumulator() }
                    delta.id?.takeIf { it.isNotEmpty() }?.let { id ->
                        acc.id.append(id)
                        add(ModelStreamEvent.ToolCallDelta(index = delta.index, idPart = id))
                    }
                    delta.function?.name?.takeIf { it.isNotEmpty() }?.let { name ->
                        acc.name.append(name)
                        add(ModelStreamEvent.ToolCallDelta(index = delta.index, namePart = name))
                    }
                    delta.function?.arguments?.takeIf { it.isNotEmpty() }?.let { args ->
                        acc.arguments.append(args)
                        add(ModelStreamEvent.ToolCallDelta(index = delta.index, argumentsPart = args))
                    }
                }

                choice.finishReason?.let { finishReason = it }
            }
        }
    }

    fun buildResponse(): ModelResponse {
        if (!sawChunk) {
            throw ModelProviderException(
                kind = ModelProviderFailureKind.Response,
                userMessage = "NVIDIA NIM stream ended without any data.",
            )
        }
        val resolvedToolCalls =
            toolCalls.toSortedMap().map { (_, acc) ->
                ProviderToolCall(
                    id = acc.id.toString().takeIf { it.isNotBlank() }
                        ?: throw ModelProviderException(
                            kind = ModelProviderFailureKind.Response,
                            userMessage = "NVIDIA NIM stream returned a tool call without an id.",
                        ),
                    name = acc.name.toString().takeIf { it.isNotBlank() }
                        ?: throw ModelProviderException(
                            kind = ModelProviderFailureKind.Response,
                            userMessage = "NVIDIA NIM stream returned a tool call without a name.",
                        ),
                    argumentsJson = parseToolArguments(acc.arguments.toString()),
                )
            }

        val text = resolveAssistantText(
            content = assistantText.toString().takeIf { it.isNotBlank() },
            reasoningContent = reasoningText.toString().takeIf { it.isNotBlank() },
        )

        if (text.isBlank() && resolvedToolCalls.isEmpty()) {
            throw ModelProviderException(
                kind = ModelProviderFailureKind.Response,
                userMessage = "NVIDIA NIM stream ended without an assistant message.",
            )
        }

        val normalizedFinishReason = when {
            resolvedToolCalls.isNotEmpty() -> "tool_use"
            finishReason == "tool_calls" -> "tool_use"
            finishReason.isNullOrBlank() -> "stop"
            else -> finishReason.orEmpty()
        }

        return ModelResponse(
            text = text,
            providerRequestId = providerRequestId,
            finishReason = normalizedFinishReason,
            toolCalls = resolvedToolCalls,
            modelId = modelId,
            usage = usage,
        )
    }

    fun hasSeenChunk(): Boolean = sawChunk
    fun canCompleteWithoutTerminalSignal(): Boolean = sawChunk && !finishReason.isNullOrBlank()

    private fun parseToolArguments(arguments: String): JsonObject =
        try {
            if (arguments.isBlank()) buildJsonObject {} else json.parseToJsonElement(arguments).jsonObject
        } catch (e: Exception) {
            throw ModelProviderException(
                kind = ModelProviderFailureKind.Response,
                userMessage = "NVIDIA NIM returned malformed tool arguments.",
                details = arguments.take(MAX_PROVIDER_ERROR_BODY_CHARS),
                cause = e,
            )
        }

    private data class NimToolCallAccumulator(
        val id: StringBuilder = StringBuilder(),
        val name: StringBuilder = StringBuilder(),
        val arguments: StringBuilder = StringBuilder(),
    )
}

private fun handleNimSseData(
    data: String,
    accumulator: NimStreamAccumulator,
    onEvent: (ModelStreamEvent) -> Unit,
    onCompleted: (ModelResponse) -> Unit,
): Boolean {
    if (data.isBlank()) return false
    if (data == PROVIDER_SSE_DONE_SENTINEL) {
        onCompleted(accumulator.buildResponse())
        return true
    }
    accumulator.applyChunk(data).forEach(onEvent)
    return false
}

// ── Serialization models ───────────────────────────────────────────────────────

@Serializable
private data class NimChatTemplateKwargs(
    @SerialName("enable_thinking")
    val enableThinking: Boolean = false,
)

@Serializable
private data class NimChatCompletionsRequest(
    val model: String,
    val messages: List<NimChatMessage>,
    val tools: List<NimToolDefinition>? = null,
    val stream: Boolean = false,
    @SerialName("stream_options")
    val streamOptions: NimStreamOptions? = null,
    @SerialName("chat_template_kwargs")
    val chatTemplateKwargs: NimChatTemplateKwargs? = null,
)

@Serializable
private data class NimStreamOptions(
    @SerialName("include_usage")
    val includeUsage: Boolean,
)

@Serializable
private data class NimChatMessage(
    val role: String,
    val content: String? = null,
    @SerialName("tool_call_id")
    val toolCallId: String? = null,
    @SerialName("tool_calls")
    val toolCalls: List<NimToolCall>? = null,
)

@Serializable
private data class NimToolDefinition(
    @kotlinx.serialization.ExperimentalSerializationApi
    @kotlinx.serialization.EncodeDefault
    val type: String = "function",
    val function: NimFunctionDefinition,
)

@Serializable
private data class NimFunctionDefinition(
    val name: String,
    val description: String,
    val parameters: JsonObject,
)

@Serializable
private data class NimToolCall(
    val id: String,
    @kotlinx.serialization.ExperimentalSerializationApi
    @kotlinx.serialization.EncodeDefault
    val type: String = "function",
    val function: NimToolFunctionCall,
)

@Serializable
private data class NimToolFunctionCall(
    val name: String,
    val arguments: String,
)

@Serializable
private data class NimChatCompletionsResponse(
    val id: String? = null,
    val model: String? = null,
    val choices: List<NimBatchChoice> = emptyList(),
    val usage: NimUsage? = null,
)

@Serializable
private data class NimBatchChoice(
    val message: NimAssistantMessage,
    @SerialName("finish_reason")
    val finishReason: String? = null,
)

@Serializable
private data class NimAssistantMessage(
    val role: String? = null,
    val content: String? = null,
    @SerialName("reasoning_content")
    val reasoningContent: String? = null,
    @SerialName("tool_calls")
    val toolCalls: List<NimToolCall>? = null,
)

@Serializable
private data class NimErrorEnvelope(val error: NimErrorPayload? = null)

@Serializable
private data class NimErrorPayload(val message: String? = null)

@Serializable
private data class NimChunkResponse(
    val id: String? = null,
    val model: String? = null,
    val choices: List<NimStreamChoice> = emptyList(),
    val usage: NimUsage? = null,
)

@Serializable
private data class NimStreamChoice(
    val index: Int = 0,
    val delta: NimStreamDelta = NimStreamDelta(),
    @SerialName("finish_reason")
    val finishReason: String? = null,
)

@Serializable
private data class NimStreamDelta(
    val content: String? = null,
    @SerialName("reasoning_content")
    val reasoningContent: String? = null,
    @SerialName("tool_calls")
    val toolCalls: List<NimStreamToolCallDelta>? = null,
)

@Serializable
private data class NimStreamToolCallDelta(
    val index: Int,
    val id: String? = null,
    val type: String? = null,
    val function: NimStreamToolFunctionDelta? = null,
)

@Serializable
private data class NimStreamToolFunctionDelta(
    val name: String? = null,
    val arguments: String? = null,
)

@Serializable
private data class NimUsage(
    @SerialName("prompt_tokens") val promptTokens: Int? = null,
    @SerialName("completion_tokens") val completionTokens: Int? = null,
    @SerialName("total_tokens") val totalTokens: Int? = null,
)

private fun NimUsage.toProviderUsage(): ProviderUsage =
    ProviderUsage(
        inputTokens = promptTokens,
        outputTokens = completionTokens,
        totalTokens = totalTokens,
    )
