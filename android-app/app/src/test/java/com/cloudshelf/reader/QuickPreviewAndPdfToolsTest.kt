package com.cloudshelf.reader

import com.cloudshelf.reader.core.security.ScannedWebLinkHelper
import com.cloudshelf.reader.domain.model.AnnotationPayload
import com.cloudshelf.reader.domain.model.NormalizedPoint
import com.cloudshelf.reader.domain.model.RenderedAnnotation
import com.cloudshelf.reader.feature.pdfeditor.FormOptionPairParser
import com.cloudshelf.reader.feature.reader.AnnotationEngine
import com.cloudshelf.reader.feature.reader.PdfDocumentTools
import com.cloudshelf.reader.feature.reader.ShapeSnapHelper
import com.cloudshelf.reader.feature.reader.SnappedShape
import com.cloudshelf.reader.feature.scanner.ScanSessionState
import com.cloudshelf.reader.feature.scanner.convexQuad
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
            topLeft = NormalizedPoint(0.2f, 0.3f),
            widthNorm = 0.4f,
            heightNorm = 0.2f,
            imagePath = "/tmp/sig.png"
        )
        assertTrue(AnnotationEngine.hitTest(stamp, NormalizedPoint(0.4f, 0.4f)))
        assertFalse(AnnotationEngine.hitTest(stamp, NormalizedPoint(0.1f, 0.1f)))

        val moved = AnnotationEngine.translate(stamp, 0.1f, -0.1f) as AnnotationPayload.ImageStampItem
        assertEquals(0.3f, moved.topLeft.x, 0.001f)
        assertEquals(0.2f, moved.topLeft.y, 0.001f)
        assertEquals(0.4f, moved.widthNorm, 0.001f)
        assertEquals(0.2f, moved.heightNorm, 0.001f)

        val item = RenderedAnnotation(id = "stamp-1", bookId = "book-1", pageNumber = 0, payload = moved)
        val restored = AnnotationEngine.fromDomainItem(AnnotationEngine.toDomainItem(item))
        assertNotNull(restored)
        val restoredPayload = restored?.payload as AnnotationPayload.ImageStampItem
        assertEquals("/tmp/sig.png", restoredPayload.imagePath)
        assertEquals(0.3f, restoredPayload.topLeft.x, 0.001f)
        assertEquals(0.2f, restoredPayload.topLeft.y, 0.001f)
        assertEquals(0.4f, restoredPayload.widthNorm, 0.001f)
        assertEquals(0.2f, restoredPayload.heightNorm, 0.001f)
    }

    @Test
    fun formOptionPairParserHandlesPairsAndOddTrailingFallback() {
        assertTrue(FormOptionPairParser.parsePairs(emptyList()).isEmpty())
        val parsed = FormOptionPairParser.parsePairs(listOf("US", "United States", "CA", "", "OTHER"))
        assertEquals(3, parsed.size)
        assertEquals("US" to "United States", parsed[0].exportValue to parsed[0].label)
        assertEquals("CA" to "CA", parsed[1].exportValue to parsed[1].label)
        assertEquals("OTHER" to "OTHER", parsed[2].exportValue to parsed[2].label)
    }

    @Test
    fun scanSessionStateRoundTripsAndValidatesConvexQuads() {
        val page = ScanSessionState.Page(
            path = "/cache/scans/shot_1.jpg",
            corners = floatArrayOf(0.1f, 0.1f, 0.9f, 0.1f, 0.9f, 0.9f, 0.1f, 0.9f),
            found = ScanSessionState.WHOLE
        )
        val original = ScanSessionState(
            shot = "/cache/scans/pending.jpg",
            retake = 0,
            forImage = false,
            name = "Invoice\t2026",
            pages = listOf(page)
        )
        val decoded = ScanSessionState.decode(original.encode())
        assertNotNull(decoded)
        assertEquals("Invoice 2026", decoded?.name)
        assertEquals(1, decoded?.pages?.size)
        assertEquals("/cache/scans/shot_1.jpg", decoded?.pages?.first()?.path)
        assertTrue(convexQuad(page.corners))
        // Crossed bowtie quad must fail convexity check
        assertFalse(convexQuad(floatArrayOf(0f, 0f, 1f, 1f, 1f, 0f, 0f, 1f)))
    }

    @Test
    fun shapeSnapRecognisesStraightLinesAndRejectsShortJitter() {
        val linePts = (0..10).map { i -> NormalizedPoint(0.1f + i * 0.06f, 0.2f + i * 0.03f) }
        assertTrue(ShapeSnapHelper.recognise(linePts) is SnappedShape.Line)
        assertNull(ShapeSnapHelper.recognise(listOf(NormalizedPoint(0.5f, 0.5f))))
    }

    @Test
    fun scannedWebLinkHelperAllowsHttpHttpsAndRejectsUnsafeSchemes() {
        assertEquals("https://github.com/Chethan616/Artefact", ScannedWebLinkHelper.parseSafeWebUrl("  https://github.com/Chethan616/Artefact  "))
        assertNull(ScannedWebLinkHelper.parseSafeWebUrl("javascript:alert(1)"))
        assertNull(ScannedWebLinkHelper.parseSafeWebUrl("file:///etc/passwd"))
        assertNull(ScannedWebLinkHelper.parseSafeWebUrl("https://example.com:99999/test"))
    }
}
