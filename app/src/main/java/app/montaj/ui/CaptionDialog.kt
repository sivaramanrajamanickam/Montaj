package app.montaj.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import app.montaj.model.Caption
import app.montaj.model.CaptionFont
import app.montaj.model.CaptionPosition
import app.montaj.render.CaptionRenderer

private val swatches = listOf(
    "#FFFFFF", "#FFEB3B", "#FFC24B", "#FF7A45", "#FF5A5F", "#F48FB1", "#B388FF", "#4FC3F7", "#69F0AE", "#000000",
)

private fun CaptionFont.preview(): FontFamily = when (this) {
    CaptionFont.SANS, CaptionFont.CONDENSED -> FontFamily.SansSerif
    CaptionFont.SERIF -> FontFamily.Serif
    CaptionFont.MONO -> FontFamily.Monospace
    CaptionFont.CURSIVE, CaptionFont.CASUAL -> FontFamily.Cursive
}

/**
 * Add or edit a piece of text: what it says, when it shows, and how it looks.
 * The preview at the top is rendered exactly like the final video.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CaptionDialog(
    initial: Caption,
    isNew: Boolean,
    totalMs: Long,
    onSave: (Caption, applyStyleToAllSubtitles: Boolean) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(initial.text) }
    var start by remember { mutableLongStateOf(initial.startMs) }
    var length by remember { mutableLongStateOf((initial.endMs - initial.startMs).coerceAtLeast(500)) }
    var style by remember { mutableStateOf(initial.style) }
    var applyAll by remember { mutableStateOf(false) }

    val preview = remember(text, style) { CaptionRenderer.render(text.ifBlank { "Your text" }, style).asImageBitmap() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) "Add text" else "Edit text") },
        confirmButton = {
            Button(
                onClick = {
                    val end = (start + length).coerceAtMost(maxOf(totalMs, start + 500))
                    onSave(initial.copy(text = text.trim(), startMs = start, endMs = end, style = style), applyAll)
                },
                enabled = text.isNotBlank(),
            ) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (!isNew) TextButton(onClick = onDelete) { Text("Delete", color = Color(0xFFFF6B6B)) }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // Live preview on a 16:9 dark frame.
                Box(
                    Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color(0xFF2B2B33), RoundedCornerShape(12.dp)),
                    contentAlignment = when (style.position) {
                        CaptionPosition.TOP -> Alignment.TopCenter
                        CaptionPosition.MIDDLE -> Alignment.Center
                        CaptionPosition.BOTTOM -> Alignment.BottomCenter
                    },
                ) {
                    BoxWithConstraints(Modifier.fillMaxSize().padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                        val scale = maxWidth / 1920f
                        Image(
                            preview, null,
                            Modifier.size(width = scale * preview.width.toFloat(), height = scale * preview.height.toFloat())
                                .align(
                                    when (style.position) {
                                        CaptionPosition.TOP -> Alignment.TopCenter
                                        CaptionPosition.MIDDLE -> Alignment.Center
                                        CaptionPosition.BOTTOM -> Alignment.BottomCenter
                                    }
                                ),
                        )
                    }
                }

                OutlinedTextField(text, { text = it }, label = { Text("Text") }, modifier = Modifier.fillMaxWidth(), maxLines = 3)

                Text("Shows at ${formatTime(start)} for ${formatSeconds(length)}", style = MaterialTheme.typography.labelLarge)
                Slider(
                    value = start.toFloat(),
                    onValueChange = { start = it.toLong() },
                    valueRange = 0f..maxOf(1f, totalMs.toFloat()),
                )
                Slider(value = length.toFloat(), onValueChange = { length = (it / 100).toLong() * 100 }, valueRange = 500f..10000f)

                Text("Font", style = MaterialTheme.typography.labelLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(CaptionFont.entries) { f ->
                        FilterChip(
                            selected = style.font == f,
                            onClick = { style = style.copy(font = f) },
                            label = { Text(f.name.lowercase().replaceFirstChar { it.uppercase() }, fontFamily = f.preview()) },
                        )
                    }
                }

                Text("Colour", style = MaterialTheme.typography.labelLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(swatches) { hex ->
                        val c = Color(CaptionRenderer.parseColor(hex))
                        Box(
                            Modifier.size(32.dp).background(c, CircleShape)
                                .border(if (style.colorHex.equals(hex, true)) 3.dp else 1.dp, if (style.colorHex.equals(hex, true)) Ember else Color(0x55FFFFFF), CircleShape)
                                .clickable { style = style.copy(colorHex = hex) }
                        )
                    }
                }

                Text("Size", style = MaterialTheme.typography.labelLarge)
                Slider(value = style.sizePx.toFloat(), onValueChange = { style = style.copy(sizePx = it.toInt()) }, valueRange = 28f..140f)

                Text("Style", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(style.bold, { style = style.copy(bold = !style.bold) }, label = { Text("Bold") })
                    FilterChip(style.outline, { style = style.copy(outline = !style.outline) }, label = { Text("Outline") })
                    FilterChip(style.shadow, { style = style.copy(shadow = !style.shadow) }, label = { Text("Shadow") })
                    FilterChip(style.background, { style = style.copy(background = !style.background) }, label = { Text("Box") })
                }

                Text("Position", style = MaterialTheme.typography.labelLarge)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    CaptionPosition.entries.forEachIndexed { i, p ->
                        SegmentedButton(
                            selected = style.position == p,
                            onClick = { style = style.copy(position = p) },
                            shape = SegmentedButtonDefaults.itemShape(i, CaptionPosition.entries.size),
                        ) { Text(p.name.lowercase().replaceFirstChar { it.uppercase() }) }
                    }
                }

                if (initial.isSubtitle) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(applyAll, { applyAll = it })
                        Text("Use this look for all subtitles")
                    }
                }
            }
        },
    )
}
