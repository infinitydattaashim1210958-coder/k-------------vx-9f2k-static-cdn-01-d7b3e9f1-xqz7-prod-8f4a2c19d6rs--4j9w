package com.cloudshelf.reader.feature.pdfeditor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.ListAlt
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.cloudshelf.reader.core.rustbridge.gen.WidgetInfo
import kotlin.math.roundToInt

data class FormOptionItem(
    val exportValue: String,
    val label: String,
)

object FormOptionPairParser {
    /**
     * Rust `pdfcraft` returns alternating `[export0, label0, export1, label1, ...]` pairs.
     */
    fun parsePairs(rawOptions: List<String>): List<FormOptionItem> {
        if (rawOptions.isEmpty()) return emptyList()
        return rawOptions.chunked(2).mapNotNull { pair ->
            val exp = pair.firstOrNull() ?: return@mapNotNull null
            val lbl = pair.getOrElse(1) { exp }.ifBlank { exp }
            FormOptionItem(exportValue = exp, label = lbl)
        }
    }
}

/**
 * Interactive PDF AcroForm overlay placed over each rendered page showing clickable hit targets
 * for text fields, checkboxes, radio groups, combo boxes, and list boxes.
 */
@Composable
fun PdfFormPageOverlay(
    pageIndex: Int,
    pageWidthPts: Float,
    pageHeightPts: Float,
    widgets: List<WidgetInfo>,
    onWidgetClick: (WidgetInfo) -> Unit,
    modifier: Modifier = Modifier
) {
    val pageWidgets = remember(pageIndex, widgets) {
        widgets.filter { it.page.toInt() == pageIndex && it.rect.size >= 4 && it.kind.lowercase() != "signature" }
    }
    if (pageWidgets.isEmpty() || pageWidthPts <= 0f || pageHeightPts <= 0f) return

    val density = LocalDensity.current
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val wPx = constraints.maxWidth.toFloat()
        val hPx = constraints.maxHeight.toFloat()
        pageWidgets.forEach { w ->
            val x0 = (w.rect[0] / pageWidthPts).coerceIn(0f, 1f) * wPx
            val y0 = (w.rect[1] / pageHeightPts).coerceIn(0f, 1f) * hPx
            val x1 = (w.rect[2] / pageWidthPts).coerceIn(0f, 1f) * wPx
            val y1 = (w.rect[3] / pageHeightPts).coerceIn(0f, 1f) * hPx
            val boxW = (x1 - x0).coerceAtLeast(18f)
            val boxH = (y1 - y0).coerceAtLeast(14f)
            val boxWDp = with(density) { boxW.toDp() }.coerceAtLeast(16.dp)
            val boxHDp = with(density) { boxH.toDp() }.coerceAtLeast(14.dp)

            Surface(
                color = Color(0xFF1B6EF3).copy(alpha = 0.08f),
                border = BorderStroke(1.dp, Color(0xFF1B6EF3).copy(alpha = 0.45f)),
                shape = RoundedCornerShape(3.dp),
                modifier = Modifier
                    .offset { IntOffset(x0.roundToInt(), y0.roundToInt()) }
                    .size(width = boxWDp, height = boxHDp)
                    .clickable(enabled = !w.readOnly) { onWidgetClick(w) }
            ) {
                Box(Modifier.fillMaxSize())
            }
        }
    }
}

/**
 * Full interactive form-filling bottom sheet supporting all AcroForm widget types via `form_fill`
 * and `form_reset`.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfFormSheet(
    widgets: List<WidgetInfo>,
    initialFocusField: String? = null,
    onDismiss: () -> Unit,
    onSubmitValues: (Map<String, Any>) -> Unit,
    onResetForm: () -> Unit
) {
    val editableWidgets = remember(widgets) {
        widgets.filter { it.kind.lowercase() != "signature" && it.kind.lowercase() != "button" }
            .distinctBy { it.field + ":" + (it.export ?: "") }
    }
    val draftTextValues = remember(editableWidgets) {
        mutableStateMapOf<String, String>().apply {
            editableWidgets.forEach { w ->
                if (w.kind.lowercase() in setOf("text", "combo", "list", "radio")) {
                    put(w.field, w.value.orEmpty())
                }
            }
        }
    }
    val draftCheckValues = remember(editableWidgets) {
        mutableStateMapOf<String, Boolean>().apply {
            editableWidgets.filter { it.kind.lowercase() == "checkbox" }.forEach { w ->
                put(w.field, w.on)
            }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.ListAlt, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column {
                        Text("PDF Form Fields", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text("${editableWidgets.size} interactive fields", style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (editableWidgets.isNotEmpty()) {
                    TextButton(onClick = {
                        onResetForm()
                        onDismiss()
                    }) {
                        Text("Reset Form")
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            HorizontalDivider()

            if (editableWidgets.isEmpty()) {
                Text(
                    "No fillable AcroForm fields were detected in this document.",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(vertical = 24.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(380.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val grouped = editableWidgets.groupBy { it.field }
                    items(grouped.entries.toList(), key = { it.key }) { (fieldName, itemsForField) ->
                        val primary = itemsForField.first()
                        val kind = primary.kind.lowercase()
                        val highlighted = fieldName == initialFocusField

                        Surface(
                            tonalElevation = if (highlighted) 4.dp else 1.dp,
                            shape = RoundedCornerShape(12.dp),
                            border = if (highlighted) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "$fieldName · Page ${primary.page.toInt() + 1}",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Medium
                                )
                                when (kind) {
                                    "checkbox" -> {
                                        val checked = draftCheckValues[fieldName] ?: primary.on
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable(enabled = !primary.readOnly) {
                                                    draftCheckValues[fieldName] = !checked
                                                },
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                Icon(
                                                    if (checked) Icons.Default.CheckBox else Icons.Default.CheckBoxOutlineBlank,
                                                    contentDescription = null
                                                )
                                                Text(if (checked) "Checked" else "Unchecked")
                                            }
                                            Switch(
                                                checked = checked,
                                                enabled = !primary.readOnly,
                                                onCheckedChange = { draftCheckValues[fieldName] = it }
                                            )
                                        }
                                    }

                                    "radio" -> {
                                        val selectedExport = draftTextValues[fieldName] ?: primary.value.orEmpty()
                                        val radioItems = itemsForField
                                            .mapNotNull { w -> w.export?.takeIf { e -> e.isNotBlank() }?.let { FormOptionItem(it, it) } }
                                            .ifEmpty { FormOptionPairParser.parsePairs(primary.options) }
                                        radioItems.forEach { opt ->
                                            val isSelected = selectedExport == opt.exportValue
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable(enabled = !primary.readOnly) {
                                                        draftTextValues[fieldName] = opt.exportValue
                                                    }
                                                    .padding(vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Icon(
                                                    if (isSelected) Icons.Default.RadioButtonChecked else Icons.Default.RadioButtonUnchecked,
                                                    contentDescription = null,
                                                    tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                Text(opt.label)
                                            }
                                        }
                                    }

                                    "combo", "list" -> {
                                        var expanded by remember { mutableStateOf(false) }
                                        val currentVal = draftTextValues[fieldName].orEmpty()
                                        val optionItems = remember(primary.options) {
                                            FormOptionPairParser.parsePairs(primary.options)
                                        }
                                        val currentLabel = optionItems.firstOrNull { it.exportValue == currentVal }?.label
                                            ?: currentVal
                                        Box {
                                            OutlinedButton(
                                                onClick = { if (!primary.readOnly) expanded = true },
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(currentLabel.ifBlank { "Select option (${optionItems.size})" })
                                            }
                                            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                                                optionItems.forEach { option ->
                                                    DropdownMenuItem(
                                                        text = { Text(option.label) },
                                                        onClick = {
                                                            draftTextValues[fieldName] = option.exportValue
                                                            expanded = false
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                        if (primary.editable) {
                                            OutlinedTextField(
                                                value = currentVal,
                                                onValueChange = { draftTextValues[fieldName] = it },
                                                label = { Text("Custom value") },
                                                enabled = !primary.readOnly,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                    }

                                    else -> {
                                        OutlinedTextField(
                                            value = draftTextValues[fieldName].orEmpty(),
                                            onValueChange = { next ->
                                                val maxLen = primary.maxLength?.toInt()
                                                draftTextValues[fieldName] = if (maxLen != null && maxLen > 0) next.take(maxLen) else next
                                            },
                                            label = { Text(if (primary.readOnly) "Read-only" else "Enter text") },
                                            enabled = !primary.readOnly,
                                            singleLine = !primary.multiline,
                                            minLines = if (primary.multiline) 3 else 1,
                                            visualTransformation = if (primary.password) PasswordVisualTransformation() else VisualTransformation.None,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                    Text("Cancel")
                }
                Button(
                    onClick = {
                        val values = buildMap<String, Any> {
                            draftTextValues.forEach { (k, v) -> put(k, v) }
                            draftCheckValues.forEach { (k, v) -> put(k, v) }
                        }
                        onSubmitValues(values)
                        onDismiss()
                    },
                    enabled = editableWidgets.isNotEmpty(),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Apply Fields")
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
