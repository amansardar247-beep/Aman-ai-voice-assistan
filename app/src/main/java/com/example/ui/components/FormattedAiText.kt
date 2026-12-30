package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AmanCardBorder
import com.example.ui.theme.AmanCodeBg
import com.example.ui.theme.AmanCodeText
import com.example.ui.theme.AmanMint

private sealed interface TextBlock {
    data class Heading(val text: String) : TextBlock
    data class Bullet(val marker: String, val text: String) : TextBlock
    data class Paragraph(val text: String) : TextBlock
    data class CodeBlock(val language: String, val code: String) : TextBlock
}

@Composable
fun FormattedAiText(
    text: String,
    modifier: Modifier = Modifier,
) {
    val blocks = remember(text) { parseMarkdownBlocks(text) }

    SelectionContainer {
        Column(
            modifier = modifier,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            blocks.forEach { block ->
                when (block) {
                    is TextBlock.Heading -> {
                        Text(
                            text = parseInlineStyles(block.text, isBoldDefault = true),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }

                    is TextBlock.Bullet -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Text(
                                text = block.marker,
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontWeight = FontWeight.Bold,
                                ),
                                color = AmanMint,
                            )
                            Text(
                                text = parseInlineStyles(block.text),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    is TextBlock.Paragraph -> {
                        Text(
                            text = parseInlineStyles(block.text),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }

                    is TextBlock.CodeBlock -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(AmanCodeBg)
                                .border(1.dp, AmanCardBorder, RoundedCornerShape(12.dp))
                                .padding(12.dp),
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (block.language.isNotBlank()) {
                                    Text(
                                        text = block.language.uppercase(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Text(
                                    text = block.code,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 13.sp,
                                        lineHeight = 20.sp,
                                    ),
                                    color = AmanCodeText,
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun parseMarkdownBlocks(raw: String): List<TextBlock> {
    val lines = raw.replace("\r\n", "\n").split("\n")
    val blocks = mutableListOf<TextBlock>()
    val paragraphBuffer = mutableListOf<String>()
    val codeBuffer = mutableListOf<String>()
    var inCodeBlock = false
    var codeLang = ""

    fun flushParagraph() {
        if (paragraphBuffer.isNotEmpty()) {
            val joined = paragraphBuffer.joinToString("\n").trim()
            if (joined.isNotEmpty()) {
                blocks.add(TextBlock.Paragraph(joined))
            }
            paragraphBuffer.clear()
        }
    }

    for (line in lines) {
        val trimmed = line.trim()
        if (trimmed.startsWith("```")) {
            if (inCodeBlock) {
                blocks.add(TextBlock.CodeBlock(codeLang, codeBuffer.joinToString("\n")))
                codeBuffer.clear()
                codeLang = ""
                inCodeBlock = false
            } else {
                flushParagraph()
                codeLang = trimmed.removePrefix("```").trim()
                inCodeBlock = true
            }
            continue
        }

        if (inCodeBlock) {
            codeBuffer.add(line)
            continue
        }

        if (trimmed.isEmpty()) {
            flushParagraph()
            continue
        }

        val headingMatch = Regex("^#{1,3}\\s+(.+)$").matchEntire(trimmed)
        if (headingMatch != null) {
            flushParagraph()
            blocks.add(TextBlock.Heading(headingMatch.groupValues[1].trim()))
            continue
        }

        val bulletMatch = Regex("^[-*•]\\s+(.+)$").matchEntire(trimmed)
        if (bulletMatch != null) {
            flushParagraph()
            blocks.add(TextBlock.Bullet("•", bulletMatch.groupValues[1].trim()))
            continue
        }

        val orderedMatch = Regex("^([0-9০-৯]+\\.)\\s+(.+)$").matchEntire(trimmed)
        if (orderedMatch != null) {
            flushParagraph()
            blocks.add(TextBlock.Bullet(orderedMatch.groupValues[1], orderedMatch.groupValues[2].trim()))
            continue
        }

        paragraphBuffer.add(trimmed)
    }

    if (inCodeBlock && codeBuffer.isNotEmpty()) {
        blocks.add(TextBlock.CodeBlock(codeLang, codeBuffer.joinToString("\n")))
    }
    flushParagraph()
    return blocks
}

private fun parseInlineStyles(
    input: String,
    isBoldDefault: Boolean = false,
): AnnotatedString = buildAnnotatedString {
    var index = 0
    while (index < input.length) {
        if (input.startsWith("**", index)) {
            val end = input.indexOf("**", index + 2)
            if (end != -1) {
                val content = input.substring(index + 2, end)
                pushStyle(SpanStyle(fontWeight = FontWeight.Bold, color = AmanMint))
                append(content)
                pop()
                index = end + 2
                continue
            }
        }
        if (input[index] == '`') {
            val end = input.indexOf('`', index + 1)
            if (end != -1) {
                val code = input.substring(index + 1, end)
                pushStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        background = AmanCodeBg,
                        color = AmanCodeText,
                        fontSize = 14.sp,
                    )
                )
                append(" $code ")
                pop()
                index = end + 1
                continue
            }
        }
        if (isBoldDefault) {
            pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
            append(input[index])
            pop()
        } else {
            append(input[index])
        }
        index++
    }
}
