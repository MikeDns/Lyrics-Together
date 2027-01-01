package com.lyricpilote.app

import android.app.Application
import android.content.Intent
import android.content.ComponentName
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.C
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.lyricpilote.app.core.*
import com.lyricpilote.app.data.*
import com.lyricpilote.app.listen.*
import com.lyricpilote.app.playback.PlaybackService
import com.lyricpilote.app.ui.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.guava.await
import java.io.IOException

class AppViewModel(app: Application) : AndroidViewModel(app), Actions {
    private val library = MusicLibrary(app)
    private val lyrics = LyricsRepository(LyricsStore(app), LyricsFolder(app), LrcLib())
    private val prefs = app.getSharedPreferences("reglages", 0)
    private val _ui = MutableStateFlow(UiState(folder = lyrics.folder.label, autoSearch = prefs.getBoolean("auto", true),
        lockLine = prefs.getBoolean(PlaybackService.ON, true), autoUpdate = prefs.getBoolean("maj", true), trials = prefs.getBoolean("essais", false),
        look = Look(Mode.entries.find { it.name == prefs.getString("mode", null) } ?: Mode.SYSTEM, Palette.entries.find { it.name == prefs.getString("palette", null) } ?: Palette.COVER, prefs.getBoolean("noir", false)),
        textSize = prefs.getInt("taille", 1), sort = Sort.entries[prefs.getInt("tri", 0).coerceIn(Sort.entries.indices)]))
    val ui = _ui.asStateFlow()
    private val _position = MutableStateFlow(0L)
    val position = _position.asStateFlow()

    private val reports = Reports(app).apply { watch() }
    private var shareJob: Job? = null
    private var controller: MediaController? = null
    private var lyricsJob: Job? = null
    private var batchJob: Job? = null
    private var searchJob: Job? = null
    private val listsStore = ListsStore(app)
    private var listsReady = false
    private var restored = false
    private val covers = object : android.util.LruCache<Long, Bitmap>((Runtime.getRuntime().maxMemory() / 6).toInt()) {
        override fun sizeOf(key: Long, value: Bitmap) = value.allocationByteCount
    }
    private val noCover = HashSet<Long>()

    /** Le bouton de l'écran de verrouillage change le même réglage. */
    private val onPrefs = android.content.SharedPreferences.OnSharedPreferenceChangeListener { p, key ->
        if (key == PlaybackService.ON) _ui.update { it.copy(lockLine = p.getBoolean(key, true)) }
    }

    // Mises à jour

    private val updates = Updates(app).apply { loadRules() }
    private var release: Release? = null
    private var updateJob: Job? = null
    private var lastCheck = 0L

    /** À chaque retour dans l'appli, au plus une fois par heure. Sans réseau, on réessaiera la fois suivante. */
    private suspend fun autoCheck() {
        val now = System.currentTimeMillis()
        if (!_ui.value.autoUpdate || now - lastCheck in 0 until HOUR) return
        try {
            if (updates.refreshRules()) refresh()
            offer(updates.latest(_ui.value.trials))
            lastCheck = now
            val later = prefs.getString("majPlusTard", null) == release?.version && now - prefs.getLong("majPlusTardLe", 0) in 0 until 48 * HOUR
            if (release != null && !later) _ui.update { it.copy(offer = true) }
        } catch (_: IOException) { }
    }

    private fun offer(r: Release?) { release = r; _ui.update { it.copy(update = r?.let(::shown)) } }

    override fun setAutoUpdate(on: Boolean) { prefs.edit { putBoolean("maj", on) }; _ui.update { it.copy(autoUpdate = on) } }

    override fun setTrials(on: Boolean) { prefs.edit { putBoolean("essais", on) }; _ui.update { it.copy(trials = on) }; if (on) checkUpdate() else if (release?.trial == true) offer(null) }

    override fun checkUpdate() {
        if (updateJob?.isActive == true) return
        updateJob = viewModelScope.launch {
            try {
                if (updates.refreshRules()) refresh()
                // Demandée à la main, une version d'essai est proposée même à qui suit les stables : il choisit.
                offer(updates.latest(_ui.value.trials) ?: updates.latest(true))
                if (release != null) _ui.update { it.copy(offer = true) } else say("L'appli est à jour.")
            } catch (_: IOException) { say("Impossible de vérifier : pas de réponse de GitHub.") }
        }
    }

    private fun shown(r: Release, progress: Float? = null) = Update(r.version, progress, r.news, r.size, r.trial)
    override fun offerShown() = _ui.update { it.copy(offer = false) }
    override fun laterUpdate() = prefs.edit { putString("majPlusTard", release?.version); putLong("majPlusTardLe", System.currentTimeMillis()) }
    fun resumed() { viewModelScope.launch { autoCheck() } }

    override fun installUpdate() {
        val r = release ?: return
        if (updateJob?.isActive == true) return
        updateJob = viewModelScope.launch {
            try {
                _ui.update { it.copy(update = shown(r, 0f)) }
                val apk = updates.download(r) { p -> _ui.update { it.copy(update = shown(r, p)) } }
                updates.install(apk)
            } catch (_: IOException) { say("Le téléchargement a échoué. Réessayez.") }
            _ui.update { it.copy(update = shown(r)) }
        }
    }

    // Écoute des morceaux

    private val models = Models(app)
    /** Déjà confiés à l'écoute automatique : un fichier illisible ne revient pas à chaque ouverture. */
    private val tried = HashSet<String>()
    private var stopped = false

    init {
        _ui.update { it.copy(canListen = Engine.available, model = models.installed(), suited = ListenService.suited(app), autoListen = prefs.getBoolean("ecoute", true)) }
        viewModelScope.launch { ListenService.state.collect { l -> _ui.update { it.copy(listening = l, received = if (l == null) models.received() else it.received, model = if (l == null || it.model == null && l.step == Step.LISTEN) models.installed() else it.model) } } }
        viewModelScope.launch { ListenService.outcome.collect { o -> _ui.update { it.copy(outcome = o) }; if (o != null) say("${o.title}. ${o.detail}") } }
        viewModelScope.launch { ListenService.results.collect { (t, doc) -> show(t, doc); shareAll() } }
        if (reports.lastCrash() != null) _ui.update { it.copy(crashed = true) }
        viewModelScope.launch { Updates.results.collect(::say) }
        prefs.registerOnSharedPreferenceChangeListener(onPrefs)
        viewModelScope.launch {
            val l = withContext(Dispatchers.IO) { listsStore.read() }
            _ui.update { it.copy(lists = l) }
            listsReady = true
        }
        viewModelScope.launch { PlaybackService.sleep.collect { s -> _ui.update { it.copy(sleep = s) } } }
        viewModelScope.launch {
            val c = try {
                MediaController.Builder(app, SessionToken(app, ComponentName(app, PlaybackService::class.java))).buildAsync().await()
            } catch (e: CancellationException) { throw e } catch (_: Exception) {
                say("Le lecteur n'a pas pu démarrer. Fermez puis rouvrez l'appli."); return@launch
            }
            controller = c
            c.addListener(object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) = sync(events)
                override fun onPlayerError(error: PlaybackException) = say("Ce fichier ne peut pas être lu.")
            })
            sync()
            restore()
            var counted: Long? = null
            var tick = 0
            while (isActive) {
                if (c.isPlaying) {
                    _position.value = c.currentPosition
                    val t = _ui.value.current
                    if (t != null && _position.value < 5_000) counted = null
                    if (t != null && _position.value > 30_000 && counted != t.id) { counted = t.id; countPlay(t) }
                    if (++tick % 60 == 0) savePlace()
                }
                delay(80)
            }
        }
    }

    override fun listen(track: Track?, model: Model) {
        stopped = false
        val todo = if (track != null) listOf(track) else _ui.value.toHear
        if (todo.isEmpty()) { say("Tous les morceaux ont déjà été écoutés."); return }
        // Rien ne doit rester sur « Démarrage » : sans signe de vie, on le dit.
        viewModelScope.launch {
            delay(10_000)
            if (ListenService.state.value == null && ListenService.outcome.value == null) ListenService.outcome.value = Outcome("L'écoute n'a pas démarré", "Relancez. Si cela recommence, signalez-le depuis les réglages.", true)
        }
        if (!ListenService.start(getApplication(), todo, _ui.value.model ?: model)) _ui.update { it.copy(outcome = Outcome("Écoute impossible", "Android a refusé de la lancer. Rouvrez l'appli, puis relancez.", true)) }
    }
    override fun stopListening() { stopped = true; ListenService.stop(getApplication()) }
    override fun deleteModel() { stopListening(); models.delete(); _ui.update { it.copy(model = null, received = emptyMap()) } }
    override fun setAutoListen(on: Boolean) { prefs.edit { putBoolean("ecoute", on) }; _ui.update { it.copy(autoListen = on) } }

    /** Après une recherche, sans rien demander : le modèle est là, donc la fonction a été choisie. */
    private fun listenToRest() {
        val s = _ui.value
        val todo = s.toHear.filter { it.key !in tried }
        if (!s.canListen || !s.autoListen || stopped || s.model == null || s.listening != null || todo.isEmpty()) return
        if (ListenService.start(getApplication(), todo, s.model)) tried += todo.map { it.key }
    }

    override fun onCleared() { controller?.release() }

    private fun sync(events: Player.Events? = null) {
        val c = controller ?: return
        val state = _ui.value
        val track = c.currentMediaItem?.mediaId?.toLongOrNull()?.let { id -> state.tracks.find { it.id == id } }
        if (events == null || events.containsAny(Player.EVENT_TIMELINE_CHANGED, Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED)) {
            val q = queue(c, state.tracks)
            _ui.update { it.copy(queue = q) }
        }
        _position.value = c.currentPosition
        _ui.update { it.copy(current = track, playing = c.isPlaying, shuffle = c.shuffleModeEnabled, repeat = c.repeatMode,
            queueIndex = c.currentMediaItemIndex, speed = c.playbackParameters.speed) }
        if (events != null && restored) savePlace()
        if (track?.key != state.current?.key) loadLyrics(track)
    }

    /** La file dans l'ordre où elle sera jouée, aléatoire compris. */
    private fun queue(c: Player, tracks: List<Track>): List<QueueItem> {
        val byId = tracks.associateBy { it.id.toString() }
        val seen = HashMap<Long, Int>()
        val timeline = c.currentTimeline
        val out = ArrayList<QueueItem>()
        var i = timeline.getFirstWindowIndex(c.shuffleModeEnabled)
        while (i != C.INDEX_UNSET && out.size < timeline.windowCount) {
            byId[c.getMediaItemAt(i).mediaId]?.let { t ->
                val n = (seen[t.id] ?: 0) + 1
                seen[t.id] = n
                out += QueueItem(i, t, "${t.id}#$n")
            }
            i = timeline.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, c.shuffleModeEnabled)
        }
        return out
    }

    private fun savePlace() {
        val c = controller ?: return
        if (c.mediaItemCount == 0) return
        val ids = (0 until c.mediaItemCount).joinToString(",") { c.getMediaItemAt(it).mediaId }
        prefs.edit { putString("file", ids); putInt("rang", c.currentMediaItemIndex); putLong("position", c.currentPosition) }
    }

    /** À l'ouverture, on retrouve la file et l'endroit où l'on s'était arrêté, en pause. */
    private fun restore() {
        val c = controller ?: return
        val tracks = _ui.value.tracks
        if (restored || tracks.isEmpty()) return
        restored = true
        if (c.mediaItemCount > 0) return
        val byId = tracks.associateBy { it.id.toString() }
        val ids = prefs.getString("file", null)?.split(',').orEmpty()
        val at = ids.getOrNull(prefs.getInt("rang", 0))?.takeIf { it in byId } ?: return
        val list = ids.mapNotNull(byId::get)
        c.setMediaItems(list.map(::mediaItem), ids.take(prefs.getInt("rang", 0)).count { it in byId }, prefs.getLong("position", 0))
        if (byId[at] != null) c.prepare()
    }

    // Bibliothèque

    fun refresh() {
        viewModelScope.launch {
            val tracks = try { library.load() } catch (_: SecurityException) { return@launch }
            _ui.update { it.copy(tracks = tracks, loading = false, permission = true) }
            sync()
            restore()
            sortAlbums()
            readStatuses(tracks)
            if (_ui.value.autoSearch) searchLyrics(auto = true)
        }
    }

    fun permissionMissing() = _ui.update { it.copy(permission = false, loading = false) }

    private suspend fun readStatuses(tracks: List<Track>) {
        if (lyrics.folder.tree != null) lyrics.folder.refresh()
        val docs = tracks.associate { it.key to lyrics.local(it) }
        _ui.update { it.copy(statuses = docs.mapValues { (_, d) -> status(d) }, heard = docs.filterValues { d -> d?.source == LyricsSource.HEARD }.keys) }
        shareAll()
    }

    /** Petites pochettes gardées en mémoire ; la grande, une seule à la fois, est relue. */
    override suspend fun artwork(track: Track, large: Boolean): Bitmap? {
        if (track.id in noCover) return null
        if (large) return library.artwork(track, 700)
        return covers[track.id] ?: library.thumbnail(track).also { if (it != null) covers.put(track.id, it) else noCover += track.id }
    }

    // Albums

    private val albumStore = AlbumStore(app)
    private val online = LrcLib()
    private var albumJob: Job? = null

    /** Demande une seule fois par morceau quels albums le citent, puis classe l'ensemble. */
    private fun sortAlbums() {
        if (albumJob?.isActive == true) return
        albumJob = viewModelScope.launch {
            val seen = withContext(Dispatchers.IO) { albumStore.read() }.toMutableMap()
            suspend fun apply() {
                val tracks = _ui.value.tracks
                val found = withContext(Dispatchers.Default) { Albums.choose(tracks.map { ToSort(it.key, it.title, it.artist, it.album, seen[it.key].orEmpty()) }) }
                _ui.update { it.copy(foundAlbums = found) }
            }
            apply()
            val todo = _ui.value.tracks.filter { it.album.isEmpty() && it.key !in seen }
            try {
                for ((i, t) in todo.withIndex()) {
                    if (!_ui.value.autoSearch) break
                    _ui.update { it.copy(albumSearch = Batch(i, todo.size)) }
                    seen[t.key] = online.albums(SongName(t.title, t.artist), t.durationMs)
                    if (i % 10 == 9 || i == todo.lastIndex) { withContext(Dispatchers.IO) { albumStore.write(seen) }; apply() }
                    delay(400) // Le service limite les demandes trop rapprochées.
                }
            } catch (_: IOException) { // Pas de réseau : on reprendra à la prochaine ouverture.
                withContext(Dispatchers.IO) { albumStore.write(seen) }; apply()
            } finally { _ui.update { it.copy(albumSearch = null) } }
        }
    }

    override fun setQuery(text: String) = _ui.update { it.copy(query = text) }
    override fun setSort(sort: Sort) { prefs.edit { putInt("tri", sort.ordinal) }; _ui.update { it.copy(sort = sort) } }
    override fun setFilter(filter: Filter) = _ui.update { it.copy(filter = filter) }
    override fun open(page: Page?) = _ui.update { it.copy(page = page, expanded = false, query = if (page == Page.Search) "" else it.query) }

    // Favoris et playlists

    private fun editLists(change: (Lists) -> Lists) {
        if (!listsReady) return // Sans quoi un appui trop rapide effacerait les listes enregistrées.
        _ui.update { it.copy(lists = change(it.lists)) }
        viewModelScope.launch(Dispatchers.IO + NonCancellable) { listsStore.write(_ui.value.lists) }
    }

    private fun editPlaylist(id: Long, change: (Playlist) -> Playlist) = editLists { l -> l.copy(playlists = l.playlists.map { if (it.id == id) change(it) else it }) }
    private fun countPlay(t: Track) = editLists { it.copy(plays = it.plays + (t.key to (it.plays[t.key] ?: 0) + 1)) }

    override fun toggleFavorite(track: Track) = editLists { it.copy(favorites = if (track.key in it.favorites) it.favorites - track.key else listOf(track.key) + it.favorites) }
    override fun createPlaylist(name: String, first: Track?) {
        editLists { it.copy(playlists = it.playlists + Playlist(System.currentTimeMillis(), name.trim(), listOfNotNull(first?.key))) }
        if (first != null) say("Ajouté à « ${name.trim()} ».")
    }
    override fun renamePlaylist(id: Long, name: String) = editPlaylist(id) { it.copy(name = name.trim()) }
    override fun deletePlaylist(id: Long) {
        if (_ui.value.page == Page.OfPlaylist(id)) open(null)
        editLists { l -> l.copy(playlists = l.playlists.filter { it.id != id }) }
    }
    override fun addToPlaylist(id: Long, track: Track) {
        val p = _ui.value.playlist(id) ?: return
        if (track.key in p.keys) { say("Déjà dans « ${p.name} »."); return }
        editPlaylist(id) { it.copy(keys = it.keys + track.key) }
        say("Ajouté à « ${p.name} ».")
    }
    override fun removeFromPlaylist(id: Long, track: Track) = editPlaylist(id) { it.copy(keys = it.keys - track.key) }

    // Lecture

    override fun play(track: Track, from: List<Track>) {
        val c = controller ?: return
        if (track.id == _ui.value.current?.id) {
            if (!c.isPlaying) togglePlay()
            expand(true)
            return
        }
        start(from.ifEmpty { listOf(track) }, from.indexOfFirst { it.id == track.id }.coerceAtLeast(0))
    }

    override fun playAll(list: List<Track>, shuffle: Boolean) {
        val c = controller ?: return
        if (list.isEmpty()) return
        c.shuffleModeEnabled = shuffle
        start(list, if (shuffle) list.indices.random() else 0)
    }

    private fun start(list: List<Track>, at: Int) {
        val c = controller ?: return
        restored = true
        c.setMediaItems(list.map(::mediaItem), at, 0L)
        c.prepare()
        c.play()
        expand(true)
    }

    override fun playNext(track: Track) = insert(track, next = true)
    override fun enqueue(track: Track) = insert(track, next = false)

    private fun insert(track: Track, next: Boolean) {
        val c = controller ?: return
        if (c.mediaItemCount == 0) { start(listOf(track), 0); return }
        if (next) c.addMediaItem(c.currentMediaItemIndex + 1, mediaItem(track)) else c.addMediaItem(mediaItem(track))
        say(if (next) "« ${track.title} » sera lu ensuite." else "« ${track.title} » ajouté à la file.")
    }

    override fun jumpTo(index: Int) { controller?.run { seekToDefaultPosition(index); if (playbackState == Player.STATE_IDLE) prepare(); play() } }
    override fun moveInQueue(from: Int, to: Int) { controller?.moveMediaItem(from, to) }
    override fun removeFromQueue(index: Int) { controller?.removeMediaItem(index) }
    override fun setSpeed(speed: Float) { controller?.setPlaybackSpeed(speed) }
    override fun sleepIn(minutes: Int?) = if (minutes == null) PlaybackService.cancelSleep() else PlaybackService.sleepIn(minutes * 60_000L)
    override fun sleepAtEnd() = PlaybackService.sleepAtEnd()

    private fun mediaItem(t: Track) = MediaItem.Builder().setMediaId(t.id.toString())
        .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(t.uri).build())
        .setMediaMetadata(MediaMetadata.Builder().setTitle(t.title).setArtist(t.artist).setAlbumArtist(t.artist)
            .setExtras(android.os.Bundle().apply { putString(PlaybackService.KEY, t.key) }).build()).build()

    override fun togglePlay() {
        val c = controller ?: return
        if (c.isPlaying) c.pause() else {
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            if (c.playbackState == Player.STATE_ENDED) c.seekToDefaultPosition()
            c.play()
        }
    }

    override fun next() { controller?.seekToNext() }
    override fun previous() { controller?.seekToPrevious() }
    override fun seek(ms: Long) { controller?.seekTo(ms.coerceAtLeast(0)); _position.value = ms.coerceAtLeast(0) }
    override fun toggleShuffle() { controller?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled } }
    override fun cycleRepeat() {
        controller?.let {
            it.repeatMode = when (it.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
        }
    }
    override fun expand(open: Boolean) = _ui.update { it.copy(expanded = open) }

    // Paroles

    private fun loadLyrics(track: Track?) {
        lyricsJob?.cancel()
        searchJob?.cancel()
        _ui.update { it.copy(lyrics = LyricsState.Loading, choices = null, timing = null) }
        if (track == null) return
        lyricsJob = viewModelScope.launch {
            val local = lyrics.local(track)
            when {
                local != null -> show(track, local)
                _ui.value.autoSearch -> search(track)
                else -> showIfCurrent(track, LyricsState.NotSearched)
            }
        }
    }

    private suspend fun search(track: Track) {
        showIfCurrent(track, LyricsState.Loading)
        try { show(track, lyrics.fetch(track)) } catch (_: IOException) { showIfCurrent(track, LyricsState.Offline) }
    }

    override fun searchAgain() {
        val t = _ui.value.current ?: return
        lyricsJob?.cancel()
        lyricsJob = viewModelScope.launch { search(t) }
    }

    private fun show(track: Track, doc: LyricsDoc) {
        _ui.update { it.copy(statuses = it.statuses + (track.key to status(doc)), heard = if (doc.source == LyricsSource.HEARD) it.heard + track.key else it.heard - track.key) }
        showIfCurrent(track, LyricsState.Ready(doc))
        PlaybackService.lyricsChanged()
    }

    private fun showIfCurrent(track: Track, state: LyricsState) =
        _ui.update { if (it.current?.key == track.key) it.copy(lyrics = state) else it }

    private fun status(doc: LyricsDoc?) = when {
        doc == null -> LyricStatus.UNKNOWN
        doc.kind == LyricsKind.SYNCED -> if (doc.toCheck) LyricStatus.TO_CHECK else LyricStatus.SYNCED
        doc.kind == LyricsKind.PLAIN -> LyricStatus.PLAIN
        doc.kind == LyricsKind.INSTRUMENTAL -> LyricStatus.INSTRUMENTAL
        else -> LyricStatus.MISSING
    }

    private fun edit(change: (LyricsDoc) -> LyricsDoc) {
        val s = _ui.value
        val track = s.current ?: return
        val doc = (s.lyrics as? LyricsState.Ready)?.doc ?: return
        keep(track, change(doc).copy(source = LyricsSource.MANUAL))
    }

    private fun keep(track: Track, doc: LyricsDoc) {
        lyricsJob?.cancel()
        show(track, doc)
        viewModelScope.launch { lyrics.save(track, doc); PlaybackService.lyricsChanged(); shareAll() }
    }

    override fun shift(deltaMs: Long) = edit { it.copy(offsetMs = (it.offsetMs + deltaMs).coerceIn(-60_000, 60_000), toCheck = false) }
    override fun resetShift() = edit { it.copy(offsetMs = 0, toCheck = false) }
    override fun confirmTiming() = edit { it.copy(toCheck = false) }

    override fun searchChoices(text: String) {
        val t = _ui.value.current ?: return
        searchJob?.cancel()
        _ui.update { it.copy(choices = Choices(text, loading = true)) }
        searchJob = viewModelScope.launch {
            val result = try { Choices(text, results = lyrics.choices(t, text)) }
            catch (_: IOException) { Choices(text, failed = true) }
            _ui.update { it.copy(choices = result) }
        }
    }

    override fun closeChoices() { searchJob?.cancel(); _ui.update { it.copy(choices = null) } }

    override fun pick(candidate: Candidate) {
        val t = _ui.value.current ?: return
        val synced = candidate.synced?.takeIf { Lrc.parse(it).isNotEmpty() }
        keep(t, if (synced != null) LyricsDoc(LyricsKind.SYNCED, LyricsSource.MANUAL, synced)
        else LyricsDoc(LyricsKind.PLAIN, LyricsSource.MANUAL, candidate.plain.orEmpty()))
        closeChoices()
    }

    override fun paste(text: String) {
        val t = _ui.value.current ?: return
        if (text.isBlank()) return
        keep(t, LyricsDoc(if (Lrc.parse(text).isNotEmpty()) LyricsKind.SYNCED else LyricsKind.PLAIN, LyricsSource.MANUAL, text.trim()))
    }

    override fun saveForOtherPlayers() {
        val s = _ui.value
        val track = s.current ?: return
        val doc = (s.lyrics as? LyricsState.Ready)?.doc?.takeIf { it.kind == LyricsKind.SYNCED } ?: return
        viewModelScope.launch {
            say(try {
                lyrics.export(track, doc)
                "Paroles enregistrées à côté du morceau."
            } catch (e: CancellationException) { throw e } catch (_: Exception) {
                "Enregistrement impossible. Vérifiez que le dossier choisi contient ce morceau."
            })
        }
    }

    // Calage à la main

    override fun startTiming() {
        val doc = (_ui.value.lyrics as? LyricsState.Ready)?.doc ?: return
        if (doc.plain.isEmpty()) return
        controller?.run { seekTo(0); play() }
        _position.value = 0
        _ui.update { it.copy(timing = Timing(doc.plain)) }
    }

    override fun markLine() {
        val c = controller ?: return
        val t = _ui.value.timing ?: return
        if (t.done) return
        // On touche toujours un peu après avoir entendu la première syllabe.
        val at = (c.currentPosition - REACTION_MS).coerceAtLeast(t.times.lastOrNull() ?: 0)
        _ui.update { it.copy(timing = t.copy(times = t.times + at)) }
    }

    override fun undoLine() {
        val t = _ui.value.timing ?: return
        if (t.times.isEmpty()) return
        val times = t.times.dropLast(1)
        seek((times.lastOrNull() ?: 0) - 1500)
        _ui.update { it.copy(timing = t.copy(times = times)) }
    }

    override fun finishTiming() {
        val s = _ui.value
        val t = s.timing ?: return
        val track = s.current ?: return
        if (t.done) keep(track, LyricsDoc(LyricsKind.SYNCED, LyricsSource.MANUAL,
            Lrc.format(t.lines.zip(t.times) { text, at -> LyricLine(at, text) })))
        _ui.update { it.copy(timing = null) }
    }

    override fun cancelTiming() = _ui.update { it.copy(timing = null) }

    // Recherche groupée et réglages

    override fun searchMissing() = searchLyrics(auto = false)

    /** [auto] : à l'ouverture, pour les morceaux jamais cherchés, sans message à la fin. */
    private fun searchLyrics(auto: Boolean) {
        if (batchJob?.isActive == true) return
        batchJob = viewModelScope.launch {
            val todo = _ui.value.tracks.filter { _ui.value.statuses[it.key].let { s -> s == null || s == LyricStatus.UNKNOWN || !auto && s == LyricStatus.MISSING } }
            if (todo.isEmpty()) { listenToRest(); return@launch }
            var found = 0
            var failures = 0
            for ((i, t) in todo.withIndex()) {
                _ui.update { it.copy(batch = Batch(i, todo.size)) }
                try {
                    val doc = lyrics.local(t)?.takeIf { it.kind != LyricsKind.NOT_FOUND } ?: lyrics.fetch(t)
                    if (doc.kind == LyricsKind.SYNCED || doc.kind == LyricsKind.PLAIN) found++
                    show(t, doc)
                    failures = 0
                } catch (_: IOException) {
                    if (++failures == 3) {
                        _ui.update { it.copy(batch = null) }
                        if (!auto) say("Recherche interrompue : pas de réponse du service. $found morceaux complétés.")
                        return@launch
                    }
                }
                delay(400) // Le service limite les demandes trop rapprochées.
            }
            _ui.update { it.copy(batch = null) }
            shareAll()
            listenToRest()
            if (!auto) say(if (found == 0) "Aucune nouvelle parole trouvée." else if (found == 1) "1 morceau complété." else "$found morceaux complétés.")
        }
    }

    override fun stopBatch() { batchJob?.cancel(); _ui.update { it.copy(batch = null) } }

    override fun setLockLine(on: Boolean) { prefs.edit { putBoolean(PlaybackService.ON, on) } }
    override fun setAutoSearch(on: Boolean) {
        prefs.edit { putBoolean("auto", on) }
        _ui.update { it.copy(autoSearch = on) }
    }

    override fun setLook(look: Look) {
        prefs.edit { putString("mode", look.mode.name); putString("palette", look.palette.name); putBoolean("noir", look.black) }
        _ui.update { it.copy(look = look) }
    }

    override fun setTextSize(size: Int) { prefs.edit { putInt("taille", size) }; _ui.update { it.copy(textSize = size) } }

    fun folderChosen(uri: Uri) {
        viewModelScope.launch {
            try { lyrics.folder.choose(uri) } catch (_: SecurityException) { say("Ce dossier ne peut pas être ouvert."); return@launch }
            _ui.update { it.copy(folder = lyrics.folder.label) }
            readStatuses(_ui.value.tracks)
            val current = _ui.value.current
            if (current != null) loadLyrics(current)
            val n = _ui.value.statuses.values.count { it == LyricStatus.SYNCED || it == LyricStatus.TO_CHECK }
            shareJob?.join()
            say("Paroles partagées : $n morceaux.")
        }
    }

    /** Complète les fichiers des autres lecteurs, sans bruit : un morceau hors du dossier est simplement laissé. */
    private fun shareAll() {
        if (lyrics.folder.tree == null) return
        val before = shareJob
        shareJob = viewModelScope.launch(Dispatchers.IO) {
            before?.join()
            for (t in _ui.value.tracks) try { lyrics.local(t)?.let { lyrics.share(t, it) } } catch (e: CancellationException) { throw e } catch (_: Exception) { }
        }
    }

    override fun stopSharing() { shareJob?.cancel(); lyrics.folder.release(); _ui.update { it.copy(folder = null) } }

    override fun report(text: String) {
        val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, reports.compose(text))
        getApplication<Application>().startActivity(Intent.createChooser(i, "Envoyer le signalement").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        reports.clear(); _ui.update { it.copy(crashed = false) }
    }

    private fun say(text: String) = _ui.update { it.copy(message = text) }
    override fun messageShown() = _ui.update { it.copy(message = null) }

    private companion object { const val REACTION_MS = 200L; const val HOUR = 3_600_000L }
}
