package com.example.network

import com.example.data.PermissionAction
import com.example.data.PermissionRule
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.util.Locale

object AgentFileTools {

    const val TOOL_LIST_FILES = "list_files"
    const val TOOL_READ_FILE = "read_file"
    const val TOOL_WRITE_FILE = "write_file"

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
        val content = args.get("content")?.takeIf { !it.isJsonNull }?.asString.orEmpty()

        return when (name) {
            TOOL_LIST_FILES -> (path.ifBlank { "." }) to "List files in ${path.ifBlank { "project root" }}"
            TOOL_READ_FILE -> path to "Read file $path"
            TOOL_WRITE_FILE -> path to content
            else -> path to argumentsJson
        }
    }

    fun evaluatePermission(
        toolName: String,
        targetPath: String,
        autoApproveAll: Boolean,
        rules: List<PermissionRule>,
    ): PermissionAction {
        if (autoApproveAll) return PermissionAction.ALLOW

        val normalizedTool = toolName.trim().lowercase(Locale.US)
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
                TOOL_LIST_FILES, TOOL_READ_FILE -> PermissionAction.ALLOW
                else -> PermissionAction.ASK
            }
        }

        // More specific rules (exact tool name + non-wildcard pattern) take precedence;
        // on equal specificity, DENY > ASK > ALLOW for safety.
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
    ): Result<String> = runCatching {
        require(projectRoot.isNotBlank()) {
            "No local project folder is configured for this session."
        }
        val args = runCatching {
            JsonParser.parseString(argumentsJson).asJsonObject
        }.getOrElse { JsonObject() }

        when (toolName) {
            TOOL_LIST_FILES -> {
                val subPath = args.get("path")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                val maxDepth = args.get("max_depth")?.takeIf { !it.isJsonNull }?.asInt ?: 3
                listFiles(projectRoot, subPath, maxDepth.coerceIn(1, 6)).getOrThrow()
            }
            TOOL_READ_FILE -> {
                val path = args.get("path")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                val startLine = args.get("start_line")?.takeIf { !it.isJsonNull }?.asInt
                val endLine = args.get("end_line")?.takeIf { !it.isJsonNull }?.asInt
                readFile(projectRoot, path, startLine, endLine).getOrThrow()
            }
            TOOL_WRITE_FILE -> {
                val path = args.get("path")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                val content = args.get("content")?.takeIf { !it.isJsonNull }?.asString
                    ?: error("Missing required 'content' argument for write_file.")
                writeFile(projectRoot, path, content).getOrThrow()
            }
            else -> error("Unknown tool: $toolName")
        }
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

    fun readFile(
        projectRoot: String,
        relativePath: String,
        startLine: Int? = null,
        endLine: Int? = null,
    ): Result<String> = runCatching {
        require(relativePath.isNotBlank()) { "Missing required 'path' argument for read_file." }
        val file = resolveSafeFile(projectRoot, relativePath).getOrThrow()
        require(file.exists() && file.isFile) { "File not found: $relativePath" }
        require(file.canRead()) { "File is not readable (check All Files Access permission): $relativePath" }

        val lines = file.readLines(Charsets.UTF_8)
        if (lines.isEmpty()) return@runCatching "(File '$relativePath' is empty)"

        val from = (startLine ?: 1).coerceIn(1, lines.size)
        val to = (endLine ?: lines.size).coerceIn(from, lines.size)

        val builder = StringBuilder()
        builder.appendLine("File: $relativePath (lines $from-$to of ${lines.size})")
        for (lineNum in from..to) {
            val lineText = "$lineNum | ${lines[lineNum - 1]}\n"
            if (builder.length + lineText.length > MAX_READ_CHARS) {
                builder.append("... (truncated at $MAX_READ_CHARS characters; specify start_line/end_line to read more)")
                break
            }
            builder.append(lineText)
        }
        builder.toString().trimEnd()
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
