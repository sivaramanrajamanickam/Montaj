package app.montaj.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi

@UnstableApi
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PickScreen(vm: MontajViewModel) {
    var showSettings by remember { mutableStateOf(false) }
    var showAssistant by remember { mutableStateOf(false) }
    var autoDays by remember { mutableIntStateOf(30) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(60)) { uris ->
        if (uris.isNotEmpty()) vm.addMedia(uris)
    }
    val perms = if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
    else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        if (res.values.any { it }) vm.autoPickNow(autoDays, 25) else vm.message = "Allow photo access to use Auto select, or pick media yourself."
    }

    Scaffold(
        containerColor = Ink,
        topBar = {
            TopAppBar(
                title = { Text("Montaj", style = MaterialTheme.typography.headlineMedium, color = Gold) },
                actions = {
                    IconButton(onClick = { showSettings = true }) { Icon(Icons.Default.Settings, "Settings") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Ink),
            )
        },
        bottomBar = {
            if (vm.clips.isNotEmpty()) {
                Surface(color = Panel, tonalElevation = 4.dp) {
                    Row(
                        Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("${vm.clips.size} selected", style = MaterialTheme.typography.titleMedium)
                            Text("${vm.clips.count { it.isVideo }} videos · ${vm.clips.count { !it.isVideo }} photos", color = Muted, style = MaterialTheme.typography.bodyMedium)
                        }
                        Button(onClick = { vm.screen = Screen.TEMPLATE }, contentPadding = PaddingValues(horizontal = 22.dp, vertical = 14.dp)) {
                            Text("Choose style")
                            Spacer(Modifier.width(8.dp))
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, null)
                        }
                    }
                }
            }
        },
        floatingActionButton = {
            if (vm.assistantEnabled) ClaudeFab(vm.clips.isNotEmpty()) { showAssistant = true }
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            // Hero card
            Box(
                Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF2A1A14), Color(0xFF1B1622))))
                    .padding(20.dp)
            ) {
                Column {
                    Text("Turn your moments into a movie", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text("Pick photos and videos, choose a style, and Montaj adds the music, transitions and captions.", color = Muted)
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(vertical = 14.dp),
                        ) {
                            Icon(Icons.Default.PhotoLibrary, null); Spacer(Modifier.width(8.dp)); Text("Choose")
                        }
                        FilledTonalButton(
                            onClick = { permLauncher.launch(perms) },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(vertical = 14.dp),
                        ) {
                            Icon(Icons.Default.AutoAwesome, null); Spacer(Modifier.width(8.dp)); Text("Auto select")
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Auto select from the last", color = Muted, style = MaterialTheme.typography.bodyMedium)
                        listOf(7, 30, 90).forEach { d ->
                            FilterChip(selected = autoDays == d, onClick = { autoDays = d }, label = { Text("$d days") })
                        }
                    }
                }
            }

            if (vm.clips.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Your picked media will show up here.", color = Muted)
                }
            } else {
                Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Your clips", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = vm::shuffleClips) { Icon(Icons.Default.Shuffle, null); Spacer(Modifier.width(6.dp)); Text("Shuffle") }
                    TextButton(onClick = { vm.pushUndo("Clear"); vm.clips.clear() }) { Text("Clear") }
                }
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(104.dp),
                    contentPadding = PaddingValues(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    itemsIndexed(vm.clips, key = { _, c -> c.id }) { i, clip ->
                        Box(Modifier.aspectRatio(1f).clip(RoundedCornerShape(14.dp))) {
                            Thumbnail(clip.uri, Modifier.fillMaxSize())
                            Text(
                                "${i + 1}",
                                Modifier.align(Alignment.TopStart).padding(6.dp).background(Color(0x99000000), CircleShape).padding(horizontal = 7.dp, vertical = 2.dp),
                                style = MaterialTheme.typography.labelLarge,
                            )
                            if (clip.isVideo) {
                                Row(
                                    Modifier.align(Alignment.BottomStart).padding(6.dp).background(Color(0x99000000), RoundedCornerShape(6.dp)).padding(horizontal = 5.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(Icons.Default.Videocam, null, Modifier.size(14.dp))
                                    Spacer(Modifier.width(3.dp))
                                    Text(formatTime(clip.sourceDurationMs), style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                            IconButton(
                                onClick = { vm.removeClip(clip) },
                                modifier = Modifier.align(Alignment.TopEnd).size(34.dp),
                            ) {
                                Icon(Icons.Default.Close, "Remove", Modifier.background(Color(0x99000000), CircleShape).padding(3.dp).size(16.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSettings) SettingsDialog(vm) { showSettings = false }
    if (showAssistant) AssistantSheet(vm) { showAssistant = false }
    BusyAndMessages(vm)
}

@Composable
fun ClaudeFab(hasClips: Boolean, onClick: () -> Unit) {
    ExtendedFloatingActionButton(
        onClick = onClick,
        containerColor = ClaudeTint,
        contentColor = Color.Black,
        icon = { Icon(Icons.Default.AutoAwesome, null) },
        text = { Text(if (hasClips) "Ask Claude" else "Let Claude make it") },
        modifier = Modifier.border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(16.dp)),
    )
}

/** Shared busy overlay and snackbar-style messages. */
@UnstableApi
@Composable
fun BusyAndMessages(vm: MontajViewModel) {
    vm.busy?.let { text ->
        AlertDialog(
            onDismissRequest = {},
            confirmButton = { TextButton(onClick = vm::cancelBusy) { Text("Cancel") } },
            title = { Text("Working on it") },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Spacer(Modifier.height(12.dp))
                    Text(text)
                }
            },
        )
    }
    vm.message?.let { text ->
        AlertDialog(
            onDismissRequest = { vm.message = null },
            confirmButton = { TextButton(onClick = { vm.message = null }) { Text("OK") } },
            text = { Text(text) },
        )
    }
}
