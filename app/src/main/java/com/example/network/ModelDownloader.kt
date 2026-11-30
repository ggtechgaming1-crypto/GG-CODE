package com.example.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class CatalogModel(
    val id: String,
    val name: String,
    val subtitle: String,
    val sizeLabel: String,
    val fileName: String,
    val downloadUrl: String,
    val tag: String = "Coding",
)

data class ModelDownloadState(
    val isDownloading: Boolean = false,
    val progress: Float = 0f,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val error: String? = null,
)

data class DownloadMap(
    val items: Map<String, ModelDownloadState> = emptyMap(),
) {
    operator fun get(id: String): ModelDownloadState? = items[id]
}

object ModelDownloader {

    val modelsDir: File = File("/storage/emulated/0/LLM")

    val defaultCatalog: List<CatalogModel> = listOf(
        CatalogModel(
            id = "qwen25-coder-3b",
            name = "Qwen2.5 Coder 3B",
            subtitle = "Fast coding · No thinking delay (Recommended)",
            sizeLabel = "2.10 GB",
            fileName = "qwen2.5-coder-3b-instruct-q4_k_m.gguf",
            downloadUrl = "https://huggingface.co/Qwen/Qwen2.5-Coder-3B-Instruct-GGUF/resolve/main/qwen2.5-coder-3b-instruct-q4_k_m.gguf",
            tag = "Best for Coding",
        ),
        CatalogModel(
            id = "qwen25-coder-1.5b",
            name = "Qwen2.5 Coder 1.5B",
            subtitle = "Ultra fast · Low RAM phones ke liye",
            sizeLabel = "1.12 GB",
            fileName = "qwen2.5-coder-1.5b-instruct-q4_k_m.gguf",
            downloadUrl = "https://huggingface.co/Qwen/Qwen2.5-Coder-1.5B-Instruct-GGUF/resolve/main/qwen2.5-coder-1.5b-instruct-q4_k_m.gguf",
            tag = "Super Fast",
        ),
        CatalogModel(
            id = "qwen3-4b",
            name = "Qwen3 4B",
            subtitle = "Smart reasoning + coding (/no_think supported)",
            sizeLabel = "2.50 GB",
            fileName = "Qwen3-4B-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/Qwen/Qwen3-4B-GGUF/resolve/main/Qwen3-4B-Q4_K_M.gguf",
            tag = "Reasoning",
        ),
        CatalogModel(
            id = "qwen25-coder-7b",
            name = "Qwen2.5 Coder 7B",
            subtitle = "Heavy coding accuracy · 12GB+ RAM recommended",
            sizeLabel = "4.68 GB",
            fileName = "qwen2.5-coder-7b-instruct-q4_k_m.gguf",
            downloadUrl = "https://huggingface.co/Qwen/Qwen2.5-Coder-7B-Instruct-GGUF/resolve/main/qwen2.5-coder-7b-instruct-q4_k_m.gguf",
            tag = "Pro Coding",
        ),
    )

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val activeCalls = ConcurrentHashMap<String, Call>()

    private val _downloads = MutableStateFlow(DownloadMap())
    val downloads = _downloads.asStateFlow()

    private fun setState(modelId: String, state: ModelDownloadState) {
        val current = HashMap(_downloads.value.items)
        current[modelId] = state
        _downloads.value = DownloadMap(current)
    }

    private fun removeState(modelId: String) {
        val current = HashMap(_downloads.value.items)
        current.remove(modelId)
        _downloads.value = DownloadMap(current)
    }

    fun getDownloadedFiles(): List<File> {
        if (!modelsDir.exists()) return emptyList()
        return modelsDir.listFiles()
            ?.filter { file ->
                file.isFile &&
                    file.name.endsWith(".gguf", ignoreCase = true) &&
                    file.length() > 1048576L
            }
            ?.sortedByDescending { it.lastModified() }
            ?: emptyList()
    }

    fun getModelFile(fileName: String): File = File(modelsDir, fileName)

    fun isDownloaded(fileName: String): Boolean {
        val file = getModelFile(fileName)
        return file.exists() && file.length() > 1048576L
    }

    fun deleteModel(fileName: String): Boolean {
        val target = getModelFile(fileName)
        val part = File(modelsDir, "$fileName.part")
        if (part.exists()) part.delete()
        return if (target.exists()) target.delete() else false
    }

    fun cancelDownload(modelId: String) {
        activeCalls.remove(modelId)?.cancel()
        removeState(modelId)
    }

    suspend fun downloadModel(model: CatalogModel): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            if (!modelsDir.exists()) {
                modelsDir.mkdirs()
            }

            val finalFile = getModelFile(model.fileName)
            val partFile = File(modelsDir, "${model.fileName}.part")
            if (partFile.exists()) partFile.delete()

            setState(model.id, ModelDownloadState(isDownloading = true, progress = 0f))

            val request = Request.Builder()
                .url(model.downloadUrl.trim())
                .get()
                .build()

            val call = client.newCall(request)
            activeCalls[model.id] = call

            try {
                call.execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IOException("Download failed (HTTP ${response.code})")
                    }

                    val body = response.body ?: throw IOException("Empty download response")
                    val totalBytes = body.contentLength()
                    var downloaded = 0L
                    var lastUpdate = 0L

                    body.byteStream().use { input ->
                        FileOutputStream(partFile).use { output ->
                            val buffer = ByteArray(65536)
                            while (true) {
                                val read = input.read(buffer)
                                if (read == -1) break
                                output.write(buffer, 0, read)
                                downloaded += read

                                val now = System.currentTimeMillis()
                                if (now - lastUpdate >= 250L) {
                                    lastUpdate = now
                                    val pct = if (totalBytes > 0L) {
                                        (downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                                    } else {
                                        0f
                                    }
                                    setState(
                                        model.id,
                                        ModelDownloadState(
                                            isDownloading = true,
                                            progress = pct,
                                            downloadedBytes = downloaded,
                                            totalBytes = totalBytes,
                                        ),
                                    )
                                }
                            }
                            output.flush()
                        }
                    }
                }

                if (finalFile.exists()) finalFile.delete()
                if (!partFile.renameTo(finalFile)) {
                    throw IOException("File save karne mein dikkat aayi.")
                }

                removeState(model.id)
                finalFile
            } catch (e: Exception) {
                if (partFile.exists()) partFile.delete()
                if (call.isCanceled()) {
                    removeState(model.id)
                } else {
                    setState(
                        model.id,
                        ModelDownloadState(
                            isDownloading = false,
                            error = e.message ?: "Download failed",
                        ),
                    )
                }
                throw e
            } finally {
                activeCalls.remove(model.id)
            }
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 MB"
        val gb = bytes / (1024.0 * 1024.0 * 1024.0)
        return if (gb >= 1.0) {
            String.format(Locale.US, "%.2f GB", gb)
        } else {
            val mb = bytes / (1024.0 * 1024.0)
            String.format(Locale.US, "%.0f MB", mb)
        }
    }
}
