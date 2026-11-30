package com.example.network

import android.content.Context
import android.util.Base64
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.util.concurrent.TimeUnit

object GitHubUploader {

    private const val PREFS_NAME = "ggcode_github_prefs"
    private const val KEY_TOKEN = "gh_token"
    private const val KEY_USERNAME = "gh_username"
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val ignoredDirs = setOf(".git", ".gradle", "build", "node_modules", ".idea", "__pycache__", ".cxx")

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    fun loadCredentials(context: Context): Pair<String, String> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return (prefs.getString(KEY_USERNAME, "") ?: "") to (prefs.getString(KEY_TOKEN, "") ?: "")
    }

    fun saveCredentials(context: Context, username: String, token: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_USERNAME, username.trim())
            .putString(KEY_TOKEN, token.trim())
            .apply()
    }

    suspend fun pushProject(
        projectPath: String,
        username: String,
        repoName: String,
        token: String,
        isPrivate: Boolean = false,
        onProgress: (String) -> Unit,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanUser = username.trim()
            val cleanRepo = repoName.trim().replace(" ", "-")
            val cleanToken = token.trim()

            require(cleanUser.isNotBlank() && cleanRepo.isNotBlank() && cleanToken.isNotBlank()) {
                "Username, Repo Name aur GitHub Token teeno zaroori hain."
            }

            val rootDir = File(projectPath)
            require(rootDir.exists() && rootDir.isDirectory) {
                "Project folder nahi mila: $projectPath"
            }

            onProgress("Checking / creating repository '$cleanRepo'...")
            ensureRepoExists(cleanUser, cleanRepo, cleanToken, isPrivate)

            val filesToUpload = mutableListOf<File>()
            fun collect(dir: File) {
                dir.listFiles()?.forEach { child ->
                    if (child.isDirectory) {
                        if (child.name !in ignoredDirs) collect(child)
                    } else if (child.length() <= 5 * 1024 * 1024) {
                        filesToUpload.add(child)
                    }
                }
            }
            collect(rootDir)
            require(filesToUpload.isNotEmpty()) { "Project folder mein upload karne ke liye koi file nahi mili." }

            var uploaded = 0
            for (file in filesToUpload) {
                val relPath = file.relativeTo(rootDir).path.replace('\\', '/')
                uploaded++
                onProgress("Uploading ($uploaded/${filesToUpload.size}): $relPath")
                uploadSingleFile(cleanUser, cleanRepo, cleanToken, relPath, file.readBytes())
            }

            "Success! $uploaded files uploaded to https://github.com/$cleanUser/$cleanRepo"
        }
    }

    private fun ensureRepoExists(owner: String, repo: String, token: String, isPrivate: Boolean) {
        val checkReq = Request.Builder()
            .url("https://api.github.com/repos/$owner/$repo")
            .get()
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/vnd.github+json")
            .build()

        client.newCall(checkReq).execute().use { resp ->
            if (resp.isSuccessful) return
        }

        val bodyJson = JsonObject().apply {
            addProperty("name", repo)
            addProperty("private", isPrivate)
            addProperty("auto_init", false)
        }
        val createReq = Request.Builder()
            .url("https://api.github.com/user/repos")
            .post(bodyJson.toString().toRequestBody(jsonMediaType))
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/vnd.github+json")
            .build()

        client.newCall(createReq).execute().use { resp ->
            if (!resp.isSuccessful && resp.code != 422) {
                error("Repo create failed (${resp.code}): ${resp.body?.string()?.take(180)}")
            }
        }
    }

    private fun uploadSingleFile(
        owner: String,
        repo: String,
        token: String,
        relPath: String,
        bytes: ByteArray,
    ) {
        val url = "https://api.github.com/repos/$owner/$repo/contents/$relPath"
        var existingSha: String? = null

        val getReq = Request.Builder()
            .url(url)
            .get()
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/vnd.github+json")
            .build()

        client.newCall(getReq).execute().use { resp ->
            if (resp.isSuccessful) {
                val body = resp.body?.string().orEmpty()
                existingSha = runCatching {
                    JsonParser.parseString(body).asJsonObject.get("sha")?.asString
                }.getOrNull()
            }
        }

        val putJson = JsonObject().apply {
            addProperty("message", "Update $relPath via GG Code")
            addProperty("content", Base64.encodeToString(bytes, Base64.NO_WRAP))
            if (!existingSha.isNullOrBlank()) {
                addProperty("sha", existingSha)
            }
        }

        val putReq = Request.Builder()
            .url(url)
            .put(putJson.toString().toRequestBody(jsonMediaType))
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/vnd.github+json")
            .build()

        client.newCall(putReq).execute().use { resp ->
            if (!resp.isSuccessful) {
                error("Failed to upload $relPath (${resp.code}): ${resp.body?.string()?.take(160)}")
            }
        }
    }
}
