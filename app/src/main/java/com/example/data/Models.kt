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
    val isAppIcon: Boolean = false,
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
    val githubFriendlyMode: Boolean = false,
    val totalInputTokens: Long = 0L,
    val totalOutputTokens: Long = 0L,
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
    val contextSize: Int = 8192,
    val threads: Int = 6,
    val useVulkanGpu: Boolean = false,
    val gpuLayers: Int = 0,
)

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val dynamicColor: Boolean = false,
    val autoApproveAllPermissions: Boolean = false,
    val autoFallbackEnabled: Boolean = true,
    val defaultReasoningEffort: ReasoningEffort = ReasoningEffort.AUTO,
    val localEngineConfig: LocalEngineConfig = LocalEngineConfig(),
    val lifetimeTokens: Long = 0L,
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
        enabled = false,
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
            id = "skill_termux_java_apk",
            name = "On-Device Android APK Builder (Termux Java)",
            description = "Step-by-step guide to build signed Android APKs on Termux using Java, aapt2, javac, d8, and apksigner",
            instructions = "Built-in APK Toolkit is at /storage/emulated/0/.ggcode_tools/ (apkbuild.sh, zipalign_py.py, sanitize_res.py, strip_split_attrs.py, check_apk.py). Termux has no native zipalign binary and requires --aapt /data/data/com.termux/files/usr/bin/aapt2.\n" +
                "1. ENV CHECK (1 call): Use `command -v` (NEVER `which`) to verify `aapt2 javac d8 apksigner python3` and locate `android.jar` in `/storage/emulated/0/.ggcode_tools/android.jar` (or `libs/android.jar`). NEVER write to `/tmp` (ALWAYS use `\$PREFIX/tmp`). NEVER `rm -rf` the workspace root.\n" +
                "2. MODULAR PURE JAVA: ALWAYS use Pure Java + framework widgets (`android.app.Activity`, `@android:style/Theme.Material.NoActionBar`) — NEVER Kotlin, Gradle, AndroidX, Compose, or `apktool` for new apps. Split pure logic into `<Name>Engine.java` (zero `android.*` imports, <300 lines) and UI into `MainActivity.java` (<300 lines). Use `mipmap-anydpi-v26` adaptive vector icon (no multi-DPI PNGs). For decompiled apktool trees, run `bash /storage/emulated/0/.ggcode_tools/apkbuild.sh <dir> <out.apk> <pkg>`.\n" +
                "3. TEST BEFORE APK BUILD: Compile and run pure-Java unit tests for `<Name>Engine.java` in the same package using plain `javac && java` in `\$PREFIX/tmp` BEFORE building the APK (NEVER use `jshell` or reflection). Fix all logic bugs first so APK builds only ONCE.\n" +
                "4. DETERMINISTIC 1-SHOT BUILD (`build.sh`): `aapt2 compile` -> `aapt2 link` -> `javac -source 8 -target 8 -classpath \$ANDROID_JAR` (NEVER `-bootclasspath`) -> `d8 --min-api 21 --lib \$ANDROID_JAR --output build/dex` -> pack `classes.dex` at APK ROOT with Python `zipfile` (`zout.write('build/dex/classes.dex', 'classes.dex')`; NEVER `zip -X` with a path) -> verify `'classes.dex'` is at root BEFORE signing -> `zipalign_py.py` -> `apksigner sign --v1-signing-enabled true --v2-signing-enabled true`.\n" +
                "5. QUIET VERIFY & STOP: Run `apksigner verify` (NEVER `--verbose --print-certs`) and `python3 /storage/emulated/0/.ggcode_tools/check_apk.py <apk> <pkg>`. Once PASS, STOP immediately and report the final APK path — do NOT do unrequested polish or extra rebuilds.",
            enabled = false,
        ),
        Skill(
            id = "skill_clean_kotlin",
            name = "Clean Android & Kotlin",
            description = "Enforces idiomatic Kotlin, Compose Material 3, and null-safe patterns",
            instructions = "Write idiomatic, null-safe Kotlin. Prefer immutable data classes, StateFlow, Jetpack Compose Material 3, and concise, readable functions without placeholders.",
            enabled = false,
        ),
        Skill(
            id = "skill_app_builder_signer",
            name = "App Builder & APK Signer",
            description = "Code an app, compile it, sign the APK, and deliver an install-ready build",
            instructions = """
STRICT WORKFLOW — App Builder & APK Signer:
- Your ONLY job when this skill is enabled is to write complete, clean app code, compile it, sign the APK, and verify it inside the active workspace.
- Do NOT drift into unrelated reverse-engineering or long read-only scanning loops.
- Step 1: Quickly check existing workspace structure with `list_files` (max 1–2 inspection calls).
- Step 2: Create or update complete source files with `write_file` / `patch_file` without placeholders or TODOs.
- Step 3: Build/compile using `run_termux`, create a workspace debug keystore with `keytool` if missing, sign with `apksigner sign`, and verify with `apksigner verify`.
- Step 4: If compilation fails, fix the exact compiler error (max 2 retries) and deliver the final signed APK path for Install & Test.
            """.trimIndent(),
            enabled = false,
        ),
        Skill(
            id = "skill_rea_deep_report",
            name = "REA Deep Report (.txt)",
            description = "Reverse-engineer an APK and save all extracted details into a clean .txt file",
            instructions = """
STRICT WORKFLOW — REA Deep Report (.txt):
- Work strictly inside the active workspace. Do NOT modify, patch, or recompile the APK.
- Step 1: Locate the `.apk` file with `list_files` and inspect it with `inspect_archive` (and `apktool d <apk> -o rea_inspected -f` via `run_termux` if deep manifest/smali detail is needed).
- Step 2: Extract complete technical details: package name, versionName/versionCode, minSdk/targetSdk, launcher activity, permissions, activities/services/receivers/providers, Ad SDKs/trackers, native `.so` libraries, assets, and key entry points.
- Step 3: Save the full, clearly structured report into `rea_report.txt` inside the workspace using `write_file`.
- Step 4: Stop immediately after saving `rea_report.txt` and give the user a short summary with the saved file path.
            """.trimIndent(),
            enabled = false,
        ),
        Skill(
            id = "skill_ad_remover_clone",
            name = "Ad Remover Clone",
            description = "Reverse-engineer APK, extract details, build a side-by-side clone, and safely remove ads",
            instructions = """
STRICT ANTI-LOOP WORKFLOW — Ad Remover Clone:
- Work strictly inside the active workspace. Do NOT re-read unchanged files.
- Step 1: Find the `.apk` with `list_files`, inspect its package/launcher/ad-SDKs (save concise notes to `ad_clone_report.txt`), and decompile with `apktool d <apk> -o decompiled_clone -f`.
- Step 2 (Safe Clone Patch in `decompiled_clone/AndroidManifest.xml`):
  1) Expand any relative `android:name=".Something"` to its full original package class name first (prevents `ClassNotFoundException`).
  2) Append `.clone` to `package="..."` and to ALL `android:authorities="..."` (prevents `INSTALL_FAILED_CONFLICTING_PROVIDER`).
  3) Append ` Clone` to the visible app label.
- Step 3 (Clean Ad Removal — NEVER delete entire `smali/` or `res/` folders):
  1) Remove Ad SDK `<activity>`, `<service>`, `<receiver>`, `<provider>`, and ad `<meta-data>` entries (AppLovin, AdMob/GMS Ads, Meta Audience Network, Yandex, AppMetrica, Vungle) from `AndroidManifest.xml`, EXCEPT keep `com.google.android.gms.ads.APPLICATION_ID` meta-data if GMS ads classes exist (prevents splash crash) and keep core launcher + FileProvider intact.
  2) Search smali for central entitlement methods (`isPremium`, `isAdFree`, `isPro`, `hasPurchased`, or `premiumhelper` boolean getters) and patch them to return `true` (`const/4 v0, 0x1` / `return v0`) so the app disables all ads cleanly without crashing.
- Step 4 (One-Shot Build, Align, Sign & Verify):
  Run `bash /storage/emulated/0/.ggcode_tools/apkbuild.sh decompiled_clone final_adfree_clone_signed.apk <new_clone_package>` via `run_termux`.
  This pre-built script automatically fixes dollar-prefixed resource names, strips App-Bundle `requiredSplitTypes`/`splitTypes`, compiles with `--aapt /data/data/com.termux/files/usr/bin/aapt2`, runs 4-byte `zipalign_py.py`, signs with `apksigner`, and runs `check_apk.py` verification.
            """.trimIndent(),
            enabled = false,
        ),
        Skill(
            id = "skill_safe_clone_only",
            name = "Safe Clone Only",
            description = "Create a clean, crash-free side-by-side clone APK without modifying ads or extra code",
            instructions = """
STRICT ANTI-LOOP WORKFLOW — Safe Clone Only:
- Work strictly inside the active workspace. Do NOT scan unrelated smali files.
- Step 1: Find the `.apk` with `list_files` and decompile with `apktool d <apk> -o decompiled_clone -f`.
- Step 2: Patch `decompiled_clone/AndroidManifest.xml`: expand relative `android:name=".X"` to full original class names, append `.clone` to `package` and every `android:authorities`, and append ` Clone` to the app label.
- Step 3: Run `bash /storage/emulated/0/.ggcode_tools/apkbuild.sh decompiled_clone final_clone_signed.apk <new_clone_package>` via `run_termux` to sanitize, strip splits, compile, 4-byte align, sign, and verify in one shot.
            """.trimIndent(),
            enabled = false,
        ),
        Skill(
            id = "skill_apk_fix_recompile",
            name = "APK Fix & Recompile",
            description = "Fix build or crash errors in an existing decompiled APK folder, then compile and sign directly",
            instructions = """
STRICT WORKFLOW — APK Fix & Recompile:
- If a decompiled apktool folder (`apktool.yml` + `AndroidManifest.xml`) already exists in the workspace, do NOT decompile again.
- Inspect only the exact error message or target file causing the build/runtime failure, apply a minimal targeted fix with `patch_file`, then immediately run `apktool b` (never pass `--use-aapt2` on apktool 3.x), sign with `apksigner`, verify, and deliver the signed APK.
            """.trimIndent(),
            enabled = false,
        ),
        Skill(
            id = "skill_offline_privacy_mod",
            name = "Offline & Privacy Mod",
            description = "Build a side-by-side clone with internet and background tracking permissions safely disabled",
            instructions = """
STRICT ANTI-LOOP WORKFLOW — Offline & Privacy Mod:
- Work strictly inside the active workspace. Max 2–3 inspection calls before patching.
- Step 1: Decompile the workspace `.apk` with `apktool d <apk> -o decompiled_offline -f`.
- Step 2: In `AndroidManifest.xml`, expand relative `android:name=".X"` names, append `.offline` to `package` and all `android:authorities`, and append ` Offline` to app label.
- Step 3: Remove `android.permission.INTERNET`, `ACCESS_NETWORK_STATE`, `AD_ID`, and analytics/tracker receivers or services from `AndroidManifest.xml`. Never delete entire `res/` or `smali/` folders. Patch only 1–2 startup network-gate methods if they block offline launch.
- Step 4: Compile with `apktool b`, sign with `keytool` + `apksigner` into `final_offline_clone_signed.apk`, verify with `apksigner verify`, and finish.
            """.trimIndent(),
            enabled = false,
        ),
    )
}

fun List<Skill>.hasApkOrReaSkillEnabled(): Boolean = any { skill ->
    if (!skill.enabled) return@any false
    if (
        skill.id == DefaultData.REA_SKILL_ID ||
        skill.id == "skill_termux_java_apk" ||
        skill.id == "skill_app_builder_signer" ||
        skill.id == "skill_rea_deep_report"
    ) {
        return@any true
    }
    val haystack = "${skill.id} ${skill.name} ${skill.description} ${skill.instructions}".lowercase()
    listOf("apk", "apktool", "apksigner", "aapt2", "reverse engineering", "rea ").any { haystack.contains(it) }
}
