package com.cloudshelf.reader.feature.quickpreview

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cloudshelf.reader.MainActivity
import com.cloudshelf.reader.core.common.CloudShelfLaunchExtras
import com.cloudshelf.reader.core.design.GlassSurfaceCard
import com.cloudshelf.reader.core.document.DocumentUriHelper
import com.cloudshelf.reader.core.rustbridge.ArtefactNativeBridge
import com.cloudshelf.reader.data.repository.ProductivityRepository
import com.cloudshelf.reader.domain.model.LocalDocKind
import com.cloudshelf.reader.domain.model.RecentLocalDoc
import com.cloudshelf.reader.feature.spreadsheet.CsvSpreadsheetParser
import com.cloudshelf.reader.feature.widgets.CloudShelfWidgets
import com.cloudshelf.reader.ui.theme.CloudShelfTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

/**
 * Translucent floating Quick Preview card invoked from external file managers, email clients,
 * and share sheets via ACTION_VIEW / ACTION_SEND / ACTION_SEND_MULTIPLE.
 */
@AndroidEntryPoint
class QuickPreviewActivity : ComponentActivity() {

    @Inject lateinit var productivityRepository: ProductivityRepository
    @Inject lateinit var nativeBridge: ArtefactNativeBridge

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uris = extractUris(intent)
        if (uris.isEmpty()) {
            finish()
            return
        }
        setContent {
            CloudShelfTheme {
                QuickPreviewOverlay(
                    uris = uris,
                    productivityRepository = productivityRepository,
                    nativeBridge = nativeBridge,
                    onOpenFull = { staged ->
                        val openIntent = Intent(this, MainActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                            putExtra(CloudShelfLaunchExtras.EXTRA_STAGED_PATH, staged.file.absolutePath)
                            putExtra(CloudShelfLaunchExtras.EXTRA_DOC_KIND, staged.kind.name)
                            putExtra(CloudShelfLaunchExtras.EXTRA_DOC_TITLE, staged.displayName)
                            putExtra(CloudShelfLaunchExtras.EXTRA_URI_KEY, staged.uriKey)
                        }
                        startActivity(openIntent)
                        finish()
                    },
                    onShare = { staged ->
                        DocumentUriHelper.shareFile(
                            this,
                            staged.file,
                            staged.mimeType,
                            "Share ${staged.displayName}"
                        )
                    },
                    onDismiss = { finish() }
                )
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun extractUris(intent: Intent?): List<Uri> {
        if (intent == null) return emptyList()
        return when (intent.action) {
            Intent.ACTION_VIEW -> listOfNotNull(intent.data)
            Intent.ACTION_SEND -> {
                val streamUri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                listOfNotNull(streamUri ?: intent.data)
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val list: ArrayList<Uri>? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
                }
                list.orEmpty()
            }
            else -> listOfNotNull(intent.data)
        }.ifEmpty {
            val clip = intent.clipData ?: return emptyList()
            buildList {
                for (i in 0 until clip.itemCount) {
                    clip.getItemAt(i)?.uri?.let(::add)
                }
            }
        }
    }
}

private sealed class PreviewPayload {
    data object Loading : PreviewPayload()
    data class Error(val message: String) : PreviewPayload()
    data class Ready(
        val staged: DocumentUriHelper.StagedDocument,
        val bitmap: Bitmap? = null,
        val textExcerpt: String? = null,
        val tablePreview: List<List<String>> = emptyList(),
        val pageCount: Int? = null,
    ) : PreviewPayload()
}

@Composable
private fun QuickPreviewOverlay(
    uris: List<Uri>,
    productivityRepository: ProductivityRepository,
    nativeBridge: ArtefactNativeBridge,
    onOpenFull: (DocumentUriHelper.StagedDocument) -> Unit,
    onShare: (DocumentUriHelper.StagedDocument) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var selectedIdx by remember { mutableIntStateOf(0) }
    var payload by remember { mutableStateOf<PreviewPayload>(PreviewPayload.Loading) }

    val activeUri = uris.getOrNull(selectedIdx)

    LaunchedEffect(activeUri) {
        if (activeUri == null) {
            payload = PreviewPayload.Error("No document URI provided")
            return@LaunchedEffect
        }
        payload = PreviewPayload.Loading
        payload = withContext(Dispatchers.IO) {
            val stagedRes = DocumentUriHelper.stageUri(context, activeUri)
            val staged = stagedRes.getOrElse { err ->
                return@withContext PreviewPayload.Error(err.message ?: "Unable to read shared item")
            }
            runCatching {
                productivityRepository.recordRecentLocalDoc(
                    RecentLocalDoc(
                        uriKey = staged.uriKey,
                        displayName = staged.displayName,
                        localPath = staged.file.absolutePath,
                        mimeType = staged.mimeType,
                        docKind = staged.kind,
                        fileSize = staged.fileSize,
                    )
                )
                CloudShelfWidgets.refreshAll(context)
            }

            when (staged.kind) {
                LocalDocKind.PDF -> {
                    val (bmp, count) = renderPdfFirstPage(staged.file)
                    PreviewPayload.Ready(staged = staged, bitmap = bmp, pageCount = count)
                }
                LocalDocKind.IMAGE -> {
                    val bmp = decodeSampledBitmap(staged.file, 1080)
                    PreviewPayload.Ready(staged = staged, bitmap = bmp)
                }
                LocalDocKind.MARKDOWN, LocalDocKind.TEXT -> {
                    val excerpt = runCatching {
                        staged.file.bufferedReader().use { r ->
                            buildString {
                                var lines = 0
                                while (lines < 32) {
                                    val line = r.readLine() ?: break
                                    appendLine(line)
                                    lines++
                                }
                            }
                        }
                    }.getOrNull()
                    PreviewPayload.Ready(staged = staged, textExcerpt = excerpt)
                }
                LocalDocKind.SHEETS -> {
                    val lower = staged.file.name.lowercase()
                    if (lower.endsWith(".csv") || lower.endsWith(".tsv")) {
                        val delim = if (lower.endsWith(".tsv")) '\t' else ','
                        val raw = runCatching { staged.file.takeIf { it.length() < 1_500_000 }?.readText() }.getOrNull().orEmpty()
                        val rows = CsvSpreadsheetParser.parse(raw, delim).take(7).map { it.take(5) }
                        PreviewPayload.Ready(staged = staged, tablePreview = rows)
                    } else {
                        PreviewPayload.Ready(staged = staged)
                    }
                }
                LocalDocKind.WORD -> {
                    val nativePages = if (nativeBridge.isNativeAvailable) {
                        nativeBridge.openDocument(staged.file.absolutePath).getOrNull()?.pageCount
                    } else null
                    val bmp = if (nativeBridge.isNativeAvailable) {
                        nativeBridge.renderPage(staged.file.absolutePath, 0, 900).getOrNull()
                    } else null
                    PreviewPayload.Ready(staged = staged, bitmap = bmp, pageCount = nativePages)
                }
                LocalDocKind.SLIDES -> {
                    val nativeCount = if (nativeBridge.isNativeAvailable) {
                        nativeBridge.openDocument(staged.file.absolutePath).getOrNull()?.pageCount
                    } else null
                    val bmp = if (nativeBridge.isNativeAvailable) {
                        nativeBridge.renderPage(staged.file.absolutePath, 0, 900).getOrNull()
                    } else null
                    PreviewPayload.Ready(staged = staged, bitmap = bmp, pageCount = nativeCount)
                }
                else -> PreviewPayload.Ready(staged = staged)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            )
            .padding(horizontal = 18.dp, vertical = 28.dp),
        contentAlignment = Alignment.Center,
    ) {
        GlassSurfaceCard(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .heightIn(max = 640.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
            cornerRadius = 26.dp,
            contentPadding = PaddingValues(18.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val ready = payload as? PreviewPayload.Ready
                Icon(
                    imageVector = iconForKind(ready?.staged?.kind),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp),
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = ready?.staged?.displayName ?: "Quick Preview",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    ready?.let { item ->
                        val sizeKb = (item.staged.fileSize / 1024L).coerceAtLeast(1L)
                        val pageLabel = item.pageCount?.let { " • $it pages" } ?: ""
                        Text(
                            text = "${item.staged.kind.name} • $sizeKb KB$pageLabel",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Close quick preview")
                }
            }

            if (uris.size > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    uris.forEachIndexed { idx, _ ->
                        FilterChip(
                            selected = selectedIdx == idx,
                            onClick = { selectedIdx = idx },
                            label = { Text("Item ${idx + 1}") },
                        )
                    }
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(min = 180.dp, max = 380.dp),
                contentAlignment = Alignment.Center,
            ) {
                when (val current = payload) {
                    PreviewPayload.Loading -> CircularProgressIndicator()
                    is PreviewPayload.Error -> Text(
                        text = current.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                    is PreviewPayload.Ready -> {
                        when {
                            current.bitmap != null -> {
                                Image(
                                    bitmap = current.bitmap.asImageBitmap(),
                                    contentDescription = current.staged.displayName,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Color.White),
                                )
                            }
                            current.textExcerpt != null -> {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = current.textExcerpt.ifBlank { "(Empty text file)" },
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                        modifier = Modifier
                                            .verticalScroll(rememberScrollState())
                                            .padding(12.dp),
                                    )
                                }
                            }
                            current.tablePreview.isNotEmpty() -> {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .verticalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    current.tablePreview.forEachIndexed { rIdx, row ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            row.forEach { cell ->
                                                Surface(
                                                    shape = RoundedCornerShape(6.dp),
                                                    color = if (rIdx == 0) {
                                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                                                    } else {
                                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                                    },
                                                    modifier = Modifier.weight(1f),
                                                ) {
                                                    Text(
                                                        text = cell,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            else -> {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(16.dp),
                                ) {
                                    Icon(
                                        imageVector = iconForKind(current.staged.kind),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(48.dp),
                                    )
                                    Text(
                                        text = "Ready to open in CloudShelf ${current.staged.kind.name.lowercase().replaceFirstChar { it.uppercase() }} viewer",
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            val readyPayload = payload as? PreviewPayload.Ready
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = { readyPayload?.let { onShare(it.staged) } },
                    enabled = readyPayload != null,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Share")
                }
                Button(
                    onClick = { readyPayload?.let { onOpenFull(it.staged) } },
                    enabled = readyPayload != null,
                    modifier = Modifier.weight(1.4f),
                ) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Open Full Viewer")
                }
            }
        }
    }
}

private fun iconForKind(kind: LocalDocKind?) = when (kind) {
    LocalDocKind.PDF -> Icons.Default.PictureAsPdf
    LocalDocKind.SHEETS -> Icons.Default.TableChart
    LocalDocKind.SLIDES -> Icons.Default.Slideshow
    LocalDocKind.IMAGE -> Icons.Default.Image
    else -> Icons.Default.Description
}

private fun renderPdfFirstPage(file: File): Pair<Bitmap?, Int?> {
    return runCatching {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                val count = renderer.pageCount
                if (count <= 0) return null to 0
                renderer.openPage(0).use { page ->
                    val maxWidth = 900
                    val scale = maxWidth.toFloat() / page.width.coerceAtLeast(1)
                    val w = (page.width * scale).toInt().coerceAtLeast(1)
                    val h = (page.height * scale).toInt().coerceAtLeast(1)
                    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(android.graphics.Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bmp to count
                }
            }
        }
    }.getOrDefault(null to null)
}

private fun decodeSampledBitmap(file: File, maxDim: Int): Bitmap? {
    return runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        var sample = 1
        val largest = maxOf(bounds.outWidth, bounds.outHeight)
        while (largest / sample > maxDim) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        BitmapFactory.decodeFile(file.absolutePath, opts)
    }.getOrNull()
}
