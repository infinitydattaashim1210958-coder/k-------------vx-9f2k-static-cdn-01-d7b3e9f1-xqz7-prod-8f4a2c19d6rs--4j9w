package com.cloudshelf.reader

import com.cloudshelf.reader.domain.model.AnnotationPayload
import com.cloudshelf.reader.domain.model.NormalizedPoint
import com.cloudshelf.reader.domain.model.RenderedAnnotation
import com.cloudshelf.reader.feature.reader.AnnotationEngine
import com.cloudshelf.reader.feature.reader.PdfDocumentTools
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickPreviewAndPdfToolsTest {

    @Test
    fun parsePageRangesHandlesRangesReversedOrderAndClamping() {
        assertEquals(emptyList<Int>(), PdfDocumentTools.parsePageRanges("1-3", 0))
        assertEquals(listOf(0, 1, 2, 3), PdfDocumentTools.parsePageRanges("", 4))
        assertEquals(listOf(0, 1, 2, 4, 7, 6), PdfDocumentTools.parsePageRanges("1-3, 5, 8-7", 10))
        assertEquals(listOf(0, 1, 2, 3, 4), PdfDocumentTools.parsePageRanges("1-99", 5))
    }

    @Test
    fun annotationEngineSupportsImageStampHitTestTranslateAndRoundTrip() {
        val stamp = AnnotationPayload.ImageStampItem(
            imagePath = "/tmp/sig.png",
            topLeft = NormalizedPoint(0.2f, 0.3f),
            bottomRight = NormalizedPoint(0.6f, 0.5f),
            alpha = 0.9f
        )
        assertTrue(AnnotationEngine.hitTest(stamp, NormalizedPoint(0.4f, 0.4f)))
        assertFalse(AnnotationEngine.hitTest(stamp, NormalizedPoint(0.1f, 0.1f)))

        val moved = AnnotationEngine.translate(stamp, 0.1f, -0.1f) as AnnotationPayload.ImageStampItem
        assertEquals(0.3f, moved.topLeft.x, 0.001f)
        assertEquals(0.2f, moved.topLeft.y, 0.001f)
        assertEquals(0.7f, moved.bottomRight.x, 0.001f)
        assertEquals(0.4f, moved.bottomRight.y, 0.001f)

        val item = RenderedAnnotation(id = "stamp-1", bookId = "book-1", pageNumber = 0, payload = moved)
        val restored = AnnotationEngine.fromDomainItem(AnnotationEngine.toDomainItem(item))
        assertNotNull(restored)
        val restoredPayload = restored?.payload as AnnotationPayload.ImageStampItem
        assertEquals("/tmp/sig.png", restoredPayload.imagePath)
        assertEquals(0.9f, restoredPayload.alpha, 0.001f)
    }
}
