package com.cloudshelf.reader

import com.cloudshelf.reader.feature.spreadsheet.CsvSpreadsheetParser
import com.cloudshelf.reader.feature.word.MarkdownViewBlock
import com.cloudshelf.reader.feature.word.PureMarkdownProcessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfficeAndSpreadsheetTest {

    @Test
    fun csvParserHandlesQuotedCommasEscapedQuotesAndRoundTrips() {
        val raw = "Item,\"Qty, Unit\",Note\r\nApples,\"2, kg\",\"She said \"\"fresh\"\"\"\nBananas,5,Ripe"
        val parsed = CsvSpreadsheetParser.parse(raw)
        assertEquals(3, parsed.size)
        assertEquals(listOf("Item", "Qty, Unit", "Note"), parsed[0])
        assertEquals(listOf("Apples", "2, kg", "She said \"fresh\""), parsed[1])
        assertEquals(listOf("Bananas", "5", "Ripe"), parsed[2])

        val serialized = CsvSpreadsheetParser.serialize(parsed)
        val reparsed = CsvSpreadsheetParser.parse(serialized)
        assertEquals(parsed, reparsed)
    }

    @Test
    fun csvColumnLabelsFollowSpreadsheetConvention() {
        assertEquals("A", CsvSpreadsheetParser.columnLabel(0))
        assertEquals("Z", CsvSpreadsheetParser.columnLabel(25))
        assertEquals("AA", CsvSpreadsheetParser.columnLabel(26))
        assertEquals("AB", CsvSpreadsheetParser.columnLabel(27))
    }

    @Test
    fun markdownProcessorParsesBlocksAndTogglesTaskLine() {
        val md = """
            # Weekly Plan
            - [ ] Review PDF annotations
            - [x] Export spreadsheet
            - Plain bullet
            > Read deeply
            ---
            ```kotlin
            val x = 1
            ```
            Summary line
        """.trimIndent()

        val blocks = PureMarkdownProcessor.parse(md)
        assertTrue(blocks[0] is MarkdownViewBlock.Heading)
        assertEquals("Weekly Plan", (blocks[0] as MarkdownViewBlock.Heading).text)

        val t1 = blocks[1] as MarkdownViewBlock.TaskItem
        assertFalse(t1.checked)
        assertEquals("Review PDF annotations", t1.text)

        val t2 = blocks[2] as MarkdownViewBlock.TaskItem
        assertTrue(t2.checked)

        assertTrue(blocks[3] is MarkdownViewBlock.BulletItem)
        assertTrue(blocks[4] is MarkdownViewBlock.Quote)
        assertTrue(blocks[5] is MarkdownViewBlock.Divider)
        assertTrue(blocks[6] is MarkdownViewBlock.CodeBlock)
        assertTrue(blocks[7] is MarkdownViewBlock.Paragraph)

        val toggled = PureMarkdownProcessor.toggleTaskAtLine(md, t1.lineIndex)
        val updatedBlocks = PureMarkdownProcessor.parse(toggled)
        assertTrue((updatedBlocks[1] as MarkdownViewBlock.TaskItem).checked)
    }
}
