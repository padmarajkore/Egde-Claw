package ai.androidclaw.feature.guide

import ai.androidclaw.R
import ai.androidclaw.runtime.control.AndroidClawAccessibilityService
import ai.androidclaw.runtime.control.FloatingChatService
import ai.androidclaw.ui.components.ClawPage
import ai.androidclaw.ui.theme.BrandViolet
import ai.androidclaw.ui.theme.BrandTeal
import ai.androidclaw.ui.theme.EmeraldGreen
import ai.androidclaw.ui.theme.InkDeep
import ai.androidclaw.ui.theme.SlateMuted
import ai.androidclaw.ui.theme.SlateSubtle
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun GuideScreen() {
    val context = LocalContext.current
    val scrollState = rememberScrollState()
    val isDark = androidx.compose.foundation.isSystemInDarkTheme()

    val a11yConnected = AndroidClawAccessibilityService.instance.collectAsState().value != null
    var floatingActive by remember { mutableStateOf(Settings.canDrawOverlays(context)) }

    ClawPage(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = 20.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            // ── Header ─────────────────────────────────────────────────────
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(15.dp))
                            .background(
                                Brush.linearGradient(listOf(BrandViolet, BrandTeal))
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("📖", fontSize = 22.sp)
                    }
                    Column {
                        Text(
                            text = "User Guide",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (isDark) Color(0xFFF1F5F9) else InkDeep,
                            letterSpacing = (-0.5).sp,
                        )
                        Text(
                            text = "Configure, connect, and control with edgeClaw",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isDark) SlateMuted else SlateSubtle,
                        )
                    }
                }
            }

            // ── System Status ──────────────────────────────────────────────
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionLabel(text = "System Status", isDark = isDark)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ChecklistCard(
                        emoji = "🔍",
                        title = "Accessibility Service",
                        description = "Required to capture screens and simulate touch inputs.",
                        isDone = a11yConnected,
                        actionLabel = if (a11yConnected) "✓ Enabled" else "Enable Now →",
                        onAction = {
                            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        },
                        isDark = isDark,
                    )
                    ChecklistCard(
                        emoji = "💬",
                        title = "Floating Chat Overlay",
                        description = "Required to show the overlay bubble on top of other apps.",
                        isDone = floatingActive,
                        actionLabel = if (floatingActive) "Hide Overlay" else "Show Overlay →",
                        onAction = {
                            if (!floatingActive) {
                                if (!Settings.canDrawOverlays(context)) {
                                    context.startActivity(
                                        Intent(
                                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                            Uri.parse("package:${context.packageName}"),
                                        )
                                    )
                                } else {
                                    FloatingChatService.start(context)
                                    floatingActive = true
                                }
                            } else {
                                FloatingChatService.stop(context)
                                floatingActive = false
                            }
                        },
                        isDark = isDark,
                    )
                }
            }

            // ── Setup Steps ────────────────────────────────────────────────
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionLabel(text = "Setup Steps", isDark = isDark)
                Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                    listOf(
                        Triple("1", "Set Up Your LLM Server",
                            "Go to Settings → select your provider (e.g. LM Studio or OpenAI Compatible). Enter your server base URL (e.g. http://<IP>:1234/v1) and Model ID (MAI-UI-2B.f16.gguf). Save your changes."),
                        Triple("2", "Test the Connection",
                            "In Settings, tap 'Test Connection'. The app sends a validation call to confirm the model is reachable. You'll see a success message if it's working."),
                        Triple("3", "Enable Permissions",
                            "From this Guide tab or the Control tab, enable the Accessibility Service and show the Floating Overlay bubble."),
                        Triple("4", "Launch Floating Chat",
                            "A circular floating bubble will appear on your screen. Tap it while using any other app to open the overlay chat controller."),
                        Triple("5", "Run Agent Commands",
                            "Type a task (e.g. 'Open Chrome and search for news') and tap Execute. The AI analyzes your screen and performs each action step-by-step!"),
                    ).forEachIndexed { index, (step, title, content) ->
                        TimelineStepCard(
                            step = step,
                            title = title,
                            content = content,
                            isLast = index == 4,
                            isDark = isDark,
                        )
                    }
                }
            }

            // ── Tips & Troubleshooting ─────────────────────────────────────
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionLabel(text = "Tips & Troubleshooting", isDark = isDark)
                TroubleshootPanel(isDark = isDark)
            }

            Spacer(modifier = Modifier.height(60.dp))
        }
    }
}

// ── Sub-components ───────────────────────────────────────────────────────────

@Composable
private fun SectionLabel(text: String, isDark: Boolean) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(4.dp)
                .clip(CircleShape)
                .background(BrandTeal),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = if (isDark) Color(0xFFF1F5F9) else InkDeep,
        )
    }
}

@Composable
private fun ChecklistCard(
    emoji: String,
    title: String,
    description: String,
    isDone: Boolean,
    actionLabel: String,
    onAction: () -> Unit,
    isDark: Boolean,
) {
    val borderColor = if (isDone) {
        if (isDark) EmeraldGreen else Color(0xFF6EE7B7)
    } else {
        if (isDark) Color(0xFF2A3655) else Color(0xFFE2E8F0)
    }
    val bgColor = if (isDone) {
        if (isDark) Color(0xFF042B1F) else Color(0xFFECFDF5)
    } else {
        if (isDark) Color(0xFF1C2333) else Color.White
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = bgColor,
        border = BorderStroke(1.5.dp, borderColor),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Status ring
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(
                        if (isDone) {
                            if (isDark) Color(0xFF064E3B) else Color(0xFFD1FAE5)
                        } else {
                            if (isDark) Color(0xFF1E293B) else Color(0xFFF3F4F6)
                        }
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (isDone) "✓" else emoji,
                    fontSize = if (isDone) 20.sp else 18.sp,
                    color = if (isDone) EmeraldGreen else Color.Unspecified,
                    fontWeight = FontWeight.Bold,
                )
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (isDark) Color(0xFFF1F5F9) else InkDeep,
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isDark) SlateMuted else SlateSubtle,
                    lineHeight = 17.sp,
                )
            }

            Button(
                onClick = onAction,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isDone) {
                        if (isDark) Color(0xFF1E293B) else Color(0xFFF1F5F9)
                    } else {
                        if (isDark) BrandTeal else BrandViolet
                    },
                    contentColor = if (isDone) {
                        if (isDark) SlateMuted else SlateSubtle
                    } else Color.White,
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.height(36.dp),
                contentPadding = ButtonDefaults.TextButtonContentPadding,
            ) {
                Text(
                    actionLabel,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
private fun TimelineStepCard(
    step: String,
    title: String,
    content: String,
    isLast: Boolean,
    isDark: Boolean,
) {
    Row(modifier = Modifier.fillMaxWidth()) {
        // Timeline column
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.width(40.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(listOf(BrandViolet, BrandTeal))
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = step,
                    color = Color.White,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                )
            }
            if (!isLast) {
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .height(20.dp)
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    BrandViolet.copy(alpha = 0.5f),
                                    BrandTeal.copy(alpha = 0.2f),
                                )
                            )
                        ),
                )
            }
        }

        Spacer(modifier = Modifier.width(14.dp))

        // Content
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(bottom = if (isLast) 0.dp else 20.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = if (isDark) Color(0xFFF1F5F9) else InkDeep,
            )
            Text(
                text = content,
                style = MaterialTheme.typography.bodySmall,
                color = if (isDark) SlateMuted else SlateSubtle,
                lineHeight = 19.sp,
            )
        }
    }
}

@Composable
private fun TroubleshootPanel(isDark: Boolean) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = if (isDark) Color(0xFF0F0A2A) else Color(0xFF1E1B4B),
        border = BorderStroke(1.dp, if (isDark) Color(0xFF2D1F6E) else Color.Transparent),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            listOf(
                "🛑" to Pair(
                    "How to stop the agent?",
                    "Tap the floating bubble or the Control screen's Stop button to immediately interrupt the active run."
                ),
                "🔄" to Pair(
                    "Looping clicks at the same position?",
                    "This is usually a prefix-cache issue in the llama-cpp server. Restart your llama server or reset prefix-cache settings."
                ),
                "📜" to Pair(
                    "View past runs",
                    "Switch to the History tab to view all past sessions, step logs, and rename or archive old runs."
                ),
            ).forEach { (emoji, pair) ->
                val (title, body) = pair
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Text(emoji, fontSize = 16.sp)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFE2D9FF),
                        )
                        Text(
                            text = body,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFBFB4F7),
                            lineHeight = 18.sp,
                        )
                    }
                }
            }
        }
    }
}
