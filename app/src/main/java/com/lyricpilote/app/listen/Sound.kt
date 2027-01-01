package com.lyricpilote.app.listen

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.io.IOException
import java.nio.ByteOrder
import kotlin.coroutines.cancellation.CancellationException

/** Découpe un morceau en passages d'au plus 28 s, coupés au moment le plus calme pour ne pas trancher un mot. */
class Slicer(private val rate: Int, private val out: (FloatArray, Int, Long) -> Unit) {
    private val max = 28 * rate
    private val buffer = FloatArray(max)
    private var size = 0
    private var start = 0L

    fun add(sample: Float) {
        buffer[size++] = sample
        if (size == max) cut(quietest())
    }

    /** Un reste de moins d'une seconde ne contient pas de phrase. */
    fun end() { if (size > rate) cut(size) }

    private fun cut(at: Int) {
        out(buffer, at, start * 1000 / rate)
        buffer.copyInto(buffer, 0, at, size)
        size -= at; start += at
    }

    private fun quietest(): Int {
        val step = rate / 10
        val window = 3
        val from = size - 8 * rate
        val loud = DoubleArray(8 * rate / step) { i -> var e = 0.0; for (k in from + i * step until from + (i + 1) * step) e += buffer[k] * buffer[k]; e }
        val best = (0..loud.size - window).minBy { i -> loud[i] + loud[i + 1] + loud[i + 2] }
        return from + best * step + window * step / 2
    }
}

object Sound {
    /** Lit tout le morceau en mono, à sa fréquence d'origine, et rend chaque passage avec son début. [stop] est consulté souvent. */
    fun slices(context: Context, uri: Uri, stop: () -> Boolean, out: (FloatArray, Int, Int, Long) -> Unit) {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            val track = (0 until extractor.trackCount).firstOrNull { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true } ?: throw IOException("Pas de son")
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            val c = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!).also { codec = it }
            c.configure(format, null, null, 0); c.start()
            var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var float = false
            var slicer: Slicer? = null
            val info = MediaCodec.BufferInfo()
            var fed = false
            var idle = 0
            while (true) {
                if (stop()) return
                if (!fed) {
                    val i = c.dequeueInputBuffer(5_000)
                    if (i >= 0) {
                        val n = extractor.readSampleData(c.getInputBuffer(i)!!, 0)
                        if (n < 0) { c.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); fed = true }
                        else { c.queueInputBuffer(i, 0, n, extractor.sampleTime, 0); extractor.advance() }
                    }
                }
                val o = c.dequeueOutputBuffer(info, 5_000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val f = c.outputFormat
                    rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE); channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    float = f.containsKey(MediaFormat.KEY_PCM_ENCODING) && f.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                } else if (o >= 0) {
                    idle = 0
                    val s = slicer ?: Slicer(rate) { b, n, at -> out(b, n, rate, at) }.also { slicer = it }
                    val b = c.getOutputBuffer(o)!!.order(ByteOrder.nativeOrder())
                    b.position(info.offset); b.limit(info.offset + info.size)
                    if (float) { val v = b.asFloatBuffer(); while (v.remaining() >= channels) { var x = 0f; repeat(channels) { x += v.get() }; s.add(x / channels) } }
                    else { val v = b.asShortBuffer(); while (v.remaining() >= channels) { var x = 0; repeat(channels) { x += v.get() }; s.add(x / 32768f / channels) } }
                    c.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                } else if (fed && ++idle > 400) throw IOException("Décodage bloqué")
            }
            slicer?.end()
        } catch (e: CancellationException) { throw e } // Une annulation est aussi une IllegalStateException.
        catch (e: IllegalStateException) { throw IOException("Ce fichier ne peut pas être décodé", e) }
        catch (e: IllegalArgumentException) { throw IOException("Ce fichier ne peut pas être décodé", e) }
        finally { codec?.release(); extractor.release() }
    }
}
