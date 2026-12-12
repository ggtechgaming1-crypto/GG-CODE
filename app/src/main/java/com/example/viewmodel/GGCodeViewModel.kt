package com.example.viewmodel
import com.example.service.LocalSlotCacheManager

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AgentToolCall
import com.example.data.ApiProvider
import com.example.data.AppSettings
import com.example.data.ChatAttachment
import com.example.data.ChatMessage
import com.example.data.CustomCommand
import com.example.data.DefaultData
import com.example.data.McpServerConfig
import com.example.data.MessageRole
import com.example.data.PermissionAction
import com.example.data.PermissionRule
import com.example.data.ReasoningEffort
import com.example.data.Session
import com.example.data.Skill
import com.example.data.hasApkOrReaSkillEnabled
import com.example.data.StorageManager
import com.example.data.ToolCallStatus
import com.example.network.AgentFileTools
import com.example.network.OpenAiClient
import com.example.network.StreamEvent
import com.example.service.LlmServerStatus
import com.example.service.LocalLlmService
import com.example.service.LocalLlmState
import com.example.ui.theme.ThemeMode
import com.example.voice.VoiceManager
import com.example.voice.VoiceUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import android.util.Base64

data class PendingToolApproval(
    val sessionId: String,
    val messageId: String,
    val toolCall: AgentToolCall,
)

data class GGCodeUiState(
    val settings: AppSettings = AppSettings(),
    val providers: List<ApiProvider> = emptyList(),
    val sessions: List<Session> = emptyList(),
    val activeSessionId: String? = null,
    val globalSkills: List<Skill> = emptyList(),
    val projectSkills: List<Skill> = emptyList(),
    val customCommands: List<CustomCommand> = emptyList(),
    val mcpServers: List<McpServerConfig> = emptyList(),
    val permissionRules: List<PermissionRule> = emptyList(),
    val isGenerating: Boolean = false,
    val liveStreamStatus: String = "",
    val liveStreamTokens: Int = 0,
    val streamStartedAtMs: Long = 0L,
    val lastStreamActivityMs: Long = 0L,
    val fetchingModelsProviderId: String? = null,
    val pendingToolApproval: PendingToolApproval? = null,
    val snackbarMessage: String? = null,
    val lastProviderNotice: String? = null,
) {
    val activeSession: Session?
        get() = sessions.firstOrNull { it.id == activeSessionId }

    val allActiveSkills: List<Skill>
        get() = globalSkills + projectSkills
}

class GGCodeViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val storage = StorageManager(appContext)
    private val apiClient = OpenAiClient()
    private val voiceManager = VoiceManager(appContext)
    val voiceState: StateFlow<VoiceUiState> = voiceManager.voiceState

    private val _uiState = MutableStateFlow(loadInitialState())
    val uiState: StateFlow<GGCodeUiState> = _uiState.asStateFlow()

    val localLlmState: StateFlow<LocalLlmState> = LocalLlmService.serverState

    private var generationJob: Job? = null
    private var approvalDeferred: CompletableDeferred<Boolean>? = null

    private fun loadInitialState(): GGCodeUiState {
        return GGCodeUiState(
            settings = storage.loadSettings(),
            providers = storage.loadProviders(),
            sessions = storage.loadSessions(),
            globalSkills = storage.loadSkills(),
            customCommands = storage.loadCustomCommands(),
            mcpServers = storage.loadMcpServers(),
            permissionRules = storage.loadPermissionRules(),
        )
    }

    // --- Sessions ---

    fun createSession(
        projectName: String,
        projectPath: String,
        copyFromPath: String? = null,
    ): Session {
        val cleanName = projectName.trim().ifBlank { "Untitled Project" }
        val cleanPath = projectPath.trim()
        val state = _uiState.value

        if (!copyFromPath.isNullOrBlank() && cleanPath.isNotBlank()) {
            viewModelScope.launch(Dispatchers.IO) {
                val copyResult = storage.copyProjectDirectory(copyFromPath.trim(), cleanPath)
                copyResult.onSuccess { count ->
                    showMessage("Copied $count files into $cleanName")
                    refreshProjectSkillsForPath(cleanPath)
                }.onFailure { err ->
                    showMessage("Copy failed: ${err.message}")
                }
            }
        } else if (cleanPath.isNotBlank()) {
            runCatching { File(cleanPath).mkdirs() }
        }

        val defaultProvider = pickDefaultProvider(state.providers)
        val defaultModel = defaultProvider?.selectedModel?.ifBlank {
            defaultProvider.models.firstOrNull().orEmpty()
        }

        val newSession = Session(
            id = UUID.randomUUID().toString(),
            projectName = cleanName,
            projectPath = cleanPath,
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis(),
            activeProviderId = defaultProvider?.id,
            activeModelId = defaultModel,
            reasoningEffort = state.settings.defaultReasoningEffort,
            messages = emptyList(),
        )

        val updatedSessions = listOf(newSession) + state.sessions
        storage.saveSessions(updatedSessions)
        _uiState.update {
            it.copy(
                sessions = updatedSessions,
                activeSessionId = newSession.id,
            )
        }
        refreshProjectSkillsForPath(cleanPath)
        return newSession
    }

    fun openSession(sessionId: String) {
        voiceManager.stopSpeaking()
        val target = _uiState.value.sessions.firstOrNull { it.id == sessionId } ?: return
        _uiState.update { it.copy(activeSessionId = sessionId, lastProviderNotice = null) }
        refreshProjectSkillsForPath(target.projectPath)
        LocalSlotCacheManager.restoreSessionAsync(sessionId)
    }

    fun deleteSession(sessionId: String) {
        voiceManager.stopSpeaking()
        LocalSlotCacheManager.deleteSessionCache(sessionId)
        if (_uiState.value.activeSessionId == sessionId) {
            stopGeneration()
        }
        val updated = _uiState.value.sessions.filterNot { it.id == sessionId }
        storage.saveSessions(updated)
        _uiState.update {
            it.copy(
                sessions = updated,
                activeSessionId = if (it.activeSessionId == sessionId) null else it.activeSessionId,
            )
        }
    }

    fun updateSessionModel(sessionId: String, providerId: String, modelId: String) {
        updateSession(sessionId) { session ->
            session.copy(
                activeProviderId = providerId,
                activeModelId = modelId,
                updatedAt = System.currentTimeMillis(),
            )
        }
        val updatedProviders = _uiState.value.providers.map { provider ->
            if (provider.id == providerId) {
                val mergedModels = if (modelId.isNotBlank() && modelId !in provider.models) {
                    listOf(modelId) + provider.models
                } else {
                    provider.models
                }
                provider.copy(selectedModel = modelId, models = mergedModels)
            } else {
                provider
            }
        }
        storage.saveProviders(updatedProviders)
        _uiState.update { it.copy(providers = updatedProviders) }
    }

    fun updateSessionReasoningEffort(sessionId: String, effort: ReasoningEffort) {
        updateSession(sessionId) { it.copy(reasoningEffort = effort) }
    }

    fun updateSessionToolsEnabled(sessionId: String, enabled: Boolean) {
        updateSession(sessionId) { it.copy(toolsDisabled = !enabled) }
    }

    fun updateSessionGitHubMode(sessionId: String, enabled: Boolean) {
        updateSession(sessionId) { it.copy(githubFriendlyMode = enabled) }
    }

    fun clearSessionMessages(sessionId: String) {
        voiceManager.stopSpeaking()
        LocalSlotCacheManager.deleteSessionCache(sessionId)
        updateSession(sessionId) { it.copy(messages = emptyList(), updatedAt = System.currentTimeMillis()) }
        stopGeneration()
        voiceManager.stopSpeaking()
    }

    fun deleteSessionMessage(sessionId: String, messageId: String) {
        voiceManager.stopSpeaking()
        updateSession(sessionId) { session ->
            val updated = session.messages.filterNot { it.id == messageId }
            session.copy(messages = updated, updatedAt = System.currentTimeMillis())
        }
    }

    fun removeAttachmentFromMessage(sessionId: String, messageId: String, attachmentId: String) {
        updateSession(sessionId) { session ->
            val updated = session.messages.map { msg ->
                if (msg.id == messageId) {
                    val remaining = msg.attachments.filterNot { it.id == attachmentId }
                    val updatedContent = if (msg.content.isBlank() && remaining.isEmpty()) {
                        "[Attachment removed]"
                    } else {
                        msg.content
                    }
                    msg.copy(attachments = remaining, content = updatedContent)
                } else {
                    msg
                }
            }
            session.copy(messages = updated, updatedAt = System.currentTimeMillis())
        }
    }

    // --- Chat & Agentic Tool Execution Loop ---

    fun sendMessage(rawInput: String, attachments: List<ChatAttachment> = emptyList()) {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty() && attachments.isEmpty()) return

        val state = _uiState.value
        val session = state.activeSession ?: return

        val processedAttachments = attachments.map { att ->
            if (att.isAppIcon && !att.base64Data.isNullOrBlank() && session.projectPath.isNotBlank()) {
                val savedOk = runCatching {
                    val iconBytes = Base64.decode(att.base64Data, Base64.DEFAULT)
                    val rootDir = File(session.projectPath).apply { mkdirs() }
                    File(rootDir, "ic_launcher.png").writeBytes(iconBytes)
                    listOf("res/drawable", "app/src/main/res/drawable").forEach { rel ->
                        val dir = File(rootDir, rel)
                        if (dir.isDirectory) {
                            File(dir, "ic_launcher.png").writeBytes(iconBytes)
                        }
                    }
                    true
                }.getOrDefault(false)
                if (savedOk) {
                    att.copy(
                        fileName = "ic_launcher.png (192x192)",
                        base64Data = null,
                        textContent = "App Icon (192x192 PNG with transparency) auto-converted and saved to workspace root as: ic_launcher.png",
                    )
                } else {
                    att
                }
            } else {
                att
            }
        }
        if (state.isGenerating) {
            showMessage("Wait for the current response or tap Stop first.")
            return
        }

        val expandedPrompt = if (trimmed.isNotEmpty()) {
            expandCustomCommand(trimmed, state.customCommands)
        } else {
            ""
        }
        val userMessage = ChatMessage(
            role = MessageRole.USER,
            content = expandedPrompt,
            attachments = processedAttachments,
            timestamp = System.currentTimeMillis(),
        )

        appendMessage(session.id, userMessage)
        runAgentLoop(session.id)
    }

    fun saveSingleFileToWorkspace(relativePath: String, content: String) {
        val projectPath = _uiState.value.activeSession?.projectPath.orEmpty().trim()
        if (projectPath.isBlank()) {
            showMessage("No project folder selected.")
            return
        }
        val cleanRel = relativePath.trim().trimStart('/')
        if (cleanRel.isEmpty() || cleanRel.contains("..")) {
            showMessage("Invalid file path: $relativePath")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val targetFile = File(projectPath, cleanRel)
                targetFile.parentFile?.mkdirs()
                targetFile.writeText(content, Charsets.UTF_8)
            }.onSuccess {
                showMessage("Saved $cleanRel")
            }.onFailure { err ->
                showMessage("Save failed: ${err.message}")
            }
        }
    }

    fun saveMultipleFilesToWorkspace(files: List<Pair<String, String>>) {
        val projectPath = _uiState.value.activeSession?.projectPath.orEmpty().trim()
        if (projectPath.isBlank() || files.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            var savedCount = 0
            files.forEach { (relPath, content) ->
                val cleanRel = relPath.trim().trimStart('/')
                if (cleanRel.isNotEmpty() && !cleanRel.contains("..")) {
                    runCatching {
                        val targetFile = File(projectPath, cleanRel)
                        targetFile.parentFile?.mkdirs()
                        targetFile.writeText(content, Charsets.UTF_8)
                        savedCount++
                    }
                }
            }
            showMessage("Saved $savedCount files to project folder!")
        }
    }

    private fun expandCustomCommand(
        input: String,
        commands: List<CustomCommand>,
    ): String {
        if (!input.startsWith("/")) return input
        val parts = input.split(" ", limit = 2)
        val trigger = parts[0]
        val extraArgs = parts.getOrNull(1)?.trim().orEmpty()
        val matched = commands.firstOrNull { it.trigger.equals(trigger, ignoreCase = true) }
            ?: return input
        return if (extraArgs.isEmpty()) {
            matched.promptTemplate
        } else {
            "${matched.promptTemplate}\n\nAdditional context: $extraArgs"
        }
    }

    private fun runAgentLoop(sessionId: String) {
        generationJob?.cancel()
        generationJob = viewModelScope.launch {
            _uiState.update { it.copy(isGenerating = true, lastProviderNotice = null) }

            try {
                val initSnapshot = _uiState.value
                val initSession = initSnapshot.sessions.firstOrNull { it.id == sessionId }
                val initProvider = initSession?.let { resolveSessionProvider(it, initSnapshot.providers) }
                val maxTurns = if (initProvider?.isLocalOffline == true) {
                    MAX_OFFLINE_AGENT_TURNS
                } else {
                    MAX_ONLINE_AGENT_TURNS
                }
                var finishedNaturally = false
                var readOnlyStreak = 0
                var consecutiveRepeatTurns = 0
                for (turn in 0 until maxTurns) {
                    val snapshot = _uiState.value
                    val currentSession = snapshot.sessions.firstOrNull { it.id == sessionId } ?: break

                    val primaryProvider = resolveSessionProvider(currentSession, snapshot.providers)
                    if (primaryProvider == null) {
                        appendMessage(
                            sessionId,
                            ChatMessage(
                                role = MessageRole.ASSISTANT,
                                content = "No AI provider is enabled. Open Settings to configure an OpenAI-compatible API key or start the Offline Local (Qwen) engine.",
                                isError = true,
                            ),
                        )
                        finishedNaturally = true
                        break
                    }

                    val requestedModel = currentSession.activeModelId
                        ?.takeIf { it.isNotBlank() }
                        ?: primaryProvider.selectedModel.ifBlank {
                            primaryProvider.models.firstOrNull().orEmpty()
                        }

                    val assistantId = UUID.randomUUID().toString()
                    val placeholder = ChatMessage(
                        id = assistantId,
                        role = MessageRole.ASSISTANT,
                        content = "",
                        thinking = "",
                        providerName = primaryProvider.name,
                        modelId = requestedModel,
                        isStreaming = true,
                    )

                    val conversationHistory = currentSession.messages
                    appendMessage(sessionId, placeholder)

                    val contentBuf = StringBuilder()
                    val thinkingBuf = StringBuilder()
                var toolCallChars = 0
                    var receivedToolCalls: List<AgentToolCall> = emptyList()
                    var usedProviderName = primaryProvider.name
                    var usedModelId = requestedModel
                    var reportedPromptTokens = 0
                    var reportedCompletionTokens = 0
                    val turnStartMs = System.currentTimeMillis()
                    val estPromptTokens = (
                        conversationHistory.sumOf { m ->
                            m.content.length + m.thinking.length + m.attachments.sumOf { it.textContent?.length ?: 0 } + 64
                        } / 4
                    ).coerceAtLeast(12)
                    _uiState.update {
                        it.copy(
                            liveStreamStatus = "Connecting to $requestedModel...",
                            liveStreamTokens = 0,
                            streamStartedAtMs = turnStartMs,
                            lastStreamActivityMs = turnStartMs,
                        )
                    }

                    apiClient.streamChatWithFallback(
                        primaryProvider = primaryProvider,
                        requestedModelId = requestedModel,
                        allProviders = snapshot.providers,
                        autoFallbackEnabled = snapshot.settings.autoFallbackEnabled,
                        localServerLive = localLlmState.value.status == LlmServerStatus.LIVE,
                        projectName = currentSession.projectName,
                        projectPath = currentSession.projectPath,
                        messages = conversationHistory,
                        activeSkills = snapshot.allActiveSkills,
                        activeMcpServers = snapshot.mcpServers,
                        reasoningEffort = currentSession.reasoningEffort,
                        toolsEnabled = !currentSession.toolsDisabled,
                        githubFriendlyMode = currentSession.githubFriendlyMode,
                    ).collect { event ->
                        when (event) {
                            is StreamEvent.ProviderSelected -> {
                                usedProviderName = event.provider.name
                                usedModelId = event.modelId
                                _uiState.update {
                                    it.copy(
                                        lastProviderNotice = event.fallbackNotice ?: it.lastProviderNotice,
                                        liveStreamStatus = "Connected · Waiting for first token...",
                                        lastStreamActivityMs = System.currentTimeMillis(),
                                    )
                                }
                                updateMessage(sessionId, assistantId) { msg ->
                                    msg.copy(providerName = usedProviderName, modelId = usedModelId)
                                }
                            }
                            is StreamEvent.ToolCallDelta -> {
                                toolCallChars += event.deltaChars
                                val liveTok = ((thinkingBuf.length + contentBuf.length + toolCallChars) / 3.6).toInt().coerceAtLeast(1)
                                val label = if (event.toolName.isNotBlank()) {
                                    "Writing tool: ${event.toolName}..."
                                } else {
                                    "Preparing tool call..."
                                }
                                _uiState.update {
                                    it.copy(
                                        liveStreamStatus = label,
                                        liveStreamTokens = liveTok,
                                        lastStreamActivityMs = System.currentTimeMillis(),
                                    )
                                }
                            }
                            is StreamEvent.ThinkingDelta -> {
                                thinkingBuf.append(event.text)
                                val currentThinking = thinkingBuf.toString()
                                val liveTok = ((thinkingBuf.length + contentBuf.length + toolCallChars) / 3.6).toInt().coerceAtLeast(1)
                                _uiState.update {
                                    it.copy(
                                        liveStreamStatus = "Thinking / Reasoning...",
                                        liveStreamTokens = liveTok,
                                        lastStreamActivityMs = System.currentTimeMillis(),
                                    )
                                }
                                updateMessage(sessionId, assistantId) { msg ->
                                    msg.copy(thinking = currentThinking)
                                }
                            }
                            is StreamEvent.ContentDelta -> {
                                contentBuf.append(event.text)
                                val currentContent = contentBuf.toString()
                                val liveTok = ((thinkingBuf.length + contentBuf.length + toolCallChars) / 3.6).toInt().coerceAtLeast(1)
                                _uiState.update {
                                    it.copy(
                                        liveStreamStatus = "Writing Code / Response...",
                                        liveStreamTokens = liveTok,
                                        lastStreamActivityMs = System.currentTimeMillis(),
                                    )
                                }
                                updateMessage(sessionId, assistantId) { msg ->
                                    msg.copy(content = currentContent)
                                }
                            }
                            is StreamEvent.ToolCallsReady -> {
                                receivedToolCalls = event.toolCalls
                                val toolNames = receivedToolCalls.joinToString(", ") { it.name }
                                _uiState.update {
                                    it.copy(
                                        liveStreamStatus = "Preparing tool: $toolNames",
                                        lastStreamActivityMs = System.currentTimeMillis(),
                                    )
                                }
                                updateMessage(sessionId, assistantId) { msg ->
                                    msg.copy(toolCalls = receivedToolCalls)
                                }
                            }
                            is StreamEvent.UsageReported -> {
                                if (event.promptTokens > 0) reportedPromptTokens = event.promptTokens
                                if (event.completionTokens > 0) reportedCompletionTokens = event.completionTokens
                            }
                            StreamEvent.Completed -> {
                                val finalInTok = if (reportedPromptTokens > 0) reportedPromptTokens else estPromptTokens
                                val estOut = ((thinkingBuf.length + contentBuf.length + toolCallChars) / 3.6).toInt()
                                val finalOutTok = if (reportedCompletionTokens > 0) reportedCompletionTokens else estOut.coerceAtLeast(1)
                                updateSession(sessionId) { sess ->
                                    sess.copy(
                                        totalInputTokens = sess.totalInputTokens + finalInTok,
                                        totalOutputTokens = sess.totalOutputTokens + finalOutTok,
                                    )
                                }
                                val updatedSettings = _uiState.value.settings.copy(
                                    lifetimeTokens = _uiState.value.settings.lifetimeTokens + finalInTok + finalOutTok,
                                )
                                storage.saveSettings(updatedSettings)
                                _uiState.update {
                                    it.copy(
                                        settings = updatedSettings,
                                        liveStreamStatus = "",
                                        liveStreamTokens = 0,
                                        lastStreamActivityMs = System.currentTimeMillis(),
                                    )
                                }
                                updateMessage(sessionId, assistantId) { msg ->
                                    msg.copy(
                                        content = contentBuf.toString(),
                                        thinking = thinkingBuf.toString(),
                                        toolCalls = receivedToolCalls,
                                        providerName = usedProviderName,
                                        modelId = usedModelId,
                                        isStreaming = false,
                                    )
                                }
                            }
                        }
                    }

                    if (receivedToolCalls.isEmpty()) {
                        finishedNaturally = true
                        break
                    }

                    val processedCalls = mutableListOf<AgentToolCall>()
                    var repeatedCallCount = 0
                    val hasWriteOrBuild = receivedToolCalls.any { call ->
                        call.name == AgentFileTools.TOOL_WRITE_FILE ||
                            call.name == AgentFileTools.TOOL_PATCH_FILE ||
                            (call.name == AgentFileTools.TOOL_RUN_TERMUX &&
                                Regex("""(?i)(apktool\s+b|apksigner|zipalign|keytool|gradlew|kotlinc|javac|d8\b|aapt2\b|build\.sh|newapp\.sh|apkbuild\.sh|check_apk|python3\b|bash\s+|sh\s+|git\s+(?:init|add|commit|push)|sed\s+-i|tee\s|cat\s*<<)""")
                                    .containsMatchIn(call.argumentsJson))
                    }
                    readOnlyStreak = if (hasWriteOrBuild) 0 else readOnlyStreak + 1
                    for ((callIndex, toolCall) in receivedToolCalls.withIndex()) {
                        val latestState = _uiState.value
                        val latestSession = latestState.sessions.firstOrNull { it.id == sessionId } ?: break
                        val permission = AgentFileTools.evaluatePermission(
                            toolName = toolCall.name,
                            targetPath = toolCall.targetPath,
                            autoApproveAll = latestState.settings.autoApproveAllPermissions,
                            rules = latestState.permissionRules,
                        )

                        val approved = when (permission) {
                            PermissionAction.ALLOW -> true
                            PermissionAction.DENY -> false
                            PermissionAction.ASK -> awaitUserToolApproval(
                                sessionId = sessionId,
                                messageId = assistantId,
                                toolCall = toolCall,
                            )
                        }

                        val finalCall = if (!approved) {
                            toolCall.copy(
                                status = ToolCallStatus.DENIED,
                                resultOutput = if (permission == PermissionAction.DENY) {
                                    "Blocked by permission rule."
                                } else {
                                    "Denied by user."
                                },
                            )
                        } else {
                            val recentAssistantMsgs = latestSession.messages
                                .filter { it.role == MessageRole.ASSISTANT && it.id != assistantId }
                                .takeLast(6)
                            val lastEditIdx = recentAssistantMsgs.indexOfLast { msg ->
                                msg.toolCalls.any { tc ->
                                    tc.name == AgentFileTools.TOOL_WRITE_FILE ||
                                        tc.name == AgentFileTools.TOOL_PATCH_FILE ||
                                        (tc.name == AgentFileTools.TOOL_RUN_TERMUX &&
                                            Regex("""(?i)(sed\s+-i|tee\s|cat\s*<<|write_text|writeText|open\([^)]*['"]w)""")
                                                .containsMatchIn(tc.argumentsJson))
                                }
                            }
                            val sinceLastEdit = if (lastEditIdx >= 0) {
                                recentAssistantMsgs.drop(lastEditIdx + 1)
                            } else {
                                recentAssistantMsgs
                            }
                            val prevSignatures = sinceLastEdit
                                .flatMap { it.toolCalls }
                                .map { "${it.name}::${it.argumentsJson.trim()}" }
                                .toSet()
                            val currentSig = "${toolCall.name}::${toolCall.argumentsJson.trim()}"

                            val sameFileReadCount = if (toolCall.name == AgentFileTools.TOOL_READ_FILE && toolCall.targetPath.isNotBlank()) {
                                sinceLastEdit.flatMap { it.toolCalls }.count {
                                    it.name == AgentFileTools.TOOL_READ_FILE &&
                                        it.targetPath == toolCall.targetPath &&
                                        it.status == ToolCallStatus.EXECUTED
                                }
                            } else 0
                            val forceRefreshRead = toolCall.name == AgentFileTools.TOOL_READ_FILE &&
                                toolCall.argumentsJson.contains("\"force_refresh\"") &&
                                toolCall.argumentsJson.contains("true")
                            val hasLineRange = toolCall.name == AgentFileTools.TOOL_READ_FILE &&
                                toolCall.argumentsJson.contains("\"start_line\"")
                            val hitReadLoop = toolCall.name == AgentFileTools.TOOL_READ_FILE &&
                                !forceRefreshRead &&
                                ((!hasLineRange && sameFileReadCount >= 2) || sameFileReadCount >= 5)

                            if (currentSig in prevSignatures) {
                                repeatedCallCount++
                                toolCall.copy(
                                    status = ToolCallStatus.FAILED,
                                    resultOutput = "Loop guard: You already ran this exact ${toolCall.name} call with identical arguments. Do NOT repeat it — apply your edit with patch_file/write_file, run build/verify, or finish.",
                                )
                            } else if (hitReadLoop) {
                                toolCall.copy(
                                    status = ToolCallStatus.FAILED,
                                    resultOutput = "[GG CODE READ-LOOP BREAKER]: You already called read_file on '${toolCall.targetPath}' $sameFileReadCount times without editing it. STOP re-reading — use file_outline/search_in_files if you need a symbol location, or apply patch_file/write_file NOW.",
                                )
                            } else {
                                updateMessage(sessionId, assistantId) { msg ->
                                    msg.copy(
                                        toolCalls = msg.toolCalls.map { existing ->
                                            if (existing.id == toolCall.id) {
                                                existing.copy(status = ToolCallStatus.APPROVED)
                                            } else {
                                                existing
                                            }
                                        },
                                    )
                                }

                                val sessionCacheKey = "${sessionId}_${latestSession.messages.firstOrNull()?.id ?: "new"}"
                                val apkSkillActive = latestState.allActiveSkills.hasApkOrReaSkillEnabled()
                                val execResult = withContext(Dispatchers.IO) {
                                    AgentFileTools.executeTool(
                                        projectRoot = latestSession.projectPath,
                                        toolName = toolCall.name,
                                        argumentsJson = toolCall.argumentsJson,
                                        context = getApplication<Application>(),
                                        sessionKey = sessionCacheKey,
                                        apkSkillEnabled = apkSkillActive,
                                        onProgress = { liveOut ->
                                            _uiState.update {
                                                it.copy(
                                                    liveStreamStatus = "Running ${toolCall.name}...",
                                                    lastStreamActivityMs = System.currentTimeMillis(),
                                                )
                                            }
                                            val compactOut = liveOut.takeLast(2500)
                                            updateMessage(sessionId, assistantId) { msg ->
                                                msg.copy(
                                                    toolCalls = msg.toolCalls.map { existing ->
                                                        if (existing.id == toolCall.id) {
                                                            existing.copy(
                                                                status = ToolCallStatus.APPROVED,
                                                                resultOutput = compactOut,
                                                            )
                                                        } else {
                                                            existing
                                                        }
                                                    },
                                                )
                                            }
                                        },
                                    )
                                }
                                if (execResult.isSuccess) {
                                    val outText = execResult.getOrDefault("Done.")
                                    val nonZeroExit = toolCall.name == AgentFileTools.TOOL_RUN_TERMUX &&
                                        outText.startsWith("Exit code:") &&
                                        !outText.startsWith("Exit code: 0")
                                    toolCall.copy(
                                        status = if (nonZeroExit) ToolCallStatus.FAILED else ToolCallStatus.EXECUTED,
                                        resultOutput = outText,
                                    )
                                } else {
                                    toolCall.copy(
                                        status = ToolCallStatus.FAILED,
                                        resultOutput = "Tool error: ${execResult.exceptionOrNull()?.message}",
                                    )
                                }
                            }
                        }

                        processedCalls.add(finalCall)

                        updateMessage(sessionId, assistantId) { msg ->
                            val updatedList = msg.toolCalls.map { existing ->
                                if (existing.id == finalCall.id) finalCall else existing
                            }
                            msg.copy(toolCalls = updatedList)
                        }

                        val sameErrorBreaker = if (finalCall.status == ToolCallStatus.FAILED && finalCall.resultOutput.isNotBlank()) {
                            val errLines = finalCall.resultOutput
                                .lineSequence()
                                .map { it.trim() }
                                .filter { line ->
                                    line.isNotBlank() &&
                                        !line.startsWith("Exit code:", ignoreCase = true) &&
                                        !line.startsWith("Command:", ignoreCase = true) &&
                                        !line.startsWith("STDOUT:", ignoreCase = true) &&
                                        !line.startsWith("STDERR:", ignoreCase = true)
                                }
                                .toList()
                            val primaryErr = errLines.firstOrNull { line ->
                                line.contains("error:", ignoreCase = true) ||
                                    line.contains("Exception") ||
                                    line.contains("not found", ignoreCase = true) ||
                                    line.startsWith("Tool error:", ignoreCase = true) ||
                                    line.startsWith("Security block:", ignoreCase = true) ||
                                    line.contains("FAILED")
                            }.orEmpty().take(110)
                            val symbolLine = errLines.firstOrNull { line ->
                                line.startsWith("symbol:", ignoreCase = true) ||
                                    line.startsWith("cannot find symbol", ignoreCase = true) ||
                                    line.startsWith("Caused by:", ignoreCase = true)
                            }.orEmpty().take(80)
                            val currentErrSig = if (symbolLine.isNotBlank() && symbolLine != primaryErr) {
                                "$primaryErr | $symbolLine"
                            } else {
                                primaryErr
                            }
                            val repeatCount = if (primaryErr.length >= 16) {
                                latestSession.messages
                                    .filter { it.role == MessageRole.TOOL && it.toolName == finalCall.name }
                                    .takeLast(4)
                                    .count { prev ->
                                        prev.content.contains(primaryErr) &&
                                            (symbolLine.isBlank() || prev.content.contains(symbolLine))
                                    }
                            } else 0
                            if (repeatCount >= 2) {
                                "\n\n[GG CODE CIRCUIT-BREAKER]: The exact same specific error ('$currentErrSig') has now failed ${repeatCount + 1} times. STOP repeating the same fix. State the root cause in 1-2 lines and apply a DIFFERENT approach."
                            } else ""
                        } else ""

                        val stallNudge = buildString {
                            append(sameErrorBreaker)
                            if (readOnlyStreak >= 5 && callIndex == receivedToolCalls.lastIndex) {
                                if (latestState.allActiveSkills.hasApkOrReaSkillEnabled()) {
                                    append("\n\n[GG CODE ANTI-STALL]: You have spent $readOnlyStreak consecutive turns only reading/scanning without editing or building. STOP inspecting and run the patch, compile, and sign steps NOW.")
                                } else {
                                    append("\n\n[GG CODE ANTI-STALL]: You have spent $readOnlyStreak consecutive turns only reading/scanning without making edits. STOP inspecting and apply the required code changes or finish your answer NOW.")
                                }
                            }
                        }
                        appendMessage(
                            sessionId,
                            ChatMessage(
                                role = MessageRole.TOOL,
                                content = finalCall.resultOutput + stallNudge,
                                toolCallId = finalCall.id,
                                toolName = finalCall.name,
                                timestamp = System.currentTimeMillis(),
                            ),
                        )
                    }
                    if (repeatedCallCount > 0 && repeatedCallCount == receivedToolCalls.size) {
                        consecutiveRepeatTurns++
                        if (consecutiveRepeatTurns >= 2) {
                            appendMessage(
                                sessionId,
                                ChatMessage(
                                    role = MessageRole.ASSISTANT,
                                    content = "Stopped automatic loop because the same tool call repeated twice in a row. Review the latest tool output above or send a follow-up instruction.",
                                    timestamp = System.currentTimeMillis(),
                                ),
                            )
                            finishedNaturally = true
                            break
                        }
                    } else {
                        consecutiveRepeatTurns = 0
                    }
                }
                if (!finishedNaturally) {
                    appendMessage(
                        sessionId,
                        ChatMessage(
                            role = MessageRole.ASSISTANT,
                            content = "Reached the automatic step limit ($maxTurns steps). Send \"continue\" to finish the remaining steps.",
                            timestamp = System.currentTimeMillis(),
                        ),
                    )
                }
            } catch (_: CancellationException) {
                finalizeAnyStreamingMessages(sessionId)
            } catch (e: Exception) {
                finalizeAnyStreamingMessages(sessionId)
                appendMessage(
                    sessionId,
                    ChatMessage(
                        role = MessageRole.ASSISTANT,
                        content = "Request failed: ${e.message ?: "Unknown error"}",
                        isError = true,
                        timestamp = System.currentTimeMillis(),
                    ),
                )
            } finally {
                approvalDeferred?.cancel()
                approvalDeferred = null
                _uiState.update {
                    it.copy(
                        isGenerating = false,
                        liveStreamStatus = "",
                        liveStreamTokens = 0,
                        streamStartedAtMs = 0L,
                        lastStreamActivityMs = 0L,
                        pendingToolApproval = null,
                    )
                }
            }
        }
    }

    private suspend fun awaitUserToolApproval(
        sessionId: String,
        messageId: String,
        toolCall: AgentToolCall,
    ): Boolean {
        val deferred = CompletableDeferred<Boolean>()
        approvalDeferred = deferred
        _uiState.update {
            it.copy(
                pendingToolApproval = PendingToolApproval(
                    sessionId = sessionId,
                    messageId = messageId,
                    toolCall = toolCall,
                ),
            )
        }
        return try {
            deferred.await()
        } finally {
            _uiState.update { it.copy(pendingToolApproval = null) }
            approvalDeferred = null
        }
    }

    fun approvePendingTool(rememberAllowRule: Boolean = false) {
        val pending = _uiState.value.pendingToolApproval
        if (rememberAllowRule && pending != null && !pending.toolCall.targetPath.startsWith("[DANGER]")) {
            val cleanPattern = if (pending.toolCall.name == AgentFileTools.TOOL_RUN_TERMUX) {
                "*"
            } else {
                pending.toolCall.targetPath.ifBlank { "*" }
            }
            addOrUpdatePermissionRule(
                PermissionRule(
                    toolName = pending.toolCall.name,
                    pathPattern = cleanPattern,
                    action = PermissionAction.ALLOW,
                    enabled = true,
                ),
            )
        }
        approvalDeferred?.complete(true)
    }

    fun denyPendingTool() {
        approvalDeferred?.complete(false)
    }

    fun stopGeneration() {
        approvalDeferred?.complete(false)
        generationJob?.cancel()
        generationJob = null
        _uiState.value.activeSessionId?.let { finalizeAnyStreamingMessages(it) }
        _uiState.update { it.copy(isGenerating = false,
                        liveStreamStatus = "",
                        liveStreamTokens = 0,
                        streamStartedAtMs = 0L,
                        lastStreamActivityMs = 0L, pendingToolApproval = null) }
                _uiState.value.activeSessionId?.let { sid -> speakLatestAssistantMessage(sid); LocalSlotCacheManager.saveSessionAsync(sid) }
    }

    // --- Providers & Model Fetching ---

    fun addOrUpdateProvider(provider: ApiProvider) {
        val current = _uiState.value.providers
        val exists = current.any { it.id == provider.id }
        val updated = if (exists) {
            current.map { if (it.id == provider.id) provider else it }
        } else {
            val nextPriority = (current.filter { !it.isLocalOffline }.maxOfOrNull { it.priorityOrder } ?: -1) + 1
            current + provider.copy(priorityOrder = nextPriority)
        }.sortedBy { it.priorityOrder }

        storage.saveProviders(updated)
        _uiState.update { it.copy(providers = storage.loadProviders()) }
        showMessage("Saved provider: ${provider.name}")
    }

    fun deleteProvider(providerId: String) {
        if (providerId == DefaultData.OFFLINE_PROVIDER_ID) {
            showMessage("Built-in Offline Local provider cannot be deleted.")
            return
        }
        val updated = _uiState.value.providers.filterNot { it.id == providerId }
        storage.saveProviders(updated)
        _uiState.update { it.copy(providers = storage.loadProviders()) }
    }

    fun toggleProviderEnabled(providerId: String, enabled: Boolean) {
        val updated = _uiState.value.providers.map {
            if (it.id == providerId) it.copy(enabled = enabled) else it
        }
        storage.saveProviders(updated)
        _uiState.update { it.copy(providers = storage.loadProviders()) }
    }

    fun moveProviderPriority(providerId: String, moveUp: Boolean) {
        val sorted = _uiState.value.providers.sortedBy { it.priorityOrder }.toMutableList()
        val index = sorted.indexOfFirst { it.id == providerId }
        if (index < 0) return
        val targetIndex = if (moveUp) index - 1 else index + 1
        if (targetIndex !in sorted.indices) return

        val item = sorted.removeAt(index)
        sorted.add(targetIndex, item)
        val reindexed = sorted.mapIndexed { idx, provider -> provider.copy(priorityOrder = idx) }
        storage.saveProviders(reindexed)
        _uiState.update { it.copy(providers = storage.loadProviders()) }
    }

    fun fetchModelsForProvider(providerId: String) {
        val provider = _uiState.value.providers.firstOrNull { it.id == providerId } ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(fetchingModelsProviderId = providerId) }
            val result = apiClient.fetchModels(provider)
            result.onSuccess { fetchedModels ->
                val updated = _uiState.value.providers.map { p ->
                    if (p.id == providerId) {
                        val keptModel = p.selectedModel.takeIf { it in fetchedModels }
                            ?: fetchedModels.firstOrNull().orEmpty()
                        p.copy(models = fetchedModels, selectedModel = keptModel, lastError = null)
                    } else {
                        p
                    }
                }
                storage.saveProviders(updated)
                _uiState.update {
                    it.copy(
                        providers = storage.loadProviders(),
                        fetchingModelsProviderId = null,
                    )
                }
                showMessage("Fetched ${fetchedModels.size} models from ${provider.name}")
            }.onFailure { err ->
                val updated = _uiState.value.providers.map { p ->
                    if (p.id == providerId) p.copy(lastError = err.message) else p
                }
                storage.saveProviders(updated)
                _uiState.update {
                    it.copy(
                        providers = storage.loadProviders(),
                        fetchingModelsProviderId = null,
                    )
                }
                showMessage(err.message ?: "Failed to fetch models.")
            }
        }
    }

    // --- Offline Local LLM Engine ---

    fun isNativeLlamaBinaryInstalled(): Boolean = LocalLlmService.isBinaryInstalled(appContext)

    fun selectLocalModelPath(path: String, displayName: String? = null) {
        val cleanPath = path.trim()
        val resolvedName = displayName?.takeIf { it.isNotBlank() }
            ?: File(cleanPath).name.ifBlank { "local-model.gguf" }

        updateSettings { current ->
            current.copy(
                localEngineConfig = current.localEngineConfig.copy(
                    modelPath = cleanPath,
                    modelDisplayName = resolvedName,
                ),
            )
        }

        val updatedProviders = _uiState.value.providers.map { p ->
            if (p.isLocalOffline) {
                p.copy(
                    models = listOf(resolvedName),
                    selectedModel = resolvedName,
                )
            } else {
                p
            }
        }
        storage.saveProviders(updatedProviders)
        _uiState.update { it.copy(providers = storage.loadProviders()) }
    }

    fun selectLocalModelUri(uri: Uri) {
        val (resolvedPath, displayName) = storage.resolveDocumentUriToPath(uri)
        if (!resolvedPath.isNullOrBlank()) {
            selectLocalModelPath(resolvedPath, displayName)
            showMessage("Selected model: $displayName")
        } else {
            showMessage("Selected $displayName — if path couldn't be resolved automatically, paste the full /storage/emulated/0/... path.")
        }
    }

    fun updateLocalEngineParams(
        port: Int,
        contextSize: Int,
        threads: Int,
        useVulkanGpu: Boolean = _uiState.value.settings.localEngineConfig.useVulkanGpu,
        gpuLayers: Int = _uiState.value.settings.localEngineConfig.gpuLayers,
    ) {
        val safePort = port.coerceIn(1024, 65535)
        val safeCtx = contextSize.coerceIn(512, 131072)
        val safeThreads = threads.coerceIn(1, 32)
        val safeGpuLayers = gpuLayers.coerceIn(0, 999)
        updateSettings { current ->
            current.copy(
                localEngineConfig = current.localEngineConfig.copy(
                    port = safePort,
                    contextSize = safeCtx,
                    threads = safeThreads,
                    useVulkanGpu = useVulkanGpu,
                    gpuLayers = safeGpuLayers,
                ),
            )
        }
        storage.saveProviders(_uiState.value.providers)
        _uiState.update { it.copy(providers = storage.loadProviders()) }
    }

    fun startLocalLlmServer() {
        val cfg = _uiState.value.settings.localEngineConfig
        if (cfg.modelPath.isBlank()) {
            showMessage("Select a .gguf model file first.")
            return
        }
        LocalLlmService.startServer(
            context = appContext,
            modelPath = cfg.modelPath,
            port = cfg.port,
            contextSize = cfg.contextSize,
            threads = cfg.threads,
            useVulkanGpu = cfg.useVulkanGpu,
            gpuLayers = cfg.gpuLayers,
        )
    }

    fun stopLocalLlmServer() {
        LocalLlmService.stopServer(appContext)
    }

    // --- Skills, Custom Commands, MCP Servers, Permission Rules ---

    fun refreshProjectSkills() {
        val path = _uiState.value.activeSession?.projectPath.orEmpty()
        refreshProjectSkillsForPath(path)
    }

    private fun refreshProjectSkillsForPath(projectPath: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val detected = storage.scanProjectSkills(projectPath)
            _uiState.update { it.copy(projectSkills = detected) }
        }
    }

    fun addOrUpdateSkill(skill: Skill) {
        val current = _uiState.value.globalSkills
        val updated = if (current.any { it.id == skill.id }) {
            current.map { if (it.id == skill.id) skill.copy(isProjectDetected = false) else it }
        } else {
            current + skill.copy(isProjectDetected = false)
        }
        storage.saveSkills(updated)
        _uiState.update { it.copy(globalSkills = updated) }
    }

    fun deleteSkill(skillId: String) {
        val updated = _uiState.value.globalSkills.filterNot { it.id == skillId }
        storage.saveSkills(updated)
        _uiState.update { it.copy(globalSkills = updated) }
    }

    fun toggleSkill(skillId: String, enabled: Boolean) {
        val inGlobal = _uiState.value.globalSkills.any { it.id == skillId }
        if (inGlobal) {
            val updated = _uiState.value.globalSkills.map {
                if (it.id == skillId) it.copy(enabled = enabled) else it
            }
            storage.saveSkills(updated)
            _uiState.update { it.copy(globalSkills = updated) }
        } else {
            val updatedProject = _uiState.value.projectSkills.map {
                if (it.id == skillId) it.copy(enabled = enabled) else it
            }
            _uiState.update { it.copy(projectSkills = updatedProject) }
        }
    }

    fun addOrUpdateCustomCommand(command: CustomCommand) {
        val normalizedTrigger = command.trigger.trim().let {
            if (it.startsWith("/")) it else "/$it"
        }
        val clean = command.copy(trigger = normalizedTrigger)
        val current = _uiState.value.customCommands
        val updated = if (current.any { it.id == clean.id }) {
            current.map { if (it.id == clean.id) clean else it }
        } else {
            current + clean
        }
        storage.saveCustomCommands(updated)
        _uiState.update { it.copy(customCommands = updated) }
    }

    fun deleteCustomCommand(commandId: String) {
        val updated = _uiState.value.customCommands.filterNot { it.id == commandId }
        storage.saveCustomCommands(updated)
        _uiState.update { it.copy(customCommands = updated) }
    }

    fun addOrUpdateMcpServer(server: McpServerConfig) {
        val current = _uiState.value.mcpServers
        val updated = if (current.any { it.id == server.id }) {
            current.map { if (it.id == server.id) server else it }
        } else {
            current + server
        }
        storage.saveMcpServers(updated)
        _uiState.update { it.copy(mcpServers = updated) }
    }

    fun deleteMcpServer(serverId: String) {
        val updated = _uiState.value.mcpServers.filterNot { it.id == serverId }
        storage.saveMcpServers(updated)
        _uiState.update { it.copy(mcpServers = updated) }
    }

    fun toggleMcpServer(serverId: String, enabled: Boolean) {
        val updated = _uiState.value.mcpServers.map {
            if (it.id == serverId) it.copy(enabled = enabled) else it
        }
        storage.saveMcpServers(updated)
        _uiState.update { it.copy(mcpServers = updated) }
    }

    fun addOrUpdatePermissionRule(rule: PermissionRule) {
        val current = _uiState.value.permissionRules
        val normTool = rule.toolName.trim()
        val normPath = rule.pathPattern.trim().ifBlank { "*" }
        val normalized = rule.copy(toolName = normTool, pathPattern = normPath)
        val matchIdx = current.indexOfFirst {
            it.id == normalized.id ||
                (it.toolName.equals(normTool, ignoreCase = true) && it.pathPattern.trim() == normPath)
        }
        val updated = if (matchIdx >= 0) {
            current.mapIndexed { idx, existing ->
                if (idx == matchIdx) normalized.copy(id = existing.id) else existing
            }
        } else {
            current + normalized
        }
        storage.savePermissionRules(updated)
        _uiState.update { it.copy(permissionRules = updated) }
    }

    fun clearExtraPermissionRules() {
        val current = _uiState.value.permissionRules
        val updated = DefaultData.defaultPermissionRules().map { def ->
            val existing = current.firstOrNull {
                it.id == def.id ||
                    (it.toolName.equals(def.toolName, ignoreCase = true) && it.pathPattern.trim() == def.pathPattern.trim())
            }
            if (existing != null) def.copy(enabled = existing.enabled, action = existing.action) else def
        }
        storage.savePermissionRules(updated)
        _uiState.update { it.copy(permissionRules = updated) }
    }

    fun resetDefaultPermissionRules() {
        val updated = DefaultData.defaultPermissionRules()
        storage.savePermissionRules(updated)
        _uiState.update { it.copy(permissionRules = updated) }
    }

    fun deletePermissionRule(ruleId: String) {
        val updated = _uiState.value.permissionRules.filterNot { it.id == ruleId }
        storage.savePermissionRules(updated)
        _uiState.update { it.copy(permissionRules = updated) }
    }

    fun togglePermissionRule(ruleId: String, enabled: Boolean) {
        val updated = _uiState.value.permissionRules.map {
            if (it.id == ruleId) it.copy(enabled = enabled) else it
        }
        storage.savePermissionRules(updated)
        _uiState.update { it.copy(permissionRules = updated) }
    }

    // --- Settings & JSON Backup ---

    fun updateThemeMode(mode: ThemeMode) {
        updateSettings { it.copy(themeMode = mode) }
    }

    fun updateDynamicColor(enabled: Boolean) {
        updateSettings { it.copy(dynamicColor = enabled) }
    }

    fun updateAutoApproveAll(enabled: Boolean) {
        updateSettings { it.copy(autoApproveAllPermissions = enabled) }
    }

    fun updateAutoFallback(enabled: Boolean) {
        updateSettings { it.copy(autoFallbackEnabled = enabled) }
    }

    fun exportBackupToUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            storage.exportBackupToUri(uri)
                .onSuccess { showMessage("Exported GG Code JSON backup.") }
                .onFailure { showMessage("Export failed: ${it.message}") }
        }
    }

    fun importBackupFromUri(uri: Uri, mergeExisting: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            storage.importBackupFromUri(uri, mergeExisting)
                .onSuccess {
                    _uiState.update { state ->
                        state.copy(
                            settings = storage.loadSettings(),
                            providers = storage.loadProviders(),
                            globalSkills = storage.loadSkills(),
                            customCommands = storage.loadCustomCommands(),
                            mcpServers = storage.loadMcpServers(),
                            permissionRules = storage.loadPermissionRules(),
                        )
                    }
                    showMessage("Imported backup successfully.")
                }
                .onFailure { err ->
                    showMessage("Import failed: ${err.message}")
                }
        }
    }

    fun createShareBackupIntent(): Intent? {
        return storage.createShareBackupIntent()
            .onFailure { showMessage("Unable to share backup: ${it.message}") }
            .getOrNull()
    }

    fun resolveFolderTreeUri(treeUri: Uri): String? = storage.resolveTreeUriToPath(treeUri)

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    // --- Internal Helpers ---

    private fun showMessage(message: String) {
        _uiState.update { it.copy(snackbarMessage = message) }
    }

    private fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val updated = transform(_uiState.value.settings)
        storage.saveSettings(updated)
        _uiState.update { it.copy(settings = updated) }
    }

    private fun updateSession(sessionId: String, transform: (Session) -> Session) {
        val updated = _uiState.value.sessions
            .map { if (it.id == sessionId) transform(it) else it }
            .sortedByDescending { it.updatedAt }
        storage.saveSessions(updated)
        _uiState.update { it.copy(sessions = updated) }
    }

    private fun appendMessage(sessionId: String, message: ChatMessage) {
        updateSession(sessionId) { session ->
            session.copy(
                messages = session.messages + message,
                updatedAt = System.currentTimeMillis(),
            )
        }
    }

    private fun updateMessage(
        sessionId: String,
        messageId: String,
        transform: (ChatMessage) -> ChatMessage,
    ) {
        val updatedSessions = _uiState.value.sessions.map { session ->
            if (session.id != sessionId) {
                session
            } else {
                val updatedMsgs = session.messages.map { msg ->
                    if (msg.id == messageId) transform(msg) else msg
                }
                session.copy(messages = updatedMsgs, updatedAt = System.currentTimeMillis())
            }
        }
        _uiState.update { it.copy(sessions = updatedSessions) }
        if (updatedSessions.firstOrNull { it.id == sessionId }?.messages?.none { it.isStreaming } == true) {
            storage.saveSessions(updatedSessions)
        }
    }

    private fun finalizeAnyStreamingMessages(sessionId: String) {
        updateSession(sessionId) { session ->
            session.copy(
                messages = session.messages.map { msg ->
                    if (msg.isStreaming) msg.copy(isStreaming = false) else msg
                },
            )
        }
    }

    // --- Voice (TTS & STT) ---

    fun startVoiceInput(languageTag: String = "hi-IN") {
        voiceManager.startListening(languageTag)
    }

    fun stopVoiceInput() {
        voiceManager.stopListening()
    }

    fun clearSpokenInput() {
        voiceManager.clearSpokenText()
    }

    fun toggleAutoSpeak() {
        voiceManager.setTtsEnabled(!voiceManager.voiceState.value.ttsEnabled)
    }

    fun speakMessage(text: String) {
        voiceManager.speak(text, force = true)
    }

    fun stopSpeaking() {
        voiceManager.stopSpeaking()
    }

    private fun speakLatestAssistantMessage(sessionId: String) {
        if (_uiState.value.activeSessionId != sessionId) return
        val session = _uiState.value.sessions.firstOrNull { it.id == sessionId } ?: return
        val lastMsg = session.messages.lastOrNull() ?: return
        if (lastMsg.role != MessageRole.ASSISTANT || lastMsg.isStreaming) return
        if (lastMsg.content.isNotBlank()) {
            voiceManager.speak(lastMsg.content, force = false)
        }
    }

    override fun onCleared() {
        voiceManager.release()
        super.onCleared()
    }


    private fun pickDefaultProvider(providers: List<ApiProvider>): ApiProvider? {
        val enabled = providers.filter { it.enabled }.sortedBy { it.priorityOrder }
        val onlineReady = enabled.firstOrNull { !it.isLocalOffline && it.apiKey.isNotBlank() }
        if (onlineReady != null) return onlineReady
        if (localLlmState.value.status == LlmServerStatus.LIVE) {
            enabled.firstOrNull { it.isLocalOffline }?.let { return it }
        }
        return enabled.firstOrNull()
    }

    private fun resolveSessionProvider(
        session: Session,
        providers: List<ApiProvider>,
    ): ApiProvider? {
        val selected = session.activeProviderId?.let { id ->
            providers.firstOrNull { it.id == id && it.enabled }
        }
        return selected ?: pickDefaultProvider(providers)
    }

    companion object {
        private const val MAX_ONLINE_AGENT_TURNS = 35
        private const val MAX_OFFLINE_AGENT_TURNS = 30
    }
}
