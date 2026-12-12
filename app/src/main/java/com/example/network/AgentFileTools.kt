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
    const val TOOL_SEARCH_IN_FILES = "search_in_files"
    const val TOOL_FILE_OUTLINE = "file_outline"

    private const val MAX_LIST_ENTRIES = 250
    private const val MAX_READ_CHARS = 26_000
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

    fun toolDefinitionsJson(offlineCompact: Boolean, apkSkillEnabled: Boolean = false): JsonArray {
        val allTools = toolDefinitionsJson(apkSkillEnabled)
        if (!offlineCompact) return allTools
        val offlineAllowed = buildSet {
            add(TOOL_LIST_FILES)
            add(TOOL_SEARCH_IN_FILES)
            add(TOOL_FILE_OUTLINE)
            add(TOOL_READ_FILE)
            add(TOOL_WRITE_FILE)
            add(TOOL_PATCH_FILE)
            add("run_termux")
            add("run_shell")
            add("execute_command")
            if (apkSkillEnabled) {
                add(TOOL_INSPECT_ARCHIVE)
            }
        }
        return JsonArray().apply {
            for (elem in allTools) {
                val fnName = elem.asJsonObject
                    .getAsJsonObject("function")
                    ?.get("name")
                    ?.asString
                if (fnName in offlineAllowed) {
                    add(elem)
                }
            }
        }
    }

    fun toolDefinitionsJson(apkSkillEnabled: Boolean = false): JsonArray {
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
            if (apkSkillEnabled) {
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
            }
            add(
                buildToolSchema(
                    name = TOOL_RUN_TERMUX,
                    description = if (apkSkillEnabled) {
                        "Execute a shell command or build script directly in Termux on this Android device (e.g., apktool, aapt2, zipalign_py.py, apksigner, d8, javac, git, python, bash) and return the exit code and stdout/stderr output."
                    } else {
                        "Execute a shell command or script directly in Termux on this Android device (e.g., python, node, git, bash) and return the exit code and stdout/stderr output."
                    },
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
            add(
                buildToolSchema(
                    name = TOOL_SEARCH_IN_FILES,
                    description = "Fast workspace text/code search. Returns matching file paths and exact line numbers (up to 40 matches). Use this BEFORE read_file to locate functions, symbols, or errors.",
                    properties = JsonObject().apply {
                        add(
                            "query",
                            JsonObject().apply {
                                addProperty("type", "string")
                                addProperty("description", "Text to search for (prefix with 'regex:' for regex search).")
                            },
                        )
                        add(
                            "path",
                            JsonObject().apply {
                                addProperty("type", "string")
                                addProperty("description", "Optional relative subdirectory or file path to restrict the search.")
                            },
                        )
                        add(
                            "case_sensitive",
                            JsonObject().apply {
                                addProperty("type", "boolean")
                                addProperty("description", "Optional: true for case-sensitive search (default false).")
                            },
                        )
                    },
                    required = listOf("query"),
                ),
            )
            add(
                buildToolSchema(
                    name = TOOL_FILE_OUTLINE,
                    description = "Return a compact structural map (classes, methods, functions, XML components with exact line numbers) of a file. Use this BEFORE read_file on large files so you only read the exact lines needed.",
                    properties = JsonObject().apply {
                        add(
                            "path",
                            JsonObject().apply {
                                addProperty("type", "string")
                                addProperty("description", "Relative file path inside the active workspace.")
                            },
                        )
                    },
                    required = listOf("path"),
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
        val parsedArgsResult = runCatching {
            JsonParser.parseString(argumentsJson).asJsonObject
        }.recoverCatching {
            val reader = com.google.gson.stream.JsonReader(java.io.StringReader(argumentsJson)).apply {
                isLenient = true
            }
            JsonParser.parseReader(reader).asJsonObject
        }
        if (parsedArgsResult.isFailure && argumentsJson.trim().isNotEmpty() && argumentsJson.trim() != "{}") {
            val trimmed = argumentsJson.trim()
            val hint = if (!trimmed.endsWith("}")) {
                "JSON was truncated at ${trimmed.length} chars (likely hit context/output limit). Write shorter concise code or split edits using patch_file."
            } else {
                "Ensure valid JSON string escaping for quotes and newlines."
            }
            error("Malformed JSON arguments for '$name'. $hint")
        }
        val args = parsedArgsResult.getOrElse { JsonObject() }

        val path = args.get("path")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
        val repo = args.get("repo")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
        val url = args.get("url")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
        val content = args.get("content")?.takeIf { !it.isJsonNull }?.asString.orEmpty()

        return when (name) {
            TOOL_LIST_FILES -> (path.ifBlank { "." }) to "List files in ${path.ifBlank { "project root" }}"
            TOOL_READ_FILE -> path to "Read file $path"
            TOOL_FILE_OUTLINE -> path to "Outline file $path"
            TOOL_SEARCH_IN_FILES -> {
                val q = runCatching { JsonParser.parseString(argumentsJson).asJsonObject.get("query")?.asString }.getOrNull().orEmpty()
                (path.ifBlank { "." }) to "Search '$q' in ${path.ifBlank { "workspace" }}"
            }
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
                TOOL_SEARCH_IN_FILES,
                TOOL_FILE_OUTLINE,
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
        apkSkillEnabled: Boolean = false,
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
                val path = (args.get("path") ?: args.get("file_path") ?: args.get("filename"))
                    ?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                val content = (args.get("content") ?: args.get("file_content") ?: args.get("code") ?: args.get("text"))
                    ?.takeIf { !it.isJsonNull }?.asString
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
                require(apkSkillEnabled) { "inspect_archive is disabled because no APK/REA skill is enabled. Enable an APK or REA skill first." }
                val path = args.get("path")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                val entryPath = args.get("entry_path")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                inspectArchive(projectRoot, path, entryPath).getOrThrow()
            }
            TOOL_RUN_TERMUX -> {
                val command = args.get("command")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                require(command.isNotBlank()) { "Missing required 'command' argument for run_termux." }
                val workdir = args.get("workdir")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                val timeoutSec = args.get("timeout_sec")?.takeIf { !it.isJsonNull }?.asInt ?: 180
                val termuxOut = runTermuxCommand(
                    context = context,
                    projectRoot = projectRoot,
                    command = command,
                    workdir = workdir,
                    timeoutSec = timeoutSec.coerceIn(10, 600),
                    onProgress = onProgress,
                    apkSkillEnabled = apkSkillEnabled,
                ).getOrThrow()
                if (command.length > 1400 && command.contains("<<") &&
                    termuxOut.startsWith("Exit code:") && !termuxOut.startsWith("Exit code: 0")
                ) {
                    termuxOut + "\n[GG CODE TIP]: Long inline heredoc commands can truncate or break quoting. Write the script with write_file (e.g. helper.py or build.sh) and run it via 'python3 helper.py' or 'bash build.sh'."
                } else {
                    termuxOut
                }
            }
            TOOL_PATCH_FILE -> {
                val path = args.get("path")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                val oldText = args.get("old_text")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                val newText = args.get("new_text")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                val replaceAll = args.get("replace_all")?.takeIf { !it.isJsonNull }?.asBoolean ?: false
                patchFile(projectRoot, path, oldText, newText, replaceAll).getOrThrow()
            }
            TOOL_SEARCH_IN_FILES -> {
                require(projectRoot.isNotBlank()) { "No local project folder is configured for this session." }
                val query = args.get("query")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                val subPath = args.get("path")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                val caseSensitive = args.get("case_sensitive")?.takeIf { !it.isJsonNull }?.asBoolean ?: false
                searchInFiles(projectRoot, query, subPath, caseSensitive).getOrThrow()
            }
            TOOL_FILE_OUTLINE -> {
                require(projectRoot.isNotBlank()) { "No local project folder is configured for this session." }
                val path = args.get("path")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                fileOutline(projectRoot, path).getOrThrow()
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
        val target = resolveSafeFile(projectRoot, relativePath).getOrThrow()
        val cleanedRel = runCatching { target.relativeTo(rootDir).path.replace('\\', '/') }
            .getOrDefault(relativePath.trim().replace('\\', '/').trimStart('/'))
        require(target.exists() && target.isFile) { "File not found: $relativePath" }

        val rawContent = target.readText(Charsets.UTF_8)
        val usesCrlf = rawContent.contains("\r\n")
        val content = if (usesCrlf) rawContent.replace("\r\n", "\n") else rawContent
        val normOld = oldText.replace("\r\n", "\n")
        val normNew = newText.replace("\r\n", "\n")

        var count = 0
        var searchFrom = 0
        while (true) {
            val foundAt = content.indexOf(normOld, searchFrom)
            if (foundAt < 0) break
            count++
            searchFrom = foundAt + normOld.length
        }

        if (count > 0) {
            require(replaceAll || count == 1) {
                "old_text matched $count times in $relativePath. Include more surrounding context lines or set replace_all=true."
            }
            val updatedNorm = if (replaceAll) {
                content.replace(normOld, normNew)
            } else {
                content.replaceFirst(normOld, normNew)
            }
            val finalContent = if (usesCrlf) updatedNorm.replace("\n", "\r\n") else updatedNorm
            target.writeText(finalContent, Charsets.UTF_8)
            refreshSavedFileMemory(projectRoot, cleanedRel, target)
            return@runCatching "Patched $relativePath successfully ($count replacement(s), ${finalContent.length} chars)."
        }

        // Fallback 1: whitespace-tolerant line-block matching
        val fileLines = content.split("\n")
        val oldLines = normOld.split("\n")
        val trimmedOld = oldLines.map { it.trim() }
        val fuzzyStarts = mutableListOf<Int>()
        if (oldLines.isNotEmpty() && fileLines.size >= oldLines.size) {
            for (i in 0..(fileLines.size - oldLines.size)) {
                var allMatch = true
                for (k in oldLines.indices) {
                    if (fileLines[i + k].trim() != trimmedOld[k]) {
                        allMatch = false
                        break
                    }
                }
                if (allMatch) fuzzyStarts.add(i)
            }
        }

        if (fuzzyStarts.size == 1 || (replaceAll && fuzzyStarts.isNotEmpty())) {
            val newLines = normNew.split("\n")
            val resultLines = mutableListOf<String>()
            var idx = 0
            val matchSet = fuzzyStarts.toSet()
            while (idx < fileLines.size) {
                if (idx in matchSet) {
                    resultLines.addAll(newLines)
                    idx += oldLines.size
                } else {
                    resultLines.add(fileLines[idx])
                    idx++
                }
            }
            val updatedNorm = resultLines.joinToString("\n")
            val finalContent = if (usesCrlf) updatedNorm.replace("\n", "\r\n") else updatedNorm
            target.writeText(finalContent, Charsets.UTF_8)
            refreshSavedFileMemory(projectRoot, cleanedRel, target)
            return@runCatching "Patched $relativePath successfully via whitespace-tolerant match (${fuzzyStarts.size} replacement(s), ${finalContent.length} chars)."
        }

        if (fuzzyStarts.size > 1) {
            error("old_text fuzzy-matched ${fuzzyStarts.size} places in $relativePath (lines ${fuzzyStarts.map { it + 1 }.take(6)}). Include 2-3 more surrounding lines or set replace_all=true.")
        }

        // Failure: return closest-matching 24-line snippet so agent does NOT need to re-read whole file
        val snippet = buildClosestPatchSnippet(fileLines, trimmedOld)
        error(
            buildString {
                appendLine("old_text was not found in $relativePath.")
                if (snippet.isNotBlank()) {
                    appendLine("Closest matching lines in $relativePath (copy exact text below and retry patch_file directly — do NOT re-read the whole file):")
                    append(snippet)
                } else {
                    append("Use file_outline or search_in_files to locate the exact lines, then retry patch_file.")
                }
            }.trimEnd(),
        )
    }

    private fun buildClosestPatchSnippet(fileLines: List<String>, trimmedOld: List<String>): String {
        if (fileLines.isEmpty()) return ""
        val anchors = trimmedOld.filter { it.length >= 4 }.take(8)
        if (anchors.isEmpty()) return ""
        val anchorTokens = anchors
            .flatMap { Regex("[A-Za-z_][A-Za-z0-9_]{2,}").findAll(it).map { m -> m.value }.toList() }
            .distinct()
            .take(14)

        var bestLine = -1
        var bestScore = 0
        for (i in fileLines.indices) {
            val lineTrim = fileLines[i].trim()
            if (lineTrim.isEmpty()) continue
            var score = 0
            for (a in anchors) {
                if (lineTrim == a) score += 20
                else if (lineTrim.contains(a) || a.contains(lineTrim)) score += 8
            }
            for (tok in anchorTokens) {
                if (lineTrim.contains(tok)) score += 3
            }
            if (score > bestScore) {
                bestScore = score
                bestLine = i
            }
        }
        if (bestLine < 0 || bestScore < 6) return ""
        val from = (bestLine - 6).coerceAtLeast(0)
        val to = (bestLine + 17).coerceAtMost(fileLines.lastIndex)
        return buildString {
            for (i in from..to) {
                appendLine("${i + 1} | ${fileLines[i]}")
            }
        }.trimEnd()
    }

    fun markFileEvictedFromContext(relativePath: String) {
        val cleanRel = relativePath.trim().replace('\\', '/').trimStart('/')
        if (cleanRel.isBlank()) return
        val suffix = "::$cleanRel"
        val toRemove = sessionReadCache.keys.filter { it.endsWith(suffix) }
        toRemove.forEach { sessionReadCache.remove(it) }
    }

    fun searchInFiles(
        projectRoot: String,
        query: String,
        subPath: String = "",
        caseSensitive: Boolean = false,
    ): Result<String> = runCatching {
        require(query.isNotBlank()) { "Missing required 'query' argument for search_in_files." }
        val rootDir = File(projectRoot).canonicalFile
        val startTarget = if (subPath.isBlank()) rootDir else resolveSafeFile(projectRoot, subPath).getOrThrow()
        require(startTarget.exists()) { "Search path not found: $subPath" }

        val isRegex = query.startsWith("regex:")
        val pattern = if (isRegex) {
            val rawPat = query.removePrefix("regex:")
            if (caseSensitive) Regex(rawPat) else Regex(rawPat, RegexOption.IGNORE_CASE)
        } else null
        val needle = if (caseSensitive) query else query.lowercase(Locale.US)

        val binaryExts = setOf("png", "jpg", "jpeg", "webp", "gif", "ico", "apk", "aab", "jar", "zip", "dex", "so", "class", "o", "ttf", "otf", "mp3", "wav", "ogg", "mp4", "onnx", "gguf", "bin", "jks", "keystore")
        val matches = mutableListOf<String>()
        var filesScanned = 0
        var totalChars = 0
        val maxMatches = 40
        val maxOutChars = 4_200

        fun scanFile(file: File) {
            if (matches.size >= maxMatches || totalChars >= maxOutChars) return
            if (!file.isFile || !file.canRead() || file.length() > 512_000L) return
            val ext = file.extension.lowercase(Locale.US)
            if (ext in binaryExts) return
            filesScanned++
            val rel = file.canonicalFile.relativeTo(rootDir).path.replace('\\', '/')
            runCatching {
                file.useLines(Charsets.UTF_8) { seq ->
                    var lineNo = 0
                    for (line in seq) {
                        lineNo++
                        val hit = if (pattern != null) {
                            pattern.containsMatchIn(line)
                        } else if (caseSensitive) {
                            line.contains(needle)
                        } else {
                            line.lowercase(Locale.US).contains(needle)
                        }
                        if (hit) {
                            val row = "$rel:$lineNo: ${line.trim().take(140)}"
                            matches.add(row)
                            totalChars += row.length + 1
                            if (matches.size >= maxMatches || totalChars >= maxOutChars) break
                        }
                    }
                }
            }
        }

        fun walk(dir: File, depth: Int) {
            if (depth > 8 || matches.size >= maxMatches || totalChars >= maxOutChars) return
            if (dir.isFile) {
                scanFile(dir)
                return
            }
            val children = dir.listFiles()?.sortedBy { it.name } ?: return
            for (child in children) {
                if (child.isDirectory) {
                    if (child.name in IGNORED_DIRS) continue
                    walk(child, depth + 1)
                } else {
                    scanFile(child)
                }
                if (matches.size >= maxMatches || totalChars >= maxOutChars) break
            }
        }

        walk(startTarget, 0)
        if (matches.isEmpty()) {
            "No matches found for '$query' (scanned $filesScanned files)."
        } else {
            val truncatedNote = if (matches.size >= maxMatches || totalChars >= maxOutChars) {
                "\n... (capped at ${matches.size} matches; refine 'query' or 'path' to narrow results)"
            } else ""
            "Search results for '$query' (${matches.size} match(es), $filesScanned files scanned):\n" +
                matches.joinToString("\n") + truncatedNote
        }
    }

    fun fileOutline(
        projectRoot: String,
        relativePath: String,
    ): Result<String> = runCatching {
        require(relativePath.isNotBlank()) { "Missing required 'path' argument for file_outline." }
        val file = resolveSafeFile(projectRoot, relativePath).getOrThrow()
        require(file.exists() && file.isFile) { "File not found: $relativePath" }
        val lines = file.readLines(Charsets.UTF_8)
        if (lines.isEmpty()) return@runCatching "Outline of $relativePath (0 lines — empty file)"

        val lower = relativePath.lowercase(Locale.US)
        val entries = mutableListOf<String>()
        if (lower.endsWith(".xml")) {
            val xmlRegex = Regex("""<(manifest|application|activity|service|receiver|provider|uses-sdk|uses-permission)\b|android:id="@\+?id/[^"]+"""")
            lines.forEachIndexed { idx, line ->
                if (entries.size < 90 && xmlRegex.containsMatchIn(line)) {
                    entries.add("L${idx + 1} | ${line.trim().take(120)}")
                }
            }
        } else {
            val codeRegex = Regex(
                """^\s*(package\s+|(?:public|private|protected|internal|abstract|final|static|open|sealed|data|override|suspend|\s)*\b(?:class|interface|object|enum|fun|def|function|struct)\b|(?:public|private|protected)\s+(?:static\s+)?(?:final\s+)?(?:synchronized\s+)?[\w<>\[\], ?]+\s+[a-zA-Z_]\w*\s*\()""",
            )
            lines.forEachIndexed { idx, line ->
                val t = line.trim()
                if (entries.size < 110 && t.isNotEmpty() && !t.startsWith("//") && !t.startsWith("*") && codeRegex.containsMatchIn(line)) {
                    entries.add("L${idx + 1} | ${t.take(120)}")
                }
            }
        }

        buildString {
            appendLine("Outline of $relativePath (${lines.size} lines):")
            if (entries.isEmpty()) {
                appendLine("(No standard class/function declarations found — showing first 12 non-blank lines)")
                lines.forEachIndexed { idx, l ->
                    if (l.isNotBlank() && idx < 30) appendLine("L${idx + 1} | ${l.trim().take(100)}")
                }
            } else {
                entries.forEach { appendLine(it) }
            }
            append("Tip: Call read_file with start_line/end_line to inspect only the specific lines you need.")
        }
    }

    private fun containsRiskyShellCommand(command: String): Boolean {
        val riskyRegex = Regex(
            "(?i)(?:\\b(?:shred|dd|pm|am|adb|su|sudo|tsu|magisk|pkg|apt|apt-get|dpkg)\\b|\\brm\\s+[^\\n;|&]*\\s+(?:/|\\.|\\*|\\./\\*|~|\\\$HOME|\\\$\\{HOME\\})(?:\\s|\$|[;|&]))",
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
        val globalToolsCanonical = "/storage/emulated/0/.ggcode_tools"
        for (rawPath in storageMatches) {
            val normPath = if (rawPath.startsWith("/sdcard")) {
                "/storage/emulated/0" + rawPath.removePrefix("/sdcard")
            } else {
                rawPath
            }.trimEnd('/')
            val resolvedTarget = runCatching { File(normPath).canonicalFile.path.trimEnd('/') }.getOrDefault(normPath)
            val isSharedTools = resolvedTarget == globalToolsCanonical || resolvedTarget.startsWith("$globalToolsCanonical/")
            if (!isSharedTools && resolvedTarget != rootCanonical && !resolvedTarget.startsWith("$rootCanonical/")) {
                error("Security block: run_termux can only access paths inside the active workspace ($rootCanonical) or shared tools ($globalToolsCanonical). Blocked path: $resolvedTarget. Allowed alternatives: use relative paths inside $rootCanonical, or call list_files / search_in_files / read_file.")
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
            val commandWithoutCd = command.replace(Regex("""\bcd\s+['"]?[^\s;&|'"]+['"]?"""), "")
            val matches = absPathRegex.findAll(commandWithoutCd).map { it.groupValues[1] }.toList()
            for (rawPath in matches) {
                val normPath = if (rawPath.startsWith("/sdcard")) {
                    "/storage/emulated/0" + rawPath.removePrefix("/sdcard")
                } else {
                    rawPath
                }.trimEnd('/')
                if (normPath == rootCanonical) {
                    error("Security block: Cannot delete or move the active workspace root itself ($rootCanonical).")
                }
                val isTermuxUsrOrTmp = normPath.startsWith("/data/data/com.termux/files/usr/") || normPath.startsWith("/storage/emulated/0/.ggcode_tools")
                if (!isTermuxUsrOrTmp && !normPath.startsWith("$rootCanonical/")) {
                    error("Security block: Refused destructive command targeting path outside active workspace ($normPath).")
                }
            }
        }

        return resolvedWorkdir
    }

    private const val GLOBAL_TOOLS_VERSION = "v1"

    fun ensureGlobalApkTools() {
        runCatching {
            val dir = File("/storage/emulated/0/.ggcode_tools").apply { mkdirs() }
            val verFile = File(dir, ".version")
            if (verFile.exists() && verFile.readText(Charsets.UTF_8).trim() == GLOBAL_TOOLS_VERSION &&
                File(dir, "apkbuild.sh").exists() && File(dir, "zipalign_py.py").exists() &&
                File(dir, "newapp.sh").exists()
            ) {
                return
            }
            File(dir, "newapp.sh").writeText("""#!/data/data/com.termux/files/usr/bin/bash
set -e
PKG="${'$'}{1:-com.gg.myapp}"
APP_NAME="${'$'}{2:-My App}"
PKG_PATH="${'$'}(echo "${'$'}PKG" | tr '.' '/')"
OUT_NAME="${'$'}(echo "${'$'}APP_NAME" | tr ' ' '-' | tr -cd 'A-Za-z0-9_-').apk"

mkdir -p "app/src/${'$'}PKG_PATH" "app/res/values" "app/res/drawable" "app/res/mipmap-anydpi-v26"

cat <<MANIFEST_END > app/AndroidManifest.xml
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android"
    package="${'$'}PKG"
    android:versionCode="1"
    android:versionName="1.0">
    <uses-sdk android:minSdkVersion="21" android:targetSdkVersion="33" />
    <application
        android:label="${'$'}APP_NAME"
        android:icon="@mipmap/ic_launcher"
        android:theme="@style/AppTheme"
        android:allowBackup="true">
        <activity
            android:name=".MainActivity"
            android:exported="true"
            android:screenOrientation="portrait">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>
    </application>
</manifest>
MANIFEST_END

cat <<'STYLES_END' > app/res/values/styles.xml
<?xml version="1.0" encoding="utf-8"?>
<resources>
    <color name="ic_launcher_bg">#12141A</color>
    <style name="AppTheme" parent="@android:style/Theme.Material.NoActionBar">
        <item name="android:windowBackground">#12141A</item>
        <item name="android:statusBarColor">#12141A</item>
        <item name="android:navigationBarColor">#12141A</item>
    </style>
</resources>
STYLES_END

cat <<'ICON_FG_END' > app/res/drawable/ic_launcher_fg.xml
<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <path android:fillColor="#00E5FF" android:pathData="M54,22 L82,78 L54,66 L26,78 Z" />
</vector>
ICON_FG_END

cat <<'ADAPTIVE_END' > app/res/mipmap-anydpi-v26/ic_launcher.xml
<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@color/ic_launcher_bg" />
    <foreground android:drawable="@drawable/ic_launcher_fg" />
</adaptive-icon>
ADAPTIVE_END

if [ ! -f "app/src/${'$'}PKG_PATH/MainActivity.java" ]; then
cat <<MAIN_JAVA_END > "app/src/${'$'}PKG_PATH/MainActivity.java"
package ${'$'}PKG;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.TextView;

public class MainActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        TextView tv = new TextView(this);
        tv.setText("${'$'}APP_NAME");
        tv.setTextColor(0xFFFFFFFF);
        tv.setTextSize(24f);
        tv.setGravity(Gravity.CENTER);
        tv.setIncludeFontPadding(false);
        setContentView(tv);
    }
}
MAIN_JAVA_END
fi

cat <<BUILD_SH_END > build.sh
#!/data/data/com.termux/files/usr/bin/bash
set -e
PKG="${'$'}PKG"
OUT_APK="${'$'}OUT_NAME"
TOOLS_DIR="/storage/emulated/0/.ggcode_tools"
export TMPDIR="\${'$'}{PREFIX:-/data/data/com.termux/files/usr}/tmp"
mkdir -p "\${'$'}TMPDIR"

ANDROID_JAR=""
for cand in "\${'$'}PREFIX/share/aapt2/android.jar" "\${'$'}PREFIX/share/java/android.jar" "\${'$'}PREFIX/lib/android.jar"; do
  if [ -f "\${'$'}cand" ]; then ANDROID_JAR="\${'$'}cand"; break; fi
done
if [ -z "\${'$'}ANDROID_JAR" ]; then
  ANDROID_JAR="\${'$'}(find "\${'$'}PREFIX" -name 'android.jar' 2>/dev/null | head -n 1)"
fi
if [ -z "\${'$'}ANDROID_JAR" ] || [ ! -f "\${'$'}ANDROID_JAR" ]; then
  echo "ERROR: android.jar not found in \${'$'}PREFIX"
  exit 1
fi

rm -rf build
mkdir -p build/res_flat build/gen build/classes build/dex

aapt2 compile --dir app/res -o build/res.zip
aapt2 link -o build/res.apk -I "\${'$'}ANDROID_JAR" --manifest app/AndroidManifest.xml --java build/gen --min-sdk-version 21 --target-sdk-version 33 build/res.zip

JAVA_FILES=\${'$'}(find build/gen app/src -name '*.java')
javac -source 8 -target 8 -encoding UTF-8 -bootclasspath "\${'$'}ANDROID_JAR" -d build/classes \${'$'}JAVA_FILES

CLASS_FILES=\${'$'}(find build/classes -name '*.class')
d8 --min-api 21 --lib "\${'$'}ANDROID_JAR" --output build/dex \${'$'}CLASS_FILES

python3 - <<'PY_PACK_END'
import os, zipfile
with zipfile.ZipFile("build/res.apk", "r") as zin, zipfile.ZipFile("build/unsigned.apk", "w") as zout:
    for item in zin.infolist():
        data = zin.read(item.filename)
        if item.filename == "resources.arsc":
            zi = zipfile.ZipInfo(item.filename)
            zi.compress_type = zipfile.ZIP_STORED
            zout.writestr(zi, data)
        else:
            zout.writestr(item, data)
    for fn in sorted(os.listdir("build/dex")):
        if fn.endswith(".dex"):
            zout.write(os.path.join("build/dex", fn), arcname=fn, compress_type=zipfile.ZIP_DEFLATED)
PY_PACK_END

python3 "\${'$'}TOOLS_DIR/zipalign_py.py" build/unsigned.apk build/aligned.apk 4

if [ ! -f debug.jks ]; then
  keytool -genkeypair -keystore debug.jks -alias androiddebugkey \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass android -keypass android \
    -dname "CN=GGCode Debug, O=GGCode, C=IN" >/dev/null 2>&1
fi

apksigner sign --ks debug.jks --ks-pass pass:android --key-pass pass:android \
  --v1-signing-enabled true --v2-signing-enabled true \
  --out "\${'$'}OUT_APK" build/aligned.apk

apksigner verify "\${'$'}OUT_APK"
python3 "\${'$'}TOOLS_DIR/check_apk.py" "\${'$'}OUT_APK" "\${'$'}PKG"
echo "APK_BUILD_SUCCESS: \${'$'}(pwd)/\${'$'}OUT_APK"
BUILD_SH_END

chmod +x build.sh 2>/dev/null || true
echo "SCAFFOLD_READY: pkg=${'$'}PKG app='${'$'}APP_NAME' src=app/src/${'$'}PKG_PATH/MainActivity.java build=build.sh out=${'$'}OUT_NAME"
""", Charsets.UTF_8)
            runCatching { File(dir, "newapp.sh").setExecutable(true, false) }
            File(dir, "sanitize_res.py").writeText("""import os
import re
import sys

def sanitize_res(res_dir):
    if not os.path.isdir(res_dir):
        print(f"[sanitize_res] Directory not found: {res_dir}")
        return
    renames = {}
    for root, _, files in os.walk(res_dir):
        for fn in files:
            if "${'$'}" in fn:
                stem, ext = os.path.splitext(fn)
                new_stem = re.sub(r'^\${'$'}+', 'ggdol_', stem).replace('${'$'}', '_')
                new_fn = new_stem + ext
                if new_fn != fn:
                    old_path = os.path.join(root, fn)
                    new_path = os.path.join(root, new_fn)
                    if os.path.exists(new_path):
                        os.remove(new_path)
                    os.rename(old_path, new_path)
                    renames[stem] = new_stem

    if not renames:
        print("[sanitize_res] No ${'$'}-prefixed resource files found.")
        return

    updated_xml = 0
    for root, _, files in os.walk(res_dir):
        for fn in files:
            if fn.endswith(".xml"):
                fpath = os.path.join(root, fn)
                try:
                    with open(fpath, "r", encoding="utf-8") as f:
                        txt = f.read()
                except Exception:
                    continue
                orig = txt
                for old_s, new_s in renames.items():
                    txt = txt.replace("/" + old_s, "/" + new_s)
                    txt = txt.replace('name="' + old_s + '"', 'name="' + new_s + '"')
                if txt != orig:
                    with open(fpath, "w", encoding="utf-8") as f:
                        f.write(txt)
                    updated_xml += 1
    print(f"[sanitize_res] Renamed {len(renames)} files and updated {updated_xml} XML files.")

if __name__ == "__main__":
    sanitize_res(sys.argv[1] if len(sys.argv) > 1 else "decompiled_clone/res")
""", Charsets.UTF_8)
            File(dir, "strip_split_attrs.py").writeText("""import re
import sys

def strip_splits(manifest_path):
    with open(manifest_path, "r", encoding="utf-8") as f:
        txt = f.read()
    orig = txt
    txt = re.sub(r'\s+android:(?:requiredSplitTypes|splitTypes|isSplitRequired)="[^"]*"', '', txt)
    if txt != orig:
        with open(manifest_path, "w", encoding="utf-8") as f:
            f.write(txt)
        print(f"[strip_split_attrs] Removed split attributes from {manifest_path}")
    else:
        print(f"[strip_split_attrs] No split attributes in {manifest_path}")

if __name__ == "__main__":
    strip_splits(sys.argv[1] if len(sys.argv) > 1 else "decompiled_clone/AndroidManifest.xml")
""", Charsets.UTF_8)
            File(dir, "zipalign_py.py").writeText("""import struct
import sys

def zipalign(in_apk, out_apk, alignment=4):
    with open(in_apk, "rb") as f:
        data = f.read()

    eocd_sig = b"\x50\x4b\x05\x06"
    eocd_pos = data.rfind(eocd_sig)
    if eocd_pos < 0:
        raise RuntimeError("Invalid ZIP: EOCD not found")

    _, _, _, _, total_entries, cd_size, cd_offset, comment_len = struct.unpack_from(
        "<IHHHHIIH", data, eocd_pos
    )
    eocd_comment = data[eocd_pos + 22 : eocd_pos + 22 + comment_len]

    pos = cd_offset
    entries = []
    for _ in range(total_entries):
        sig = struct.unpack_from("<I", data, pos)[0]
        if sig != 0x02014B50:
            raise RuntimeError(f"Invalid Central Directory signature at {pos}")
        (
            _, ver_made, ver_need, flags, method, mod_time, mod_date,
            crc32, comp_size, uncomp_size, fn_len, extra_len, cmt_len,
            disk_start, int_attr, ext_attr, local_offset
        ) = struct.unpack_from("<IHHHHHHIIIHHHHHII", data, pos)
        fn = data[pos + 46 : pos + 46 + fn_len]
        cd_extra = data[pos + 46 + fn_len : pos + 46 + fn_len + extra_len]
        cd_cmt = data[pos + 46 + fn_len + extra_len : pos + 46 + fn_len + extra_len + cmt_len]
        pos += 46 + fn_len + extra_len + cmt_len

        lsig = struct.unpack_from("<I", data, local_offset)[0]
        if lsig != 0x04034B50:
            raise RuntimeError(f"Invalid Local File Header at {local_offset}")
        _, _, _, _, _, _, _, _, _, l_fn_len, l_extra_len = struct.unpack_from(
            "<IHHHHHIIIHH", data, local_offset
        )
        l_extra = data[local_offset + 30 + l_fn_len : local_offset + 30 + l_fn_len + l_extra_len]
        payload_start = local_offset + 30 + l_fn_len + l_extra_len
        payload = data[payload_start : payload_start + comp_size]

        entries.append({
            "ver_made": ver_made, "ver_need": ver_need,
            "flags": flags & ~0x0008,
            "method": method, "mod_time": mod_time, "mod_date": mod_date,
            "crc32": crc32, "comp_size": comp_size, "uncomp_size": uncomp_size,
            "fn": fn, "cd_extra": cd_extra, "cd_cmt": cd_cmt,
            "disk_start": disk_start, "int_attr": int_attr, "ext_attr": ext_attr,
            "l_extra": l_extra, "payload": payload,
        })

    out = bytearray()
    new_cd = bytearray()
    aligned_count = 0

    for e in entries:
        new_local_offset = len(out)
        l_extra = e["l_extra"]
        if e["method"] == 0 and alignment > 1:
            hdr_end = new_local_offset + 30 + len(e["fn"]) + len(l_extra)
            pad = (alignment - (hdr_end % alignment)) % alignment
            if pad:
                l_extra = l_extra + (b"\x00" * pad)
            aligned_count += 1

        local_hdr = struct.pack(
            "<IHHHHHIIIHH",
            0x04034B50, e["ver_need"], e["flags"], e["method"],
            e["mod_time"], e["mod_date"], e["crc32"],
            e["comp_size"], e["uncomp_size"], len(e["fn"]), len(l_extra)
        )
        out.extend(local_hdr)
        out.extend(e["fn"])
        out.extend(l_extra)
        out.extend(e["payload"])

        cd_hdr = struct.pack(
            "<IHHHHHHIIIHHHHHII",
            0x02014B50, e["ver_made"], e["ver_need"], e["flags"], e["method"],
            e["mod_time"], e["mod_date"], e["crc32"],
            e["comp_size"], e["uncomp_size"], len(e["fn"]),
            len(e["cd_extra"]), len(e["cd_cmt"]),
            e["disk_start"], e["int_attr"], e["ext_attr"], new_local_offset
        )
        new_cd.extend(cd_hdr)
        new_cd.extend(e["fn"])
        new_cd.extend(e["cd_extra"])
        new_cd.extend(e["cd_cmt"])

    new_cd_offset = len(out)
    out.extend(new_cd)
    new_eocd = struct.pack(
        "<IHHHHIIH",
        0x06054B50, 0, 0, len(entries), len(entries),
        len(new_cd), new_cd_offset, len(eocd_comment)
    )
    out.extend(new_eocd)
    out.extend(eocd_comment)

    with open(out_apk, "wb") as f:
        f.write(out)
    print(f"[zipalign_py] Aligned {aligned_count} STORED entries to {alignment}-byte boundary -> {out_apk} ({len(out)} bytes)")

if __name__ == "__main__":
    if len(sys.argv) < 3:
        sys.exit("Usage: zipalign_py.py <in.apk> <out.apk> [alignment]")
    zipalign(sys.argv[1], sys.argv[2], int(sys.argv[3]) if len(sys.argv) > 3 else 4)
""", Charsets.UTF_8)
            File(dir, "check_apk.py").writeText("""import os
import struct
import subprocess
import sys
import zipfile

def check_apk(apk_path, expected_pkg=""):
    errors = []
    if not os.path.isfile(apk_path) or os.path.getsize(apk_path) < 10240:
        sys.exit(f"FAIL: APK missing or too small: {apk_path}")

    with zipfile.ZipFile(apk_path, "r") as zf:
        bad = zf.testzip()
        if bad is not None:
            errors.append(f"Corrupt ZIP entry: {bad}")

        dex_found = 0
        for info in zf.infolist():
            if info.filename.startswith("classes") and info.filename.endswith(".dex"):
                dex_found += 1
                magic = zf.read(info.filename)[:8]
                if not magic.startswith(b"dex\n"):
                    errors.append(f"Invalid DEX magic in {info.filename}: {magic!r}")

            if info.compress_type == zipfile.ZIP_STORED and not info.is_dir():
                with open(apk_path, "rb") as raw_f:
                    raw_f.seek(info.header_offset + 26)
                    fn_len, ex_len = struct.unpack("<HH", raw_f.read(4))
                data_offset = info.header_offset + 30 + fn_len + ex_len
                if data_offset % 4 != 0:
                    errors.append(f"Unaligned STORED entry {info.filename}: offset={data_offset} (mod 4 = {data_offset % 4})")

        if dex_found == 0:
            errors.append("No classes*.dex found in APK")

    aapt2 = "/data/data/com.termux/files/usr/bin/aapt2"
    if os.path.isfile(aapt2):
        res = subprocess.run([aapt2, "dump", "badging", apk_path], capture_output=True, text=True)
        if res.returncode != 0:
            errors.append(f"aapt2 badging failed: {res.stderr.strip()[:200]}")
        else:
            out = res.stdout
            if expected_pkg and f"package: name='{expected_pkg}'" not in out:
                errors.append(f"Package mismatch: expected '{expected_pkg}'")
            if "launchable-activity:" not in out:
                errors.append("Missing launchable-activity in AndroidManifest.xml")
            xml_res = subprocess.run([aapt2, "dump", "xmltree", apk_path, "--file", "AndroidManifest.xml"], capture_output=True, text=True)
            if "requiredSplitTypes" in xml_res.stdout or "splitTypes" in xml_res.stdout:
                errors.append("App Bundle split attributes still present in AndroidManifest.xml")

    sig_res = subprocess.run(["apksigner", "verify", apk_path], capture_output=True, text=True)
    if sig_res.returncode != 0:
        errors.append(f"apksigner verify failed: {(sig_res.stderr or sig_res.stdout).strip()[:200]}")

    if errors:
        print("FAIL:")
        for err in errors:
            print("  - " + err)
        sys.exit(1)

    print(f"PASS: {apk_path} ({os.path.getsize(apk_path)} bytes) verified clean, 4-byte aligned, and install-ready!")

if __name__ == "__main__":
    if len(sys.argv) < 2:
        sys.exit("Usage: check_apk.py <apk_path> [expected_package]")
    check_apk(sys.argv[1], sys.argv[2] if len(sys.argv) > 2 else "")
""", Charsets.UTF_8)
            File(dir, "apkbuild.sh").writeText("""#!/data/data/com.termux/files/usr/bin/bash
set -e
DIR="${'$'}{1:-decompiled_clone}"
OUT_APK="${'$'}{2:-final_clone_signed.apk}"
EXPECTED_PKG="${'$'}{3:-}"
TOOLS_DIR="/storage/emulated/0/.ggcode_tools"

if [ ! -d "${'$'}DIR" ]; then
  echo "ERROR: Decompiled directory '${'$'}DIR' not found."
  exit 1
fi

if [ ! -f "clone_debug.jks" ]; then
  keytool -genkeypair -v -keystore clone_debug.jks -alias clonekey \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass android -keypass android \
    -dname "CN=GGCode Clone, O=GGCode, C=IN"
fi

python3 "${'$'}TOOLS_DIR/sanitize_res.py" "${'$'}DIR/res"
python3 "${'$'}TOOLS_DIR/strip_split_attrs.py" "${'$'}DIR/AndroidManifest.xml"

AAPT_BIN="/data/data/com.termux/files/usr/bin/aapt2"
if [ -x "${'$'}AAPT_BIN" ]; then
  apktool b "${'$'}DIR" -o _gg_unsigned.apk -f --aapt "${'$'}AAPT_BIN"
else
  apktool b "${'$'}DIR" -o _gg_unsigned.apk -f
fi

python3 "${'$'}TOOLS_DIR/zipalign_py.py" _gg_unsigned.apk _gg_aligned.apk 4

apksigner sign --ks clone_debug.jks --ks-pass pass:android --key-pass pass:android \
  --v1-signing-enabled true --v2-signing-enabled true \
  --out "${'$'}OUT_APK" _gg_aligned.apk

python3 -c 'import os; [os.remove(p) for p in ("_gg_unsigned.apk", "_gg_aligned.apk") if os.path.exists(p)]'

python3 "${'$'}TOOLS_DIR/check_apk.py" "${'$'}OUT_APK" "${'$'}EXPECTED_PKG"
""", Charsets.UTF_8)
            verFile.writeText(GLOBAL_TOOLS_VERSION, Charsets.UTF_8)
        }
    }

    private fun compactTermuxOutput(raw: String, exitCode: Int): String {
        val softLimit = if (exitCode == 0) 2_200 else 4_500
        if (raw.length <= softLimit) return raw
        val lines = raw.lines()
        val importantRegex = Regex(
            "(?i)(error:|exception|failed|failure|caused by:|fatal|syntax error|permission denied|not found|not installed|warning:|w:|e:|pass:|fail:|verifies|package:|launchable-activity:|aligned|renamed|removed|signed|exit)",
        )
        val headCount = if (exitCode == 0) 8 else 12
        val tailCount = if (exitCode == 0) 18 else 30
        val head = lines.take(headCount)
        val middle = if (lines.size > headCount + tailCount) lines.drop(headCount).dropLast(tailCount) else emptyList()
        val keyLines = middle.filter { importantRegex.containsMatchIn(it) }.take(if (exitCode == 0) 12 else 30)
        val tail = if (lines.size > headCount) lines.takeLast(tailCount) else emptyList()
        val combined = buildString {
            appendLine(head.joinToString("\n"))
            if (middle.isNotEmpty()) {
                if (keyLines.isNotEmpty()) {
                    appendLine("... [filtered ${middle.size} log lines; key lines below] ...")
                    appendLine(keyLines.joinToString("\n"))
                } else {
                    appendLine("... [filtered ${middle.size} repetitive log lines] ...")
                }
            }
            if (tail.isNotEmpty()) append(tail.joinToString("\n"))
        }
        val hardCap = if (exitCode == 0) 2_800 else 6_000
        return if (combined.length > hardCap) {
            "... (truncated earlier output)\n" + combined.takeLast(hardCap)
        } else {
            combined
        }
    }

    fun runTermuxCommand(
        context: Context?,
        projectRoot: String,
        command: String,
        workdir: String = "",
        timeoutSec: Int = 180,
        onProgress: ((String) -> Unit)? = null,
        apkSkillEnabled: Boolean = false,
    ): Result<String> = runCatching {
        val ctx = context ?: error("Android Context unavailable for run_termux.")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val perm = "com.termux.permission.RUN_COMMAND"
            if (ContextCompat.checkSelfPermission(ctx, perm) != PackageManager.PERMISSION_GRANTED) {
                error("Permission 'com.termux.permission.RUN_COMMAND' is not granted. Open Settings -> App Permissions to allow Termux Command Bridge.")
            }
        }

        val resolvedWorkdir = validateTermuxCommandSafety(command, projectRoot, workdir)
        if (apkSkillEnabled) ensureGlobalApkTools()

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

            val trimmedOutput = compactTermuxOutput(finalOutput, exitCode)

            val newlyBuiltApk = if (apkSkillEnabled && finishedCleanly && exitCode == 0 && !wasCancelled) {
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

        val rawNorm = relativePath.trim().replace('\\', '/')
        val cleaned = if (rawNorm == "/sdcard" || rawNorm.startsWith("/sdcard/")) {
            "/storage/emulated/0" + rawNorm.removePrefix("/sdcard")
        } else {
            rawNorm
        }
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

        val canonicalRootFile = File(projectRoot).canonicalFile
        val canonicalRoot = canonicalRootFile.path
        val cleanRel = runCatching { file.relativeTo(canonicalRootFile).path.replace('\\', '/') }
            .getOrDefault(relativePath.trim().replace('\\', '/').trimStart('/'))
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
                    appendLine("[LOOP-GUARD BLOCKED: FILE UNCHANGED]")
                    appendLine("File: $cleanRel (${cached.totalLines} lines, ${cached.fileSize} bytes) — already read in full and NOT modified.")
                    appendLine("Remembered Notes: ${cached.digest}")
                    appendLine("STOP re-reading this file. Apply your edit now using patch_file or write_file, or move to the next step.")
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
        builder.appendLine("File: $cleanRel (lines $from-$to of ${lines.size})")
        var wasTruncated = false
        var lastIncludedLine = from - 1
        for (lineNum in from..to) {
            val lineText = "$lineNum | ${lines[lineNum - 1]}\n"
            if (builder.length + lineText.length > MAX_READ_CHARS) {
                builder.append("... (truncated at $MAX_READ_CHARS chars at line $lastIncludedLine/${lines.size}; pass start_line=${lastIncludedLine + 1} or use file_outline)")
                wasTruncated = true
                break
            }
            builder.append(lineText)
            lastIncludedLine = lineNum
        }

        val digest = extractSmartFileDigest(cleanRel, lines)
        val fullCovered = (from == 1 && to == lines.size && !wasTruncated)
        val existingRanges = if (cached != null && cached.fingerprint == fingerprint) {
            cached.readRanges
        } else {
            mutableSetOf()
        }
        val recordedRangeKey = if (wasTruncated && lastIncludedLine >= from) {
            "$from:$lastIncludedLine"
        } else {
            rangeKey
        }
        existingRanges.add(recordedRangeKey)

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
        val rootDir = File(projectRoot).canonicalFile
        val file = resolveSafeFile(projectRoot, relativePath).getOrThrow()
        file.parentFile?.let { parent ->
            if (!parent.exists() && !parent.mkdirs()) {
                error("Failed to create parent directory: ${parent.path}")
            }
        }
        val bytes = content.toByteArray(Charsets.UTF_8)
        file.writeBytes(bytes)
        val cleanedRel = runCatching { file.relativeTo(rootDir).path.replace('\\', '/') }
            .getOrDefault(relativePath.trim().replace('\\', '/').trimStart('/'))
        refreshSavedFileMemory(projectRoot, cleanedRel, file)
        val lines = if (content.isEmpty()) emptyList() else content.lines()
        val sha8 = runCatching {
            java.security.MessageDigest.getInstance("SHA-256")
                .digest(bytes).take(4).joinToString("") { "%02x".format(it) }
        }.getOrDefault("ok")
        val digest = extractSmartFileDigest(cleanedRel, lines)
        buildString {
            appendLine("Successfully wrote $cleanedRel (${lines.size} lines, ${bytes.size} bytes, sha256:$sha8).")
            if (digest.isNotBlank()) {
                append("Verified summary: $digest")
            }
        }.trimEnd()
    }
}
