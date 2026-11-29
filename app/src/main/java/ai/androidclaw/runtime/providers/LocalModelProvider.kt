package ai.androidclaw.runtime.providers

import ai.androidclaw.data.ProviderType
import ai.androidclaw.runtime.tools.ToolDescriptor
import android.content.Context
import android.net.Uri
import android.util.Log
import org.nehuatl.llamacpp.LlamaHelper
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

class LocalModelProvider(
    private val context: Context,
    private val localModelManager: LocalModelManager,
    private val eventLogRepository: ai.androidclaw.data.repository.EventLogRepository? = null,
) : ModelProvider {

    override val id: String = "local-model"

    override val capabilities: ProviderCapabilities = ProviderCapabilities(
        supportsStreamingText = true,
        supportsImages = true
    )

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val mutex = Mutex()
    private var llamaHelper: LlamaHelper? = null
    private val _llmFlow = MutableSharedFlow<LlamaHelper.LLMEvent>(extraBufferCapacity = 128)
    private var isLoaded = false

    private val activeResponseText = StringBuilder()
    @Volatile
    private var activeDeferred: CompletableDeferred<String>? = null

    init {
        scope.launch {
            _llmFlow.collect { event ->
                when (event) {
                    is LlamaHelper.LLMEvent.Ongoing -> {
                        synchronized(activeResponseText) {
                            activeResponseText.append(event.word)
                        }
                    }
                    is LlamaHelper.LLMEvent.Done -> {
                        val result = synchronized(activeResponseText) {
                            if (activeResponseText.isNotEmpty()) {
                                activeResponseText.toString()
                            } else {
                                event.fullText
                            }
                        }
                        Log.i("LocalModelProvider", "Local model JNI Done: duration=${event.duration}ms, tokens=${event.tokenCount}, textLength=${result.length}")
                        eventLogRepository?.log(
                            category = ai.androidclaw.data.model.EventCategory.System,
                            level = ai.androidclaw.data.model.EventLevel.Info,
                            message = "Local model JNI Done: duration=${event.duration}ms, tokens=${event.tokenCount}, textLength=${result.length}",
                            details = "Text: $result"
                        )
                        activeDeferred?.complete(result)
                    }
                    is LlamaHelper.LLMEvent.Error -> {
                        val errorMsg = event.message
                        Log.e("LocalModelProvider", "Local model JNI Error: $errorMsg")
                        eventLogRepository?.log(
                            category = ai.androidclaw.data.model.EventCategory.System,
                            level = ai.androidclaw.data.model.EventLevel.Error,
                            message = "Local model JNI Error: $errorMsg"
                        )
                        activeDeferred?.completeExceptionally(Exception(errorMsg))
                    }
                    is LlamaHelper.LLMEvent.Started -> {
                        Log.i("LocalModelProvider", "Local model JNI Started: prompt length=${event.prompt.length}")
                        eventLogRepository?.log(
                            category = ai.androidclaw.data.model.EventCategory.System,
                            level = ai.androidclaw.data.model.EventLevel.Info,
                            message = "Local model JNI Started: prompt length=${event.prompt.length}"
                        )
                    }
                    is LlamaHelper.LLMEvent.Loaded -> {
                        Log.i("LocalModelProvider", "Local model JNI Loaded: path=${event.path}")
                        eventLogRepository?.log(
                            category = ai.androidclaw.data.model.EventCategory.System,
                            level = ai.androidclaw.data.model.EventLevel.Info,
                            message = "Local model JNI Loaded: path=${event.path}"
                        )
                    }
                }
            }
        }
    }

    suspend fun ensureLoaded(): LlamaHelper {
        return mutex.withLock {
            var helper = llamaHelper
            if (helper == null) {
                if (!localModelManager.isDownloaded()) {
                    throw IllegalStateException("Local model files are not downloaded. Please go to Settings and download the model first.")
                }
                helper = LlamaHelper(context.contentResolver, scope, _llmFlow)
                llamaHelper = helper

                scope.launch {
                    try {
                        val clazz = Class.forName("org.nehuatl.llamacpp.LlamaHelper")
                        val methodList = clazz.declaredMethods.map { m ->
                            "method: ${m.name}(${m.parameterTypes.joinToString { it.simpleName }}) -> ${m.returnType.simpleName}"
                        }.joinToString("\n")
                        eventLogRepository?.log(
                            category = ai.androidclaw.data.model.EventCategory.System,
                            level = ai.androidclaw.data.model.EventLevel.Info,
                            message = "Reflection: LlamaHelper methods",
                            details = methodList
                        )
                        
                        val eventClazz = Class.forName("org.nehuatl.llamacpp.LlamaHelper\$LLMEvent")
                        val subList = eventClazz.declaredClasses.map { s ->
                            val fields = s.declaredFields.map { f -> "${f.name}: ${f.type.simpleName}" }.joinToString(", ")
                            "subclass: ${s.name} | fields: [$fields]"
                        }.joinToString("\n")
                        eventLogRepository?.log(
                            category = ai.androidclaw.data.model.EventCategory.System,
                            level = ai.androidclaw.data.model.EventLevel.Info,
                            message = "Reflection: LLMEvent subclasses",
                            details = subList
                        )
                    } catch (e: Exception) {
                        eventLogRepository?.log(
                            category = ai.androidclaw.data.model.EventCategory.System,
                            level = ai.androidclaw.data.model.EventLevel.Error,
                            message = "Reflection failed: ${e.message}"
                        )
                    }
                }
            }
            if (!isLoaded) {
                val modelUri = Uri.fromFile(localModelManager.modelFile)
                val mmprojUri = Uri.fromFile(localModelManager.mmprojFile)
                val deferred = CompletableDeferred<Unit>()

                Log.i("LocalModelProvider", "Loading local GGUF model: $modelUri with mmproj: $mmprojUri")
                scope.launch {
                    eventLogRepository?.log(
                        category = ai.androidclaw.data.model.EventCategory.System,
                        level = ai.androidclaw.data.model.EventLevel.Info,
                        message = "Loading local GGUF model: ${localModelManager.modelFile.name} with vision projector."
                    )
                }
                helper.load(
                    path = modelUri.toString(),
                    contextLength = 2048,
                    mmprojPath = mmprojUri.toString()
                ) { modelId ->
                    Log.i("LocalModelProvider", "On-device model loaded successfully: $modelId")
                    isLoaded = true
                    scope.launch {
                        eventLogRepository?.log(
                            category = ai.androidclaw.data.model.EventCategory.System,
                            level = ai.androidclaw.data.model.EventLevel.Info,
                            message = "On-device model loaded successfully: $modelId"
                        )
                    }
                    deferred.complete(Unit)
                }
                deferred.await()
            }
            helper
        }
    }

    override suspend fun generate(request: ModelRequest): ModelResponse {
        val helper = ensureLoaded()
        val prompt = buildPrompt(request)

        val deferred = CompletableDeferred<String>()
        synchronized(activeResponseText) {
            activeResponseText.clear()
        }
        activeDeferred = deferred

        try {
            withContext(Dispatchers.Default) {
                helper.predict(prompt)
            }
            val fullText = deferred.await()
            return ModelResponse(
                text = fullText,
                modelId = "mai-ui-2b-local",
                finishReason = "stop"
            )
        } finally {
            activeDeferred = null
        }
    }

    suspend fun generateWithImage(prompt: String, imageFile: File): String {
        val helper = ensureLoaded()
        val imageUri = Uri.fromFile(imageFile)

        val deferred = CompletableDeferred<String>()
        synchronized(activeResponseText) {
            activeResponseText.clear()
        }
        activeDeferred = deferred

        scope.launch {
            eventLogRepository?.log(
                category = ai.androidclaw.data.model.EventCategory.System,
                level = ai.androidclaw.data.model.EventLevel.Info,
                message = "Submitting local prediction. Prompt length: ${prompt.length} bytes",
                details = "Prompt: $prompt"
            )
        }

        try {
            Log.i("LocalModelProvider", "Predicting local model with image: $imageUri, exists: ${imageFile.exists()}, length: ${imageFile.length()} bytes")
            eventLogRepository?.log(
                category = ai.androidclaw.data.model.EventCategory.System,
                level = ai.androidclaw.data.model.EventLevel.Info,
                message = "Local model JNI input image details",
                details = "URI: $imageUri\nExists: ${imageFile.exists()}\nSize: ${imageFile.length()} bytes\nPath: ${imageFile.absolutePath}"
            )
            withContext(Dispatchers.Default) {
                helper.predict(prompt, imageUri.toString())
            }
            val result = deferred.await()
            scope.launch {
                eventLogRepository?.log(
                    category = ai.androidclaw.data.model.EventCategory.System,
                    level = ai.androidclaw.data.model.EventLevel.Info,
                    message = "Local model response generated: ${result.take(150)}...",
                    details = "Full raw output: $result"
                )
            }
            return result
        } finally {
            activeDeferred = null
        }
    }

    private fun buildPrompt(request: ModelRequest): String {
        return buildString {
            append("<|im_start|>system\n${request.systemPrompt}<|im_end|>\n")
            for (msg in request.messageHistory) {
                val roleName = when (msg.role) {
                    ModelMessageRole.System -> "system"
                    ModelMessageRole.User -> "user"
                    ModelMessageRole.Assistant -> "assistant"
                    ModelMessageRole.Tool -> "user"
                }
                append("<|im_start|>$roleName\n${msg.content}<|im_end|>\n")
            }
            append("<|im_start|>assistant\n")
        }
    }
}
