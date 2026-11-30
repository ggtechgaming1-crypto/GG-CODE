package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.network.CatalogModel
import com.example.network.ModelDownloadState
import com.example.network.ModelDownloader
import kotlinx.coroutines.launch

private val OledBlack = Color(0xFF000000)
private val CardDark = Color(0xFF0D0F12)
private val CardBorder = Color(0xFF1F242D)
private val PocketGreenBg = Color(0xFF0F2E22)
private val PocketGreenText = Color(0xFF34D399)
private val DangerRed = Color(0xFFEF4444)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelsScreen(
    activeModelPath: String,
    onNavigateBack: () -> Unit,
    onSelectAndStartModel: (String) -> Unit,
) {
    val downloads by ModelDownloader.downloads.collectAsState()
    val scope = rememberCoroutineScope()
    var refreshTick by remember { mutableIntStateOf(0) }
    var showAddCustomDialog by remember { mutableStateOf(false) }

    val downloadedFiles = remember(refreshTick, downloads) {
        ModelDownloader.getDownloadedFiles()
    }
    val catalogFileNames = remember {
        ModelDownloader.defaultCatalog.map { it.fileName }.toSet()
    }
    val extraLocalFiles = remember(downloadedFiles) {
        downloadedFiles.filter { it.name !in catalogFileNames }
    }

    Scaffold(
        containerColor = OledBlack,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = OledBlack,
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White,
                ),
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Text(
                        text = "Models",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showAddCustomDialog = true },
                containerColor = Color(0xFF1A1F29),
                contentColor = Color.White,
                shape = RoundedCornerShape(16.dp),
            ) {
                Icon(Icons.Filled.Add, contentDescription = "Download custom GGUF URL")
            }
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Column(modifier = Modifier.padding(bottom = 4.dp)) {
                    Text(
                        text = "Available to Download",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color(0xFF93C5FD),
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = "Use + button to download any custom Hugging Face .gguf link",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF9CA3AF),
                    )
                }
            }

            items(ModelDownloader.defaultCatalog, key = { it.id }) { model ->
                val isLocal = remember(refreshTick, downloads) {
                    ModelDownloader.isDownloaded(model.fileName)
                }
                val filePath = ModelDownloader.getModelFile(model.fileName).absolutePath
                val isActive = activeModelPath == filePath

                ModelCatalogCard(
                    model = model,
                    isDownloaded = isLocal,
                    isActive = isActive,
                    downloadState = downloads[model.id],
                    onDownload = {
                        scope.launch {
                            ModelDownloader.downloadModel(model)
                            refreshTick++
                        }
                    },
                    onCancel = { ModelDownloader.cancelDownload(model.id) },
                    onUse = { onSelectAndStartModel(filePath) },
                    onDelete = {
                        ModelDownloader.deleteModel(model.fileName)
                        refreshTick++
                    },
                )
            }

            if (extraLocalFiles.isNotEmpty()) {
                item {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Other Local Models (/LLM)",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color(0xFF93C5FD),
                        fontWeight = FontWeight.Medium,
                    )
                }

                items(extraLocalFiles, key = { it.absolutePath }) { file ->
                    val isActive = activeModelPath == file.absolutePath
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = CardDark,
                        border = BorderStroke(1.dp, if (isActive) PocketGreenText else CardBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Memory,
                                        contentDescription = null,
                                        tint = PocketGreenText,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = file.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Text(
                                    text = ModelDownloader.formatBytes(file.length()),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color(0xFF9CA3AF),
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Button(
                                    onClick = { onSelectAndStartModel(file.absolutePath) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = PocketGreenBg,
                                        contentColor = PocketGreenText,
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(
                                        imageVector = if (isActive) Icons.Outlined.CheckCircle else Icons.Outlined.PlayArrow,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(if (isActive) "Active Model" else "Load & Start")
                                }
                                IconButton(
                                    onClick = {
                                        ModelDownloader.deleteModel(file.name)
                                        refreshTick++
                                    },
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Delete,
                                        contentDescription = "Delete",
                                        tint = DangerRed,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(72.dp)) }
        }
    }

    if (showAddCustomDialog) {
        var customUrl by remember { mutableStateOf("") }
        var customName by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showAddCustomDialog = false },
            containerColor = CardDark,
            titleContentColor = Color.White,
            textContentColor = Color(0xFFD1D5DB),
            title = { Text("Download Custom GGUF") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = customUrl,
                        onValueChange = { customUrl = it },
                        label = { Text("Direct .gguf URL (Hugging Face)") },
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = customName,
                        onValueChange = { customName = it },
                        label = { Text("File Name (optional, e.g. my-model.gguf)") },
                        singleLine = true,
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = customUrl.trim().startsWith("http"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PocketGreenBg,
                        contentColor = PocketGreenText,
                    ),
                    onClick = {
                        val url = customUrl.trim()
                        val rawName = customName.trim().ifBlank {
                            url.substringAfterLast('/').substringBefore('?').ifBlank { "custom-model.gguf" }
                        }
                        val finalFileName = if (rawName.endsWith(".gguf", ignoreCase = true)) rawName else "$rawName.gguf"
                        val customModel = CatalogModel(
                            id = "custom_${System.currentTimeMillis()}",
                            name = finalFileName,
                            subtitle = "Custom download",
                            sizeLabel = "Custom",
                            fileName = finalFileName,
                            downloadUrl = url,
                        )
                        showAddCustomDialog = false
                        scope.launch {
                            ModelDownloader.downloadModel(customModel)
                            refreshTick++
                        }
                    },
                ) {
                    Text("Download")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddCustomDialog = false }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun ModelCatalogCard(
    model: CatalogModel,
    isDownloaded: Boolean,
    isActive: Boolean,
    downloadState: ModelDownloadState?,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onUse: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = CardDark,
        border = BorderStroke(1.dp, if (isActive) PocketGreenText else CardBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Memory,
                        contentDescription = null,
                        tint = if (isDownloaded) PocketGreenText else Color(0xFF9CA3AF),
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = model.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = model.sizeLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = Color(0xFF9CA3AF),
                )
            }

            Text(
                text = model.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFF9CA3AF),
            )

            if (downloadState?.isDownloading == true) {
                val pct = (downloadState.progress * 100).toInt()
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LinearProgressIndicator(
                        progress = { downloadState.progress },
                        color = PocketGreenText,
                        trackColor = Color(0xFF1F2937),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Downloading $pct% (${ModelDownloader.formatBytes(downloadState.downloadedBytes)})",
                            style = MaterialTheme.typography.labelSmall,
                            color = PocketGreenText,
                        )
                        IconButton(onClick = onCancel, modifier = Modifier.size(28.dp)) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Cancel",
                                tint = DangerRed,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            } else {
                if (!downloadState?.error.isNullOrBlank()) {
                    Text(
                        text = "Error: ${downloadState?.error}",
                        style = MaterialTheme.typography.labelSmall,
                        color = DangerRed,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (isDownloaded) {
                        Button(
                            onClick = onUse,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = PocketGreenBg,
                                contentColor = PocketGreenText,
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = if (isActive) Icons.Outlined.CheckCircle else Icons.Outlined.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (isActive) "Active Model" else "Load & Start")
                        }
                        IconButton(onClick = onDelete) {
                            Icon(
                                imageVector = Icons.Outlined.Delete,
                                contentDescription = "Delete",
                                tint = DangerRed,
                            )
                        }
                    } else {
                        Button(
                            onClick = onDownload,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = PocketGreenBg,
                                contentColor = PocketGreenText,
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Download,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Download")
                        }
                    }
                }
            }
        }
    }
}
