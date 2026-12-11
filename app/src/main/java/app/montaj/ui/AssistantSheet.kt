package app.montaj.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import app.montaj.ai.ChatItem

private val suggestions = listOf(
    "Make a complete montage for me",
    "Pick my best moments from the last 30 days",
    "Find upbeat music that fits",
    "Use smoother, cinematic transitions",
    "Add subtitles and a nice title",
    "Make it shorter, about 30 seconds",
    "Export the video",
)

@UnstableApi
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AssistantSheet(vm: MontajViewModel, onDismiss: () -> Unit) {
    var input by remember { mutableStateOf("") }
    val list = rememberLazyListState()
    LaunchedEffect(vm.chat.size) { if (vm.chat.isNotEmpty()) list.animateScrollToItem(vm.chat.lastIndex) }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Panel, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxHeight(0.85f).padding(horizontal = 16.dp).imePadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.AutoAwesome, null, tint = ClaudeTint)
                Spacer(Modifier.width(8.dp))
                Text("Claude", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                if (vm.claudeUndoMark > 0 && !vm.assistantBusy) {
                    TextButton(onClick = vm::undoClaude) { Icon(Icons.AutoMirrored.Filled.Undo, null); Spacer(Modifier.width(4.dp)); Text("Undo changes") }
                }
                TextButton(onClick = vm::newChat, enabled = !vm.assistantBusy) { Text("New chat") }
            }

            LazyColumn(Modifier.weight(1f), state = list, verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                if (vm.chat.isEmpty()) {
                    item {
                        Text(
                            "Tell me what you want and I'll edit the whole thing: clips, timing, style, transitions, music, captions and export.",
                            color = Muted,
                        )
                    }
                }
                items(vm.chat) { item ->
                    when (item) {
                        is ChatItem.User -> Bubble(item.text, mine = true)
                        is ChatItem.Assistant -> Bubble(item.text, mine = false)
                        is ChatItem.Action -> Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 6.dp)) {
                            Icon(if (item.ok) Icons.Default.Bolt else Icons.Default.ErrorOutline, null, Modifier.size(16.dp), tint = if (item.ok) Gold else Color(0xFFFF6B6B))
                            Spacer(Modifier.width(6.dp))
                            Text(item.label, color = Muted, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                if (vm.assistantBusy) item { LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 4.dp), color = ClaudeTint) }
            }

            if (!vm.assistantBusy) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 6.dp)) {
                    items(suggestions) { s -> SuggestionChip(onClick = { vm.askClaude(s) }, label = { Text(s) }) }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 12.dp)) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    placeholder = { Text("Ask Claude to edit…") },
                    modifier = Modifier.weight(1f),
                    maxLines = 4,
                    shape = RoundedCornerShape(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                FilledIconButton(
                    onClick = { vm.askClaude(input); input = "" },
                    enabled = input.isNotBlank() && !vm.assistantBusy,
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = ClaudeTint),
                ) { Icon(Icons.AutoMirrored.Filled.Send, "Send") }
            }
        }
    }
}

@Composable
private fun Bubble(text: String, mine: Boolean) {
    Box(Modifier.fillMaxWidth(), contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart) {
        Text(
            text,
            Modifier.widthIn(max = 300.dp)
                .background(if (mine) Ember.copy(alpha = 0.22f) else PanelHigh, RoundedCornerShape(18.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp),
        )
    }
}
