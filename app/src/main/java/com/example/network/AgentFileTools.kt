package com.example.network

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.data.PermissionAction
import com.example.data.PermissionRule
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

object AgentFileTools {

    const val TOOL_LIST_FILES = "list_files"
    const val TOOL_READ_FILE = "read_file"
    const val TOOL_WRITE_FILE = "write_file"
    const val TOOL_GITHUB_READ = "github_read"
    const val TOOL_GITHUB_ACTIONS_LOGS = "github_actions_logs"
    const val TOOL_FETCH_URL = "fetch_url"
    const val TOOL_INSPECT_ARCHIVE = "inspect_archive"
    const val TOOL_RUN_TERMUX = "run_termux"
    const val TOOL_PATCH_FILE = "patch_file"

    private const val MAX_LIST_ENTRIES = 250
    private const val MAX_READ_CHARS = 28_000
    private val IGNORED_DIRS = setOf(
        ".git",
        ".gradle",
        "build",
        "node_modules",
        ".idea",
        "__pycache__",
        ".cxx",
    )

    private val webClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun toolDefinitionsJson(): JsonArray {
        return JsonArray().apply {
            add(
                buildToolSchema(
                    name = TOOL_LIST_FILES,
                    description = "List files and directories inside the current project folder.",
                    properties = JsonObject().apply {
                        add(
                            "path",
                            JsonObject().apply {
                                addProperty("type", "string")
                                addProperty(
                                    "description",
                                    "Optional relative directory path inside the project root. Leave empty for root.",
                                )
                            },
                        )
                        add(
                            "max_depth",
                            JsonObject().apply {
                                addProperty("type", "integer")
                                addProperty("description", "Maximum folder depth to traverse (1 to 6). Default is 3.")
                            },
                        )
                    },
                    required = emptyList(),
                ),
            )
            add(
                buildToolSchema(
                    name = TOOL_READ_FILE,
                    description = "Read the UTF-8 contents of a file inside the current project folder with line numbers.",
                    properties = JsonObject().apply {
                        add(
                            "path",
                            JsonObject().apply {
                                addProperty("type", "string")
                                addProperty("description", "Relative file path inside the project folder.")
                            },
                        )
                        add(
                            "start_line",
                            JsonObject().apply {
                                addProperty("type", "integer")
                                addProperty("description", "Optional 1-indexed start line.")
                            },
                        )
                        add(
                            "end_line",
                            JsonObject().apply {
                                addProperty("type", "integer")
                                addProperty("description", "Optional 1-indexed end line (inclusive).")
                            },
                        )
                                            add(
                            "force_refresh",
                            JsonObject().apply {
                                addProperty("type", "boolean")
                                addProperty("description", "Optional: set true only if you strictly need to re-read an unchanged file.")
                            },
                        )
                    },
                    required = listOf("path"),
                ),
            )
            add(
                buildToolSchema(
                    name = TOOL_WRITE_FILE,
                    description = "Create or overwrite a file inside the current project folder with complete UTF-8 content.",
                    properties = JsonObject().apply {
                        add(
                            "path",
                            JsonObject().apply {
                                addProperty("type", "string")
                                addProperty("description", "Relative file path inside the project folder.")
                            },
                        )
                        add(
                            "content",
                            JsonObject().apply {
                                addProperty("type", "string")
                                addProperty("description", "Complete file contents to write.")
                            },
                        )
                    },
                    required = listOf("path", "content"),
                ),
            )
            add(
                buildToolSchema(
                    name = TOOL_GITHUB_READ,
                    description = "Browse directories or read source files from any public or private GitHub repository (REA browser tool).",
                    properties = JsonObject().apply {
                        add(
                            "repo",
                            JsonObject().apply {
                                addProperty("type", "string")
                                addProperty(
                                    "description",
                                    "Repository in 'owner/repo' format or full 'https://github.com/owner/repo' URL.",
                                )
                            },
                        )
                        add(
                            "path",
                            JsonObject().apply {
                                addProperty("type", "string")
                                addProperty("description", "Optional file or directory path inside the repository.")
                            },
                        )
                        add(
                            "branch",
                            JsonObject().apply {
                                addProperty("type", "string")
                                addProperty("description", "Optional branch or tag name (defaults to repo default branch).")
                            },
                        )
                    },
                    required = listOf("repo"),
                ),
            )
            add(
                buildToolSchema(
                    name = TOOL_GITHUB_ACTIONS_LOGS,
                    description = "Check GitHub Actions workflow runs and read build error logs from a GitHub repository.",
                    properties = JsonObject().apply {
                        add(
                            "repo",
                            JsonObject().apply {
                                addProperty("type", "string")
                                addProperty("description", "Repository in 'owner/repo' format or full GitHub URL.")
                            },
                        )
                        add(
                            "run_id",
                            JsonObject().apply {
                                addProperty("type", "integer")
                                addProperty("description", "Optional specific workflow run ID to inspect.")
                            },
                        )
                    },
                    required = listOf("repo"),
                ),
            )
            add(
                buildToolSchema(
                    name = TOOL_FETCH_URL,
                    description = "Fetch text, JSON, or HTML content from any HTTP/HTTPS URL like a browser.",
                    properties = JsonObject().apply {
                        add(
                            "url",
                            JsonObject().apply {
                                addProperty("type", "string")
                                addProperty("description", "Full https:// or http:// URL to fetch.")
                            },
                        )
                    },
                    required = listOf("url"),
                ),
            )
            add(
                buildToolSchema(
                    name = TOOL_INSPECT_ARCHIVE,
                    description = "Inspect an APK, ZIP, or JAR file: list entries, extract AndroidManifest metadata, scan classes.dex for app screens/classes/API endpoints, or read a specific internal file.",
                    properties = JsonObject().apply {
                        add(
                            "path",
                            JsonObject().apply {
                                addProperty("type", "string")
                                addProperty("description", "Relative path in workspace or full path to the .apk or .zip file.")
                            },
                        )
                        add(
                            "entry_path",
                            JsonObject().apply {
                                addProperty("type", "string")
                                addProperty("description", "Optional internal file path inside the archive (e.g. AndroidManifest.xml or assets/config.json).")
                            },
                        )
                    },
                    required = listOf("path"),
                ),
            )
            add(
                buildToolSchema(
                    name = TOOL_RUN_TERMUX,
                    description = "Execute a shell command or build script directly in Termux on this Android device (e.g., apktool, aapt2, zipalign, apksigner, git, python, bash) and return the exit code and stdout/stderr output.",
                    properties = JsonObject().apply {
                        add(
                            "command",
                            JsonObject().apply {
                                addProperty("type", "string")
                                addProperty("description", "Bash command or multi-line script to run inside Termux.")
                            },
                        )
                        add(
                            "workdir",
                            JsonObject().apply {
                                addProperty("type", "string")
                                addProperty("description", "Optional working directory path (defaults to the active project folder or Termux HOME).")
                            },
                        )
                        add(
                            "timeout_sec",
                            JsonObject().apply {
                                addProperty("type", "integer")
                                addProperty("description", "Optional timeout in seconds (default 180, max 600).")
                            },
                        )
                    },
                    required = listOf("command"),
                ),
            )
            add(
                buildToolSchema(
                    name = TOOL_PATCH_FILE,
                    description = "Edit an existing file in the active workspace by replacing an exact text snippet with new text. Faster and safer than rewriting the whole file with write_file.",
                    properties = JsonObject().apply {
                        add(
                            "path",
                            JsonObject().apply {
                                addProperty("type", "string")
                                addProperty("description", "Relative file path inside the active workspace.")
                            },
                        )
                        add(
                            "old_text",
                            JsonObject().apply {
                                addProperty("type", "string")
                                addProperty("description", "Exact existing text block to replace (copied from read_file).")
                            },
                        )
                        add(
                            "new_text",
                            JsonObject().apply {
                                addProperty("type", "string")
                                addProperty("description", "Replacement text block.")
                            },
                        )
                        add(
                            "replace_all",
                            JsonObject().apply {
                                addProperty("type", "boolean")
                                addProperty("description", "Optional: set true to replace all occurrences (default false).")
                            },
                        )
                    },
                    required = listOf("path", "old_text", "new_text"),
                ),
            )
        }
    }

    private fun buildToolSchema(
        name: String,
        description: String,
        properties: JsonObject,
        required: List<String>,
    ): JsonObject {
        val requiredArray = JsonArray().apply { required.forEach { add(it) } }
        val parameters = JsonObject().apply {
            addProperty("type", "object")
            add("properties", properties)
            add("required", requiredArray)
        }
        val functionObj = JsonObject().apply {
            addProperty("name", name)
            addProperty("description", description)
            add("parameters", parameters)
        }
        return JsonObject().apply {
            addProperty("type", "function")
            add("function", functionObj)
        }
    }

    fun parseToolCallPreview(name: String, argumentsJson: String): Pair<String, String> {
        val args = runCatching {
            JsonParser.parseString(argumentsJson).asJsonObject
        }.getOrElse { JsonObject() }

        val path = args.get("path")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
        val repo = args.get("repo")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
        val url = args.get("url")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
        val content = args.get("content")?.takeIf { !it.isJsonNull }?.asString.orEmpty()

        return when (name) {
            TOOL_LIST_FILES -> (path.ifBlank { "." }) to "List files in ${path.ifBlank { "project root" }}"
            TOOL_READ_FILE -> path to "Read file $path"
            TOOL_WRITE_FILE -> path to content
            TOOL_GITHUB_READ -> "$repo/$path" to "GitHub read: $repo ${if (path.isNotBlank()) "($path)" else ""}"
            TOOL_GITHUB_ACTIONS_LOGS -> repo to "Read GitHub Actions logs for $repo"
            TOOL_FETCH_URL -> url to "Fetch URL: $url"
            TOOL_INSPECT_ARCHIVE -> path to "Inspect archive: $path"
            TOOL_PATCH_FILE -> {
                val oldText = args.get("old_text")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                val newText = args.get("new_text")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                path to "Patch $path\n--- OLD ---\n${oldText.take(300)}\n+++ NEW +++\n${newText.take(300)}"
            }
            TOOL_RUN_TERMUX -> {
                val cmd = args.get("command")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
                val firstLine = cmd.lines().firstOrNull().orEmpty().take(65)
                val prefix = if (containsRiskyShellCommand(cmd)) "[DANGER] " else ""
                (prefix + firstLine) to "Termux:\n$cmd"
            }
            else -> path to argumentsJson
        }
    }

    fun evaluatePermission(
        toolName: String,
        targetPath: String,
        autoApproveAll: Boolean,
        rules: List<PermissionRule>,
    ): PermissionAction {
        val normalizedTool = toolName.trim().lowercase(Locale.US)
        if (normalizedTool == TOOL_RUN_TERMUX &&
            (targetPath.startsWith("[DANGER]") || containsRiskyShellCommand(targetPath))
        ) {
            return PermissionAction.ASK
        }
        if (autoApproveAll) return PermissionAction.ALLOW
        val normalizedPath = targetPath.trim().replace('\\', '/').trimStart('/')

        val matchingRules = rules
            .filter { it.enabled }
            .filter { rule ->
                val ruleTool = rule.toolName.trim().lowercase(Locale.US)
                (ruleTool == "*" || ruleTool == normalizedTool) &&
                    matchesGlob(normalizedPath.ifEmpty { "." }, rule.pathPattern.trim().ifEmpty { "*" })
            }

        if (matchingRules.isEmpty()) {
            return when (normalizedTool) {
                TOOL_LIST_FILES,
                TOOL_READ_FILE,
                TOOL_GITHUB_READ,
                TOOL_GITHUB_ACTIONS_LOGS,
                TOOL_FETCH_URL,
                TOOL_INSPECT_ARCHIVE -> PermissionAction.ALLOW
                TOOL_RUN_TERMUX -> PermissionAction.ASK
                else -> PermissionAction.ASK
            }
        }

        val sorted = matchingRules.sortedWith(
            compareByDescending<PermissionRule> { specificityScore(it) }
                .thenBy { actionSafetyPriority(it.action) },
        )
        return sorted.first().action
    }

    private fun specificityScore(rule: PermissionRule): Int {
        var score = 0
        if (rule.toolName.trim() != "*") score += 10
        val pattern = rule.pathPattern.trim()
        if (pattern != "*" && pattern != "**") score += 5 + pattern.count { it != '*' && it != '?' }
        return score
    }

    private fun actionSafetyPriority(action: PermissionAction): Int = when (action) {
        PermissionAction.DENY -> 0
        PermissionAction.ASK -> 1
        PermissionAction.ALLOW -> 2
    }

    private fun matchesGlob(path: String, glob: String): Boolean {
        if (glob == "*" || glob == "**") return true
        val regexBuilder = StringBuilder("^")
        var i = 0
        while (i < glob.length) {
            when (val ch = glob[i]) {
                '*' -> {
                    if (i + 1 < glob.length && glob[i + 1] == '*') {
                        regexBuilder.append(".*")
                        i++
                    } else {
                        regexBuilder.append("[^/]*")
                    }
                }
                '?' -> regexBuilder.append(".")
                '.', '(', ')', '+', '|', '^', '$', '@', '%', '[', ']', '{', '}', '\\' -> {
                    regexBuilder.append('\\').append(ch)
                }
                else -> regexBuilder.append(ch)
            }
            i++
        }
        regexBuilder.append("$")
        return runCatching {
            Regex(regexBuilder.toString(), RegexOption.IGNORE_CASE).matches(path)
        }.getOrDefault(false)
    }

    fun executeTool(
        projectRoot: String,
        toolName: String,
        argumentsJson: String,
        context: Context? = null,
        onProgress: ((String) -> Unit)? = null,
        sessionKey: String = "",
    ): Result<String> = runCatching {
        val args = runCatching {
            JsonParser.parseString(argumentsJson).asJsonObject
        }.getOrElse { JsonObject() }

        when (toolName) {
            TOOL_LIST_FILES -> {
                require(projectRoot.isNotBlank()) { "No local project folder is configured for this session." }
                val subPath = args.get("path")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                val maxDepth = args.get("max_depth")?.takeIf { !it.isJsonNull }?.asInt ?: 3
                listFiles(projectRoot, subPath, maxDepth.coerceIn(1, 6)).getOrThrow()
            }
            TOOL_READ_FILE -> {
                val path = args.get("path")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                val startLine = args.get("start_line")?.takeIf { !it.isJsonNull }?.asInt
                val endLine = args.get("end_line")?.takeIf { !it.isJsonNull }?.asInt
                val forceRefresh = args.get("force_refresh")?.takeIf { !it.isJsonNull }?.asBoolean ?: false
                readFile(projectRoot, path, startLine, endLine, forceRefresh, sessionKey).getOrThrow()
            }
            TOOL_WRITE_FILE -> {
                require(projectRoot.isNotBlank()) { "No local project folder is configured for this session." }
                val path = args.get("path")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                val content = args.get("content")?.takeIf { !it.isJsonNull }?.asString
                    ?: error("Missing required 'content' argument for write_file.")
                writeFile(projectRoot, path, content).getOrThrow()
            }
            TOOL_GITHUB_READ -> {
                val repo = args.get("repo")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                require(repo.isNotBlank()) { "Missing required 'repo' argument for github_read." }
                val path = args.get("path")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                val branch = args.get("branch")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                GitHubUploader.readGitHubRepo(repo, path, branch).getOrThrow()
            }
            TOOL_GITHUB_ACTIONS_LOGS -> {
                val repo = args.get("repo")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                require(repo.isNotBlank()) { "Missing required 'repo' argument for github_actions_logs." }
                val runId = args.get("run_id")?.takeIf { !it.isJsonNull }?.asLong
                GitHubUploader.readGitHubActionsLogs(repo, runId).getOrThrow()
            }
            TOOL_FETCH_URL -> {
                val url = args.get("url")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                fetchUrl(url).getOrThrow()
            }
            TOOL_INSPECT_ARCHIVE -> {
                val path = args.get("path")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                val entryPath = args.get("entry_path")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                inspectArchive(projectRoot, path, entryPath).getOrThrow()
            }
            TOOL_RUN_TERMUX -> {
                val command = args.get("command")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                require(command.isNotBlank()) { "Missing required 'command' argument for run_termux." }
                val workdir = args.get("workdir")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                val timeoutSec = args.get("timeout_sec")?.takeIf { !it.isJsonNull }?.asInt ?: 180
                runTermuxCommand(
                    context = context,
                    projectRoot = projectRoot,
                    command = command,
                    workdir = workdir,
                    timeoutSec = timeoutSec.coerceIn(10, 600),
                    onProgress = onProgress,
                ).getOrThrow()
            }
            else -> error("Unknown tool: $toolName")
        }
    }

    fun patchFile(
        projectRoot: String,
        relativePath: String,
        oldText: String,
        newText: String,
        replaceAll: Boolean = false,
    ): Result<String> = runCatching {
        require(projectRoot.isNotBlank()) { "No project workspace folder is set." }
        require(relativePath.isNotBlank()) { "Missing required 'path' for patch_file." }
        require(oldText.isNotEmpty()) { "Missing required 'old_text' for patch_file." }

        val rootDir = File(projectRoot).canonicalFile
        val cleanedRel = relativePath.trim().replace('\\', '/').trimStart('/')
        val target = File(rootDir, cleanedRel).canonicalFile
        require(target.path == rootDir.path || target.path.startsWith(rootDir.path + File.separator)) {
            "Security block: patch_file cannot modify files outside the active workspace."
        }
        require(target.exists() && target.isFile) { "File not found: $relativePath" }

        val content = target.readText(Charsets.UTF_8)
        var count = 0
        var searchFrom = 0
        while (true) {
            val foundAt = content.indexOf(oldText, searchFrom)
            if (foundAt < 0) break
            count++
            searchFrom = foundAt + oldText.length
        }
        require(count > 0) {
            "old_text was not found in $relativePath. Call read_file first to copy the exact existing lines."
        }
        require(replaceAll || count == 1) {
            "old_text matched $count times in $relativePath. Include more surrounding context lines or set replace_all=true."
        }

        val updated = if (replaceAll) {
            content.replace(oldText, newText)
        } else {
            content.replaceFirst(oldText, newText)
        }
        target.writeText(updated, Charsets.UTF_8)
        refreshSavedFileMemory(projectRoot, cleanedRel, target)
        "Patched $relativePath successfully ($count replacement(s), ${updated.length} chars)."
    }

    private fun containsRiskyShellCommand(command: String): Boolean {
        val riskyRegex = Regex(
            "(?i)(?:\\b(?:rm|rmdir|unlink|shred|mv|chmod|chown|truncate|dd|pm|am|adb|su|sudo|tsu|magisk|pkg|apt|apt-get|dpkg)\\b|-delete\\b|shutil\\.rmtree|os\\.remove|os\\.unlink|\\.unlink\\()",
        )
        return riskyRegex.containsMatchIn(command)
    }

    private fun validateTermuxCommandSafety(
        command: String,
        projectRoot: String,
        workdir: String,
    ): String {
        require(projectRoot.isNotBlank() && File(projectRoot).exists()) {
            "Security block: Open a project workspace folder before running Termux commands."
        }
        val rootCanonical = File(projectRoot).canonicalFile.path.trimEnd('/')
        val resolvedWorkdir = if (workdir.isBlank()) {
            rootCanonical
        } else {
            val candidate = if (workdir.trim().startsWith("/")) {
                File(workdir.trim())
            } else {
                File(rootCanonical, workdir.trim())
            }
            candidate.canonicalFile.path.trimEnd('/')
        }
        require(resolvedWorkdir == rootCanonical || resolvedWorkdir.startsWith("$rootCanonical/")) {
            "Security block: run_termux workdir ($resolvedWorkdir) is outside the active workspace ($rootCanonical)."
        }

        // 1. Always hard-block system/app/privilege/package-removal commands
        val forbiddenSystemPatterns = listOf(
            Regex("(?i)\\b(?:su|sudo|tsu|magisk|adb)\\b"),
            Regex("(?i)\\bpm\\s+(?:uninstall|clear|disable|disable-user|hide|revoke|grant|install)\\b"),
            Regex("(?i)\\bam\\s+(?:force-stop|kill|kill-all)\\b"),
            Regex("(?i)\\b(?:pkg|apt|apt-get)\\s+(?:uninstall|remove|purge|autoremove)\\b"),
            Regex("(?i)\\bdpkg\\s+(?:-r|--remove|-P|--purge)\\b"),
            Regex("(?i)\\b(?:mkfs|wipefs|shred|reboot|shutdown)\\b"),
            Regex("(?i)\\bdd\\s+.*\\bof=/dev/"),
            Regex(":\\(\\)\\s*\\{\\s*:\\|:\\s*&\\s*\\}\\s*;:"),
            Regex("(?i)(?:\\.termux/termux\\.properties|/system/|/vendor/|/product/|/data/app|/data/user)"),
        )
        if (forbiddenSystemPatterns.any { it.containsMatchIn(command) }) {
            error("Security block: System, app-management, privilege, or package-removal commands are strictly disabled in GG Code.")
        }

        // 1b. Strictly keep ALL /storage/emulated/0 and /sdcard references inside the active workspace
        val storagePathRegex = Regex("(?<![A-Za-z0-9_])(/(?:storage/emulated/0|sdcard)(?:/[^\\s\"'`|;&><()]*)?)")
        val storageMatches = storagePathRegex.findAll(command).map { it.groupValues[1] }.toList()
        for (rawPath in storageMatches) {
            val normPath = if (rawPath.startsWith("/sdcard")) {
                "/storage/emulated/0" + rawPath.removePrefix("/sdcard")
            } else {
                rawPath
            }.trimEnd('/')
            val resolvedTarget = runCatching { File(normPath).canonicalFile.path.trimEnd('/') }.getOrDefault(normPath)
            if (resolvedTarget != rootCanonical && !resolvedTarget.startsWith("$rootCanonical/")) {
                error("Security block: run_termux can only access files inside the active workspace ($rootCanonical). Outside storage path blocked: $resolvedTarget")
            }
        }

        // 2. Strict workspace boundary enforcement for delete / move / overwrite commands
        val mutatingRegex = Regex(
            "(?i)(?:\\b(?:rm|rmdir|unlink|mv|chmod|chown|truncate)\\b|-delete\\b|shutil\\.rmtree|os\\.remove|os\\.unlink|\\.unlink\\(|\\bsed\\s+-i\\b)",
        )
        if (mutatingRegex.containsMatchIn(command)) {
            // Block wildcard or root deletion inside/outside workspace
            val badTargets = listOf(
                Regex("(?i)\\brm\\s+[^\\n;|&]*\\s+(?:/|\\.|\\*|\\./\\*|~|\\\$HOME|\\\$\\{HOME\\})(?:\\s|$|[;|&])"),
                Regex("(?i)\\b(?:rm|rmdir|unlink|mv)\\s+[^\\n;|&]*(?:\\.\\./|/\\.\\.)"),
                Regex("(?i)\\b(?:rm|rmdir|unlink|mv)\\s+[^\\n;|&]*(?:~|\\\$HOME|\\\$\\{HOME\\})"),
            )
            if (badTargets.any { it.containsMatchIn(command) }) {
                error("Security block: Refused destructive command using parent traversal (..), home (~), root, or wildcard wipe.")
            }

            // Block touching protected personal folders unless that exact folder is the active workspace
            val protectedDirs = listOf(
                "/storage/emulated/0/DCIM",
                "/storage/emulated/0/Pictures",
                "/storage/emulated/0/Download",
                "/storage/emulated/0/Documents",
                "/storage/emulated/0/Movies",
                "/storage/emulated/0/Music",
                "/storage/emulated/0/WhatsApp",
                "/storage/emulated/0/Android",
                "/storage/emulated/0/Telegram",
                "/storage/emulated/0/Recordings",
            )
            val normalizedCmd = command.replace("/sdcard/", "/storage/emulated/0/")
            for (dir in protectedDirs) {
                if (normalizedCmd.contains(dir, ignoreCase = true) &&
                    !rootCanonical.startsWith(dir, ignoreCase = true)
                ) {
                    error("Security block: Refused modifying protected personal folder ($dir).")
                }
            }

            // Every absolute storage/home path referenced alongside a mutating command must stay strictly inside rootCanonical
            val absPathRegex = Regex("(?<![A-Za-z0-9_])(/(?:storage/emulated/0|sdcard|data/data/com\\.termux/files/home|data/data|etc)[^\\s\"'`|;&><()]*)")
            val matches = absPathRegex.findAll(command).map { it.groupValues[1] }.toList()
            for (rawPath in matches) {
                val normPath = if (rawPath.startsWith("/sdcard")) {
                    "/storage/emulated/0" + rawPath.removePrefix("/sdcard")
                } else {
                    rawPath
                }.trimEnd('/')
                if (normPath == rootCanonical) {
                    error("Security block: Cannot delete or move the active workspace root itself ($rootCanonical).")
                }
                if (!normPath.startsWith("$rootCanonical/")) {
                    error("Security block: Refused destructive command targeting path outside active workspace ($normPath).")
                }
            }
        }

        return resolvedWorkdir
    }

    fun runTermuxCommand(
        context: Context?,
        projectRoot: String,
        command: String,
        workdir: String = "",
        timeoutSec: Int = 180,
        onProgress: ((String) -> Unit)? = null,
    ): Result<String> = runCatching {
        val ctx = context ?: error("Android Context unavailable for run_termux.")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val perm = "com.termux.permission.RUN_COMMAND"
            if (ContextCompat.checkSelfPermission(ctx, perm) != PackageManager.PERMISSION_GRANTED) {
                error("Permission 'com.termux.permission.RUN_COMMAND' is not granted. Open Settings -> App Permissions to allow Termux Command Bridge.")
            }
        }

        val resolvedWorkdir = validateTermuxCommandSafety(command, projectRoot, workdir)

        val bridgeDir = File("/storage/emulated/0/.ggcode_termux").apply { mkdirs() }
        val nowMs = System.currentTimeMillis()
        bridgeDir.listFiles()?.forEach { f ->
            if (nowMs - f.lastModified() > 3_600_000L) {
                runCatching { f.delete() }
            }
        }

        val jobId = "${nowMs}_${(1000..9999).random()}"
        val scriptFile = File(bridgeDir, "cmd_$jobId.sh")
        val outFile = File(bridgeDir, "out_$jobId.log")
        val exitFile = File(bridgeDir, "exit_$jobId.txt")
        val pidFile = File(bridgeDir, "pid_$jobId.txt")

        val escapedWorkdir = resolvedWorkdir.replace("'", "'\\''")
        val wrapperScript = buildString {
            appendLine("#!/data/data/com.termux/files/usr/bin/bash")
            appendLine("export PREFIX=/data/data/com.termux/files/usr")
            appendLine("export HOME=/data/data/com.termux/files/home")
            appendLine("export TMPDIR=/data/data/com.termux/files/usr/tmp")
            appendLine("export PATH=\"/data/data/com.termux/files/usr/bin:/data/data/com.termux/files/usr/bin/applets:\$PATH\"")
            appendLine("echo \$\$ > '${pidFile.absolutePath}'")
            appendLine("cd '$escapedWorkdir' || exit 1")
            appendLine(": > '${outFile.absolutePath}'")
            appendLine("{")
            appendLine(command)
            appendLine("} > '${outFile.absolutePath}' 2>&1")
            appendLine("echo \$? > '${exitFile.absolutePath}'")
        }
        scriptFile.writeText(wrapperScript, Charsets.UTF_8)

        fun launchTermuxScript(path: String) {
            val intent = Intent("com.termux.RUN_COMMAND").apply {
                setClassName("com.termux", "com.termux.app.RunCommandService")
                putExtra("com.termux.RUN_COMMAND_PATH", "/data/data/com.termux/files/usr/bin/bash")
                putExtra("com.termux.RUN_COMMAND_ARGUMENTS", arrayOf(path))
                putExtra("com.termux.RUN_COMMAND_WORKDIR", "/data/data/com.termux/files/home")
                putExtra("com.termux.RUN_COMMAND_BACKGROUND", true)
                putExtra("com.termux.RUN_COMMAND_SESSION_ACTION", "0")
            }
            try {
                ctx.startService(intent)
            } catch (e: Exception) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    ctx.startForegroundService(intent)
                } else {
                    throw e
                }
            }
        }

        try {
            launchTermuxScript(scriptFile.absolutePath)
        } catch (e: Exception) {
            scriptFile.delete()
            error("Failed to start Termux RunCommandService: ${e.message}. Make sure Termux is installed and 'allow-external-apps = true' is set in ~/.termux/termux.properties.")
        }

        val startMs = System.currentTimeMillis()
        val deadlineMs = startMs + (timeoutSec * 1000L)
        var lastSnapshot = ""
        var wasCancelled = false

        try {
            while (System.currentTimeMillis() < deadlineMs) {
                if (outFile.exists()) {
                    val currentText = runCatching { outFile.readText(Charsets.UTF_8) }.getOrDefault("")
                    if (currentText != lastSnapshot && currentText.isNotBlank()) {
                        lastSnapshot = currentText
                        onProgress?.invoke(currentText.takeLast(2500))
                    }
                }
                if (exitFile.exists()) {
                    break
                }
                if (!outFile.exists() && !exitFile.exists() && System.currentTimeMillis() - startMs > 10_000L) {
                    error("Termux did not execute the command within 10s. Open Termux and run: mkdir -p ~/.termux && echo 'allow-external-apps = true' >> ~/.termux/termux.properties && termux-reload-settings")
                }
                try {
                    Thread.sleep(600L)
                } catch (_: InterruptedException) {
                    wasCancelled = true
                    Thread.currentThread().interrupt()
                    break
                }
            }

            val finishedCleanly = exitFile.exists()
            val finalOutput = if (outFile.exists()) {
                runCatching { outFile.readText(Charsets.UTF_8) }.getOrDefault("")
            } else {
                ""
            }
            val exitCode = if (finishedCleanly) {
                runCatching { exitFile.readText(Charsets.UTF_8).trim().toInt() }.getOrDefault(-1)
            } else {
                -1
            }

            val trimmedOutput = if (finalOutput.length > MAX_READ_CHARS) {
                "... (truncated earlier output)\n" + finalOutput.takeLast(MAX_READ_CHARS)
            } else {
                finalOutput
            }

            val newlyBuiltApk = if (finishedCleanly && exitCode == 0 && !wasCancelled) {
                File(resolvedWorkdir)
                    .walkTopDown()
                    .maxDepth(4)
                    .filter { f ->
                        f.isFile &&
                            f.extension.equals("apk", ignoreCase = true) &&
                            f.length() > 10_000L &&
                            f.lastModified() >= startMs - 2_000L &&
                            !f.path.contains("/build/apk/", ignoreCase = true) &&
                            !f.path.contains("/original/", ignoreCase = true)
                    }
                    .sortedWith(
                        compareByDescending<File> { !it.name.contains("unsigned", ignoreCase = true) }
                            .thenByDescending { it.lastModified() },
                    )
                    .firstOrNull()
            } else {
                null
            }
            val builtApkMarker = if (newlyBuiltApk != null) {
                "\n[BUILT_APK]: ${newlyBuiltApk.absolutePath}"
            } else {
                ""
            }

            when {
                wasCancelled -> "Cancelled by user.\n$trimmedOutput"
                !finishedCleanly && System.currentTimeMillis() >= deadlineMs -> "Timed out after ${timeoutSec}s.\n$trimmedOutput"
                else -> "Exit code: $exitCode\n${trimmedOutput.ifBlank { "(no output)" }}$builtApkMarker"
            }
        } finally {
            if (!exitFile.exists() && pidFile.exists()) {
                val pid = runCatching { pidFile.readText(Charsets.UTF_8).trim().toInt() }.getOrNull()
                if (pid != null && pid > 1) {
                    runCatching {
                        val killScript = File(bridgeDir, "kill_$jobId.sh")
                        killScript.writeText(
                            "#!/data/data/com.termux/files/usr/bin/bash\npkill -TERM -P $pid 2>/dev/null; kill -TERM $pid 2>/dev/null; sleep 1; pkill -9 -P $pid 2>/dev/null; kill -9 $pid 2>/dev/null; rm -f '${killScript.absolutePath}'\n",
                            Charsets.UTF_8,
                        )
                        launchTermuxScript(killScript.absolutePath)
                    }
                }
            }
            scriptFile.delete()
            outFile.delete()
            exitFile.delete()
            pidFile.delete()
        }
    }

    fun fetchUrl(rawUrl: String): Result<String> = runCatching {
        val cleanUrl = rawUrl.trim()
        require(cleanUrl.startsWith("http://") || cleanUrl.startsWith("https://")) {
            "URL must start with http:// or https://"
        }
        val req = Request.Builder()
            .url(cleanUrl)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) GGCode-REA/1.0")
            .get()
            .build()

        webClient.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                error("HTTP ${resp.code} fetching $cleanUrl: ${body.take(200)}")
            }
            val contentType = resp.header("Content-Type").orEmpty()
            val cleaned = if (contentType.contains("html", ignoreCase = true)) {
                body.replace(Regex("<script[\\s\\S]*?</script>", RegexOption.IGNORE_CASE), " ")
                    .replace(Regex("<style[\\s\\S]*?</style>", RegexOption.IGNORE_CASE), " ")
                    .replace(Regex("<[^>]+>"), " ")
                    .replace(Regex("\\s+"), " ")
                    .trim()
            } else {
                body
            }
            buildString {
                appendLine("Fetched URL: $cleanUrl (${resp.code}, $contentType)")
                append(cleaned.take(MAX_READ_CHARS))
                if (cleaned.length > MAX_READ_CHARS) {
                    append("\n... (truncated at $MAX_READ_CHARS chars)")
                }
            }
        }
    }

    fun inspectArchive(
        projectRoot: String,
        archivePath: String,
        entryPath: String = "",
    ): Result<String> = runCatching {
        require(archivePath.isNotBlank()) { "Missing required 'path' argument for inspect_archive." }
        val file = if (archivePath.startsWith("/")) {
            File(archivePath).canonicalFile
        } else {
            resolveSafeFile(projectRoot, archivePath).getOrThrow()
        }
        require(file.exists() && file.isFile) { "Archive file not found: $archivePath" }

        ZipFile(file).use { zip ->
            val entries = zip.entries().toList().sortedBy { it.name }
            if (entryPath.isNotBlank()) {
                val targetEntry = entries.firstOrNull { it.name == entryPath }
                    ?: entries.firstOrNull { it.name.equals(entryPath, ignoreCase = true) }
                    ?: error("Entry '$entryPath' not found inside ${file.name}")

                val bytes = zip.getInputStream(targetEntry).use { it.readBytes() }
                val isBinaryXml = bytes.size >= 4 &&
                    bytes[0] == 0x03.toByte() &&
                    bytes[1] == 0x00.toByte() &&
                    bytes[2] == 0x08.toByte() &&
                    bytes[3] == 0x00.toByte()

                return@use if (isBinaryXml) {
                    val strings = extractBinaryXmlStrings(bytes)
                    buildString {
                        appendLine("Decoded Binary XML Strings from ${targetEntry.name} (${strings.size} strings):")
                        strings.take(260).forEach { appendLine("- $it") }
                    }.trimEnd()
                } else {
                    val text = bytes.toString(Charsets.UTF_8)
                    buildString {
                        appendLine("Archive Entry: ${targetEntry.name} (${bytes.size} bytes)")
                        append(text.take(MAX_READ_CHARS))
                        if (text.length > MAX_READ_CHARS) {
                            append("\n... (truncated at $MAX_READ_CHARS chars)")
                        }
                    }.trimEnd()
                }
            }

            val prioritizedEntries = entries.sortedWith(
                compareBy<ZipEntry>(
                    {
                        when {
                            it.name == "AndroidManifest.xml" -> 0
                            it.name.startsWith("lib/") -> 1
                            it.name.startsWith("assets/") -> 2
                            it.name.endsWith(".dex") -> 3
                            it.name.startsWith("res/layout") || it.name.startsWith("res/values") -> 4
                            else -> 5
                        }
                    },
                    { it.name },
                ),
            )

            buildString {
                appendLine("Archive: ${file.name} (${entries.size} total entries)")
                prioritizedEntries.take(120).forEach { e ->
                    appendLine("- ${e.name} (${e.size} bytes)")
                }
                if (entries.size > 120) {
                    appendLine("... (${entries.size - 120} more entries; pass entry_path to inspect a specific file)")
                }

                val manifestEntry = entries.firstOrNull { it.name == "AndroidManifest.xml" }
                if (manifestEntry != null) {
                    val mBytes = zip.getInputStream(manifestEntry).use { it.readBytes() }
                    val strings = extractBinaryXmlStrings(mBytes)
                    val permissions = strings.filter { it.contains(".permission.") }.distinct()
                    val components = strings.filter { s ->
                        s.contains('.') &&
                            !s.startsWith("android.") &&
                            !s.startsWith("androidx.") &&
                            !s.startsWith("http") &&
                            s.length in 5..90
                    }.distinct().take(60)

                    if (permissions.isNotEmpty()) {
                        appendLine("\n--- AndroidManifest.xml Permissions ---")
                        permissions.take(35).forEach { appendLine("* $it") }
                    }
                    if (components.isNotEmpty()) {
                        appendLine("\n--- AndroidManifest.xml Package & Components ---")
                        components.forEach { appendLine("* $it") }
                    }
                }

                val dexSummary = extractDexInsights(zip, entries)
                if (dexSummary.isNotBlank()) {
                    appendLine("\n$dexSummary")
                }
            }.trimEnd()
        }
    }

    private fun extractDexInsights(zip: ZipFile, entries: List<ZipEntry>): String {
        val dexEntries = entries
            .filter { it.name.matches(Regex("classes\\d*\\.dex")) && it.size in 1L..(16L * 1024L * 1024L) }
            .sortedBy { it.name }
            .take(2)
        if (dexEntries.isEmpty()) return ""

        val appClasses = LinkedHashSet<String>()
        val endpoints = LinkedHashSet<String>()

        val ignoredPrefixes = listOf(
            "Ljava/", "Ljavax/", "Landroid/", "Landroidx/", "Lkotlin/", "Lkotlinx/",
            "Lcom/google/", "Lorg/jetbrains/", "Lorg/intellij/", "Ldalvik/", "Lsun/",
            "Lokhttp3/", "Lretrofit2/", "Lokio/", "Lorg/json/", "Lorg/xml/",
        )

        for (dexEntry in dexEntries) {
            runCatching {
                val bytes = zip.getInputStream(dexEntry).use { it.readBytes() }
                val buf = StringBuilder()
                for (b in bytes) {
                    val c = b.toInt() and 0xFF
                    if (c in 32..126) {
                        if (buf.length < 180) buf.append(c.toChar())
                    } else {
                        if (buf.length >= 6) {
                            val str = buf.toString()
                            if (str.startsWith("L") && str.endsWith(";") && str.contains('/')) {
                                if (ignoredPrefixes.none { str.startsWith(it) } && !str.contains('$')) {
                                    val cleanClass = str.removePrefix("L").removeSuffix(";").replace('/', '.')
                                    if (appClasses.size < 110) {
                                        appClasses.add(cleanClass)
                                    }
                                }
                            } else if ((str.startsWith("http://") || str.startsWith("https://")) &&
                                !str.contains("schemas.android.com") &&
                                !str.contains("www.w3.org") &&
                                !str.contains("ns.adobe.com")
                            ) {
                                if (endpoints.size < 40) {
                                    endpoints.add(str)
                                }
                            }
                        }
                        buf.clear()
                    }
                }
            }
        }

        if (appClasses.isEmpty() && endpoints.isEmpty()) return ""

        val sortedClasses = appClasses.sortedWith(
            compareBy<String>(
                {
                    !(it.endsWith("Activity") ||
                        it.endsWith("Fragment") ||
                        it.endsWith("Screen") ||
                        it.endsWith("ViewModel") ||
                        it.endsWith("Repository") ||
                        it.endsWith("Service"))
                },
                { it },
            ),
        )

        return buildString {
            if (sortedClasses.isNotEmpty()) {
                appendLine("--- classes.dex App Classes & Screens (${sortedClasses.size}) ---")
                sortedClasses.take(80).forEach { appendLine("* $it") }
            }
            if (endpoints.isNotEmpty()) {
                appendLine("\n--- classes.dex Hardcoded URLs / APIs (${endpoints.size}) ---")
                endpoints.forEach { appendLine("* $it") }
            }
        }.trimEnd()
    }

    private fun extractBinaryXmlStrings(bytes: ByteArray): List<String> {
        val found = LinkedHashSet<String>()
        val asciiBuf = StringBuilder()
        for (b in bytes) {
            val c = b.toInt() and 0xFF
            if (c in 32..126) {
                asciiBuf.append(c.toChar())
            } else {
                if (asciiBuf.length >= 4) {
                    found.add(asciiBuf.toString())
                }
                asciiBuf.clear()
            }
        }
        val utf16Buf = StringBuilder()
        var i = 0
        while (i + 1 < bytes.size) {
            val lo = bytes[i].toInt() and 0xFF
            val hi = bytes[i + 1].toInt() and 0xFF
            if (hi == 0 && lo in 32..126) {
                utf16Buf.append(lo.toChar())
            } else {
                if (utf16Buf.length >= 4) {
                    found.add(utf16Buf.toString())
                }
                utf16Buf.clear()
            }
            i += 2
        }
        return found.toList()
    }

    fun resolveSafeFile(projectRoot: String, relativePath: String): Result<File> = runCatching {
        val rootFile = File(projectRoot).canonicalFile
        require(rootFile.exists() && rootFile.isDirectory) {
            "Project folder does not exist or is inaccessible: $projectRoot"
        }

        val cleaned = relativePath.trim().replace('\\', '/')
        val candidate = if (cleaned.isEmpty() || cleaned == ".") {
            rootFile
        } else {
            val rawFile = File(cleaned)
            if (rawFile.isAbsolute) rawFile.canonicalFile else File(rootFile, cleaned).canonicalFile
        }

        val rootPath = rootFile.path
        val candidatePath = candidate.path
        val isInsideRoot = candidatePath == rootPath ||
            candidatePath.startsWith(rootPath + File.separator)

        require(isInsideRoot) {
            "Access blocked: path '$relativePath' escapes the selected project folder."
        }
        candidate
    }

    fun listFiles(
        projectRoot: String,
        subPath: String = "",
        maxDepth: Int = 3,
    ): Result<String> = runCatching {
        val rootDir = File(projectRoot).canonicalFile
        val startDir = resolveSafeFile(projectRoot, subPath).getOrThrow()
        require(startDir.exists() && startDir.isDirectory) {
            "Directory not found: ${subPath.ifBlank { "." }}"
        }

        val results = mutableListOf<String>()
        var truncated = false

        fun walk(dir: File, depth: Int) {
            if (depth > maxDepth || truncated) return
            val children = dir.listFiles()
                ?.sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase(Locale.US) })
                ?: return

            for (child in children) {
                if (results.size >= MAX_LIST_ENTRIES) {
                    truncated = true
                    return
                }
                if (child.isDirectory && child.name in IGNORED_DIRS) continue
                val rel = child.canonicalFile.relativeTo(rootDir).path.replace('\\', '/')
                if (child.isDirectory) {
                    results.add("$rel/")
                    walk(child, depth + 1)
                } else {
                    results.add(rel)
                }
            }
        }

        walk(startDir, 1)

        if (results.isEmpty()) {
            "Directory '${subPath.ifBlank { "." }}' is empty."
        } else {
            buildString {
                appendLine("Files in ${subPath.ifBlank { "." }} (${results.size} entries):")
                results.forEach { appendLine(it) }
                if (truncated) {
                    appendLine("... (truncated at $MAX_LIST_ENTRIES entries; pass a subfolder path to inspect further)")
                }
            }.trimEnd()
        }
    }

    private data class SessionReadRecord(
        val fingerprint: String,
        val fullFileRead: Boolean,
        val readRanges: MutableSet<String>,
        val digest: String,
        val totalLines: Int,
        val fileSize: Long,
    )

    private val sessionReadCache = java.util.concurrent.ConcurrentHashMap<String, SessionReadRecord>()

    private fun computeFileFingerprint(file: File): String {
        val size = file.length()
        val mtime = file.lastModified()
        if (size > 1_048_576L) return "${size}_${mtime}"
        val crc = java.util.zip.CRC32()
        runCatching {
            file.inputStream().use { input ->
                val buf = ByteArray(8192)
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    crc.update(buf, 0, read)
                }
            }
        }
        return "${size}_${crc.value}"
    }

    private fun workspaceMemoryFile(projectRoot: String): File {
        val canonical = runCatching { File(projectRoot).canonicalFile.path }.getOrDefault(projectRoot.trim())
        val md = java.security.MessageDigest.getInstance("SHA-256")
        val hash = md.digest(canonical.toByteArray(Charsets.UTF_8)).take(8).joinToString("") { "%02x".format(it) }
        val dir = File("/storage/emulated/0/.ggcode_memory").apply { mkdirs() }
        return File(dir, "mem_$hash.json")
    }

    private fun extractSmartFileDigest(relativePath: String, lines: List<String>): String {
        if (lines.isEmpty()) return "(empty file)"
        val lower = relativePath.lowercase(Locale.US)
        val notes = mutableListOf<String>()

        if (lower.endsWith("androidmanifest.xml")) {
            val joined = lines.joinToString("\n")
            Regex("""package="([^"]+)"""").find(joined)?.groupValues?.get(1)?.let { notes.add("package=$it") }
            val auths = Regex("""android:authorities="([^"]+)"""").findAll(joined).map { it.groupValues[1] }.distinct().take(6).toList()
            if (auths.isNotEmpty()) notes.add("authorities=${auths.joinToString(", ")}")
            val labels = Regex("""android:label="([^"]+)"""").findAll(joined).map { it.groupValues[1] }.distinct().take(3).toList()
            if (labels.isNotEmpty()) notes.add("labels=${labels.joinToString(", ")}")
            val permCount = Regex("""<uses-permission\b""").findAll(joined).count()
            notes.add("permissions=$permCount")
        } else if (lower.endsWith("apktool.yml")) {
            lines.filter {
                val t = it.trim()
                t.startsWith("versionCode") || t.startsWith("versionName") ||
                    t.startsWith("targetSdkVersion") || t.startsWith("minSdkVersion") ||
                    t.startsWith("renameManifestPackage") || t.startsWith("apkFileName")
            }.take(6).forEach { notes.add(it.trim()) }
        } else {
            val declRegex = Regex("""^\s*(package |class |data class |object |interface |fun |suspend fun |def |function |\.class |<title>|applicationId\s*=|namespace\s*=)""")
            lines.forEachIndexed { idx, line ->
                if (notes.size < 8 && declRegex.containsMatchIn(line)) {
                    notes.add("L${idx + 1}: ${line.trim().take(80)}")
                }
            }
        }

        if (notes.isEmpty()) {
            lines.filter { it.isNotBlank() }.take(4).forEach { notes.add(it.trim().take(75)) }
        }
        return notes.joinToString(" | ").take(360)
    }

    private fun savePersistentReadEntry(
        projectRoot: String,
        cleanRel: String,
        fingerprint: String,
        totalLines: Int,
        fileSize: Long,
        digest: String,
    ) {
        runCatching {
            val memFile = workspaceMemoryFile(projectRoot)
            val rootObj = if (memFile.exists()) {
                runCatching { JsonParser.parseString(memFile.readText(Charsets.UTF_8)).asJsonObject }
                    .getOrElse { JsonObject() }
            } else {
                JsonObject()
            }
            val filesObj = rootObj.getAsJsonObject("files") ?: JsonObject().also { rootObj.add("files", it) }

            val entry = JsonObject().apply {
                addProperty("fingerprint", fingerprint)
                addProperty("lines", totalLines)
                addProperty("size", fileSize)
                addProperty("digest", digest)
                addProperty("savedAt", System.currentTimeMillis())
            }
            filesObj.add(cleanRel, entry)

            // Keep latest 40 remembered files per workspace
            val allEntries = filesObj.entrySet().toList()
            if (allEntries.size > 40) {
                val sortedOldest = allEntries.sortedBy {
                    runCatching { it.value.asJsonObject.get("savedAt")?.asLong ?: 0L }.getOrDefault(0L)
                }
                sortedOldest.take(allEntries.size - 40).forEach { filesObj.remove(it.key) }
            }

            rootObj.addProperty("workspace", projectRoot)
            rootObj.addProperty("updatedAt", System.currentTimeMillis())
            memFile.writeText(rootObj.toString(), Charsets.UTF_8)
        }
    }

    fun refreshSavedFileMemory(projectRoot: String, cleanRel: String, file: File) {
        runCatching {
            if (!file.exists() || !file.isFile) return
            val lines = file.readLines(Charsets.UTF_8)
            val fp = computeFileFingerprint(file)
            val digest = extractSmartFileDigest(cleanRel, lines)
            savePersistentReadEntry(projectRoot, cleanRel, fp, lines.size, file.length(), digest)
        }
    }

    fun buildReadMemoryPromptSummary(projectRoot: String, maxEntries: Int = 15, maxChars: Int = 2400): String {
        if (projectRoot.isBlank()) return ""
        return runCatching {
            val memFile = workspaceMemoryFile(projectRoot)
            if (!memFile.exists()) return ""
            val rootObj = JsonParser.parseString(memFile.readText(Charsets.UTF_8)).asJsonObject
            val filesObj = rootObj.getAsJsonObject("files") ?: return ""
            val rootDir = File(projectRoot).canonicalFile

            val sorted = filesObj.entrySet()
                .sortedByDescending {
                    runCatching { it.value.asJsonObject.get("savedAt")?.asLong ?: 0L }.getOrDefault(0L)
                }
                .take(maxEntries)

            val sb = StringBuilder()
            var count = 0
            for ((relPath, elem) in sorted) {
                val obj = runCatching { elem.asJsonObject }.getOrNull() ?: continue
                val file = File(rootDir, relPath)
                if (!file.exists() || !file.isFile) continue

                val savedFp = obj.get("fingerprint")?.asString.orEmpty()
                val liveFp = computeFileFingerprint(file)
                val status = if (savedFp == liveFp) "UNCHANGED" else "MODIFIED"
                val lineCount = obj.get("lines")?.asInt ?: 0
                val digest = obj.get("digest")?.asString.orEmpty()

                val row = "- $relPath ($lineCount lines | $status): $digest\n"
                if (sb.length + row.length > maxChars) break
                sb.append(row)
                count++
            }
            if (count == 0) "" else {
                "[AUTO-SAVED WORKSPACE READ MEMORY]\n" +
                    "Files already read and remembered for this workspace (do NOT re-read UNCHANGED files unless you need exact lines for patch_file):\n" +
                    sb.toString().trimEnd()
            }
        }.getOrDefault("")
    }

    fun readFile(
        projectRoot: String,
        relativePath: String,
        startLine: Int? = null,
        endLine: Int? = null,
        forceRefresh: Boolean = false,
        sessionKey: String = "",
    ): Result<String> = runCatching {
        require(relativePath.isNotBlank()) { "Missing required 'path' argument for read_file." }
        val file = resolveSafeFile(projectRoot, relativePath).getOrThrow()
        require(file.exists() && file.isFile) { "File not found: $relativePath" }
        require(file.canRead()) { "File is not readable (check All Files Access permission): $relativePath" }

        val cleanRel = relativePath.trim().replace('\\', '/').trimStart('/')
        val canonicalRoot = File(projectRoot).canonicalFile.path
        val fingerprint = computeFileFingerprint(file)
        val rangeKey = "${startLine ?: 1}:${endLine ?: -1}"
        val cacheKey = "${sessionKey.ifBlank { "default" }}::$canonicalRoot::$cleanRel"

        val cached = sessionReadCache[cacheKey]
        if (!forceRefresh && cached != null && cached.fingerprint == fingerprint) {
            val alreadyCovered = (startLine == null && endLine == null && cached.fullFileRead) ||
                (rangeKey in cached.readRanges) ||
                cached.fullFileRead
            if (alreadyCovered) {
                return@runCatching buildString {
                    appendLine("[AUTO-MEMORY CACHE HIT: FILE UNCHANGED]")
                    appendLine("File: $cleanRel (${cached.totalLines} lines, ${cached.fileSize} bytes)")
                    appendLine("Status: Already read in this chat and NOT modified since last read.")
                    appendLine("Remembered Notes: ${cached.digest}")
                    appendLine("Action: Skip re-reading and proceed directly to patching/building. Pass force_refresh=true only if you strictly need raw lines again.")
                }.trimEnd()
            }
        }

        val lines = file.readLines(Charsets.UTF_8)
        if (lines.isEmpty()) {
            savePersistentReadEntry(projectRoot, cleanRel, fingerprint, 0, file.length(), "(empty file)")
            return@runCatching "(File '$relativePath' is empty)"
        }

        val from = (startLine ?: 1).coerceIn(1, lines.size)
        val to = (endLine ?: lines.size).coerceIn(from, lines.size)

        val builder = StringBuilder()
        builder.appendLine("File: $relativePath (lines $from-$to of ${lines.size})")
        var wasTruncated = false
        for (lineNum in from..to) {
            val lineText = "$lineNum | ${lines[lineNum - 1]}\n"
            if (builder.length + lineText.length > MAX_READ_CHARS) {
                builder.append("... (truncated at $MAX_READ_CHARS characters; specify start_line/end_line to read more)")
                wasTruncated = true
                break
            }
            builder.append(lineText)
        }

        val digest = extractSmartFileDigest(cleanRel, lines)
        val fullCovered = (from == 1 && to == lines.size && !wasTruncated)
        val existingRanges = if (cached != null && cached.fingerprint == fingerprint) {
            cached.readRanges
        } else {
            mutableSetOf()
        }
        existingRanges.add(rangeKey)

        sessionReadCache[cacheKey] = SessionReadRecord(
            fingerprint = fingerprint,
            fullFileRead = fullCovered || (cached != null && cached.fingerprint == fingerprint && cached.fullFileRead),
            readRanges = existingRanges,
            digest = digest,
            totalLines = lines.size,
            fileSize = file.length(),
        )
        savePersistentReadEntry(projectRoot, cleanRel, fingerprint, lines.size, file.length(), digest)

        builder.toString().trimEnd() + "\n[Auto-saved to read memory: unchanged re-reads will use cache]"
    }

    fun writeFile(
        projectRoot: String,
        relativePath: String,
        content: String,
    ): Result<String> = runCatching {
        require(relativePath.isNotBlank()) { "Missing required 'path' argument for write_file." }
        val file = resolveSafeFile(projectRoot, relativePath).getOrThrow()
        file.parentFile?.let { parent ->
            if (!parent.exists() && !parent.mkdirs()) {
                error("Failed to create parent directory: ${parent.path}")
            }
        }
        file.writeText(content, Charsets.UTF_8)
        val lineCount = if (content.isEmpty()) 0 else content.lines().size
        "Successfully wrote $relativePath ($lineCount lines, ${content.toByteArray(Charsets.UTF_8).size} bytes)."
    }
}
