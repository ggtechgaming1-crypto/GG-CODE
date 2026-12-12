package com.example.network

import com.example.data.AgentToolCall
import com.example.data.ApiProvider
import com.example.data.ChatMessage
import com.example.data.McpServerConfig
import com.example.data.MessageRole
import com.example.data.ReasoningEffort
import com.example.data.Skill
import com.example.data.hasApkOrReaSkillEnabled
import com.example.data.ToolCallStatus
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

sealed interface StreamEvent {
    data class ProviderSelected(
        val provider: ApiProvider,
        val modelId: String,
        val fallbackNotice: String? = null,
    ) : StreamEvent

    data class ThinkingDelta(val text: String) : StreamEvent
    data class ContentDelta(val text: String) : StreamEvent
    data class ToolCallDelta(val toolName: String, val deltaChars: Int) : StreamEvent
    data class ToolCallsReady(val toolCalls: List<AgentToolCall>) : StreamEvent
    data class UsageReported(
        val promptTokens: Int,
        val completionTokens: Int,
        val totalTokens: Int,
    ) : StreamEvent
    data object Completed : StreamEvent
}

class OpenAiClient {

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val toolCallExtraContent = ConcurrentHashMap<String, JsonObject>()

    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .readTimeout(300, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build()

    private val shortClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    suspend fun fetchModels(provider: ApiProvider): Result<List<String>> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "${provider.normalizedBaseUrl()}/models"
            val requestBuilder = Request.Builder()
                .url(url)
                .get()
                .header("Accept", "application/json")

            applyAuthHeader(requestBuilder, provider)

            shortClient.newCall(requestBuilder.build()).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val detail = extractApiErrorMessage(body).ifBlank { "HTTP ${response.code}" }
                    error("Failed to fetch models (${response.code}): $detail")
                }

                val root = JsonParser.parseString(body).asJsonObject
                val modelIds = LinkedHashSet<String>()

                if (root.has("data") && root.get("data").isJsonArray) {
                    for (element in root.getAsJsonArray("data")) {
                        val obj = element.takeIf { it.isJsonObject }?.asJsonObject ?: continue
                        val id = obj.get("id")?.takeIf { !it.isJsonNull }?.asString?.trim()
                        if (!id.isNullOrEmpty()) modelIds.add(id)
                    }
                }

                if (root.has("models") && root.get("models").isJsonArray) {
                    for (element in root.getAsJsonArray("models")) {
                        val obj = element.takeIf { it.isJsonObject }?.asJsonObject ?: continue
                        val name = obj.get("id")?.takeIf { !it.isJsonNull }?.asString?.trim()
                            ?: obj.get("name")?.takeIf { !it.isJsonNull }?.asString?.trim()
                        if (!name.isNullOrEmpty()) modelIds.add(name)
                    }
                }

                if (modelIds.isEmpty()) {
                    error("Endpoint responded, but returned no models.")
                }
                modelIds.toList().sorted()
            }
        }
    }

    fun streamChatWithFallback(
        primaryProvider: ApiProvider,
        requestedModelId: String,
        allProviders: List<ApiProvider>,
        autoFallbackEnabled: Boolean,
        localServerLive: Boolean,
        projectName: String,
        projectPath: String,
        messages: List<ChatMessage>,
        activeSkills: List<Skill>,
        activeMcpServers: List<McpServerConfig>,
        reasoningEffort: ReasoningEffort,
        toolsEnabled: Boolean = true,
        githubFriendlyMode: Boolean = false,
    ): Flow<StreamEvent> = channelFlow {
        val candidates = buildProviderQueue(
            primaryProvider = primaryProvider,
            allProviders = allProviders,
            autoFallbackEnabled = autoFallbackEnabled,
            localServerLive = localServerLive,
        )

        if (candidates.isEmpty()) {
            throw IOException("No enabled AI providers are available. Add an API provider or start the offline local server in Settings.")
        }

        val failureReasons = mutableListOf<String>()
        var succeeded = false
        var activeCall: Call? = null

        try {
            val apkSkillEnabled = activeSkills.hasApkOrReaSkillEnabled()
            for ((index, candidate) in candidates.withIndex()) {
                if (!currentCoroutineContext().isActive) break

                val modelId = resolveModelForProvider(
                    provider = candidate,
                    requestedModelId = if (candidate.id == primaryProvider.id) requestedModelId else "",
                )
                val fallbackNotice = if (index > 0 && failureReasons.isNotEmpty()) {
                    "Auto-switched to ${candidate.name} (${failureReasons.last()})"
                } else {
                    null
                }

                val systemPrompt = buildSystemPrompt(
                    projectName = projectName,
                    projectPath = projectPath,
                    activeSkills = activeSkills,
                    activeMcpServers = activeMcpServers,
                    reasoningEffort = reasoningEffort,
                    isLocalOffline = candidate.isEffectiveLocal(),
                    messages = messages,
                    githubFriendlyMode = githubFriendlyMode,
                )

                val attempt = tryStreamSingleProvider(
                    provider = candidate,
                    modelId = modelId,
                    systemPrompt = systemPrompt,
                    messages = messages,
                    includeTools = toolsEnabled && projectPath.isNotBlank(),
                    apkSkillEnabled = apkSkillEnabled,
                    reasoningEffort = reasoningEffort,
                    onCallCreated = { activeCall = it },
                    onSelected = {
                        send(StreamEvent.ProviderSelected(candidate, modelId, fallbackNotice))
                    },
                    onThinking = { send(StreamEvent.ThinkingDelta(it)) },
                    onContent = { send(StreamEvent.ContentDelta(it)) },
                    onToolCalls = { send(StreamEvent.ToolCallsReady(it)) },
                    onToolCallDelta = { name, chars -> trySend(StreamEvent.ToolCallDelta(name, chars)) },
                    onUsage = { pTok, cTok, tTok -> trySend(StreamEvent.UsageReported(pTok, cTok, tTok)) },
                )

                if (attempt.isSuccess) {
                    succeeded = true
                    send(StreamEvent.Completed)
                    break
                } else {
                    val errorMsg = attempt.exceptionOrNull()?.message ?: "Request failed"
                    failureReasons.add("${candidate.name}: $errorMsg")
                    if (!autoFallbackEnabled || index == candidates.lastIndex) {
                        throw IOException(failureReasons.joinToString(" | "))
                    }
                }
            }

            if (!succeeded && currentCoroutineContext().isActive) {
                throw IOException(
                    failureReasons.joinToString(" | ").ifBlank { "All providers failed to respond." },
                )
            }
        } finally {
            activeCall?.cancel()
        }
    }

    private suspend fun tryStreamSingleProvider(
        provider: ApiProvider,
        modelId: String,
        systemPrompt: String,
        messages: List<ChatMessage>,
        includeTools: Boolean,
        apkSkillEnabled: Boolean = false,
        reasoningEffort: ReasoningEffort,
        onCallCreated: (Call) -> Unit,
        onSelected: suspend () -> Unit,
        onThinking: suspend (String) -> Unit,
        onContent: suspend (String) -> Unit,
        onToolCalls: suspend (List<AgentToolCall>) -> Unit,
        onToolCallDelta: suspend (String, Int) -> Unit = { _, _ -> },
        onUsage: suspend (Int, Int, Int) -> Unit = { _, _, _ -> },
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val firstAttempt = executeSseCall(
            provider = provider,
            modelId = modelId,
            systemPrompt = systemPrompt,
            messages = messages,
            includeTools = includeTools,
            apkSkillEnabled = apkSkillEnabled,
            includeReasoningField = !provider.isEffectiveLocal() && reasoningEffort.apiValue != null,
            reasoningEffort = reasoningEffort,
            onCallCreated = onCallCreated,
            onSelected = onSelected,
            onThinking = onThinking,
            onContent = onContent,
            onToolCalls = onToolCalls,
            onToolCallDelta = onToolCallDelta,
            onUsage = onUsage,
        )

        if (firstAttempt.isSuccess) return@withContext firstAttempt

        val ex = firstAttempt.exceptionOrNull()
        if (ex is HttpStatusException && ex.code == 400 && (includeTools || reasoningEffort.apiValue != null)) {
            return@withContext executeSseCall(
                provider = provider,
                modelId = modelId,
                systemPrompt = systemPrompt,
                messages = messages,
                includeTools = false,
                apkSkillEnabled = apkSkillEnabled,
                includeReasoningField = false,
                reasoningEffort = reasoningEffort,
                onCallCreated = onCallCreated,
                onSelected = onSelected,
                onThinking = onThinking,
                onContent = onContent,
                onToolCalls = onToolCalls,
            onToolCallDelta = onToolCallDelta,
            onUsage = onUsage,
            )
        }

        firstAttempt
    }

    private suspend fun executeSseCall(
        provider: ApiProvider,
        modelId: String,
        systemPrompt: String,
        messages: List<ChatMessage>,
        includeTools: Boolean,
        apkSkillEnabled: Boolean = false,
        includeReasoningField: Boolean,
        reasoningEffort: ReasoningEffort,
        onCallCreated: (Call) -> Unit,
        onSelected: suspend () -> Unit,
        onThinking: suspend (String) -> Unit,
        onContent: suspend (String) -> Unit,
        onToolCalls: suspend (List<AgentToolCall>) -> Unit,
        onToolCallDelta: suspend (String, Int) -> Unit = { _, _ -> },
        onUsage: suspend (Int, Int, Int) -> Unit = { _, _, _ -> },
    ): Result<Unit> = runCatching {
        val url = "${provider.normalizedBaseUrl()}/chat/completions"
        val mediaMsgIndices = messages.mapIndexedNotNull { idx, m ->
            if (m.role == MessageRole.USER && m.attachments.any { !it.base64Data.isNullOrBlank() }) idx else null
        }
        val keepMediaSet = mediaMsgIndices.takeLast(2).toSet()
        val compactedMediaMessages = messages.mapIndexed { idx, m ->
            if (idx !in keepMediaSet && m.attachments.any { !it.base64Data.isNullOrBlank() }) {
                m.copy(
                    attachments = m.attachments.map { att ->
                        if (!att.base64Data.isNullOrBlank()) {
                            att.copy(
                                base64Data = null,
                                textContent = att.textContent ?: "[Earlier image '${att.fileName}' omitted from history to stay under payload limit]",
                            )
                        } else {
                            att
                        }
                    },
                )
            } else {
                m
            }
        }
        val safeMessages = trimMessagesForContext(compactedMediaMessages, provider.isEffectiveLocal())
        val payload = buildRequestBody(
            modelId = modelId,
            systemPrompt = systemPrompt,
            messages = safeMessages,
            includeTools = includeTools,
            apkSkillEnabled = apkSkillEnabled,
            includeReasoningField = includeReasoningField,
            reasoningEffort = reasoningEffort,
            isLocalOffline = provider.isEffectiveLocal(),
        )

        val requestBuilder = Request.Builder()
            .url(url)
            .post(payload.toString().toRequestBody(jsonMediaType))
            .header("Accept", "text/event-stream")
            .header("Content-Type", "application/json")

        applyAuthHeader(requestBuilder, provider)

        val call = httpClient.newCall(requestBuilder.build())
        onCallCreated(call)

        call.execute().use { response ->
            if (!response.isSuccessful) {
                val errBody = response.body?.string().orEmpty()
                val detail = extractApiErrorMessage(errBody).ifBlank { response.message }
                val label = when (response.code) {
                    429 -> "Rate limited (429): $detail"
                    401, 403 -> "Auth error (${response.code}): $detail"
                    else -> "HTTP ${response.code}: $detail"
                }
                throw HttpStatusException(response.code, label)
            }

            onSelected()

            val bodyStream = response.body?.byteStream()
                ?: throw IOException("Empty streaming response body.")

            val thinkSplitter = StreamingThinkTagSplitter()
            val toolCallBuilders = LinkedHashMap<Int, PartialToolCall>()

            BufferedReader(InputStreamReader(bodyStream, Charsets.UTF_8)).use { reader ->
                while (currentCoroutineContext().isActive) {
                    val rawLine = reader.readLine() ?: break
                    val line = rawLine.trim()
                    if (line.isEmpty() || line.startsWith(":")) continue

                    val data = when {
                        line.startsWith("data:") -> line.removePrefix("data:").trim()
                        line.startsWith("{") -> line
                        else -> continue
                    }
                    if (data == "[DONE]") break

                    val chunk = runCatching { JsonParser.parseString(data).asJsonObject }.getOrNull()
                        ?: continue

                    if (chunk.has("error") && !chunk.get("error").isJsonNull) {
                        val errMsg = extractApiErrorMessage(chunk.toString())
                        throw IOException(errMsg.ifBlank { "Stream error from provider." })
                    }

                    chunk.getAsJsonObject("usage")?.takeIf { !it.isJsonNull }?.let { usageObj ->
                        val pTok = usageObj.get("prompt_tokens")?.takeIf { !it.isJsonNull }?.asInt ?: 0
                        val cTok = usageObj.get("completion_tokens")?.takeIf { !it.isJsonNull }?.asInt ?: 0
                        val tTok = usageObj.get("total_tokens")?.takeIf { !it.isJsonNull }?.asInt ?: (pTok + cTok)
                        if (pTok > 0 || cTok > 0 || tTok > 0) {
                            onUsage(pTok, cTok, tTok)
                        }
                    }

                    val choices = chunk.getAsJsonArray("choices") ?: continue
                    if (choices.size() == 0) continue
                    val firstChoice = choices[0].asJsonObject
                    val delta = firstChoice.getAsJsonObject("delta")
                        ?: firstChoice.getAsJsonObject("message")
                        ?: continue

                    val reasoningChunk = delta.get("reasoning_content")?.takeIf { !it.isJsonNull }?.asString
                        ?: delta.get("reasoning")?.takeIf { !it.isJsonNull }?.asString
                    if (!reasoningChunk.isNullOrEmpty()) {
                        onThinking(reasoningChunk)
                    }

                    val contentChunk = delta.get("content")?.takeIf { !it.isJsonNull }?.asString
                    if (!contentChunk.isNullOrEmpty()) {
                        val (thoughtPart, visiblePart) = thinkSplitter.feed(contentChunk)
                        if (thoughtPart.isNotEmpty()) onThinking(thoughtPart)
                        if (visiblePart.isNotEmpty()) onContent(visiblePart)
                    }

                    val tcArray = delta.getAsJsonArray("tool_calls")
                    if (tcArray != null) {
                        for (tcElement in tcArray) {
                            val tcObj = tcElement.takeIf { it.isJsonObject }?.asJsonObject ?: continue
                            val idx = tcObj.get("index")?.takeIf { !it.isJsonNull }?.asInt ?: 0
                            val builder = toolCallBuilders.getOrPut(idx) { PartialToolCall() }

                            tcObj.get("id")?.takeIf { !it.isJsonNull }?.asString?.takeIf { it.isNotBlank() }?.let {
                                builder.id = it
                            }
                            if (tcObj.has("extra_content") && tcObj.get("extra_content").isJsonObject) {
                                builder.extraContent = tcObj.getAsJsonObject("extra_content").deepCopy()
                            }
                            val fnObj = tcObj.getAsJsonObject("function")
                            if (fnObj != null) {
                                var addedChars = 0
                                fnObj.get("name")?.takeIf { !it.isJsonNull }?.asString?.let {
                                    builder.name.append(it)
                                    addedChars += it.length
                                }
                                fnObj.get("arguments")?.takeIf { !it.isJsonNull }?.asString?.let {
                                    builder.arguments.append(it)
                                    addedChars += it.length
                                }
                                if (addedChars > 0) {
                                    onToolCallDelta(builder.name.toString().trim(), addedChars)
                                }
                            }
                        }
                    }
                }
            }

            val (tailThought, tailVisible) = thinkSplitter.flush()
            if (tailThought.isNotEmpty()) onThinking(tailThought)
            if (tailVisible.isNotEmpty()) onContent(tailVisible)

            if (toolCallBuilders.isNotEmpty()) {
                val finalizedCalls = toolCallBuilders.entries
                    .sortedBy { it.key }
                    .mapNotNull { (_, partial) ->
                        val fnName = partial.name.toString().trim()
                        if (fnName.isEmpty()) return@mapNotNull null
                        val argsStr = partial.arguments.toString().ifBlank { "{}" }
                        val (targetPath, preview) = AgentFileTools.parseToolCallPreview(fnName, argsStr)
                        val finalId = partial.id.ifBlank { "call_${UUID.randomUUID().toString().take(8)}" }
                        partial.extraContent?.let { extra ->
                            toolCallExtraContent[finalId] = extra.deepCopy()
                        }
                        AgentToolCall(
                            id = finalId,
                            name = fnName,
                            argumentsJson = argsStr,
                            targetPath = targetPath,
                            previewContent = preview,
                            status = ToolCallStatus.PENDING_APPROVAL,
                        )
                    }
                if (finalizedCalls.isNotEmpty()) {
                    onToolCalls(finalizedCalls)
                }
            }
        }
    }

    private fun ApiProvider.isEffectiveLocal(): Boolean {
        if (isLocalOffline) return true
        val url = normalizedBaseUrl().lowercase()
        return url.contains("://127.0.0.1") || url.contains("://localhost") || url.contains("://0.0.0.0")
    }

    private fun sanitizeToolArgsJson(rawArgs: String): String {
        val trimmed = rawArgs.trim()
        if (trimmed.isEmpty()) return "{}"
        val isValidObj = runCatching { JsonParser.parseString(trimmed).isJsonObject }.getOrDefault(false)
        if (isValidObj) return trimmed
        return JsonObject().apply {
            addProperty("_malformed_args", trimmed.take(200))
        }.toString()
    }

    private fun compactToolCalls(calls: List<AgentToolCall>, maxArgChars: Int): List<AgentToolCall> {
        if (calls.isEmpty()) return calls
        return calls.map { tc ->
            if (tc.argumentsJson.length > maxArgChars) {
                val parsed = runCatching { JsonParser.parseString(tc.argumentsJson).asJsonObject }.getOrNull()
                val compactObj = JsonObject().apply {
                    val pathVal = parsed?.get("path")?.takeIf { !it.isJsonNull }?.asString
                        ?: Regex("\"path\"\\s*:\\s*\"([^\"]+)\"").find(tc.argumentsJson)?.groupValues?.get(1)
                    val cmdVal = parsed?.get("command")?.takeIf { !it.isJsonNull }?.asString
                    if (!pathVal.isNullOrBlank()) {
                        addProperty("path", pathVal)
                        addProperty("content", "[Saved to disk — omitted from history to keep context fast]")
                    } else if (!cmdVal.isNullOrBlank()) {
                        addProperty("command", cmdVal.take(300))
                    } else {
                        addProperty("summary", "[Tool arguments omitted from history to keep context fast]")
                    }
                }
                tc.copy(argumentsJson = compactObj.toString())
            } else {
                val safeArgs = sanitizeToolArgsJson(tc.argumentsJson)
                if (safeArgs != tc.argumentsJson) tc.copy(argumentsJson = safeArgs) else tc
            }
        }
    }

    private fun extractReadFilePath(msg: ChatMessage): String? {
        if (msg.role != MessageRole.TOOL || msg.toolName != AgentFileTools.TOOL_READ_FILE) return null
        val firstLine = msg.content.lineSequence().firstOrNull().orEmpty()
        val m = Regex("""^File:\s+(.+?)\s+\(lines\s+\d+-\d+\s+of\s+\d+\)""").find(firstLine)
        return m?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }
    }

    private fun trimMessagesForContext(
        messages: List<ChatMessage>,
        isLocalOffline: Boolean,
    ): List<ChatMessage> {
        val valid = messages.filterNot { it.isError }
        if (valid.isEmpty()) return emptyList()

        // Protect the latest read_file output for up to 2 active files from compression (prevents read-loops)
        val protectedReadIndices = mutableSetOf<Int>()
        if (!isLocalOffline) {
            val seenPaths = mutableSetOf<String>()
            for (i in valid.indices.reversed()) {
                val readPath = extractReadFilePath(valid[i]) ?: continue
                if (seenPaths.add(readPath)) {
                    protectedReadIndices.add(i)
                    if (seenPaths.size >= 2) break
                }
            }
        }

        val maxCharBudget = if (isLocalOffline) 8_000 else 68_000
        val kept = ArrayDeque<ChatMessage>()
        var usedChars = 0
        var firstKeptIndex = valid.size

        for (index in valid.indices.reversed()) {
            val original = valid[index]
            val isProtectedRead = index in protectedReadIndices
            val cleaned = if (isLocalOffline) {
                val trimmedCalls = compactToolCalls(original.toolCalls, 400)
                when {
                    original.role == MessageRole.TOOL && original.content.length > 600 ->
                        original.copy(content = original.content.take(600) + "\n...[trimmed]", toolCalls = trimmedCalls)
                    original.role == MessageRole.ASSISTANT && original.content.length > 1400 ->
                        original.copy(content = original.content.take(1400) + "\n...[trimmed]", toolCalls = trimmedCalls)
                    trimmedCalls != original.toolCalls ->
                        original.copy(toolCalls = trimmedCalls)
                    else -> original
                }
            } else {
                val isLatestTurn = index >= valid.lastIndex - 7
                val trimmedCalls = if (!isLatestTurn) compactToolCalls(original.toolCalls, 800) else original.toolCalls
                when {
                    !isLatestTurn && !isProtectedRead && original.role == MessageRole.TOOL && original.content.length > 2_400 ->
                        original.copy(content = original.content.take(2_400) + "\n...[compressed]", toolCalls = trimmedCalls)
                    !isLatestTurn && original.role == MessageRole.ASSISTANT && original.content.length > 3_500 ->
                        original.copy(content = original.content.take(3_500) + "\n...[compressed]", toolCalls = trimmedCalls)
                    trimmedCalls != original.toolCalls ->
                        original.copy(toolCalls = trimmedCalls)
                    else -> original
                }
            }

            // Context-Cache Sync: if a read_file output was compressed, evict its read-cache lock so agent never deadlocks
            if (!isProtectedRead && cleaned.content.length < original.content.length) {
                extractReadFilePath(original)?.let { AgentFileTools.markFileEvictedFromContext(it) }
            }

            val toolChars = cleaned.toolCalls.sumOf { it.argumentsJson.length + it.name.length + 40 }
            val msgChars = cleaned.content.length + toolChars +
                cleaned.attachments.sumOf { it.textContent?.length ?: 0 } + 120

            if (kept.isNotEmpty() && usedChars + msgChars > maxCharBudget) {
                break
            }
            kept.addFirst(cleaned)
            firstKeptIndex = index
            usedChars += msgChars
        }

        // Evict read-cache locks for any older read_file messages dropped outside the context window
        if (firstKeptIndex > 0) {
            for (i in 0 until firstKeptIndex) {
                extractReadFilePath(valid[i])?.let { AgentFileTools.markFileEvictedFromContext(it) }
            }
        }

        // Remove orphaned leading TOOL outputs that lost their parent ASSISTANT tool_call
        while (kept.isNotEmpty() && kept.first().role == MessageRole.TOOL) {
            kept.removeFirst()
        }

        // Always keep an anchor USER message so strict Jinja templates (e.g. Qwen3.5) never fail
        if (kept.firstOrNull()?.role != MessageRole.USER) {
            val earlierUser = valid
                .take(firstKeptIndex.coerceAtMost(valid.size))
                .lastOrNull { it.role == MessageRole.USER }
            val anchorUser = earlierUser ?: if (kept.none { it.role == MessageRole.USER }) {
                valid.lastOrNull { it.role == MessageRole.USER }
            } else {
                null
            }
            if (anchorUser != null) {
                val safeUser = if (isLocalOffline && anchorUser.content.length > 2_000) {
                    anchorUser.copy(content = anchorUser.content.take(2_000) + "\n...[trimmed]")
                } else {
                    anchorUser
                }
                kept.addFirst(safeUser)
            }
        }

        return kept.toList()
    }

    private fun buildRequestBody(
        modelId: String,
        systemPrompt: String,
        messages: List<ChatMessage>,
        includeTools: Boolean,
        apkSkillEnabled: Boolean = false,
        includeReasoningField: Boolean,
        reasoningEffort: ReasoningEffort,
        isLocalOffline: Boolean,
    ): JsonObject {
        val messagesArray = JsonArray().apply {
            add(
                JsonObject().apply {
                    addProperty("role", "system")
                    addProperty("content", systemPrompt)
                },
            )

            for (msg in messages) {
                if (msg.isError && msg.content.isBlank()) continue
                when (msg.role) {
                    MessageRole.SYSTEM -> {
                        add(
                            JsonObject().apply {
                                addProperty("role", "system")
                                addProperty("content", msg.content)
                            },
                        )
                    }
                    MessageRole.USER -> {
                        val atts = msg.attachments.orEmpty()
                        if (atts.isEmpty()) {
                            add(
                                JsonObject().apply {
                                    addProperty("role", "user")
                                    addProperty("content", msg.content)
                                },
                            )
                        } else {
                            val combinedText = buildString {
                                if (msg.content.isNotBlank()) {
                                    append(msg.content)
                                }
                                atts.filter { it.textContent != null }.forEach { att ->
                                    if (isNotEmpty()) append("\n\n")
                                    append("--- Attached File: ${att.fileName} ---\n")
                                    append(att.textContent)
                                    append("\n--- End of ${att.fileName} ---")
                                }
                                if (isLocalOffline) {
                                    atts.filter { it.textContent == null }.forEach { att ->
                                        if (isNotEmpty()) append("\n\n")
                                        append("[Attached media (${att.mimeType}): ${att.fileName}. Note: Offline local model cannot view raw binary media; switch to an Online Vision/Multimodal provider for images/videos/PDFs.]")
                                    }
                                }
                            }.ifBlank { "Please analyze the attached file(s)." }

                            val mediaAtts = if (!isLocalOffline) {
                                atts.filter { !it.base64Data.isNullOrBlank() }
                            } else {
                                emptyList()
                            }

                            if (mediaAtts.isEmpty()) {
                                add(
                                    JsonObject().apply {
                                        addProperty("role", "user")
                                        addProperty("content", combinedText)
                                    },
                                )
                            } else {
                                val partsArray = JsonArray()
                                partsArray.add(
                                    JsonObject().apply {
                                        addProperty("type", "text")
                                        addProperty("text", combinedText)
                                    },
                                )
                                mediaAtts.forEach { att ->
                                    val dataUrl = "data:${att.mimeType};base64,${att.base64Data}"
                                    if (att.isImage) {
                                        partsArray.add(
                                            JsonObject().apply {
                                                addProperty("type", "image_url")
                                                add(
                                                    "image_url",
                                                    JsonObject().apply {
                                                        addProperty("url", dataUrl)
                                                    },
                                                )
                                            },
                                        )
                                    } else {
                                        partsArray.add(
                                            JsonObject().apply {
                                                addProperty("type", "file")
                                                add(
                                                    "file",
                                                    JsonObject().apply {
                                                        addProperty("filename", att.fileName)
                                                        addProperty("file_data", dataUrl)
                                                    },
                                                )
                                            },
                                        )
                                    }
                                }
                                add(
                                    JsonObject().apply {
                                        addProperty("role", "user")
                                        add("content", partsArray)
                                    },
                                )
                            }
                        }
                    }
                    MessageRole.ASSISTANT -> {
                        val obj = JsonObject().apply {
                            addProperty("role", "assistant")
                            if (msg.content.isNotEmpty()) {
                                addProperty("content", msg.content)
                            } else if (msg.toolCalls.isEmpty()) {
                                addProperty("content", "")
                            }
                            if (msg.toolCalls.isNotEmpty()) {
                                val tcArray = JsonArray()
                                msg.toolCalls.forEach { tc ->
                                    tcArray.add(
                                        JsonObject().apply {
                                            addProperty("id", tc.id)
                                            addProperty("type", "function")
                                            add(
                                                "function",
                                                JsonObject().apply {
                                                    addProperty("name", tc.name)
                                                    addProperty("arguments", sanitizeToolArgsJson(tc.argumentsJson))
                                                },
                                            )
                                            toolCallExtraContent[tc.id]?.let { extra ->
                                                add("extra_content", extra.deepCopy())
                                            }
                                        },
                                    )
                                }
                                add("tool_calls", tcArray)
                            }
                        }
                        add(obj)
                    }
                    MessageRole.TOOL -> {
                        add(
                            JsonObject().apply {
                                addProperty("role", "tool")
                                addProperty("tool_call_id", msg.toolCallId ?: "call_unknown")
                                if (!msg.toolName.isNullOrBlank()) {
                                    addProperty("name", msg.toolName)
                                }
                                addProperty("content", msg.content)
                            },
                        )
                    }
                }
            }
        }

        val hasUserMsg = (0 until messagesArray.size()).any { idx ->
            messagesArray[idx].asJsonObject.get("role")?.asString == "user"
        }
        if (!hasUserMsg) {
            messagesArray.add(
                JsonObject().apply {
                    addProperty("role", "user")
                    addProperty("content", "Continue the task.")
                },
            )
        }

        return JsonObject().apply {
            addProperty("model", modelId)
            add("messages", messagesArray)
            addProperty("stream", true)
            if (isLocalOffline) {
                addProperty("cache_prompt", true)
            }
            if (isLocalOffline) {
                addProperty("temperature", 0.2)
                addProperty("top_p", 0.9)
                addProperty("min_p", 0.05)
                addProperty("repeat_penalty", 1.05)
                if (reasoningEffort != ReasoningEffort.HIGH) {
                    add(
                        "chat_template_kwargs",
                        JsonObject().apply {
                            addProperty("enable_thinking", false)
                        },
                    )
                }
            } else {
                add("stream_options", JsonObject().apply { addProperty("include_usage", true) })
            }
            if (includeTools) {
                add("tools", AgentFileTools.toolDefinitionsJson(offlineCompact = isLocalOffline, apkSkillEnabled = apkSkillEnabled))
                addProperty("tool_choice", "auto")
            }
            if (includeReasoningField && reasoningEffort.apiValue != null) {
                addProperty("reasoning_effort", reasoningEffort.apiValue)
            }
        }
    }

    private fun buildPinnedWorkingMemory(messages: List<ChatMessage>): String {
        val valid = messages.filterNot { it.isError }
        if (valid.isEmpty()) return ""
        val lastUserIdx = valid.indexOfLast { it.role == MessageRole.USER }
        if (lastUserIdx < 0) return ""
        val goal = valid[lastUserIdx].content.replace(Regex("\\s+"), " ").trim().take(260)
        val afterUser = valid.drop(lastUserIdx + 1)
        val toolTurns = afterUser.count { it.role == MessageRole.ASSISTANT && it.toolCalls.isNotEmpty() }
        if (toolTurns == 0) return ""

        val modifiedFiles = LinkedHashSet<String>()
        var lastTermuxStatus = ""
        for (msg in valid) {
            for (tc in msg.toolCalls) {
                if ((tc.name == AgentFileTools.TOOL_WRITE_FILE || tc.name == AgentFileTools.TOOL_PATCH_FILE) &&
                    tc.status == com.example.data.ToolCallStatus.EXECUTED &&
                    tc.targetPath.isNotBlank()
                ) {
                    modifiedFiles.add(tc.targetPath)
                } else if (tc.name == AgentFileTools.TOOL_RUN_TERMUX && tc.resultOutput.isNotBlank()) {
                    val firstLine = tc.resultOutput.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().take(120)
                    val tag = if (tc.status == com.example.data.ToolCallStatus.FAILED) "FAILED" else "OK"
                    lastTermuxStatus = "[$tag] $firstLine"
                }
            }
        }

        return buildString {
            appendLine("[PINNED WORKING MEMORY — DO NOT LOSE TRACK]")
            appendLine("Current Goal: $goal")
            appendLine("Tool Turns This Task: $toolTurns")
            if (modifiedFiles.isNotEmpty()) {
                appendLine("Files Created/Modified: ${modifiedFiles.toList().takeLast(12).joinToString(", ")}")
            }
            if (lastTermuxStatus.isNotBlank()) {
                appendLine("Latest Command Status: $lastTermuxStatus")
            }
            if (toolTurns >= 10) {
                appendLine("Wrap-Up Reminder: You have used $toolTurns tool turns. Finish remaining edits, verify once, and report completion.")
            }
        }.trimEnd()
    }

    private fun buildSystemPrompt(
        projectName: String,
        projectPath: String,
        activeSkills: List<Skill>,
        activeMcpServers: List<McpServerConfig>,
        reasoningEffort: ReasoningEffort,
        isLocalOffline: Boolean = false,
        messages: List<ChatMessage> = emptyList(),
        githubFriendlyMode: Boolean = false,
    ): String = if (isLocalOffline) {
        buildString {
            appendLine("You are GG Code, a fast offline Android coding agent.")
            appendLine("Write complete, working code without placeholders or TODOs. Keep responses concise.")
            if (projectName.isNotBlank()) appendLine("Project: $projectName")
            if (projectPath.isNotBlank()) appendLine("Workspace: $projectPath")
            appendLine("Prefer patch_file for small edits instead of rewriting whole files. Use list_files, read_file, write_file, and run_termux as needed.")
            if (githubFriendlyMode) {
                appendLine("Mode: GitHub-friendly Gradle/Kotlin Android project with .github/workflows/build.yml and .gitignore (do NOT run heavy Gradle builds in Termux).")
            } else {
                appendLine("Mode: Local APK-friendly Pure Java Android build via Termux. For new apps, run 'bash /storage/emulated/0/.ggcode_tools/newapp.sh <pkg> <AppName>' first, then 'bash build.sh'.")
            }
            if (activeSkills.hasApkOrReaSkillEnabled()) {
                appendLine("APK Toolkit (/storage/emulated/0/.ggcode_tools/): Termux has no native zipalign binary and requires --aapt /data/data/com.termux/files/usr/bin/aapt2. For decompiled apktool trees, run 'bash /storage/emulated/0/.ggcode_tools/apkbuild.sh <decompiled_dir> <final_signed.apk> <expected_package>'. For new Java APKs, compile with aapt2 + javac (-source 8 -target 8) + d8 + zipalign_py.py + apksigner sign, then verify with check_apk.py.")
            }
        }
    } else buildString {
        val apkSkillEnabled = activeSkills.hasApkOrReaSkillEnabled()
        appendLine("You are GG Code, an expert senior software engineering coding agent running on Android.")
        appendLine("Provide accurate, complete, copy-paste-ready code without placeholders or TODOs.")
        if (projectName.isNotBlank()) {
            appendLine("Active Project Name: $projectName")
        }
        if (projectPath.isNotBlank()) {
            appendLine("Active Local Workspace Path: $projectPath")
            val toolListText = if (apkSkillEnabled) {
                "list_files, search_in_files, file_outline, read_file, write_file, patch_file, inspect_archive, and run_termux"
            } else {
                "list_files, search_in_files, file_outline, read_file, write_file, patch_file, and run_termux"
            }
            appendLine("You have built-in workspace tools: $toolListText.")
            appendLine("Smart Workflow (Zero Loops): Use file_outline or search_in_files first to locate exact line numbers, then read_file with start_line/end_line for targeted edits. Use patch_file for edits — if patch_file fails, copy directly from the closest-lines snippet returned in its error instead of re-reading the whole file. Once the task builds and passes verification, STOP immediately — do NOT do unrequested polish or extra rebuilds.")
            if (githubFriendlyMode) {
                appendLine("[BUILD MODE: GITHUB-FRIENDLY (GRADLE + CI)]")
                appendLine("Target a clean, standard GitHub repository structure: Gradle Kotlin DSL (settings.gradle.kts, build.gradle.kts, app/build.gradle.kts), Kotlin + Jetpack Compose/Material3 (or modern Android structure), a ready-to-run .github/workflows/build.yml APK workflow, and a clean .gitignore (ignoring build/, .gradle/, *.apk, *.aab, *.jks, *.keystore). Do NOT attempt heavy Gradle compilation inside Termux — generate complete, clean source files ready to push to GitHub.")
            } else {
                appendLine("[BUILD MODE: LOCAL APK-FRIENDLY (DIRECT TERMUX BUILD)]")
                appendLine("Target a fast, install-ready Pure Java Android APK compiled directly on-device via Termux (zero Gradle, zero Kotlin, zero AndroidX). For any new app, FIRST run 'bash /storage/emulated/0/.ggcode_tools/newapp.sh <pkg> \"<AppName>\"' — it scaffolds AndroidManifest.xml, adaptive vector icon, themes, debug keystore, and a verified working build.sh (root classes.dex + ZIP_STORED resources.arsc + zipalign_py.py + apksigner + check_apk.py) in 1 step. Put pure-Java logic in <Name>Engine.java (zero android.* imports, testable with plain javac && java) and UI in MainActivity.java (set includeFontPadding(false) and flexible layout_weight so large display numbers never clip). For scripts >400 chars, save via write_file and run bash/python3 instead of long inline heredocs.")
            }
            if (apkSkillEnabled) {
                appendLine("Built-in APK Toolkit is pre-installed at /storage/emulated/0/.ggcode_tools/ (apkbuild.sh, zipalign_py.py, sanitize_res.py, strip_split_attrs.py, check_apk.py). Note: Termux has no native zipalign binary and requires --aapt /data/data/com.termux/files/usr/bin/aapt2; use 'bash /storage/emulated/0/.ggcode_tools/apkbuild.sh <decompiled_dir> <final_signed.apk> <expected_package>' to sanitize, strip App-Bundle splits, compile, 4-byte align, sign, and verify in one shot.")
            }
            val pinnedMemory = buildPinnedWorkingMemory(messages)
            if (pinnedMemory.isNotBlank()) {
                appendLine()
                appendLine(pinnedMemory)
            }
            val readMemorySummary = AgentFileTools.buildReadMemoryPromptSummary(projectPath)
            if (readMemorySummary.isNotBlank()) {
                appendLine()
                appendLine(readMemorySummary)
            }
        }

        when (reasoningEffort) {
            ReasoningEffort.LOW -> appendLine("Reasoning Effort: Low — be direct and concise.")
            ReasoningEffort.MEDIUM -> appendLine("Reasoning Effort: Medium — think carefully about edge cases before answering.")
            ReasoningEffort.HIGH -> appendLine("Reasoning Effort: High — analyze architecture, bugs, and edge cases deeply before writing code.")
            ReasoningEffort.AUTO -> Unit
        }

        val enabledSkills = activeSkills.filter { it.enabled && it.instructions.isNotBlank() }
        if (enabledSkills.isNotEmpty()) {
            appendLine("\nActive Coding Skills:")
            enabledSkills.forEach { skill ->
                appendLine("- [${skill.name}]: ${skill.instructions}")
            }
        }

        val enabledMcp = activeMcpServers.filter { it.enabled && it.url.isNotBlank() }
        if (enabledMcp.isNotEmpty()) {
            appendLine("\nConfigured Remote MCP Servers:")
            enabledMcp.forEach { mcp ->
                appendLine("- ${mcp.name}: ${mcp.url}")
            }
        }
    }.trim()

    private fun buildProviderQueue(
        primaryProvider: ApiProvider,
        allProviders: List<ApiProvider>,
        autoFallbackEnabled: Boolean,
        localServerLive: Boolean,
    ): List<ApiProvider> {
        val result = mutableListOf<ApiProvider>()
        if (primaryProvider.enabled) {
            result.add(primaryProvider)
        }
        if (autoFallbackEnabled) {
            allProviders
                .filter { it.enabled && it.id != primaryProvider.id }
                .sortedBy { it.priorityOrder }
                .forEach { candidate ->
                    if (!candidate.isLocalOffline || localServerLive) {
                        result.add(candidate)
                    }
                }
        }
        return result
    }

    private fun resolveModelForProvider(
        provider: ApiProvider,
        requestedModelId: String,
    ): String {
        if (requestedModelId.isNotBlank()) return requestedModelId
        if (provider.selectedModel.isNotBlank()) return provider.selectedModel
        if (provider.models.isNotEmpty()) return provider.models.first()
        return if (provider.isLocalOffline) "local-gguf-model" else "gpt-4o-mini"
    }

    private fun applyAuthHeader(builder: Request.Builder, provider: ApiProvider) {
        val key = provider.apiKey.trim()
        if (key.isNotEmpty() && key != "local-no-key") {
            builder.header("Authorization", "Bearer $key")
        }
    }

    private fun extractApiErrorMessage(rawBody: String): String {
        if (rawBody.isBlank()) return ""
        return runCatching {
            val obj = JsonParser.parseString(rawBody).asJsonObject
            val err = obj.get("error")
            when {
                err == null || err.isJsonNull -> rawBody.take(180)
                err.isJsonObject -> err.asJsonObject.get("message")?.asString ?: rawBody.take(180)
                else -> err.asString
            }
        }.getOrElse { rawBody.take(180) }
    }

    private class HttpStatusException(val code: Int, message: String) : IOException(message)

    private class PartialToolCall {
        var id: String = ""
        val name = StringBuilder()
        val arguments = StringBuilder()
        var extraContent: JsonObject? = null
    }

    private class StreamingThinkTagSplitter {
        private var inThink = false
        private val pending = StringBuilder()

        fun feed(chunk: String): Pair<String, String> {
            pending.append(chunk)
            val thoughtOut = StringBuilder()
            val contentOut = StringBuilder()

            while (pending.isNotEmpty()) {
                val targetTag = if (inThink) "</think>" else "<think>"
                val foundIndex = pending.indexOf(targetTag)
                if (foundIndex >= 0) {
                    val before = pending.substring(0, foundIndex)
                    if (inThink) thoughtOut.append(before) else contentOut.append(before)
                    pending.delete(0, foundIndex + targetTag.length)
                    inThink = !inThink
                } else {
                    val keepLen = trailingPartialTagLength(pending, targetTag)
                    val safeLen = pending.length - keepLen
                    if (safeLen > 0) {
                        val safeText = pending.substring(0, safeLen)
                        if (inThink) thoughtOut.append(safeText) else contentOut.append(safeText)
                        pending.delete(0, safeLen)
                    }
                    break
                }
            }
            return thoughtOut.toString() to contentOut.toString()
        }

        fun flush(): Pair<String, String> {
            if (pending.isEmpty()) return "" to ""
            val remaining = pending.toString()
            pending.clear()
            return if (inThink) remaining to "" else "" to remaining
        }

        private fun trailingPartialTagLength(buffer: CharSequence, tag: String): Int {
            val maxCheck = minOf(buffer.length, tag.length - 1)
            for (len in maxCheck downTo 1) {
                var matched = true
                for (i in 0 until len) {
                    if (buffer[buffer.length - len + i] != tag[i]) {
                        matched = false
                        break
                    }
                }
                if (matched) return len
            }
            return 0
        }
    }
}
