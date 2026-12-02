package com.cloudshelf.reader.feature.pdfeditor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.cloudshelf.reader.domain.model.DigitalIdRecord
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

data class SignatureValidationSummary(
    val field: String,
    val status: String,
    val signer: String,
    val issuer: String,
    val date: String,
    val reason: String,
    val explanation: String
)

private enum class SignatureTab(val label: String) {
    DRAW("Draw"),
    TYPE("Type"),
    CERTIFICATE("Digital ID"),
    VERIFY("Verify")
}

/**
 * Full Signature Studio sheet supporting:
 * 1) Drawn ink signature rendered to PNG and inserted onto the page
 * 2) Typed signature rendered in script/serif/sans styles
 * 3) Cryptographic PKCS#12 (`.p12` / `.pfx`) PAdES B-B document signing via Rust `sign_document`
 * 4) Honest signature validation listing via Rust `sign_list` (never fabricates trust)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SignatureStudioSheet(
    currentPageZeroBased: Int,
    nativeEngineAvailable: Boolean,
    digitalIds: List<DigitalIdRecord>,
    signatureListJson: JSONObject?,
    onRefreshSignatures: () -> Unit,
    onInsertSignatureImage: (imageFilePath: String) -> Unit,
    onSignWithDigitalId: (
        record: DigitalIdRecord,
        password: String,
        reason: String,
        location: String,
        strokesNorm: List<List<Pair<Float, Float>>>?,
        typedName: String?
    ) -> Unit,
    onImportPkcs12: (android.net.Uri, String) -> Unit,
    onCreateSelfSignedId: (commonName: String, org: String, email: String, password: String) -> Unit,
    onTrustSigner: ((fieldName: String) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var activeTab by remember { mutableIntStateOf(0) }
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    var currentStroke by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var canvasWidth by remember { mutableStateOf(1f) }
    var canvasHeight by remember { mutableStateOf(1f) }
    var inkColor by remember { mutableStateOf(0xFF0F172AL) }

    var typedSignature by remember { mutableStateOf("") }
    var typedFontIndex by remember { mutableIntStateOf(0) }

    var selectedId by remember(digitalIds) { mutableStateOf(digitalIds.firstOrNull()) }
    var idPassword by remember { mutableStateOf("") }
    var signReason by remember { mutableStateOf("") }
    var signLocation by remember { mutableStateOf("") }

    var showCreateIdForm by remember { mutableStateOf(false) }
    var newCn by remember { mutableStateOf("") }
    var newOrg by remember { mutableStateOf("") }
    var newEmail by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var pendingImportPassword by remember { mutableStateOf("") }
    var showImportPwPrompt by remember { mutableStateOf<android.net.Uri?>(null) }

    val pkcsPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) showImportPwPrompt = uri
    }

    LaunchedEffect(activeTab) {
        if (activeTab == SignatureTab.VERIFY.ordinal) {
            onRefreshSignatures()
        }
    }

    val parsedSignatures = remember(signatureListJson) {
        parseSignatureList(signatureListJson)
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Draw, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text("Signature Studio · Page ${currentPageZeroBased + 1}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }

            TabRow(selectedTabIndex = activeTab) {
                SignatureTab.entries.forEachIndexed { idx, tab ->
                    Tab(
                        selected = activeTab == idx,
                        onClick = { activeTab = idx },
                        text = { Text(tab.label) }
                    )
                }
            }

            when (SignatureTab.entries[activeTab]) {
                SignatureTab.DRAW -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        FilterChip(selected = inkColor == 0xFF0F172AL, onClick = { inkColor = 0xFF0F172AL }, label = { Text("Ink Black") })
                        FilterChip(selected = inkColor == 0xFF1D4ED8L, onClick = { inkColor = 0xFF1D4ED8L }, label = { Text("Royal Blue") })
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = { strokes.clear(); currentStroke = emptyList() }) { Text("Clear") }
                    }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        color = Color.White,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(170.dp)
                    ) {
                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(Unit) {
                                    detectDragGestures(
                                        onDragStart = { off ->
                                            canvasWidth = size.width.toFloat().coerceAtLeast(1f)
                                            canvasHeight = size.height.toFloat().coerceAtLeast(1f)
                                            currentStroke = listOf(off)
                                        },
                                        onDrag = { change, _ ->
                                            change.consume()
                                            currentStroke = currentStroke + change.position
                                        },
                                        onDragEnd = {
                                            if (currentStroke.size >= 2) strokes.add(currentStroke)
                                            currentStroke = emptyList()
                                        },
                                        onDragCancel = { currentStroke = emptyList() }
                                    )
                                }
                        ) {
                            val color = Color(inkColor)
                            (strokes + listOf(currentStroke)).forEach { pts ->
                                if (pts.size >= 2) {
                                    val path = androidx.compose.ui.graphics.Path().apply {
                                        moveTo(pts.first().x, pts.first().y)
                                        for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y)
                                    }
                                    drawPath(
                                        path = path,
                                        color = color,
                                        style = Stroke(width = 6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                    )
                                }
                            }
                        }
                    }
                    Button(
                        onClick = {
                            val file = renderStrokesToPng(context, strokes, canvasWidth, canvasHeight, inkColor.toInt())
                            if (file != null) {
                                onInsertSignatureImage(file.absolutePath)
                                onDismiss()
                            }
                        },
                        enabled = strokes.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Insert Drawn Signature on Page")
                    }
                }

                SignatureTab.TYPE -> {
                    OutlinedTextField(
                        value = typedSignature,
                        onValueChange = { typedSignature = it },
                        label = { Text("Full Name or Initials") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = typedFontIndex == 0, onClick = { typedFontIndex = 0 }, label = { Text("Script") })
                        FilterChip(selected = typedFontIndex == 1, onClick = { typedFontIndex = 1 }, label = { Text("Classic Serif") })
                        FilterChip(selected = typedFontIndex == 2, onClick = { typedFontIndex = 2 }, label = { Text("Clean Sans") })
                    }
                    Surface(
                        color = Color.White,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(84.dp)
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                text = typedSignature.ifBlank { "Preview Signature" },
                                color = Color(0xFF0F172A),
                                style = MaterialTheme.typography.headlineSmall.copy(
                                    fontFamily = when (typedFontIndex) {
                                        0 -> FontFamily.Cursive
                                        1 -> FontFamily.Serif
                                        else -> FontFamily.SansSerif
                                    },
                                    fontStyle = if (typedFontIndex == 0) FontStyle.Italic else FontStyle.Normal
                                )
                            )
                        }
                    }
                    Button(
                        onClick = {
                            val file = renderTypedSignatureToPng(context, typedSignature.trim(), typedFontIndex)
                            if (file != null) {
                                onInsertSignatureImage(file.absolutePath)
                                onDismiss()
                            }
                        },
                        enabled = typedSignature.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Insert Typed Signature on Page")
                    }
                }

                SignatureTab.CERTIFICATE -> {
                    if (!nativeEngineAvailable) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                "Cryptographic PKCS#12 PDF signing requires libartefact.so (full NDK build). In stub mode you can still inspect imported certificates or insert drawn/typed visual signatures.",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { pkcsPicker.launch(arrayOf("application/x-pkcs12", "application/octet-stream", "*/*")) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Key, contentDescription = null)
                            Spacer(Modifier.padding(2.dp))
                            Text("Import .p12")
                        }
                        OutlinedButton(
                            onClick = { showCreateIdForm = !showCreateIdForm },
                            enabled = nativeEngineAvailable,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(if (showCreateIdForm) "Cancel" else "Create ID")
                        }
                    }

                    if (showCreateIdForm) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(value = newCn, onValueChange = { newCn = it }, label = { Text("Full Name (CN)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = newOrg, onValueChange = { newOrg = it }, label = { Text("Organization (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = newEmail, onValueChange = { newEmail = it }, label = { Text("Email (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(
                                value = newPassword,
                                onValueChange = { newPassword = it },
                                label = { Text("PKCS#12 Password (min 6 chars)") },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(
                                onClick = {
                                    onCreateSelfSignedId(newCn, newOrg, newEmail, newPassword)
                                    showCreateIdForm = false
                                    newCn = ""; newOrg = ""; newEmail = ""; newPassword = ""
                                },
                                enabled = newCn.isNotBlank() && newPassword.length >= 6,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Generate RSA-2048 Digital ID")
                            }
                        }
                    }

                    if (digitalIds.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            digitalIds.forEach { id ->
                                val isSel = selectedId?.id == id.id
                                Surface(
                                    onClick = { selectedId = id },
                                    tonalElevation = if (isSel) 4.dp else 1.dp,
                                    border = if (isSel) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(Modifier.padding(10.dp)) {
                                        Text(id.displayName, fontWeight = FontWeight.Medium)
                                        Text(
                                            "Issuer: ${id.issuer} · ${if (id.selfSigned) "Self-signed" else "CA issued"}",
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                }
                            }
                        }
                        OutlinedTextField(
                            value = idPassword,
                            onValueChange = { idPassword = it },
                            label = { Text("Certificate Password") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = signReason, onValueChange = { signReason = it }, label = { Text("Reason") }, singleLine = true, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = signLocation, onValueChange = { signLocation = it }, label = { Text("Location") }, singleLine = true, modifier = Modifier.weight(1f))
                        }
                        Button(
                            onClick = {
                                val rec = selectedId ?: return@Button
                                val normStrokes = buildNormalizedStrokesForSign(strokes, canvasWidth, canvasHeight)
                                val typedNameArg = if (normStrokes == null) typedSignature.trim().takeIf { it.isNotBlank() } else null
                                onSignWithDigitalId(rec, idPassword, signReason, signLocation, normStrokes, typedNameArg)
                                onDismiss()
                            },
                            enabled = nativeEngineAvailable && selectedId != null && idPassword.isNotBlank(),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Security, contentDescription = null)
                            Spacer(Modifier.padding(3.dp))
                            Text("Sign Document (PAdES SHA-256)")
                        }
                    } else {
                        Text("No Digital IDs configured yet. Import a .p12/.pfx certificate or create one.", style = MaterialTheme.typography.bodySmall)
                    }
                }

                SignatureTab.VERIFY -> {
                    if (!nativeEngineAvailable) {
                        Text(
                            "Cryptographic signature validation requires the native PdfCraft engine (libartefact.so).",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    } else if (parsedSignatures.isEmpty()) {
                        Text("No digital signature fields found in this document.", style = MaterialTheme.typography.bodyMedium)
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(260.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(parsedSignatures) { sig ->
                                val statusColor = when (sig.status.lowercase()) {
                                    "valid" -> Color(0xFF15803D)
                                    "unknown" -> Color(0xFFB45309)
                                    "invalid" -> Color(0xFFB91C1C)
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                }
                                Surface(
                                    tonalElevation = 1.dp,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, statusColor.copy(alpha = 0.4f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Icon(Icons.Default.VerifiedUser, contentDescription = null, tint = statusColor)
                                            Text("${sig.field} · ${sig.status.uppercase()}", fontWeight = FontWeight.SemiBold, color = statusColor)
                                        }
                                        if (sig.signer.isNotBlank()) Text("Signer: ${sig.signer}", style = MaterialTheme.typography.bodySmall)
                                        if (sig.issuer.isNotBlank()) Text("Issuer: ${sig.issuer}", style = MaterialTheme.typography.bodySmall)
                                        if (sig.date.isNotBlank()) Text("Date: ${sig.date}", style = MaterialTheme.typography.bodySmall)
                                        if (sig.explanation.isNotBlank()) Text(sig.explanation, style = MaterialTheme.typography.bodySmall)
                                        if (sig.status.lowercase() == "unknown" && onTrustSigner != null) {
                                            OutlinedButton(
                                                onClick = { onTrustSigner(sig.field) },
                                                modifier = Modifier.padding(top = 4.dp)
                                            ) {
                                                Text("Trust Signer Certificate")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
        }
    }

    showImportPwPrompt?.let { uri ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showImportPwPrompt = null; pendingImportPassword = "" },
            title = { Text("PKCS#12 Certificate Password") },
            text = {
                OutlinedTextField(
                    value = pendingImportPassword,
                    onValueChange = { pendingImportPassword = it },
                    label = { Text("Password") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onImportPkcs12(uri, pendingImportPassword)
                    showImportPwPrompt = null
                    pendingImportPassword = ""
                }) { Text("Import") }
            },
            dismissButton = {
                TextButton(onClick = { showImportPwPrompt = null; pendingImportPassword = "" }) { Text("Cancel") }
            }
        )
    }
}

private fun parseSignatureList(root: JSONObject?): List<SignatureValidationSummary> {
    if (root == null) return emptyList()
    val arr = root.optJSONArray("signatures") ?: return emptyList()
    return buildList {
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val cert = obj.optJSONObject("certificate")
            add(
                SignatureValidationSummary(
                    field = obj.optString("field", "Signature ${i + 1}"),
                    status = obj.optString("status", "unsigned"),
                    signer = obj.optString("signer", cert?.optString("subject").orEmpty()),
                    issuer = cert?.optString("issuer").orEmpty(),
                    date = obj.optString("date"),
                    reason = obj.optString("reason"),
                    explanation = obj.optString("explanation")
                )
            )
        }
    }
}

private fun renderStrokesToPng(
    context: Context,
    strokes: List<List<Offset>>,
    widthPx: Float,
    heightPx: Float,
    argb: Int
): File? = runCatching {
    val w = 640
    val h = 240
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = argb
        style = Paint.Style.STROKE
        strokeWidth = 7f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    val sx = w / widthPx.coerceAtLeast(1f)
    val sy = h / heightPx.coerceAtLeast(1f)
    strokes.forEach { pts ->
        if (pts.size >= 2) {
            val path = Path().apply {
                moveTo(pts.first().x * sx, pts.first().y * sy)
                for (i in 1 until pts.size) lineTo(pts[i].x * sx, pts[i].y * sy)
            }
            canvas.drawPath(path, paint)
        }
    }
    val out = File(context.filesDir, "signatures").apply { mkdirs() }
    val file = File(out, "sig_${UUID.randomUUID()}.png")
    FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    bmp.recycle()
    file
}.getOrNull()

private fun renderTypedSignatureToPng(
    context: Context,
    name: String,
    fontStyleIdx: Int
): File? = runCatching {
    val w = 640
    val h = 200
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF0F172A.toInt()
        textSize = 72f
        textAlign = Paint.Align.CENTER
        typeface = when (fontStyleIdx) {
            0 -> runCatching { Typeface.createFromAsset(context.assets, "fonts/DancingScript.ttf") }
                .getOrElse { Typeface.create(Typeface.SERIF, Typeface.ITALIC) }
            1 -> Typeface.SERIF
            else -> Typeface.SANS_SERIF
        }
    }
    val yPos = (canvas.height / 2f) - ((paint.descent() + paint.ascent()) / 2f)
    canvas.drawText(name, canvas.width / 2f, yPos, paint)
    val out = File(context.filesDir, "signatures").apply { mkdirs() }
    val file = File(out, "sig_typed_${UUID.randomUUID()}.png")
    FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    bmp.recycle()
    file
}.getOrNull()

private fun buildNormalizedStrokesForSign(
    strokes: List<List<Offset>>,
    canvasWidth: Float,
    canvasHeight: Float,
): List<List<Pair<Float, Float>>>? {
    val valid = strokes.filter { it.size >= 2 }
    if (valid.isEmpty()) return null
    val w = canvasWidth.coerceAtLeast(1f)
    val h = canvasHeight.coerceAtLeast(1f)
    return valid.map { pts ->
        pts.map { pt ->
            val nx = (pt.x / w).coerceIn(0f, 1f)
            val ny = ((h - pt.y) / w).coerceAtLeast(0f)
            nx to ny
        }
    }
}
