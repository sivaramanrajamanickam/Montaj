package app.montaj.render

import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.ChannelMixingAudioProcessor
import androidx.media3.common.audio.ChannelMixingMatrix
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.TextureOverlay
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import app.montaj.model.Caption
import app.montaj.model.MusicTrack
import app.montaj.template.Template
import com.google.common.collect.ImmutableList

/** Everything needed to render a montage. */
data class MontageSpec(
    val segments: List<Segment>,
    val template: Template,
    val captions: List<Caption>,
    val music: MusicTrack?,
    val keepOriginalAudio: Boolean,
)

/**
 * Builds one Media3 [Composition] that is used both for the in-app preview
 * (CompositionPlayer) and for export (Transformer).
 */
@UnstableApi
object CompositionFactory {

    /**
     * @param burnCaptions false for the live preview, where captions are drawn by
     * the UI instead so edits show up instantly.
     * @param withGlobalEffects false gives a plain preview if a device can't run the effects live.
     */
    fun build(spec: MontageSpec, burnCaptions: Boolean, withGlobalEffects: Boolean = true, outputHeight: Int = 1080): Composition {
        val videoItems = spec.segments.map { seg -> editedItem(seg, spec.keepOriginalAudio) }
        @Suppress("DEPRECATION")
        val sequences = mutableListOf(EditedMediaItemSequence(videoItems, /* isLooping= */ false))

        spec.music?.let { track ->
            val musicItem = MediaItem.Builder()
                .setUri(track.uri)
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(track.startOffsetMs)
                        .build()
                )
                .build()
            val edited = EditedMediaItem.Builder(musicItem)
                .setRemoveVideo(true)
                .setEffects(Effects(listOf(volumeProcessor(track.volume)), emptyList()))
                .build()
            // Looping: the music repeats until the video sequence ends.
            @Suppress("DEPRECATION")
            sequences.add(EditedMediaItemSequence(listOf(edited), /* isLooping= */ true))
        }

        val videoEffects = mutableListOf<Effect>()
        if (withGlobalEffects) {
            val transitions = spec.segments.map { it.transitionIn } + spec.template.transition
            val framed = spec.segments.any { it.frame != app.montaj.template.FrameStyle.NONE }
            if ((spec.template.kenBurns && spec.template.zoomEnd > 1f) || transitions.any { it.isMotion } || framed) {
                videoEffects.add(MotionEffect(spec.segments, spec.template))
            }
            if (transitions.any { it.isColor }) {
                videoEffects.add(ColorTransitionEffect(spec.segments, spec.template))
            }
            val overlays = mutableListOf<TextureOverlay>()
            if (framed) overlays.add(FrameOverlay(spec.segments))
            if (spec.template.letterbox) overlays.add(LetterboxOverlay())
            if (transitions.any { it.isCartoon }) overlays.add(CartoonTransitionOverlay(spec.segments, spec.template))
            if (burnCaptions) captionLanes(spec.captions).forEach { overlays.add(CaptionLaneOverlay(it)) }
            if (overlays.isNotEmpty()) videoEffects.add(OverlayEffect(ImmutableList.copyOf(overlays)))
        }
        // Smaller output for phones that struggle with 1080p. Everything above is laid out at
        // 1920x1080 and scaled down last, so text and frames keep their proportions.
        if (outputHeight < Timeline.OUTPUT_HEIGHT) {
            videoEffects.add(Presentation.createForWidthAndHeight(outputHeight * 16 / 9, outputHeight, Presentation.LAYOUT_SCALE_TO_FIT))
        }

        return Composition.Builder(sequences)
            .setEffects(Effects(emptyList(), videoEffects))
            // Photos have no sound; this fills those gaps with silence so audio stays in sync.
            .experimentalSetForceAudioTrack(true)
            .build()
    }

    private fun editedItem(seg: Segment, keepOriginalAudio: Boolean): EditedMediaItem {
        val frame = Presentation.createForWidthAndHeight(
            Timeline.OUTPUT_WIDTH, Timeline.OUTPUT_HEIGHT, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP
        )
        return if (seg.clip.isVideo) {
            val item = MediaItem.Builder()
                .setUri(seg.clip.uri)
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(seg.sourceStartMs)
                        .setEndPositionMs(seg.sourceStartMs + seg.durationMs)
                        .build()
                )
                .build()
            EditedMediaItem.Builder(item)
                .setRemoveAudio(!keepOriginalAudio)
                .setEffects(Effects(emptyList(), listOf(frame)))
                .build()
        } else {
            val item = MediaItem.Builder()
                .setUri(seg.clip.renderUri ?: seg.clip.uri)
                .setImageDurationMs(seg.durationMs)
                .build()
            @Suppress("DEPRECATION")
            EditedMediaItem.Builder(item)
                .setDurationUs(seg.durationMs * 1000)
                .setFrameRate(Timeline.FRAME_RATE)
                .setEffects(Effects(emptyList(), listOf(frame)))
                .build()
        }
    }

    private fun volumeProcessor(volume: Float): AudioProcessor {
        val p = ChannelMixingAudioProcessor()
        for (channels in 1..2) {
            p.putChannelMixingMatrix(ChannelMixingMatrix.create(channels, channels).scaleBy(volume))
        }
        return p
    }

}
