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
        if (saved != null && saved.source != LyricsSource.ONLINE && saved.source != LyricsSource.HEARD) return@withContext saved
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
        // Ce que l'écoute a donné, ou le fait qu'elle n'ait rien donné, vaut mieux que « introuvable ».
        if (doc.kind == LyricsKind.NOT_FOUND) withContext(Dispatchers.IO) { store.read(track.key) }?.takeIf { it.source == LyricsSource.HEARD }?.let { return it }
        save(track, doc)
        return doc
    }

    /** Paroles d'après ce que le téléphone a entendu. [before] : celles que l'on avait déjà, à caler plutôt qu'à remplacer. */
    suspend fun fromHearing(track: Track, raw: List<Heard>, before: LyricsDoc?): LyricsDoc {
        val heard = Hearing.clean(raw)
        val had = before?.takeIf { it.plain.isNotEmpty() && (it.source != LyricsSource.HEARD || it.about.isNotEmpty()) }
        fun nothing() = had?.copy(source = if (had.source == LyricsSource.ONLINE) LyricsSource.HEARD else had.source) ?: LyricsDoc(LyricsKind.NOT_FOUND, LyricsSource.HEARD)
        if (heard.sumOf { Hearing.words(it.text).size } < 12) return nothing()
        val mine = had?.let { Candidate(-1, track.title, track.artist, track.durationMs, it.text.takeIf { _ -> had.kind == LyricsKind.SYNCED }, it.plain.joinToString("\n"), false) }
        val artist = Titles.mainArtist(track.artist)
        val title = Titles.searchable(track.title)
        val r = withContext(Dispatchers.Default) {
            try {
                // Un texte choisi à la main reste celui-là : on ne cherche que son calage.
                Hearing.recognize(heard, track.durationMs, if (mine != null) emptyList() else listOf("$artist $title".trim(), title), listOfNotNull(mine)) { q ->
                    if (had?.source == LyricsSource.MANUAL || had?.source == LyricsSource.FILE) emptyList() else online.search(q)
                }
            } catch (_: java.io.IOException) { Hearing.recognize(heard, track.durationMs, emptyList(), listOfNotNull(mine)) { emptyList() } }
        }
        if (r.songs.isEmpty() && had != null) return nothing()
        return LyricsDoc(LyricsKind.SYNCED, LyricsSource.HEARD, Lrc.format(r.lines), 0, !r.sure, r.songs.joinToString("\n") { "${it.title}, ${it.artist}".trim(',', ' ') })
    }

    suspend fun choices(track: Track, text: String): List<Candidate> =
        Matcher.rank(SongName(track.title, track.artist), track.durationMs, online.search(text))

    suspend fun save(track: Track, doc: LyricsDoc) = withContext(writer) { store.write(track.key, doc) }

    /** Pour les autres lecteurs. Vrai si un fichier a été écrit. */
    suspend fun share(track: Track, doc: LyricsDoc): Boolean =
        folder.tree != null && doc.kind == LyricsKind.SYNCED && doc.source != LyricsSource.FILE && folder.share(track, Lrc.format(doc.lines, doc.offsetMs))

    suspend fun export(track: Track, doc: LyricsDoc) = folder.write(track, Lrc.format(doc.lines, doc.offsetMs))
}
