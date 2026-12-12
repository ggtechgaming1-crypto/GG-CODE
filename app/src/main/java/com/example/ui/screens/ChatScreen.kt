package com.example.ui.screens
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.runtime.remember
import com.example.voice.VoiceUiState
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.rounded.Mic

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.ApiProvider
import com.example.data.ChatAttachment
import com.example.data.ChatMessage
import com.example.data.MessageRole
import com.example.data.ReasoningEffort
import com.example.data.ToolCallStatus
import com.example.network.GitHubUploader
import com.example.service.LlmServerStatus
import com.example.service.LocalLlmState
import com.example.ui.components.MarkdownMessageContent
import com.example.ui.components.ThinkingCollapsibleBox
import com.example.ui.components.ToolApprovalDialog
import com.example.ui.components.ToolCallStatusCard
import com.example.ui.components.PermissionHelper
import com.example.ui.components.LiveWebPreviewDialog
import androidx.compose.material.icons.filled.PlayArrow
import android.widget.Toast
import com.example.ui.theme.CodeLabelStyle
import com.example.ui.theme.GGCodeTheme
import com.example.viewmodel.GGCodeUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Image
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.delay
import com.example.data.AgentToolCall
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.MoreVert

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    uiState: GGCodeUiState,
    localLlmState: LocalLlmState,
    onNavigateBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onSelectModel: (providerId: String, modelId: String) -> Unit,
    onSelectReasoningEffort: (ReasoningEffort) -> Unit,
    onToggleToolsEnabled: (Boolean) -> Unit = {},
    onToggleGitHubMode: (Boolean) -> Unit = {},
    onSendMessage: (String, List<ChatAttachment>) -> Unit,
    onDeleteMessage: (String) -> Unit = {},
    onRemoveAttachment: (String, String) -> Unit = { _, _ -> },
    voiceState: VoiceUiState = VoiceUiState(),
    onStartVoiceInput: () -> Unit = {},
    onStopVoiceInput: () -> Unit = {},
    onClearSpokenInput: () -> Unit = {},
    onToggleAutoSpeak: () -> Unit = {},
    onStopSpeaking: () -> Unit = {},
    onSpeakMessage: (String) -> Unit = {},
    onStopGeneration: () -> Unit,
    onClearMessages: () -> Unit,
    onApproveTool: (Boolean) -> Unit,
    onDenyTool: () -> Unit,
    onSaveCodeFile: (String, String) -> Unit = { _, _ -> },
    onSaveAllCodeFiles: (List<Pair<String, String>>) -> Unit = {},
) {
    val session = uiState.activeSession
    val scheme = MaterialTheme.colorScheme
    val extended = GGCodeTheme.extendedColors
    val screenContext = LocalContext.current
    val attachScope = rememberCoroutineScope()

    var inputText by rememberSaveable { mutableStateOf("") }
    var speakingMessageId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(voiceState.isSpeaking) {
        if (!voiceState.isSpeaking) speakingMessageId = null
    }

    LaunchedEffect(voiceState.isFinalResult, voiceState.spokenText) {
        if (voiceState.isFinalResult && voiceState.spokenText.isNotBlank()) {
            val spoken = voiceState.spokenText.trim()
            if (!inputText.trimEnd().endsWith(spoken)) {
                inputText = if (inputText.isBlank()) {
                    spoken
                } else {
                    inputText.trimEnd() + " " + spoken
                }
            }
            onClearSpokenInput()
        }
    }
    var pendingAttachments by remember { mutableStateOf<List<ChatAttachment>>(emptyList()) }
    var isReadingAttachment by remember { mutableStateOf(false) }
    var modelMenuExpanded by remember { mutableStateOf(false) }
    var commandMenuExpanded by remember { mutableStateOf(false) }
    var showGitHubDialog by remember { mutableStateOf(false) }
    var showTokenDetailsDialog by remember { mutableStateOf(false) }
    var showFileExplorer by remember { mutableStateOf(false) }
    var previewProjectFile by remember { mutableStateOf<File?>(null) }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) {
            attachScope.launch {
                isReadingAttachment = true
                val loaded = uris.mapNotNull { uri ->
                    readAttachmentFromUri(screenContext, uri)
                }
                if (loaded.isNotEmpty()) {
                    pendingAttachments = pendingAttachments + loaded
                }
                isReadingAttachment = false
            }
        }
    }

    val listState = rememberLazyListState()
    val visibleMessages = remember(session?.messages) {
        session?.messages.orEmpty().filter { it.role != MessageRole.TOOL }
    }

    LaunchedEffect(visibleMessages.size) {
        if (visibleMessages.isNotEmpty()) {
            listState.animateScrollToItem(visibleMessages.lastIndex)
        }
    }
    LaunchedEffect(visibleMessages.lastOrNull()?.content?.length) {
        if (uiState.isGenerating && visibleMessages.isNotEmpty()) {
            listState.scrollToItem(visibleMessages.lastIndex)
        }
    }

    val activeProvider = remember(session?.activeProviderId, uiState.providers) {
        uiState.providers.firstOrNull { it.id == session?.activeProviderId }
            ?: uiState.providers.firstOrNull { it.enabled }
    }
    val activeModelLabel = remember(session?.activeModelId, activeProvider) {
        session?.activeModelId?.takeIf { it.isNotBlank() }
            ?: activeProvider?.selectedModel?.takeIf { it.isNotBlank() }
            ?: activeProvider?.name
            ?: "Select Model"
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = scheme.background,
        topBar = {
            Column(modifier = Modifier.fillMaxWidth()) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = scheme.surface),
                    navigationIcon = {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier.testTag("chat_back_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back to sessions",
                            )
                        }
                    },
                    title = {
                        Text(
                            text = session?.projectName ?: "GG Code",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                actions = {
                    var showTopOverflowMenu by remember { mutableStateOf(false) }
                    if (!session?.projectPath.isNullOrBlank()) {
                        IconButton(
                            onClick = {
                                val rootPath = session?.projectPath.orEmpty()
                                val entry = PermissionHelper.findPreviewableEntryFile(rootPath)
                                if (entry != null) {
                                    previewProjectFile = entry
                                } else {
                                    val apk = PermissionHelper.findLatestApkInProject(rootPath)
                                    if (apk != null) {
                                        PermissionHelper.installApk(screenContext, apk).onFailure { err ->
                                            Toast.makeText(screenContext, err.message, Toast.LENGTH_LONG).show()
                                        }
                                    } else {
                                        Toast.makeText(
                                            screenContext,
                                            "No index.html or APK found in this workspace yet.",
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                    }
                                }
                            },
                            modifier = Modifier.testTag("project_live_preview_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = "Live preview app",
                                tint = extended.liveStatus,
                            )
                        }
                        IconButton(
                            onClick = { showFileExplorer = true },
                            modifier = Modifier.testTag("file_explorer_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.FolderCopy,
                                contentDescription = "Project files",
                            )
                        }
                    }
                    Box {
                        IconButton(
                            onClick = { showTopOverflowMenu = true },
                            modifier = Modifier.testTag("chat_more_options_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.MoreVert,
                                contentDescription = "More options",
                            )
                        }
                        DropdownMenu(
                            expanded = showTopOverflowMenu,
                            onDismissRequest = { showTopOverflowMenu = false },
                        ) {
                            if (!session?.projectPath.isNullOrBlank()) {
                                DropdownMenuItem(
                                    text = { Text("Push to GitHub") },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Outlined.CloudUpload,
                                            contentDescription = null,
                                        )
                                    },
                                    onClick = {
                                        showTopOverflowMenu = false
                                        showGitHubDialog = true
                                    },
                                    modifier = Modifier.testTag("github_upload_button"),
                                )
                            }
                            if (visibleMessages.isNotEmpty()) {
                                DropdownMenuItem(
                                    text = { Text("Clear conversation") },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Outlined.DeleteSweep,
                                            contentDescription = null,
                                        )
                                    },
                                    onClick = {
                                        showTopOverflowMenu = false
                                        onClearMessages()
                                    },
                                    modifier = Modifier.testTag("clear_chat_button"),
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Settings") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Outlined.Settings,
                                        contentDescription = null,
                                    )
                                },
                                onClick = {
                                    showTopOverflowMenu = false
                                    onOpenSettings()
                                },
                                modifier = Modifier.testTag("chat_settings_button"),
                            )
                        }
                    }
                },
                )
                // Layer 2: Full Model Name + Real-Time Token Monitor Strip
                Surface(
                    color = scheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val offlineProvider = uiState.providers.firstOrNull { it.isLocalOffline }
                        val onlineProvider = uiState.providers
                            .filter { !it.isLocalOffline && it.enabled }
                            .sortedBy { it.priorityOrder }
                            .firstOrNull()
                        val isCurrentlyOffline = activeProvider?.isLocalOffline == true
                        val canQuickToggle = if (isCurrentlyOffline) onlineProvider != null else offlineProvider != null

                        if (canQuickToggle) {
                            Surface(
                                shape = CircleShape,
                                color = if (isCurrentlyOffline) {
                                    extended.liveStatus.copy(alpha = 0.16f)
                                } else {
                                    scheme.primaryContainer
                                },
                                modifier = Modifier
                                    .clickable {
                                        if (isCurrentlyOffline && onlineProvider != null) {
                                            val mId = onlineProvider.selectedModel.ifBlank {
                                                onlineProvider.models.firstOrNull().orEmpty()
                                            }
                                            onSelectModel(onlineProvider.id, mId)
                                        } else if (!isCurrentlyOffline && offlineProvider != null) {
                                            val mId = offlineProvider.selectedModel.ifBlank {
                                                localLlmState.modelName.ifBlank {
                                                    offlineProvider.models.firstOrNull().orEmpty()
                                                }
                                            }
                                            onSelectModel(offlineProvider.id, mId)
                                        }
                                    }
                                    .testTag("quick_online_offline_switch"),
                            ) {
                                Text(
                                    text = if (isCurrentlyOffline) "Offline" else "Online",
                                    style = CodeLabelStyle,
                                    color = if (isCurrentlyOffline) extended.liveStatus else scheme.onPrimaryContainer,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }

                        Box(modifier = Modifier.weight(1f)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { modelMenuExpanded = true }
                                    .testTag("model_switcher_button"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                if (activeProvider?.isLocalOffline == true &&
                                    localLlmState.status == LlmServerStatus.LIVE
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(extended.liveStatus),
                                    )
                                }
                                Row(
                                    modifier = Modifier
                                        .weight(1f, fill = false)
                                        .horizontalScroll(rememberScrollState()),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = activeModelLabel,
                                        style = CodeLabelStyle,
                                        color = scheme.primary,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Filled.ArrowDropDown,
                                    contentDescription = "Switch model",
                                    tint = scheme.primary,
                                    modifier = Modifier.size(16.dp),
                                )
                            }

                            ModelSwitcherDropdown(
                                expanded = modelMenuExpanded,
                                providers = uiState.providers,
                                localLlmState = localLlmState,
                                onDismiss = { modelMenuExpanded = false },
                                onSelect = { providerId, modelId ->
                                    modelMenuExpanded = false
                                    onSelectModel(providerId, modelId)
                                },
                            )
                        }

                        val sessionIn = session?.totalInputTokens ?: 0L
                        val sessionOut = session?.totalOutputTokens ?: 0L
                        val sessionTot = sessionIn + sessionOut + uiState.liveStreamTokens
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = if (uiState.isGenerating) scheme.primaryContainer else scheme.surfaceContainerHigh,
                            border = BorderStroke(1.dp, scheme.outlineVariant),
                            modifier = Modifier.clickable { showTokenDetailsDialog = true },
                        ) {
                            Text(
                                text = if (uiState.isGenerating) {
                                    "⚡ ~${formatCompactTokenCount(uiState.liveStreamTokens.toLong())} | Tot ${formatCompactTokenCount(sessionTot)}"
                                } else {
                                    "↑${formatCompactTokenCount(sessionIn)} ↓${formatCompactTokenCount(sessionOut)} | ${formatCompactTokenCount(sessionTot)}"
                                },
                                style = CodeLabelStyle,
                                color = if (uiState.isGenerating) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
                HorizontalDivider(color = scheme.outlineVariant, thickness = 1.dp)
            }
        },
        bottomBar = {
            Surface(
                color = scheme.surface,
                tonalElevation = 2.dp,
                border = BorderStroke(1.dp, scheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (pendingAttachments.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            pendingAttachments.forEach { att ->
                                Surface(
                                    shape = MaterialTheme.shapes.small,
                                    color = scheme.secondaryContainer,
                                    border = BorderStroke(1.dp, scheme.outlineVariant),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.AttachFile,
                                            contentDescription = null,
                                            modifier = Modifier.size(14.dp),
                                            tint = scheme.onSecondaryContainer,
                                        )
                                        Text(
                                            text = if (att.isAppIcon) "ic_launcher.png" else att.fileName,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = scheme.onSecondaryContainer,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.widthIn(max = 125.dp),
                                        )
                                        if (att.mimeType.startsWith("image/", ignoreCase = true) && !att.base64Data.isNullOrBlank()) {
                                            Surface(
                                                shape = MaterialTheme.shapes.extraSmall,
                                                color = if (att.isAppIcon) scheme.primary else scheme.surface,
                                                modifier = Modifier.clickable {
                                                    pendingAttachments = pendingAttachments.map { item ->
                                                        if (item.id == att.id) {
                                                            convertAttachmentToAppIcon(item, !item.isAppIcon)
                                                        } else {
                                                            item
                                                        }
                                                    }
                                                },
                                            ) {
                                                Text(
                                                    text = if (att.isAppIcon) "Icon 192px ✓" else "Make Icon",
                                                    style = CodeLabelStyle,
                                                    color = if (att.isAppIcon) scheme.onPrimary else scheme.primary,
                                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                                                )
                                            }
                                        }
                                        Icon(
                                            imageVector = Icons.Filled.Close,
                                            contentDescription = "Remove attachment",
                                            modifier = Modifier
                                                .size(16.dp)
                                                .clickable {
                                                    pendingAttachments = pendingAttachments.filterNot { it.id == att.id }
                                                },
                                            tint = scheme.onSecondaryContainer,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val toolsActive = !(session?.toolsDisabled ?: false)
                        FilterChip(
                            selected = toolsActive,
                            onClick = { onToggleToolsEnabled(!toolsActive) },
                            label = {
                                Text(
                                    text = if (toolsActive) "Tools: ON" else "Tools: OFF",
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            },
                            modifier = Modifier.testTag("tools_toggle_chip"),
                        )
                        val githubModeActive = session?.githubFriendlyMode ?: false
                        FilterChip(
                            selected = githubModeActive,
                            onClick = { onToggleGitHubMode(!githubModeActive) },
                            label = {
                                Text(
                                    text = if (githubModeActive) "Mode: GitHub" else "Mode: APK",
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            },
                            modifier = Modifier.testTag("github_mode_toggle_chip"),
                        )
                        Text(
                            text = "Effort:",
                            style = CodeLabelStyle,
                            color = scheme.onSurfaceVariant,
                        )
                        val activeEffort = session?.reasoningEffort ?: ReasoningEffort.AUTO
                        ReasoningEffort.entries.forEach { effort ->
                            FilterChip(
                                selected = activeEffort == effort,
                                onClick = { onSelectReasoningEffort(effort) },
                                label = {
                                    Text(
                                        text = effort.label,
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                },
                                modifier = Modifier.testTag("effort_chip_${effort.name.lowercase()}"),
                            )
                        }

                        Box {
                            FilterChip(
                                selected = false,
                                onClick = { commandMenuExpanded = true },
                                label = {
                                    Text(
                                        text = "/ Cmds",
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                },
                                modifier = Modifier.testTag("slash_commands_button"),
                            )
                            DropdownMenu(
                                expanded = commandMenuExpanded,
                                onDismissRequest = { commandMenuExpanded = false },
                            ) {
                                uiState.customCommands.forEach { cmd ->
                                    DropdownMenuItem(
                                        text = {
                                            Column {
                                                Text(cmd.trigger, style = MaterialTheme.typography.labelLarge)
                                                if (cmd.description.isNotBlank()) {
                                                    Text(
                                                        text = cmd.description,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = scheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                            }
                                        },
                                        onClick = {
                                            commandMenuExpanded = false
                                            inputText = if (inputText.isBlank()) {
                                                cmd.trigger
                                            } else {
                                                "${cmd.trigger} $inputText"
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }

                    val micPermissionLauncher = rememberLauncherForActivityResult(
                        contract = ActivityResultContracts.RequestPermission(),
                    ) { granted ->
                        if (granted) {
                            if (voiceState.isListening) onStopVoiceInput() else onStartVoiceInput()
                        }
                    }
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = inputText,
                            onValueChange = { inputText = it },
                            placeholder = {
                                Text(
                                    text = "Ask GG Code or attach APK/files…",
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            },
                            shape = RoundedCornerShape(18.dp),
                            minLines = 1,
                            maxLines = 5,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("chat_prompt_input"),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = scheme.surfaceVariant.copy(alpha = 0.55f),
                                ) {
                                    IconButton(
                                        onClick = { filePickerLauncher.launch(arrayOf("*/*")) },
                                        enabled = !isReadingAttachment && !uiState.isGenerating,
                                        modifier = Modifier
                                            .size(40.dp)
                                            .testTag("attach_file_button"),
                                    ) {
                                        if (isReadingAttachment) {
                                            CircularProgressIndicator(
                                                strokeWidth = 2.dp,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Outlined.AttachFile,
                                                contentDescription = "Attach APK, photo, or file",
                                                tint = scheme.primary,
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }
                                    }
                                }
                                Surface(
                                    shape = CircleShape,
                                    color = if (voiceState.isListening) {
                                        scheme.primaryContainer
                                    } else {
                                        scheme.surfaceVariant.copy(alpha = 0.55f)
                                    },
                                ) {
                                    IconButton(
                                        onClick = {
                                            if (voiceState.isListening) {
                                                onStopVoiceInput()
                                            } else {
                                                micPermissionLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
                                            }
                                        },
                                        enabled = !uiState.isGenerating,
                                        modifier = Modifier
                                            .size(40.dp)
                                            .testTag("stt_mic_button"),
                                    ) {
                                        Icon(
                                            imageVector = if (voiceState.isListening) Icons.Rounded.Mic else Icons.Outlined.Mic,
                                            contentDescription = "Voice input (STT)",
                                            tint = if (voiceState.isListening) scheme.primary else scheme.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                                if (voiceState.isListening) {
                                    Text(
                                        text = "Listening…",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = scheme.primary,
                                    )
                                }
                            }
                            if (uiState.isGenerating) {
                                FilledIconButton(
                                    onClick = onStopGeneration,
                                    colors = IconButtonDefaults.filledIconButtonColors(
                                        containerColor = scheme.errorContainer,
                                        contentColor = scheme.onErrorContainer,
                                    ),
                                    modifier = Modifier
                                        .size(42.dp)
                                        .testTag("stop_generation_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Stop,
                                        contentDescription = "Stop generating",
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            } else {
                                FilledIconButton(
                                    onClick = {
                                        val prompt = inputText.trim()
                                        val atts = pendingAttachments
                                        if (prompt.isNotEmpty() || atts.isNotEmpty()) {
                                            inputText = ""
                                            pendingAttachments = emptyList()
                                            onSendMessage(prompt, atts)
                                        }
                                    },
                                    enabled = (inputText.isNotBlank() || pendingAttachments.isNotEmpty()) && !isReadingAttachment,
                                    colors = IconButtonDefaults.filledIconButtonColors(
                                        containerColor = scheme.primary,
                                        contentColor = scheme.onPrimary,
                                    ),
                                    modifier = Modifier
                                        .size(42.dp)
                                        .testTag("send_prompt_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.Send,
                                        contentDescription = "Send prompt",
                                        modifier = Modifier.size(19.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (!session?.projectPath.isNullOrBlank() || uiState.projectSkills.isNotEmpty()) {
                Surface(
                    color = scheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = session?.projectPath.orEmpty(),
                            style = CodeLabelStyle,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (uiState.projectSkills.isNotEmpty()) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "${uiState.projectSkills.size} project skills",
                                style = CodeLabelStyle,
                                color = scheme.secondary,
                            )
                        }
                    }
                }
            }

            if (!uiState.lastProviderNotice.isNullOrBlank()) {
                Surface(
                    color = scheme.tertiaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = uiState.lastProviderNotice,
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onTertiaryContainer,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    )
                }
            }

            if (visibleMessages.isEmpty()) {
                ChatEmptySuggestions(
                    projectName = session?.projectName ?: "Workspace",
                    onSelectSuggestion = { suggestion ->
                        onSendMessage(suggestion, emptyList())
                    },
                    modifier = Modifier
                        .weight(1f)
                        .widthIn(max = 680.dp),
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .widthIn(max = 720.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(visibleMessages, key = { it.id }) { message ->
                        ChatMessageItem(
                            liveStreamStatus = if (message.isStreaming) uiState.liveStreamStatus else "",
                            liveStreamTokens = if (message.isStreaming) uiState.liveStreamTokens else 0,
                            streamStartedAtMs = if (message.isStreaming) uiState.streamStartedAtMs else 0L,
                            lastStreamActivityMs = if (message.isStreaming) uiState.lastStreamActivityMs else 0L,
                            onDeleteMessage = { onDeleteMessage(message.id) },
                            onReplyMessage = { text -> inputText = text },
                            onRemoveAttachment = { attId -> onRemoveAttachment(message.id, attId) },
                            message = message,
                            pendingToolId = uiState.pendingToolApproval?.toolCall?.id,
                            canSaveFiles = !session?.projectPath.isNullOrBlank(),
                            onApproveTool = onApproveTool,
                            onDenyTool = onDenyTool,
                            onSaveCodeFile = onSaveCodeFile,
                            onSaveAllCodeFiles = onSaveAllCodeFiles,
                            isSpeaking = voiceState.isSpeaking && speakingMessageId == message.id,
                            onSpeak = {
                                speakingMessageId = message.id
                                onSpeakMessage(message.content)
                            },
                            onStopSpeak = { onStopSpeaking() },
                        )
                    }
                }
            }
        }
    }

    uiState.pendingToolApproval?.let { pending ->
        ToolApprovalDialog(
            pending = pending,
            onApprove = onApproveTool,
            onDeny = onDenyTool,
        )
    }

    if (showFileExplorer && !session?.projectPath.isNullOrBlank()) {
        ProjectFileExplorerDialog(
            projectPath = session.projectPath,
            onDismiss = { showFileExplorer = false },
        )
    }

    previewProjectFile?.let { entryFile ->
        LiveWebPreviewDialog(
            title = "Preview: ${entryFile.name}",
            projectFilePath = entryFile.absolutePath,
            onDismiss = { previewProjectFile = null },
        )
    }

    if (showTokenDetailsDialog) {
        val sessIn = session?.totalInputTokens ?: 0L
        val sessOut = session?.totalOutputTokens ?: 0L
        val sessTotal = sessIn + sessOut + uiState.liveStreamTokens
        val lifetimeTot = uiState.settings.lifetimeTokens + uiState.liveStreamTokens
        val historyBytes = visibleMessages.sumOf { m ->
            m.content.length.toLong() + m.thinking.length.toLong() +
                m.attachments.sumOf { (it.textContent?.length ?: 0) + (it.base64Data?.length ?: 0) }.toLong()
        }
        val pendingBytes = inputText.length.toLong() + pendingAttachments.sumOf {
            if (it.isAppIcon) 120L else ((it.textContent?.length ?: 0) + (it.base64Data?.length ?: 0)).toLong()
        }
        val estPayloadMb = (historyBytes + pendingBytes) / (1024.0 * 1024.0)
        val payloadWarning = estPayloadMb >= 3.2
        AlertDialog(
            onDismissRequest = { showTokenDetailsDialog = false },
            title = { Text("Live Token & Payload Monitor") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Active Model: $activeModelLabel",
                        style = CodeLabelStyle,
                        color = scheme.primary,
                    )
                    HorizontalDivider()
                    Text(
                        text = String.format(Locale.US, "Current Request Payload: %.2f MB / 4.00 MB", estPayloadMb),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (payloadWarning) scheme.error else scheme.onSurface,
                    )
                    if (payloadWarning) {
                        Text(
                            text = "Warning: Approaching 4 MB limit. Delete old screenshots/messages or switch to App Icon mode.",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.error,
                        )
                    }
                    if (uiState.isGenerating) {
                        Text(
                            text = "Live Turn Output: ~${uiState.liveStreamTokens} tokens (${uiState.liveStreamStatus})",
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.primary,
                        )
                    }
                    Text(
                        text = "Session Input Tokens: $sessIn",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        text = "Session Output Tokens: $sessOut",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        text = "Session Total Tokens: $sessTotal",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    HorizontalDivider()
                    Text(
                        text = "All-Time Lifetime Tokens: $lifetimeTot",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showTokenDetailsDialog = false }) {
                    Text("Close")
                }
            },
        )
    }

    if (showGitHubDialog && session != null) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val savedCreds = remember { GitHubUploader.loadCredentials(context) }
        var ghUser by remember { mutableStateOf(savedCreds.first) }
        var ghToken by remember { mutableStateOf(savedCreds.second) }
        var tokenInput by remember { mutableStateOf("") }
        var ghRepo by remember { mutableStateOf(session.projectName.replace(" ", "-")) }
        var statusText by remember { mutableStateOf("") }
        var isBusy by remember { mutableStateOf(false) }
        var pushedRepoUrl by remember { mutableStateOf<String?>(null) }

        val isConnected = ghUser.isNotBlank() && ghToken.isNotBlank()

        AlertDialog(
            onDismissRequest = { if (!isBusy) showGitHubDialog = false },
            title = {
                Text(if (isConnected) "Push to GitHub" else "Connect GitHub (1-Tap)")
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (!isConnected) {
                        Text(
                            text = "Step 1: Neeche button dabakar GitHub par 'Generate token' karein aur copy karein.",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                        OutlinedButton(
                            onClick = {
                                val intent = Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse(GitHubUploader.TOKEN_CREATE_URL),
                                )
                                context.startActivity(intent)
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("1. Open GitHub & Get Token")
                        }
                        OutlinedTextField(
                            value = tokenInput,
                            onValueChange = { tokenInput = it },
                            label = { Text("2. Paste Token here (ghp_...)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.CheckCircle,
                                    contentDescription = null,
                                    tint = Color(0xFF34D399),
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = "@$ghUser",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color(0xFF34D399),
                                )
                            }
                            TextButton(
                                enabled = !isBusy,
                                onClick = {
                                    GitHubUploader.clearCredentials(context)
                                    ghUser = ""
                                    ghToken = ""
                                    pushedRepoUrl = null
                                    statusText = ""
                                },
                            ) {
                                Text("Disconnect", style = MaterialTheme.typography.labelSmall)
                            }
                        }

                        OutlinedTextField(
                            value = ghRepo,
                            onValueChange = { ghRepo = it },
                            label = { Text("Repository Name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        if (pushedRepoUrl != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(pushedRepoUrl))
                                        context.startActivity(intent)
                                    },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("Open Repo")
                                }
                                Button(
                                    onClick = {
                                        val intent = Intent(
                                            Intent.ACTION_VIEW,
                                            Uri.parse("$pushedRepoUrl/actions"),
                                        )
                                        context.startActivity(intent)
                                    },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("APK Build")
                                }
                            }
                        }
                    }

                    if (statusText.isNotBlank()) {
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.primary,
                        )
                    }
                }
            },
            confirmButton = {
                if (!isConnected) {
                    Button(
                        enabled = !isBusy && tokenInput.isNotBlank(),
                        onClick = {
                            isBusy = true
                            statusText = "GitHub account verify ho raha hai..."
                            scope.launch {
                                val res = GitHubUploader.fetchUsername(tokenInput)
                                isBusy = false
                                res.onSuccess { user ->
                                    GitHubUploader.saveCredentials(context, user, tokenInput)
                                    ghUser = user
                                    ghToken = tokenInput.trim()
                                    tokenInput = ""
                                    statusText = "Connected as @$user!"
                                }.onFailure { err ->
                                    statusText = "Error: ${err.message}"
                                }
                            }
                        },
                    ) {
                        Text(if (isBusy) "Connecting..." else "Connect")
                    }
                } else {
                    Button(
                        enabled = !isBusy && ghRepo.isNotBlank(),
                        onClick = {
                            isBusy = true
                            pushedRepoUrl = null
                            statusText = "Starting push..."
                            scope.launch {
                                val res = GitHubUploader.pushProject(
                                    projectPath = session.projectPath,
                                    username = ghUser,
                                    repoName = ghRepo,
                                    token = ghToken,
                                    onProgress = { msg -> statusText = msg },
                                )
                                isBusy = false
                                res.onSuccess { url ->
                                    pushedRepoUrl = url
                                    statusText = "Success! Project GitHub par push ho gaya."
                                }.onFailure { err ->
                                    statusText = "Error: ${err.message}"
                                }
                            }
                        },
                    ) {
                        Text(if (isBusy) "Pushing..." else "Push")
                    }
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isBusy,
                    onClick = { showGitHubDialog = false },
                ) { Text("Close") }
            },
        )
    }
}

private suspend fun readAttachmentFromUri(
    context: Context,
    uri: Uri,
): ChatAttachment? = withContext(Dispatchers.IO) {
    runCatching {
        val resolver = context.contentResolver
        var fileName = "attached_file"
        var sizeBytes = 0L

        resolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIdx >= 0) {
                    fileName = cursor.getString(nameIdx)?.takeIf { it.isNotBlank() } ?: fileName
                }
                if (sizeIdx >= 0) {
                    sizeBytes = cursor.getLong(sizeIdx)
                }
            }
        }

        val mimeType = resolver.getType(uri) ?: "application/octet-stream"
        val lowerName = fileName.lowercase(Locale.US)
        val archiveExtensions = setOf(".apk", ".zip", ".jar", ".aab", ".xapk")
        val isArchive = archiveExtensions.any { lowerName.endsWith(it) } ||
            mimeType.contains("android.package-archive", ignoreCase = true) ||
            mimeType.contains("zip", ignoreCase = true) ||
            mimeType.contains("java-archive", ignoreCase = true)

        if (isArchive) {
            val resolvedPath = resolveArchiveLocalPath(context, uri, fileName)
                ?: return@runCatching null
            val finalFile = File(resolvedPath)
            val actualArchiveSize = if (finalFile.exists()) finalFile.length() else sizeBytes
            return@runCatching ChatAttachment(
                fileName = fileName,
                mimeType = mimeType,
                sizeBytes = actualArchiveSize,
                textContent = buildString {
                    appendLine("Attached Archive/APK File: $fileName (${formatFileSize(actualArchiveSize)})")
                    appendLine("Local Path: $resolvedPath")
                    append("Use the inspect_archive tool with path=\"$resolvedPath\" to inspect its AndroidManifest.xml, classes.dex, assets, and structure.")
                },
                base64Data = null,
            )
        }

        val textExtensions = setOf(
            ".kt", ".java", ".py", ".js", ".ts", ".jsx", ".tsx",
            ".html", ".css", ".xml", ".json", ".md", ".txt", ".log",
            ".yml", ".yaml", ".gradle", ".kts", ".c", ".cpp", ".h",
            ".sh", ".properties", ".csv", ".sql",
        )
        val isText = mimeType.startsWith("text/", ignoreCase = true) ||
            mimeType.contains("json", ignoreCase = true) ||
            mimeType.contains("xml", ignoreCase = true) ||
            mimeType.contains("javascript", ignoreCase = true) ||
            textExtensions.any { lowerName.endsWith(it) }

        val bytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: return@runCatching null
        val actualSize = bytes.size.toLong()
        if (actualSize > 15L * 1024L * 1024L) {
            return@runCatching null
        }

        if (isText) {
            val text = bytes.toString(Charsets.UTF_8).take(200_000)
            ChatAttachment(
                fileName = fileName,
                mimeType = mimeType,
                sizeBytes = actualSize,
                textContent = text,
                base64Data = null,
            )
        } else {
            val isImage = mimeType.startsWith("image/", ignoreCase = true) ||
                listOf(".png", ".jpg", ".jpeg", ".webp").any { lowerName.endsWith(it) }
            if (isImage) {
                val compressed = compressImageForChat(bytes, maxDim = 1024)
                val finalBytes = compressed?.first ?: bytes
                val finalMime = compressed?.second ?: mimeType
                val b64 = Base64.encodeToString(finalBytes, Base64.NO_WRAP)
                ChatAttachment(
                    fileName = fileName,
                    mimeType = finalMime,
                    sizeBytes = finalBytes.size.toLong(),
                    textContent = null,
                    base64Data = b64,
                )
            } else {
                val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
                ChatAttachment(
                    fileName = fileName,
                    mimeType = mimeType,
                    sizeBytes = actualSize,
                    textContent = null,
                    base64Data = b64,
                )
            }
        }
    }.getOrNull()
}

private fun resolveArchiveLocalPath(
    context: Context,
    uri: Uri,
    fileName: String,
): String? {
    if (uri.scheme == "file") {
        return uri.path
    }

    val directPath = runCatching {
        if (DocumentsContract.isDocumentUri(context, uri)) {
            val docId = DocumentsContract.getDocumentId(uri)
            when (uri.authority) {
                "com.android.externalstorage.documents" -> {
                    val split = docId.split(":", limit = 2)
                    val volume = split.getOrElse(0) { "" }
                    val rel = split.getOrElse(1) { "" }.trimStart('/')
                    if (volume.equals("primary", ignoreCase = true)) {
                        val base = Environment.getExternalStorageDirectory().absolutePath
                        if (rel.isEmpty()) base else "$base/$rel"
                    } else if (volume.isNotEmpty()) {
                        val base = "/storage/$volume"
                        if (rel.isEmpty()) base else "$base/$rel"
                    } else {
                        null
                    }
                }
                "com.android.providers.downloads.documents" -> {
                    if (docId.startsWith("raw:")) docId.removePrefix("raw:") else null
                }
                else -> null
            }
        } else {
            null
        }
    }.getOrNull()

    if (!directPath.isNullOrBlank() && File(directPath).exists()) {
        return directPath
    }

    val commonDirs = listOfNotNull(
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
        Environment.getExternalStorageDirectory(),
        File(Environment.getExternalStorageDirectory(), "GGCode"),
        File(Environment.getExternalStorageDirectory(), "Documents"),
    )
    for (dir in commonDirs) {
        val candidate = File(dir, fileName)
        if (candidate.exists() && candidate.isFile) {
            return candidate.absolutePath
        }
    }

    return runCatching {
        val cacheDir = File(context.cacheDir, "rea_archives").apply { mkdirs() }
        val safeName = fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val targetFile = File(cacheDir, safeName)
        context.contentResolver.openInputStream(uri)?.use { input ->
            targetFile.outputStream().use { output ->
                input.copyTo(output)
            }
        } ?: return@runCatching null
        targetFile.absolutePath
    }.getOrNull()
}

private fun formatFileSize(bytes: Long): String {
    if (bytes <= 0L) return "unknown size"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    return String.format(Locale.US, "%.2f MB", mb)
}

@Composable
private fun ModelSwitcherDropdown(
    expanded: Boolean,
    providers: List<ApiProvider>,
    localLlmState: LocalLlmState,
    onDismiss: () -> Unit,
    onSelect: (providerId: String, modelId: String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val extended = GGCodeTheme.extendedColors
    val enabledProviders = providers.filter { it.enabled }.sortedBy { it.priorityOrder }

    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = Modifier
            .widthIn(min = 250.dp, max = 330.dp)
            .heightIn(max = 420.dp),
    ) {
        if (enabledProviders.isEmpty()) {
            DropdownMenuItem(
                text = { Text("No enabled providers — open Settings") },
                onClick = onDismiss,
            )
            return@DropdownMenu
        }

        enabledProviders.forEachIndexed { pIdx, provider ->
            if (pIdx > 0) HorizontalDivider()
            val headerSuffix = if (provider.isLocalOffline) {
                " · ${localLlmState.status.displayLabel}"
            } else {
                " (${provider.models.size})"
            }
            Text(
                text = "${provider.name}$headerSuffix",
                style = MaterialTheme.typography.labelMedium,
                color = if (provider.isLocalOffline && localLlmState.status == LlmServerStatus.LIVE) {
                    extended.liveStatus
                } else {
                    scheme.secondary
                },
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            )

            val rawModels = provider.models.ifEmpty {
                listOf(
                    provider.selectedModel.ifBlank {
                        if (provider.isLocalOffline) "local-gguf-model" else "default-model"
                    },
                )
            }

            val sortedModels = rawModels.sortedWith(
                compareBy<String>(
                    { !it.contains("gemini-", ignoreCase = true) },
                    {
                        it.contains("audio", ignoreCase = true) ||
                            it.contains("image", ignoreCase = true) ||
                            it.contains("embedding", ignoreCase = true)
                    },
                    { it },
                ),
            )

            sortedModels.forEach { modelId ->
                val isSelected = modelId == provider.selectedModel
                DropdownMenuItem(
                    text = {
                        Text(
                            text = modelId,
                            style = CodeLabelStyle,
                            color = if (isSelected) scheme.primary else scheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    onClick = { onSelect(provider.id, modelId) },
                )
            }
        }
    }
}

@Composable
private fun ChatEmptySuggestions(
    projectName: String,
    onSelectSuggestion: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val suggestions = remember {
        listOf(
            Triple("Explain this project", Icons.Outlined.FolderCopy, "Inspect architecture & entry points"),
            Triple("Find and fix bugs", Icons.Outlined.BugReport, "Audit files for crashes & logic errors"),
            Triple("Write tests for this code", Icons.Outlined.Science, "Generate unit tests for core logic"),
            Triple("/rea ", Icons.Outlined.Terminal, "Reverse-engineer an attached APK or GitHub repo"),
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = scheme.primaryContainer,
            modifier = Modifier.size(56.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Outlined.AutoAwesome,
                    contentDescription = "GG Code Agent",
                    tint = scheme.onPrimaryContainer,
                    modifier = Modifier.size(28.dp),
                )
            }
        }
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = projectName,
            style = MaterialTheme.typography.headlineSmall,
            color = scheme.onBackground,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Ready to read, reverse-engineer, and edit files in your workspace.",
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(22.dp))

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            suggestions.forEach { (prompt, icon, subtitle) ->
                SuggestionActionCard(
                    title = prompt,
                    subtitle = subtitle,
                    icon = icon,
                    onClick = { onSelectSuggestion(prompt) },
                )
            }
        }
    }
}

@Composable
private fun SuggestionActionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = scheme.surfaceContainerLow,
        border = BorderStroke(1.dp, scheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("suggestion_${title.trim().lowercase().replace(" ", "_").replace("/", "cmd_")}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = scheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = scheme.onSurface,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ChatMessageItem(
    isSpeaking: Boolean = false,
    onSpeak: () -> Unit = {},
    onStopSpeak: () -> Unit = {},
    liveStreamStatus: String = "",
    liveStreamTokens: Int = 0,
    streamStartedAtMs: Long = 0L,
    lastStreamActivityMs: Long = 0L,
    onDeleteMessage: () -> Unit = {},
    onReplyMessage: (String) -> Unit = {},
    onRemoveAttachment: (String) -> Unit = {},
    message: ChatMessage,
    pendingToolId: String?,
    canSaveFiles: Boolean = false,
    onApproveTool: (Boolean) -> Unit,
    onDenyTool: () -> Unit,
    onSaveCodeFile: (String, String) -> Unit = { _, _ -> },
    onSaveAllCodeFiles: (List<Pair<String, String>>) -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val clipboardManager = LocalClipboardManager.current
    val context = LocalContext.current

    if (message.role == MessageRole.USER) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (message.content.isNotBlank()) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Reply,
                    contentDescription = "Reply / Reuse prompt",
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(end = 6.dp)
                        .size(18.dp)
                        .clickable { onReplyMessage(message.content) },
                )
            }
            Surface(
                shape = MaterialTheme.shapes.large,
                color = scheme.primaryContainer,
                modifier = Modifier.widthIn(max = 520.dp),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (message.attachments.isNotEmpty()) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            message.attachments.forEach { att ->
                                Surface(
                                    shape = MaterialTheme.shapes.small,
                                    color = scheme.surface.copy(alpha = 0.35f),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.AttachFile,
                                            contentDescription = null,
                                            modifier = Modifier.size(12.dp),
                                            tint = scheme.onPrimaryContainer,
                                        )
                                        Text(
                                            text = att.fileName,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = scheme.onPrimaryContainer,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.widthIn(max = 160.dp),
                                        )
                                        Icon(
                                            imageVector = Icons.Filled.Close,
                                            contentDescription = "Remove attachment",
                                            tint = scheme.onPrimaryContainer,
                                            modifier = Modifier
                                                .size(14.dp)
                                                .clickable { onRemoveAttachment(att.id) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (message.content.isNotBlank()) {
                            Text(
                                text = message.content,
                                style = MaterialTheme.typography.bodyLarge,
                                color = scheme.onPrimaryContainer,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                        }
                        if (message.content.isNotBlank()) {
                            Icon(
                                imageVector = Icons.Outlined.ContentCopy,
                                contentDescription = "Copy prompt",
                                tint = scheme.onPrimaryContainer.copy(alpha = 0.72f),
                                modifier = Modifier
                                    .size(16.dp)
                                    .clickable {
                                        clipboardManager.setText(AnnotatedString(message.content))
                                        Toast.makeText(context, "Prompt copied", Toast.LENGTH_SHORT).show()
                                    },
                            )
                        }
                        Icon(
                            imageVector = Icons.Outlined.Delete,
                            contentDescription = "Delete message",
                            tint = scheme.onPrimaryContainer.copy(alpha = 0.72f),
                            modifier = Modifier
                                .size(16.dp)
                                .clickable { onDeleteMessage() },
                        )
                    }
                }
            }
        }
        return
    }

    Surface(
        shape = MaterialTheme.shapes.large,
        color = if (message.isError) scheme.errorContainer.copy(alpha = 0.45f) else scheme.surfaceContainerLow,
        border = BorderStroke(
            1.dp,
            if (message.isError) scheme.error else scheme.outlineVariant,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                            modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Code,
                        contentDescription = "Assistant",
                        tint = if (message.isError) scheme.error else scheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = buildString {
                            append(message.providerName?.takeIf { it.isNotBlank() } ?: "GG Code")
                            if (!message.modelId.isNullOrBlank()) {
                                append(" · ")
                                append(message.modelId)
                            }
                        },
                        style = CodeLabelStyle,
                        color = if (message.isError) scheme.error else scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (message.isStreaming) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(14.dp),
                        )
                    } else {
                        if (message.content.isNotBlank()) {
                            Icon(
                                imageVector = Icons.Outlined.ContentCopy,
                                contentDescription = "Copy response",
                                tint = scheme.onSurfaceVariant,
                                modifier = Modifier
                                    .size(16.dp)
                                    .clickable {
                                        clipboardManager.setText(AnnotatedString(message.content))
                                        Toast.makeText(context, "Response copied", Toast.LENGTH_SHORT).show()
                                    },
                            )
                        }
                        Icon(
                            imageVector = Icons.Outlined.Delete,
                            contentDescription = "Delete message",
                            tint = scheme.onSurfaceVariant,
                            modifier = Modifier
                                .size(16.dp)
                                .clickable { onDeleteMessage() },
                        )
                    }
                }
            }

            if (message.isStreaming) {
                LiveStreamMonitorCard(
                    statusText = liveStreamStatus,
                    liveTokens = liveStreamTokens,
                    startedAtMs = streamStartedAtMs,
                    lastActivityMs = lastStreamActivityMs,
                    contentTail = message.content,
                    thinkingTail = message.thinking,
                    toolCalls = message.toolCalls,
                )
            }

            if (message.thinking.isNotBlank()) {
                ThinkingCollapsibleBox(
                    thinkingText = message.thinking,
                    isStreaming = message.isStreaming && message.content.isBlank(),
                )
            }

            if (message.content.isNotBlank()) {
                MarkdownMessageContent(
                    content = message.content,
                    canSaveFiles = canSaveFiles,
                    onSaveFile = onSaveCodeFile,
                    onSaveAllFiles = onSaveAllCodeFiles,
                )
            }

            if (message.content.isNotBlank() && !message.isStreaming && !message.isError) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    IconButton(
                        onClick = { if (isSpeaking) onStopSpeak() else onSpeak() },
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("message_speaker_button"),
                    ) {
                        Icon(
                            imageVector = if (isSpeaking) Icons.Rounded.StopCircle else Icons.Rounded.VolumeUp,
                            contentDescription = if (isSpeaking) "Stop speaking" else "Speak message",
                            tint = if (isSpeaking) scheme.primary else scheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            if (message.toolCalls.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    message.toolCalls.forEach { tc ->
                        ToolCallStatusCard(toolCall = tc)
                        if (tc.status == ToolCallStatus.PENDING_APPROVAL && tc.id == pendingToolId) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Button(
                                    onClick = { onApproveTool(false) },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("Allow")
                                }
                                OutlinedButton(
                                    onClick = onDenyTool,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("Deny")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveStreamMonitorCard(
    statusText: String,
    liveTokens: Int,
    startedAtMs: Long,
    lastActivityMs: Long,
    contentTail: String,
    thinkingTail: String,
    toolCalls: List<AgentToolCall>,
) {
    val scheme = MaterialTheme.colorScheme
    val extended = GGCodeTheme.extendedColors
    var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }

    LaunchedEffect(startedAtMs) {
        while (true) {
            delay(1000L)
            nowMs = System.currentTimeMillis()
        }
    }

    val safeStart = if (startedAtMs > 0L) startedAtMs else nowMs
    val safeLast = if (lastActivityMs > 0L) lastActivityMs else safeStart
    val elapsedSec = ((nowMs - safeStart) / 1000L).coerceAtLeast(1L)
    val idleSec = ((nowMs - safeLast) / 1000L).coerceAtLeast(0L)
    val runningTool = toolCalls.lastOrNull { it.status == ToolCallStatus.APPROVED }
    val isStalled = runningTool == null && ((liveTokens > 0 && idleSec >= 12L) || (liveTokens == 0 && idleSec >= 45L))
    val tokPerSec = if (liveTokens > 0) (liveTokens.toFloat() / elapsedSec.toFloat()) else 0f

    val previewSource = when {
        runningTool != null -> "Running tool: ${runningTool.name}..."
        contentTail.isNotBlank() -> contentTail
        thinkingTail.isNotBlank() -> thinkingTail
        else -> ""
    }
    val tailLines = previewSource
        .lines()
        .filter { it.isNotBlank() }
        .takeLast(4)
        .joinToString("\n") { it.take(120) }

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (isStalled) scheme.errorContainer.copy(alpha = 0.35f) else scheme.surfaceContainerHighest,
        border = BorderStroke(1.dp, if (isStalled) scheme.error else scheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (isStalled) scheme.error else extended.liveStatus),
                    )
                    Text(
                        text = if (isStalled) {
                            "Paused / Waiting (${idleSec}s idle)"
                        } else {
                            statusText.ifBlank { "Streaming live output..." }
                        },
                        style = CodeLabelStyle,
                        color = if (isStalled) scheme.error else scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = String.format(Locale.US, "%ds · %.1f tok/s · ~%d", elapsedSec, tokPerSec, liveTokens),
                    style = CodeLabelStyle,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            if (tailLines.isNotBlank()) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = scheme.surface,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = tailLines,
                        style = CodeLabelStyle,
                        color = scheme.onSurfaceVariant,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                    )
                }
            }
        }
    }
}

private fun formatCompactTokenCount(count: Long): String {
    return when {
        count >= 1_000_000L -> String.format(Locale.US, "%.1fM", count / 1_000_000.0)
        count >= 1_000L -> String.format(Locale.US, "%.1fk", count / 1_000.0)
        else -> count.toString()
    }
}

private fun compressImageForChat(rawBytes: ByteArray, maxDim: Int = 1024): Pair<ByteArray, String>? {
    return runCatching {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, opts)
        if (opts.outWidth <= 0 || opts.outHeight <= 0) return@runCatching null

        var sampleSize = 1
        while (opts.outWidth / sampleSize > maxDim * 2 || opts.outHeight / sampleSize > maxDim * 2) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts)
            ?: return@runCatching null

        val w = decoded.width
        val h = decoded.height
        val scaled = if (w > maxDim || h > maxDim) {
            val scale = maxDim.toFloat() / maxOf(w, h).toFloat()
            Bitmap.createScaledBitmap(
                decoded,
                (w * scale).toInt().coerceAtLeast(1),
                (h * scale).toInt().coerceAtLeast(1),
                true,
            )
        } else {
            decoded
        }
        val out = ByteArrayOutputStream()
        val hasAlpha = scaled.hasAlpha()
        if (hasAlpha) {
            scaled.compress(Bitmap.CompressFormat.PNG, 100, out)
        } else {
            scaled.compress(Bitmap.CompressFormat.JPEG, 84, out)
        }
        if (scaled !== decoded) decoded.recycle()
        decoded.recycle()
        out.toByteArray() to (if (hasAlpha) "image/png" else "image/jpeg")
    }.getOrNull()
}

private fun convertAttachmentToAppIcon(att: ChatAttachment, enableIcon: Boolean): ChatAttachment {
    if (!enableIcon) {
        return att.copy(isAppIcon = false)
    }
    val b64 = att.base64Data ?: return att.copy(isAppIcon = true)
    return runCatching {
        val raw = Base64.decode(b64, Base64.DEFAULT)
        val bmp = BitmapFactory.decodeByteArray(raw, 0, raw.size) ?: return@runCatching att.copy(isAppIcon = true)
        val side = minOf(bmp.width, bmp.height).coerceAtLeast(1)
        val xOff = ((bmp.width - side) / 2).coerceAtLeast(0)
        val yOff = ((bmp.height - side) / 2).coerceAtLeast(0)
        val cropped = Bitmap.createBitmap(bmp, xOff, yOff, side, side)
        val iconBmp = Bitmap.createScaledBitmap(cropped, 192, 192, true)
        val out = ByteArrayOutputStream()
        iconBmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        val iconBytes = out.toByteArray()
        if (iconBmp !== cropped) iconBmp.recycle()
        if (cropped !== bmp) cropped.recycle()
        bmp.recycle()
        att.copy(
            mimeType = "image/png",
            sizeBytes = iconBytes.size.toLong(),
            base64Data = Base64.encodeToString(iconBytes, Base64.NO_WRAP),
            isAppIcon = true,
        )
    }.getOrDefault(att.copy(isAppIcon = true))
}
