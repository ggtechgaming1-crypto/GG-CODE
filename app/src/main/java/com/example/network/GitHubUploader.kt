package com.example.network

import android.content.Context
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

object GitHubUploader {

    const val TOKEN_CREATE_URL =
        "https://github.com/settings/tokens/new?description=GG+Code+App&scopes=repo,workflow"

    private const val PREFS_NAME = "gg_github_prefs"
    private const val KEY_USER = "gh_user"
    private const val KEY_TOKEN = "gh_token"

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val ignoredDirs = setOf(".git", ".gradle", "build", "node_modules", ".idea")

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    fun saveCredentials(context: Context, username: String, token: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_USER, username.trim())
            .putString(KEY_TOKEN, token.trim())
            .apply()
    }

    fun loadCredentials(context: Context): Pair<String, String> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val user = prefs.getString(KEY_USER, "") ?: ""
        val token = prefs.getString(KEY_TOKEN, "") ?: ""
        return Pair(user, token)
    }

    fun clearCredentials(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().clear().apply()
    }

    suspend fun fetchUsername(token: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanToken = token.trim()
            if (cleanToken.isEmpty()) throw IOException("Token khali hai.")

            val request = Request.Builder()
                .url("https://api.github.com/user")
                .header("Authorization", "Bearer $cleanToken")
                .header("Accept", "application/vnd.github+json")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                val bodyStr = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IOException("Invalid Token (HTTP ${response.code})")
                }
                val json = JSONObject(bodyStr)
                val login = json.optString("login", "")
                if (login.isBlank()) throw IOException("GitHub username nahi mila.")
                login
            }
        }
    }

    suspend fun pushProject(
        projectPath: String,
        username: String,
        repoName: String,
        token: String,
        onProgress: (String) -> Unit,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanUser = username.trim()
            val cleanRepo = repoName.trim().replace(" ", "-")
            val cleanToken = token.trim()

            if (cleanUser.isEmpty() || cleanRepo.isEmpty() || cleanToken.isEmpty()) {
                throw IOException("GitHub account connected nahi hai ya repo name khali hai.")
            }

            val rootDir = File(projectPath)
            if (!rootDir.exists() || !rootDir.isDirectory) {
                throw IOException("Project folder nahi mila: $projectPath")
            }

            // 1. Create repository if it does not exist
            withContext(Dispatchers.Main) { onProgress("Repository check/create ho rahi hai...") }
            val createRepoBody = JSONObject()
                .put("name", cleanRepo)
                .put("private", false)
                .put("auto_init", false)
                .toString()
                .toRequestBody(jsonMediaType)

            val createReq = Request.Builder()
                .url("https://api.github.com/user/repos")
                .header("Authorization", "Bearer $cleanToken")
                .header("Accept", "application/vnd.github+json")
                .post(createRepoBody)
                .build()

            client.newCall(createReq).execute().use { resp ->
                if (!resp.isSuccessful && resp.code != 422) {
                    throw IOException("Repo create fail (HTTP ${resp.code})")
                }
            }

            // 2. Collect project files
            val filesToUpload = ArrayList<File>()
            collectFiles(rootDir, filesToUpload)

            if (filesToUpload.isEmpty()) {
                throw IOException("Project folder mein upload karne ke liye koi file nahi hai.")
            }

            // 3. Upload files one by one
            var uploadedCount = 0
            for (file in filesToUpload) {
                val relPath = file.absolutePath
                    .removePrefix(rootDir.absolutePath)
                    .trimStart('/', '\\')
                    .replace('\\', '/')

                uploadedCount++
                withContext(Dispatchers.Main) {
                    onProgress("Uploading ($uploadedCount/${filesToUpload.size}): $relPath")
                }

                val existingSha = getFileSha(cleanUser, cleanRepo, relPath, cleanToken)
                val encodedContent = Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)

                val putJson = JSONObject()
                    .put("message", "Upload $relPath via GG Code")
                    .put("content", encodedContent)
                if (existingSha != null) {
                    putJson.put("sha", existingSha)
                }

                val putReq = Request.Builder()
                    .url("https://api.github.com/repos/$cleanUser/$cleanRepo/contents/$relPath")
                    .header("Authorization", "Bearer $cleanToken")
                    .header("Accept", "application/vnd.github+json")
                    .put(putJson.toString().toRequestBody(jsonMediaType))
                    .build()

                client.newCall(putReq).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        throw IOException("Upload fail on $relPath (HTTP ${resp.code})")
                    }
                }
            }

            "https://github.com/$cleanUser/$cleanRepo"
        }
    }

    private fun collectFiles(dir: File, out: MutableList<File>) {
        val children = dir.listFiles() ?: return
        for (child in children) {
            if (child.isDirectory) {
                if (child.name !in ignoredDirs) {
                    collectFiles(child, out)
                }
            } else if (child.isFile && child.length() <= 2 * 1024 * 1024L) {
                out.add(child)
            }
        }
    }

    private fun getFileSha(user: String, repo: String, path: String, token: String): String? {
        val req = Request.Builder()
            .url("https://api.github.com/repos/$user/$repo/contents/$path")
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/vnd.github+json")
            .get()
            .build()

        return try {
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val body = resp.body?.string().orEmpty()
                    JSONObject(body).optString("sha").takeIf { it.isNotBlank() }
                } else {
                    null
                }
            }
        } catch (_: Exception) {
            null
        }
    }
}
