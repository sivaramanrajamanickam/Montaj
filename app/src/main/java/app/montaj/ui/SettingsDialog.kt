package app.montaj.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import app.montaj.ai.ClaudeModels

@UnstableApi
@Composable
fun SettingsDialog(vm: MontajViewModel, onDismiss: () -> Unit) {
    var keyInput by remember { mutableStateOf("") }
    val uri = LocalUriHandler.current
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
        title = { Text("Settings") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Claude assistant", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Optional. When it's on, Claude can run the whole editor for you: pick media, order and trim clips, choose the style, transitions and music, write captions and export. You can undo its changes with one tap.",
                    color = Muted,
                )
                if (!vm.hasApiKey) {
                    Text("It uses your own Anthropic API key, which is stored encrypted on this phone only. Usage is billed to your Anthropic account.", color = Muted)
                    OutlinedTextField(
                        value = keyInput,
                        onValueChange = { keyInput = it },
                        label = { Text("Anthropic API key") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { vm.saveApiKey(keyInput); keyInput = ""; vm.setAssistant(true) }, enabled = keyInput.startsWith("sk-")) { Text("Save key") }
                        TextButton(onClick = { uri.openUri("https://console.anthropic.com/settings/keys") }) { Text("Get a key") }
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Assistant on", modifier = Modifier.weight(1f))
                        Switch(checked = vm.assistantEnabled, onCheckedChange = vm::setAssistant)
                    }
                    Text("Model", style = MaterialTheme.typography.labelLarge)
                    ClaudeModels.all.forEach { (id, label) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = vm.claudeModel == id, onClick = { vm.chooseModel(id) })
                            Text(label)
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Let Claude see clip previews")
                            Text("Sends small thumbnails so it can judge your best shots.", color = Muted, style = MaterialTheme.typography.bodyMedium)
                        }
                        Switch(checked = vm.shareThumbnails, onCheckedChange = vm::chooseShareThumbnails)
                    }
                    var instructions by remember { mutableStateOf(vm.customInstructions) }
                    Text("Instructions for Claude", style = MaterialTheme.typography.labelLarge)
                    Text("Claude follows these in every edit, e.g. \"Keep videos under 60 seconds, prefer calm music, captions in yellow\".", color = Muted, style = MaterialTheme.typography.bodyMedium)
                    OutlinedTextField(
                        value = instructions,
                        onValueChange = { instructions = it },
                        placeholder = { Text("Your editing preferences…") },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (instructions != vm.customInstructions) {
                        Button(onClick = { vm.saveCustomInstructions(instructions) }) { Text("Save instructions") }
                    }
                    OutlinedButton(onClick = vm::removeApiKey) { Text("Remove API key") }
                }
                HorizontalDivider()
                Text("Export quality", style = MaterialTheme.typography.titleMedium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = vm.exportHeight == 1080, onClick = { vm.chooseExportHeight(1080) }); Text("1080p (sharper)")
                    Spacer(Modifier.width(12.dp))
                    RadioButton(selected = vm.exportHeight == 720, onClick = { vm.chooseExportHeight(720) }); Text("720p (faster)")
                }
                Text("720p is safer on phones with less memory.", color = Muted, style = MaterialTheme.typography.bodyMedium)
                HorizontalDivider()
                Text("Music credits", style = MaterialTheme.typography.titleMedium)
                Text("Online tracks come from Openverse and are Creative Commons licensed. Some need a credit line, which Montaj shows in the Music tab so you can paste it into your video description.", color = Muted)
                Text("Auto captions", style = MaterialTheme.typography.titleMedium)
                Text("Speech is turned into subtitles on your phone. The first time, a 40 MB speech model is downloaded.", color = Muted)
            }
        },
    )
}
