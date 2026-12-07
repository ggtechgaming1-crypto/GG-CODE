package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import android.widget.Toast
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.FilledTonalButton
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.example.data.AgentToolCall
import com.example.data.ToolCallStatus
import com.example.ui.theme.CodeLabelStyle
import com.example.ui.theme.CodeTextStyle
import com.example.ui.theme.GGCodeTheme
import com.example.ui.theme.JetBrainsMonoFontFamily
import kotlinx.coroutines.delay
import java.io.File
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.produceState

private sealed interface MarkdownBlock {
    data class Prose(val text: String) : MarkdownBlock
    data class Code(
        val language: String,
        val code: String,
        val detectedPath: String? = null,
    ) : MarkdownBlock
}

private val KNOWN_EXTENSIONS = setOf(
    "kt", "kts", "java", "xml", "yml", "yaml", "properties", "gradle",
    "json", "md", "txt", "html", "css", "js", "ts", "jsx", "tsx",
    "py", "sh", "sql", "csv", "toml", "c", "cpp", "h", "hpp",
)

private fun extractFilePathFromHint(rawHint: String): String? {
    val cleaned = rawHint
        .trim()
        .removePrefix("###")
        .removePrefix("##")
        .removePrefix("#")
        .removePrefix("//")
        .trim()
        .replace(Regex("^\\d+[.)]\\s*"), "")
        .removePrefix("-")
        .removePrefix("*")
        .trim()
        .trim('`', '*', '"', '\'', ':', '(', ')')
        .trim()

    if (cleaned.isEmpty() || cleaned.contains(' ') || cleaned.startsWith("http")) return null
    val fileName = cleaned.substringAfterLast('/')
    val ext = fileName.substringAfterLast('.', "").lowercase()
    if (ext !in KNOWN_EXTENSIONS) return null
    return cleaned.trimStart('/')
}

private fun parseMarkdownBlocks(rawText: String): List<MarkdownBlock> {
    if (rawText.isEmpty()) return emptyList()
    val blocks = mutableListOf<MarkdownBlock>()
    val lines = rawText.lines()
    val proseBuffer = StringBuilder()
    val codeBuffer = StringBuilder()
    var inCodeBlock = false
    var currentLang = ""
    var pendingFilePath: String? = null

    fun flushProse() {
        val text = proseBuffer.toString().trim('\n')
        if (text.isNotEmpty()) blocks.add(MarkdownBlock.Prose(text))
        proseBuffer.clear()
    }

    fun flushCode() {
        val code = codeBuffer.toString().trimEnd('\n')
        val fallbackFirstLine = code.lineSequence().firstOrNull()?.let { extractFilePathFromHint(it) }
        blocks.add(
            MarkdownBlock.Code(
                language = currentLang,
                code = code,
                detectedPath = pendingFilePath ?: fallbackFirstLine,
            ),
        )
        codeBuffer.clear()
        currentLang = ""
        pendingFilePath = null
    }

    for (line in lines) {
        val trimmed = line.trimStart()
        if (trimmed.startsWith("```")) {
            if (!inCodeBlock) {
                val lastProseLine = proseBuffer.toString()
                    .lines()
                    .lastOrNull { it.isNotBlank() }
                    .orEmpty()
                pendingFilePath = extractFilePathFromHint(lastProseLine)
                flushProse()
                inCodeBlock = true
                currentLang = trimmed.removePrefix("```").trim()
            } else {
                flushCode()
                inCodeBlock = false
            }
        } else if (inCodeBlock) {
            if (codeBuffer.isNotEmpty()) codeBuffer.append('\n')
            codeBuffer.append(line)
        } else {
            if (proseBuffer.isNotEmpty()) proseBuffer.append('\n')
            proseBuffer.append(line)
        }
    }

    if (inCodeBlock) {
        flushCode()
    } else {
        flushProse()
    }
    return blocks
}

@Composable
fun ThinkingCollapsibleBox(
    thinkingText: String,
    isStreaming: Boolean,
    modifier: Modifier = Modifier,
) {
    if (thinkingText.isBlank()) return
    var expanded by remember { mutableStateOf(false) }
    val extended = GGCodeTheme.extendedColors
    val scheme = MaterialTheme.colorScheme

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = extended.thinkingBackground,
        border = BorderStroke(1.dp, extended.thinkingBorder),
        modifier = modifier
            .fillMaxWidth()
            .testTag("thinking_box"),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Psychology,
                        contentDescription = "Reasoning",
                        tint = scheme.tertiary,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = if (isStreaming) "Thinking…" else "Reasoning (${thinkingText.length} chars)",
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.tertiary,
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = if (expanded) "Collapse reasoning" else "Expand reasoning",
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(),
                exit = shrinkVertically(),
            ) {
                SelectionContainer {
                    Text(
                        text = thinkingText.trim(),
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                        ),
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun MarkdownMessageContent(
    content: String,
    modifier: Modifier = Modifier,
    canSaveFiles: Boolean = false,
    onSaveFile: ((filePath: String, code: String) -> Unit)? = null,
    onSaveAllFiles: ((List<Pair<String, String>>) -> Unit)? = null,
) {
    val blocks = remember(content) { parseMarkdownBlocks(content) }
    val savableFiles = remember(blocks) {
        blocks.filterIsInstance<MarkdownBlock.Code>()
            .mapNotNull { block ->
                val path = block.detectedPath
                if (!path.isNullOrBlank() && block.code.isNotBlank()) {
                    path to block.code
                } else {
                    null
                }
            }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        blocks.forEachIndexed { index, block ->
            when (block) {
                is MarkdownBlock.Prose -> {
                    FormattedProseText(text = block.text)
                }
                is MarkdownBlock.Code -> {
                    CodeBlockCard(
                        language = block.language,
                        code = block.code,
                        detectedPath = block.detectedPath,
                        canSave = canSaveFiles && onSaveFile != null,
                        onSaveCode = { path, code -> onSaveFile?.invoke(path, code) },
                        tagIndex = index,
                    )
                }
            }
        }

        if (canSaveFiles && savableFiles.isNotEmpty() && onSaveAllFiles != null) {
            Button(
                onClick = { onSaveAllFiles(savableFiles) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    imageVector = Icons.Outlined.FolderCopy,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Save All Files (${savableFiles.size}) to Project")
            }
        }
    }
}

@Composable
private fun FormattedProseText(text: String) {
    val scheme = MaterialTheme.colorScheme
    val codeBg = GGCodeTheme.extendedColors.codeBlockBackground
    val annotated = remember(text, scheme.onSurface, scheme.secondary, codeBg) {
        buildAnnotatedString {
            var i = 0
            while (i < text.length) {
                when {
                    text.startsWith("**", i) -> {
                        val end = text.indexOf("**", i + 2)
                        if (end > i + 2) {
                            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                                append(text.substring(i + 2, end))
                            }
                            i = end + 2
                        } else {
                            append(text[i])
                            i++
                        }
                    }
                    text[i] == '`' -> {
                        val end = text.indexOf('`', i + 1)
                        if (end > i + 1) {
                            withStyle(
                                SpanStyle(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    color = scheme.secondary,
                                    background = codeBg,
                                ),
                            ) {
                                append(" ${text.substring(i + 1, end)} ")
                            }
                            i = end + 1
                        } else {
                            append(text[i])
                            i++
                        }
                    }
                    else -> {
                        append(text[i])
                        i++
                    }
                }
            }
        }
    }

    SelectionContainer {
        Text(
            text = annotated,
            style = MaterialTheme.typography.bodyLarge,
            color = scheme.onSurface,
        )
    }
}

@Composable
fun CodeBlockCard(
    language: String,
    code: String,
    detectedPath: String? = null,
    canSave: Boolean = false,
    onSaveCode: ((filePath: String, code: String) -> Unit)? = null,
    tagIndex: Int = 0,
) {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(false) }
    var showPathDialog by remember { mutableStateOf(false) }
    var customPathInput by remember(detectedPath, language) {
        mutableStateOf(
            detectedPath ?: when (language.lowercase()) {
                "kotlin", "kt" -> "app/src/main/java/com/example/MainActivity.kt"
                "xml" -> "app/src/main/AndroidManifest.xml"
                "yaml", "yml" -> ".github/workflows/build.yml"
                else -> "file.txt"
            },
        )
    }
    val extended = GGCodeTheme.extendedColors
    val scheme = MaterialTheme.colorScheme

    LaunchedEffect(copied) {
        if (copied) {
            delay(1800)
            copied = false
        }
    }

    LaunchedEffect(saved) {
        if (saved) {
            delay(2000)
            saved = false
        }
    }

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = extended.codeBlockBackground,
        border = BorderStroke(1.dp, extended.codeBlockBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(scheme.surfaceContainerLow)
                    .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = detectedPath ?: language.ifBlank { "code" }.lowercase(),
                    style = CodeLabelStyle,
                    color = scheme.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (canSave && onSaveCode != null) {
                        TextButton(
                            onClick = {
                                if (!detectedPath.isNullOrBlank()) {
                                    onSaveCode(detectedPath, code)
                                    saved = true
                                } else {
                                    showPathDialog = true
                                }
                            },
                        ) {
                            Icon(
                                imageVector = if (saved) Icons.Outlined.Check else Icons.Outlined.Save,
                                contentDescription = "Save to file",
                                tint = if (saved) extended.liveStatus else scheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (saved) "Saved" else "Save",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (saved) extended.liveStatus else scheme.primary,
                            )
                        }
                    }

                    val isWebPreviewable = remember(language, code) {
                        val lang = language.trim().lowercase()
                        lang in setOf("html", "htm", "svg") ||
                            code.contains("<html", ignoreCase = true) ||
                            code.contains("<!doctype html", ignoreCase = true)
                    }
                    var showLivePreview by remember { mutableStateOf(false) }

                    if (isWebPreviewable) {
                        TextButton(
                            onClick = { showLivePreview = true },
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = "Live Preview",
                                tint = scheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Preview",
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.primary,
                            )
                        }
                    }

                    if (showLivePreview) {
                        LiveWebPreviewDialog(
                            code = code,
                            title = detectedPath ?: "Live App Preview",
                            onDismiss = { showLivePreview = false },
                        )
                    }

                    TextButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(code))
                            copied = true
                        },
                        modifier = Modifier.testTag("copy_code_button_$tagIndex"),
                    ) {
                        Icon(
                            imageVector = if (copied) Icons.Outlined.Check else Icons.Outlined.ContentCopy,
                            contentDescription = "Copy code",
                            tint = if (copied) extended.liveStatus else scheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (copied) "Copied" else "Copy",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (copied) extended.liveStatus else scheme.onSurfaceVariant,
                        )
                    }
                }
            }

            SelectionContainer {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(12.dp),
                ) {
                    Text(
                        text = code,
                        style = CodeTextStyle,
                        color = scheme.onSurface,
                    )
                }
            }
        }
    }

    if (showPathDialog) {
        AlertDialog(
            onDismissRequest = { showPathDialog = false },
            title = { Text("Save Code to File") },
            text = {
                OutlinedTextField(
                    value = customPathInput,
                    onValueChange = { customPathInput = it },
                    label = { Text("Relative File Path") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    enabled = customPathInput.isNotBlank(),
                    onClick = {
                        onSaveCode?.invoke(customPathInput.trim(), code)
                        saved = true
                        showPathDialog = false
                    },
                ) { Text("Save") }
            },
            dismissButton = {
                OutlinedButton(onClick = { showPathDialog = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
fun ToolCallStatusCard(
    toolCall: AgentToolCall,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    val extended = GGCodeTheme.extendedColors

    val (statusLabel, statusColor) = when (toolCall.status) {
        ToolCallStatus.EXECUTED -> "Executed" to extended.liveStatus
        ToolCallStatus.APPROVED -> "Running…" to scheme.secondary
        ToolCallStatus.PENDING_APPROVAL -> "Awaiting approval" to scheme.tertiary
        ToolCallStatus.DENIED -> "Denied" to scheme.error
        ToolCallStatus.FAILED -> "Failed" to scheme.error
    }

    Surface(
        shape = MaterialTheme.shapes.small,
        color = scheme.surfaceContainer,
        border = BorderStroke(1.dp, scheme.outlineVariant),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = toolCall.resultOutput.isNotBlank()) {
                        expanded = !expanded
                    }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = when (toolCall.status) {
                            ToolCallStatus.EXECUTED -> Icons.Outlined.Check
                            ToolCallStatus.DENIED, ToolCallStatus.FAILED -> Icons.Outlined.Close
                            else -> Icons.Outlined.Build
                        },
                        contentDescription = toolCall.name,
                        tint = statusColor,
                        modifier = Modifier.size(16.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${toolCall.name}(${toolCall.targetPath.ifBlank { "." }})",
                            style = CodeLabelStyle,
                            color = scheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = statusLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = statusColor,
                        )
                    }
                }
                if (toolCall.resultOutput.isNotBlank()) {
                    Icon(
                        imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = "Toggle tool output",
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            val cardContext = LocalContext.current
            val detectedApkFile by produceState<File?>(
                initialValue = null,
                key1 = toolCall.status,
                key2 = toolCall.resultOutput,
                key3 = toolCall.targetPath,
            ) {
                value = if (toolCall.status == ToolCallStatus.EXECUTED) {
                    withContext(Dispatchers.IO) {
                        PermissionHelper.findExistingApkInText(
                            "${toolCall.targetPath}\n${toolCall.resultOutput}",
                        )
                    }
                } else {
                    null
                }
            }

            // Live Termux output preview (memoized for zero UI lag)
            if (!expanded && toolCall.name == "run_termux" && toolCall.resultOutput.isNotBlank()) {
                val previewLines = remember(toolCall.resultOutput) {
                    toolCall.resultOutput
                        .trimEnd()
                        .lines()
                        .takeLast(6)
                        .joinToString("\n")
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(extended.codeBlockBackground)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = previewLines,
                        style = CodeTextStyle,
                        color = scheme.onSurfaceVariant,
                        maxLines = 6,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            val apkFile = detectedApkFile
            if (apkFile != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(scheme.surfaceContainerHigh)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "APK Ready: ${apkFile.name}",
                        style = CodeLabelStyle,
                        color = extended.liveStatus,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    FilledTonalButton(
                        onClick = {
                            PermissionHelper.installApk(cardContext, apkFile).onFailure { err ->
                                Toast.makeText(
                                    cardContext,
                                    "Install failed: ${err.message}",
                                    Toast.LENGTH_LONG,
                                ).show()
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(30.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = "Install APK",
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Install & Test", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }

            AnimatedVisibility(visible = expanded && toolCall.resultOutput.isNotBlank()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(extended.codeBlockBackground)
                        .padding(10.dp),
                ) {
                    Text(
                        text = toolCall.resultOutput.take(1600),
                        style = CodeTextStyle,
                        color = scheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                }
            }
        }
    }
}
