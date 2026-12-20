package eu.kanade.tachiyomi.presentation.manga

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DescriptionMarkdownParserTest {
    @Test
    fun parsesInlineFormattingAndEscapes() {
        val blocks =
            DescriptionMarkdownParser.parse(
                "**bold** __strong__ *italic* _em_ ***both*** ~~strike~~ `code` ``with ` tick`` foo_bar_baz \\*raw\\*",
            )
        assertEquals(1, blocks.size)
        val inlines = (blocks[0] as DescriptionBlock.Paragraph).inlines
        assertTrue(inlines.contains(DescriptionInline.Strong(listOf(DescriptionInline.Text("bold")))))
        assertTrue(inlines.contains(DescriptionInline.Strong(listOf(DescriptionInline.Text("strong")))))
        assertTrue(inlines.contains(DescriptionInline.Emphasis(listOf(DescriptionInline.Text("italic")))))
        assertTrue(inlines.contains(DescriptionInline.Emphasis(listOf(DescriptionInline.Text("em")))))
        assertTrue(
            inlines.contains(
                DescriptionInline.Strong(listOf(DescriptionInline.Emphasis(listOf(DescriptionInline.Text("both"))))),
            ),
        )
        assertTrue(inlines.contains(DescriptionInline.Strikethrough(listOf(DescriptionInline.Text("strike")))))
        assertTrue(inlines.contains(DescriptionInline.Code("code")))
        assertTrue(inlines.contains(DescriptionInline.Code("with ` tick")))
        assertTrue(
            inlines.any { it is DescriptionInline.Text && it.text.contains("foo_bar_baz *raw*") },
        )
    }

    @Test
    fun parsesNestedBoldAndItalicDelimiters() {
        val blocks = DescriptionMarkdownParser.parse("**bold *and italic*** and *italic **and bold***")
        val inlines = (blocks[0] as DescriptionBlock.Paragraph).inlines
        assertEquals(
            listOf(
                DescriptionInline.Strong(
                    listOf(
                        DescriptionInline.Text("bold "),
                        DescriptionInline.Emphasis(listOf(DescriptionInline.Text("and italic"))),
                    ),
                ),
                DescriptionInline.Text(" and "),
                DescriptionInline.Emphasis(
                    listOf(
                        DescriptionInline.Text("italic "),
                        DescriptionInline.Strong(listOf(DescriptionInline.Text("and bold"))),
                    ),
                ),
            ),
            inlines,
        )
    }

    @Test
    fun parsesLinksAutoLinksAndSanitizesUnsafeSchemes() {
        val input =
            "Read [**Wiki**](https://en.wikipedia.org/wiki/Foo_(bar) \"Title\"), " +
                "<https://example.org/docs>, " +
                "bare https://example.net/page_(1). " +
                "Mail <mailto:info@example.com> " +
                "[bad](javascript:alert(1)) " +
                "[data](data:text/html,hi)"
        val blocks = DescriptionMarkdownParser.parse(input)
        val inlines = (blocks[0] as DescriptionBlock.Paragraph).inlines

        val links = inlines.filterIsInstance<DescriptionInline.Link>()
        assertEquals(
            listOf(
                "https://en.wikipedia.org/wiki/Foo_(bar)",
                "https://example.org/docs",
                "https://example.net/page_(1)",
                "mailto:info@example.com",
            ),
            links.map { it.url },
        )
        assertEquals(
            listOf(DescriptionInline.Strong(listOf(DescriptionInline.Text("Wiki")))),
            links[0].label,
        )
        assertTrue(inlines.any { it is DescriptionInline.Text && it.text.contains("bad") && it.text.contains("data") })

        assertNull(DescriptionMarkdownParser.sanitizeUrl("javascript:alert(1)"))
        assertNull(DescriptionMarkdownParser.sanitizeUrl("file:///etc/passwd"))
        assertNull(DescriptionMarkdownParser.sanitizeUrl("http://"))
        assertEquals("https://example.com/a", DescriptionMarkdownParser.sanitizeUrl("<https://example.com/a>"))
    }

    @Test
    fun parsesBlockAndInlineImagesAndRejectsUnsafeImageUrls() {
        val blocks =
            DescriptionMarkdownParser.parse(
                "![Banner](https://cdn.example.com/banner.png \"Banner\")\n\n" +
                    "Inline ![icon](https://cdn.example.com/icon.png) and " +
                    "![bad](javascript:alert(1)) and ![mail](mailto:a@b.com)",
            )
        assertEquals(2, blocks.size)
        assertEquals(
            DescriptionBlock.Image(alt = "Banner", url = "https://cdn.example.com/banner.png"),
            blocks[0],
        )
        val paragraph = blocks[1] as DescriptionBlock.Paragraph
        val images = paragraph.inlines.filterIsInstance<DescriptionInline.Image>()
        assertEquals(
            listOf(DescriptionInline.Image(alt = "icon", url = "https://cdn.example.com/icon.png")),
            images,
        )
        assertTrue(paragraph.inlines.any { it is DescriptionInline.Text && it.text.contains("bad") && it.text.contains("mail") })
        assertTrue(DescriptionMarkdownParser.hasRichBlocks(blocks))
    }

    @Test
    fun parsesHeadingsListsBlockQuotesCodeBlocksAndHorizontalRules() {
        val input =
            """
            # Heading 1 ##
            ### Heading 3
            ---
            - Item one
              - Nested item
            1. First
            2. Second
            > Quoted **line**
            > Second quoted line
            ```kotlin
            val x = 1
            ```
            Line one
            Line two
            """.trimIndent()

        val blocks = DescriptionMarkdownParser.parse(input)
        assertEquals(
            DescriptionBlock.Heading(1, listOf(DescriptionInline.Text("Heading 1"))),
            blocks[0],
        )
        assertEquals(
            DescriptionBlock.Heading(3, listOf(DescriptionInline.Text("Heading 3"))),
            blocks[1],
        )
        assertEquals(DescriptionBlock.HorizontalRule, blocks[2])
        assertEquals(
            DescriptionBlock.ListItem(
                inlines = listOf(DescriptionInline.Text("Item one")),
                ordered = false,
                number = 0,
                depth = 0,
            ),
            blocks[3],
        )
        assertEquals(
            DescriptionBlock.ListItem(
                inlines = listOf(DescriptionInline.Text("Nested item")),
                ordered = false,
                number = 0,
                depth = 1,
            ),
            blocks[4],
        )
        assertEquals(
            DescriptionBlock.ListItem(
                inlines = listOf(DescriptionInline.Text("First")),
                ordered = true,
                number = 1,
                depth = 0,
            ),
            blocks[5],
        )
        assertEquals(
            DescriptionBlock.ListItem(
                inlines = listOf(DescriptionInline.Text("Second")),
                ordered = true,
                number = 2,
                depth = 0,
            ),
            blocks[6],
        )
        val quote = blocks[7] as DescriptionBlock.BlockQuote
        assertEquals(1, quote.blocks.size)
        assertEquals(
            DescriptionBlock.CodeBlock(code = "val x = 1", language = "kotlin"),
            blocks[8],
        )
        assertEquals(
            DescriptionBlock.Paragraph(listOf(DescriptionInline.Text("Line one\nLine two"))),
            blocks[9],
        )
    }

    @Test
    fun handlesMalformedAndDeeplyNestedMarkdownSafely() {
        assertEquals(emptyList<DescriptionBlock>(), DescriptionMarkdownParser.parse("   \n\t  "))

        val unclosedCode = DescriptionMarkdownParser.parse("```text\nunclosed line")
        assertEquals(listOf(DescriptionBlock.CodeBlock("unclosed line", "text")), unclosedCode)

        val broken =
            DescriptionMarkdownParser.parse(
                "**unclosed `tick [label]( https://example.com ![alt](",
            )
        assertEquals(1, broken.size)
        val brokenInlines = (broken[0] as DescriptionBlock.Paragraph).inlines
        assertTrue(brokenInlines.any { it is DescriptionInline.Link && it.url == "https://example.com" })

        val deep = "[".repeat(40) + "inner" + "]".repeat(40) + "(https://example.com)"
        val deepParsed = DescriptionMarkdownParser.parse(deep)
        assertEquals(1, deepParsed.size)
        assertTrue(DescriptionMarkdownParser.toPlainText(deep).contains("inner"))

        val singlePlain = DescriptionMarkdownParser.parse("Just a **simple** note.")
        assertFalse(DescriptionMarkdownParser.hasRichBlocks(singlePlain))
    }

    @Test
    fun stripsMarkdownForCollapsedPlainText() {
        val input =
            """
            # Title

            A **bold** and *italic* ~~old~~ `snippet` with [link](https://example.com) and ![cover](https://img.example/c.png).

            - Bullet item
            > Quoted text

            ---
            End   lines
            """.trimIndent()

        assertEquals(
            "Title A bold and italic old snippet with link and cover. Bullet item Quoted text End lines",
            DescriptionMarkdownParser.toPlainText(input),
        )
    }
}
