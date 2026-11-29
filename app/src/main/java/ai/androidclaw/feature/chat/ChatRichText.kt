package ai.androidclaw.feature.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp

internal sealed interface ChatRichTextBlock {
    data class Heading(
        val level: Int,
        val text: String,
    ) : ChatRichTextBlock

    data class Paragraph(
        val text: String,
    ) : ChatRichTextBlock

    data class BulletList(
        val items: List<String>,
    ) : ChatRichTextBlock

    data class CodeFence(
        val code: String,
    ) : ChatRichTextBlock
}

@Composable
fun ChatRichText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodyLarge,
) {
    val blocks = androidx.compose.runtime.remember(text) { parseChatRichText(text) }
    val uriHandler = LocalUriHandler.current

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        blocks.forEach { block ->
            when (block) {
                is ChatRichTextBlock.Heading -> {
                    Text(
                        text = block.text,
                        style =
                            if (block.level <= 1) {
                                MaterialTheme.typography.titleMedium
                            } else {
                                MaterialTheme.typography.titleSmall
                            },
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                is ChatRichTextBlock.Paragraph -> {
                    RichAnnotatedText(
                        text = block.text,
                        style = style,
                        onOpenUri = uriHandler::openUri,
                    )
                }

                is ChatRichTextBlock.BulletList -> {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        block.items.forEach { item ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = "\u2022",
                                    style = style,
                                )
                                RichAnnotatedText(
                                    text = item,
                                    style = style,
                                    modifier = Modifier.weight(1f),
                                    onOpenUri = uriHandler::openUri,
                                )
                            }
                        }
                    }
                }

                is ChatRichTextBlock.CodeFence -> {
                    Card(
                        colors =
                            CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            ),
                    ) {
                        Text(
                            text = block.code,
                            modifier = Modifier.padding(10.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RichAnnotatedText(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    onOpenUri: (String) -> Unit,
) {
    val inlineCodeStyle = SpanStyle(
        fontFamily = FontFamily.Monospace,
        background = MaterialTheme.colorScheme.surfaceVariant,
    )
    val linkStyle = SpanStyle(
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Medium,
    )
    val baseSpanStyle = style.toSpanStyle()
    val annotated = androidx.compose.runtime.remember(text, style, onOpenUri) {
        buildRichAnnotatedString(
            source = text,
            baseStyle = baseSpanStyle,
            inlineCodeStyle = inlineCodeStyle,
            linkStyle = linkStyle,
            onOpenUri = onOpenUri,
        )
    }
    Text(
        text = annotated,
        modifier = modifier,
        style = style,
    )
}

internal fun parseChatRichText(source: String): List<ChatRichTextBlock> {
    val normalized = source.trimEnd()
    if (normalized.isBlank()) {
        return listOf(ChatRichTextBlock.Paragraph(""))
    }

    val lines = normalized.lines()
    val blocks = mutableListOf<ChatRichTextBlock>()
    var index = 0
    while (index < lines.size) {
        val line = lines[index]
        val trimmed = line.trim()
        if (trimmed.isBlank()) {
            index += 1
            continue
        }
        if (trimmed.startsWith("```")) {
            index += 1
            val codeLines = mutableListOf<String>()
            while (index < lines.size && !lines[index].trim().startsWith("```")) {
                codeLines += lines[index]
                index += 1
            }
            if (index < lines.size && lines[index].trim().startsWith("```")) {
                index += 1
            }
            blocks += ChatRichTextBlock.CodeFence(codeLines.joinToString("\n").trimEnd())
            continue
        }
        if (trimmed.startsWith("#")) {
            val level = trimmed.takeWhile { it == '#' }.length.coerceAtLeast(1)
            val content = trimmed.drop(level).trim()
            blocks += ChatRichTextBlock.Heading(level = level, text = content.ifBlank { trimmed })
            index += 1
            continue
        }
        if (trimmed.startsWith("- ") || trimmed.startsWith("* ")) {
            val items = mutableListOf<String>()
            while (index < lines.size) {
                val bulletLine = lines[index].trim()
                if (!bulletLine.startsWith("- ") && !bulletLine.startsWith("* ")) {
                    break
                }
                items += bulletLine.drop(2).trim()
                index += 1
            }
            blocks += ChatRichTextBlock.BulletList(items)
            continue
        }

        val paragraphLines = mutableListOf(trimmed)
        index += 1
        while (index < lines.size) {
            val next = lines[index].trim()
            if (
                next.isBlank() ||
                next.startsWith("```") ||
                next.startsWith("#") ||
                next.startsWith("- ") ||
                next.startsWith("* ")
            ) {
                break
            }
            paragraphLines += next
            index += 1
        }
        blocks += ChatRichTextBlock.Paragraph(paragraphLines.joinToString(" "))
    }
    return blocks.ifEmpty { listOf(ChatRichTextBlock.Paragraph(normalized)) }
}

internal fun buildRichAnnotatedString(
    source: String,
    baseStyle: SpanStyle,
    inlineCodeStyle: SpanStyle,
    linkStyle: SpanStyle,
    onOpenUri: (String) -> Unit = {},
): AnnotatedString =
    buildAnnotatedString {
        withStyle(baseStyle) {
            var index = 0
            val urlRegex = URL_REGEX
            while (index < source.length) {
                val nextBacktick = source.indexOf('`', index)
                val urlMatch = urlRegex.find(source, index)

                val nextSpecialIndex = when {
                    nextBacktick != -1 && urlMatch != null -> minOf(nextBacktick, urlMatch.range.first)
                    nextBacktick != -1 -> nextBacktick
                    urlMatch != null -> urlMatch.range.first
                    else -> -1
                }

                if (nextSpecialIndex == -1) {
                    append(source.substring(index))
                    break
                }

                if (nextSpecialIndex > index) {
                    append(source.substring(index, nextSpecialIndex))
                    index = nextSpecialIndex
                }

                if (index == nextBacktick) {
                    val closingBacktick = source.indexOf('`', index + 1)
                    if (closingBacktick != -1) {
                        val codeContent = source.substring(index + 1, closingBacktick)
                        withStyle(inlineCodeStyle) {
                            append(codeContent)
                        }
                        index = closingBacktick + 1
                    } else {
                        append('`')
                        index += 1
                    }
                } else if (urlMatch != null && index == urlMatch.range.first) {
                    val url = urlMatch.value
                    withLink(
                        LinkAnnotation.Url(
                            url = url,
                            styles = TextLinkStyles(style = linkStyle),
                            linkInteractionListener = LinkInteractionListener { annotation ->
                                onOpenUri((annotation as? LinkAnnotation.Url)?.url ?: url)
                            }
                        )
                    ) {
                        append(url)
                    }
                    index = urlMatch.range.last + 1
                }
            }
        }
    }

private val URL_REGEX = Regex("https?://[\\w\\-._~:/?#\\[\\]@!$&'()*+,;=%]+")
