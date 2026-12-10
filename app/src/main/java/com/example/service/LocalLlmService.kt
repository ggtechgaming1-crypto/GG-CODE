package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

enum class LlmServerStatus(val displayLabel: String) {
    STANDBY("Standby"),
    STARTING("Starting…"),
    LIVE("live · on-device"),
    ERROR("Error"),
}

data class LocalLlmState(
    val status: LlmServerStatus = LlmServerStatus.STANDBY,
    val modelPath: String = "",
    val modelName: String = "",
    val port: Int = DEFAULT_PORT,
    val contextSize: Int = DEFAULT_CONTEXT_SIZE,
    val threads: Int = DEFAULT_THREADS,
    val statusDetail: String = "Offline engine stopped",
    val errorMessage: String? = null,
    val recentLogs: List<String> = emptyList(),
    val startedAt: Long? = null,
) {
    val baseUrl: String
        get() = "http://127.0.0.1:$port/v1"

    val isRunningOrStarting: Boolean
        get() = status == LlmServerStatus.LIVE || status == LlmServerStatus.STARTING

    companion object {
        const val DEFAULT_PORT = 8080
        const val DEFAULT_CONTEXT_SIZE = 4096
        const val DEFAULT_THREADS = 6
    }
}

class LocalLlmService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var serverProcess: Process? = null
    private var logReaderJob: Job? = null
    private var healthMonitorJob: Job? = null
    private var processWatcherJob: Job? = null
    private val isStoppingIntentionally = AtomicBoolean(false)
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopEngineAndSelf()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                val modelPath = intent.getStringExtra(EXTRA_MODEL_PATH).orEmpty().trim()
                val port = intent.getIntExtra(EXTRA_PORT, LocalLlmState.DEFAULT_PORT)
                    .coerceIn(1024, 65535)
                val contextSize = intent.getIntExtra(EXTRA_CONTEXT_SIZE, LocalLlmState.DEFAULT_CONTEXT_SIZE)
                    .coerceIn(512, 131072)
                val threads = intent.getIntExtra(EXTRA_THREADS, LocalLlmState.DEFAULT_THREADS)
                    .coerceIn(1, 32)
                val useVulkanGpu = intent.getBooleanExtra(EXTRA_USE_VULKAN, false)
                val gpuLayers = intent.getIntExtra(EXTRA_GPU_LAYERS, 0).coerceIn(0, 999)

                promoteToForeground("Starting on-device server on 127.0.0.1:$port…")
                launchLlamaServer(
                    modelPath = modelPath,
                    port = port,
                    contextSize = contextSize,
                    threads = threads,
                    useVulkanGpu = useVulkanGpu,
                    gpuLayers = gpuLayers,
                    allowCpuFallback = useVulkanGpu,
                )
            }
            else -> {
                if (serverProcess == null || serverProcess?.isAlive != true) {
                    stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun launchLlamaServer(
        modelPath: String,
        port: Int,
        contextSize: Int,
        threads: Int,
        useVulkanGpu: Boolean = false,
        gpuLayers: Int = 0,
        allowCpuFallback: Boolean = true,
    ) {
        terminateCurrentProcess(resetToStandby = false)
        isStoppingIntentionally.set(false)

        val binaryFile = getBinaryFile(this)
        if (!binaryFile.exists()) {
            failWithError(
                modelPath = modelPath,
                port = port,
                contextSize = contextSize,
                threads = threads,
                message = "Missing binary: ${binaryFile.absolutePath}. Place your compiled libllama_server.so inside app/src/main/jniLibs/arm64-v8a/ and rebuild.",
            )
            return
        }

        if (!binaryFile.canExecute()) {
            binaryFile.setExecutable(true, false)
        }

        if (modelPath.isBlank()) {
            failWithError(
                modelPath = modelPath,
                port = port,
                contextSize = contextSize,
                threads = threads,
                message = "No .gguf model selected. Pick a local .gguf file in Settings first.",
            )
            return
        }

        val modelFile = File(modelPath)
        if (!modelFile.exists() || !modelFile.isFile) {
            failWithError(
                modelPath = modelPath,
                port = port,
                contextSize = contextSize,
                threads = threads,
                message = "Model file not found at: $modelPath",
            )
            return
        }

        if (!modelFile.canRead()) {
            failWithError(
                modelPath = modelPath,
                port = port,
                contextSize = contextSize,
                threads = threads,
                message = "Cannot read model file. Grant All Files Access in Settings.",
            )
            return
        }

        val effectiveNgl = if (useVulkanGpu) gpuLayers.coerceIn(1, 999) else 0
        val useGpuBackend = effectiveNgl > 0
        val batchSize = if (useGpuBackend) 128 else 512
        val ubatchSize = if (useGpuBackend) 64 else 256
        val safeThreads = threads.coerceIn(1, 6)
        val prefillThreads = (safeThreads + 2).coerceIn(safeThreads, 6)
        val flashAttn = if (useGpuBackend) "off" else "on"
        val backendTag = if (useGpuBackend) "GPU" else "CPU ${safeThreads}T"
        val deviceArgs = if (useGpuBackend) emptyList() else listOf("--device", "none")
        val devicePreview = if (useGpuBackend) "" else " --device none"
        val backendTag = if (useGpuBackend) "Vulkan GPU (-ngl $effectiveNgl, -b $batchSize)" else "CPU (--device none)"
        val modelName = modelFile.name
        _serverState.value = LocalLlmState(
            status = LlmServerStatus.STARTING,
            modelPath = modelFile.absolutePath,
            modelName = modelName,
            port = port,
            contextSize = contextSize,
            threads = threads,
            statusDetail = "Loading $modelName ($backendTag) on 127.0.0.1:$port…",
            errorMessage = null,
            recentLogs = listOf(
                "[$backendTag] $ ${binaryFile.name} -m ${modelFile.absolutePath} --host 127.0.0.1 --port $port -c $contextSize -t $safeThreads -tb $prefillThreads$devicePreview -ngl $effectiveNgl --jinja -fa $flashAttn -np 1 -b $batchSize -ub $ubatchSize",
            ),
            startedAt = System.currentTimeMillis(),
        )
        updateNotification("Loading $modelName on port $port…")

        serviceScope.launch {
            try {
                val command = buildList {
                    add(binaryFile.absolutePath)
                    add("-m"); add(modelFile.absolutePath)
                    add("--host"); add("127.0.0.1")
                    add("--port"); add(port.toString())
                    add("-c"); add(contextSize.toString())
                    add("-t"); add(safeThreads.toString())
                    add("-tb"); add(prefillThreads.toString())
                    addAll(deviceArgs)
                    add("-ngl"); add(effectiveNgl.toString())
                    add("--jinja")
                    add("-fa"); add(flashAttn)
                    // removed for max CPU speed: add("-ctk"); add("q8_0")
                    // removed for max CPU speed: add("-ctv"); add("q8_0")
                    // removed for max CPU speed: add("--cache-reuse"); add("256")
                    add("-np"); add("1")
                    add("-b"); add(batchSize.toString())
                    add("-ub"); add(ubatchSize.toString())
                    val kvCacheDir = java.io.File(cacheDir, "kv_cache").apply { mkdirs() }
                    LocalSlotCacheManager.configure(kvCacheDir, port)
                    // removed disk overhead: add("--slot-save-path"); add(kvCacheDir.absolutePath)
                }

                val processBuilder = ProcessBuilder(command).apply {
                    directory(filesDir)
                    redirectErrorStream(true)
                    val nativeDir = applicationInfo.nativeLibraryDir
                    val existingLdPath = environment()["LD_LIBRARY_PATH"].orEmpty()
                    environment()["LD_LIBRARY_PATH"] = if (existingLdPath.isBlank()) {
                        nativeDir
                    } else {
                        "$nativeDir:$existingLdPath"
                    }
                    if (useGpuBackend) {
                        environment()["GGML_VK_DISABLE_F16"] = "1"
                        environment()["GGML_VK_DISABLE_COOPMAT"] = "1"
                        environment()["GGML_VK_DISABLE_COOPMAT2"] = "1"
                        environment()["GGML_VK_DISABLE_INTEGER_DOT_PRODUCT"] = "1"
                    } else {
                        environment()["GGML_VK_VISIBLE_DEVICES"] = ""
                    }
                }
                acquireWakeLock()

                val process = processBuilder.start()
                serverProcess = process

                startLogReader(process, port, modelName)
                startHealthPolling(process, port, modelName)
                startProcessExitWatcher(process, modelFile.absolutePath, port, contextSize, threads, effectiveNgl > 0, allowCpuFallback)
            } catch (e: Exception) {
                failWithError(
                    modelPath = modelFile.absolutePath,
                    port = port,
                    contextSize = contextSize,
                    threads = threads,
                    message = "Failed to launch libllama_server.so: ${e.message ?: e.javaClass.simpleName}",
                )
            }
        }
    }

    private fun startLogReader(
        process: Process,
        port: Int,
        modelName: String,
    ) {
        logReaderJob?.cancel()
        logReaderJob = serviceScope.launch {
            runCatching {
                BufferedReader(InputStreamReader(process.inputStream)).use { reader ->
                    while (isActive) {
                        val line = reader.readLine() ?: break
                        appendLog(line)
                        val lower = line.lowercase()
                        if (
                            lower.contains("http server listening") ||
                            lower.contains("server is listening on")
                        ) {
                            markLive(port, modelName)
                        }
                    }
                }
            }
        }
    }

    private fun startHealthPolling(
        process: Process,
        port: Int,
        modelName: String,
    ) {
        healthMonitorJob?.cancel()
        healthMonitorJob = serviceScope.launch {
            val healthUrl = "http://127.0.0.1:$port/health"
            val modelsUrl = "http://127.0.0.1:$port/v1/models"

            while (isActive && process.isAlive) {
                val ready = probeEndpoint(healthUrl) || probeEndpoint(modelsUrl)
                if (ready) {
                    markLive(port, modelName)
                    delay(4_000L)
                } else {
                    delay(600L)
                }
            }
        }
    }

    private fun startProcessExitWatcher(
        process: Process,
        modelPath: String,
        port: Int,
        contextSize: Int,
        threads: Int,
        usedVulkanGpu: Boolean = false,
        allowCpuFallback: Boolean = false,
    ) {
        processWatcherJob?.cancel()
        processWatcherJob = serviceScope.launch {
            val exitCode = runCatching { process.waitFor() }.getOrDefault(-1)
            if (isStoppingIntentionally.get()) return@launch

            if (usedVulkanGpu && allowCpuFallback) {
                val lastLog = _serverState.value.recentLogs.lastOrNull().orEmpty()
                _serverState.value = _serverState.value.copy(
                    status = LlmServerStatus.STARTING,
                    statusDetail = "Vulkan GPU exited (code $exitCode) — auto-switching to CPU…",
                    recentLogs = (_serverState.value.recentLogs + listOf(
                        "[GG Code] Vulkan GPU failed (code $exitCode). Auto-falling back to CPU (-ngl 0)... $lastLog",
                    )).takeLast(MAX_LOG_LINES),
                )
                launchLlamaServer(
                    modelPath = modelPath,
                    port = port,
                    contextSize = contextSize,
                    threads = threads,
                    useVulkanGpu = false,
                    gpuLayers = 0,
                    allowCpuFallback = false,
                )
                return@launch
            }

            val lastLog = _serverState.value.recentLogs.lastOrNull().orEmpty()
            val errorDetail = buildString {
                append("Local LLM server exited (code $exitCode).")
                if (lastLog.isNotBlank()) {
                    append(" ")
                    append(lastLog.take(180))
                }
            }
            failWithError(
                modelPath = modelPath,
                port = port,
                contextSize = contextSize,
                threads = threads,
                message = errorDetail,
            )
        }
    }

    private fun markLive(port: Int, modelName: String) {
        val current = _serverState.value
        if (current.status == LlmServerStatus.LIVE) return

        _serverState.update { state ->
            state.copy(
                status = LlmServerStatus.LIVE,
                statusDetail = "live · on-device · 127.0.0.1:$port",
                errorMessage = null,
            )
        }
        updateNotification("live · on-device ($modelName · :$port)")
    }

    private fun probeEndpoint(urlString: String): Boolean {
        return runCatching {
            val connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 1000
                readTimeout = 1000
            }
            try {
                connection.responseCode in 200..299
            } finally {
                connection.disconnect()
            }
        }.getOrDefault(false)
    }

    private fun appendLog(line: String) {
        if (line.isBlank()) return
        _serverState.update { state ->
            val updated = (state.recentLogs + line).takeLast(MAX_LOG_LINES)
            state.copy(recentLogs = updated)
        }
    }

    private fun failWithError(
        modelPath: String,
        port: Int,
        contextSize: Int,
        threads: Int,
        message: String,
    ) {
        val previousLogs = _serverState.value.recentLogs
        _serverState.value = LocalLlmState(
            status = LlmServerStatus.ERROR,
            modelPath = modelPath,
            modelName = File(modelPath).name.takeIf { modelPath.isNotBlank() }.orEmpty(),
            port = port,
            contextSize = contextSize,
            threads = threads,
            statusDetail = "Server error",
            errorMessage = message,
            recentLogs = (previousLogs + "ERROR: $message").takeLast(MAX_LOG_LINES),
            startedAt = null,
        )
        terminateCurrentProcess(resetToStandby = false)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun stopEngineAndSelf() {
        isStoppingIntentionally.set(true)
        terminateCurrentProcess(resetToStandby = true)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun acquireWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) return
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "GGCode::LocalLlmWakeLock").apply {
                setReferenceCounted(false)
                acquire(60 * 60 * 1000L)
            }
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
            wakeLock = null
        }
    }

    private fun terminateCurrentProcess(resetToStandby: Boolean) {
        releaseWakeLock()
        healthMonitorJob?.cancel()
        healthMonitorJob = null
        logReaderJob?.cancel()
        logReaderJob = null
        processWatcherJob?.cancel()
        processWatcherJob = null

        val proc = serverProcess
        serverProcess = null
        if (proc != null) {
            runCatching {
                proc.destroy()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    if (!proc.waitFor(1500, TimeUnit.MILLISECONDS)) {
                        proc.destroyForcibly()
                    }
                } else {
                    proc.destroy()
                }
            }
        }

        if (resetToStandby) {
            _serverState.update { state ->
                state.copy(
                    status = LlmServerStatus.STANDBY,
                    statusDetail = "Offline engine stopped",
                    errorMessage = null,
                    startedAt = null,
                )
            }
        }
    }

    private fun promoteToForeground(contentText: String) {
        val notification = buildNotification(contentText)
        val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, serviceType)
    }

    private fun updateNotification(contentText: String) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.notify(NOTIFICATION_ID, buildNotification(contentText))
    }

    private fun buildNotification(contentText: String): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val stopIntent = Intent(this, LocalLlmService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("GG Code Local AI Engine")
            .setContentText(contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPendingIntent)
            .addAction(0, "Stop Server", stopPendingIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "GG Code Offline AI Engine",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Shows live status for the on-device llama.cpp server."
                setShowBadge(false)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        isStoppingIntentionally.set(true)
        terminateCurrentProcess(resetToStandby = true)
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "ggcode_local_llm_channel"
        private const val NOTIFICATION_ID = 4080
        private const val MAX_LOG_LINES = 80

        const val ACTION_START = "com.ggtech.ggcode.action.START_LOCAL_LLM"
        const val ACTION_STOP = "com.ggtech.ggcode.action.STOP_LOCAL_LLM"

        const val EXTRA_MODEL_PATH = "extra_model_path"
        const val EXTRA_PORT = "extra_port"
        const val EXTRA_CONTEXT_SIZE = "extra_context_size"
        const val EXTRA_THREADS = "extra_threads"
        const val EXTRA_USE_VULKAN = "extra_use_vulkan"
        const val EXTRA_GPU_LAYERS = "extra_gpu_layers"

        private val _serverState = MutableStateFlow(LocalLlmState())
        val serverState: StateFlow<LocalLlmState> = _serverState.asStateFlow()

        fun getBinaryFile(context: Context): File =
            File(context.applicationInfo.nativeLibraryDir, "libllama_server.so")

        fun isBinaryInstalled(context: Context): Boolean = getBinaryFile(context).exists()

        fun startServer(
            context: Context,
            modelPath: String,
            port: Int = LocalLlmState.DEFAULT_PORT,
            contextSize: Int = LocalLlmState.DEFAULT_CONTEXT_SIZE,
            threads: Int = LocalLlmState.DEFAULT_THREADS,
            useVulkanGpu: Boolean = false,
            gpuLayers: Int = 0,
        ) {
            val intent = Intent(context, LocalLlmService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_MODEL_PATH, modelPath)
                putExtra(EXTRA_PORT, port)
                putExtra(EXTRA_CONTEXT_SIZE, contextSize)
                putExtra(EXTRA_THREADS, threads)
                putExtra(EXTRA_USE_VULKAN, useVulkanGpu)
                putExtra(EXTRA_GPU_LAYERS, gpuLayers)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stopServer(context: Context) {
            val intent = Intent(context, LocalLlmService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}


object LocalSlotCacheManager {
    @Volatile
    private var cacheDir: java.io.File? = null

    @Volatile
    private var activePort: Int = 0

    private val ioScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO
    )

    fun configure(dir: java.io.File, port: Int) {
        cacheDir = dir
        activePort = port
    }

    private fun fileNameFor(sessionId: String): String {
        val safe = sessionId.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        return "session_${safe}.bin"
    }

    fun saveSessionAsync(sessionId: String) {
        val port = activePort
        if (port <= 0 || sessionId.isBlank()) return
        val fileName = fileNameFor(sessionId)
        ioScope.launch {
            postSlotAction(port, "save", fileName)
        }
    }

    fun restoreSessionAsync(sessionId: String) {
        val port = activePort
        val dir = cacheDir ?: return
        if (port <= 0 || sessionId.isBlank()) return
        val fileName = fileNameFor(sessionId)
        val file = java.io.File(dir, fileName)
        if (!file.exists() || file.length() <= 0L) return
        ioScope.launch {
            postSlotAction(port, "restore", fileName)
        }
    }

    fun deleteSessionCache(sessionId: String) {
        val dir = cacheDir ?: return
        if (sessionId.isBlank()) return
        val file = java.io.File(dir, fileNameFor(sessionId))
        ioScope.launch {
            runCatching { if (file.exists()) file.delete() }
        }
    }

    private fun postSlotAction(port: Int, action: String, fileName: String) {
        runCatching {
            val url = java.net.URL("http://127.0.0.1:$port/slots/0?action=$action")
            val conn = (url.openConnection() as java.net.HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 1000
                readTimeout = 10000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
            val payload = """{"filename":"$fileName"}""".toByteArray(Charsets.UTF_8)
            conn.outputStream.use { it.write(payload) }
            conn.responseCode
            conn.disconnect()
        }
    }
}
