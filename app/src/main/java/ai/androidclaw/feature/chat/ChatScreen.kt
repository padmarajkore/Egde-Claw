package ai.androidclaw.feature.chat

import ai.androidclaw.R
import ai.androidclaw.ui.components.ClawActionPill
import ai.androidclaw.ui.components.ClawBlueSoft
import ai.androidclaw.ui.components.ClawCard
import ai.androidclaw.ui.components.ClawCardBackground
import ai.androidclaw.ui.components.ClawGreen
import ai.androidclaw.ui.components.ClawInk
import ai.androidclaw.ui.components.clawSubtleText
import ai.androidclaw.ui.components.clawGreenText
import ai.androidclaw.ui.components.ClawMintSoft
import ai.androidclaw.ui.components.ClawPage
import ai.androidclaw.ui.components.ClawScreenHeader
import ai.androidclaw.ui.components.clawPrimaryText
import ai.androidclaw.ui.components.clawBodyText
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.collect
import java.io.File

private val ChatChipMaxWidth = 160.dp
private val SelectedSessionChipMaxWidth = 128.dp
private val SessionChipMaxWidth = 92.dp

@Composable
fun ChatScreen(viewModel: ChatViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var renameDraft by rememberSaveable(state.currentSessionId) { mutableStateOf(state.sessionTitle) }
    var pendingExport by remember { mutableStateOf<ChatExportPayload?>(null) }
    var showSearchDialog by rememberSaveable { mutableStateOf(false) }
    var showShareDialog by rememberSaveable { mutableStateOf(false) }
    var showUsageDialog by rememberSaveable { mutableStateOf(false) }
    var showMoreFeatures by rememberSaveable { mutableStateOf(false) }
    val messageListState = rememberLazyListState()
    val exportLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.StartActivityForResult(),
        ) { result ->
            val payload = pendingExport
            pendingExport = null
            if (payload == null) return@rememberLauncherForActivityResult
            if (result.resultCode != Activity.RESULT_OK) {
                viewModel.onExportCancelled()
                return@rememberLauncherForActivityResult
            }
            val uri = result.data?.data
            if (uri == null) {
                viewModel.onExternalActionFailed("Failed to export ${payload.fileName}: no file destination selected.")
                return@rememberLauncherForActivityResult
            }
            runCatching {
                writeExportPayload(context, uri, payload)
            }.onSuccess {
                viewModel.onExternalActionCompleted("Saved ${payload.fileName}.")
            }.onFailure { error ->
                viewModel.onExternalActionFailed(
                    "Failed to export ${payload.fileName}: ${error.message ?: "unknown error"}.",
                )
            }
        }

    LaunchedEffect(state.sessionTitle, state.currentSessionId) {
        renameDraft = state.sessionTitle
    }

    LaunchedEffect(state.highlightedMessageId, state.messages) {
        val highlightedMessageId = state.highlightedMessageId ?: return@LaunchedEffect
        val targetIndex = state.messages.indexOfFirst { it.id == highlightedMessageId }
        if (targetIndex >= 0) {
            val leadingItemCount = if (state.compactedHiddenMessageCount > 0) 1 else 0
            messageListState.animateScrollToItem(targetIndex + leadingItemCount)
        }
    }

    LaunchedEffect(state.messages.size, state.isRunning, state.activeTurnStage, state.highlightedMessageId) {
        if (state.highlightedMessageId != null || state.messages.isEmpty()) {
            return@LaunchedEffect
        }
        val streamingItemVisible = state.streamingAssistantText.isNotBlank() || state.activeTurnStage != null
        val leadingItemCount = if (state.compactedHiddenMessageCount > 0) 1 else 0
        val targetIndex =
            leadingItemCount +
                if (streamingItemVisible) {
                    state.messages.size
                } else {
                    state.messages.lastIndex
                }
        messageListState.animateScrollToItem(targetIndex)
    }

    LaunchedEffect(viewModel, context) {
        viewModel.actions.collect { action ->
            when (action) {
                is ChatExternalAction.ExportDocument -> {
                    pendingExport = action.payload
                    exportLauncher.launch(createExportDocumentIntent(action.payload))
                }

                is ChatExternalAction.ShareText -> {
                    launchShareText(context, action)
                }

                is ChatExternalAction.ShareFile -> {
                    runCatching {
                        val uri = writeShareFile(context, action.payload)
                        launchShareFile(context, action.payload, uri)
                    }.onFailure { error ->
                        viewModel.onExternalActionFailed(
                            "Failed to share ${action.payload.fileName}: ${error.message ?: "unknown error"}.",
                        )
                    }
                }
            }
        }
    }

    ClawPage(modifier = Modifier.fillMaxSize()) {
        val isDark = isSystemInDarkTheme()
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(16.dp)
                    .testTag("chatScreen"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ClawScreenHeader(
                iconRes = R.drawable.ic_launcher,
                title = state.sessionTitle.ifBlank { "Loading session..." },
                subtitle = "Active session",
                titleTestTag = "chatHeading",
                iconTint = null,
            )
            Text(
                "Session",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = clawSubtleText(),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = renameDraft,
                    onValueChange = { renameDraft = it },
                    modifier = Modifier.weight(1f),
                    label = { SingleLineText("Session title") },
                    singleLine = true,
                    enabled = !state.isRunning,
                    colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = if (isDark) Color(0xFF9F75FF) else Color(0xFF7C3AED),
                        unfocusedBorderColor = if (isDark) Color(0xFF2A3655) else Color(0xFFE2E8F0),
                        focusedLabelColor = if (isDark) Color(0xFF9F75FF) else Color(0xFF7C3AED),
                        unfocusedLabelColor = if (isDark) Color(0xFF64748B) else Color(0xFF9CA3AF),
                        focusedTextColor = if (isDark) Color(0xFFF1F5F9) else Color(0xFF1E293B),
                        unfocusedTextColor = if (isDark) Color(0xFFCBD5E1) else Color(0xFF1E293B),
                        focusedContainerColor = if (isDark) Color(0xFF131B2C) else Color(0xFFF9FAFB),
                        unfocusedContainerColor = if (isDark) Color(0xFF131B2C) else Color(0xFFF9FAFB),
                    ),
                )
                ClawActionPill(
                    text = "Rename",
                    onClick = { viewModel.renameCurrentSession(renameDraft) },
                    enabled = state.currentSessionId.isNotBlank() && !state.isRunning,
                )
                ClawActionPill(
                    text = "Archive",
                    onClick = viewModel::archiveCurrentSession,
                    enabled = state.canArchiveCurrentSession && !state.isRunning,
                )
            }
            state.providerNotice?.let { providerNotice ->
                ClawCard(containerColor = ClawMintSoft) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "Provider",
                            style = MaterialTheme.typography.labelMedium,
                            color = clawGreenText(),
                        )
                        Text(
                            text = providerNotice,
                            style = MaterialTheme.typography.bodyMedium,
                            color = clawBodyText(),
                        )
                    }
                }
            }
            state.noticeMessage?.let { noticeMessage ->
                ClawCard(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .semantics { liveRegion = LiveRegionMode.Polite },
                    containerColor = ClawMintSoft,
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "Status",
                            style = MaterialTheme.typography.labelMedium,
                            color = clawGreenText(),
                        )
                        Text(
                            text = noticeMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = clawBodyText(),
                        )
                    }
                }
            }
            state.errorMessage?.let { errorMessage ->
                ClawCard(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .semantics { liveRegion = LiveRegionMode.Assertive },
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Turn failed",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                        Text(
                            text = errorMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = clawBodyText(),
                        )
                        if (state.canRetryLastFailedTurn) {
                            Button(onClick = viewModel::retryLastFailedTurn) {
                                Text("Retry")
                            }
                        }
                    }
                }
            }
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(end = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(state.sessions, key = { it.id }) { session ->
                    val sessionLabelMaxWidth =
                        if (session.isSelected) {
                            SelectedSessionChipMaxWidth
                        } else {
                            SessionChipMaxWidth
                        }
                    ClawActionPill(
                        text = session.title,
                        onClick = { viewModel.switchSession(session.id) },
                        modifier = Modifier.widthIn(max = sessionLabelMaxWidth),
                        selected = session.isSelected,
                        enabled = !state.isRunning,
                    )
                }
                item {
                    ClawActionPill(
                        text = "New session",
                        onClick = { viewModel.createNewSession("Session ${state.sessions.size + 1}") },
                        enabled = !state.isRunning,
                    )
                }
            }
            LazyColumn(
                modifier = Modifier.weight(1f),
                state = messageListState,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (state.compactedHiddenMessageCount > 0) {
                    item(key = "compact-summary") {
                        ClawCard(containerColor = ClawMintSoft) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = "Session compacted",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                state.sessionSummary?.takeIf { it.isNotBlank() }?.let { summary ->
                                    ChatRichText(
                                        text = summary,
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                                Text(
                                    text = "${state.compactedHiddenMessageCount} older messages hidden behind this summary.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
                if (
                    state.messages.isEmpty() &&
                    state.compactedHiddenMessageCount == 0 &&
                    state.streamingAssistantText.isBlank() &&
                    !state.isRunning
                ) {
                    item(key = "empty-chat") {
                        ClawCard(containerColor = ClawMintSoft) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = "No messages yet",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    text = "Start a conversation, run a slash command, or export/share the current session once it has content.",
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                        }
                    }
                }
                items(state.messages, key = { it.id }) { message ->
                    val appearance =
                        messageAppearance(
                            role = message.role,
                            isHighlighted = message.id == state.highlightedMessageId,
                        )
                    MessageBubble(
                        message = message,
                        appearance = appearance,
                    )
                }
                if (state.streamingAssistantText.isNotBlank() || (state.isRunning && state.activeTurnStage != null)) {
                    item(key = "streaming-assistant") {
                        ClawCard(containerColor = ClawBlueSoft) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = "edgeClaw",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                )
                                state.activeTurnStage?.let { stage ->
                                    Text(
                                        text = stage,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                ChatRichText(
                                    text = state.streamingAssistantText.ifBlank { "Working..." },
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        color = clawBodyText()
                                    ),
                                )
                            }
                        }
                    }
                }
            }
            if (state.isRunning) {
                ClawCard {
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val runningStateDescription =
                            state.activeTurnStage ?: if (state.isCancelling) "Cancelling..." else "Waiting for response"
                        CircularProgressIndicator(
                            modifier =
                                Modifier
                                    .size(20.dp)
                                    .semantics { stateDescription = runningStateDescription },
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = runningStateDescription,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium,
                            color = clawBodyText(),
                        )
                        Button(
                            onClick = viewModel::cancelActiveTurn,
                            enabled = !state.isCancelling,
                        ) {
                            Text(if (state.isCancelling) "Cancelling" else "Cancel")
                        }
                    }
                }
            }
            val canSendDraft = !state.isRunning && state.draft.isNotBlank()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                OutlinedTextField(
                    value = state.draft,
                    onValueChange = viewModel::onDraftChanged,
                    modifier = Modifier.weight(1f),
                    placeholder = { SingleLineText("Message or slash command") },
                    minLines = 1,
                    maxLines = 4,
                    enabled = !state.isRunning,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions =
                        KeyboardActions(
                            onSend = {
                                if (canSendDraft) {
                                    viewModel.sendCurrentDraft()
                                }
                            },
                        ),
                )
                ComposerIconButton(
                    iconRes = R.drawable.ic_send_enter,
                    contentDescription = "Send message",
                    onClick = viewModel::sendCurrentDraft,
                    enabled = canSendDraft,
                    accentColor = ClawGreen,
                    accentContentColor = Color.White,
                )
                ComposerIconButton(
                    iconRes = R.drawable.ic_plus_circle,
                    contentDescription =
                        if (showMoreFeatures) {
                            "Hide more features"
                        } else {
                            "Show more features"
                        },
                    selected = showMoreFeatures,
                    enabled = !state.isRunning,
                    onClick = { showMoreFeatures = !showMoreFeatures },
                    accentColor = ClawInk,
                )
            }
            if (showMoreFeatures) {
                MoreFeaturesPanel(
                    state = state,
                    onSearch = { showSearchDialog = true },
                    onShare = { showShareDialog = true },
                    onUsage = { showUsageDialog = true },
                    onCompact = {
                        viewModel.compactCurrentSession()
                        showMoreFeatures = false
                    },
                    onSlashCommand = { command ->
                        viewModel.onDraftChanged("$command ")
                        showMoreFeatures = false
                    },
                )
            }
        }
    }

    if (showSearchDialog) {
        SearchHistoryDialog(
            state = state,
            onQueryChanged = viewModel::onSearchQueryChanged,
            onRunSearch = viewModel::runSearch,
            onClearSearch = viewModel::clearSearch,
            onOpenResult = { result ->
                viewModel.openSearchResult(result)
                showSearchDialog = false
            },
            onDismiss = { showSearchDialog = false },
        )
    }

    if (showShareDialog) {
        ShareSessionDialog(
            state = state,
            onExport = { format ->
                showShareDialog = false
                viewModel.exportCurrentSession(format)
            },
            onShareText = {
                showShareDialog = false
                viewModel.shareCurrentSessionAsText()
            },
            onShareFile = {
                showShareDialog = false
                viewModel.shareCurrentSessionAsFile(ChatExportFormat.Markdown)
            },
            onDismiss = { showShareDialog = false },
        )
    }

    if (showUsageDialog) {
        UsageDialog(
            usageSummary = state.sessionUsageSummary,
            sessionSummary = state.sessionSummary,
            onDismiss = { showUsageDialog = false },
        )
    }
}

@Composable
private fun MessageBubble(
    message: ChatMessageUi,
    appearance: MessageAppearance,
) {
    ClawCard(containerColor = appearance.containerColor) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            MessageAvatar(appearance = appearance)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = appearance.label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = appearance.labelColor,
                    )
                    Text(
                        text = message.timeText,
                        style = MaterialTheme.typography.bodySmall,
                        color = clawSubtleText(),
                    )
                }
                ChatRichText(
                    text = message.text,
                    style =
                        MaterialTheme.typography.bodyLarge.copy(
                            color = appearance.contentColor,
                        ),
                )
            }
        }
    }
}

@Composable
private fun MessageAvatar(appearance: MessageAppearance) {
    Box(
        modifier =
            Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(appearance.avatarBackground),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = appearance.avatarText,
            color = appearance.labelColor,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun ComposerIconButton(
    iconRes: Int,
    contentDescription: String,
    enabled: Boolean,
    selected: Boolean = false,
    accentColor: Color = ClawInk,
    accentContentColor: Color = Color.White,
    onClick: () -> Unit,
) {
    val containerColor =
        when {
            !enabled -> MaterialTheme.colorScheme.surfaceVariant
            selected -> MaterialTheme.colorScheme.primaryContainer
            else -> accentColor
        }
    val iconColor =
        when {
            !enabled -> MaterialTheme.colorScheme.onSurfaceVariant
            selected -> MaterialTheme.colorScheme.onPrimaryContainer
            else -> accentContentColor
        }
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier =
            Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(containerColor),
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = contentDescription,
            tint = iconColor,
            modifier = Modifier.size(24.dp),
        )
    }
}

@Composable
private fun MoreFeaturesPanel(
    state: ChatUiState,
    onSearch: () -> Unit,
    onShare: () -> Unit,
    onUsage: () -> Unit,
    onCompact: () -> Unit,
    onSlashCommand: (String) -> Unit,
) {
    ClawCard {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 116.dp)
                    .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "More features",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.secondary,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AssistChip(
                    onClick = onSearch,
                    label = { SingleLineText("Search") },
                    enabled = !state.isRunning,
                )
                AssistChip(
                    onClick = onShare,
                    label = { SingleLineText("Share") },
                    enabled = state.currentSessionId.isNotBlank() && !state.isRunning,
                )
                AssistChip(
                    onClick = onUsage,
                    label = { SingleLineText("Usage") },
                )
                AssistChip(
                    onClick = onCompact,
                    label = { SingleLineText("Compact") },
                    enabled = state.canCompactCurrentSession && !state.isRunning,
                )
            }
            if (state.slashCommands.isNotEmpty()) {
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(state.slashCommands, key = { it }) { command ->
                        AssistChip(
                            onClick = { onSlashCommand(command) },
                            label = { CompactChipText(command, maxWidth = ChatChipMaxWidth) },
                            enabled = !state.isRunning,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchHistoryDialog(
    state: ChatUiState,
    onQueryChanged: (String) -> Unit,
    onRunSearch: () -> Unit,
    onClearSearch: () -> Unit,
    onOpenResult: (ChatSearchResultUi) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Search history") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = onQueryChanged,
                    modifier = Modifier.fillMaxWidth(),
                    label = { SingleLineText("Search sessions and messages") },
                    singleLine = true,
                    enabled = !state.isRunning,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onRunSearch,
                        enabled = !state.isRunning,
                    ) {
                        Text("Search")
                    }
                    TextButton(
                        onClick = onClearSearch,
                        enabled = !state.isRunning && (state.searchQuery.isNotBlank() || state.searchResults.isNotEmpty()),
                    ) {
                        Text("Clear")
                    }
                }
                if (state.searchResults.isEmpty()) {
                    Text(
                        text = "No results to show.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 280.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(state.searchResults, key = { "${it.sessionId}:${it.messageId}:${it.preview}" }) { result ->
                            Button(
                                onClick = { onOpenResult(result) },
                                modifier = Modifier.fillMaxWidth(),
                                enabled = !state.isRunning,
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text("${result.matchType}: ${result.sessionTitle}")
                                    Text(
                                        text = result.preview,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Done")
            }
        },
    )
}

@Composable
private fun ShareSessionDialog(
    state: ChatUiState,
    onExport: (ChatExportFormat) -> Unit,
    onShareText: () -> Unit,
    onShareFile: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Share") },
        text = {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AssistChip(
                    onClick = { onExport(ChatExportFormat.Text) },
                    label = { SingleLineText("Export TXT") },
                    enabled = state.currentSessionId.isNotBlank() && !state.isRunning,
                )
                AssistChip(
                    onClick = { onExport(ChatExportFormat.Markdown) },
                    label = { SingleLineText("Export MD") },
                    enabled = state.currentSessionId.isNotBlank() && !state.isRunning,
                )
                AssistChip(
                    onClick = { onExport(ChatExportFormat.Json) },
                    label = { SingleLineText("Export JSON") },
                    enabled = state.currentSessionId.isNotBlank() && !state.isRunning,
                )
                AssistChip(
                    onClick = onShareText,
                    label = { SingleLineText("Share text") },
                    enabled = state.currentSessionId.isNotBlank() && !state.isRunning,
                )
                AssistChip(
                    onClick = onShareFile,
                    label = { SingleLineText("Share file") },
                    enabled = state.currentSessionId.isNotBlank() && !state.isRunning,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Done")
            }
        },
    )
}

@Composable
private fun UsageDialog(
    usageSummary: String?,
    sessionSummary: String?,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Usage") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = usageSummary ?: "No token usage recorded for this session yet.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                sessionSummary?.takeIf { it.isNotBlank() }?.let { summary ->
                    Text(
                        text = "Session summary",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Done")
            }
        },
    )
}

@Composable
private fun SingleLineText(
    text: String,
    maxWidth: Dp? = null,
) {
    Text(
        text = text,
        modifier = if (maxWidth == null) Modifier else Modifier.widthIn(max = maxWidth),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun CompactChipText(
    text: String,
    maxWidth: Dp? = null,
) {
    Text(
        text = text,
        modifier = if (maxWidth == null) Modifier else Modifier.widthIn(max = maxWidth),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        style = MaterialTheme.typography.labelMedium,
    )
}

private fun createExportDocumentIntent(payload: ChatExportPayload): Intent =
    Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
        addCategory(Intent.CATEGORY_OPENABLE)
        type = payload.mimeType
        putExtra(Intent.EXTRA_TITLE, payload.fileName)
    }

private fun writeExportPayload(
    context: Context,
    uri: Uri,
    payload: ChatExportPayload,
) {
    context.contentResolver.openOutputStream(uri)?.bufferedWriter().use { writer ->
        requireNotNull(writer) { "Unable to open destination for ${payload.fileName}" }
        writer.write(payload.content)
    }
}

private fun launchShareText(
    context: Context,
    action: ChatExternalAction.ShareText,
) {
    val intent =
        Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, action.subject)
            putExtra(Intent.EXTRA_TEXT, action.text)
        }
    context.startActivity(Intent.createChooser(intent, "Share session"))
}

private fun writeShareFile(
    context: Context,
    payload: ChatExportPayload,
): Uri {
    val exportDirectory = File(context.cacheDir, "chat-exports").apply { mkdirs() }
    val exportFile = File(exportDirectory, payload.fileName)
    exportFile.writeText(payload.content)
    return FileProvider.getUriForFile(
        context,
        "${context.packageName}.chat-export-provider",
        exportFile,
    )
}

private fun launchShareFile(
    context: Context,
    payload: ChatExportPayload,
    uri: Uri,
) {
    val intent =
        Intent(Intent.ACTION_SEND).apply {
            type = payload.mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, payload.fileName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    context.startActivity(Intent.createChooser(intent, "Share session file"))
}

private data class MessageAppearance(
    val label: String,
    val containerColor: Color,
    val labelColor: Color,
    val contentColor: Color,
    val avatarBackground: Color,
    val avatarText: String,
)

@Composable
private fun messageAppearance(
    role: String,
    isHighlighted: Boolean,
): MessageAppearance {
    val isDark = isSystemInDarkTheme()
    val base =
        when (role.lowercase()) {
            "user" ->
                MessageAppearance(
                    label = "You",
                    containerColor = if (isDark) Color(0xFF0D2B20) else Color(0xFFECFDF5),
                    labelColor = if (isDark) Color(0xFF34D399) else Color(0xFF059669),
                    contentColor = if (isDark) Color(0xFFD1FAE5) else Color(0xFF064E3B),
                    avatarBackground = if (isDark) Color(0xFF064E3B) else Color(0xFFD1FAE5),
                    avatarText = "U",
                )
            "assistant" ->
                MessageAppearance(
                    label = "edgeClaw",
                    containerColor = if (isDark) Color(0xFF1C2333) else Color(0xFFFFFFFF),
                    labelColor = if (isDark) Color(0xFF9F75FF) else Color(0xFF7C3AED),
                    contentColor = if (isDark) Color(0xFFE2E8F0) else Color(0xFF1E293B),
                    avatarBackground = if (isDark) Color(0xFF2D1B4E) else Color(0xFFF3E8FF),
                    avatarText = "AI",
                )
            "tool_call" ->
                MessageAppearance(
                    label = "Tool Call",
                    containerColor = if (isDark) Color(0xFF0D1E40) else Color(0xFFEFF6FF),
                    labelColor = if (isDark) Color(0xFF60A5FA) else Color(0xFF1D4ED8),
                    contentColor = if (isDark) Color(0xFFBFDBFE) else Color(0xFF1E3A5F),
                    avatarBackground = if (isDark) Color(0xFF1E3A5F) else Color(0xFFDBEAFE),
                    avatarText = "⚙",
                )
            "tool_result" ->
                MessageAppearance(
                    label = "Tool Result",
                    containerColor = if (isDark) Color(0xFF0B2215) else Color(0xFFF0FDF4),
                    labelColor = if (isDark) Color(0xFF4ADE80) else Color(0xFF15803D),
                    contentColor = if (isDark) Color(0xFFBBF7D0) else Color(0xFF14532D),
                    avatarBackground = if (isDark) Color(0xFF14532D) else Color(0xFFBBF7D0),
                    avatarText = "✓",
                )
            "system" ->
                MessageAppearance(
                    label = "System",
                    containerColor = if (isDark) Color(0xFF2D1008) else Color(0xFFFFF7ED),
                    labelColor = if (isDark) Color(0xFFFB923C) else Color(0xFF9A3412),
                    contentColor = if (isDark) Color(0xFFFED7AA) else Color(0xFF7C2D12),
                    avatarBackground = if (isDark) Color(0xFF7C2D12) else Color(0xFFFEDCBD),
                    avatarText = "!",
                )
            else ->
                MessageAppearance(
                    label = role,
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    avatarBackground = MaterialTheme.colorScheme.surfaceVariant,
                    avatarText = "?",
                )
        }
    return if (isHighlighted) {
        base.copy(
            containerColor = if (isDark) Color(0xFF0D1E40) else Color(0xFFEFF6FF)
        )
    } else {
        base
    }
}
