package com.example.network

import android.content.Context
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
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

    @Volatile
    private var cachedUser: String = ""

    @Volatile
    private var cachedToken: String = ""

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val ignoredDirs = setOf(".git", ".gradle", "build", "node_modules", ".idea")

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    fun getCachedToken(): String = cachedToken
    fun getCachedUser(): String = cachedUser

    fun saveCredentials(context: Context, username: String, token: String) {
        val u = username.trim()
        val t = token.trim()
        cachedUser = u
        cachedToken = t
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_USER, u)
            .putString(KEY_TOKEN, t)
            .apply()
    }

    fun loadCredentials(context: Context): Pair<String, String> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val user = prefs.getString(KEY_USER, "") ?: ""
        val token = prefs.getString(KEY_TOKEN, "") ?: ""
        if (user.isNotBlank()) cachedUser = user
        if (token.isNotBlank()) cachedToken = token
        return Pair(user, token)
    }

    fun clearCredentials(context: Context) {
        cachedUser = ""
        cachedToken = ""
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
                cachedUser = login
                cachedToken = cleanToken
                login
            }
        }
    }

    // --- 1-Commit Atomic Push via Git Trees API ---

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
            cachedUser = cleanUser
            cachedToken = cleanToken

            if (cleanUser.isEmpty() || cleanRepo.isEmpty() || cleanToken.isEmpty()) {
                throw IOException("GitHub account connected nahi hai ya repo name khali hai.")
            }

            val rootDir = File(projectPath)
            if (!rootDir.exists() || !rootDir.isDirectory) {
                throw IOException("Project folder nahi mila: $projectPath")
            }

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

            val filesToUpload = ArrayList<File>()
            collectFiles(rootDir, filesToUpload)

            if (filesToUpload.isEmpty()) {
                throw IOException("Project folder mein upload karne ke liye koi file nahi hai.")
            }

            // Check if main branch already exists; if repo is empty, seed with first file
            var headCommitSha = getBranchHeadSha(cleanUser, cleanRepo, "main", cleanToken)
            val remainingFiles = if (headCommitSha == null) {
                val firstFile = filesToUpload.first()
                val firstRelPath = firstFile.absolutePath
                    .removePrefix(rootDir.absolutePath)
                    .trimStart('/', '\\')
                    .replace('\\', '/')

                withContext(Dispatchers.Main) {
                    onProgress("Initializing repo with $firstRelPath...")
                }

                val encodedFirst = Base64.encodeToString(firstFile.readBytes(), Base64.NO_WRAP)
                val initJson = JSONObject()
                    .put("message", "Initialize project via GG Code")
                    .put("content", encodedFirst)
                    .put("branch", "main")

                val initReq = Request.Builder()
                    .url("https://api.github.com/repos/$cleanUser/$cleanRepo/contents/$firstRelPath")
                    .header("Authorization", "Bearer $cleanToken")
                    .header("Accept", "application/vnd.github+json")
                    .put(initJson.toString().toRequestBody(jsonMediaType))
                    .build()

                client.newCall(initReq).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        throw IOException("Repo init fail on $firstRelPath (HTTP ${resp.code})")
                    }
                    val respObj = JSONObject(resp.body?.string().orEmpty())
                    headCommitSha = respObj.optJSONObject("commit")?.optString("sha")
                        ?: getBranchHeadSha(cleanUser, cleanRepo, "main", cleanToken)
                }
                filesToUpload.drop(1)
            } else {
                filesToUpload
            }

            if (remainingFiles.isNotEmpty() && !headCommitSha.isNullOrBlank()) {
                val treeArray = JSONArray()
                var idx = 0
                for (file in remainingFiles) {
                    idx++
                    val relPath = file.absolutePath
                        .removePrefix(rootDir.absolutePath)
                        .trimStart('/', '\\')
                        .replace('\\', '/')

                    withContext(Dispatchers.Main) {
                        onProgress("Preparing ($idx/${remainingFiles.size}): $relPath")
                    }

                    val blobReqBody = JSONObject()
                        .put("content", Base64.encodeToString(file.readBytes(), Base64.NO_WRAP))
                        .put("encoding", "base64")
                        .toString()
                        .toRequestBody(jsonMediaType)

                    val blobReq = Request.Builder()
                        .url("https://api.github.com/repos/$cleanUser/$cleanRepo/git/blobs")
                        .header("Authorization", "Bearer $cleanToken")
                        .header("Accept", "application/vnd.github+json")
                        .post(blobReqBody)
                        .build()

                    val blobSha = client.newCall(blobReq).execute().use { resp ->
                        if (!resp.isSuccessful) {
                            throw IOException("Blob upload fail on $relPath (HTTP ${resp.code})")
                        }
                        JSONObject(resp.body?.string().orEmpty()).getString("sha")
                    }

                    treeArray.put(
                        JSONObject()
                            .put("path", relPath)
                            .put("mode", "100644")
                            .put("type", "blob")
                            .put("sha", blobSha),
                    )
                }

                withContext(Dispatchers.Main) {
                    onProgress("Creating single atomic commit (${remainingFiles.size} files)...")
                }

                val baseTreeSha = getCommitTreeSha(cleanUser, cleanRepo, headCommitSha!!, cleanToken)
                val treeBodyJson = JSONObject().put("tree", treeArray)
                if (!baseTreeSha.isNullOrBlank()) {
                    treeBodyJson.put("base_tree", baseTreeSha)
                }

                val treeReq = Request.Builder()
                    .url("https://api.github.com/repos/$cleanUser/$cleanRepo/git/trees")
                    .header("Authorization", "Bearer $cleanToken")
                    .header("Accept", "application/vnd.github+json")
                    .post(treeBodyJson.toString().toRequestBody(jsonMediaType))
                    .build()

                val newTreeSha = client.newCall(treeReq).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        throw IOException("Tree create fail (HTTP ${resp.code})")
                    }
                    JSONObject(resp.body?.string().orEmpty()).getString("sha")
                }

                val commitBodyJson = JSONObject()
                    .put("message", "Push ${filesToUpload.size} project files via GG Code")
                    .put("tree", newTreeSha)
                    .put("parents", JSONArray().put(headCommitSha))

                val commitReq = Request.Builder()
                    .url("https://api.github.com/repos/$cleanUser/$cleanRepo/git/commits")
                    .header("Authorization", "Bearer $cleanToken")
                    .header("Accept", "application/vnd.github+json")
                    .post(commitBodyJson.toString().toRequestBody(jsonMediaType))
                    .build()

                val newCommitSha = client.newCall(commitReq).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        throw IOException("Commit create fail (HTTP ${resp.code})")
                    }
                    JSONObject(resp.body?.string().orEmpty()).getString("sha")
                }

                val refBodyJson = JSONObject()
                    .put("sha", newCommitSha)
                    .put("force", true)

                val refReq = Request.Builder()
                    .url("https://api.github.com/repos/$cleanUser/$cleanRepo/git/refs/heads/main")
                    .header("Authorization", "Bearer $cleanToken")
                    .header("Accept", "application/vnd.github+json")
                    .patch(refBodyJson.toString().toRequestBody(jsonMediaType))
                    .build()

                client.newCall(refReq).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        throw IOException("Branch update fail (HTTP ${resp.code})")
                    }
                }
            }

            "https://github.com/$cleanUser/$cleanRepo"
        }
    }

    // --- REA Tool 1: Browse GitHub Repo Tree & Read Files ---

    fun readGitHubRepo(
        repoInput: String,
        subPath: String = "",
        branch: String = "",
        token: String = cachedToken,
    ): Result<String> = runCatching {
        val parsed = parseRepoTarget(repoInput, subPath, branch)
        val owner = parsed.first
        val repo = parsed.second
        val targetPath = parsed.third
        val targetBranch = parsed.fourth

        val encodedPath = targetPath.trim('/').split("/")
            .filter { it.isNotEmpty() }
            .joinToString("/")
        val baseUrl = if (encodedPath.isEmpty()) {
            "https://api.github.com/repos/$owner/$repo/contents"
        } else {
            "https://api.github.com/repos/$owner/$repo/contents/$encodedPath"
        }
        val finalUrl = if (targetBranch.isNotBlank()) {
            "$baseUrl?ref=$targetBranch"
        } else {
            baseUrl
        }

        val reqBuilder = Request.Builder()
            .url(finalUrl)
            .header("Accept", "application/vnd.github+json")
            .get()
        if (token.isNotBlank()) {
            reqBuilder.header("Authorization", "Bearer ${token.trim()}")
        }

        client.newCall(reqBuilder.build()).execute().use { resp ->
            val rawBody = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IOException("GitHub API error (${resp.code}) for $owner/$repo/$encodedPath: ${rawBody.take(240)}")
            }

            val trimmed = rawBody.trim()
            if (trimmed.startsWith("[")) {
                val arr = JSONArray(trimmed)
                buildString {
                    appendLine("GitHub Directory: $owner/$repo/${encodedPath.ifEmpty { "(root)" }} (${arr.length()} items)")
                    for (i in 0 until arr.length()) {
                        val item = arr.getJSONObject(i)
                        val type = item.optString("type", "file")
                        val name = item.optString("name", "")
                        val path = item.optString("path", name)
                        val size = item.optLong("size", 0L)
                        if (type == "dir") {
                            appendLine("[DIR]  $path/")
                        } else {
                            appendLine("[FILE] $path ($size bytes)")
                        }
                    }
                }.trimEnd()
            } else {
                val obj = JSONObject(trimmed)
                val path = obj.optString("path", encodedPath)
                val encoding = obj.optString("encoding", "")
                val contentStr = if (encoding == "base64") {
                    val b64 = obj.optString("content", "").replace("\n", "").replace("\r", "")
                    String(Base64.decode(b64, Base64.DEFAULT), Charsets.UTF_8)
                } else {
                    val dlUrl = obj.optString("download_url", "")
                    if (dlUrl.isNotBlank()) {
                        fetchRawUrl(dlUrl, token)
                    } else {
                        obj.optString("content", "")
                    }
                }

                val lines = contentStr.lines()
                buildString {
                    appendLine("GitHub File: $owner/$repo/$path (${lines.size} lines)")
                    for (i in lines.indices) {
                        val lineText = "${i + 1} | ${lines[i]}\n"
                        if (length + lineText.length > 26_000) {
                            append("... (truncated at 26,000 chars)")
                            break
                        }
                        append(lineText)
                    }
                }.trimEnd()
            }
        }
    }

    // --- REA Tool 2: Read GitHub Actions Build Runs & Error Logs ---

    fun readGitHubActionsLogs(
        repoInput: String,
        runId: Long? = null,
        token: String = cachedToken,
    ): Result<String> = runCatching {
        val (owner, repo, _, _) = parseRepoTarget(repoInput, "", "")
        val runsUrl = "https://api.github.com/repos/$owner/$repo/actions/runs?per_page=5"
        val runsReq = Request.Builder()
            .url(runsUrl)
            .header("Accept", "application/vnd.github+json")
            .apply {
                if (token.isNotBlank()) header("Authorization", "Bearer ${token.trim()}")
            }
            .get()
            .build()

        val runsJson = client.newCall(runsReq).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IOException("Failed to fetch Actions runs (${resp.code}): ${body.take(220)}")
            }
            JSONObject(body)
        }

        val runsArr = runsJson.optJSONArray("workflow_runs") ?: JSONArray()
        if (runsArr.length() == 0) {
            return@runCatching "No GitHub Actions workflow runs found for $owner/$repo."
        }

        val summary = StringBuilder()
        summary.appendLine("Recent GitHub Actions Runs for $owner/$repo:")
        var targetRunId: Long? = runId

        for (i in 0 until runsArr.length()) {
            val r = runsArr.getJSONObject(i)
            val id = r.getLong("id")
            val name = r.optString("name", "Workflow")
            val status = r.optString("status", "")
            val conclusion = r.optString("conclusion", "pending")
            val title = r.optString("display_title", "")
            summary.appendLine("- Run #$id | $name | status=$status | conclusion=$conclusion | $title")
            if (targetRunId == null && (conclusion == "failure" || i == 0)) {
                targetRunId = id
            }
        }

        if (targetRunId == null) return@runCatching summary.toString().trimEnd()

        val jobsUrl = "https://api.github.com/repos/$owner/$repo/actions/runs/$targetRunId/jobs"
        val jobsReq = Request.Builder()
            .url(jobsUrl)
            .header("Accept", "application/vnd.github+json")
            .apply {
                if (token.isNotBlank()) header("Authorization", "Bearer ${token.trim()}")
            }
            .get()
            .build()

        val jobsJson = client.newCall(jobsReq).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                return@runCatching "$summary\n(Could not read jobs for run $targetRunId: HTTP ${resp.code})"
            }
            JSONObject(body)
        }

        val jobsArr = jobsJson.optJSONArray("jobs") ?: JSONArray()
        var targetJobId: Long? = null
        summary.appendLine("\nJobs in Run #$targetRunId:")
        for (i in 0 until jobsArr.length()) {
            val job = jobsArr.getJSONObject(i)
            val jId = job.getLong("id")
            val jName = job.optString("name", "job")
            val jConc = job.optString("conclusion", "")
            summary.appendLine("  * Job #$jId ($jName): $jConc")
            if (targetJobId == null && (jConc == "failure" || i == 0)) {
                targetJobId = jId
            }
            val steps = job.optJSONArray("steps") ?: JSONArray()
            for (s in 0 until steps.length()) {
                val step = steps.getJSONObject(s)
                if (step.optString("conclusion") == "failure") {
                    summary.appendLine("    [FAILED STEP] ${step.optString("name")}")
                }
            }
        }

        if (targetJobId != null) {
            val logUrl = "https://api.github.com/repos/$owner/$repo/actions/jobs/$targetJobId/logs"
            val logReq = Request.Builder()
                .url(logUrl)
                .header("Accept", "application/vnd.github+json")
                .apply {
                    if (token.isNotBlank()) header("Authorization", "Bearer ${token.trim()}")
                }
                .get()
                .build()

            client.newCall(logReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    val fullLog = resp.body?.string().orEmpty()
                    val logLines = fullLog.lines()
                    val errorIdx = logLines.indexOfFirst { line ->
                        line.contains("FAILURE:", ignoreCase = true) ||
                            line.contains("* What went wrong:", ignoreCase = true) ||
                            line.contains("e: file://", ignoreCase = true) ||
                            line.contains("Execution failed for task", ignoreCase = true) ||
                            line.contains("Unresolved reference", ignoreCase = true)
                    }
                    val snippet = if (errorIdx >= 0) {
                        val start = (errorIdx - 8).coerceAtLeast(0)
                        val end = (errorIdx + 45).coerceAtMost(logLines.size)
                        logLines.subList(start, end).joinToString("\n")
                    } else {
                        logLines.takeLast(65).joinToString("\n")
                    }
                    summary.appendLine("\n--- Build Log Excerpt (Job #$targetJobId) ---")
                    summary.appendLine(snippet.take(14_000))
                } else {
                    summary.appendLine("\n(Job log download returned HTTP ${resp.code} — ensure GitHub token has 'repo' and 'workflow' scopes)")
                }
            }
        }

        summary.toString().trimEnd()
    }

    private fun parseRepoTarget(
        repoInput: String,
        subPath: String,
        branch: String,
    ): Quadruple<String, String, String, String> {
        var clean = repoInput.trim().removeSuffix("/")
        var extractedBranch = branch.trim()
        var extractedPath = subPath.trim()

        if (clean.startsWith("http://") || clean.startsWith("https://")) {
            clean = clean.substringAfter("github.com/").trim('/')
        }
        if (clean.endsWith(".git")) {
            clean = clean.removeSuffix(".git")
        }

        val parts = clean.split("/").filter { it.isNotEmpty() }
        val owner = if (parts.size >= 2) {
            parts[0]
        } else {
            cachedUser.ifBlank { error("Specify repository as 'owner/repo' or full GitHub URL.") }
        }
        val repo = if (parts.size >= 2) {
            parts[1]
        } else {
            parts.firstOrNull() ?: error("Invalid repository name.")
        }

        if (parts.size >= 4 && (parts[2] == "tree" || parts[2] == "blob")) {
            if (extractedBranch.isEmpty()) extractedBranch = parts[3]
            if (extractedPath.isEmpty() && parts.size > 4) {
                extractedPath = parts.drop(4).joinToString("/")
            }
        } else if (parts.size > 2 && extractedPath.isEmpty()) {
            extractedPath = parts.drop(2).joinToString("/")
        }

        return Quadruple(owner, repo, extractedPath, extractedBranch)
    }

    private fun fetchRawUrl(url: String, token: String): String {
        val req = Request.Builder()
            .url(url)
            .apply {
                if (token.isNotBlank()) header("Authorization", "Bearer ${token.trim()}")
            }
            .get()
            .build()
        return client.newCall(req).execute().use { resp ->
            resp.body?.string().orEmpty()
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

    private fun getBranchHeadSha(user: String, repo: String, branch: String, token: String): String? {
        val req = Request.Builder()
            .url("https://api.github.com/repos/$user/$repo/git/ref/heads/$branch")
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/vnd.github+json")
            .get()
            .build()
        return runCatching {
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    JSONObject(resp.body?.string().orEmpty())
                        .optJSONObject("object")
                        ?.optString("sha")
                        ?.takeIf { it.isNotBlank() }
                } else {
                    null
                }
            }
        }.getOrNull()
    }

    private fun getCommitTreeSha(user: String, repo: String, commitSha: String, token: String): String? {
        val req = Request.Builder()
            .url("https://api.github.com/repos/$user/$repo/git/commits/$commitSha")
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/vnd.github+json")
            .get()
            .build()
        return runCatching {
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    JSONObject(resp.body?.string().orEmpty())
                        .optJSONObject("tree")
                        ?.optString("sha")
                        ?.takeIf { it.isNotBlank() }
                } else {
                    null
                }
            }
        }.getOrNull()
    }

    private data class Quadruple<A, B, C, D>(
        val first: A,
        val second: B,
        val third: C,
        val fourth: D,
    )
}
