package com.example.ui.screens
import android.content.Intent
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.ui.platform.LocalContext
import java.net.URLConnection

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

private val ExplorerBg = Color(0xFF000000)
private val ExplorerCard = Color(0xFF0D0F12)
private val ExplorerBorder = Color(0xFF1F242D)
private val AccentGreenBg = Color(0xFF0F2E22)
private val AccentGreen = Color(0xFF34D399)
private val FolderYellow = Color(0xFFFBBF24)
private val MutedText = Color(0xFF9CA3AF)

private val IgnoredDirs = setOf(".git", ".gradle", "node_modules", ".idea")
private val BinaryExtensions = setOf(
    "png", "jpg", "jpeg", "webp", "gif", "ico",
    "apk", "jar", "so", "gguf", "zip", "rar", "7z", "pdf", "mp3", "mp4",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectFileExplorerDialog(
    projectPath: String,
    onDismiss: () -> Unit,
) {
    val rootDir = remember(projectPath) { File(projectPath) }
    var currentDir by remember(projectPath) { mutableStateOf(rootDir) }
    var selectedFile by remember { mutableStateOf<File?>(null) }
    var refreshTick by remember { mutableIntStateOf(0) }
    var showNewFileDialog by remember { mutableStateOf(false) }
    var clipboardFile by remember { mutableStateOf<File?>(null) }
    var clipboardMode by remember { mutableStateOf<String?>(null) } // "COPY" or "MOVE"
    var deleteTarget by remember { mutableStateOf<File?>(null) }
    val context = LocalContext.current
    val explorerScope = rememberCoroutineScope()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = ExplorerBg,
        ) {
            val activeFile = selectedFile
            if (activeFile != null) {
                InlineCodeEditor(
                    file = activeFile,
                    rootPath = rootDir.absolutePath,
                    onBack = {
                        selectedFile = null
                        refreshTick++
                    },
                    onCloseAll = onDismiss,
                )
            } else {
                var entries by remember { mutableStateOf<List<File>>(emptyList()) }

                LaunchedEffect(currentDir, refreshTick) {
                    entries = withContext(Dispatchers.IO) {
                        if (!currentDir.exists() || !currentDir.isDirectory) {
                            emptyList()
                        } else {
                            currentDir.listFiles()
                                ?.filter { file -> !(file.isDirectory && file.name in IgnoredDirs) }
                                ?.sortedWith(
                                    compareBy<File> { !it.isDirectory }
                                        .thenBy { it.name.lowercase(Locale.US) },
                                )
                                ?: emptyList()
                        }
                    }
                }

                val canGoUp = currentDir.absolutePath != rootDir.absolutePath &&
                    currentDir.parentFile != null
                val relativePath = currentDir.absolutePath
                    .removePrefix(rootDir.absolutePath)
                    .ifBlank { "/" }

                Scaffold(
                    containerColor = ExplorerBg,
                    topBar = {
                        TopAppBar(
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = ExplorerBg,
                                titleContentColor = Color.White,
                                navigationIconContentColor = Color.White,
                                actionIconContentColor = Color.White,
                            ),
                            navigationIcon = {
                                IconButton(
                                    onClick = {
                                        if (canGoUp) {
                                            currentDir = currentDir.parentFile ?: rootDir
                                        } else {
                                            onDismiss()
                                        }
                                    },
                                ) {
                                    Icon(
                                        imageVector = if (canGoUp) {
                                            Icons.AutoMirrored.Filled.ArrowBack
                                        } else {
                                            Icons.Outlined.Close
                                        },
                                        contentDescription = "Back",
                                    )
                                }
                            },
                            title = {
                                Column {
                                    Text(
                                        text = "Project Files",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                    )
                                    Text(
                                        text = relativePath,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = AccentGreen,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            },
                            actions = {
                                if (clipboardFile != null) {
                                    IconButton(
                                        onClick = {
                                            val src = clipboardFile ?: return@IconButton
                                            val mode = clipboardMode ?: "COPY"
                                            explorerScope.launch {
                                                val ok = withContext(Dispatchers.IO) {
                                                    runCatching {
                                                        var dest = File(currentDir, src.name)
                                                        if (dest.absolutePath == src.absolutePath && mode == "COPY") {
                                                            val base = src.nameWithoutExtension
                                                            val ext = if (src.extension.isNotEmpty()) ".${src.extension}" else ""
                                                            dest = File(currentDir, "${base}_copy$ext")
                                                        }
                                                        if (mode == "COPY") {
                                                            src.copyRecursively(dest, overwrite = true)
                                                        } else {
                                                            if (!src.renameTo(dest)) {
                                                                src.copyRecursively(dest, overwrite = true)
                                                                src.deleteRecursively()
                                                            }
                                                        }
                                                        true
                                                    }.getOrDefault(false)
                                                }
                                                Toast.makeText(
                                                    context,
                                                    if (ok) (if (mode == "MOVE") "Moved" else "Copied") else "Operation failed",
                                                    Toast.LENGTH_SHORT,
                                                ).show()
                                                clipboardFile = null
                                                clipboardMode = null
                                                refreshTick++
                                            }
                                        },
                                    ) {
                                        Icon(Icons.Outlined.ContentPaste, contentDescription = "Paste Here", tint = AccentGreen)
                                    }
                                    IconButton(
                                        onClick = {
                                            clipboardFile = null
                                            clipboardMode = null
                                        },
                                    ) {
                                        Icon(Icons.Outlined.Close, contentDescription = "Cancel Paste", tint = MutedText)
                                    }
                                }
                                IconButton(onClick = { showNewFileDialog = true }) {
                                    Icon(Icons.Filled.Add, contentDescription = "New File")
                                }
                                IconButton(onClick = { refreshTick++ }) {
                                    Icon(Icons.Outlined.Refresh, contentDescription = "Refresh")
                                }
                            },
                        )
                    },
                ) { innerPadding ->
                    if (!rootDir.exists()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                                .padding(24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "Project folder nahi mila:\n$projectPath",
                                color = MutedText,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    } else if (entries.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                                .padding(24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "Is folder mein koi file nahi hai.\nUpar + button se nayi file bana sakte hain.",
                                color = MutedText,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(entries, key = { it.absolutePath }) { item ->
                                FileRowCardWithMenu(
                                    file = item,
                                    onClick = {
                                        if (item.isDirectory) {
                                            currentDir = item
                                        } else {
                                            selectedFile = item
                                        }
                                    },
                                    onCopy = {
                                        clipboardFile = item
                                        clipboardMode = "COPY"
                                        Toast.makeText(context, "Copied: ${item.name} (open folder & tap Paste)", Toast.LENGTH_SHORT).show()
                                    },
                                    onMove = {
                                        clipboardFile = item
                                        clipboardMode = "MOVE"
                                        Toast.makeText(context, "Ready to move: ${item.name} (open folder & tap Paste)", Toast.LENGTH_SHORT).show()
                                    },
                                    onShare = {
                                        runCatching {
                                            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", item)
                                            val mime = URLConnection.guessContentTypeFromName(item.name) ?: "*/*"
                                            val intent = Intent(Intent.ACTION_SEND).apply {
                                                type = mime
                                                putExtra(Intent.EXTRA_STREAM, uri)
                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            }
                                            context.startActivity(Intent.createChooser(intent, "Share ${item.name}"))
                                        }.onFailure {
                                            Toast.makeText(context, "Share failed: ${it.message}", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    onDelete = { deleteTarget = item },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = ExplorerCard,
            titleContentColor = Color.White,
            textContentColor = Color(0xFFD1D5DB),
            title = { Text("Delete ${if (target.isDirectory) "Folder" else "File"}?") },
            text = { Text("Kya aap '${target.name}' ko permanently delete karna chahte hain?") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF7F1D1D),
                        contentColor = Color.White,
                    ),
                    onClick = {
                        val toDel = target
                        deleteTarget = null
                        explorerScope.launch {
                            val ok = withContext(Dispatchers.IO) { toDel.deleteRecursively() }
                            Toast.makeText(context, if (ok) "Deleted" else "Delete failed", Toast.LENGTH_SHORT).show()
                            refreshTick++
                        }
                    },
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
            },
        )
    }

    if (showNewFileDialog) {
        var newFileName by remember { mutableStateOf("") }
        val scope = rememberCoroutineScope()

        AlertDialog(
            onDismissRequest = { showNewFileDialog = false },
            containerColor = ExplorerCard,
            titleContentColor = Color.White,
            textContentColor = Color(0xFFD1D5DB),
            title = { Text("Create New File") },
            text = {
                OutlinedTextField(
                    value = newFileName,
                    onValueChange = { newFileName = it },
                    label = { Text("File name (e.g. index.html)") },
                    singleLine = true,
                )
            },
            confirmButton = {
                Button(
                    enabled = newFileName.trim().isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AccentGreenBg,
                        contentColor = AccentGreen,
                    ),
                    onClick = {
                        val cleanName = newFileName.trim()
                        showNewFileDialog = false
                        scope.launch {
                            val created = withContext(Dispatchers.IO) {
                                val target = File(currentDir, cleanName)
                                target.parentFile?.mkdirs()
                                if (!target.exists()) {
                                    target.createNewFile()
                                }
                                target
                            }
                            refreshTick++
                            selectedFile = created
                        }
                    },
                ) {
                    Text("Create")
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewFileDialog = false }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun FileRowCard(
    file: File,
    onClick: () -> Unit,
) {
    val isCode = file.extension.lowercase(Locale.US) in setOf(
        "kt", "java", "html", "css", "js", "ts", "py", "json", "xml", "yml", "yaml", "gradle", "md", "txt",
    )

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = ExplorerCard,
        border = BorderStroke(1.dp, ExplorerBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = when {
                    file.isDirectory -> Icons.Outlined.Folder
                    isCode -> Icons.Outlined.Code
                    else -> Icons.Outlined.Description
                },
                contentDescription = null,
                tint = when {
                    file.isDirectory -> FolderYellow
                    isCode -> AccentGreen
                    else -> MutedText
                },
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = file.name,
                color = Color.White,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (file.isDirectory) FontWeight.Medium else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = if (file.isDirectory) "Folder" else formatFileSize(file.length()),
                color = MutedText,
                style = MaterialTheme.typography.labelSmall,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun InlineCodeEditor(
    file: File,
    rootPath: String,
    onBack: () -> Unit,
    onCloseAll: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var content by remember(file) { mutableStateOf("") }
    var originalContent by remember(file) { mutableStateOf("") }
    var isLoading by remember(file) { mutableStateOf(true) }
    var errorMessage by remember(file) { mutableStateOf<String?>(null) }
    var statusText by remember(file) { mutableStateOf<String?>(null) }
    var wrapLines by remember { mutableStateOf(true) }

    val isDirty = !isLoading && errorMessage == null && content != originalContent

    LaunchedEffect(file) {
        isLoading = true
        errorMessage = null
        statusText = null

        val ext = file.extension.lowercase(Locale.US)
        if (ext in BinaryExtensions) {
            errorMessage = "Binary file (.$ext) editor mein open nahi ki ja sakti."
            isLoading = false
            return@LaunchedEffect
        }
        if (file.length() > 512 * 1024L) {
            errorMessage = "File bahut badi hai (${formatFileSize(file.length())}). Max 512 KB edit kar sakte hain."
            isLoading = false
            return@LaunchedEffect
        }

        val loaded = withContext(Dispatchers.IO) {
            runCatching { file.readText() }
        }
        loaded.onSuccess { text ->
            content = text
            originalContent = text
        }.onFailure { err ->
            errorMessage = err.message ?: "File read karne mein error aaya."
        }
        isLoading = false
    }

    Scaffold(
        containerColor = ExplorerBg,
        modifier = Modifier
            .fillMaxSize()
            .imePadding(),
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = ExplorerBg,
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White,
                    actionIconContentColor = Color.White,
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to files")
                    }
                },
                title = {
                    Column {
                        Text(
                            text = if (isDirty) "${file.name} *" else file.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = file.absolutePath.removePrefix(rootPath).ifBlank { file.name },
                            style = MaterialTheme.typography.labelSmall,
                            color = MutedText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                actions = {
                    TextButton(onClick = { wrapLines = !wrapLines }) {
                        Text(
                            text = if (wrapLines) "Wrap" else "Scroll",
                            color = MutedText,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                    IconButton(
                        enabled = !isLoading && errorMessage == null,
                        onClick = {
                            scope.launch {
                                val res = withContext(Dispatchers.IO) {
                                    runCatching { file.writeText(content) }
                                }
                                res.onSuccess {
                                    originalContent = content
                                    statusText = "Saved!"
                                }.onFailure { err ->
                                    statusText = "Save error: ${err.message}"
                                }
                            }
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Save,
                            contentDescription = "Save",
                            tint = if (isDirty) AccentGreen else MutedText,
                        )
                    }
                    IconButton(onClick = onCloseAll) {
                        Icon(Icons.Outlined.Close, contentDescription = "Close")
                    }
                },
            )
        },
        bottomBar = {
            Surface(
                color = ExplorerCard,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column {
                    HorizontalDivider(color = ExplorerBorder)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val lineCount = remember(content) {
                            if (content.isEmpty()) 0 else content.count { it == '\n' } + 1
                        }
                        Text(
                            text = "$lineCount lines · ${content.length} chars",
                            color = MutedText,
                            style = MaterialTheme.typography.labelSmall,
                        )
                        Text(
                            text = statusText ?: if (isDirty) "Unsaved changes" else "Synced",
                            color = if (statusText == "Saved!") AccentGreen else MutedText,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(Color(0xFF07090C)),
        ) {
            when {
                isLoading -> {
                    Text(
                        text = "Loading file...",
                        color = MutedText,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
                errorMessage != null -> {
                    Text(
                        text = errorMessage ?: "Error",
                        color = Color(0xFFEF4444),
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(24.dp),
                    )
                }
                else -> {
                    val vScroll = rememberScrollState()
                    val hScroll = rememberScrollState()
                    val editorModifier = if (wrapLines) {
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(vScroll)
                            .padding(14.dp)
                    } else {
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(vScroll)
                            .horizontalScroll(hScroll)
                            .padding(14.dp)
                    }

                    BasicTextField(
                        value = content,
                        onValueChange = {
                            content = it
                            if (statusText == "Saved!") statusText = null
                        },
                        textStyle = TextStyle(
                            color = Color(0xFFE5E7EB),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                        ),
                        cursorBrush = SolidColor(AccentGreen),
                        modifier = editorModifier,
                    )
                }
            }
        }
    }
}

private fun formatFileSize(bytes: Long): String {
    return when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        else -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
    }
}


@Composable
private fun FileRowCardWithMenu(
    file: File,
    onClick: () -> Unit,
    onCopy: () -> Unit,
    onMove: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val sizeText = remember(file.absolutePath, file.length()) {
        if (file.isDirectory) {
            "Folder"
        } else {
            val bytes = file.length()
            when {
                bytes >= 1024 * 1024 -> String.format(Locale.US, "%.1f MB", bytes / (1024f * 1024f))
                bytes >= 1024 -> String.format(Locale.US, "%.1f KB", bytes / 1024f)
                else -> "$bytes B"
            }
        }
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = ExplorerCard,
        border = BorderStroke(1.dp, ExplorerBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (file.isDirectory) Icons.Outlined.Folder else Icons.Outlined.Description,
                contentDescription = null,
                tint = if (file.isDirectory) FolderYellow else AccentGreen,
                modifier = Modifier.size(22.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = file.name,
                    color = Color.White,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = sizeText,
                    color = MutedText,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = "File options",
                        tint = MutedText,
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    DropdownMenuItem(
                        text = { Text("Copy") },
                        leadingIcon = { Icon(Icons.Outlined.ContentCopy, contentDescription = null) },
                        onClick = { menuExpanded = false; onCopy() },
                    )
                    DropdownMenuItem(
                        text = { Text("Move") },
                        leadingIcon = { Icon(Icons.Outlined.DriveFileMove, contentDescription = null) },
                        onClick = { menuExpanded = false; onMove() },
                    )
                    if (!file.isDirectory) {
                        DropdownMenuItem(
                            text = { Text("Share") },
                            leadingIcon = { Icon(Icons.Outlined.Share, contentDescription = null) },
                            onClick = { menuExpanded = false; onShare() },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Delete", color = Color(0xFFEF4444)) },
                        leadingIcon = { Icon(Icons.Outlined.Delete, contentDescription = null, tint = Color(0xFFEF4444)) },
                        onClick = { menuExpanded = false; onDelete() },
                    )
                }
            }
        }
    }
}
