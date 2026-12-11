package app.montaj.captions

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.nio.ByteOrder

/**
 * Decodes the audio track of a video into 16 kHz mono 16-bit PCM, the format
 * speech recognizers expect. Output is streamed in chunks to keep memory low.
 */
object AudioDecoder {
    const val TARGET_RATE = 16000

    /** @return false if the video has no audio track. */
    fun decode(context: Context, uri: Uri, startMs: Long, endMs: Long, onChunk: (ByteArray) -> Unit): Boolean {
        val extractor = MediaExtractor()
        extractor.setDataSource(context, uri, null)
        val track = (0 until extractor.trackCount).firstOrNull {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        } ?: run { extractor.release(); return false }
        extractor.selectTrack(track)
        val format = extractor.getTrackFormat(track)
        extractor.seekTo(startMs * 1000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)

        val codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
        codec.configure(format, null, null, 0)
        codec.start()

        var sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        var isFloat = false
        val resampler = Resampler()
        val info = MediaCodec.BufferInfo()
        var inputDone = false
        var outputDone = false
        val endUs = endMs * 1000
        val startUs = startMs * 1000

        try {
            while (!outputDone) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val buf = codec.getInputBuffer(inIdx)!!
                        val size = extractor.readSampleData(buf, 0)
                        if (size < 0 || extractor.sampleTime > endUs) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIdx = codec.dequeueOutputBuffer(info, 10_000)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val f = codec.outputFormat
                        sampleRate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        isFloat = f.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                            f.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                    }
                    outIdx >= 0 -> {
                        if (info.size > 0 && info.presentationTimeUs in startUs..endUs) {
                            val buf = codec.getOutputBuffer(outIdx)!!.order(ByteOrder.LITTLE_ENDIAN)
                            buf.position(info.offset)
                            buf.limit(info.offset + info.size)
                            val frames = if (isFloat) info.size / 4 / channels else info.size / 2 / channels
                            val mono = FloatArray(frames)
                            for (i in 0 until frames) {
                                var sum = 0f
                                for (c in 0 until channels) {
                                    sum += if (isFloat) buf.float else buf.short / 32768f
                                }
                                mono[i] = sum / channels
                            }
                            val out = resampler.process(mono, sampleRate)
                            if (out.isNotEmpty()) onChunk(out)
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                    }
                }
            }
        } finally {
            codec.stop()
            codec.release()
            extractor.release()
        }
        return true
    }

    /** Streaming linear-interpolation resampler to [TARGET_RATE]. */
    private class Resampler {
        private var pos = 0.0
        private var last = 0f

        fun process(input: FloatArray, srcRate: Int): ByteArray {
            if (input.isEmpty()) return ByteArray(0)
            val step = srcRate.toDouble() / TARGET_RATE
            val out = ArrayList<Short>(input.size * TARGET_RATE / srcRate + 2)
            // pos is relative to input[0]; index -1 refers to the last sample of the previous chunk.
            while (pos < input.size - 1) {
                val i = kotlin.math.floor(pos).toInt()
                val frac = (pos - i).toFloat()
                val a = if (i < 0) last else input[i]
                val b = input[i + 1]
                val v = (a + (b - a) * frac).coerceIn(-1f, 1f)
                out.add((v * 32767).toInt().toShort())
                pos += step
            }
            pos -= input.size
            last = input.last()
            val bytes = ByteArray(out.size * 2)
            out.forEachIndexed { k, s ->
                bytes[2 * k] = (s.toInt() and 0xFF).toByte()
                bytes[2 * k + 1] = (s.toInt() shr 8 and 0xFF).toByte()
            }
            return bytes
        }
    }
}
