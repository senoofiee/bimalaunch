package com.ren42377.bimalaunch.ui.ai

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ren42377.bimalaunch.R
import com.ren42377.bimalaunch.ui.theme.BimaShape
import com.ren42377.bimalaunch.ui.theme.LocalBimaColors

private sealed interface MarkdownBlock {
    data class Heading(val level: Int, val text: String) : MarkdownBlock
    data class CodeFence(val language: String, val code: String) : MarkdownBlock
    data class Quote(val text: String) : MarkdownBlock
    data class ListItem(val marker: String, val text: String) : MarkdownBlock
    data class Paragraph(val text: String) : MarkdownBlock
}

/**
 * Lightweight Compose Markdown renderer tailored for the compact Float AI chat card.
 */
@Composable
fun MarkdownMessage(
    content: String,
    modifier: Modifier = Modifier,
    onCopyCode: ((String) -> Unit)? = null
) {
    val colors = LocalBimaColors.current
    val blocks = remember(content) { parseMarkdownBlocks(content) }

    SelectionContainer(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            blocks.forEach { block ->
                when (block) {
                    is MarkdownBlock.Heading -> {
                        val style = when (block.level) {
                            1 -> MaterialTheme.typography.titleLarge
                            2 -> MaterialTheme.typography.titleMedium
                            else -> MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold)
                        }
                        Text(
                            text = rememberInlineMarkdown(block.text, colors.surfaceCard, colors.textPrimary),
                            style = style,
                            color = colors.textPrimary,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    is MarkdownBlock.CodeFence -> {
                        CodeBlockCard(
                            language = block.language,
                            code = block.code,
                            onCopy = onCopyCode
                        )
                    }

                    is MarkdownBlock.Quote -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .height(20.dp)
                                    .clip(BimaShape.Pill)
                                    .background(colors.borderPrimary.copy(alpha = 0.45f))
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = rememberInlineMarkdown(block.text, colors.surfaceCard, colors.textSecondary),
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textSecondary,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    is MarkdownBlock.ListItem -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(
                                text = block.marker,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.textSecondary
                            )
                            Text(
                                text = rememberInlineMarkdown(block.text, colors.surfaceCard, colors.textPrimary),
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.textPrimary,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    is MarkdownBlock.Paragraph -> {
                        Text(
                            text = rememberInlineMarkdown(block.text, colors.surfaceCard, colors.textPrimary),
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.textPrimary,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CodeBlockCard(
    language: String,
    code: String,
    onCopy: ((String) -> Unit)?
) {
    val colors = LocalBimaColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(BimaShape.Medium)
            .background(colors.surfaceCard)
            .border(1.dp, colors.borderSubtle, BimaShape.Medium)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = language.ifBlank { "kode" },
                style = MaterialTheme.typography.labelSmall,
                color = colors.textSecondary
            )
            if (onCopy != null) {
                IconAction(
                    icon = R.drawable.ic_akar_copy,
                    label = "Salin kode",
                    size = 28.dp,
                    iconSize = 14.dp
                ) { onCopy(code) }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(start = 10.dp, end = 10.dp, bottom = 10.dp, top = 2.dp)
        ) {
            Text(
                text = code,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                ),
                color = colors.textPrimary
            )
        }
    }
}

@Composable
internal fun rememberInlineMarkdown(
    source: String,
    codeBackground: Color,
    linkColor: Color
): AnnotatedString = remember(source, codeBackground, linkColor) {
    renderInlineMarkdown(source, codeBackground, linkColor)
}

internal fun renderInlineMarkdown(
    source: String,
    codeBackground: Color,
    linkColor: Color
): AnnotatedString = buildAnnotatedString {
    var index = 0
    val length = source.length
    while (index < length) {
        when {
            source.startsWith("**", index) -> {
                val end = source.indexOf("**", index + 2)
                if (end > index + 2) {
                    pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                    append(source.substring(index + 2, end))
                    pop()
                    index = end + 2
                } else {
                    append("**")
                    index += 2
                }
            }

            source.startsWith("~~", index) -> {
                val end = source.indexOf("~~", index + 2)
                if (end > index + 2) {
                    pushStyle(SpanStyle(textDecoration = TextDecoration.LineThrough))
                    append(source.substring(index + 2, end))
                    pop()
                    index = end + 2
                } else {
                    append("~~")
                    index += 2
                }
            }

            source[index] == '`' -> {
                val end = source.indexOf('`', index + 1)
                if (end > index + 1) {
                    pushStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            background = codeBackground,
                            fontSize = 13.sp
                        )
                    )
                    append(" ${source.substring(index + 1, end)} ")
                    pop()
                    index = end + 1
                } else {
                    append('`')
                    index++
                }
            }

            source[index] == '*' && !source.startsWith("**", index) -> {
                val end = source.indexOf('*', index + 1)
                if (end > index + 1 && source[index + 1] != ' ') {
                    pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                    append(source.substring(index + 1, end))
                    pop()
                    index = end + 1
                } else {
                    append('*')
                    index++
                }
            }

            source[index] == '[' -> {
                val closeBracket = source.indexOf(']', index + 1)
                if (closeBracket > index + 1 && closeBracket + 1 < length && source[closeBracket + 1] == '(') {
                    val closeParen = source.indexOf(')', closeBracket + 2)
                    if (closeParen > closeBracket + 2) {
                        val label = source.substring(index + 1, closeBracket)
                        pushStyle(
                            SpanStyle(
                                color = linkColor,
                                textDecoration = TextDecoration.Underline,
                                fontWeight = FontWeight.Medium
                            )
                        )
                        append(label)
                        pop()
                        index = closeParen + 1
                    } else {
                        append('[')
                        index++
                    }
                } else {
                    append('[')
                    index++
                }
            }

            else -> {
                append(source[index])
                index++
            }
        }
    }
}

private val NUMBERED_ITEM = Regex("^(\\d+\\.)\\s+(.*)$")
private val BULLET_ITEM = Regex("^[-*•]\\s+(.*)$")
private val HEADING_LINE = Regex("^(#{1,3})\\s+(.*)$")

private fun parseMarkdownBlocks(raw: String): List<MarkdownBlock> {
    val lines = raw.replace("\r\n", "\n").split('\n')
    val blocks = mutableListOf<MarkdownBlock>()
    val paragraph = mutableListOf<String>()
    var inFence = false
    var fenceLang = ""
    val fenceLines = mutableListOf<String>()

    fun flushParagraph() {
        if (paragraph.isNotEmpty()) {
            blocks += MarkdownBlock.Paragraph(paragraph.joinToString("\n").trim())
            paragraph.clear()
        }
    }

    for (line in lines) {
        val trimmed = line.trim()
        if (trimmed.startsWith("```")) {
            if (inFence) {
                blocks += MarkdownBlock.CodeFence(fenceLang, fenceLines.joinToString("\n"))
                fenceLines.clear()
                fenceLang = ""
                inFence = false
            } else {
                flushParagraph()
                fenceLang = trimmed.removePrefix("```").trim()
                inFence = true
            }
            continue
        }
        if (inFence) {
            fenceLines += line
            continue
        }
        if (trimmed.isEmpty()) {
            flushParagraph()
            continue
        }
        val headingMatch = HEADING_LINE.matchEntire(trimmed)
        if (headingMatch != null) {
            flushParagraph()
            blocks += MarkdownBlock.Heading(headingMatch.groupValues[1].length, headingMatch.groupValues[2].trim())
            continue
        }
        if (trimmed.startsWith(">")) {
            flushParagraph()
            blocks += MarkdownBlock.Quote(trimmed.removePrefix(">").trim())
            continue
        }
        val bulletMatch = BULLET_ITEM.matchEntire(trimmed)
        if (bulletMatch != null) {
            flushParagraph()
            blocks += MarkdownBlock.ListItem("•", bulletMatch.groupValues[1].trim())
            continue
        }
        val numberMatch = NUMBERED_ITEM.matchEntire(trimmed)
        if (numberMatch != null) {
            flushParagraph()
            blocks += MarkdownBlock.ListItem(numberMatch.groupValues[1], numberMatch.groupValues[2].trim())
            continue
        }
        paragraph += line
    }

    if (inFence && fenceLines.isNotEmpty()) {
        blocks += MarkdownBlock.CodeFence(fenceLang, fenceLines.joinToString("\n"))
    }
    flushParagraph()
    return blocks
}
