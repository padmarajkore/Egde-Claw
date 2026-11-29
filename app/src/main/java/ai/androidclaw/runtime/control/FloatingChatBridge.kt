package ai.androidclaw.runtime.control

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Singleton bridge between the floating chat panel and the main AgentRunner.
 * The panel is a plain Android View (not Compose) so it can't hold a ViewModel.
 * Instead, it calls this bridge which holds a reference to the AgentRunner
 * injected by the application container.
 */
object FloatingChatBridge {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /** Set by the application container at startup to handle user messages. */
    var messageHandler: (suspend (message: String, onResponse: (String) -> Unit) -> Unit)? = null

    /** Set by FloatingChatService to display status updates. */
    var statusListener: ((String?) -> Unit)? = null

    /**
     * Called by the AgentRunner to update the floating bubble text.
     */
    fun updateStatus(status: String?) {
        scope.launch {
            statusListener?.invoke(status)
        }
    }

    /**
     * Called from the floating panel when the user sends a message.
     * The [onResponse] callback is delivered on the main thread.
     */
    fun sendMessage(message: String, onResponse: (String) -> Unit) {
        val handler = messageHandler
        if (handler == null) {
            onResponse("⚠️ AI not connected. Make sure you've completed setup in AndroidClaw.")
            return
        }
        scope.launch {
            try {
                handler(message, onResponse)
            } catch (e: Exception) {
                onResponse("⚠️ Error: ${e.message}")
            }
        }
    }
}
