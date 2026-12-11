package app.montaj.ui

import androidx.media3.common.util.UnstableApi
import app.montaj.ai.EditorTool
import app.montaj.model.Caption
import app.montaj.model.CaptionFont
import app.montaj.model.CaptionPosition
import app.montaj.model.CaptionStyle
import app.montaj.music.OnlineMusic
import app.montaj.template.Transition
import org.json.JSONArray
import org.json.JSONObject

/*
 * Every editing action in the app, exposed as a tool so the Claude assistant
 * has full control of the editor. Each tool returns a short text result.
 */

private fun str(desc: String) = mapOf("type" to "string", "description" to desc)
private fun int(desc: String) = mapOf("type" to "integer", "description" to desc)
private fun intOrNull(desc: String) = mapOf("type" to listOf("integer", "null"), "description" to desc)
private fun num(desc: String) = mapOf("type" to "number", "description" to desc)
private fun bool(desc: String) = mapOf("type" to "boolean", "description" to desc)
private fun enumOf(values: List<String>, desc: String) = mapOf("type" to "string", "enum" to values, "description" to desc)
private fun enumOrNull(values: List<String>, desc: String) =
    mapOf("type" to listOf("string", "null"), "enum" to values + listOf(null), "description" to desc)
private fun intArray(desc: String) = mapOf("type" to "array", "items" to mapOf("type" to "integer"), "description" to desc)

private val transitionNames = Transition.entries.map { it.name }

private val styleSchema: Map<String, Any> = mapOf(
    "type" to "object",
    "description" to "How the text looks. Sizes are pixels on the 1920x1080 frame (titles ~90-110, captions ~48-60).",
    "properties" to mapOf(
        "font" to enumOf(CaptionFont.entries.map { it.name }, "Font family"),
        "colorHex" to str("Text colour like #FFFFFF"),
        "sizePx" to int("Text size in pixels"),
        "bold" to bool("Bold text"),
        "outline" to bool("Black outline around letters (best readability)"),
        "shadow" to bool("Soft drop shadow"),
        "background" to bool("Semi-transparent dark box behind the text"),
        "position" to enumOf(CaptionPosition.entries.map { it.name }, "Where on screen"),
    ),
    "required" to listOf("font", "colorHex", "sizePx", "bold", "outline", "shadow", "background", "position"),
    "additionalProperties" to false,
)

@Suppress("UNCHECKED_CAST")
private fun parseStyle(v: Any?): CaptionStyle {
    val m = v as Map<String, Any?>
    return CaptionStyle(
        font = CaptionFont.valueOf(m["font"] as String),
        colorHex = m["colorHex"] as String,
        sizePx = (m["sizePx"] as Number).toInt().coerceIn(16, 200),
        bold = m["bold"] as Boolean,
        outline = m["outline"] as Boolean,
        shadow = m["shadow"] as Boolean,
        background = m["background"] as Boolean,
        position = CaptionPosition.valueOf(m["position"] as String),
    )
}

private fun Map<String, Any?>.long(k: String): Long = (this[k] as Number).toLong()
private fun Map<String, Any?>.longOrNull(k: String): Long? = (this[k] as Number?)?.toLong()
private fun Map<String, Any?>.int(k: String): Int = (this[k] as Number).toInt()
private fun Map<String, Any?>.string(k: String): String = this[k] as String

private fun styleJson(s: CaptionStyle) = JSONObject()
    .put("font", s.font.name).put("colorHex", s.colorHex).put("sizePx", s.sizePx).put("bold", s.bold)
    .put("outline", s.outline).put("shadow", s.shadow).put("background", s.background).put("position", s.position.name)

@UnstableApi
fun MontajViewModel.stateJson(): String {
    val segs = segments
    val o = JSONObject()
    o.put("totalDurationMs", totalMs)
    o.put("outputFormat", "1920x1080 landscape MP4")
    o.put("template", template?.id)
    o.put("templateDefaultTransition", template?.transition?.name)
    o.put("templates", JSONArray(templates.map {
        JSONObject().put("id", it.id).put("name", it.name).put("description", it.description)
            .put("photoDurationMs", it.photoDurationMs).put("videoClipMaxMs", it.videoClipMaxMs)
            .put("defaultTransition", it.transition.name).put("kenBurnsZoom", it.kenBurns)
            .put("transitionMix", JSONArray(it.transitionPool.map { t -> t.name }.distinct()))
    }))
    o.put("transitions", JSONArray(transitionNames))
    o.put("frames", JSONArray(app.montaj.template.FrameStyle.entries.map { it.name }))
    o.put("frame", frameChoice?.name ?: "STYLE_DEFAULT (${template?.frameStyle?.name})")
    o.put("clips", JSONArray(clips.mapIndexed { i, c ->
        val seg = segs.getOrNull(i)
        JSONObject().put("index", i).put("type", if (c.isVideo) "video" else "photo")
            .put("sourceDurationMs", c.sourceDurationMs)
            .put("startsAtMs", seg?.startMs).put("onScreenMs", seg?.durationMs)
            .put("customDurationMs", c.durationOverrideMs)
            .put("transitionIn", seg?.transitionIn?.name)
            .put("transitionChosenByUser", c.transitionIn != null)
            .put("frame", seg?.frame?.name)
    }))
    o.put("title", title)
    template?.let { o.put("templateTitleStyle", styleJson(it.titleStyle)).put("templateCaptionStyle", styleJson(it.captionStyle)) }
    o.put("captions", JSONArray(captions.map {
        JSONObject().put("id", it.id).put("text", it.text).put("startMs", it.startMs).put("endMs", it.endMs)
            .put("isSubtitle", it.isSubtitle).put("style", styleJson(it.style))
    }))
    o.put("music", music?.let {
        JSONObject().put("title", it.title).put("volume", it.volume).put("startOffsetMs", it.startOffsetMs)
            .put("userUploaded", it.attribution == null)
    } ?: JSONObject.NULL)
    o.put("keepOriginalVideoSound", keepOriginalAudio)
    return o.toString()
}

@UnstableApi
fun MontajViewModel.buildAssistantTools(): List<EditorTool> = listOf(
    EditorTool("get_state", "Read the whole editor: clips, timing, template, transitions, title, captions, music, and the available templates and transitions.", emptyMap()) {
        stateJson()
    },

    EditorTool(
        "auto_select_media",
        "Add a spread of recent photos and videos from the user's gallery (auto select). Use when the user has no clips or asks you to pick media.",
        mapOf("days" to int("How many days back to look, 1-365"), "maxItems" to int("Most items to add, 1-40")),
    ) { a ->
        val n = autoPick(a.int("days").coerceIn(1, 365), a.int("maxItems").coerceIn(1, 40))
        if (n == 0) "Nothing found, or gallery permission not granted. Ask the user to allow photo access or pick media manually." else "Added $n items. Call get_state to see them."
    },

    EditorTool("remove_clips", "Remove clips by index.", mapOf("indexes" to intArray("Clip indexes to remove"))) { a ->
        @Suppress("UNCHECKED_CAST")
        val idx = (a["indexes"] as List<Number>).map { it.toInt() }.toSet()
        val keep = clips.filterIndexed { i, _ -> i !in idx }
        clips.clear(); clips.addAll(keep)
        "Removed ${idx.size} clips. ${clips.size} left; indexes have changed."
    },

    EditorTool(
        "reorder_clips",
        "Set the clip order. Give every current index exactly once, in the new order.",
        mapOf("order" to intArray("Current clip indexes in the new order")),
    ) { a ->
        @Suppress("UNCHECKED_CAST")
        val order = (a["order"] as List<Number>).map { it.toInt() }
        require(order.sorted() == clips.indices.toList()) { "order must contain each index 0..${clips.lastIndex} exactly once" }
        val re = order.map { clips[it] }
        clips.clear(); clips.addAll(re)
        "New order applied."
    },

    EditorTool(
        "set_clip",
        "Trim/time one clip and choose the transition into it. durationMs null keeps template pacing; transition null uses the template default.",
        mapOf(
            "index" to int("Clip index"),
            "durationMs" to intOrNull("How long the clip stays on screen (300-60000). Videos are cut from their start."),
            "transition" to enumOrNull(transitionNames, "Transition into this clip"),
        ),
    ) { a ->
        val i = a.int("index")
        require(i in clips.indices) { "No clip $i" }
        setClipDuration(i, a.longOrNull("durationMs"))
        setClipTransition(i, (a["transition"] as String?)?.let { Transition.valueOf(it) })
        "Clip $i updated."
    },

    EditorTool(
        "set_frame",
        "Set the decorative frame around the video. MIX changes the frame from clip to clip. null uses the style's own frame.",
        mapOf("frame" to enumOrNull(app.montaj.template.FrameStyle.entries.map { it.name }, "Frame style")),
    ) { a ->
        pushUndo("Frame")
        frameChoice = (a["frame"] as String?)?.let { app.montaj.template.FrameStyle.valueOf(it) }
        "Frame set."
    },

    EditorTool("remix", "Re-roll the style's shot rhythm and transition mix (clears per-clip choices).", emptyMap()) {
        remix(); "Remixed."
    },

    EditorTool("auto_transitions", "Let the app pick varied transitions that suit the template's pace.", emptyMap()) {
        autoTransitions(); "Transitions picked automatically."
    },

    EditorTool("set_template", "Switch the montage style.", mapOf("templateId" to str("Template id from get_state"))) { a ->
        val t = templates.firstOrNull { it.id == a.string("templateId") } ?: error("Unknown template")
        template = t
        "Template is now ${t.name}."
    },

    EditorTool("set_title", "Set the opening title card text (shown for the first 3 seconds). Empty string removes it.", mapOf("text" to str("Title text"))) { a ->
        title = a.string("text").take(80); "Title set."
    },

    EditorTool(
        "add_text",
        "Add a text caption over the video for a time range.",
        mapOf("text" to str("The text"), "startMs" to int("Start time"), "endMs" to int("End time"), "style" to styleSchema),
    ) { a ->
        val c = Caption(a.string("text"), a.long("startMs"), a.long("endMs"), parseStyle(a["style"]))
        require(c.endMs > c.startMs) { "endMs must be after startMs" }
        upsertCaption(c); "Added text ${c.id}."
    },

    EditorTool(
        "update_text",
        "Change an existing caption or subtitle by id.",
        mapOf("id" to str("Caption id"), "text" to str("The text"), "startMs" to int("Start time"), "endMs" to int("End time"), "style" to styleSchema),
    ) { a ->
        val old = captions.firstOrNull { it.id == a.string("id") } ?: error("No caption with that id")
        upsertCaption(old.copy(text = a.string("text"), startMs = a.long("startMs"), endMs = a.long("endMs"), style = parseStyle(a["style"])))
        "Updated."
    },

    EditorTool("delete_text", "Delete captions by id.", mapOf("ids" to mapOf("type" to "array", "items" to mapOf("type" to "string"), "description" to "Caption ids"))) { a ->
        @Suppress("UNCHECKED_CAST")
        val ids = (a["ids"] as List<String>).toSet()
        captions.removeAll { it.id in ids }; "Deleted ${ids.size}."
    },

    EditorTool("generate_subtitles", "Transcribe speech in the video clips into subtitles on the phone (replaces earlier auto subtitles). Can take a minute.", emptyMap()) {
        val n = autoCaptionsAndWait()
        if (n == 0) "No speech found." else "Added $n subtitle lines. Call get_state to see or restyle them."
    },

    EditorTool("search_music", "Search free, commercially usable music online. Returns track ids to use with use_music.", mapOf("query" to str("Mood, genre or instrument, e.g. 'upbeat acoustic travel'"))) { a ->
        lastMusicResults = OnlineMusic.search(a.string("query"))
        if (lastMusicResults.isEmpty()) "No results. Try a simpler query."
        else JSONArray(lastMusicResults.take(12).map {
            JSONObject().put("trackId", it.id).put("title", it.title).put("artist", it.creator)
                .put("durationMs", it.durationMs).put("license", it.license)
        }).toString()
    },

    EditorTool("use_music", "Download a track from the last search and set it as the soundtrack. Don't replace music the user uploaded unless they ask.", mapOf("trackId" to str("trackId from search_music"))) { a ->
        val t = lastMusicResults.firstOrNull { it.id == a.string("trackId") } ?: error("Search first, then use a trackId from the results")
        downloadAndUse(t); "Now playing: ${t.title} by ${t.creator}."
    },

    EditorTool(
        "set_audio",
        "Adjust the soundtrack: music volume, where in the song to start, and whether to keep the videos' own sound.",
        mapOf(
            "musicVolume" to num("0.0-1.0"),
            "musicStartMs" to int("Skip this much of the song's intro"),
            "keepOriginalVideoSound" to bool("Keep speech/sound from the video clips"),
        ),
    ) { a ->
        keepOriginalAudio = a["keepOriginalVideoSound"] as Boolean
        music = music?.copy(
            volume = (a["musicVolume"] as Number).toFloat().coerceIn(0f, 1f),
            startOffsetMs = a.long("musicStartMs").coerceAtLeast(0),
        )
        "Audio updated."
    },

    EditorTool("remove_music", "Remove the soundtrack.", emptyMap()) { music = null; "Music removed." },

    EditorTool("export_video", "Render the final MP4 and save it to the gallery (Movies/Montaj). Only when the user wants the finished video.", emptyMap()) {
        if (clips.isEmpty()) error("No clips to export")
        export(); "Export started. The user can watch progress on screen."
    },
)
