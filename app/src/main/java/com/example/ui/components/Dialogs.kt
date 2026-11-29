package com.example.ui.components

import android.os.Environment
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.ApiProvider
import com.example.data.CustomCommand
import com.example.data.McpServerConfig
import com.example.data.PermissionAction
import com.example.data.PermissionRule
import com.example.data.Session
import com.example.data.Skill
import com.example.ui.theme.CodeTextStyle
import com.example.ui.theme.GGCodeTheme
import com.example.viewmodel.PendingToolApproval

@Composable
fun NewSessionDialog(
    existingSessions: List<Session>,
    pickedProjectPath: String,
    pickedCopyFromPath: String,
    onRequestPickProjectFolder: () -> Unit,
    onRequestPickCopyFolder: () -> Unit,
    onDismiss: () -> Unit,
    onCreate: (projectName: String, projectPath: String, copyFromPath: String?) -> Unit,
) {
    val defaultBaseDir = remember {
        "${Environment.getExternalStorageDirectory().absolutePath}/GGCode"
    }
    var projectName by remember { mutableStateOf("") }
    var projectPath by remember(pickedProjectPath) {
        mutableStateOf(pickedProjectPath.ifBlank { "$defaultBaseDir/MyProject" })
    }
    var enableCopy by remember { mutableStateOf(false) }
    var copyFromPath by remember(pickedCopyFromPath) {
        mutableStateOf(
            pickedCopyFromPath.ifBlank {
                existingSessions.firstOrNull { it.projectPath.isNotBlank() }?.projectPath.orEmpty()
            },
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Coding Session", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = projectName,
                    onValueChange = { projectName = it },
                    label = { Text("Project Name") },
                    placeholder = { Text("e.g., MyKotlinApp") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("new_session_name_input"),
                )

                OutlinedTextField(
                    value = projectPath,
                    onValueChange = { projectPath = it },
                    label = { Text("Local Project Folder Path") },
                    placeholder = { Text("/storage/emulated/0/GGCode/MyApp") },
                    singleLine = true,
                    trailingIcon = {
                        IconButton(
                            onClick = onRequestPickProjectFolder,
                            modifier = Modifier.testTag("pick_project_folder_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.FolderOpen,
                                contentDescription = "Browse folder",
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("new_session_path_input"),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Copy from another project",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Switch(
                        checked = enableCopy,
                        onCheckedChange = { enableCopy = it },
                        modifier = Modifier.testTag("copy_project_switch"),
                    )
                }

                if (enableCopy) {
                    OutlinedTextField(
                        value = copyFromPath,
                        onValueChange = { copyFromPath = it },
                        label = { Text("Source Project Folder") },
                        placeholder = { Text("/storage/emulated/0/GGCode/Template") },
                        singleLine = true,
                        trailingIcon = {
                            IconButton(onClick = onRequestPickCopyFolder) {
                                Icon(
                                    imageVector = Icons.Outlined.FolderOpen,
                                    contentDescription = "Pick source folder",
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val resolvedName = projectName.trim().ifBlank {
                        projectPath.trimEnd('/').substringAfterLast('/').ifBlank { "New Project" }
                    }
                    onCreate(
                        resolvedName,
                        projectPath.trim(),
                        if (enableCopy && copyFromPath.isNotBlank()) copyFromPath.trim() else null,
                    )
                },
                modifier = Modifier.testTag("confirm_new_session_button"),
            ) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
fun ToolApprovalDialog(
    pending: PendingToolApproval,
    onApprove: (rememberAllowRule: Boolean) -> Unit,
    onDeny: () -> Unit,
) {
    var rememberRule by remember(pending.toolCall.id) { mutableStateOf(false) }
    val extended = GGCodeTheme.extendedColors
    val scheme = MaterialTheme.colorScheme

    AlertDialog(
        onDismissRequest = onDeny,
        title = {
            Text(
                text = "Approve Agent Tool",
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Tool: ${pending.toolCall.name}",
                    style = MaterialTheme.typography.labelLarge,
                    color = scheme.tertiary,
                )
                if (pending.toolCall.targetPath.isNotBlank()) {
                    Text(
                        text = "Target: ${pending.toolCall.targetPath}",
                        style = CodeTextStyle,
                        color = scheme.secondary,
                    )
                }

                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = extended.codeBlockBackground,
                    border = BorderStroke(1.dp, extended.codeBlockBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 72.dp, max = 240.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .verticalScroll(rememberScrollState())
                            .padding(10.dp),
                    ) {
                        Text(
                            text = pending.toolCall.previewContent.take(4000)
                                .ifBlank { pending.toolCall.argumentsJson },
                            style = CodeTextStyle,
                            color = scheme.onSurface,
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Checkbox(
                        checked = rememberRule,
                        onCheckedChange = { rememberRule = it },
                        modifier = Modifier.testTag("remember_tool_rule_checkbox"),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Always allow ${pending.toolCall.name} for this path",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onApprove(rememberRule) },
                modifier = Modifier.testTag("approve_tool_button"),
            ) {
                Text("Approve")
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDeny,
                modifier = Modifier.testTag("deny_tool_button"),
            ) {
                Text("Deny")
            }
        },
    )
}

@Composable
fun ProviderEditorDialog(
    initial: ApiProvider?,
    onDismiss: () -> Unit,
    onSave: (ApiProvider) -> Unit,
) {
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var baseUrl by remember { mutableStateOf(initial?.baseUrl ?: "https://api.openai.com/v1") }
    var apiKey by remember { mutableStateOf(initial?.apiKey.orEmpty()) }
    var defaultModel by remember { mutableStateOf(initial?.selectedModel.orEmpty()) }
    var showKey by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add API Provider" else "Edit Provider") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Provider Name") },
                    placeholder = { Text("e.g., OpenRouter, DeepSeek, Groq") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("provider_name_input"),
                )
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = { Text("Base URL (OpenAI-compatible)") },
                    placeholder = { Text("https://api.openai.com/v1") },
                    singleLine = true,
                    enabled = initial?.isLocalOffline != true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("provider_url_input"),
                )
                if (initial?.isLocalOffline != true) {
                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it },
                        label = { Text("API Key") },
                        placeholder = { Text("sk-...") },
                        singleLine = true,
                        visualTransformation = if (showKey) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        trailingIcon = {
                            IconButton(onClick = { showKey = !showKey }) {
                                Icon(
                                    imageVector = if (showKey) {
                                        Icons.Outlined.VisibilityOff
                                    } else {
                                        Icons.Outlined.Visibility
                                    },
                                    contentDescription = "Toggle API key visibility",
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("provider_key_input"),
                    )
                }
                OutlinedTextField(
                    value = defaultModel,
                    onValueChange = { defaultModel = it },
                    label = { Text("Default Model ID (optional)") },
                    placeholder = { Text("e.g., qwen/qwen3-coder or gpt-4o") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank() && baseUrl.isNotBlank(),
                onClick = {
                    val existingModels = initial?.models.orEmpty()
                    val cleanModel = defaultModel.trim()
                    val mergedModels = if (cleanModel.isNotBlank() && cleanModel !in existingModels) {
                        listOf(cleanModel) + existingModels
                    } else {
                        existingModels
                    }
                    val saved = (initial ?: ApiProvider()).copy(
                        name = name.trim(),
                        baseUrl = baseUrl.trim(),
                        apiKey = apiKey.trim(),
                        selectedModel = cleanModel,
                        models = mergedModels,
                    )
                    onSave(saved)
                },
                modifier = Modifier.testTag("save_provider_button"),
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
fun SkillEditorDialog(
    initial: Skill?,
    onDismiss: () -> Unit,
    onSave: (Skill) -> Unit,
) {
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var description by remember { mutableStateOf(initial?.description.orEmpty()) }
    var instructions by remember { mutableStateOf(initial?.instructions.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add Reusable Skill" else "Edit Skill") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Skill Name") },
                    placeholder = { Text("e.g., Compose Performance") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Short Description") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = instructions,
                    onValueChange = { instructions = it },
                    label = { Text("System Prompt Instructions") },
                    minLines = 4,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank() && instructions.isNotBlank(),
                onClick = {
                    val saved = (initial ?: Skill()).copy(
                        name = name.trim(),
                        description = description.trim().ifBlank { "Custom reusable skill" },
                        instructions = instructions.trim(),
                    )
                    onSave(saved)
                },
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
fun CommandEditorDialog(
    initial: CustomCommand?,
    onDismiss: () -> Unit,
    onSave: (CustomCommand) -> Unit,
) {
    var trigger by remember { mutableStateOf(initial?.trigger ?: "/") }
    var description by remember { mutableStateOf(initial?.description.orEmpty()) }
    var template by remember { mutableStateOf(initial?.promptTemplate.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add Custom Command" else "Edit Command") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = trigger,
                    onValueChange = { trigger = it },
                    label = { Text("Slash Trigger") },
                    placeholder = { Text("/review") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = template,
                    onValueChange = { template = it },
                    label = { Text("Prompt Template") },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                enabled = trigger.trim().length > 1 && template.isNotBlank(),
                onClick = {
                    onSave(
                        (initial ?: CustomCommand()).copy(
                            trigger = trigger.trim(),
                            description = description.trim(),
                            promptTemplate = template.trim(),
                        ),
                    )
                },
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
fun McpServerEditorDialog(
    initial: McpServerConfig?,
    onDismiss: () -> Unit,
    onSave: (McpServerConfig) -> Unit,
) {
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var url by remember { mutableStateOf(initial?.url ?: "https://") }
    var apiKey by remember { mutableStateOf(initial?.apiKey.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add Remote MCP Server" else "Edit MCP Server") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Server Name") },
                    placeholder = { Text("e.g., GitHub MCP") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("Server URL") },
                    placeholder = { Text("https://mcp.example.com/sse") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text("Bearer Token (optional)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank() && url.isNotBlank(),
                onClick = {
                    onSave(
                        (initial ?: McpServerConfig()).copy(
                            name = name.trim(),
                            url = url.trim(),
                            apiKey = apiKey.trim(),
                        ),
                    )
                },
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
fun PermissionRuleEditorDialog(
    onDismiss: () -> Unit,
    onSave: (PermissionRule) -> Unit,
) {
    val toolOptions = listOf("list_files", "read_file", "write_file", "*")
    var selectedTool by remember { mutableStateOf("write_file") }
    var pathPattern by remember { mutableStateOf("*") }
    var selectedAction by remember { mutableStateOf(PermissionAction.ASK) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Permission Rule") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Tool", style = MaterialTheme.typography.labelLarge)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    toolOptions.take(2).forEach { tool ->
                        FilterChip(
                            selected = selectedTool == tool,
                            onClick = { selectedTool = tool },
                            label = { Text(tool) },
                        )
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    toolOptions.drop(2).forEach { tool ->
                        FilterChip(
                            selected = selectedTool == tool,
                            onClick = { selectedTool = tool },
                            label = { Text(if (tool == "*") "All (*)" else tool) },
                        )
                    }
                }

                OutlinedTextField(
                    value = pathPattern,
                    onValueChange = { pathPattern = it },
                    label = { Text("Path Glob Pattern") },
                    placeholder = { Text("*, src/**, *.kt") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Text("Action", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PermissionAction.entries.forEach { action ->
                        FilterChip(
                            selected = selectedAction == action,
                            onClick = { selectedAction = action },
                            label = { Text(action.label) },
                        )
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        PermissionRule(
                            toolName = selectedTool,
                            pathPattern = pathPattern.trim().ifBlank { "*" },
                            action = selectedAction,
                            enabled = true,
                        ),
                    )
                },
            ) {
                Text("Add Rule")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
