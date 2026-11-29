package ai.androidclaw.feature.control

import ai.androidclaw.feature.chat.ChatViewModel
import ai.androidclaw.runtime.control.AndroidClawAccessibilityService
import ai.androidclaw.runtime.control.FloatingChatService
import ai.androidclaw.ui.components.ClawPage
import ai.androidclaw.ui.theme.BrandViolet
import ai.androidclaw.ui.theme.BrandTeal
import ai.androidclaw.ui.theme.EmeraldGreen
import ai.androidclaw.ui.theme.InkDeep
import ai.androidclaw.ui.theme.SlateMuted
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.EaseInOut
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.androidclaw.R

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ControlScreen(chatViewModel: ChatViewModel) {
    val context = LocalContext.current
    var command by remember { mutableStateOf("") }
    val isDark = androidx.compose.foundation.isSystemInDarkTheme()

    val a11yConnected = AndroidClawAccessibilityService.instance.collectAsState().value != null
    var floatingActive by remember { mutableStateOf(Settings.canDrawOverlays(context)) }

    val isRunning by chatViewModel.isRunningState.collectAsState()
    val turnStage by chatViewModel.activeTurnStageState.collectAsState()
    val errorMsg by chatViewModel.errorMessageState.collectAsState()
    val streamingText by chatViewModel.streamingTextState.collectAsState()

    val quickCommands = listOf(
        "🔍" to "Open YouTube and search for trending videos",
        "💬" to "Open WhatsApp",
        "📷" to "Open Camera",
        "⚙️" to "Open phone Settings",
        "🌐" to "Open Chrome browser",
        "🏠" to "Go to home screen",
        "📋" to "List all installed apps",
        "🔙" to "Go back",
    )

    ClawPage(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {

            // ── Hero Header ────────────────────────────────────────────────
            HeroHeader(isDark = isDark)

            // ── Status Cards ───────────────────────────────────────────────
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                StatusCard(
                    modifier = Modifier.weight(1f),
                    icon = "🔍",
                    label = "Accessibility",
                    status = if (a11yConnected) "Active" else "Disabled",
                    isActive = a11yConnected,
                    actionLabel = if (!a11yConnected) "Enable" else "Enabled",
                    onClick = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                    isDark = isDark,
                )
                StatusCard(
                    modifier = Modifier.weight(1f),
                    icon = "💬",
                    label = "Floating Chat",
                    status = if (floatingActive) "Visible" else "Hidden",
                    isActive = floatingActive,
                    actionLabel = if (!floatingActive) "Show" else "Hide",
                    onClick = {
                        if (!floatingActive) {
                            if (!Settings.canDrawOverlays(context)) {
                                context.startActivity(
                                    Intent(
                                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                        Uri.parse("package:${context.packageName}"),
                                    ),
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

            // ── Setup Alert ────────────────────────────────────────────────
            AnimatedVisibility(
                visible = !a11yConnected,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                SetupAlertCard(context = context, isDark = isDark)
            }

            // ── AI Response Live Panel ─────────────────────────────────────
            AnimatedVisibility(
                visible = isRunning || streamingText.isNotBlank() || errorMsg != null,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                AiResponsePanel(
                    isRunning = isRunning,
                    turnStage = turnStage,
                    streamingText = streamingText,
                    errorMsg = errorMsg,
                    onCancel = chatViewModel::cancelActiveTurn,
                    isDark = isDark,
                )
            }

            // ── Command Input ──────────────────────────────────────────────
            CommandInputSection(
                command = command,
                onCommandChange = { command = it },
                onSend = {
                    if (command.isNotBlank() && !isRunning) {
                        chatViewModel.sendCommand(command)
                        command = ""
                    }
                },
                isRunning = isRunning,
                a11yConnected = a11yConnected,
                isDark = isDark,
            )

            // ── Quick Commands ─────────────────────────────────────────────
            QuickCommandsSection(
                commands = quickCommands,
                isRunning = isRunning,
                onCommand = { chatViewModel.sendCommand(it) },
                isDark = isDark,
            )

            // ── How it Works ───────────────────────────────────────────────
            HowItWorksCard(isDark = isDark)

            Spacer(modifier = Modifier.height(100.dp))
        }
    }
}

// ── Sub-components ──────────────────────────────────────────────────────────

@Composable
private fun HeroHeader(isDark: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(BrandViolet, BrandTeal)
                        )
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text("🤖", fontSize = 20.sp)
            }
            Column {
                Text(
                    text = "edgeClaw",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (isDark) Color(0xFFF1F5F9) else InkDeep,
                    letterSpacing = (-0.8).sp,
                )
                Text(
                    text = "AI phone control — powered by local vision",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isDark) SlateMuted else Color(0xFF6B7280),
                )
            }
        }
    }
}

@Composable
private fun StatusCard(
    modifier: Modifier = Modifier,
    icon: String,
    label: String,
    status: String,
    isActive: Boolean,
    actionLabel: String,
    onClick: () -> Unit,
    isDark: Boolean,
) {
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val scale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = if (isActive) 1.3f else 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = EaseInOut),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "dotScale",
    )

    val bgColor = if (isActive) {
        if (isDark) Color(0xFF042B1F) else Color(0xFFECFDF5)
    } else {
        if (isDark) Color(0xFF1C2333) else Color(0xFFF8FAFF)
    }
    val borderColor = if (isActive) {
        if (isDark) Color(0xFF10B981) else EmeraldGreen
    } else {
        if (isDark) Color(0xFF2A3655) else Color(0xFFE2E8F0)
    }

    Surface(
        modifier = modifier
            .border(BorderStroke(1.5.dp, borderColor), RoundedCornerShape(20.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        color = bgColor,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(icon, fontSize = 20.sp)
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .scale(scale)
                        .clip(CircleShape)
                        .background(if (isActive) EmeraldGreen else Color(0xFFEF4444)),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (isDark) SlateMuted else Color(0xFF6B7280),
            )
            Text(
                text = status,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = if (isActive) {
                    if (isDark) Color(0xFF34D399) else Color(0xFF065F46)
                } else {
                    if (isDark) Color(0xFFF87171) else Color(0xFFB91C1C)
                },
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        if (isActive) {
                            if (isDark) Color(0xFF064E3B) else Color(0xFFD1FAE5)
                        } else {
                            if (isDark) Color(0xFF1C2333) else Color(0xFFF3F4F6)
                        }
                    )
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (isActive) {
                        if (isDark) Color(0xFF34D399) else EmeraldGreen
                    } else {
                        if (isDark) SlateMuted else Color(0xFF6B7280)
                    },
                )
            }
        }
    }
}

@Composable
private fun SetupAlertCard(context: Context, isDark: Boolean) {
    val borderColor = if (isDark) Color(0xFF7C2D12) else Color(0xFFFEA27A)
    val bgColor = if (isDark) Color(0xFF2D1206) else Color(0xFFFFF7ED)

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = bgColor,
        border = BorderStroke(1.5.dp, borderColor),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(if (isDark) Color(0xFF7C2D12) else Color(0xFFFEE2C8)),
                contentAlignment = Alignment.Center,
            ) {
                Text("⚡", fontSize = 20.sp)
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Setup Required",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (isDark) Color(0xFFFB923C) else Color(0xFF92400E),
                )
                Text(
                    text = "Enable edgeClaw in Accessibility Settings to let it read your screen and perform actions.",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isDark) Color(0xFFFFEDD5) else Color(0xFF78350F),
                    lineHeight = 18.sp,
                )
                Button(
                    onClick = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isDark) Color(0xFF7C2D12) else Color(0xFFF97316),
                        contentColor = Color.White,
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.height(34.dp),
                    contentPadding = ButtonDefaults.TextButtonContentPadding,
                ) {
                    Text(
                        "Open Accessibility Settings →",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
private fun AiResponsePanel(
    isRunning: Boolean,
    turnStage: String?,
    streamingText: String,
    errorMsg: String?,
    onCancel: () -> Unit,
    isDark: Boolean,
) {
    val bgColor = when {
        errorMsg != null -> if (isDark) Color(0xFF2D0607) else Color(0xFFFFF1F2)
        isRunning        -> if (isDark) Color(0xFF1A1133) else Color(0xFFF5F3FF)
        else             -> if (isDark) Color(0xFF042B1F) else Color(0xFFECFDF5)
    }
    val borderColor = when {
        errorMsg != null -> if (isDark) Color(0xFF7F1D1D) else Color(0xFFFECACA)
        isRunning        -> if (isDark) Color(0xFF5B21B6) else Color(0xFFDDD6FE)
        else             -> if (isDark) EmeraldGreen else Color(0xFFA7F3D0)
    }

    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val alpha by infiniteTransition.animateFloat(
        initialValue = 0.3f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(700, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "dotAlpha",
    )

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = bgColor,
        border = BorderStroke(1.5.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when {
                    isRunning -> {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(BrandViolet)
                                .graphicsLayer { this.alpha = alpha },
                        )
                        Text(
                            text = turnStage ?: "Working…",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isDark) Color(0xFFC4B5FD) else Color(0xFF5B21B6),
                        )
                    }
                    errorMsg != null -> {
                        Text("❌", fontSize = 16.sp)
                        Text(
                            "Action failed",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isDark) Color(0xFFFCA5A5) else Color(0xFF991B1B),
                        )
                    }
                    else -> {
                        Text("✅", fontSize = 16.sp)
                        Text(
                            "Done",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isDark) Color(0xFF34D399) else Color(0xFF065F46),
                        )
                    }
                }

                Spacer(modifier = Modifier.weight(1f))

                if (isRunning) {
                    Button(
                        onClick = onCancel,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isDark) Color(0xFF3D1F8A) else Color(0xFFEDE9FE),
                            contentColor = if (isDark) Color(0xFFDDD6FE) else Color(0xFF4C1D95),
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.height(32.dp),
                        contentPadding = ButtonDefaults.TextButtonContentPadding,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(12.dp),
                                strokeWidth = 2.dp,
                                color = if (isDark) Color(0xFFDDD6FE) else BrandViolet,
                            )
                            Text(
                                "Stop",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }

            val displayText = when {
                errorMsg != null        -> errorMsg
                streamingText.isNotBlank() -> streamingText
                isRunning              -> turnStage ?: "Waiting for AI response…"
                else                   -> ""
            }
            if (displayText.isNotBlank()) {
                Text(
                    text = displayText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = when {
                        errorMsg != null -> if (isDark) Color(0xFFFEA2A2) else Color(0xFF7F1D1D)
                        isRunning        -> if (isDark) Color(0xFFDDD6FE) else Color(0xFF4C1D95)
                        else             -> if (isDark) Color(0xFFA7F3D0) else Color(0xFF065F46)
                    },
                    lineHeight = 22.sp,
                )
            }
        }
    }
}

@Composable
private fun CommandInputSection(
    command: String,
    onCommandChange: (String) -> Unit,
    onSend: () -> Unit,
    isRunning: Boolean,
    a11yConnected: Boolean,
    isDark: Boolean,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(BrandTeal),
            )
            Text(
                text = "Give a command",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = if (isDark) Color(0xFFF1F5F9) else InkDeep,
            )
        }

        Surface(
            shape = RoundedCornerShape(20.dp),
            color = if (isDark) Color(0xFF1C2333) else Color.White,
            border = BorderStroke(
                1.5.dp,
                if (command.isNotBlank()) {
                    BrandViolet.copy(alpha = 0.7f)
                } else {
                    if (isDark) Color(0xFF2A3655) else Color(0xFFE2E8F0)
                }
            ),
        ) {
            Column {
                OutlinedTextField(
                    value = command,
                    onValueChange = onCommandChange,
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = {
                        Text(
                            "e.g. Open YouTube and search for cats…",
                            color = if (isDark) Color(0xFF475569) else Color(0xFF9CA3AF),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    },
                    minLines = 2,
                    maxLines = 5,
                    enabled = !isRunning,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { onSend() }),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor   = Color.Transparent,
                        unfocusedBorderColor = Color.Transparent,
                        disabledBorderColor  = Color.Transparent,
                        focusedContainerColor   = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        disabledContainerColor  = Color.Transparent,
                        focusedTextColor    = if (isDark) Color(0xFFF1F5F9) else InkDeep,
                        unfocusedTextColor  = if (isDark) Color(0xFFCBD5E1) else InkDeep,
                    ),
                    shape = RoundedCornerShape(20.dp),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 10.dp, bottom = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (!a11yConnected) {
                        Text(
                            "⚠️ Enable Accessibility first",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFF97316),
                        )
                    } else {
                        Spacer(modifier = Modifier.weight(1f))
                    }

                    // Send button
                    val canSend = command.isNotBlank() && !isRunning
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (canSend) {
                                    Brush.horizontalGradient(
                                        listOf(BrandViolet, BrandTeal)
                                    )
                                } else {
                                    Brush.horizontalGradient(
                                        listOf(Color(0xFF334155), Color(0xFF334155))
                                    )
                                }
                            )
                            .clickable(enabled = canSend, onClick = onSend)
                            .padding(horizontal = 18.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (isRunning) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    color = Color.White,
                                    strokeWidth = 2.dp,
                                )
                            }
                            Text(
                                text = if (isRunning) "Running…" else "▶ Execute",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (canSend) Color.White else Color(0xFF64748B),
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickCommandsSection(
    commands: List<Pair<String, String>>,
    isRunning: Boolean,
    onCommand: (String) -> Unit,
    isDark: Boolean,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(BrandViolet),
            )
            Text(
                text = "Quick commands",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = if (isDark) Color(0xFFF1F5F9) else InkDeep,
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            commands.forEach { (emoji, cmd) ->
                Surface(
                    onClick = { onCommand(cmd) },
                    enabled = !isRunning,
                    shape = RoundedCornerShape(12.dp),
                    color = if (isDark) Color(0xFF1C2333) else Color.White,
                    border = BorderStroke(
                        1.dp,
                        if (isDark) Color(0xFF2A3655) else Color(0xFFE2E8F0)
                    ),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(emoji, fontSize = 14.sp)
                        Text(
                            text = cmd.take(28) + if (cmd.length > 28) "…" else "",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isDark) Color(0xFFCBD5E1) else InkDeep.copy(alpha = 0.8f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HowItWorksCard(isDark: Boolean) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = if (isDark) Color(0xFF0F0A2A) else Color(0xFF1E1B4B),
        border = BorderStroke(1.dp, if (isDark) Color(0xFF2D1F6E) else Color.Transparent),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("🤖", fontSize = 18.sp)
                Text(
                    text = "How it works",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
            }
            listOf(
                "🔓" to "Enable edgeClaw in Accessibility Settings",
                "💬" to "Type a command or pick a quick command above",
                "👁️" to "AI reads your screen and performs actions step-by-step",
                "📋" to "See live results here, or visit History tab for full logs",
            ).forEachIndexed { index, (emoji, text) ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF2D1F6E)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "${index + 1}",
                            color = Color(0xFFC4B5FD),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFBFB4F7),
                        lineHeight = 20.sp,
                    )
                }
            }
        }
    }
}
