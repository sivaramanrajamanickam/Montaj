package app.montaj.ui

import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.CompositionPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import app.montaj.model.Caption
import app.montaj.render.CaptionRenderer
import app.montaj.render.CompositionFactory
import app.montaj.render.Timeline
import app.montaj.template.FrameStyle
import app.montaj.template.Transition
import kotlinx.coroutines.delay

private enum class EditorTab(val label: String) { STYLE("Style"), TEXT("Text"), MUSIC("Music") }

@UnstableApi
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(vm: MontajViewModel) {
    val context = LocalContext.current
    val player = remember { CompositionPlayer.Builder(context).build() }
    DisposableEffect(Unit) { onDispose { player.release() } }

    var plainPreview by remember { mutableStateOf(false) }
    var previewBroken by remember { mutableStateOf(false) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var playing by remember { mutableStateOf(false) }
    var tab by remember { mutableStateOf(EditorTab.STYLE) }
    var editing by remember { mutableStateOf<Pair<Caption, Boolean>?>(null) }
    var clipDialog by remember { mutableStateOf<Int?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    var showAssistant by remember { mutableStateOf(false) }

    // Rebuild the preview when anything that changes the picture or sound changes.
    // Captions are drawn on top by the UI, so text edits show instantly without a rebuild.
    val previewKey = listOf(vm.segments, vm.template, vm.music, vm.keepOriginalAudio, plainPreview)
    LaunchedEffect(previewKey) {
        delay(250)
        val spec = vm.spec() ?: return@LaunchedEffect
        val pos = player.currentPosition
        try {
            player.setComposition(CompositionFactory.build(spec, burnCaptions = false, withGlobalEffects = !plainPreview, outputHeight = vm.exportHeight))
            player.prepare()
            player.seekTo(pos.coerceIn(0, (vm.totalMs - 1).coerceAtLeast(0)))
        } catch (e: Exception) {
            app.montaj.CrashReporter.note(context, "preview", e)
            if (!plainPreview) plainPreview = true
            else previewBroken = true
        }
    }
    DisposableEffect(player) {
        val l = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                // Some phones can't run all effects live; fall back to a simpler preview (export still has everything).
                app.montaj.CrashReporter.note(context, "preview player", error)
                if (!plainPreview) plainPreview = true else previewBroken = true
            }
        }
        player.addListener(l)
        onDispose { player.removeListener(l) }
    }
    LaunchedEffect(player) {
        while (true) {
            positionMs = player.currentPosition
            playing = player.isPlaying
            delay(50)
        }
    }

    fun pause() = player.pause()

    Scaffold(
        containerColor = Ink,
        topBar = {
            TopAppBar(
                title = { Text(vm.template?.name ?: "Editor") },
                navigationIcon = { IconButton(onClick = { vm.screen = Screen.TEMPLATE }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    IconButton(onClick = vm::undo, enabled = vm.undoStack.isNotEmpty()) { Icon(Icons.AutoMirrored.Filled.Undo, "Undo") }
                    IconButton(onClick = { showSettings = true }) { Icon(Icons.Default.Settings, "Settings") }
                    Button(onClick = { pause(); vm.export() }, modifier = Modifier.padding(end = 8.dp)) {
                        Icon(Icons.Default.Upload, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Export")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Ink),
            )
        },
        floatingActionButton = {
            if (vm.assistantEnabled) ClaudeFab(true) { pause(); showAssistant = true }
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            // ---- Preview ----
            Box(
                Modifier.padding(horizontal = 12.dp).fillMaxWidth().aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(16.dp)).background(Color.Black)
                    .clickable { if (player.isPlaying) player.pause() else player.play() }
            ) {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            useController = false
                            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                            this.player = player
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
                CaptionOverlay(vm.allCaptions(), positionMs, Modifier.matchParentSize())
                if (previewBroken) {
                    Text(
                        "Live preview isn't available on this phone, but Export still works.",
                        Modifier.align(Alignment.Center).padding(24.dp),
                        color = Muted,
                    )
                }
                if (!playing) {
                    Icon(
                        Icons.Default.PlayArrow, "Play",
                        Modifier.align(Alignment.Center).size(56.dp).background(Color(0x66000000), CircleShape).padding(8.dp),
                    )
                }
            }

            // ---- Transport ----
            Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { if (playing) player.pause() else player.play() }) {
                    Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, "Play/pause")
                }
                Text("${formatTime(positionMs)} / ${formatTime(vm.totalMs)}", style = MaterialTheme.typography.bodyMedium, color = Muted)
                Slider(
                    value = positionMs.toFloat().coerceIn(0f, maxOf(1f, vm.totalMs.toFloat())),
                    onValueChange = { player.seekTo(it.toLong()) },
                    valueRange = 0f..maxOf(1f, vm.totalMs.toFloat()),
                    modifier = Modifier.weight(1f).padding(start = 8.dp),
                )
            }

            // ---- Timeline: the whole video with transitions, text and music ----
            TimelineView(
                vm, positionMs, playing,
                onSeek = { player.seekTo(it) },
                onClipClick = { pause(); clipDialog = it },
                onCaptionClick = { pause(); editing = it to false },
            )

            // ---- Tabs ----
            PrimaryTabRow(selectedTabIndex = tab.ordinal, containerColor = Ink) {
                EditorTab.entries.forEach { t -> Tab(selected = tab == t, onClick = { tab = t }, text = { Text(t.label) }) }
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (tab) {
                    EditorTab.STYLE -> StyleTab(vm)
                    EditorTab.TEXT -> TextTab(
                        vm,
                        onAddHere = {
                            pause()
                            val t = vm.template ?: return@TextTab
                            editing = Caption("", positionMs, positionMs + 3000, t.captionStyle) to true
                        },
                        onEdit = { pause(); editing = it to false },
                    )
                    EditorTab.MUSIC -> MusicTab(vm)
                }
                Spacer(Modifier.height(72.dp))
            }
        }
    }

    editing?.let { (cap, isNew) ->
        CaptionDialog(
            initial = cap, isNew = isNew, totalMs = vm.totalMs,
            onSave = { c, applyAll ->
                vm.pushUndo(if (isNew) "Add text" else "Edit text")
                if (c.id == "title") vm.title = c.text else vm.upsertCaption(c)
                if (applyAll) vm.captions.indices.forEach { i -> if (vm.captions[i].isSubtitle) vm.captions[i] = vm.captions[i].copy(style = c.style) }
                editing = null
            },
            onDelete = { if (cap.id == "title") vm.title = "" else vm.deleteCaption(cap); editing = null },
            onDismiss = { editing = null },
        )
    }
    clipDialog?.let { i -> ClipDialog(vm, i) { clipDialog = null } }
    if (showSettings) SettingsDialog(vm) { showSettings = false }
    if (showAssistant) AssistantSheet(vm) { showAssistant = false }
    ExportDialog(vm)
    BusyAndMessages(vm)
}

/** Draws active captions over the preview with the same renderer as the export. */
@Composable
private fun CaptionOverlay(captions: List<Caption>, positionMs: Long, modifier: Modifier) {
    val cache = remember { HashMap<Caption, ImageBitmap>() }
    val active = captions.filter { positionMs >= it.startMs && positionMs < it.endMs }
    Canvas(modifier) {
        val s = size.width / Timeline.OUTPUT_WIDTH
        scale(s, s, pivot = Offset.Zero) {
            active.forEach { c ->
                val img = cache.getOrPut(c) { CaptionRenderer.render(c.text, c.style).asImageBitmap() }
                val cy = Timeline.OUTPUT_HEIGHT / 2f * (1f - CaptionRenderer.anchorY(c.style))
                drawImage(img, Offset((Timeline.OUTPUT_WIDTH - img.width) / 2f, cy - img.height / 2f))
            }
        }
    }
}

private fun Transition?.icon() = when (this) {
    Transition.FADE_BLACK -> Icons.Default.Gradient
    Transition.FLASH -> Icons.Default.FlashOn
    Transition.ZOOM_PUNCH -> Icons.Default.ZoomIn
    Transition.WHIP -> Icons.Default.SwipeLeft
    Transition.SLIDE_UP -> Icons.Default.SwipeUp
    Transition.SHAKE -> Icons.Default.Vibration
    Transition.SPIN -> Icons.Default.Autorenew
    Transition.IRIS -> Icons.Default.RadioButtonUnchecked
    Transition.HEART -> Icons.Default.Favorite
    Transition.STAR -> Icons.Default.Star
    Transition.COMIC_POP -> Icons.Default.Celebration
    else -> Icons.Default.ContentCut
}

@Composable
internal fun TransitionBadge(current: Transition?, isDefault: Boolean, onPick: (Transition?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(Modifier.padding(horizontal = 4.dp)) {
        Box(
            Modifier.size(28.dp).background(if (isDefault) PanelHigh else Ember.copy(alpha = 0.3f), CircleShape).clickable { open = true },
            contentAlignment = Alignment.Center,
        ) { Icon(current.icon(), current?.label ?: "Transition", Modifier.size(16.dp)) }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text("Style default") }, onClick = { onPick(null); open = false })
            Transition.entries.forEach { t ->
                DropdownMenuItem(
                    text = { Text(t.label) },
                    leadingIcon = { Icon(t.icon(), null) },
                    trailingIcon = { if (!isDefault && t == current) Icon(Icons.Default.Check, null) },
                    onClick = { onPick(t); open = false },
                )
            }
        }
    }
}

@UnstableApi
@Composable
private fun ClipDialog(vm: MontajViewModel, index: Int, onDismiss: () -> Unit) {
    val clip = vm.clips.getOrNull(index) ?: run { onDismiss(); return }
    val seg = vm.segments.getOrNull(index)
    var duration by remember { mutableFloatStateOf((seg?.durationMs ?: 2000L).toFloat()) }
    val maxMs = if (clip.isVideo) clip.sourceDurationMs.toFloat().coerceAtLeast(500f) else 10_000f
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Clip ${index + 1}") },
        confirmButton = {
            Button(onClick = { vm.pushUndo("Clip timing"); vm.setClipDuration(index, duration.toLong()); onDismiss() }) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = { vm.removeClip(clip); onDismiss() }) { Text("Remove", color = Color(0xFFFF6B6B)) }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Thumbnail(clip.uri, Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)))
                Text("On screen for ${formatSeconds((duration / 100).toLong() * 100)}", style = MaterialTheme.typography.labelLarge)
                Slider(duration.coerceIn(300f, maxMs), { duration = it }, valueRange = 300f..maxMs)
                if (clip.isVideo) Text("Videos play from the start of the clip.", color = Muted, style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { vm.pushUndo("Move clip"); vm.moveClip(index, index - 1); onDismiss() }, enabled = index > 0) { Text("Move left") }
                    OutlinedButton(onClick = { vm.pushUndo("Move clip"); vm.moveClip(index, index + 1); onDismiss() }, enabled = index < vm.clips.lastIndex) { Text("Move right") }
                }
                TextButton(onClick = { vm.pushUndo("Clip timing"); vm.setClipDuration(index, null); onDismiss() }) { Text("Reset to style timing") }
            }
        },
    )
}

@UnstableApi
@Composable
private fun StyleTab(vm: MontajViewModel) {
    Text("Style", style = MaterialTheme.typography.titleMedium)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(vm.templates, key = { it.id }) { t ->
            val accent = Color(CaptionRenderer.parseColor(t.accentColor))
            val selected = vm.template?.id == t.id
            Column(
                Modifier.width(120.dp).clip(RoundedCornerShape(14.dp)).background(Panel)
                    .border(2.dp, if (selected) accent else Color.Transparent, RoundedCornerShape(14.dp))
                    .clickable { vm.pushUndo("Style"); vm.template = t }.padding(10.dp)
            ) {
                Box(Modifier.fillMaxWidth().height(40.dp).background(accent.copy(alpha = 0.8f), RoundedCornerShape(8.dp)))
                Spacer(Modifier.height(6.dp))
                Text(t.name, style = MaterialTheme.typography.labelLarge)
                Text(formatSeconds(t.photoDurationMs) + " · " + (if (t.transitionPool.isEmpty()) t.transition.label else "${t.transitionPool.distinct().size} transitions"), color = Muted, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
    Text("Frame", style = MaterialTheme.typography.titleMedium)
    Text("A frame around your video. Mix changes the frame from clip to clip.", color = Muted, style = MaterialTheme.typography.bodyMedium)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        item {
            FilterChip(
                selected = vm.frameChoice == null,
                onClick = { vm.pushUndo("Frame"); vm.frameChoice = null },
                label = { Text("Style default (${vm.template?.frameStyle?.label ?: "None"})") },
            )
        }
        items(FrameStyle.entries) { f ->
            FilterChip(selected = vm.frameChoice == f, onClick = { vm.pushUndo("Frame"); vm.frameChoice = f }, label = { Text(f.label) })
        }
    }
    Text("Transitions", style = MaterialTheme.typography.titleMedium)
    Text("Each style mixes its own transitions and shot lengths. Remix shuffles them for a fresh cut. Tap the round icons between clips to choose one yourself.", color = Muted, style = MaterialTheme.typography.bodyMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = vm::remix) { Icon(Icons.Default.Casino, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Remix") }
        FilledTonalButton(onClick = vm::autoTransitions) { Icon(Icons.Default.AutoAwesome, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Auto") }
        var open by remember { mutableStateOf(false) }
        Box {
            OutlinedButton(onClick = { open = true }) { Text("Set all…") }
            DropdownMenu(open, { open = false }) {
                DropdownMenuItem(text = { Text("Style default") }, onClick = { vm.setAllTransitions(null); open = false })
                Transition.entries.forEach { t -> DropdownMenuItem(text = { Text(t.label) }, onClick = { vm.setAllTransitions(t); open = false }) }
            }
        }
    }
}

@UnstableApi
@Composable
private fun TextTab(vm: MontajViewModel, onAddHere: () -> Unit, onEdit: (Caption) -> Unit) {
    val importSubs = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri?.let(vm::importSubtitles)
    }
    var titleText by remember(vm.title) { mutableStateOf(vm.title) }
    OutlinedTextField(
        titleText,
        { titleText = it; vm.title = it },
        label = { Text("Opening title (optional)") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
        trailingIcon = {
            if (vm.title.isNotBlank()) IconButton(onClick = { vm.allCaptions().firstOrNull { it.id == "title" }?.let(onEdit) }) { Icon(Icons.Default.Palette, "Style title") }
        },
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = onAddHere) { Icon(Icons.Default.TextFields, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Add text here") }
        FilledTonalButton(onClick = vm::autoCaptions) { Icon(Icons.Default.ClosedCaption, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Auto subtitles") }
    }
    OutlinedButton(onClick = { importSubs.launch(arrayOf("application/x-subrip", "text/vtt", "text/plain", "application/octet-stream")) }, modifier = Modifier.fillMaxWidth()) {
        Icon(Icons.Default.Subtitles, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Import subtitle file (.srt / .vtt)")
    }
    Text("Tip: pause the video where you want text, then tap Add text here. Tap any text on the timeline to edit it.", color = Muted, style = MaterialTheme.typography.bodyMedium)
    if (vm.captions.isNotEmpty()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${vm.captions.size} texts and subtitles", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = vm::saveSrt) { Text("Save .srt") }
        }
        vm.captions.forEach { c ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Panel).clickable { onEdit(c) }.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("${formatTime(c.startMs)}", color = Gold, style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(44.dp))
                Text(c.text, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (c.isSubtitle) Tag("Sub")
                IconButton(onClick = { vm.deleteCaption(c) }) { Icon(Icons.Default.DeleteOutline, "Delete") }
            }
        }
    }
}

@UnstableApi
@Composable
private fun MusicTab(vm: MontajViewModel) {
    val context = LocalContext.current
    val upload = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri ?: return@rememberLauncherForActivityResult
        runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: "My audio"
        vm.pushUndo("Music")
        vm.setUploadedMusic(uri, name.substringBeforeLast('.'))
    }
    var query by remember { mutableStateOf("") }

    val m = vm.music
    if (m == null) {
        Text("No music yet. Upload your own or search free tracks below.", color = Muted)
    } else {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Panel).padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.MusicNote, null, tint = Gold)
                Spacer(Modifier.width(8.dp))
                Text(m.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                IconButton(onClick = { vm.pushUndo("Remove music"); vm.music = null }) { Icon(Icons.Default.Close, "Remove music") }
            }
            Text("Volume ${(m.volume * 100).toInt()}%", style = MaterialTheme.typography.labelLarge)
            Slider(m.volume, { vm.music = m.copy(volume = it) }, valueRange = 0f..1f)
            Text("Start the song at ${formatTime(m.startOffsetMs)}", style = MaterialTheme.typography.labelLarge)
            Slider(m.startOffsetMs.toFloat(), { vm.music = m.copy(startOffsetMs = (it / 500).toLong() * 500) }, valueRange = 0f..120_000f)
            m.attribution?.takeIf { it.isNotBlank() }?.let {
                Text("Credit (add this to your video description):", color = Muted, style = MaterialTheme.typography.bodyMedium)
                SelectionContainer { Text(it, style = MaterialTheme.typography.bodyMedium) }
            }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Keep the videos' own sound")
            Text("Turn off to hear only the music.", color = Muted, style = MaterialTheme.typography.bodyMedium)
        }
        Switch(vm.keepOriginalAudio, { vm.keepOriginalAudio = it })
    }
    OutlinedButton(onClick = { upload.launch(arrayOf("audio/*")) }, modifier = Modifier.fillMaxWidth()) {
        Icon(Icons.Default.UploadFile, null); Spacer(Modifier.width(8.dp)); Text("Upload my own audio")
    }
    Text("Free music", style = MaterialTheme.typography.titleMedium)
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(query, { query = it }, placeholder = { Text("happy, chill, piano, epic…") }, singleLine = true, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        FilledIconButton(onClick = { vm.searchMusic(query) }, enabled = !vm.musicSearching) { Icon(Icons.Default.Search, "Search") }
    }
    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(listOf("upbeat", "chill", "cinematic", "acoustic", "happy", "piano", "lofi")) { q ->
            SuggestionChip(onClick = { query = q; vm.searchMusic(q) }, label = { Text(q) })
        }
    }
    if (vm.musicSearching) LinearProgressIndicator(Modifier.fillMaxWidth())
    vm.musicResults.forEach { t ->
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Panel).padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                Text("${t.creator} · ${if (t.durationMs > 0) formatTime(t.durationMs) else "?"} · ${t.license}", color = Muted, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
            }
            TextButton(onClick = { vm.pushUndo("Music"); vm.useOnlineTrack(t) }) { Text("Use") }
        }
    }
}

@UnstableApi
@Composable
private fun ExportDialog(vm: MontajViewModel) {
    val context = LocalContext.current
    when (val s = vm.exportState) {
        ExportState.Idle -> Unit
        is ExportState.Running -> AlertDialog(
            onDismissRequest = {},
            title = { Text("Making your video") },
            text = {
                Column {
                    LinearProgressIndicator(progress = { s.percent / 100f }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    Text("${s.percent}% · keep the app open")
                }
            },
            confirmButton = { TextButton(onClick = vm::cancelExport) { Text("Cancel") } },
        )
        is ExportState.Done -> AlertDialog(
            onDismissRequest = { vm.exportState = ExportState.Idle },
            icon = { Icon(Icons.Default.CheckCircle, null, tint = Gold) },
            title = { Text("Saved to your gallery") },
            text = {
                Column {
                    Text("Find it in Movies/Montaj.")
                    vm.music?.attribution?.takeIf { it.isNotBlank() }?.let {
                        Spacer(Modifier.height(8.dp))
                        Text("Music credit for your description:", color = Muted)
                        SelectionContainer { Text(it) }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val send = Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM, s.uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    context.startActivity(Intent.createChooser(send, "Share video"))
                }) { Text("Share") }
            },
            dismissButton = {
                TextButton(onClick = {
                    context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(s.uri, "video/mp4").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                }) { Text("Watch") }
            },
        )
        is ExportState.Failed -> AlertDialog(
            onDismissRequest = { vm.exportState = ExportState.Idle },
            title = { Text("Export failed") },
            text = { Text(s.message) },
            confirmButton = { TextButton(onClick = { vm.exportState = ExportState.Idle }) { Text("OK") } },
        )
    }
}
