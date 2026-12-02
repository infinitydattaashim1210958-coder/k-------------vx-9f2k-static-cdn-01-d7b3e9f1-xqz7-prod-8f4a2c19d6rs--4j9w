package com.cloudshelf.reader

import androidx.sqlite.db.SupportSQLiteDatabase
import com.cloudshelf.reader.core.document.DocumentUriHelper
import com.cloudshelf.reader.data.local.CloudShelfDatabase
import com.cloudshelf.reader.domain.model.LocalDocKind
import com.cloudshelf.reader.domain.model.MindMapNode
import com.cloudshelf.reader.feature.notes.MindMapTreeHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

class ProductivityAndMigrationTest {

    @Test
    fun databaseMigrationsExecuteExpectedTablesAndIndexes() {
        val executedSql = mutableListOf<String>()
        val dbProxy = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java)
        ) { _, method, args ->
            if (method.name == "execSQL" && args != null && args.isNotEmpty()) {
                executedSql.add(args[0] as String)
            }
            when (method.returnType) {
                Boolean::class.javaPrimitiveType -> false
                Int::class.javaPrimitiveType -> 0
                Long::class.javaPrimitiveType -> 0L
                else -> null
            }
        } as SupportSQLiteDatabase

        assertEquals(1, CloudShelfDatabase.MIGRATION_1_2.startVersion)
        assertEquals(2, CloudShelfDatabase.MIGRATION_1_2.endVersion)
        assertEquals(2, CloudShelfDatabase.MIGRATION_2_3.startVersion)
        assertEquals(3, CloudShelfDatabase.MIGRATION_2_3.endVersion)

        CloudShelfDatabase.MIGRATION_1_2.migrate(dbProxy)
        CloudShelfDatabase.MIGRATION_2_3.migrate(dbProxy)

        val joined = executedSql.joinToString("\n")
        assertTrue(joined.contains("`reader_preferences`"))
        assertTrue(joined.contains("`note_folders`"))
        assertTrue(joined.contains("`notes`"))
        assertTrue(joined.contains("`todo_lists`"))
        assertTrue(joined.contains("`todo_items`"))
        assertTrue(joined.contains("`recent_local_docs`"))
        assertTrue(joined.contains("`digital_ids`"))
        assertTrue(joined.contains("index_notes_folderId"))
        assertTrue(joined.contains("index_notes_updatedAtEpochMs"))
        assertTrue(joined.contains("index_todo_items_listId"))
        assertTrue(joined.contains("index_recent_local_docs_lastOpenedEpochMs"))
    }

    @Test
    fun mindMapTreeHelperSupportsAddRenameDeleteAndCount() {
        val root = MindMapNode(id = "root", text = "CloudShelf Architecture")
        val withChild = MindMapTreeHelper.addChild(root, "root", "  PDF Engine ")
        assertEquals(2, MindMapTreeHelper.countNodes(withChild))
        val childId = withChild.children.first().id
        assertEquals("PDF Engine", withChild.children.first().text)

        val withGrandChild = MindMapTreeHelper.addChild(withChild, childId, "Annotations")
        assertEquals(3, MindMapTreeHelper.countNodes(withGrandChild))

        val renamed = MindMapTreeHelper.renameNode(withGrandChild, childId, "PdfCraft Core")
        assertEquals("PdfCraft Core", renamed.children.first().text)

        // Removing root is a no-op; removing child removes subtree
        assertEquals(3, MindMapTreeHelper.countNodes(MindMapTreeHelper.removeNode(renamed, "root")))
        val pruned = MindMapTreeHelper.removeNode(renamed, childId)
        assertEquals(1, MindMapTreeHelper.countNodes(pruned))
    }

    @Test
    fun documentUriHelperSanitizesTraversalAndDetectsAllKinds() {
        assertEquals("report.pdf", DocumentUriHelper.sanitizeFileName("../../evil/report.pdf"))
        assertEquals("my_file.docx", DocumentUriHelper.sanitizeFileName("path\\my:file.docx"))
        assertEquals("document", DocumentUriHelper.sanitizeFileName(".."))
        assertEquals("document", DocumentUriHelper.sanitizeFileName(null))

        assertEquals(LocalDocKind.PDF, DocumentUriHelper.detectDocKind("paper.pdf"))
        assertEquals(LocalDocKind.WORD, DocumentUriHelper.detectDocKind("essay.docx"))
        assertEquals(LocalDocKind.WORD, DocumentUriHelper.detectDocKind("letter.odt"))
        assertEquals(LocalDocKind.SHEETS, DocumentUriHelper.detectDocKind("budget.xlsx"))
        assertEquals(LocalDocKind.SHEETS, DocumentUriHelper.detectDocKind("data.csv"))
        assertEquals(LocalDocKind.SLIDES, DocumentUriHelper.detectDocKind("deck.pptx"))
        assertEquals(LocalDocKind.MARKDOWN, DocumentUriHelper.detectDocKind("notes.md"))
        assertEquals(LocalDocKind.TEXT, DocumentUriHelper.detectDocKind("readme.txt"))
        assertEquals(LocalDocKind.EPUB, DocumentUriHelper.detectDocKind("novel.epub"))
        assertEquals(LocalDocKind.COMIC, DocumentUriHelper.detectDocKind("issue1.cbz"))
        assertEquals(LocalDocKind.IMAGE, DocumentUriHelper.detectDocKind("scan.jpg"))
    }
}
