package app.montaj.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Shown on the next launch after a crash, so the report can be shared. */
@Composable
fun CrashDialog(report: String, onClose: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Montaj closed unexpectedly") },
        text = {
            Column {
                Text("Sorry about that. Share or copy this report and send it so the problem can be fixed.", color = Muted)
                Spacer(Modifier.height(10.dp))
                SelectionContainer {
                    Text(
                        report,
                        Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState())
                            .background(PanelHigh, RoundedCornerShape(10.dp)).padding(10.dp),
                        fontFamily = FontFamily.Monospace, fontSize = 11.sp,
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_SUBJECT, "Montaj crash report")
                    .putExtra(Intent.EXTRA_TEXT, report)
                context.startActivity(Intent.createChooser(send, "Share crash report"))
            }) { Text("Share") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("Montaj crash report", report))
                }) { Text("Copy") }
                TextButton(onClick = onClose) { Text("Close") }
            }
        },
    )
}
