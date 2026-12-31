package com.lyricpilote.app.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * Dossier de musique ouvert par l'utilisateur. Android ne laisse pas une appli lire les .lrc
 * posés par une autre sans ce choix explicite.
 */
class LyricsFolder(private val context: Context) {
    private val prefs = context.getSharedPreferences("reglages", Context.MODE_PRIVATE)
    private val access = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    private data class Index(val lyrics: Map<String, Uri>, val parents: Map<String, Uri>)
    @Volatile private var index: Index? = null

    val tree: Uri?
        get() = prefs.getString("dossier", null)?.let(Uri::parse)
            ?.takeIf { u -> context.contentResolver.persistedUriPermissions.any { it.uri == u && it.isReadPermission } }

    val label: String?
        get() = tree?.let { DocumentsContract.getTreeDocumentId(it).substringAfter(':').ifEmpty { "Stockage" } }

    fun choose(uri: Uri) {
        context.contentResolver.takePersistableUriPermission(uri, access)
        prefs.edit { putString("dossier", uri.toString()) }
        index = null
    }

    suspend fun refresh() = withContext(Dispatchers.IO) { index = scan() }

    suspend fun read(track: Track): String? = withContext(Dispatchers.IO) {
        val uri = ensure().lyrics[track.baseName] ?: return@withContext null
        runCatching { context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } }.getOrNull()
    }

    /** Rend l'accès au dossier. Les fichiers déjà écrits restent. */
    fun release() {
        tree?.let { runCatching { context.contentResolver.releasePersistableUriPermission(it, access) } }
        prefs.edit { remove("dossier") }
        index = null
    }

    /** Les .lrc que l'appli a écrits elle-même, avec l'empreinte de leur texte. */
    private val written = context.getSharedPreferences("lrc", Context.MODE_PRIVATE)
    fun isOurs(track: Track) = written.contains(track.baseName)

    /** Écrit ou met à jour notre fichier ; ne touche jamais à celui d'un autre. Vrai si quelque chose a été écrit. */
    suspend fun share(track: Track, lrc: String): Boolean = withContext(Dispatchers.IO) {
        val i = ensure()
        if (track.fileName !in i.parents) return@withContext false
        val there = track.baseName in i.lyrics
        if (there && (!isOurs(track) || written.getInt(track.baseName, 0) == lrc.hashCode())) return@withContext false
        write(track, lrc); true
    }

    /** Écrit le .lrc à côté du morceau, où les autres lecteurs le cherchent. */
    suspend fun write(track: Track, lrc: String) = withContext(Dispatchers.IO) {
        val i = ensure()
        val target = i.lyrics[track.baseName] ?: i.parents[track.fileName]?.let {
            DocumentsContract.createDocument(context.contentResolver, it, "application/octet-stream", track.baseName + ".lrc")
        } ?: throw IOException("Morceau absent du dossier choisi")
        context.contentResolver.openOutputStream(target, "wt")?.use { it.write(lrc.toByteArray()) }
            ?: throw IOException("Écriture refusée")
        index = i.copy(lyrics = i.lyrics + (track.baseName to target))
        written.edit { putInt(track.baseName, lrc.hashCode()) }
    }

    private fun ensure() = index ?: scan().also { index = it }

    private fun scan(): Index {
        val root = tree ?: return Index(emptyMap(), emptyMap())
        val lyrics = HashMap<String, Uri>()
        val parents = HashMap<String, Uri>()
        val todo = ArrayDeque(listOf(DocumentsContract.getTreeDocumentId(root) to 0))
        while (todo.isNotEmpty()) {
            val (id, depth) = todo.removeFirst()
            runCatching {
                context.contentResolver.query(
                    DocumentsContract.buildChildDocumentsUriUsingTree(root, id),
                    arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE), null, null, null,
                )?.use { c ->
                    while (c.moveToNext()) {
                        val name = c.getString(1) ?: continue
                        when {
                            c.getString(2) == Document.MIME_TYPE_DIR -> if (depth < 6) todo += c.getString(0) to depth + 1
                            name.endsWith(".lrc", true) ->
                                lyrics[name.dropLast(4)] = DocumentsContract.buildDocumentUriUsingTree(root, c.getString(0))
                            else -> parents[name] = DocumentsContract.buildDocumentUriUsingTree(root, id)
                        }
                    }
                }
            }
        }
        return Index(lyrics, parents)
    }
}
