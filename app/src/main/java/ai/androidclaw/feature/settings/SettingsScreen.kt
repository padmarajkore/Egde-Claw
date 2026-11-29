package ai.androidclaw.feature.settings

import ai.androidclaw.R
import ai.androidclaw.data.ProviderAuthMode
import ai.androidclaw.data.ProviderType
import ai.androidclaw.data.ThemePreference
import ai.androidclaw.ui.components.ClawCard
import ai.androidclaw.ui.components.ClawChoicePill
import ai.androidclaw.ui.components.ClawGreen
import ai.androidclaw.ui.components.ClawGreenMuted
import ai.androidclaw.ui.components.ClawInk
import ai.androidclaw.ui.components.ClawInkMuted
import ai.androidclaw.ui.components.ClawPage
import ai.androidclaw.ui.components.ClawPrimaryButton
import ai.androidclaw.ui.theme.BrandViolet
import ai.androidclaw.ui.theme.BrandTeal
import ai.androidclaw.ui.theme.EmeraldGreen
import ai.androidclaw.ui.theme.InkDeep
import ai.androidclaw.ui.theme.SlateMuted
import ai.androidclaw.ui.theme.SlateSubtle
import ai.androidclaw.ui.theme.SurfaceCardDark
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onOpenSetupGuide: (() -> Unit)? = null,
    onOpenDiagnostics: () -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val uriHandler = LocalUriHandler.current
    val isDark = androidx.compose.foundation.isSystemInDarkTheme()

    ClawPage(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {

            // ── Header ─────────────────────────────────────────────────────
            SettingsHeader(isDark = isDark)

            // ── Appearance Card ────────────────────────────────────────────
            SettingsSectionCard(title = "Appearance", icon = "🎨", isDark = isDark) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        ThemePreference.entries.forEach { preference ->
                            val selected = state.themePreference == preference
                            ThemePill(
                                label = preference.displayName,
                                emoji = when (preference) {
                                    ThemePreference.Light  -> "☀️"
                                    ThemePreference.Dark   -> "🌙"
                                    ThemePreference.System -> "💻"
                                },
                                selected = selected,
                                onClick = { viewModel.selectThemePreference(preference) },
                                isDark = isDark,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    StatusRow(
                        label = "Active",
                        value = state.themePreference.displayName,
                        isGood = true,
                        isDark = isDark,
                    )
                }
            }

            // ── Provider Card ──────────────────────────────────────────────
            ProviderCard(
                state = state,
                onOpenSetupGuide = onOpenSetupGuide,
                onSelectProvider = viewModel::selectProviderType,
                onBaseUrlChanged = viewModel::onBaseUrlChanged,
                onModelIdChanged = viewModel::onModelIdChanged,
                onTimeoutChanged = viewModel::onTimeoutChanged,
                onApiKeyChanged = viewModel::onApiKeyChanged,
                onClearApiKey = viewModel::clearStoredApiKey,
                onStartCodexSignIn = viewModel::startOpenAiCodexDeviceCodeSignIn,
                onCancelCodexSignIn = viewModel::cancelOpenAiCodexDeviceCodeSignIn,
                onClearCodexSignIn = viewModel::clearOpenAiCodexSignIn,
                onOpenVerificationUrl = { uriHandler.openUri(it) },
                onSave = viewModel::save,
                onTestConnection = viewModel::validateConnection,
                onTestRawConnection = viewModel::testRawConnection,
                onStartModelDownload = viewModel::startModelDownload,
                onDeleteLocalModel = viewModel::deleteLocalModel,
                isDark = isDark,
            )

            // ── Diagnostics Card ───────────────────────────────────────────
            SettingsSectionCard(title = "Diagnostics", icon = "🔬", isDark = isDark) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = state.buildPosture,
                        color = if (isDark) SlateMuted else SlateSubtle,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    ClawPrimaryButton(
                        text = "View App Diagnostics / Logs",
                        onClick = onOpenDiagnostics,
                        iconRes = R.drawable.ic_nav_health,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            // ── Developer Card ─────────────────────────────────────────────
            DeveloperCard(
                isDark = isDark,
                onLinkedIn = { uriHandler.openUri("https://www.linkedin.com/in/padmarajkore/") },
            )

            Spacer(modifier = Modifier.height(80.dp))
        }
    }
}

// ── Sub-components ───────────────────────────────────────────────────────────

@Composable
private fun SettingsHeader(isDark: Boolean) {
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
                Text("⚙️", fontSize = 22.sp)
            }
            Column {
                Text(
                    text = "Settings",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (isDark) Color(0xFFF1F5F9) else InkDeep,
                    letterSpacing = (-0.5).sp,
                )
                Text(
                    text = "Provider, appearance, and connection defaults",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isDark) SlateMuted else SlateSubtle,
                )
            }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    icon: String,
    isDark: Boolean,
    content: @Composable () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = if (isDark) SurfaceCardDark else Color.White,
        border = BorderStroke(1.dp, if (isDark) Color(0xFF2A3655) else Color(0xFFE2E8F0)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(
                            if (isDark) Color(0xFF1E293B) else Color(0xFFF3F4F6)
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(icon, fontSize = 17.sp)
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (isDark) Color(0xFFF1F5F9) else InkDeep,
                )
            }
            content()
        }
    }
}

@Composable
private fun ThemePill(
    label: String,
    emoji: String,
    selected: Boolean,
    onClick: () -> Unit,
    isDark: Boolean,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) {
            if (isDark) Color(0xFF2D1B4E) else Color(0xFFF3E8FF)
        } else {
            if (isDark) Color(0xFF1C2333) else Color(0xFFF8FAFF)
        },
        border = BorderStroke(
            if (selected) 1.5.dp else 1.dp,
            if (selected) BrandViolet else if (isDark) Color(0xFF2A3655) else Color(0xFFE2E8F0),
        ),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(emoji, fontSize = 18.sp)
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                color = if (selected) {
                    if (isDark) Color(0xFFDDD6FE) else BrandViolet
                } else {
                    if (isDark) SlateMuted else SlateSubtle
                },
            )
        }
    }
}

@Composable
private fun ProviderCard(
    state: SettingsUiState,
    onOpenSetupGuide: (() -> Unit)?,
    onSelectProvider: (ProviderType) -> Unit,
    onBaseUrlChanged: (String) -> Unit,
    onModelIdChanged: (String) -> Unit,
    onTimeoutChanged: (String) -> Unit,
    onApiKeyChanged: (String) -> Unit,
    onClearApiKey: () -> Unit,
    onStartCodexSignIn: () -> Unit,
    onCancelCodexSignIn: () -> Unit,
    onClearCodexSignIn: () -> Unit,
    onOpenVerificationUrl: (String) -> Unit,
    onSave: () -> Unit,
    onTestConnection: () -> Unit,
    onTestRawConnection: () -> Unit,
    onStartModelDownload: () -> Unit,
    onDeleteLocalModel: () -> Unit,
    isDark: Boolean,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = if (isDark) SurfaceCardDark else Color.White,
        border = BorderStroke(1.dp, if (isDark) Color(0xFF2A3655) else Color(0xFFE2E8F0)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Header row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(if (isDark) Color(0xFF1E293B) else Color(0xFFF3F4F6)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("🔌", fontSize = 17.sp)
                    }
                    Text(
                        text = "Provider",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (isDark) Color(0xFFF1F5F9) else InkDeep,
                    )
                }
                onOpenSetupGuide?.let { openGuide ->
                    Button(
                        onClick = openGuide,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isDark) Color(0xFF2D1B4E) else Color(0xFFF3E8FF),
                            contentColor = if (isDark) Color(0xFFDDD6FE) else BrandViolet,
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.height(34.dp),
                        contentPadding = ButtonDefaults.TextButtonContentPadding,
                    ) {
                        Text(
                            "Setup Guide",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            // Provider dropdown
            var dropdownExpanded by remember { mutableStateOf(false) }
            val fieldBorderColor = if (isDark) Color(0xFF2A3655) else Color(0xFFE2E8F0)

            Box(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = state.providerType.displayName,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Model Provider") },
                    trailingIcon = {
                        IconButton(onClick = { dropdownExpanded = !dropdownExpanded }) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_send_enter),
                                contentDescription = "Select provider",
                                modifier = Modifier
                                    .size(18.dp)
                                    .graphicsLayer { rotationZ = if (dropdownExpanded) 270f else 90f },
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { dropdownExpanded = !dropdownExpanded },
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor    = if (isDark) Color(0xFF131B2C) else Color(0xFFF9FAFB),
                        unfocusedContainerColor  = if (isDark) Color(0xFF131B2C) else Color(0xFFF9FAFB),
                        focusedBorderColor       = BrandViolet,
                        unfocusedBorderColor     = fieldBorderColor,
                        focusedLabelColor        = BrandViolet,
                        unfocusedLabelColor      = if (isDark) SlateMuted else SlateSubtle,
                        focusedTextColor         = if (isDark) Color(0xFFF1F5F9) else InkDeep,
                        unfocusedTextColor       = if (isDark) Color(0xFFCBD5E1) else InkDeep,
                    ),
                )
                DropdownMenu(
                    expanded = dropdownExpanded,
                    onDismissRequest = { dropdownExpanded = false },
                    modifier = Modifier
                        .fillMaxWidth(0.9f)
                        .background(if (isDark) Color(0xFF1C2333) else Color.White)
                        .border(BorderStroke(1.dp, fieldBorderColor), RoundedCornerShape(14.dp)),
                ) {
                    state.availableProviders.forEach { provider ->
                        val isSelected = state.providerType == provider
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = provider.displayName,
                                    color = if (isDark) Color(0xFFF1F5F9) else InkDeep,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                )
                            },
                            onClick = {
                                onSelectProvider(provider)
                                dropdownExpanded = false
                            },
                            modifier = Modifier.background(
                                if (isSelected) {
                                    if (isDark) Color(0xFF2D1B4E) else Color(0xFFF3E8FF)
                                } else Color.Transparent
                            ),
                        )
                    }
                }
            }

            // Connection status rows
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusRow("Active provider", state.activeProviderId, true, isDark,
                    Modifier.testTag("activeProviderText"))
                StatusRow(
                    "Network", state.networkSummary,
                    state.networkSummary.contains("connected", ignoreCase = true), isDark
                )
                StatusRow("Configured", state.configured.toString(), state.configured, isDark)
                state.connectionHint?.let {
                    Text(
                        text = it,
                        color = if (isDark) SlateMuted else SlateSubtle,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }

            // Local model manager
            if (state.providerType == ProviderType.LocalModel) {
                LocalModelSection(
                    state = state,
                    onStartModelDownload = onStartModelDownload,
                    onDeleteLocalModel = onDeleteLocalModel,
                    isDark = isDark,
                )
            }

            // Remote provider fields
            if (state.providerType.requiresRemoteSettings) {
                ProviderFields(
                    state = state,
                    onBaseUrlChanged = onBaseUrlChanged,
                    onModelIdChanged = onModelIdChanged,
                    onTimeoutChanged = onTimeoutChanged,
                    onApiKeyChanged = onApiKeyChanged,
                    onClearApiKey = onClearApiKey,
                    onStartCodexSignIn = onStartCodexSignIn,
                    onCancelCodexSignIn = onCancelCodexSignIn,
                    onClearCodexSignIn = onClearCodexSignIn,
                    onOpenVerificationUrl = onOpenVerificationUrl,
                    isDark = isDark,
                )
            }

            // Action buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ClawPrimaryButton(
                    text = "Save",
                    onClick = onSave,
                    enabled = !state.isValidatingConnection,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("saveProviderSettingsButton"),
                )
                ClawChoicePill(
                    text = if (state.isValidatingConnection) "Testing..." else "Test",
                    selected = false,
                    onClick = onTestConnection,
                    enabled = !state.isValidatingConnection,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("testProviderConnectionButton"),
                )
                ClawChoicePill(
                    text = "Raw HTTP",
                    selected = false,
                    onClick = onTestRawConnection,
                    enabled = !state.isValidatingConnection,
                    modifier = Modifier.weight(1f),
                )
            }

            state.statusMessage?.let { message ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (state.lastValidationSucceeded) EmeraldGreen else Color(0xFFF97316)),
                    )
                    Text(
                        text = message,
                        modifier = Modifier.testTag("settingsStatusMessage"),
                        color = if (state.lastValidationSucceeded) {
                            if (isDark) Color(0xFF34D399) else EmeraldGreen
                        } else {
                            if (isDark) Color(0xFFFB923C) else Color(0xFF92400E)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
private fun LocalModelSection(
    state: SettingsUiState,
    onStartModelDownload: () -> Unit,
    onDeleteLocalModel: () -> Unit,
    isDark: Boolean,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isDark) Color(0xFF131B2C) else Color(0xFFF8FAFF),
        border = BorderStroke(1.dp, if (isDark) Color(0xFF2A3655) else Color(0xFFE2E8F0)),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Local Model Manager",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = if (isDark) Color(0xFFF1F5F9) else InkDeep,
            )
            Text(
                text = "Download the MAI-UI 2B model (~1.6 GB) to run agent tasks locally on your device.",
                style = MaterialTheme.typography.bodySmall,
                color = if (isDark) SlateMuted else SlateSubtle,
                lineHeight = 18.sp,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (state.localModelDownloading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        color = BrandViolet,
                        strokeWidth = 2.dp,
                    )
                }
                Text(
                    text = state.localModelDownloadStatusText ?: "Ready to download",
                    color = if (state.localModelDownloaded) EmeraldGreen else if (isDark) SlateMuted else SlateSubtle,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f),
                )
                when {
                    !state.localModelDownloaded && !state.localModelDownloading -> {
                        ClawPrimaryButton(
                            text = "Download",
                            onClick = onStartModelDownload,
                            modifier = Modifier.testTag("downloadLocalModelButton"),
                        )
                    }
                    state.localModelDownloaded -> {
                        ClawChoicePill(
                            text = "Delete",
                            selected = false,
                            onClick = onDeleteLocalModel,
                            modifier = Modifier.testTag("deleteLocalModelButton"),
                        )
                    }
                    state.localModelDownloading -> {
                        ClawChoicePill(
                            text = "Cancel",
                            selected = false,
                            onClick = onDeleteLocalModel,
                            modifier = Modifier.testTag("cancelLocalModelDownloadButton"),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProviderFields(
    state: SettingsUiState,
    onBaseUrlChanged: (String) -> Unit,
    onModelIdChanged: (String) -> Unit,
    onTimeoutChanged: (String) -> Unit,
    onApiKeyChanged: (String) -> Unit,
    onClearApiKey: () -> Unit,
    onStartCodexSignIn: () -> Unit,
    onCancelCodexSignIn: () -> Unit,
    onClearCodexSignIn: () -> Unit,
    onOpenVerificationUrl: (String) -> Unit,
    isDark: Boolean,
) {
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor    = if (isDark) Color(0xFF131B2C) else Color(0xFFF9FAFB),
        unfocusedContainerColor  = if (isDark) Color(0xFF131B2C) else Color(0xFFF9FAFB),
        focusedBorderColor       = BrandViolet,
        unfocusedBorderColor     = if (isDark) Color(0xFF2A3655) else Color(0xFFE2E8F0),
        focusedLabelColor        = BrandViolet,
        unfocusedLabelColor      = if (isDark) SlateMuted else SlateSubtle,
        focusedTextColor         = if (isDark) Color(0xFFF1F5F9) else InkDeep,
        unfocusedTextColor       = if (isDark) Color(0xFFCBD5E1) else InkDeep,
    )

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = state.baseUrl,
            onValueChange = onBaseUrlChanged,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("providerBaseUrlField"),
            label = { Text("Base URL") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = fieldColors,
        )
        OutlinedTextField(
            value = state.modelId,
            onValueChange = onModelIdChanged,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("providerModelIdField"),
            label = { Text("Model ID") },
            placeholder = { Text("e.g., MAI-UI-2B.f16.gguf", color = if (isDark) Color(0xFF475569) else Color(0xFF9CA3AF)) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = fieldColors,
        )
        OutlinedTextField(
            value = state.timeoutSeconds,
            onValueChange = onTimeoutChanged,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("providerTimeoutField"),
            label = { Text("Timeout (seconds)") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = fieldColors,
        )
        when (state.authMode) {
            ProviderAuthMode.None -> Unit
            ProviderAuthMode.ApiKey -> {
                OutlinedTextField(
                    value = state.apiKeyDraft,
                    onValueChange = onApiKeyChanged,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("providerApiKeyField"),
                    label = {
                        Text(
                            if (state.hasStoredApiKey) "API key (leave blank to keep stored)" else "API key"
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = fieldColors,
                )
                if (state.hasStoredApiKey) {
                    ClawChoicePill(
                        text = "Clear stored API key",
                        selected = false,
                        onClick = onClearApiKey,
                        modifier = Modifier.testTag("clearStoredApiKeyButton"),
                    )
                }
            }
            ProviderAuthMode.OpenAiCodexDeviceCode -> {
                Text(
                    text = if (state.hasOAuthCredential) {
                        "Signed in: ${state.oAuthProfileLabel.orEmpty()}"
                    } else {
                        "OpenAI Codex requires device-code sign-in."
                    },
                    modifier = Modifier.testTag("openAiCodexAuthStatus"),
                    color = if (isDark) SlateMuted else SlateSubtle,
                    style = MaterialTheme.typography.bodyMedium,
                )
                state.oAuthExpiresAtText?.let {
                    Text(it, color = if (isDark) SlateMuted else SlateSubtle, style = MaterialTheme.typography.bodyMedium)
                }
                state.deviceCodeUserCode?.let { code ->
                    Text(
                        text = "Code: $code",
                        modifier = Modifier.testTag("openAiCodexDeviceCode"),
                        color = if (isDark) Color(0xFFF1F5F9) else InkDeep,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                state.deviceCodeVerificationUrl?.let { url ->
                    Text(
                        text = url,
                        modifier = Modifier.testTag("openAiCodexVerificationUrl"),
                        color = if (isDark) SlateMuted else SlateSubtle,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ClawPrimaryButton(
                        text = if (state.isSigningInWithOpenAiCodex) "Signing in..." else "Sign in with OpenAI",
                        onClick = onStartCodexSignIn,
                        enabled = !state.isSigningInWithOpenAiCodex,
                        modifier = Modifier.testTag("openAiCodexSignInButton"),
                    )
                    state.deviceCodeVerificationUrl?.let { url ->
                        ClawChoicePill(
                            text = "Open verification page",
                            selected = false,
                            onClick = { onOpenVerificationUrl(url) },
                            modifier = Modifier.testTag("openAiCodexOpenVerificationButton"),
                        )
                    }
                    if (state.isSigningInWithOpenAiCodex) {
                        ClawChoicePill(
                            text = "Cancel",
                            selected = false,
                            onClick = onCancelCodexSignIn,
                            modifier = Modifier.testTag("openAiCodexCancelSignInButton"),
                        )
                    }
                    if (state.hasOAuthCredential) {
                        ClawChoicePill(
                            text = "Clear sign-in",
                            selected = false,
                            onClick = onClearCodexSignIn,
                            modifier = Modifier.testTag("clearOpenAiCodexSignInButton"),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusRow(
    label: String,
    value: String,
    isGood: Boolean,
    isDark: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(
                    if (isGood) EmeraldGreen else Color(0xFFF97316)
                ),
        )
        Text(
            text = label,
            color = if (isDark) SlateMuted else SlateSubtle,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.widthIn(min = 100.dp),
        )
        Text(
            text = value,
            color = if (isGood) {
                if (isDark) Color(0xFF34D399) else Color(0xFF065F46)
            } else {
                if (isDark) Color(0xFFFB923C) else Color(0xFF92400E)
            },
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun DeveloperCard(isDark: Boolean, onLinkedIn: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = if (isDark) Color(0xFF0F0A2A) else Color(0xFF1E1B4B),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(listOf(BrandViolet, BrandTeal))
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("👨‍💻", fontSize = 24.sp)
                }
                Column {
                    Text(
                        text = "Developer",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFFBFB4F7),
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "PADAMARAJ KORE",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                        letterSpacing = 0.5.sp,
                    )
                    Text(
                        text = "Creator of edgeClaw",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFBFB4F7),
                    )
                }
            }
            Text(
                text = "Connect on LinkedIn to get updates, share feedback, or collaborate on future features of edgeClaw.",
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFBFB4F7),
                lineHeight = 18.sp,
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        Brush.horizontalGradient(listOf(Color(0xFF0A66C2), Color(0xFF1DA1F2)))
                    )
                    .clickable(onClick = onLinkedIn)
                    .padding(vertical = 13.dp),
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("🔗", fontSize = 16.sp)
                    Text(
                        text = "Connect on LinkedIn",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                }
            }
        }
    }
}
