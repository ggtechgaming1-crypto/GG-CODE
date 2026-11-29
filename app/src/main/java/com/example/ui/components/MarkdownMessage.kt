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
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalClipboardManager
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

private sealed interface MarkdownBlock {
    data class Prose(val text: String) : MarkdownBlock
    data class Code(val language: String, val code: String) : MarkdownBlock
}

private fun parseMarkdownBlocks(rawText: String): List<MarkdownBlock> {
    if (rawText.isEmpty()) return emptyList()
    val blocks = mutableListOf<MarkdownBlock>()
    val lines = rawText.lines()
    val proseBuffer = StringBuilder()
    val codeBuffer = StringBuilder()
    var inCodeBlock = false
    var currentLang = ""

    fun flushProse() {
        val text = proseBuffer.toString().trim('\n')
        if (text.isNotEmpty()) blocks.add(MarkdownBlock.Prose(text))
        proseBuffer.clear()
    }

    fun flushCode() {
        val code = codeBuffer.toString().trimEnd('\n')
        blocks.add(MarkdownBlock.Code(currentLang, code))
        codeBuffer.clear()
        currentLang = ""
    }

    for (line in lines) {
        val trimmed = line.trimStart()
        if (trimmed.startsWith("```")) {
            if (!inCodeBlock) {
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
) {
    val blocks = remember(content) { parseMarkdownBlocks(content) }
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
                        tagIndex = index,
                    )
                }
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
    tagIndex: Int = 0,
) {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    val extended = GGCodeTheme.extendedColors
    val scheme = MaterialTheme.colorScheme

    LaunchedEffect(copied) {
        if (copied) {
            delay(1800)
            copied = false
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
                    text = language.ifBlank { "code" }.lowercase(),
                    style = CodeLabelStyle,
                    color = scheme.secondary,
                )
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
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (copied) "Copied" else "Copy",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (copied) extended.liveStatus else scheme.onSurfaceVariant,
                    )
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
