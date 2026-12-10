package com.lluvia.nocturna

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.nio.ByteOrder

/** Audio decodificado en memoria (PCM 16 bits, 44.1 kHz, 1 o 2 canales intercalados). */
class Clip(val data: ShortArray, val channels: Int) {
    val frames = data.size / channels
    fun l(i: Int) = data[i * channels] / 32768.0
    fun r(i: Int) = data[i * channels + channels - 1] / 32768.0
}

/** Decodifica las grabaciones de assets/sounds con el decodificador del propio teléfono. */
object AudioLoader {
    fun load(ctx: Context, name: String): Clip {
        val afd = ctx.assets.openFd("sounds/$name.ogg")
        val ex = MediaExtractor()
        ex.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
        afd.close()
        var track = -1
        for (i in 0 until ex.trackCount) {
            if (ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) { track = i; break }
        }
        require(track >= 0) { "Sin pista de audio en $name" }
        ex.selectTrack(track)
        val fmt = ex.getTrackFormat(track)
        var channels = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        val durUs = if (fmt.containsKey(MediaFormat.KEY_DURATION)) fmt.getLong(MediaFormat.KEY_DURATION) else 60_000_000L
        var out = ShortArray(((durUs / 1e6 + 1) * 44100 * channels).toInt())
        var n = 0

        val codec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME)!!)
        codec.configure(fmt, null, null, 0)
        codec.start()
        val info = MediaCodec.BufferInfo()
        var inDone = false
        try {
            while (true) {
                if (!inDone) {
                    val i = codec.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        val size = ex.readSampleData(codec.getInputBuffer(i)!!, 0)
                        if (size < 0) {
                            codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inDone = true
                        } else {
                            codec.queueInputBuffer(i, 0, size, ex.sampleTime, 0); ex.advance()
                        }
                    }
                }
                val o = codec.dequeueOutputBuffer(info, 10_000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    channels = codec.outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                } else if (o >= 0) {
                    val b = codec.getOutputBuffer(o)!!
                    b.position(info.offset); b.limit(info.offset + info.size)
                    val sb = b.order(ByteOrder.nativeOrder()).asShortBuffer()
                    val count = sb.remaining()
                    if (n + count > out.size) out = out.copyOf(maxOf(out.size * 3 / 2, n + count))
                    sb.get(out, n, count); n += count
                    codec.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
            }
        } finally {
            codec.stop(); codec.release(); ex.release()
        }
        return Clip(out.copyOf(n - n % channels), channels)
    }
}
