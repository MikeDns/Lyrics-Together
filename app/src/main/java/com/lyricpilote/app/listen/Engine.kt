package com.lyricpilote.app.listen

import com.lyricpilote.app.core.Heard
import org.json.JSONObject
import java.io.File
import java.io.IOException

/** Le modèle de transcription, chargé en mémoire. À fermer : il occupe plusieurs centaines de Mo. */
class Engine(dir: File) : AutoCloseable {
    private val handle = open(File(dir, "encoder").path, File(dir, "decoder").path, File(dir, "tokens").path, Runtime.getRuntime().availableProcessors().coerceIn(1, 4))
        .also { if (it == 0L) throw IOException("Modèle illisible") }

    /** Au plus 30 s de son, en mono. */
    fun listen(samples: FloatArray, count: Int, rate: Int, startMs: Long): List<Heard> {
        val j = JSONObject(String(hear(handle, samples, count, rate) ?: return emptyList(), Charsets.UTF_8))
        val at = j.optJSONArray("segment_timestamps")
        val texts = j.optJSONArray("segment_texts")
        if (at == null || texts == null || at.length() == 0) return listOf(Heard(startMs, j.optString("text")))
        return (0 until minOf(at.length(), texts.length())).map { Heard(startMs + (at.getDouble(it) * 1000).toLong(), texts.getString(it)) }
    }

    override fun close() = close(handle)

    private external fun open(encoder: String, decoder: String, tokens: String, threads: Int): Long
    private external fun hear(handle: Long, samples: FloatArray, count: Int, rate: Int): ByteArray?
    private external fun close(handle: Long)

    companion object {
        /** Faux sur les téléphones 32 bits, trop lents pour écouter : l'appli y reste entière sans cette fonction. */
        val available: Boolean by lazy { try { System.loadLibrary("ecoute"); true } catch (_: UnsatisfiedLinkError) { false } }
    }
}
