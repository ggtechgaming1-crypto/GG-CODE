package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.Session
import com.example.service.LlmServerStatus
import com.example.service.LocalLlmState
import com.example.ui.components.NewSessionDialog
import com.example.ui.theme.CodeLabelStyle
import com.example.ui.theme.GGCodeTheme
import com.example.viewmodel.GGCodeUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionsScreen(
    uiState: GGCodeUiState,
    localLlmState: LocalLlmState,
    onOpenSession: (String) -> Unit,
    onCreateSession: (projectName: String, projectPath: String, copyFromPath: String?) -> Unit,
    onDeleteSession: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onStartLocalServer: () -> Unit,
    onStopLocalServer: () -> Unit,
    onResolveFolderUri: (android.net.Uri) -> String?,
) {
    val scheme = MaterialTheme.colorScheme
    val extended = GGCodeTheme.extendedColors

    var showNewSessionDialog by remember { mutableStateOf(false) }
    var pickedProjectPath by remember { mutableStateOf("") }
    var pickedCopyPath by remember { mutableStateOf("") }

    val projectFolderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            onResolveFolderUri(uri)?.let { pickedProjectPath = it }
        }
    }

    val copyFolderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            onResolveFolderUri(uri)?.let { pickedCopyPath = it }
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = scheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = scheme.background,
                ),
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = scheme.primaryContainer,
                            modifier = Modifier.size(34.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.Terminal,
                                    contentDescription = "GG Code",
                                    tint = scheme.onPrimaryContainer,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                        Column {
                            Text(
                                text = "GG Code",
                                style = MaterialTheme.typography.titleLarge,
                                color = scheme.onBackground,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                val dotColor = when (localLlmState.status) {
                                    LlmServerStatus.LIVE -> extended.liveStatus
                                    LlmServerStatus.STARTING -> scheme.tertiary
                                    LlmServerStatus.ERROR -> scheme.error
                                    LlmServerStatus.STANDBY -> scheme.onSurfaceVariant
                                }
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(dotColor),
                                )
                                Text(
                                    text = localLlmState.status.displayLabel,
                                    style = CodeLabelStyle,
                                    color = dotColor,
                                )
                            }
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.testTag("home_settings_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Settings,
                            contentDescription = "Settings",
                            tint = scheme.onBackground,
                        )
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    pickedProjectPath = ""
                    pickedCopyPath = ""
                    showNewSessionDialog = true
                },
                icon = { Icon(Icons.Filled.Add, contentDescription = "New session") },
                text = { Text("New session") },
                containerColor = scheme.primary,
                contentColor = scheme.onPrimary,
                modifier = Modifier.testTag("new_session_fab"),
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            scheme.primary.copy(alpha = 0.05f),
                            scheme.background,
                            scheme.background,
                        ),
                    ),
                )
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 8.dp,
                    bottom = 96.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "engine_banner") {
                    OfflineEngineQuickCard(
                        localLlmState = localLlmState,
                        configuredModelName = uiState.settings.localEngineConfig.modelDisplayName,
                        onStart = onStartLocalServer,
                        onStop = onStopLocalServer,
                        onOpenSettings = onOpenSettings,
                    )
                }

                item(key = "sessions_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp, bottom = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Sessions (${uiState.sessions.size})",
                            style = MaterialTheme.typography.titleMedium,
                            color = scheme.onBackground,
                        )
                        val enabledProvidersCount = uiState.providers.count { it.enabled }
                        Text(
                            text = "$enabledProvidersCount providers active",
                            style = CodeLabelStyle,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }

                if (uiState.sessions.isEmpty()) {
                    item(key = "empty_sessions") {
                        EmptySessionsCard(
                            onNewSession = {
                                pickedProjectPath = ""
                                pickedCopyPath = ""
                                showNewSessionDialog = true
                            },
                        )
                    }
                } else {
                    items(uiState.sessions, key = { it.id }) { session ->
                        val providerName = uiState.providers
                            .firstOrNull { it.id == session.activeProviderId }
                            ?.name
                            ?: "Auto Provider"
                        SessionItemCard(
                            session = session,
                            providerName = providerName,
                            onClick = { onOpenSession(session.id) },
                            onDelete = { onDeleteSession(session.id) },
                        )
                    }
                }
            }
        }
    }

    if (showNewSessionDialog) {
        NewSessionDialog(
            existingSessions = uiState.sessions,
            pickedProjectPath = pickedProjectPath,
            pickedCopyFromPath = pickedCopyPath,
            onRequestPickProjectFolder = { projectFolderPicker.launch(null) },
            onRequestPickCopyFolder = { copyFolderPicker.launch(null) },
            onDismiss = { showNewSessionDialog = false },
            onCreate = { name, path, copyFrom ->
                showNewSessionDialog = false
                onCreateSession(name, path, copyFrom)
            },
        )
    }
}

@Composable
private fun OfflineEngineQuickCard(
    localLlmState: LocalLlmState,
    configuredModelName: String,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val extended = GGCodeTheme.extendedColors
    val isLive = localLlmState.status == LlmServerStatus.LIVE
    val isStarting = localLlmState.status == LlmServerStatus.STARTING

    Surface(
        shape = MaterialTheme.shapes.large,
        color = scheme.surfaceContainer,
        border = BorderStroke(
            1.dp,
            if (isLive) extended.liveStatus.copy(alpha = 0.5f) else scheme.outlineVariant,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = if (isLive) extended.liveStatus.copy(alpha = 0.16f) else scheme.surfaceContainerHigh,
                    modifier = Modifier.size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.Memory,
                            contentDescription = "On-device AI engine",
                            tint = if (isLive) extended.liveStatus else scheme.secondary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isLive) "live · on-device" else "Inbuilt Offline Engine",
                        style = MaterialTheme.typography.titleSmall,
                        color = if (isLive) extended.liveStatus else scheme.onSurface,
                    )
                    Text(
                        text = configuredModelName.ifBlank { "Pick a .gguf model in Settings" },
                        style = CodeLabelStyle,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            when {
                isLive || isStarting -> {
                    FilledTonalButton(
                        onClick = onStop,
                        modifier = Modifier.testTag("home_stop_engine_button"),
                    ) {
                        Icon(Icons.Filled.Stop, contentDescription = "Stop server", modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Stop")
                    }
                }
                configuredModelName.isNotBlank() -> {
                    FilledTonalButton(
                        onClick = onStart,
                        modifier = Modifier.testTag("home_start_engine_button"),
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = "Start server", modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Start")
                    }
                }
                else -> {
                    FilledTonalButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.testTag("home_setup_engine_button"),
                    ) {
                        Text("Setup")
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptySessionsCard(onNewSession: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = MaterialTheme.shapes.large,
        color = scheme.surfaceContainerLow,
        border = BorderStroke(1.dp, scheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.Folder,
                contentDescription = "No sessions",
                tint = scheme.primary,
                modifier = Modifier.size(44.dp),
            )
            Text(
                text = "Start your first coding workspace",
                style = MaterialTheme.typography.titleMedium,
                color = scheme.onSurface,
            )
            Text(
                text = "Bind any local project folder to inspect files, fix bugs, and stream offline or cloud AI models.",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Button(
                onClick = onNewSession,
                modifier = Modifier.testTag("empty_new_session_button"),
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("New session")
            }
        }
    }
}

@Composable
private fun SessionItemCard(
    session: Session,
    providerName: String,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val dateLabel = remember(session.updatedAt) {
        SimpleDateFormat("MMM d · HH:mm", Locale.US).format(Date(session.updatedAt))
    }

    Surface(
        shape = MaterialTheme.shapes.large,
        color = scheme.surfaceContainerLow,
        border = BorderStroke(1.dp, scheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("session_card_${session.id}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, top = 14.dp, bottom = 14.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = session.projectName,
                    style = MaterialTheme.typography.titleMedium,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (session.projectPath.isNotBlank()) {
                    Text(
                        text = session.projectPath,
                        style = CodeLabelStyle,
                        color = scheme.secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(top = 2.dp),
                ) {
                    Text(
                        text = session.activeModelId?.takeIf { it.isNotBlank() } ?: providerName,
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ChatBubbleOutline,
                            contentDescription = "Message count",
                            tint = scheme.onSurfaceVariant,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = "${session.messages.size}",
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        text = dateLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }

            IconButton(
                onClick = onDelete,
                modifier = Modifier.testTag("delete_session_${session.id}"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = "Delete session",
                    tint = scheme.onSurfaceVariant,
                )
            }
        }
    }
}
