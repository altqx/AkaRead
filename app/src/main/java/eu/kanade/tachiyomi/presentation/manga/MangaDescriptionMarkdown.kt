package eu.kanade.tachiyomi.presentation.manga

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage

private const val INLINE_IMAGE_TAG = "markdown_inline_image"
private val DescriptionImageShape = RoundedCornerShape(8.dp)
private val DescriptionChipShape = RoundedCornerShape(8.dp)
private val CodeBlockShape = RoundedCornerShape(8.dp)
private val BulletMarkers = listOf("•", "◦", "▸", "▹")

@Composable
internal fun MangaDescriptionMarkdown(
    blocks: List<DescriptionBlock>,
    textColor: Color,
    titleColor: Color,
    linkColor: Color,
    renderImages: Boolean,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val bodyStyle = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp)
    val codeBackground = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    val dividerColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
    val linkStyles =
        remember(linkColor) {
            TextLinkStyles(
                style =
                    SpanStyle(
                        color = linkColor,
                        fontWeight = FontWeight.Medium,
                        textDecoration = TextDecoration.Underline,
                    ),
            )
        }
    val linkListener =
        remember(onOpenUrl) {
            LinkInteractionListener { annotation ->
                if (annotation is LinkAnnotation.Url) {
                    onOpenUrl(annotation.url)
                }
            }
        }
    val inlineContent =
        remember(linkColor, bodyStyle.fontSize) {
            mapOf(
                INLINE_IMAGE_TAG to
                    InlineTextContent(
                        placeholder =
                            Placeholder(
                                width = bodyStyle.fontSize * 1.15f,
                                height = bodyStyle.fontSize * 1.15f,
                                placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter,
                            ),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Image,
                            contentDescription = null,
                            tint = linkColor,
                        )
                    },
            )
        }

    Column(modifier = modifier.fillMaxWidth()) {
        blocks.forEachIndexed { index, block ->
            val topPadding =
                when {
                    index == 0 -> 0.dp
                    block is DescriptionBlock.ListItem && blocks[index - 1] is DescriptionBlock.ListItem -> 4.dp
                    else -> 8.dp
                }
            DescriptionBlockContent(
                block = block,
                bodyStyle = bodyStyle,
                textColor = textColor,
                titleColor = titleColor,
                linkColor = linkColor,
                codeBackground = codeBackground,
                dividerColor = dividerColor,
                linkStyles = linkStyles,
                linkListener = linkListener,
                inlineContent = inlineContent,
                renderImages = renderImages,
                onOpenUrl = onOpenUrl,
                modifier = Modifier.padding(top = topPadding),
            )
        }
    }
}

@Composable
private fun DescriptionBlockContent(
    block: DescriptionBlock,
    bodyStyle: TextStyle,
    textColor: Color,
    titleColor: Color,
    linkColor: Color,
    codeBackground: Color,
    dividerColor: Color,
    linkStyles: TextLinkStyles,
    linkListener: LinkInteractionListener,
    inlineContent: Map<String, InlineTextContent>,
    renderImages: Boolean,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    when (block) {
        is DescriptionBlock.Heading -> {
            val style = headingStyle(block.level, bodyStyle)
            val annotated =
                remember(block.inlines, codeBackground, linkStyles, linkListener) {
                    buildMarkdownAnnotatedString(
                        inlines = block.inlines,
                        codeBackground = codeBackground,
                        linkStyles = linkStyles,
                        linkListener = linkListener,
                        embedInlineImages = true,
                    )
                }
            Text(
                text = annotated,
                style = style,
                color = titleColor,
                inlineContent = inlineContent,
                modifier = modifier.fillMaxWidth(),
            )
        }
        is DescriptionBlock.Paragraph -> {
            DescriptionParagraph(
                inlines = block.inlines,
                bodyStyle = bodyStyle,
                textColor = textColor,
                linkColor = linkColor,
                codeBackground = codeBackground,
                linkStyles = linkStyles,
                linkListener = linkListener,
                inlineContent = inlineContent,
                renderImages = renderImages,
                onOpenUrl = onOpenUrl,
                modifier = modifier,
            )
        }
        is DescriptionBlock.Image -> {
            if (renderImages) {
                DescriptionImageBlock(
                    alt = block.alt,
                    imageUrl = block.url,
                    clickUrl = block.url,
                    linkColor = linkColor,
                    onOpenUrl = onOpenUrl,
                    modifier = modifier,
                )
            } else {
                DescriptionImageChip(
                    alt = block.alt,
                    url = block.url,
                    icon = Icons.Outlined.Image,
                    linkColor = linkColor,
                    onOpenUrl = onOpenUrl,
                    modifier = modifier,
                )
            }
        }
        is DescriptionBlock.CodeBlock -> {
            Surface(
                shape = CodeBlockShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = modifier.fillMaxWidth(),
            ) {
                Box(
                    modifier =
                        Modifier
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = block.code,
                        style =
                            bodyStyle.copy(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                            ),
                        color = textColor,
                    )
                }
            }
        }
        is DescriptionBlock.BlockQuote -> {
            Row(
                modifier =
                    modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
            ) {
                Box(
                    modifier =
                        Modifier
                            .width(3.dp)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(2.dp))
                            .background(linkColor.copy(alpha = 0.55f)),
                )
                Column(
                    modifier =
                        Modifier
                            .weight(1f)
                            .padding(start = 12.dp, top = 2.dp, bottom = 2.dp),
                ) {
                    block.blocks.forEachIndexed { index, child ->
                        DescriptionBlockContent(
                            block = child,
                            bodyStyle = bodyStyle.copy(fontStyle = FontStyle.Italic),
                            textColor = textColor.copy(alpha = 0.88f),
                            titleColor = titleColor,
                            linkColor = linkColor,
                            codeBackground = codeBackground,
                            dividerColor = dividerColor,
                            linkStyles = linkStyles,
                            linkListener = linkListener,
                            inlineContent = inlineContent,
                            renderImages = renderImages,
                            onOpenUrl = onOpenUrl,
                            modifier = Modifier.padding(top = if (index == 0) 0.dp else 6.dp),
                        )
                    }
                }
            }
        }
        is DescriptionBlock.ListItem -> {
            val marker =
                if (block.ordered) {
                    "${block.number}."
                } else {
                    BulletMarkers[block.depth % BulletMarkers.size]
                }
            val startIndent: Dp = (block.depth * 14).dp
            val annotated =
                remember(block.inlines, codeBackground, linkStyles, linkListener) {
                    buildMarkdownAnnotatedString(
                        inlines = block.inlines,
                        codeBackground = codeBackground,
                        linkStyles = linkStyles,
                        linkListener = linkListener,
                        embedInlineImages = true,
                    )
                }
            Row(
                modifier =
                    modifier
                        .fillMaxWidth()
                        .padding(start = startIndent),
                verticalAlignment = Alignment.Top,
            ) {
                Text(
                    text = marker,
                    style = bodyStyle,
                    color = textColor,
                    modifier = Modifier.padding(end = 6.dp),
                )
                Text(
                    text = annotated,
                    style = bodyStyle,
                    color = textColor,
                    inlineContent = inlineContent,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        DescriptionBlock.HorizontalRule -> {
            HorizontalDivider(
                color = dividerColor,
                modifier = modifier.fillMaxWidth(),
            )
        }
    }
}

private sealed interface ParagraphSegment {
    data class TextRun(
        val inlines: List<DescriptionInline>,
    ) : ParagraphSegment

    data class ImageRun(
        val alt: String,
        val imageUrl: String,
        val clickUrl: String,
    ) : ParagraphSegment
}

@Composable
private fun DescriptionParagraph(
    inlines: List<DescriptionInline>,
    bodyStyle: TextStyle,
    textColor: Color,
    linkColor: Color,
    codeBackground: Color,
    linkStyles: TextLinkStyles,
    linkListener: LinkInteractionListener,
    inlineContent: Map<String, InlineTextContent>,
    renderImages: Boolean,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!renderImages) {
        val annotated =
            remember(inlines, codeBackground, linkStyles, linkListener) {
                buildMarkdownAnnotatedString(
                    inlines = inlines,
                    codeBackground = codeBackground,
                    linkStyles = linkStyles,
                    linkListener = linkListener,
                    embedInlineImages = true,
                )
            }
        Text(
            text = annotated,
            style = bodyStyle,
            color = textColor,
            inlineContent = inlineContent,
            modifier = modifier.fillMaxWidth(),
        )
        return
    }

    val segments = remember(inlines) { splitParagraphSegments(inlines) }
    if (segments.size == 1 && segments[0] is ParagraphSegment.TextRun) {
        val textRun = segments[0] as ParagraphSegment.TextRun
        val annotated =
            remember(textRun.inlines, codeBackground, linkStyles, linkListener) {
                buildMarkdownAnnotatedString(
                    inlines = textRun.inlines,
                    codeBackground = codeBackground,
                    linkStyles = linkStyles,
                    linkListener = linkListener,
                    embedInlineImages = false,
                )
            }
        Text(
            text = annotated,
            style = bodyStyle,
            color = textColor,
            inlineContent = inlineContent,
            modifier = modifier.fillMaxWidth(),
        )
    } else {
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            segments.forEach { segment ->
                when (segment) {
                    is ParagraphSegment.TextRun -> {
                        val annotated =
                            remember(segment.inlines, codeBackground, linkStyles, linkListener) {
                                buildMarkdownAnnotatedString(
                                    inlines = segment.inlines,
                                    codeBackground = codeBackground,
                                    linkStyles = linkStyles,
                                    linkListener = linkListener,
                                    embedInlineImages = false,
                                )
                            }
                        if (annotated.isNotBlank()) {
                            Text(
                                text = annotated,
                                style = bodyStyle,
                                color = textColor,
                                inlineContent = inlineContent,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    is ParagraphSegment.ImageRun -> {
                        DescriptionImageBlock(
                            alt = segment.alt,
                            imageUrl = segment.imageUrl,
                            clickUrl = segment.clickUrl,
                            linkColor = linkColor,
                            onOpenUrl = onOpenUrl,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DescriptionImageBlock(
    alt: String,
    imageUrl: String,
    clickUrl: String,
    linkColor: Color,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var failed by remember(imageUrl) { mutableStateOf(false) }
    if (failed) {
        DescriptionImageChip(
            alt = alt,
            url = clickUrl,
            icon = Icons.Outlined.BrokenImage,
            linkColor = linkColor,
            onOpenUrl = onOpenUrl,
            modifier = modifier,
        )
    } else {
        AsyncImage(
            model = imageUrl,
            contentDescription = alt.ifBlank { null },
            contentScale = ContentScale.FillWidth,
            onError = { failed = true },
            modifier =
                modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp, max = 360.dp)
                    .clip(DescriptionImageShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .clickable { onOpenUrl(clickUrl) },
        )
    }
}

@Composable
private fun DescriptionImageChip(
    alt: String,
    url: String,
    icon: ImageVector,
    linkColor: Color,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val label =
        remember(alt, url) {
            alt.trim().ifEmpty {
                url.substringAfter("://", url).substringBefore('/').ifEmpty { url }
            }
        }
    Surface(
        shape = DescriptionChipShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier =
            modifier
                .clip(DescriptionChipShape)
                .clickable { onOpenUrl(url) },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = linkColor,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = linkColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun headingStyle(
    level: Int,
    bodyStyle: TextStyle,
): TextStyle =
    when (level) {
        1 -> bodyStyle.copy(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold)
        2 -> bodyStyle.copy(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold)
        3 -> bodyStyle.copy(fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold)
        4 -> bodyStyle.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
        5 -> bodyStyle.copy(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
        else -> bodyStyle.copy(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium)
    }

private fun splitParagraphSegments(inlines: List<DescriptionInline>): List<ParagraphSegment> {
    val segments = mutableListOf<ParagraphSegment>()
    val currentText = mutableListOf<DescriptionInline>()

    fun flushText() {
        val trimmed = trimBoundaryNewlines(currentText)
        if (trimmed.isNotEmpty()) {
            segments.add(ParagraphSegment.TextRun(trimmed))
        }
        currentText.clear()
    }

    inlines.forEach { inline ->
        when {
            inline is DescriptionInline.Image -> {
                flushText()
                segments.add(
                    ParagraphSegment.ImageRun(
                        alt = inline.alt,
                        imageUrl = inline.url,
                        clickUrl = inline.url,
                    ),
                )
            }
            inline is DescriptionInline.Link && inline.label.size == 1 && inline.label[0] is DescriptionInline.Image -> {
                val img = inline.label[0] as DescriptionInline.Image
                flushText()
                segments.add(
                    ParagraphSegment.ImageRun(
                        alt = img.alt,
                        imageUrl = img.url,
                        clickUrl = inline.url,
                    ),
                )
            }
            else -> currentText.add(inline)
        }
    }
    flushText()
    return segments
}

private fun trimBoundaryNewlines(inlines: List<DescriptionInline>): List<DescriptionInline> {
    if (inlines.isEmpty()) return emptyList()
    val result = inlines.toMutableList()
    val first = result.first()
    if (first is DescriptionInline.Text) {
        val stripped = first.text.trimStart('\n')
        if (stripped.isEmpty()) {
            result.removeAt(0)
        } else {
            result[0] = DescriptionInline.Text(stripped)
        }
    }
    if (result.isEmpty()) return emptyList()
    val last = result.last()
    if (last is DescriptionInline.Text) {
        val stripped = last.text.trimEnd('\n')
        if (stripped.isEmpty()) {
            result.removeAt(result.lastIndex)
        } else {
            result[result.lastIndex] = DescriptionInline.Text(stripped)
        }
    }
    return result
}

private fun buildMarkdownAnnotatedString(
    inlines: List<DescriptionInline>,
    codeBackground: Color,
    linkStyles: TextLinkStyles,
    linkListener: LinkInteractionListener,
    embedInlineImages: Boolean,
): AnnotatedString =
    buildAnnotatedString {
        appendInlines(
            inlines = inlines,
            codeBackground = codeBackground,
            linkStyles = linkStyles,
            linkListener = linkListener,
            embedInlineImages = embedInlineImages,
        )
    }

private fun AnnotatedString.Builder.appendInlines(
    inlines: List<DescriptionInline>,
    codeBackground: Color,
    linkStyles: TextLinkStyles,
    linkListener: LinkInteractionListener,
    embedInlineImages: Boolean,
    insideLink: Boolean = false,
) {
    inlines.forEach { inline ->
        when (inline) {
            is DescriptionInline.Text -> append(inline.text)
            is DescriptionInline.Strong ->
                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
                    appendInlines(inline.children, codeBackground, linkStyles, linkListener, embedInlineImages, insideLink)
                }
            is DescriptionInline.Emphasis ->
                withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                    appendInlines(inline.children, codeBackground, linkStyles, linkListener, embedInlineImages, insideLink)
                }
            is DescriptionInline.Strikethrough ->
                withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                    appendInlines(inline.children, codeBackground, linkStyles, linkListener, embedInlineImages, insideLink)
                }
            is DescriptionInline.Code ->
                withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = codeBackground)) {
                    append(inline.code)
                }
            is DescriptionInline.Link -> {
                withLink(
                    LinkAnnotation.Url(
                        url = inline.url,
                        styles = linkStyles,
                        linkInteractionListener = linkListener,
                    ),
                ) {
                    appendInlines(inline.label, codeBackground, linkStyles, linkListener, embedInlineImages, insideLink = true)
                }
            }
            is DescriptionInline.Image -> {
                if (embedInlineImages) {
                    val label = inline.alt.trim().ifEmpty { inline.url.substringAfter("://", inline.url).substringBefore('/') }
                    if (insideLink) {
                        appendInlineContent(INLINE_IMAGE_TAG)
                        if (label.isNotEmpty()) {
                            append(' ')
                            append(label)
                        }
                    } else {
                        withLink(
                            LinkAnnotation.Url(
                                url = inline.url,
                                styles = linkStyles,
                                linkInteractionListener = linkListener,
                            ),
                        ) {
                            appendInlineContent(INLINE_IMAGE_TAG)
                            if (label.isNotEmpty()) {
                                append(' ')
                                append(label)
                            }
                        }
                    }
                } else if (inline.alt.isNotBlank()) {
                    append(inline.alt)
                }
            }
        }
    }
}
