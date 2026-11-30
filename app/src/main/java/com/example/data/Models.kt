package com.example.data

import com.example.ui.theme.ThemeMode
import java.util.UUID

enum class ReasoningEffort(val label: String, val apiValue: String?) {
    AUTO("Auto", null),
    LOW("Low", "low"),
    MEDIUM("Medium", "medium"),
    HIGH("High", "high"),
}

enum class MessageRole(val apiValue: String) {
    SYSTEM("system"),
    USER("user"),
    ASSISTANT("assistant"),
    TOOL("tool"),
}

enum class ToolCallStatus {
    PENDING_APPROVAL,
    APPROVED,
    DENIED,
    EXECUTED,
    FAILED,
}

data class AgentToolCall(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val argumentsJson: String = "{}",
    val targetPath: String = "",
    val previewContent: String = "",
    val status: ToolCallStatus = ToolCallStatus.PENDING_APPROVAL,
    val resultOutput: String = "",
)

data class ChatAttachment(
    val id: String = UUID.randomUUID().toString(),
    val fileName: String = "",
    val mimeType: String = "application/octet-stream",
    val sizeBytes: Long = 0L,
    val textContent: String? = null,
    val base64Data: String? = null,
) {
    val isImage: Boolean
        get() = mimeType.startsWith("image/", ignoreCase = true)

    val isVideo: Boolean
        get() = mimeType.startsWith("video/", ignoreCase = true)

    val isTextLike: Boolean
        get() = textContent != null
}

data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val role: MessageRole = MessageRole.USER,
    val content: String = "",
    val thinking: String = "",
    val attachments: List<ChatAttachment> = emptyList(),
    val toolCalls: List<AgentToolCall> = emptyList(),
    val toolCallId: String? = null,
    val toolName: String? = null,
    val providerName: String? = null,
    val modelId: String? = null,
    val timestamp: Long = System.currentTimeMillis(),
    val isStreaming: Boolean = false,
    val isError: Boolean = false,
)

data class Session(
    val id: String = UUID.randomUUID().toString(),
    val projectName: String = "Untitled Project",
    val projectPath: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val activeProviderId: String? = null,
    val activeModelId: String? = null,
    val reasoningEffort: ReasoningEffort = ReasoningEffort.AUTO,
    val messages: List<ChatMessage> = emptyList(),
)

data class ApiProvider(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val baseUrl: String = "",
    val apiKey: String = "",
    val enabled: Boolean = true,
    val isLocalOffline: Boolean = false,
    val priorityOrder: Int = 0,
    val models: List<String> = emptyList(),
    val selectedModel: String = "",
    val lastError: String? = null,
) {
    fun normalizedBaseUrl(): String {
        val trimmed = baseUrl.trim().trimEnd('/')
        return if (trimmed.isEmpty()) "http://127.0.0.1:8080/v1" else trimmed
    }
}

data class Skill(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val description: String = "",
    val instructions: String = "",
    val enabled: Boolean = true,
    val sourcePath: String? = null,
    val isProjectDetected: Boolean = false,
)

data class CustomCommand(
    val id: String = UUID.randomUUID().toString(),
    val trigger: String = "",
    val description: String = "",
    val promptTemplate: String = "",
)

data class McpServerConfig(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val url: String = "",
    val apiKey: String = "",
    val enabled: Boolean = true,
)

enum class PermissionAction(val label: String) {
    ALLOW("Allow"),
    ASK("Ask"),
    DENY("Deny"),
}

data class PermissionRule(
    val id: String = UUID.randomUUID().toString(),
    val toolName: String = "write_file",
    val pathPattern: String = "*",
    val action: PermissionAction = PermissionAction.ASK,
    val enabled: Boolean = true,
)

data class LocalEngineConfig(
    val modelPath: String = "",
    val modelDisplayName: String = "",
    val port: Int = 8080,
    val contextSize: Int = 4096,
    val threads: Int = 6,
)

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val dynamicColor: Boolean = false,
    val autoApproveAllPermissions: Boolean = false,
    val autoFallbackEnabled: Boolean = true,
    val defaultReasoningEffort: ReasoningEffort = ReasoningEffort.AUTO,
    val localEngineConfig: LocalEngineConfig = LocalEngineConfig(),
)

data class AppBackup(
    val schemaVersion: Int = 1,
    val exportedAt: Long = System.currentTimeMillis(),
    val appName: String = "GG Code",
    val settings: AppSettings = AppSettings(),
    val providers: List<ApiProvider> = emptyList(),
    val skills: List<Skill> = emptyList(),
    val customCommands: List<CustomCommand> = emptyList(),
    val mcpServers: List<McpServerConfig> = emptyList(),
    val permissionRules: List<PermissionRule> = emptyList(),
)

object DefaultData {
    const val OFFLINE_PROVIDER_ID = "builtin_offline_local_qwen"

    fun offlineLocalProvider(port: Int = 8080): ApiProvider = ApiProvider(
        id = OFFLINE_PROVIDER_ID,
        name = "Offline Local (Qwen)",
        baseUrl = "http://127.0.0.1:$port/v1",
        apiKey = "local-no-key",
        enabled = true,
        isLocalOffline = true,
        priorityOrder = 99,
        models = listOf("local-gguf-model"),
        selectedModel = "local-gguf-model",
    )

    fun defaultPermissionRules(): List<PermissionRule> = listOf(
        PermissionRule(
            id = "rule_list_files",
            toolName = "list_files",
            pathPattern = "*",
            action = PermissionAction.ALLOW,
            enabled = true,
        ),
        PermissionRule(
            id = "rule_read_file",
            toolName = "read_file",
            pathPattern = "*",
            action = PermissionAction.ALLOW,
            enabled = true,
        ),
        PermissionRule(
            id = "rule_write_file",
            toolName = "write_file",
            pathPattern = "*",
            action = PermissionAction.ASK,
            enabled = true,
        ),
    )

    fun defaultCustomCommands(): List<CustomCommand> = listOf(
        CustomCommand(
            id = "cmd_init",
            trigger = "/init",
            description = "Inspect the project workspace and generate a concise project summary",
            promptTemplate = "Inspect the project folder using list_files and read key configuration/source files. Summarize the architecture, tech stack, build setup, and key entry points.",
        ),
        CustomCommand(
            id = "cmd_fix",
            trigger = "/fix",
            description = "Scan files for bugs and propose targeted fixes",
            promptTemplate = "Analyze the project files for bugs, crashes, edge cases, or logic errors. Explain each issue briefly and apply minimal, clean fixes.",
        ),
        CustomCommand(
            id = "cmd_tests",
            trigger = "/tests",
            description = "Generate unit tests for core project modules",
            promptTemplate = "Review the main logic files in this project and write clean, well-structured unit tests covering happy paths and edge cases.",
        ),
    )

    fun defaultSkills(): List<Skill> = listOf(
        Skill(
            id = "skill_clean_kotlin",
            name = "Clean Android & Kotlin",
            description = "Enforces idiomatic Kotlin, Compose Material 3, and null-safe patterns",
            instructions = "Write idiomatic, null-safe Kotlin. Prefer immutable data classes, StateFlow, Jetpack Compose Material 3, and concise, readable functions without placeholders.",
            enabled = true,
        ),
    )
}
