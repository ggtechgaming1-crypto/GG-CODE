package com.example.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.reflect.TypeToken
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class StorageManager(private val context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val gson: Gson = GsonBuilder()
        .setPrettyPrinting()
        .serializeNulls()
        .create()

    init {
        migrateBuiltInReaDefaults()
        migrateBuiltInSkillsAndRulesV4()
    }

    private fun migrateBuiltInSkillsAndRulesV4() {
        if (prefs.getBoolean("ggcode_skills_rules_migrated_v6", false)) return

        val currentSkills = runCatching {
            val raw = prefs.getString(KEY_SKILLS, null)
            if (raw.isNullOrBlank()) {
                DefaultData.defaultSkills()
            } else {
                val type = object : TypeToken<List<Skill>>() {}.type
                val list = gson.fromJson<List<Skill>>(raw, type).orEmpty().filterNotNull().toMutableList()
                DefaultData.defaultSkills().forEach { defSkill ->
                    val existingIdx = list.indexOfFirst { it.id == defSkill.id }
                    if (existingIdx >= 0) {
                        list[existingIdx] = defSkill.copy(enabled = list[existingIdx].enabled)
                    } else {
                        list.add(defSkill)
                    }
                }
                list
            }
        }.getOrElse { DefaultData.defaultSkills() }
        saveSkills(currentSkills)

        val dedupedRules = runCatching {
            val raw = prefs.getString(KEY_PERMISSION_RULES, null)
            if (raw.isNullOrBlank()) {
                DefaultData.defaultPermissionRules()
            } else {
                val type = object : TypeToken<List<PermissionRule>>() {}.type
                val list = gson.fromJson<List<PermissionRule>>(raw, type).orEmpty().filterNotNull()
                val seen = LinkedHashMap<String, PermissionRule>()
                list.forEach { rule ->
                    val key = "${rule.toolName.trim().lowercase(Locale.US)}::${rule.pathPattern.trim()}"
                    seen[key] = rule
                }
                DefaultData.defaultPermissionRules().forEach { defRule ->
                    val key = "${defRule.toolName.trim().lowercase(Locale.US)}::${defRule.pathPattern.trim()}"
                    if (!seen.containsKey(key)) {
                        seen[key] = defRule
                    }
                }
                seen.values.toList()
            }
        }.getOrElse { DefaultData.defaultPermissionRules() }
        savePermissionRules(dedupedRules)

        prefs.edit().putBoolean("ggcode_skills_rules_migrated_v6", true).apply()
    }

    private fun migrateBuiltInReaDefaults() {
        if (prefs.getBoolean(KEY_REA_MIGRATED_V3, false)) return

        val currentSkills = runCatching {
            val raw = prefs.getString(KEY_SKILLS, null)
            if (raw.isNullOrBlank()) {
                DefaultData.defaultSkills()
            } else {
                val type = object : TypeToken<List<Skill>>() {}.type
                val list = gson.fromJson<List<Skill>>(raw, type).orEmpty().filterNotNull().toMutableList()
                val reaIdx = list.indexOfFirst { it.id == DefaultData.REA_SKILL_ID }
                if (reaIdx >= 0) {
                    list[reaIdx] = DefaultData.reaSkill().copy(enabled = list[reaIdx].enabled)
                } else {
                    list.add(0, DefaultData.reaSkill())
                }
                list
            }
        }.getOrElse { DefaultData.defaultSkills() }
        saveSkills(currentSkills)

        val currentCommands = runCatching {
            val raw = prefs.getString(KEY_COMMANDS, null)
            if (raw.isNullOrBlank()) {
                DefaultData.defaultCustomCommands()
            } else {
                val type = object : TypeToken<List<CustomCommand>>() {}.type
                val list = gson.fromJson<List<CustomCommand>>(raw, type).orEmpty().filterNotNull().toMutableList()
                DefaultData.defaultCustomCommands().forEach { defCmd ->
                    if (list.none { it.id == defCmd.id || it.trigger.equals(defCmd.trigger, ignoreCase = true) }) {
                        list.add(defCmd)
                    }
                }
                list
            }
        }.getOrElse { DefaultData.defaultCustomCommands() }
        saveCustomCommands(currentCommands)

        val currentRules = runCatching {
            val raw = prefs.getString(KEY_PERMISSION_RULES, null)
            if (raw.isNullOrBlank()) {
                DefaultData.defaultPermissionRules()
            } else {
                val type = object : TypeToken<List<PermissionRule>>() {}.type
                val list = gson.fromJson<List<PermissionRule>>(raw, type).orEmpty().filterNotNull().toMutableList()
                DefaultData.defaultPermissionRules().forEach { defRule ->
                    if (list.none { it.toolName.equals(defRule.toolName, ignoreCase = true) }) {
                        list.add(defRule)
                    }
                }
                list
            }
        }.getOrElse { DefaultData.defaultPermissionRules() }
        savePermissionRules(currentRules)

        prefs.edit().putBoolean(KEY_REA_MIGRATED_V3, true).apply()
    }

    // --- Settings ---

    fun loadSettings(): AppSettings {
        val raw = prefs.getString(KEY_SETTINGS, null) ?: return AppSettings()
        return runCatching {
            val parsed = gson.fromJson(raw, AppSettings::class.java)
            sanitizeSettings(parsed)
        }.getOrElse { AppSettings() }
    }

    fun saveSettings(settings: AppSettings) {
        prefs.edit().putString(KEY_SETTINGS, gson.toJson(settings)).apply()
    }

    // --- API Providers (Online + Built-in Offline Local) ---

    fun loadProviders(): List<ApiProvider> {
        val raw = prefs.getString(KEY_PROVIDERS, null)
        val loaded = if (raw.isNullOrBlank()) {
            emptyList()
        } else {
            runCatching {
                val type = object : TypeToken<List<ApiProvider>>() {}.type
                gson.fromJson<List<ApiProvider>>(raw, type).orEmpty()
            }.getOrElse { emptyList() }
        }
        return ensureOfflineProvider(loaded, loadSettings().localEngineConfig.port)
    }

    fun saveProviders(providers: List<ApiProvider>) {
        val normalized = ensureOfflineProvider(providers, loadSettings().localEngineConfig.port)
        prefs.edit().putString(KEY_PROVIDERS, gson.toJson(normalized)).apply()
    }

    private fun ensureOfflineProvider(
        providers: List<ApiProvider>,
        port: Int,
    ): List<ApiProvider> {
        val safeList = providers.filterNotNull().map { provider ->
            if (provider.isLocalOffline || provider.id == DefaultData.OFFLINE_PROVIDER_ID) {
                provider.copy(
                    id = DefaultData.OFFLINE_PROVIDER_ID,
                    isLocalOffline = true,
                    baseUrl = "http://127.0.0.1:$port/v1",
                )
            } else {
                provider
            }
        }
        val hasLocal = safeList.any { it.isLocalOffline || it.id == DefaultData.OFFLINE_PROVIDER_ID }
        val result = if (hasLocal) {
            safeList
        } else {
            safeList + DefaultData.offlineLocalProvider(port)
        }
        return result.sortedBy { it.priorityOrder }
    }

    // --- Sessions ---

    fun loadSessions(): List<Session> {
        val raw = prefs.getString(KEY_SESSIONS, null) ?: return emptyList()
        return runCatching {
            val type = object : TypeToken<List<Session>>() {}.type
            gson.fromJson<List<Session>>(raw, type)
                .orEmpty()
                .filterNotNull()
                .sortedByDescending { it.updatedAt }
        }.getOrElse { emptyList() }
    }

    fun saveSessions(sessions: List<Session>) {
        prefs.edit().putString(KEY_SESSIONS, gson.toJson(sessions)).apply()
    }

    // --- Global Skills ---

    fun loadSkills(): List<Skill> {
        val raw = prefs.getString(KEY_SKILLS, null)
        if (raw.isNullOrBlank()) return DefaultData.defaultSkills()
        return runCatching {
            val type = object : TypeToken<List<Skill>>() {}.type
            gson.fromJson<List<Skill>>(raw, type).orEmpty().filterNotNull()
        }.getOrElse { DefaultData.defaultSkills() }
    }

    fun saveSkills(skills: List<Skill>) {
        val globalOnly = skills.filter { !it.isProjectDetected }
        prefs.edit().putString(KEY_SKILLS, gson.toJson(globalOnly)).apply()
    }

    // Scans <projectPath>/.ggcode/skills/<skill-name>/SKILL.md for project-local skills.
    fun scanProjectSkills(projectPath: String): List<Skill> {
        if (projectPath.isBlank()) return emptyList()
        val skillsRoot = File(projectPath, ".ggcode/skills")
        if (!skillsRoot.exists() || !skillsRoot.isDirectory) return emptyList()

        val found = mutableListOf<Skill>()
        val subDirs = skillsRoot.listFiles()?.filter { it.isDirectory }.orEmpty()
        for (dir in subDirs) {
            val skillFile = File(dir, "SKILL.md")
            if (!skillFile.exists() || !skillFile.isFile || !skillFile.canRead()) continue
            runCatching {
                val rawContent = skillFile.readText(Charsets.UTF_8).trim()
                if (rawContent.isNotEmpty()) {
                    val (parsedName, parsedDescription, body) = parseSkillMarkdown(
                        fallbackName = dir.name,
                        rawContent = rawContent,
                    )
                    found.add(
                        Skill(
                            id = "project_skill_${dir.name.lowercase(Locale.US)}",
                            name = parsedName,
                            description = parsedDescription,
                            instructions = body,
                            enabled = true,
                            sourcePath = skillFile.absolutePath,
                            isProjectDetected = true,
                        ),
                    )
                }
            }
        }
        return found.sortedBy { it.name.lowercase(Locale.US) }
    }

    private fun parseSkillMarkdown(
        fallbackName: String,
        rawContent: String,
    ): Triple<String, String, String> {
        var name = fallbackName
        var description = "Detected from .ggcode/skills/$fallbackName/SKILL.md"
        var body = rawContent

        if (rawContent.startsWith("---")) {
            val endIndex = rawContent.indexOf("\n---", startIndex = 3)
            if (endIndex > 3) {
                val frontmatter = rawContent.substring(3, endIndex).trim()
                body = rawContent.substring(endIndex + 4).trim()
                frontmatter.lines().forEach { line ->
                    val trimmed = line.trim()
                    when {
                        trimmed.startsWith("name:", ignoreCase = true) -> {
                            val value = trimmed.substringAfter(":").trim().trim('"', '\'')
                            if (value.isNotEmpty()) name = value
                        }
                        trimmed.startsWith("description:", ignoreCase = true) -> {
                            val value = trimmed.substringAfter(":").trim().trim('"', '\'')
                            if (value.isNotEmpty()) description = value
                        }
                    }
                }
            }
        } else {
            val firstHeading = rawContent.lines().firstOrNull { it.trim().startsWith("# ") }
            if (firstHeading != null) {
                val headingText = firstHeading.trim().removePrefix("# ").trim()
                if (headingText.isNotEmpty()) name = headingText
            }
        }

        return Triple(name, description, body.ifBlank { rawContent })
    }

    // --- Custom Commands ---

    fun loadCustomCommands(): List<CustomCommand> {
        val raw = prefs.getString(KEY_COMMANDS, null)
        if (raw.isNullOrBlank()) return DefaultData.defaultCustomCommands()
        return runCatching {
            val type = object : TypeToken<List<CustomCommand>>() {}.type
            gson.fromJson<List<CustomCommand>>(raw, type).orEmpty().filterNotNull()
        }.getOrElse { DefaultData.defaultCustomCommands() }
    }

    fun saveCustomCommands(commands: List<CustomCommand>) {
        prefs.edit().putString(KEY_COMMANDS, gson.toJson(commands)).apply()
    }

    // --- Remote MCP Servers ---

    fun loadMcpServers(): List<McpServerConfig> {
        val raw = prefs.getString(KEY_MCP_SERVERS, null) ?: return emptyList()
        return runCatching {
            val type = object : TypeToken<List<McpServerConfig>>() {}.type
            gson.fromJson<List<McpServerConfig>>(raw, type).orEmpty().filterNotNull()
        }.getOrElse { emptyList() }
    }

    fun saveMcpServers(servers: List<McpServerConfig>) {
        prefs.edit().putString(KEY_MCP_SERVERS, gson.toJson(servers)).apply()
    }

    // --- Permission Rules ---

    fun loadPermissionRules(): List<PermissionRule> {
        val raw = prefs.getString(KEY_PERMISSION_RULES, null)
        if (raw.isNullOrBlank()) return DefaultData.defaultPermissionRules()
        return runCatching {
            val type = object : TypeToken<List<PermissionRule>>() {}.type
            gson.fromJson<List<PermissionRule>>(raw, type).orEmpty().filterNotNull()
        }.getOrElse { DefaultData.defaultPermissionRules() }
    }

    fun savePermissionRules(rules: List<PermissionRule>) {
        prefs.edit().putString(KEY_PERMISSION_RULES, gson.toJson(rules)).apply()
    }

    // --- JSON Export / Import / Share ---

    fun buildBackup(): AppBackup = AppBackup(
        schemaVersion = BACKUP_SCHEMA_VERSION,
        exportedAt = System.currentTimeMillis(),
        appName = "GG Code",
        settings = loadSettings(),
        providers = loadProviders(),
        skills = loadSkills(),
        customCommands = loadCustomCommands(),
        mcpServers = loadMcpServers(),
        permissionRules = loadPermissionRules(),
    )

    fun exportBackupJson(): String = gson.toJson(buildBackup())

    fun exportBackupToCacheFile(): Result<File> = runCatching {
        val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val file = File(exportsDir, "ggcode_backup_$stamp.json")
        file.writeText(exportBackupJson(), Charsets.UTF_8)
        file
    }

    fun createShareBackupIntent(): Result<Intent> = exportBackupToCacheFile().map { file ->
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        Intent(Intent.ACTION_SEND).apply {
            type = "application/json"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "GG Code Configuration Backup")
            putExtra(Intent.EXTRA_TEXT, "GG Code providers, API keys, skills, and rules backup.")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun exportBackupToUri(uri: Uri): Result<Unit> = runCatching {
        val output = context.contentResolver.openOutputStream(uri)
            ?: error("Unable to open selected destination file for writing.")
        output.use { stream ->
            stream.write(exportBackupJson().toByteArray(Charsets.UTF_8))
            stream.flush()
        }
    }

    fun importBackupFromUri(
        uri: Uri,
        mergeExisting: Boolean = false,
    ): Result<AppBackup> = runCatching {
        val input = context.contentResolver.openInputStream(uri)
            ?: error("Unable to open selected backup file.")
        val rawJson = input.use { it.bufferedReader(Charsets.UTF_8).readText() }
        importBackupJson(rawJson, mergeExisting).getOrThrow()
    }

    fun importBackupJson(
        rawJson: String,
        mergeExisting: Boolean = false,
    ): Result<AppBackup> = runCatching {
        require(rawJson.isNotBlank()) { "Backup JSON is empty." }
        val parsed = gson.fromJson(rawJson, AppBackup::class.java)
            ?: error("Invalid GG Code backup JSON format.")

        val safeSettings = sanitizeSettings(parsed.settings)
        val incomingProviders = parsed.providers.orEmpty().filterNotNull()
        val incomingSkills = parsed.skills.orEmpty().filterNotNull().filter { !it.isProjectDetected }
        val incomingCommands = parsed.customCommands.orEmpty().filterNotNull()
        val incomingMcp = parsed.mcpServers.orEmpty().filterNotNull()
        val incomingRules = parsed.permissionRules.orEmpty().filterNotNull()

        val finalProviders = if (mergeExisting) {
            mergeById(loadProviders(), incomingProviders) { it.id }
        } else {
            incomingProviders
        }
        val finalSkills = if (mergeExisting) {
            mergeById(loadSkills(), incomingSkills) { it.id }
        } else {
            incomingSkills
        }
        val finalCommands = if (mergeExisting) {
            mergeById(loadCustomCommands(), incomingCommands) { it.id }
        } else {
            incomingCommands.ifEmpty { DefaultData.defaultCustomCommands() }
        }
        val finalMcp = if (mergeExisting) {
            mergeById(loadMcpServers(), incomingMcp) { it.id }
        } else {
            incomingMcp
        }
        val finalRules = if (mergeExisting) {
            mergeById(loadPermissionRules(), incomingRules) { it.id }
        } else {
            incomingRules.ifEmpty { DefaultData.defaultPermissionRules() }
        }

        saveSettings(safeSettings)
        saveProviders(finalProviders)
        saveSkills(finalSkills)
        saveCustomCommands(finalCommands)
        saveMcpServers(finalMcp)
        savePermissionRules(finalRules)

        buildBackup()
    }

    private fun <T> mergeById(
        existing: List<T>,
        incoming: List<T>,
        idSelector: (T) -> String,
    ): List<T> {
        val map = LinkedHashMap<String, T>()
        existing.forEach { map[idSelector(it)] = it }
        incoming.forEach { map[idSelector(it)] = it }
        return map.values.toList()
    }

    private fun sanitizeSettings(parsed: AppSettings?): AppSettings {
        if (parsed == null) return AppSettings()
        val engine = parsed.localEngineConfig ?: LocalEngineConfig()
        return AppSettings(
            themeMode = parsed.themeMode ?: com.example.ui.theme.ThemeMode.DARK,
            dynamicColor = parsed.dynamicColor,
            autoApproveAllPermissions = parsed.autoApproveAllPermissions,
            autoFallbackEnabled = parsed.autoFallbackEnabled,
            defaultReasoningEffort = parsed.defaultReasoningEffort ?: ReasoningEffort.AUTO,
            localEngineConfig = LocalEngineConfig(
                modelPath = engine.modelPath.orEmpty(),
                modelDisplayName = engine.modelDisplayName.orEmpty(),
                port = engine.port.takeIf { it in 1024..65535 } ?: 8080,
                contextSize = engine.contextSize.takeIf { it in 512..131072 } ?: 16384,
                threads = engine.threads.takeIf { it in 1..32 } ?: 6,
                useVulkanGpu = engine.useVulkanGpu,
                gpuLayers = engine.gpuLayers.takeIf { it in 1..999 } ?: 99,
            ),
        )
    }

    // --- Workspace Copy Helper (for New Session "Copy from another project") ---

    fun copyProjectDirectory(
        sourcePath: String,
        destinationPath: String,
    ): Result<Int> = runCatching {
        val src = File(sourcePath).canonicalFile
        val dst = File(destinationPath).canonicalFile

        require(src.exists() && src.isDirectory) { "Source folder does not exist: $sourcePath" }
        require(src != dst) { "Destination folder cannot be the same as source folder." }
        require(!dst.path.startsWith(src.path + File.separator)) {
            "Destination folder cannot be inside the source folder."
        }

        if (!dst.exists()) {
            require(dst.mkdirs()) { "Unable to create destination folder: $destinationPath" }
        }

        val ignoredDirs = setOf(".git", ".gradle", "build", "node_modules", ".idea", "__pycache__")
        var copiedCount = 0

        fun copyRecursive(currentSrc: File, currentDst: File) {
            val entries = currentSrc.listFiles() ?: return
            for (entry in entries) {
                if (entry.isDirectory) {
                    if (entry.name in ignoredDirs) continue
                    val targetDir = File(currentDst, entry.name)
                    targetDir.mkdirs()
                    copyRecursive(entry, targetDir)
                } else if (entry.isFile && entry.canRead()) {
                    val targetFile = File(currentDst, entry.name)
                    entry.inputStream().use { input ->
                        targetFile.outputStream().use { output ->
                            input.copyTo(output)
                        }
                    }
                    copiedCount++
                }
            }
        }

        copyRecursive(src, dst)
        copiedCount
    }

    // --- SAF URI to Local Path Resolvers (for .gguf models & project folders) ---

    fun resolveTreeUriToPath(treeUri: Uri): String? {
        return runCatching {
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            resolveExternalStorageDocId(docId)
        }.getOrNull()
    }

    fun resolveDocumentUriToPath(uri: Uri): Pair<String?, String> {
        val displayName = queryDisplayName(uri) ?: uri.lastPathSegment?.substringAfterLast('/') ?: "model.gguf"

        if (uri.scheme == "file") {
            return uri.path to displayName
        }

        val directPath = runCatching {
            if (DocumentsContract.isDocumentUri(context, uri)) {
                val docId = DocumentsContract.getDocumentId(uri)
                when (uri.authority) {
                    "com.android.externalstorage.documents" -> resolveExternalStorageDocId(docId)
                    "com.android.providers.downloads.documents" -> {
                        if (docId.startsWith("raw:")) {
                            docId.removePrefix("raw:")
                        } else {
                            val candidate = File(
                                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                                displayName,
                            )
                            candidate.takeIf { it.exists() }?.absolutePath
                        }
                    }
                    else -> null
                }
            } else {
                null
            }
        }.getOrNull()

        if (!directPath.isNullOrBlank()) {
            return directPath to displayName
        }

        val commonDirs = listOfNotNull(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            Environment.getExternalStorageDirectory(),
            File(Environment.getExternalStorageDirectory(), "Models"),
            File(Environment.getExternalStorageDirectory(), "GGCode"),
        )
        for (dir in commonDirs) {
            val candidate = File(dir, displayName)
            if (candidate.exists() && candidate.isFile) {
                return candidate.absolutePath to displayName
            }
        }

        return null to displayName
    }

    private fun resolveExternalStorageDocId(docId: String): String? {
        val split = docId.split(":", limit = 2)
        if (split.isEmpty()) return null
        val volume = split[0]
        val relativePath = split.getOrElse(1) { "" }.trimStart('/')
        return if (volume.equals("primary", ignoreCase = true)) {
            val base = Environment.getExternalStorageDirectory().absolutePath
            if (relativePath.isEmpty()) base else "$base/$relativePath"
        } else {
            val base = "/storage/$volume"
            if (relativePath.isEmpty()) base else "$base/$relativePath"
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else {
                    null
                }
            }
        }.getOrNull()
    }

    companion object {
        private const val PREFS_NAME = "ggcode_storage_prefs"
        private const val BACKUP_SCHEMA_VERSION = 1

        private const val KEY_SETTINGS = "ggcode_settings"
        private const val KEY_PROVIDERS = "ggcode_providers"
        private const val KEY_SESSIONS = "ggcode_sessions"
        private const val KEY_SKILLS = "ggcode_skills"
        private const val KEY_COMMANDS = "ggcode_custom_commands"
        private const val KEY_MCP_SERVERS = "ggcode_mcp_servers"
        private const val KEY_PERMISSION_RULES = "ggcode_permission_rules"
        private const val KEY_REA_MIGRATED_V3 = "ggcode_rea_migrated_v3"
    }
}
