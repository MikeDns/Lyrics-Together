package com.lyricpilote.app.data

import com.lyricpilote.app.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class LyricsRepository(private val store: LyricsStore, val folder: LyricsFolder, private val online: LrcLib) {
    /** Une écriture à la fois, dans l'ordre : des appuis rapides sur « Plus tard » ne se doublent pas. */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val writer = Dispatchers.IO.limitedParallelism(1)

    /**
     * Ce que l'on a déjà sans Internet. Un réglage fait dans l'appli l'emporte sur le .lrc du dossier,
     * qui l'emporte sur une recherche automatique.
     */
    suspend fun local(track: Track): LyricsDoc? = withContext(Dispatchers.IO) {
        val saved = store.read(track.key)
        if (saved != null && saved.source != LyricsSource.ONLINE) return@withContext saved
        // Notre propre fichier n'apprend rien de plus, et ferait oublier un calage à vérifier.
        val raw = if (saved != null && folder.isOurs(track)) null else folder.read(track)
        if (raw == null) saved
        else if (Lrc.parse(raw).isNotEmpty()) LyricsDoc(LyricsKind.SYNCED, LyricsSource.FILE, raw)
        else if (Lrc.plainLines(raw).isNotEmpty()) LyricsDoc(LyricsKind.PLAIN, LyricsSource.FILE, raw)
        else saved
    }

    /** Lève IOException sans rien enregistrer si le réseau manque : « introuvable » reste une vraie réponse. */
    suspend fun fetch(track: Track): LyricsDoc {
        val doc = when (val m = online.find(SongName(track.title, track.artist), track.durationMs)) {
            is Match.Synced -> LyricsDoc(LyricsKind.SYNCED, LyricsSource.ONLINE, m.candidate.synced!!, m.offsetMs, m.estimated)
            is Match.Plain -> LyricsDoc(LyricsKind.PLAIN, LyricsSource.ONLINE, m.candidate.plain!!)
            Match.Instrumental -> LyricsDoc(LyricsKind.INSTRUMENTAL, LyricsSource.ONLINE)
            Match.None -> LyricsDoc(LyricsKind.NOT_FOUND, LyricsSource.ONLINE)
        }
        save(track, doc)
        return doc
    }

    suspend fun choices(track: Track, text: String): List<Candidate> =
        Matcher.rank(SongName(track.title, track.artist), track.durationMs, online.search(text))

    suspend fun save(track: Track, doc: LyricsDoc) = withContext(writer) { store.write(track.key, doc) }

    /** Pour les autres lecteurs. Vrai si un fichier a été écrit. */
    suspend fun share(track: Track, doc: LyricsDoc): Boolean =
        folder.tree != null && doc.kind == LyricsKind.SYNCED && doc.source != LyricsSource.FILE && folder.share(track, Lrc.format(doc.lines, doc.offsetMs))

    suspend fun export(track: Track, doc: LyricsDoc) = folder.write(track, Lrc.format(doc.lines, doc.offsetMs))
}
