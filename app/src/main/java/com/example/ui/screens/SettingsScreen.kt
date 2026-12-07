package com.example.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.ApiProvider
import com.example.data.CustomCommand
import com.example.data.McpServerConfig
import com.example.data.PermissionRule
import com.example.data.Skill
import com.example.service.LlmServerStatus
import com.example.service.LocalLlmState
import com.example.ui.components.AppPermissionsSectionCard
import com.example.ui.components.CommandEditorDialog
import com.example.ui.components.McpServerEditorDialog
import com.example.ui.components.PermissionRuleEditorDialog
import com.example.ui.components.ProviderEditorDialog
import com.example.ui.components.SkillEditorDialog
import com.example.ui.theme.CodeLabelStyle
import com.example.ui.theme.CodeTextStyle
import com.example.ui.theme.GGCodeTheme
import com.example.ui.theme.ThemeMode
import com.example.viewmodel.GGCodeUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    uiState: GGCodeUiState,
    localLlmState: LocalLlmState,
    isNativeBinaryInstalled: Boolean,
    onNavigateBack: () -> Unit,
    onSelectLocalModelUri: (Uri) -> Unit,
    onSelectLocalModelPath: (String) -> Unit,
    onUpdateEngineParams: (port: Int, contextSize: Int, threads: Int) -> Unit,
    onStartLocalServer: () -> Unit,
    onStopLocalServer: () -> Unit,
    onSaveProvider: (ApiProvider) -> Unit,
    onDeleteProvider: (String) -> Unit,
    onToggleProvider: (String, Boolean) -> Unit,
    onMoveProviderPriority: (String, Boolean) -> Unit,
    onFetchModels: (String) -> Unit,
    onToggleAutoFallback: (Boolean) -> Unit,
    onExportBackupUri: (Uri) -> Unit,
    onImportBackupUri: (Uri) -> Unit,
    onShareBackup: () -> Unit,
    onToggleAutoApproveAll: (Boolean) -> Unit,
    onAddPermissionRule: (PermissionRule) -> Unit,
    onTogglePermissionRule: (String, Boolean) -> Unit,
    onDeletePermissionRule: (String) -> Unit,
    onSaveSkill: (Skill) -> Unit,
    onToggleSkill: (String, Boolean) -> Unit,
    onDeleteSkill: (String) -> Unit,
    onRefreshProjectSkills: () -> Unit,
    onSaveCommand: (CustomCommand) -> Unit,
    onDeleteCommand: (String) -> Unit,
    onSaveMcpServer: (McpServerConfig) -> Unit,
    onToggleMcpServer: (String, Boolean) -> Unit,
    onDeleteMcpServer: (String) -> Unit,
    onUpdateThemeMode: (ThemeMode) -> Unit,
    onUpdateDynamicColor: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val extended = GGCodeTheme.extendedColors

    var showProviderDialog by remember { mutableStateOf(false) }
    var editingProvider by remember { mutableStateOf<ApiProvider?>(null) }

    var showSkillDialog by remember { mutableStateOf(false) }
    var editingSkill by remember { mutableStateOf<Skill?>(null) }

    var showCommandDialog by remember { mutableStateOf(false) }
    var editingCommand by remember { mutableStateOf<CustomCommand?>(null) }

    var showMcpDialog by remember { mutableStateOf(false) }
    var editingMcp by remember { mutableStateOf<McpServerConfig?>(null) }

    var showRuleDialog by remember { mutableStateOf(false) }
    var showLogs by remember { mutableStateOf(false) }

    val engineCfg = uiState.settings.localEngineConfig
    var modelPathDraft by remember(engineCfg.modelPath) { mutableStateOf(engineCfg.modelPath) }
    var portDraft by remember(engineCfg.port) { mutableStateOf(engineCfg.port.toString()) }
    var ctxDraft by remember(engineCfg.contextSize) { mutableStateOf(engineCfg.contextSize.toString()) }
    var threadsDraft by remember(engineCfg.threads) { mutableStateOf(engineCfg.threads.toString()) }

    val ggufPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) onSelectLocalModelUri(uri)
    }

    val exportJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) onExportBackupUri(uri)
    }

    val importJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) onImportBackupUri(uri)
    }

    val notificationPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { _ -> }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = scheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = scheme.surface),
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.testTag("settings_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                        )
                    }
                },
                title = { Text("Settings", style = MaterialTheme.typography.titleLarge) },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 700.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // 0. APP PERMISSIONS & SYSTEM ACCESS
                item(key = "section_app_permissions") {
                    AppPermissionsSectionCard()
                }

                // 1. INBUILT OFFLINE AI ENGINE
                item(key = "section_offline_engine") {
                    SettingsSectionCard(
                        title = "Inbuilt Offline AI Engine",
                        subtitle = "Runs libllama_server.so locally on 127.0.0.1:${engineCfg.port}",
                        icon = Icons.Outlined.Memory,
                    ) {
                        val statusColor = when (localLlmState.status) {
                            LlmServerStatus.LIVE -> extended.liveStatus
                            LlmServerStatus.STARTING -> scheme.tertiary
                            LlmServerStatus.ERROR -> scheme.error
                            LlmServerStatus.STANDBY -> scheme.onSurfaceVariant
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(statusColor),
                                )
                                Text(
                                    text = localLlmState.status.displayLabel,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = statusColor,
                                )
                            }
                            Text(
                                text = if (isNativeBinaryInstalled) "Binary OK" else "Binary missing",
                                style = CodeLabelStyle,
                                color = if (isNativeBinaryInstalled) extended.liveStatus else scheme.tertiary,
                            )
                        }

                        if (!isNativeBinaryInstalled) {
                            Text(
                                text = "Place compiled libllama_server.so in app/src/main/jniLibs/arm64-v8a/ before building.",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.tertiary,
                            )
                        }

                        if (!localLlmState.errorMessage.isNullOrBlank()) {
                            Text(
                                text = localLlmState.errorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.error,
                            )
                        }

                        OutlinedTextField(
                            value = modelPathDraft,
                            onValueChange = {
                                modelPathDraft = it
                                onSelectLocalModelPath(it)
                            },
                            label = { Text("GGUF Model File Path") },
                            placeholder = { Text("/storage/emulated/0/Download/Qwen3-8B-Q4_K_M.gguf") },
                            singleLine = true,
                            trailingIcon = {
                                IconButton(
                                    onClick = { ggufPicker.launch(arrayOf("*/*")) },
                                    modifier = Modifier.testTag("pick_gguf_button"),
                                ) {
                                    Icon(Icons.Outlined.FolderOpen, contentDescription = "Pick GGUF file")
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = portDraft,
                                onValueChange = { portDraft = it.filter(Char::isDigit) },
                                label = { Text("Port") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = ctxDraft,
                                onValueChange = { ctxDraft = it.filter(Char::isDigit) },
                                label = { Text("Ctx (-c)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = threadsDraft,
                                onValueChange = { threadsDraft = it.filter(Char::isDigit) },
                                label = { Text("Threads (-t)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (localLlmState.isRunningOrStarting) {
                                Button(
                                    onClick = onStopLocalServer,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = scheme.errorContainer,
                                        contentColor = scheme.onErrorContainer,
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("settings_stop_server_button"),
                                ) {
                                    Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Stop Server")
                                }
                            } else {
                                Button(
                                    onClick = {
                                        onSelectLocalModelPath(modelPathDraft)
                                        onUpdateEngineParams(
                                            portDraft.toIntOrNull() ?: 8080,
                                            ctxDraft.toIntOrNull() ?: 4096,
                                            threadsDraft.toIntOrNull() ?: 6,
                                        )
                                        onStartLocalServer()
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("settings_start_server_button"),
                                ) {
                                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Start Server")
                                }
                            }

                            OutlinedButton(onClick = { showLogs = !showLogs }) {
                                Text(if (showLogs) "Hide Logs" else "Logs")
                            }
                        }

                        AnimatedVisibility(visible = showLogs) {
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = extended.codeBlockBackground,
                                border = BorderStroke(1.dp, extended.codeBlockBorder),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = localLlmState.recentLogs
                                        .takeLast(20)
                                        .joinToString("\n")
                                        .ifBlank { "No engine logs yet." },
                                    style = CodeTextStyle,
                                    color = scheme.onSurfaceVariant,
                                    modifier = Modifier.padding(10.dp),
                                )
                            }
                        }
                    }
                }

                // 2. HYBRID API PROVIDERS & FALLBACK ORDER
                item(key = "section_providers") {
                    SettingsSectionCard(
                        title = "AI Providers & Fallback Order",
                        subtitle = "Top-to-bottom priority when auto-switching on errors or rate limits",
                        icon = Icons.Outlined.Hub,
                        headerAction = {
                            FilledTonalButton(
                                onClick = {
                                    editingProvider = null
                                    showProviderDialog = true
                                },
                                modifier = Modifier.testTag("add_provider_button"),
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Add")
                            }
                        },
                    ) {
                        SettingsSwitchRow(
                            title = "Auto-switch & Fallback",
                            subtitle = "Automatically try next enabled provider on rate limit or failure",
                            checked = uiState.settings.autoFallbackEnabled,
                            onCheckedChange = onToggleAutoFallback,
                            tag = "auto_fallback_switch",
                        )

                        HorizontalDivider(color = scheme.outlineVariant)

                        uiState.providers.sortedBy { it.priorityOrder }.forEachIndexed { idx, provider ->
                            ProviderRowItem(
                                provider = provider,
                                index = idx,
                                totalCount = uiState.providers.size,
                                isFetching = uiState.fetchingModelsProviderId == provider.id,
                                onToggleEnabled = { onToggleProvider(provider.id, it) },
                                onMoveUp = { onMoveProviderPriority(provider.id, true) },
                                onMoveDown = { onMoveProviderPriority(provider.id, false) },
                                onFetchModels = { onFetchModels(provider.id) },
                                onEdit = {
                                    editingProvider = provider
                                    showProviderDialog = true
                                },
                                onDelete = { onDeleteProvider(provider.id) },
                            )
                            if (idx < uiState.providers.lastIndex) {
                                HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.6f))
                            }
                        }
                    }
                }

                // 3. BACKUP EXPORT / IMPORT / SHARE (.JSON)
                item(key = "section_backup") {
                    SettingsSectionCard(
                        title = "Backup & Transfer (.json)",
                        subtitle = "Export, import, or share all providers, API keys, skills, and rules",
                        icon = Icons.Outlined.Storage,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilledTonalButton(
                                onClick = { exportJsonLauncher.launch("ggcode_backup.json") },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("export_json_button"),
                            ) {
                                Icon(Icons.Outlined.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Export")
                            }
                            FilledTonalButton(
                                onClick = { importJsonLauncher.launch(arrayOf("application/json", "*/*")) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("import_json_button"),
                            ) {
                                Icon(Icons.Outlined.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Import")
                            }
                            OutlinedButton(
                                onClick = onShareBackup,
                                modifier = Modifier.testTag("share_json_button"),
                            ) {
                                Icon(Icons.Outlined.Share, contentDescription = "Share JSON", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }

                // 4. AGENT PERMISSIONS & ANDROID SYSTEM SHORTCUTS
                item(key = "section_permissions") {
                    val hasAllFiles = isAllFilesAccessGranted()
                    val isBatteryIgnored = isIgnoringBatteryOptimizations(context)
                    val hasNotifications = isNotificationPermissionGranted(context)

                    SettingsSectionCard(
                        title = "Permissions & System Access",
                        subtitle = "Workspace file access, background stability, and agent approval rules",
                        icon = Icons.Outlined.Security,
                    ) {
                        SystemPermissionRow(
                            icon = Icons.Outlined.Storage,
                            title = "All Files Access (MANAGE_EXTERNAL_STORAGE)",
                            status = if (hasAllFiles) "Granted" else "Required for local folders",
                            granted = hasAllFiles,
                            onClick = { openAllFilesAccessSettings(context) },
                            tag = "shortcut_all_files_button",
                        )
                        SystemPermissionRow(
                            icon = Icons.Outlined.BatteryChargingFull,
                            title = "Battery Optimization",
                            status = if (isBatteryIgnored) "Unrestricted" else "Tap to keep LLM alive",
                            granted = isBatteryIgnored,
                            onClick = { openBatteryOptimizationSettings(context) },
                            tag = "shortcut_battery_button",
                        )
                        SystemPermissionRow(
                            icon = Icons.Outlined.NotificationsActive,
                            title = "Notifications",
                            status = if (hasNotifications) "Allowed" else "Tap to enable status alerts",
                            granted = hasNotifications,
                            onClick = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotifications) {
                                    notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    openNotificationSettings(context)
                                }
                            },
                            tag = "shortcut_notifications_button",
                        )

                        HorizontalDivider(color = scheme.outlineVariant)

                        SettingsSwitchRow(
                            title = "Auto-approve all permissions",
                            subtitle = "Allow agent file edits without prompting before each write_file",
                            checked = uiState.settings.autoApproveAllPermissions,
                            onCheckedChange = onToggleAutoApproveAll,
                            tag = "auto_approve_switch",
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Permission Rules (${uiState.permissionRules.size})",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            TextButton(
                                onClick = { showRuleDialog = true },
                                modifier = Modifier.testTag("add_permission_rule_button"),
                            ) {
                                Text("+ Add Rule")
                            }
                        }

                        uiState.permissionRules.forEach { rule ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${rule.toolName} · ${rule.pathPattern}",
                                        style = CodeLabelStyle,
                                        color = scheme.onSurface,
                                    )
                                    Text(
                                        text = rule.action.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = scheme.primary,
                                    )
                                }
                                Switch(
                                    checked = rule.enabled,
                                    onCheckedChange = { onTogglePermissionRule(rule.id, it) },
                                )
                                IconButton(onClick = { onDeletePermissionRule(rule.id) }) {
                                    Icon(
                                        Icons.Outlined.DeleteOutline,
                                        contentDescription = "Delete rule",
                                        tint = scheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }

                // 5. SKILLS, CUSTOM COMMANDS & REMOTE MCP SERVERS
                item(key = "section_skills_commands_mcp") {
                    SettingsSectionCard(
                        title = "Skills, Commands & Remote MCP",
                        subtitle = "Auto-detects .ggcode/skills/*/SKILL.md in the active workspace",
                        icon = Icons.Outlined.Hub,
                    ) {
                        // Skills header
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Skills (${uiState.allActiveSkills.size})",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Row {
                                IconButton(onClick = onRefreshProjectSkills) {
                                    Icon(Icons.Outlined.Refresh, contentDescription = "Rescan project skills")
                                }
                                TextButton(
                                    onClick = {
                                        editingSkill = null
                                        showSkillDialog = true
                                    },
                                    modifier = Modifier.testTag("add_skill_button"),
                                ) {
                                    Text("+ Skill")
                                }
                            }
                        }

                        uiState.allActiveSkills.forEach { skill ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (skill.isProjectDetected) "${skill.name} (project)" else skill.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = scheme.onSurface,
                                    )
                                    Text(
                                        text = skill.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = scheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Switch(
                                    checked = skill.enabled,
                                    onCheckedChange = { onToggleSkill(skill.id, it) },
                                )
                                if (!skill.isProjectDetected) {
                                    IconButton(
                                        onClick = {
                                            editingSkill = skill
                                            showSkillDialog = true
                                        },
                                    ) {
                                        Icon(Icons.Outlined.Edit, contentDescription = "Edit skill")
                                    }
                                    IconButton(onClick = { onDeleteSkill(skill.id) }) {
                                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete skill")
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = scheme.outlineVariant)

                        // Custom Commands
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Custom Commands (${uiState.customCommands.size})",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            TextButton(
                                onClick = {
                                    editingCommand = null
                                    showCommandDialog = true
                                },
                                modifier = Modifier.testTag("add_command_button"),
                            ) {
                                Text("+ Command")
                            }
                        }

                        uiState.customCommands.forEach { cmd ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = cmd.trigger,
                                        style = CodeLabelStyle,
                                        color = scheme.secondary,
                                    )
                                    Text(
                                        text = cmd.description.ifBlank { cmd.promptTemplate },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = scheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        editingCommand = cmd
                                        showCommandDialog = true
                                    },
                                ) {
                                    Icon(Icons.Outlined.Edit, contentDescription = "Edit command")
                                }
                                IconButton(onClick = { onDeleteCommand(cmd.id) }) {
                                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete command")
                                }
                            }
                        }

                        HorizontalDivider(color = scheme.outlineVariant)

                        // Remote MCP Servers
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Remote MCP Servers (${uiState.mcpServers.size})",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            TextButton(
                                onClick = {
                                    editingMcp = null
                                    showMcpDialog = true
                                },
                                modifier = Modifier.testTag("add_mcp_button"),
                            ) {
                                Text("+ MCP URL")
                            }
                        }

                        if (uiState.mcpServers.isEmpty()) {
                            Text(
                                text = "No remote MCP server URLs added yet.",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                            )
                        } else {
                            uiState.mcpServers.forEach { server ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(server.name, style = MaterialTheme.typography.bodyMedium)
                                        Text(
                                            text = server.url,
                                            style = CodeLabelStyle,
                                            color = scheme.secondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Switch(
                                        checked = server.enabled,
                                        onCheckedChange = { onToggleMcpServer(server.id, it) },
                                    )
                                    IconButton(
                                        onClick = {
                                            editingMcp = server
                                            showMcpDialog = true
                                        },
                                    ) {
                                        Icon(Icons.Outlined.Edit, contentDescription = "Edit MCP server")
                                    }
                                    IconButton(onClick = { onDeleteMcpServer(server.id) }) {
                                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete MCP server")
                                    }
                                }
                            }
                        }
                    }
                }

                // 6. APPEARANCE
                item(key = "section_appearance") {
                    SettingsSectionCard(
                        title = "Appearance",
                        subtitle = "Dark default with System/Light/Dark and Material You Dynamic Color",
                        icon = Icons.Outlined.Palette,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ThemeMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = uiState.settings.themeMode == mode,
                                    onClick = { onUpdateThemeMode(mode) },
                                    label = { Text(mode.label) },
                                    modifier = Modifier.testTag("settings_theme_${mode.name.lowercase()}"),
                                )
                            }
                        }

                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            SettingsSwitchRow(
                                title = "Dynamic Color (Material You)",
                                subtitle = "Use wallpaper accent palette on Android 12+",
                                checked = uiState.settings.dynamicColor,
                                onCheckedChange = onUpdateDynamicColor,
                                tag = "settings_dynamic_color_switch",
                            )
                        }
                    }
                }

                item { Spacer(modifier = Modifier.height(24.dp)) }
            }
        }
    }

    if (showProviderDialog) {
        ProviderEditorDialog(
            initial = editingProvider,
            onDismiss = { showProviderDialog = false },
            onSave = {
                showProviderDialog = false
                onSaveProvider(it)
            },
        )
    }

    if (showSkillDialog) {
        SkillEditorDialog(
            initial = editingSkill,
            onDismiss = { showSkillDialog = false },
            onSave = {
                showSkillDialog = false
                onSaveSkill(it)
            },
        )
    }

    if (showCommandDialog) {
        CommandEditorDialog(
            initial = editingCommand,
            onDismiss = { showCommandDialog = false },
            onSave = {
                showCommandDialog = false
                onSaveCommand(it)
            },
        )
    }

    if (showMcpDialog) {
        McpServerEditorDialog(
            initial = editingMcp,
            onDismiss = { showMcpDialog = false },
            onSave = {
                showMcpDialog = false
                onSaveMcpServer(it)
            },
        )
    }

    if (showRuleDialog) {
        PermissionRuleEditorDialog(
            onDismiss = { showRuleDialog = false },
            onSave = {
                showRuleDialog = false
                onAddPermissionRule(it)
            },
        )
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    headerAction: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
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
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = title,
                        tint = scheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            color = scheme.onSurface,
                        )
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
                headerAction?.invoke()
            }
            content()
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tag: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(tag),
        )
    }
}

@Composable
private fun ProviderRowItem(
    provider: ApiProvider,
    index: Int,
    totalCount: Int,
    isFetching: Boolean,
    onToggleEnabled: (Boolean) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onFetchModels: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "#${index + 1} · ${provider.name}",
                    style = MaterialTheme.typography.titleSmall,
                    color = scheme.onSurface,
                )
                Text(
                    text = provider.baseUrl,
                    style = CodeLabelStyle,
                    color = scheme.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (provider.models.isNotEmpty()) {
                    Text(
                        text = "${provider.models.size} models · active: ${provider.selectedModel.ifBlank { provider.models.first() }}",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!provider.lastError.isNullOrBlank()) {
                    Text(
                        text = provider.lastError,
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.error,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Switch(
                checked = provider.enabled,
                onCheckedChange = onToggleEnabled,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            OutlinedButton(
                onClick = onFetchModels,
                enabled = !isFetching,
                modifier = Modifier.testTag("fetch_models_${provider.id}"),
            ) {
                if (isFetching) {
                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text("Fetch models")
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onMoveUp, enabled = index > 0) {
                    Icon(Icons.Filled.ArrowUpward, contentDescription = "Move priority up")
                }
                IconButton(onClick = onMoveDown, enabled = index < totalCount - 1) {
                    Icon(Icons.Filled.ArrowDownward, contentDescription = "Move priority down")
                }
                IconButton(onClick = onEdit) {
                    Icon(Icons.Outlined.Edit, contentDescription = "Edit provider")
                }
                if (!provider.isLocalOffline) {
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete provider")
                    }
                }
            }
        }
    }
}

@Composable
private fun SystemPermissionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    status: String,
    granted: Boolean,
    onClick: () -> Unit,
    tag: String,
) {
    val scheme = MaterialTheme.colorScheme
    val extended = GGCodeTheme.extendedColors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = if (granted) extended.liveStatus else scheme.tertiary,
                modifier = Modifier.size(20.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.bodyMedium)
                Text(
                    text = status,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (granted) extended.liveStatus else scheme.onSurfaceVariant,
                )
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        OutlinedButton(
            onClick = onClick,
            modifier = Modifier.testTag(tag),
        ) {
            Text(if (granted) "Manage" else "Grant")
        }
    }
}

private fun isAllFilesAccessGranted(): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Environment.isExternalStorageManager()
    } else {
        true
    }
}

private fun isIgnoringBatteryOptimizations(context: Context): Boolean {
    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
    return pm.isIgnoringBatteryOptimizations(context.packageName)
}

private fun isNotificationPermissionGranted(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
    } else {
        true
    }
}

private fun openAllFilesAccessSettings(context: Context) {
    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Intent(
            Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
            Uri.parse("package:${context.packageName}"),
        )
    } else {
        Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}"),
        )
    }
    runCatching { context.startActivity(intent) }.onFailure {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
        }
    }
}

private fun openBatteryOptimizationSettings(context: Context) {
    val directIntent = Intent(
        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
        Uri.parse("package:${context.packageName}"),
    )
    runCatching { context.startActivity(directIntent) }.onFailure {
        runCatching { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
    }
}

private fun openNotificationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    }
    runCatching { context.startActivity(intent) }
}
