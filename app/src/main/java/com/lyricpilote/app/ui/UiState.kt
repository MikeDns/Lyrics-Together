package com.lyricpilote.app.ui

import android.graphics.Bitmap
import androidx.compose.runtime.Immutable
import com.lyricpilote.app.core.Albums
import com.lyricpilote.app.core.Artists
import com.lyricpilote.app.core.Candidate
import com.lyricpilote.app.core.Credit
import com.lyricpilote.app.core.Titles
import com.lyricpilote.app.data.Lists
import com.lyricpilote.app.data.LyricsDoc
import com.lyricpilote.app.data.Playlist
import com.lyricpilote.app.data.Track
import com.lyricpilote.app.listen.Listening
import com.lyricpilote.app.listen.Outcome
import com.lyricpilote.app.listen.Model

enum class LyricStatus { UNKNOWN, SYNCED, TO_CHECK, PLAIN, INSTRUMENTAL, MISSING }
enum class Tab(val label: String) { PLAYLISTS("Playlists"), TRACKS("Morceaux"), ALBUMS("Albums"), ARTISTS("Artistes"), FOLDERS("Dossiers") }
enum class Sort(val label: String) { TITLE("Titre"), ARTIST("Artiste"), RECENT("Ajout récent"), DURATION("Durée") }
enum class Filter(val label: String) { ALL("Tous les morceaux"), FAVORITES("Favoris"), SYNCED("Avec paroles calées"), DUETS("À plusieurs artistes"), NO_ALBUM("Sans album") }
enum class AutoList(val label: String) {
    FAVORITES("Favoris"), RECENT("Ajoutés récemment"), MOST_PLAYED("Les plus écoutés"),
    TO_CHECK("Calage à vérifier"), WITHOUT("Sans paroles calées"),
}

sealed interface Page {
    data class Album(val key: String) : Page
    data class Artist(val key: String) : Page
    data class Folder(val path: String) : Page
    data class OfPlaylist(val id: Long) : Page
    data class Auto(val list: AutoList) : Page
    data object Search : Page
    data object Settings : Page
}

sealed interface LyricsState {
    data object Loading : LyricsState
    data object Offline : LyricsState
    data object NotSearched : LyricsState
    data class Ready(val doc: LyricsDoc) : LyricsState
}

/** Minuterie de mise en veille : [endsAt] en temps écoulé depuis l'allumage, ou fin du morceau si nul. */
data class Sleep(val endsAt: Long?)
data class Group(val page: Page, val title: String, val tracks: List<Track>, val detail: String = "")
/** « /storage/40BD-1CFB » : Android nomme ainsi une carte mémoire. */
private val memoryCard = Regex("^/storage/[0-9A-F]{4}-[0-9A-F]{4}")
data class QueueItem(val index: Int, val track: Track, val key: String)
/** [progress] : null tant que rien ne se télécharge. */
data class Update(val version: String, val progress: Float? = null, val news: List<String> = emptyList(), val size: Long = 0, val trial: Boolean = false)
data class Batch(val done: Int, val total: Int)
data class Choices(val query: String, val loading: Boolean = false, val failed: Boolean = false, val results: List<Candidate> = emptyList())
data class Timing(val lines: List<String>, val times: List<Long> = emptyList()) { val done get() = times.size == lines.size }

/** Garde les listes déduites de la bibliothèque d'un état à l'autre, tant que ce dont elles dépendent n'a pas changé. */
class Memo {
    private val kept = java.util.concurrent.ConcurrentHashMap<String, Pair<List<Any?>, Any>>()
    @Suppress("UNCHECKED_CAST")
    fun <T : Any> get(name: String, vararg from: Any?, make: () -> T): T {
        kept[name]?.let { (old, value) -> if (old.size == from.size && old.indices.all { old[it] === from[it] }) return value as T }
        return make().also { kept[name] = from.toList() to it }
    }
}

@Immutable
data class UiState(
    val permission: Boolean = true, val loading: Boolean = true,
    val tracks: List<Track> = emptyList(), val statuses: Map<String, LyricStatus> = emptyMap(), val lists: Lists = Lists(),
    val query: String = "", val sort: Sort = Sort.TITLE, val filter: Filter = Filter.ALL, val foundAlbums: Map<String, String> = emptyMap(), val albumSearch: Batch? = null, val page: Page? = null,
    val current: Track? = null, val playing: Boolean = false, val shuffle: Boolean = false, val repeat: Int = 0,
    val queue: List<QueueItem> = emptyList(), val queueIndex: Int = -1, val speed: Float = 1f, val sleep: Sleep? = null,
    val lyrics: LyricsState = LyricsState.Loading, val expanded: Boolean = false,
    val choices: Choices? = null, val timing: Timing? = null,
    val batch: Batch? = null, val folder: String? = null, val autoSearch: Boolean = true, val lockLine: Boolean = true, val autoUpdate: Boolean = true, val trials: Boolean = false, val update: Update? = null, val offer: Boolean = false, val crashed: Boolean = false, val textSize: Int = 1, val look: Look = Look(), val message: String? = null,
    /** [canListen] : faux sur un téléphone 32 bits. [heard] : morceaux déjà écoutés, à ne pas reprendre tout seul. */
    val canListen: Boolean = false, val model: Model? = null, val suited: Model = Model.PRECISE, val listening: Listening? = null, val outcome: Outcome? = null, val received: Map<Model, Long> = emptyMap(), val heard: Set<String> = emptySet(), val autoListen: Boolean = true,
    private val memo: Memo = Memo(),
) {
    fun status(t: Track) = statuses[t.key] ?: LyricStatus.UNKNOWN
    /** L'album du fichier, sinon celui retrouvé avec les paroles. */
    fun album(t: Track) = t.album.ifEmpty { foundAlbums[t.key].orEmpty() }
    private val creditsById get() = memo.get("credits", tracks) { tracks.map { it.id }.zip(Artists.of(tracks.map { it.title to it.artist })).toMap() }
    fun credits(t: Track): List<Credit> = creditsById[t.id].orEmpty()
    fun albumPage(t: Track) = Page.Album(Titles.normalize(Albums.clean(album(t))) + "|" + if (album(t).isEmpty()) "" else credits(t).firstOrNull()?.key.orEmpty())
    /** Avec qui cet artiste chante, du plus fréquent au plus rare. */
    fun partners(key: String): List<Pair<Credit, Int>> = tracks.map(::credits).filter { l -> l.any { it.key == key } }.flatten()
        .filter { it.key != key }.groupingBy { it }.eachCount().toList().sortedByDescending { it.second }
    fun albumsOf(key: String): List<Group> = albums.filter { g -> album(g.tracks.first()).isNotEmpty() && g.tracks.any { t -> credits(t).any { it.key == key } } }
    fun isFavorite(t: Track) = t.key in favorites
    fun playlist(id: Long): Playlist? = lists.playlists.find { it.id == id }

    private val favorites by lazy { lists.favorites.toHashSet() }
    private val byKey by lazy { tracks.associateBy { it.key } }
    val sorted: List<Track> by lazy {
        val kept = when (filter) {
            Filter.ALL -> tracks
            Filter.FAVORITES -> tracks.filter(::isFavorite)
            Filter.SYNCED -> tracks.filter { status(it) == LyricStatus.SYNCED || status(it) == LyricStatus.TO_CHECK }
            Filter.DUETS -> tracks.filter { credits(it).size > 1 }
            Filter.NO_ALBUM -> tracks.filter { album(it).isEmpty() }
        }
        when (sort) { // [tracks] arrive déjà par titre ; ces tris sont stables.
            Sort.TITLE -> kept
            Sort.ARTIST -> kept.sortedBy { it.artist.lowercase() }
            Sort.RECENT -> kept.sortedByDescending { it.addedAt }
            Sort.DURATION -> kept.sortedBy { it.durationMs }
        }
    }
    val albums: List<Group> get() = memo.get("albums", tracks, foundAlbums) {
        tracks.groupBy(::albumPage).map { (page, l) ->
            val name = Albums.clean(album(l.first()))
            Group(page, name.ifEmpty { "Sans album" }, l.sortedBy { it.number }, if (name.isEmpty()) "" else credits(l.first()).firstOrNull()?.name.orEmpty())
        }.sortedWith(compareBy({ it.page == Page.Album("|") }, { it.title.lowercase() }))
    }
    val artists: List<Group> get() = memo.get("artists", tracks) {
        tracks.flatMap { t -> credits(t).ifEmpty { listOf(Credit("", "Artiste inconnu")) }.map { it to t } }.groupBy({ it.first }, { it.second })
            .map { (c, l) -> Group(Page.Artist(c.key), c.name, l) }.sortedBy { it.title.lowercase() }
    }
    val folders: List<Group> get() = memo.get("folders", tracks) {
        tracks.groupBy { it.folder }.map { (p, l) -> val shown = p.replace(memoryCard, "Carte mémoire"); Group(Page.Folder(p), shown.substringAfterLast('/').ifEmpty { "Stockage" }, l, shown) }.sortedBy { it.title.lowercase() }
    }
    fun auto(list: AutoList): List<Track> = when (list) {
        AutoList.FAVORITES -> lists.favorites.mapNotNull(byKey::get)
        AutoList.RECENT -> tracks.sortedByDescending { it.addedAt }.take(50)
        AutoList.MOST_PLAYED -> lists.plays.entries.sortedByDescending { it.value }.mapNotNull { byKey[it.key] }.take(50)
        AutoList.TO_CHECK -> tracks.filter { status(it) == LyricStatus.TO_CHECK }
        AutoList.WITHOUT -> tracks.filter { status(it) != LyricStatus.SYNCED && status(it) != LyricStatus.TO_CHECK && status(it) != LyricStatus.INSTRUMENTAL }
    }
    fun group(p: Page): Group = when (p) {
        is Page.Album -> albums.find { it.page == p }
        is Page.Artist -> artists.find { it.page == p }
        is Page.Folder -> folders.find { it.page == p }
        is Page.OfPlaylist -> playlist(p.id)?.let { l -> Group(p, l.name, l.keys.mapNotNull(byKey::get)) }
        is Page.Auto -> Group(p, p.list.label, auto(p.list))
        Page.Search, Page.Settings -> null
    } ?: Group(p, "", emptyList())
    val found: List<Track> by lazy {
        val q = query.trim()
        if (q.isEmpty()) emptyList() else tracks.filter { it.title.contains(q, true) || it.artist.contains(q, true) || album(it).contains(q, true) }
    }
    val synced: Int by lazy { tracks.count { status(it) == LyricStatus.SYNCED || status(it) == LyricStatus.TO_CHECK } }
    /** Ce que l'écoute peut améliorer : rien trouvé, texte sans calage, ou calage estimé. */
    val hearsCurrent: Boolean get() = listening?.track != null && listening.track.key == current?.key
    val toHear: List<Track> by lazy { tracks.filter { it.key !in heard && it.durationMs in 20_000..3_600_000 && status(it).let { s -> s == LyricStatus.MISSING || s == LyricStatus.PLAIN || s == LyricStatus.TO_CHECK } } }
    val searchable: Int by lazy { tracks.count { status(it) == LyricStatus.UNKNOWN || status(it) == LyricStatus.MISSING } }
}

interface Actions {
    suspend fun artwork(track: Track, large: Boolean): Bitmap?
    fun setQuery(text: String); fun setSort(sort: Sort); fun setFilter(filter: Filter); fun open(page: Page?)
    fun play(track: Track, from: List<Track>); fun playAll(list: List<Track>, shuffle: Boolean)
    fun togglePlay(); fun next(); fun previous(); fun seek(ms: Long)
    fun toggleShuffle(); fun cycleRepeat(); fun expand(open: Boolean); fun setSpeed(speed: Float); fun sleepIn(minutes: Int?); fun sleepAtEnd()
    fun playNext(track: Track); fun enqueue(track: Track); fun jumpTo(index: Int); fun moveInQueue(from: Int, to: Int); fun removeFromQueue(index: Int)
    fun toggleFavorite(track: Track); fun createPlaylist(name: String, first: Track?); fun renamePlaylist(id: Long, name: String); fun deletePlaylist(id: Long)
    fun addToPlaylist(id: Long, track: Track); fun removeFromPlaylist(id: Long, track: Track)
    fun searchAgain(); fun shift(deltaMs: Long); fun resetShift(); fun confirmTiming()
    fun searchChoices(text: String); fun closeChoices(); fun pick(candidate: Candidate); fun paste(text: String)
    fun saveForOtherPlayers()
    fun startTiming(); fun markLine(); fun undoLine(); fun finishTiming(); fun cancelTiming()
    /** Null : tous ceux que l'écoute peut améliorer. Le modèle se télécharge s'il manque. */
    fun listen(track: Track?, model: Model); fun stopListening(); fun deleteModel(); fun setAutoListen(on: Boolean)
    fun searchMissing(); fun stopBatch(); fun setAutoSearch(on: Boolean); fun setLockLine(on: Boolean); fun setAutoUpdate(on: Boolean); fun setTrials(on: Boolean); fun checkUpdate(); fun installUpdate(); fun laterUpdate(); fun offerShown(); fun stopSharing(); fun report(text: String); fun setTextSize(size: Int); fun setLook(look: Look); fun messageShown()
}
