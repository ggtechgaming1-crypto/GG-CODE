package com.example.ui.components

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.provider.Settings
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.ui.theme.CodeLabelStyle
import com.example.ui.theme.CodeTextStyle
import com.example.ui.theme.GGCodeTheme
import java.io.File

data class PermissionSnapshot(
    val storageGranted: Boolean,
    val notificationsGranted: Boolean,
    val batteryUnrestricted: Boolean,
    val termuxInstalled: Boolean,
    val termuxGranted: Boolean,
    val micGranted: Boolean,
) {
    val allCoreGranted: Boolean
        get() = storageGranted && notificationsGranted && batteryUnrestricted && (!termuxInstalled || termuxGranted)
}

object PermissionHelper {
    private const val PREFS_NAME = "ggcode_onboarding_prefs"
    private const val KEY_ONBOARDING_DONE = "perm_onboarding_done_v1"

    fun checkAll(context: Context): PermissionSnapshot {
        val storage = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED
        }

        val notifications = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val battery = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            pm?.isIgnoringBatteryOptimizations(context.packageName) ?: true
        } else {
            true
        }

        val termuxInstalled = runCatching {
            context.packageManager.getPackageInfo("com.termux", 0)
        }.isSuccess

        val termuxGranted = if (!termuxInstalled) {
            true
        } else {
            ContextCompat.checkSelfPermission(context, "com.termux.permission.RUN_COMMAND") ==
                PackageManager.PERMISSION_GRANTED
        }

        val mic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

        return PermissionSnapshot(
            storageGranted = storage,
            notificationsGranted = notifications,
            batteryUnrestricted = battery,
            termuxInstalled = termuxInstalled,
            termuxGranted = termuxGranted,
            micGranted = mic,
        )
    }

    fun shouldShowInitialSetup(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_ONBOARDING_DONE, false)) return false
        return !checkAll(context).allCoreGranted
    }

    fun markInitialSetupDone(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ONBOARDING_DONE, true)
            .apply()
    }

    fun openStorageSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val intent = Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(intent) }.onFailure {
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
        }
    }

    @SuppressLint("BatteryLife")
    fun openBatterySettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val intent = Intent(
                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(intent) }.onFailure {
                context.startActivity(
                    Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
        }
    }

    fun openAppDetailsSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    fun installApk(context: Context, apkFile: File): Result<Unit> = runCatching {
        require(apkFile.exists()) { "APK file not found: ${apkFile.absolutePath}" }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            val settingsIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(settingsIntent)
            error("Enable 'Allow from this source' for GG Code, then tap Install & Test again.")
        }
        val apkUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile,
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(intent)
    }

    fun findExistingApkInText(text: String): File? {
        if (!text.contains(".apk", ignoreCase = true)) return null
        val regex = Regex("(/(?:storage/emulated/0|sdcard)/[^\\s\"'`<>|]+\\.apk)", RegexOption.IGNORE_CASE)
        val matches = regex.findAll(text).map { it.groupValues[1] }.toList().asReversed()
        for (raw in matches) {
            val normalized = if (raw.startsWith("/sdcard/")) {
                "/storage/emulated/0/" + raw.removePrefix("/sdcard/")
            } else {
                raw
            }
            val file = File(normalized)
            if (file.exists() && file.isFile && file.length() > 10_000L) {
                return file
            }
        }
        return null
    }

    fun findPreviewableEntryFile(projectPath: String): File? {
        if (projectPath.isBlank()) return null
        val root = File(projectPath)
        if (!root.exists() || !root.isDirectory) return null
        val candidates = listOf(
            "index.html",
            "dist/index.html",
            "build/index.html",
            "public/index.html",
            "web/index.html",
        )
        for (rel in candidates) {
            val f = File(root, rel)
            if (f.exists() && f.isFile) return f
        }
        return root.listFiles()
            ?.filter { it.isFile && it.extension.lowercase() in setOf("html", "htm") }
            ?.maxByOrNull { it.lastModified() }
    }

    fun findLatestApkInProject(projectPath: String): File? {
        if (projectPath.isBlank()) return null
        val root = File(projectPath)
        if (!root.exists() || !root.isDirectory) return null
        return root.listFiles()
            ?.filter { it.isFile && it.extension.equals("apk", ignoreCase = true) && it.length() > 10_000L }
            ?.maxByOrNull { it.lastModified() }
    }
}

@Composable
fun FirstLaunchPermissionsScreen(
    onContinue: () -> Unit,
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    var refreshTick by remember { mutableIntStateOf(0) }
    val snapshot = remember(refreshTick) { PermissionHelper.checkAll(context) }

    DisposableEffect(context) {
        val activity = context as? ComponentActivity
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshTick++
            }
        }
        activity?.lifecycle?.addObserver(observer)
        onDispose { activity?.lifecycle?.removeObserver(observer) }
    }

    val runtimePermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { _ ->
        refreshTick++
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = scheme.background,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 640.dp),
                contentPadding = PaddingValues(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "GG Code Setup",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = scheme.onBackground,
                        )
                        Text(
                            text = "Enable these permissions so GG Code can read/write project files, run Termux builds, and keep offline AI running smoothly.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }

                item {
                    val runtimeMissing = buildList {
                        if (!snapshot.notificationsGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            add(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        if (snapshot.termuxInstalled && !snapshot.termuxGranted) {
                            add("com.termux.permission.RUN_COMMAND")
                        }
                        if (!snapshot.micGranted) {
                            add(Manifest.permission.RECORD_AUDIO)
                        }
                    }
                    if (runtimeMissing.isNotEmpty()) {
                        FilledTonalButton(
                            onClick = { runtimePermLauncher.launch(runtimeMissing.toTypedArray()) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Allow Runtime Permissions (${runtimeMissing.size})")
                        }
                    }
                }

                item {
                    AppPermissionsSectionCard(
                        snapshot = snapshot,
                        onRequestRuntime = { perms -> runtimePermLauncher.launch(perms) },
                        onRefresh = { refreshTick++ },
                    )
                }

                item {
                    Button(
                        onClick = {
                            PermissionHelper.markInitialSetupDone(context)
                            onContinue()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                    ) {
                        Text(
                            text = if (snapshot.allCoreGranted) "Continue to GG Code" else "Continue Anyway",
                            style = MaterialTheme.typography.titleSmall,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AppPermissionsSectionCard(
    snapshot: PermissionSnapshot? = null,
    onRequestRuntime: ((Array<String>) -> Unit)? = null,
    onRefresh: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val extended = GGCodeTheme.extendedColors
    var localTick by remember { mutableIntStateOf(0) }

    DisposableEffect(context) {
        val activity = context as? ComponentActivity
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                localTick++
                onRefresh?.invoke()
            }
        }
        activity?.lifecycle?.addObserver(observer)
        onDispose { activity?.lifecycle?.removeObserver(observer) }
    }

    val fallbackLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { _ ->
        localTick++
        onRefresh?.invoke()
    }

    val triggerRuntime: (Array<String>) -> Unit = onRequestRuntime ?: { perms ->
        fallbackLauncher.launch(perms)
    }

    val state = snapshot ?: remember(localTick) { PermissionHelper.checkAll(context) }

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = scheme.surfaceContainerLow,
        border = BorderStroke(1.dp, scheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Security,
                        contentDescription = null,
                        tint = scheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Column {
                        Text(
                            text = "App Permissions & System Access",
                            style = MaterialTheme.typography.titleSmall,
                            color = scheme.onSurface,
                        )
                        Text(
                            text = if (state.allCoreGranted) "All essential permissions active" else "Tap Allow on missing items",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (state.allCoreGranted) extended.liveStatus else scheme.onSurfaceVariant,
                        )
                    }
                }
                IconButton(
                    onClick = {
                        localTick++
                        onRefresh?.invoke()
                    },
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = "Refresh status",
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))

            PermissionRowItem(
                icon = Icons.Outlined.FolderOpen,
                title = "All Files Storage",
                subtitle = "Read & write /sdcard projects and APKs",
                granted = state.storageGranted,
                onAllow = { PermissionHelper.openStorageSettings(context) },
            )

            PermissionRowItem(
                icon = Icons.Outlined.NotificationsActive,
                title = "Notifications",
                subtitle = "Background LLM & build progress alerts",
                granted = state.notificationsGranted,
                onAllow = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        triggerRuntime(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                    } else {
                        PermissionHelper.openAppDetailsSettings(context)
                    }
                },
            )

            PermissionRowItem(
                icon = Icons.Outlined.BatteryChargingFull,
                title = "Unrestricted Battery",
                subtitle = "Prevent Android from killing local AI / builds",
                granted = state.batteryUnrestricted,
                onAllow = { PermissionHelper.openBatterySettings(context) },
            )

            if (state.termuxInstalled) {
                PermissionRowItem(
                    icon = Icons.Outlined.Code,
                    title = "Termux Command Bridge",
                    subtitle = "Run apktool, zipalign, apksigner & git automatically",
                    granted = state.termuxGranted,
                    onAllow = {
                        triggerRuntime(arrayOf("com.termux.permission.RUN_COMMAND"))
                    },
                )
            }

            PermissionRowItem(
                icon = Icons.Outlined.Mic,
                title = "Microphone (Voice Input)",
                subtitle = "Speak prompts hands-free in Hindi or English",
                granted = state.micGranted,
                onAllow = {
                    triggerRuntime(arrayOf(Manifest.permission.RECORD_AUDIO))
                },
            )
        }
    }
}

@Composable
private fun PermissionRowItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    granted: Boolean,
    onAllow: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val extended = GGCodeTheme.extendedColors

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (granted) extended.liveStatus else scheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        if (granted) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.CheckCircle,
                    contentDescription = "Granted",
                    tint = extended.liveStatus,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = "Granted",
                    style = MaterialTheme.typography.labelSmall,
                    color = extended.liveStatus,
                )
            }
        } else {
            FilledTonalButton(
                onClick = onAllow,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                modifier = Modifier.height(32.dp),
            ) {
                Text("Allow", style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Suppress("DEPRECATION")
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LiveWebPreviewDialog(
    code: String = "",
    title: String = "Live App Preview",
    projectFilePath: String? = null,
    onDismiss: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val extended = GGCodeTheme.extendedColors
    var mobileViewport by remember { mutableStateOf(true) }
    var reloadCounter by remember { mutableIntStateOf(0) }
    var showConsole by remember { mutableStateOf(false) }
    val consoleLogs = remember { mutableStateListOf<String>() }

    val wrappedHtml = remember(code) {
        val trimmed = code.trim()
        if (trimmed.startsWith("<!DOCTYPE", ignoreCase = true) || trimmed.startsWith("<html", ignoreCase = true)) {
            trimmed
        } else {
            "<!DOCTYPE html><html><head><meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0\"><style>body{font-family:system-ui,sans-serif;margin:16px;background:#0f172a;color:#f8fafc;}</style></head><body>\n$trimmed\n</body></html>"
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(8.dp),
            shape = RoundedCornerShape(16.dp),
            color = scheme.surface,
            border = BorderStroke(1.dp, scheme.outlineVariant),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(scheme.surfaceContainer)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Code,
                            contentDescription = null,
                            tint = scheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleSmall,
                            color = scheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        TextButton(
                            onClick = { mobileViewport = !mobileViewport },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Icon(
                                imageVector = if (mobileViewport) Icons.Outlined.PhoneAndroid else Icons.Outlined.Android,
                                contentDescription = "Toggle viewport",
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (mobileViewport) "Mobile" else "Full",
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }

                        TextButton(
                            onClick = { showConsole = !showConsole },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = "Console (${consoleLogs.size})",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (consoleLogs.any { it.startsWith("[ERROR]") }) scheme.error else scheme.onSurfaceVariant,
                            )
                        }

                        IconButton(onClick = {
                            consoleLogs.clear()
                            reloadCounter++
                        }) {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = "Reload",
                                modifier = Modifier.size(18.dp),
                            )
                        }

                        IconButton(onClick = onDismiss) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Close preview",
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(scheme.background),
                    contentAlignment = Alignment.Center,
                ) {
                    val frameModifier = if (mobileViewport) {
                        Modifier
                            .widthIn(max = 390.dp)
                            .fillMaxHeight()
                            .padding(vertical = 8.dp)
                    } else {
                        Modifier.fillMaxSize()
                    }

                    Surface(
                        modifier = frameModifier,
                        shape = if (mobileViewport) RoundedCornerShape(12.dp) else RoundedCornerShape(0.dp),
                        border = if (mobileViewport) BorderStroke(1.dp, scheme.outlineVariant) else null,
                    ) {
                        val loadTarget: (WebView) -> Unit = { wv ->
                            if (!projectFilePath.isNullOrBlank() && File(projectFilePath).exists()) {
                                wv.loadUrl("file://$projectFilePath")
                            } else {
                                wv.loadDataWithBaseURL("https://localhost/", wrappedHtml, "text/html", "UTF-8", null)
                            }
                        }
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                WebView(ctx).apply {
                                    settings.javaScriptEnabled = true
                                    settings.domStorageEnabled = true
                                    settings.allowFileAccess = true
                                    settings.allowFileAccessFromFileURLs = true
                                    settings.allowUniversalAccessFromFileURLs = true
                                    settings.cacheMode = WebSettings.LOAD_NO_CACHE
                                    settings.useWideViewPort = true
                                    settings.loadWithOverviewMode = true
                                    webViewClient = WebViewClient()
                                    webChromeClient = object : WebChromeClient() {
                                        override fun onConsoleMessage(cm: ConsoleMessage?): Boolean {
                                            if (cm != null) {
                                                val prefix = if (cm.messageLevel() == ConsoleMessage.MessageLevel.ERROR) "[ERROR]" else "[LOG]"
                                                consoleLogs.add("$prefix L${cm.lineNumber()}: ${cm.message()}")
                                                if (consoleLogs.size > 60) consoleLogs.removeAt(0)
                                            }
                                            return true
                                        }
                                    }
                                    tag = reloadCounter
                                    loadTarget(this)
                                }
                            },
                            update = { webView ->
                                if (webView.tag != reloadCounter) {
                                    webView.tag = reloadCounter
                                    loadTarget(webView)
                                }
                            },
                            onRelease = { webView ->
                                webView.stopLoading()
                                webView.loadUrl("about:blank")
                                webView.clearHistory()
                                webView.removeAllViews()
                                webView.destroy()
                            },
                        )
                    }
                }

                if (showConsole) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp)
                            .background(extended.codeBlockBackground)
                            .padding(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("JS Console Output", style = CodeLabelStyle, color = scheme.onSurface)
                            TextButton(onClick = { consoleLogs.clear() }) {
                                Text("Clear", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        LazyColumn(modifier = Modifier.fillMaxSize()) {
                            if (consoleLogs.isEmpty()) {
                                item {
                                    Text(
                                        text = "No console messages yet.",
                                        style = CodeTextStyle,
                                        color = scheme.onSurfaceVariant,
                                    )
                                }
                            } else {
                                items(consoleLogs.size) { idx ->
                                    val line = consoleLogs[idx]
                                    Text(
                                        text = line,
                                        style = CodeTextStyle,
                                        color = if (line.startsWith("[ERROR]")) scheme.error else scheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
