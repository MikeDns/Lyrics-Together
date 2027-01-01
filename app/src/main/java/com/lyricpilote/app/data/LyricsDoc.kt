package com.lyricpilote.app.data

import android.content.Context
import com.lyricpilote.app.core.Lrc
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

enum class LyricsKind { SYNCED, PLAIN, INSTRUMENTAL, NOT_FOUND }
/** HEARD : tirées de l'écoute du morceau ; sans paroles, l'écoute n'a rien donné. */
enum class LyricsSource { ONLINE, FILE, MANUAL, HEARD }

/** Paroles retenues pour un morceau. [text] est au format LRC si [kind] vaut SYNCED. */
data class LyricsDoc(
    val kind: LyricsKind, val source: LyricsSource,
    val text: String = "", val offsetMs: Long = 0, val toCheck: Boolean = false,
    /** Chansons reconnues à l'écoute, une par ligne. */
    val about: String = "",
) {
    val lines by lazy { if (kind == LyricsKind.SYNCED) Lrc.parse(text) else emptyList() }
    val plain by lazy { if (kind == LyricsKind.SYNCED) lines.map { it.text }.filter { it.isNotBlank() } else Lrc.plainLines(text) }
}

class LyricsStore(context: Context) {
    private val dir = File(context.filesDir, "paroles").apply { mkdirs() }

    fun read(key: String): LyricsDoc? = runCatching {
        val j = JSONObject(file(key).readText())
        LyricsDoc(LyricsKind.valueOf(j.getString("kind")), LyricsSource.valueOf(j.getString("source")),
            j.getString("text"), j.getLong("offset"), j.getBoolean("toCheck"), j.optString("about"))
    }.getOrNull()

    fun write(key: String, doc: LyricsDoc) {
        val json = JSONObject().put("kind", doc.kind.name).put("source", doc.source.name)
            .put("text", doc.text).put("offset", doc.offsetMs).put("toCheck", doc.toCheck).put("about", doc.about)
        // Écriture en deux temps : une coupure ne laisse jamais un fichier à moitié écrit.
        val tmp = File(dir, file(key).name + ".tmp")
        tmp.writeText(json.toString())
        if (!tmp.renameTo(file(key))) { file(key).delete(); tmp.renameTo(file(key)) }
    }

    private fun file(key: String) = File(dir, MessageDigest.getInstance("SHA-1").digest(key.toByteArray())
        .joinToString("") { "%02x".format(it) } + ".json")
}
