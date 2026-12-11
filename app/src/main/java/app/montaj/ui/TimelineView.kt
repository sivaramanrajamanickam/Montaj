package app.montaj.ui

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import app.montaj.model.Caption
import app.montaj.render.Timeline
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext

private val TILE = 44.dp

/** Small cache of filmstrip frames so scrolling the timeline stays smooth. */
private object FrameCache {
    private val cache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    fun load(context: android.content.Context, uri: Uri, isVideo: Boolean, atMs: Long): Bitmap? {
        val key = "$uri@${if (isVideo) atMs / 250 else 0}"
        cache.get(key)?.let { return it }
        val bmp = runCatching {
            if (isVideo) {
                val r = MediaMetadataRetriever()
                try {
                    r.setDataSource(context, uri)
                    r.getScaledFrameAtTime(atMs * 1000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 160, 160)
                } finally {
                    r.release()
                }
            } else {
                context.contentResolver.loadThumbnail(uri, Size(160, 160), null)
            }
        }.getOrNull()
        if (bmp != null) cache.put(key, bmp)
        return bmp
    }
}

@Composable
private fun FilmFrame(uri: Uri, isVideo: Boolean, atMs: Long, modifier: Modifier) {
    val context = LocalContext.current
    val bmp by produceState<Bitmap?>(null, uri, atMs) {
        value = withContext(Dispatchers.IO) { FrameCache.load(context, uri, isVideo, atMs) }
    }
    Box(modifier.background(PanelHigh)) {
        bmp?.let { Image(it.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize()) }
    }
}

/**
 * The whole video laid out in time, like a pro editor: a filmstrip of every
 * clip, the transition on every cut, a text track and a music track, with a
 * fixed playhead in the middle. Drag the timeline to scrub.
 */
@UnstableApi
@Composable
fun TimelineView(
    vm: MontajViewModel,
    positionMs: Long,
    playing: Boolean,
    onSeek: (Long) -> Unit,
    onClipClick: (Int) -> Unit,
    onCaptionClick: (Caption) -> Unit,
) {
    val density = LocalDensity.current
    var dpPerSecond by remember { mutableFloatStateOf(56f) }
    val scroll = rememberScrollState()
    val segs = vm.segments
    val total = vm.totalMs
    fun dpFor(ms: Long): Dp = (ms / 1000f * dpPerSecond).dp
    val pxPerMs = with(density) { dpPerSecond.dp.toPx() } / 1000f

    // Follow the playhead while playing or when the position changes from elsewhere.
    LaunchedEffect(positionMs, pxPerMs) {
        if (!scroll.isScrollInProgress) scroll.scrollTo((positionMs * pxPerMs).toInt())
    }
    // Scrub: when the user drags the timeline, seek the player.
    LaunchedEffect(scroll, pxPerMs) {
        snapshotFlow { scroll.value }.collectLatest { v ->
            if (scroll.isScrollInProgress && !playing) onSeek((v / pxPerMs).toLong().coerceIn(0, total))
        }
    }

    Column(Modifier.fillMaxWidth().background(Panel).padding(vertical = 6.dp)) {
        Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${segs.size} clips · ${segs.zipWithNext().count { it.second.transitionIn != app.montaj.template.Transition.CUT }} transitions · ${vm.allCaptions().size} texts",
                color = Muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { dpPerSecond = (dpPerSecond / 1.4f).coerceAtLeast(16f) }) { Icon(Icons.Default.ZoomOut, "Zoom out") }
            IconButton(onClick = { dpPerSecond = (dpPerSecond * 1.4f).coerceAtMost(220f) }) { Icon(Icons.Default.ZoomIn, "Zoom in") }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val half = maxWidth / 2
            Row(Modifier.horizontalScroll(scroll)) {
                Spacer(Modifier.width(half))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    // ---- Video track (filmstrip) with transitions on the cuts ----
                    Box(Modifier.width(dpFor(total)).height(56.dp)) {
                        segs.forEachIndexed { i, seg ->
                            val w = dpFor(seg.durationMs)
                            Row(
                                Modifier.offset(x = dpFor(seg.startMs)).width(w).fillMaxHeight()
                                    .padding(horizontal = 1.dp).clip(RoundedCornerShape(8.dp))
                                    .border(2.dp, if (positionMs in seg.startMs until seg.endMs) Gold else Color.Transparent, RoundedCornerShape(8.dp))
                                    .clickable { onClipClick(i) }
                            ) {
                                val tiles = (w / TILE).toInt().coerceAtLeast(1)
                                repeat(tiles) { k ->
                                    val at = seg.sourceStartMs + (seg.durationMs * (k + 0.5f) / tiles).toLong()
                                    FilmFrame(seg.clip.uri, seg.clip.isVideo, at, Modifier.width(w / tiles).fillMaxHeight())
                                }
                            }
                        }
                        segs.forEachIndexed { i, seg ->
                            if (i > 0) {
                                Box(Modifier.offset(x = dpFor(seg.startMs) - 18.dp, y = 12.dp)) {
                                    TransitionBadge(seg.transitionIn, isDefault = seg.clip.transitionIn == null) { t ->
                                        vm.pushUndo("Transition"); vm.setClipTransition(i, t)
                                    }
                                }
                            }
                        }
                    }
                    // ---- Text track ----
                    Box(Modifier.width(dpFor(total)).height(26.dp)) {
                        vm.allCaptions().forEach { c ->
                            val start = c.startMs.coerceAtMost(total)
                            val w = dpFor((c.endMs.coerceAtMost(total) - start).coerceAtLeast(200))
                            Text(
                                c.text.replace('\n', ' '),
                                Modifier.offset(x = dpFor(start)).width(w).fillMaxHeight().padding(horizontal = 1.dp)
                                    .background(if (c.isSubtitle) Color(0xFF3B5BDB) else Ember.copy(alpha = 0.8f), RoundedCornerShape(6.dp))
                                    .clickable { onCaptionClick(c) }.padding(horizontal = 6.dp, vertical = 3.dp),
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodyMedium, color = Color.White,
                            )
                        }
                    }
                    // ---- Music track ----
                    Box(Modifier.width(dpFor(total)).height(22.dp)) {
                        vm.music?.let { m ->
                            Row(
                                Modifier.fillMaxSize().background(Color(0xFF2F7D5B), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Default.MusicNote, null, Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(m.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
                Spacer(Modifier.width(half))
            }
            // Playhead
            Box(Modifier.align(Alignment.TopCenter).width(2.dp).height(122.dp).background(Color.White))
        }
    }
}
