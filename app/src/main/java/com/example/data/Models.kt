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
    val toolsDisabled: Boolean = false,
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
    val contextSize: Int = 16384,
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
    const val REA_SKILL_ID = "skill_rea_reverse_engineering"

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

    fun reaSkill(): Skill = Skill(
        id = REA_SKILL_ID,
        name = "REA (Reverse Engineering Anything)",
        description = "Inspect GitHub repos, CI build logs, APKs/ZIPs, and web APIs like a browser to reverse-engineer and rebuild clean code",
        instructions = """
You have built-in REA (Reverse Engineering Anything) capabilities and tools:
1. `github_read`: Browse directories and read source files from any public or private GitHub repo (using owner/repo or full https://github.com/... URL).
2. `github_actions_logs`: Fetch recent GitHub Actions workflow runs and read exact CI build failure logs directly without needing screenshots.
3. `inspect_archive`: Inspect .apk, .zip, or .jar archives—list internal files, read text/XML/JSON entries, and extract package/permissions/activities from binary AndroidManifest.xml.
4. `fetch_url`: Fetch web pages, raw files, or REST API endpoints over HTTP/HTTPS.

REA Workflow:
- When asked to reverse-engineer a GitHub repo, URL, APK, or local project, first map its structure, manifests, dependencies, and entry points using your inspection tools.
- Never copy obfuscated or broken boilerplate blindly; understand the architecture, APIs, and data flow, then write clean, idiomatic, ready-to-compile Kotlin/Compose code with `write_file`.
- When debugging a GitHub Actions build failure, call `github_actions_logs` on the repo first to read the exact compiler/Gradle error before patching files.

APK Decompile, Rebuild & 16 KB Alignment Rules (apktool 3.x):
- Check build type first: A decompiled apktool tree (with `apktool.yml` and `smali/`) has NO Gradle wrapper—never suggest `./gradlew assembleDebug` for it. Only smali/res/manifest changes inside the apktool tree are compiled; standalone `.kt` files are NOT included in an apktool build.
- Never declare a new Android Service/Activity/Application class in `AndroidManifest.xml` unless its compiled smali/dex class actually exists in the APK (otherwise it causes `ClassNotFoundException`).
- Pin `apktool` to match the major/minor version in `apktool.yml` (e.g., `3.0.3`) and verify version before building.
- apktool 3.x flags: NEVER pass `--use-aapt2` (removed in 3.x; aapt2 is always on and passing it aborts the build). Avoid `--copy-original` (reverts manifest patches) and avoid `--debuggable` (re-adds `android:debuggable="true"`).
- 16 KB page alignment (`targetSdkVersion` 35+): Uncompressed `.so` native libs require `zipalign -P 16 -v 4`. Termux's older `zipalign` often lacks `-P 16`, so iterate on Termux (`build_termux.sh`) and run final 16 KB-aligned builds on GitHub Actions.
- Never commit huge baseline APKs or 50MB+ `.so` binaries directly to Git; pass baseline APK URLs via GitHub Actions Secrets (`BASELINE_APK_URL`), restore + SHA-256 verify native libs at build time, and keep proprietary fork repos private.

Autonomous Execution Rule (`run_termux`):
- You have `run_termux` to execute shell commands (`apktool`, `aapt2`, `zipalign`, `apksigner`, `git`, `python`, `bash`) directly on the device.
- NEVER just write a `.sh` script with `write_file` and stop—immediately execute it with `run_termux`, inspect the exit code and output, fix any errors automatically, and verify the resulting APK before finishing.
        """.trimIndent(),
        enabled = true,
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
            id = "rule_github_read",
            toolName = "github_read",
            pathPattern = "*",
            action = PermissionAction.ALLOW,
            enabled = true,
        ),
        PermissionRule(
            id = "rule_github_actions_logs",
            toolName = "github_actions_logs",
            pathPattern = "*",
            action = PermissionAction.ALLOW,
            enabled = true,
        ),
        PermissionRule(
            id = "rule_fetch_url",
            toolName = "fetch_url",
            pathPattern = "*",
            action = PermissionAction.ALLOW,
            enabled = true,
        ),
        PermissionRule(
            id = "rule_inspect_archive",
            toolName = "inspect_archive",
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
            id = "cmd_rea",
            trigger = "/rea",
            description = "Reverse-engineer a GitHub repo URL, APK/ZIP file, or web API",
            promptTemplate = "Use REA (Reverse Engineering Anything) tools (github_read, inspect_archive, fetch_url, list_files, read_file) to inspect the target thoroughly. Break down its architecture, dependencies, manifest/config, and core logic, then provide clean implementation or fixes.",
        ),
        CustomCommand(
            id = "cmd_init",
            trigger = "/init",
            description = "Inspect the project workspace and generate a concise project summary",
            promptTemplate = "Inspect the project folder using list_files and read key configuration/source files. Summarize the architecture, tech stack, build setup, and key entry points.",
        ),
        CustomCommand(
            id = "cmd_fix",
            trigger = "/fix",
            description = "Scan files or GitHub Actions logs for bugs and apply targeted fixes",
            promptTemplate = "Analyze the project files (and check github_actions_logs if a GitHub repo is mentioned) for build errors, crashes, or logic bugs. Explain each issue briefly and apply clean fixes.",
        ),
        CustomCommand(
            id = "cmd_tests",
            trigger = "/tests",
            description = "Generate unit tests for core project modules",
            promptTemplate = "Review the main logic files in this project and write clean, well-structured unit tests covering happy paths and edge cases.",
        ),
    )

    fun defaultSkills(): List<Skill> = listOf(
        reaSkill(),
        Skill(
            id = "skill_clean_kotlin",
            name = "Clean Android & Kotlin",
            description = "Enforces idiomatic Kotlin, Compose Material 3, and null-safe patterns",
            instructions = "Write idiomatic, null-safe Kotlin. Prefer immutable data classes, StateFlow, Jetpack Compose Material 3, and concise, readable functions without placeholders.",
            enabled = true,
        ),
    )
}
