package app.montaj.ui

import android.app.Application
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import android.graphics.Bitmap
import android.util.Base64
import android.util.Size
import androidx.compose.runtime.mutableIntStateOf
import app.montaj.ai.ChatItem
import app.montaj.ai.ClaudeDirector
import app.montaj.ai.SecureStore
import app.montaj.captions.AutoCaptioner
import app.montaj.captions.Srt
import app.montaj.model.Caption
import app.montaj.model.MediaClip
import app.montaj.model.MusicTrack
import app.montaj.music.OnlineMusic
import app.montaj.music.OnlineTrack
import app.montaj.render.Exporter
import app.montaj.render.MontageSpec
import app.montaj.media.AutoPick
import app.montaj.media.PhotoPrep
import app.montaj.render.AutoTransitions
import app.montaj.render.Timeline
import app.montaj.template.FrameStyle
import app.montaj.template.Template
import app.montaj.template.Transition
import java.io.ByteArrayOutputStream
import app.montaj.template.TemplateRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Screen { PICK, TEMPLATE, EDITOR }

/** Everything the user can change, saved before big automatic edits so they can be undone. */
data class EditorSnapshot(
    val clips: List<MediaClip>,
    val templateId: String?,
    val title: String,
    val captions: List<Caption>,
    val music: MusicTrack?,
    val keepOriginalAudio: Boolean,
    val label: String,
    val frameChoice: FrameStyle? = null,
)

sealed interface ExportState {
    data object Idle : ExportState
    data class Running(val percent: Int) : ExportState
    data class Done(val uri: Uri) : ExportState
    data class Failed(val message: String) : ExportState
}

@UnstableApi
class MontajViewModel(app: Application) : AndroidViewModel(app) {
    private val context get() = getApplication<Application>()

    var screen by mutableStateOf(Screen.PICK)
    val clips = mutableStateListOf<MediaClip>()
    val templates: List<Template> = TemplateRepository.loadAll(app)
    var template by mutableStateOf(templates.firstOrNull())
    var title by mutableStateOf("")
    val captions = mutableStateListOf<Caption>()
    var music by mutableStateOf<MusicTrack?>(null)
    var keepOriginalAudio by mutableStateOf(true)

    /** Short status text for long jobs (auto captions, downloads). Null when idle. */
    var busy by mutableStateOf<String?>(null)
    var message by mutableStateOf<String?>(null)
    var exportState by mutableStateOf<ExportState>(ExportState.Idle)

    var musicResults by mutableStateOf<List<OnlineTrack>>(emptyList())
    var musicSearching by mutableStateOf(false)

    /** Drives each style's variation; "Remix" picks a new one. */
    var variationSeed by mutableStateOf(System.currentTimeMillis())
    /** Frame around the video; null uses the style's own frame. */
    var frameChoice by mutableStateOf<FrameStyle?>(null)
    val segments by derivedStateOf { template?.let { Timeline.build(clips.toList(), it, variationSeed, frameChoice) } ?: emptyList() }

    /** New shot rhythm and transition mix in the same style. Clears per-clip picks so the style takes over. */
    fun remix() {
        pushUndo("Remix")
        clips.indices.forEach { clips[it] = clips[it].copy(transitionIn = null, durationOverrideMs = null) }
        variationSeed = System.nanoTime()
    }
    val totalMs by derivedStateOf { Timeline.totalMs(segments) }

    private var exporter: Exporter? = null

    /** Phones with little memory export at 720p by default; can be changed in Settings. */
    private val weakDevice: Boolean = run {
        val am = app.getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        val mem = android.app.ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        am.isLowRamDevice || mem.totalMem < 4L * 1024 * 1024 * 1024
    }
    private val prefs = app.getSharedPreferences("montaj", android.content.Context.MODE_PRIVATE)
    var exportHeight by mutableStateOf(prefs.getInt("export_height", if (weakDevice) 720 else 1080))

    fun chooseExportHeight(h: Int) {
        exportHeight = h
        prefs.edit().putInt("export_height", h).apply()
    }
    private var captionJob: Job? = null

    // ---- Undo ----

    val undoStack = mutableStateListOf<EditorSnapshot>()

    fun pushUndo(label: String) {
        undoStack.add(EditorSnapshot(clips.toList(), template?.id, title, captions.toList(), music, keepOriginalAudio, label, frameChoice))
        if (undoStack.size > 30) undoStack.removeAt(0)
    }

    fun undo() {
        val s = undoStack.removeLastOrNull() ?: return
        clips.clear(); clips.addAll(s.clips)
        template = templates.firstOrNull { it.id == s.templateId } ?: template
        title = s.title
        captions.clear(); captions.addAll(s.captions)
        music = s.music
        keepOriginalAudio = s.keepOriginalAudio
        frameChoice = s.frameChoice
    }

    // ---- Transitions ----

    fun setClipTransition(index: Int, t: Transition?) {
        if (index !in clips.indices) return
        clips[index] = clips[index].copy(transitionIn = t)
    }

    fun setClipDuration(index: Int, ms: Long?) {
        if (index !in clips.indices) return
        clips[index] = clips[index].copy(durationOverrideMs = ms?.coerceIn(300, 60_000))
    }

    fun autoTransitions() {
        val t = template ?: return
        pushUndo("Auto transitions")
        val picks = AutoTransitions.pick(clips.size, t)
        picks.forEachIndexed { i, tr -> clips[i] = clips[i].copy(transitionIn = tr) }
    }

    fun setAllTransitions(tr: Transition?) {
        pushUndo("Transitions")
        clips.indices.forEach { clips[it] = clips[it].copy(transitionIn = tr) }
    }

    // ---- Auto select ----

    /** Adds a spread of recent gallery items. Needs media read permission. */
    suspend fun autoPick(days: Int, maxItems: Int): Int {
        busy = "Finding your best recent moments…"
        val found = withContext(Dispatchers.IO) { runCatching { AutoPick.recent(context, days, maxItems) }.getOrDefault(emptyList()) }
        busy = null
        if (found.isEmpty()) return 0
        pushUndo("Auto select")
        val existing = clips.map { it.uri }.toSet()
        val fresh = withContext(Dispatchers.IO) {
            found.map { it.clip }.filter { it.uri !in existing }.map { c ->
                if (c.isVideo) c else c.copy(renderUri = PhotoPrep.prepare(context, c.uri))
            }
        }
        clips.addAll(fresh)
        return found.size
    }

    fun autoPickNow(days: Int, maxItems: Int) {
        viewModelScope.launch {
            val n = autoPick(days, maxItems)
            message = if (n == 0) "No photos or videos found in the last $days days." else "Added $n photos and videos from the last $days days."
        }
    }

    // ---- Claude assistant ----

    val secure = SecureStore(app)
    var assistantEnabled by mutableStateOf(secure.assistantEnabled && secure.apiKey() != null)
    var hasApiKey by mutableStateOf(secure.apiKey() != null)
    var claudeModel by mutableStateOf(secure.model)
    var shareThumbnails by mutableStateOf(secure.shareThumbnails)
    var customInstructions by mutableStateOf(secure.customInstructions)

    fun saveCustomInstructions(text: String) {
        customInstructions = text.take(2000)
        secure.customInstructions = customInstructions
        director = null // new chats use the new instructions
    }
    val chat = mutableStateListOf<ChatItem>()
    var assistantBusy by mutableStateOf(false)
    /** Undo-stack size when Claude's last run started, so its changes can be undone in one go. */
    var claudeUndoMark by mutableIntStateOf(-1)
    internal var lastMusicResults: List<OnlineTrack> = emptyList()
    private var director: ClaudeDirector? = null

    fun saveApiKey(key: String) {
        if (key.isBlank()) return
        secure.saveApiKey(key)
        hasApiKey = true
        director = null
    }

    fun removeApiKey() {
        secure.clearApiKey()
        hasApiKey = false
        setAssistant(false)
        director = null
    }

    fun setAssistant(on: Boolean) {
        assistantEnabled = on && hasApiKey
        secure.assistantEnabled = assistantEnabled
    }

    fun chooseModel(id: String) {
        claudeModel = id
        secure.model = id
        director = null
    }

    fun chooseShareThumbnails(on: Boolean) {
        shareThumbnails = on
        secure.shareThumbnails = on
    }

    fun newChat() {
        chat.clear()
        director?.reset()
    }

    fun askClaude(text: String) {
        val key = secure.apiKey()
        if (key == null) {
            message = "Add your Anthropic API key in Settings first."
            return
        }
        if (assistantBusy || text.isBlank()) return
        val d = director ?: ClaudeDirector(key, claudeModel, buildAssistantTools(), customInstructions).also { director = it }
        viewModelScope.launch {
            assistantBusy = true
            pushUndo("Claude's edit")
            claudeUndoMark = undoStack.size
            val thumbs = if (shareThumbnails && chat.isEmpty()) withContext(Dispatchers.IO) { thumbnails() } else emptyList()
            d.send(text.trim(), thumbs) { chat.add(it) }
            assistantBusy = false
            // If Claude built the edit from the start screens, jump straight to the editor.
            if (screen != Screen.EDITOR && clips.isNotEmpty() && template != null) screen = Screen.EDITOR
        }
    }

    /** Undo everything Claude changed in its last run. */
    fun undoClaude() {
        if (claudeUndoMark <= 0) return
        while (undoStack.size > claudeUndoMark) undoStack.removeAt(undoStack.lastIndex)
        undo()
        claudeUndoMark = -1
    }

    private fun thumbnails(): List<Pair<String, String>> = clips.take(24).mapIndexedNotNull { i, clip ->
        runCatching {
            val bmp = context.contentResolver.loadThumbnail(clip.uri, Size(384, 216), null)
            val out = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, 70, out)
            val kind = if (clip.isVideo) "video, ${clip.sourceDurationMs / 1000}s" else "photo"
            "Clip $i ($kind):" to Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        }.getOrNull()
    }

    internal suspend fun autoCaptionsAndWait(): Int {
        val t = template ?: return 0
        val subs = AutoCaptioner(context).transcribe(segments, t.captionStyle) { msg -> busy = msg }
        busy = null
        captions.removeAll { it.isSubtitle }
        captions.addAll(subs)
        captions.sortBy { it.startMs }
        return subs.size
    }

    internal suspend fun downloadAndUse(track: OnlineTrack) {
        busy = "Downloading \"${track.title}\"…"
        try {
            val uri = OnlineMusic.download(context, track)
            music = MusicTrack(uri, "${track.title} by ${track.creator}", track.attribution, volume = music?.volume ?: 0.8f)
        } finally {
            busy = null
        }
    }

    // ---- Media ----

    fun addMedia(uris: List<Uri>) {
        viewModelScope.launch {
            if (clips.isNotEmpty()) pushUndo("Add media")
            busy = "Preparing your photos and videos…"
            val added = withContext(Dispatchers.IO) { uris.mapNotNull { toClip(it) } }
            clips.addAll(added)
            busy = null
        }
    }

    private fun toClip(uri: Uri): MediaClip? = runCatching {
        val type = context.contentResolver.getType(uri).orEmpty()
        if (type.startsWith("video")) {
            val r = MediaMetadataRetriever()
            try {
                r.setDataSource(context, uri)
                val d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                MediaClip(uri, isVideo = true, sourceDurationMs = d)
            } finally {
                r.release()
            }
        } else {
            MediaClip(uri, isVideo = false, sourceDurationMs = 0, renderUri = PhotoPrep.prepare(context, uri))
        }
    }.getOrNull()

    fun removeClip(clip: MediaClip) {
        pushUndo("Remove clip")
        clips.remove(clip)
    }

    fun moveClip(from: Int, to: Int) {
        if (from !in clips.indices || to !in clips.indices) return
        val c = clips.removeAt(from)
        clips.add(to, c)
    }

    fun shuffleClips() {
        pushUndo("Shuffle")
        val s = clips.shuffled()
        clips.clear()
        clips.addAll(s)
    }

    // ---- Captions ----

    /** Title card plus all captions, as shown in the video. */
    fun allCaptions(): List<Caption> {
        val t = template ?: return captions.toList()
        val titleCaption = title.takeIf { it.isNotBlank() }?.let {
            Caption(it, 0, minOf(3000L, totalMs), t.titleStyle, id = "title")
        }
        return listOfNotNull(titleCaption) + captions
    }

    fun upsertCaption(c: Caption) {
        val i = captions.indexOfFirst { it.id == c.id }
        if (i >= 0) captions[i] = c else captions.add(c)
        captions.sortBy { it.startMs }
    }

    fun deleteCaption(c: Caption) {
        pushUndo("Delete text")
        captions.removeAll { it.id == c.id }
    }

    fun autoCaptions() {
        val t = template ?: return
        if (segments.none { it.clip.isVideo }) {
            message = "Auto captions need at least one video with speech."
            return
        }
        captionJob?.cancel()
        captionJob = viewModelScope.launch {
            busy = "Preparing auto captions…"
            runCatching {
                AutoCaptioner(context).transcribe(segments, t.captionStyle) { msg -> busy = msg }
            }.onSuccess { subs ->
                pushUndo("Auto captions")
                captions.removeAll { it.isSubtitle }
                captions.addAll(subs)
                captions.sortBy { it.startMs }
                message = if (subs.isEmpty()) "No speech found in your videos." else "Added ${subs.size} subtitle lines. Tap any line to edit it."
            }.onFailure {
                message = "Auto captions failed: ${it.message}"
            }
            busy = null
        }
    }

    fun cancelBusy() {
        captionJob?.cancel()
        busy = null
    }

    /** Loads a .srt/.vtt file as subtitles (replaces earlier subtitles, keeps your own text). */
    fun importSubtitles(uri: Uri) {
        val t = template ?: return
        viewModelScope.launch {
            val cues = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openInputStream(uri)!!.bufferedReader().use { Srt.parse(it.readText()) } }.getOrNull()
            }
            if (cues.isNullOrEmpty()) {
                message = "That file has no subtitles Montaj can read. Use an .srt or .vtt file."
                return@launch
            }
            pushUndo("Import subtitles")
            captions.removeAll { it.isSubtitle }
            captions.addAll(cues.map { Caption(it.text, it.startMs, it.endMs, t.captionStyle, isSubtitle = true) })
            captions.sortBy { it.startMs }
            val late = cues.count { it.startMs >= totalMs }
            message = "Imported ${cues.size} subtitle lines." +
                if (late > 0) " $late of them start after the video ends; make the video longer or edit their times." else ""
        }
    }

    fun saveSrt() {
        val subs = allCaptions()
        if (subs.isEmpty()) {
            message = "There are no captions to save yet."
            return
        }
        runCatching { Srt.saveToDownloads(context, subs, "Montaj_${System.currentTimeMillis()}") }
            .onSuccess { message = "Saved $it to Downloads/Montaj." }
            .onFailure { message = "Could not save subtitles: ${it.message}" }
    }

    // ---- Music ----

    fun setUploadedMusic(uri: Uri, name: String) {
        music = MusicTrack(uri, name, attribution = null, volume = music?.volume ?: 0.8f)
    }

    fun searchMusic(query: String) {
        viewModelScope.launch {
            musicSearching = true
            runCatching { OnlineMusic.search(query) }
                .onSuccess { musicResults = it; if (it.isEmpty()) message = "No tracks found. Try another word, like \"happy\" or \"piano\"." }
                .onFailure { message = "Music search failed: ${it.message}" }
            musicSearching = false
        }
    }

    fun useOnlineTrack(track: OnlineTrack) {
        viewModelScope.launch {
            busy = "Downloading \"${track.title}\"…"
            runCatching { OnlineMusic.download(context, track) }
                .onSuccess { uri ->
                    music = MusicTrack(uri, "${track.title} by ${track.creator}", track.attribution, volume = music?.volume ?: 0.8f)
                }
                .onFailure { message = "Download failed: ${it.message}" }
            busy = null
        }
    }

    // ---- Export ----

    fun spec(): MontageSpec? {
        val t = template ?: return null
        if (segments.isEmpty()) return null
        return MontageSpec(segments, t, allCaptions(), music, keepOriginalAudio)
    }

    fun export() {
        val s = spec() ?: return
        val e = Exporter(context).also { exporter = it }
        exportState = ExportState.Running(0)
        e.export(
            s,
            exportHeight,
            onProgress = { exportState = ExportState.Running(it) },
            onDone = { exportState = ExportState.Done(it) },
            onError = { exportState = ExportState.Failed(it) },
        )
    }

    fun cancelExport() {
        exporter?.cancel()
        exportState = ExportState.Idle
    }

    override fun onCleared() {
        exporter?.cancel()
        super.onCleared()
    }
}
