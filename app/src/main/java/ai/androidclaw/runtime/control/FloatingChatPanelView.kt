package ai.androidclaw.runtime.control

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * The expandable floating chat panel that appears when the bubble is tapped.
 * Shows conversation history and lets the user type messages.
 * Connects to the main AndroidClaw AgentRunner via FloatingChatBridge.
 */
class FloatingChatPanelView(context: Context) : LinearLayout(context) {

    var onClose: (() -> Unit)? = null
    var onOpenMain: (() -> Unit)? = null

    private val dp = resources.displayMetrics.density
    private val messages = mutableListOf<Pair<String, String>>() // role → text

    private val scrollView: ScrollView
    private val messagesLayout: LinearLayout
    private val inputField: EditText

    init {
        orientation = VERTICAL

        // Panel background: dark glass effect
        background = GradientDrawable().apply {
            setColor(Color.parseColor("#E6120A1A"))
            cornerRadius = 24 * dp
        }
        elevation = 16 * dp
        setPadding(0, 0, 0, (12 * dp).toInt())

        // ── Header ──────────────────────────────────────────────────────────
        addView(buildHeader())

        // ── Messages ────────────────────────────────────────────────────────
        messagesLayout = LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding((12 * dp).toInt(), (8 * dp).toInt(), (12 * dp).toInt(), (8 * dp).toInt())
        }
        scrollView = ScrollView(context).apply {
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f)
            addView(messagesLayout)
        }
        addView(scrollView)

        // ── Input row ────────────────────────────────────────────────────────
        inputField = buildInputField()
        addView(buildInputRow(inputField))

        // Add welcome message
        appendMessage("assistant", "Hi! I can control your phone. Try: \"Open YouTube and search for cats\"")
    }

    // ── Building blocks ───────────────────────────────────────────────────────

    private fun buildHeader(): View {
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding((16 * dp).toInt(), (12 * dp).toInt(), (8 * dp).toInt(), (8 * dp).toInt())

            addView(TextView(context).apply {
                text = "🤖 AndroidClaw"
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })

            // Open main app button
            addView(buildIconButton("⤢") { onOpenMain?.invoke() })

            // Close button
            addView(buildIconButton("✕") { onClose?.invoke() })
        }
    }

    private fun buildIconButton(icon: String, action: () -> Unit): View =
        TextView(context).apply {
            text = icon
            setTextColor(Color.parseColor("#AAAAAA"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            gravity = Gravity.CENTER
            setPadding((12 * dp).toInt(), (8 * dp).toInt(), (12 * dp).toInt(), (8 * dp).toInt())
            setOnClickListener { action() }
        }

    private fun buildInputField(): EditText =
        EditText(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setBackgroundDrawable(GradientDrawable().apply {
                setColor(Color.parseColor("#22FFFFFF"))
                cornerRadius = 20 * dp
            })
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#88FFFFFF"))
            hint = "Ask anything or give a command…"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setPadding((14 * dp).toInt(), (10 * dp).toInt(), (14 * dp).toInt(), (10 * dp).toInt())
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            imeOptions = EditorInfo.IME_ACTION_SEND
            maxLines = 3

            setOnEditorActionListener { _, actionId, event ->
                if (actionId == EditorInfo.IME_ACTION_SEND ||
                    (event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)
                ) {
                    sendMessage()
                    true
                } else {
                    false
                }
            }
        }

    private fun buildInputRow(input: EditText): View =
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding((12 * dp).toInt(), (4 * dp).toInt(), (12 * dp).toInt(), 0)

            addView(input)

            addView(TextView(context).apply {
                text = "➤"
                setTextColor(Color.parseColor("#7C3AED"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
                gravity = Gravity.CENTER
                setPadding((12 * dp).toInt(), 0, 0, 0)
                setOnClickListener { sendMessage() }
            })
        }

    // ── Message handling ──────────────────────────────────────────────────────

    private fun sendMessage() {
        val text = inputField.text.toString().trim()
        if (text.isBlank()) return
        inputField.setText("")

        // Hide keyboard
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(inputField.windowToken, 0)

        appendMessage("user", text)
        FloatingChatBridge.sendMessage(text) { response ->
            post { appendMessage("assistant", response) }
        }
    }

    fun appendMessage(role: String, text: String) {
        messages.add(role to text)
        val isUser = role == "user"

        val bubble = TextView(context).apply {
            this.text = text
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding((12 * dp).toInt(), (8 * dp).toInt(), (12 * dp).toInt(), (8 * dp).toInt())
            background = GradientDrawable().apply {
                setColor(
                    if (isUser) Color.parseColor("#7C3AED") else Color.parseColor("#1E1E2E"),
                )
                cornerRadius = 16 * dp
            }
        }

        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = if (isUser) Gravity.END else Gravity.START
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, (4 * dp).toInt(), 0, (4 * dp).toInt())
            }
        }

        if (isUser) {
            row.addView(View(context).apply {
                layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
            })
        }

        val bubbleParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply {
            val maxWidth = (resources.displayMetrics.widthPixels * 0.7).toInt()
            width = LinearLayout.LayoutParams.WRAP_CONTENT
        }
        row.addView(bubble, bubbleParams)

        messagesLayout.addView(row)
        post { scrollView.fullScroll(ScrollView.FOCUS_DOWN) }
    }
}
