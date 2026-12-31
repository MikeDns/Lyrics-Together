package com.lyricpilote.app.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lyricpilote.app.core.Lrc
import com.lyricpilote.app.data.LyricsKind
import com.lyricpilote.app.data.Track
import kotlinx.coroutines.launch

@Composable
fun LibraryScreen(
    ui: UiState, position: State<Long>, actions: Actions, host: Host, onSheet: (Sheet) -> Unit, onAsk: (Ask) -> Unit, modifier: Modifier, docked: Boolean = false,
) = Column(modifier.background(MaterialTheme.colorScheme.background)) {
    val pager = rememberPagerState(Tab.TRACKS.ordinal) { Tab.entries.size }
    val places = rememberSaveableStateHolder()
    if (!ui.permission) Box(Modifier.weight(1f).windowInsetsPadding(WindowInsets.safeDrawing)) { PermissionNeeded(host.askPermission) }
    else AnimatedContent(ui.page, Modifier.weight(1f), transitionSpec = {
        // On avance vers la droite en entrant dans une page, on revient par la gauche.
        val way = if (targetState == null) -1 else 1
        (slideInHorizontally(tween(280)) { way * it / 10 } + fadeIn(tween(220, 60))) togetherWith (slideOutHorizontally(tween(280)) { -way * it / 10 } + fadeOut(tween(120)))
    }, label = "page") { page ->
        // Au retour, chaque liste se retrouve là où on l'avait laissée.
        places.SaveableStateProvider(page?.toString() ?: "accueil") {
            val tinted = page != null && page != Page.Search
            val glow = MaterialTheme.colorScheme.primary.copy(alpha = if (LocalDark.current) .22f else .16f)
            Column(Modifier.fillMaxSize().then(if (page == null) Modifier.drawBehind { drawRect(Brush.verticalGradient(listOf(glow, Color.Transparent), endY = 260.dp.toPx())) } else Modifier)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(if (tinted) WindowInsetsSides.Horizontal else WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
                when (page) {
                    Page.Search -> SearchPage(ui, actions, onSheet)
                    null -> Home(ui, actions, pager, onSheet, onAsk)
                    else -> GroupPage(ui, ui.group(page), actions, onSheet)
                }
            }
        }
    }
    if (ui.current != null && !docked) MiniPlayer(ui, position, actions) else Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
}

@Composable
private fun ColumnScope.Home(ui: UiState, actions: Actions, pager: PagerState, onSheet: (Sheet) -> Unit, onAsk: (Ask) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Lyrics Together", Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        IconButton({ actions.open(Page.Search) }) { Icon(Icons.Rounded.Search, "Chercher") }
        IconButton({ onSheet(Sheet.Settings) }) { Icon(Icons.Rounded.MoreVert, "Réglages") }
    }
    val scope = rememberCoroutineScope()
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup().padding(horizontal = 8.dp)) {
        Tab.entries.forEachIndexed { i, t -> TabLabel(t.label, pager.targetPage == i) { scope.launch { pager.animateScrollToPage(i) } } }
    }
    ui.update?.let { UpdateRow(it, actions) }
    ui.batch?.let { BatchRow(it, actions) }
    if (ui.loading) CircularProgressIndicator(Modifier.padding(24.dp).size(28.dp))
    else HorizontalPager(pager, Modifier.weight(1f)) { i ->
        when (Tab.entries[i]) {
            Tab.PLAYLISTS -> Playlists(ui, actions, onSheet, onAsk)
            Tab.TRACKS -> AllTracks(ui, actions, onSheet)
            Tab.ALBUMS -> Grid(ui.albums, actions, ui.albumSearch) { listOf(it.detail, songs(it.tracks.size)).filter(String::isNotEmpty).joinToString(", ") }
            Tab.ARTISTS -> Groups(ui.artists, actions, round = true) { songs(it.tracks.size) }
            Tab.FOLDERS -> Groups(ui.folders, actions) { "${songs(it.tracks.size)}, ${it.detail}" }
        }
    }
}

/** Plus serré que l'onglet de Material, dont les marges poussent « Dossiers » hors de l'écran. */
@Composable
private fun TabLabel(text: String, on: Boolean, onClick: () -> Unit) {
    // Avec un grand texte, les onglets débordent : celui qu'on ouvre vient à l'écran.
    val view = remember { BringIntoViewRequester() }
    LaunchedEffect(on) { if (on) view.bringIntoView() }
    Column(Modifier.bringIntoViewRequester(view).width(IntrinsicSize.Max).heightIn(min = 48.dp).selectable(on, role = Role.Tab, onClick = onClick).padding(horizontal = 11.dp)) {
        val ink by animateColorAsState(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, label = "onglet")
        val width by animateFloatAsState(if (on) 1f else 0f, spring(dampingRatio = .7f, stiffness = 500f), label = "trait")
        Text(text, Modifier.padding(top = 14.dp, bottom = 8.dp), ink, style = MaterialTheme.typography.titleSmall, maxLines = 1)
        Box(Modifier.fillMaxWidth().height(3.dp).graphicsLayer { scaleX = width }.background(MaterialTheme.colorScheme.primary, CircleShape))
    }
}

@Composable
private fun AllTracks(ui: UiState, actions: Actions, onSheet: (Sheet) -> Unit) = LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
    if (ui.tracks.isEmpty()) item { Nothing("Aucun morceau sur ce téléphone", "Ajoutez des fichiers audio dans le dossier Music, puis revenez ici.") }
    else {
        item(key = "tri") {
            Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton({ onSheet(Sheet.SortBy) }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)) {
                    Icon(if (ui.filter == Filter.ALL) Icons.AutoMirrored.Rounded.Sort else Icons.Rounded.FilterList, "Trier et filtrer", Modifier.size(20.dp)); Spacer(Modifier.width(6.dp)); Text(if (ui.filter == Filter.ALL) ui.sort.label else ui.filter.label)
                }
                Spacer(Modifier.weight(1f))
                PlayButtons(ui.sorted, actions)
            }
        }
        trackRows(ui, ui.sorted, actions, onSheet)
        item(key = "total") { Text(total(ui.sorted), Modifier.padding(20.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
private fun PlayButtons(list: List<Track>, actions: Actions) {
    IconButton({ actions.playAll(list, true) }, enabled = list.isNotEmpty()) { Icon(Icons.Rounded.Shuffle, "Tout lire en aléatoire") }
    IconButton({ actions.playAll(list, false) }, enabled = list.isNotEmpty()) { Icon(Icons.Rounded.PlayCircle, "Tout lire", Modifier.size(32.dp), tint = if (list.isEmpty()) LocalContentColor.current else MaterialTheme.colorScheme.primary) }
}

private fun LazyListScope.trackRows(ui: UiState, list: List<Track>, actions: Actions, onSheet: (Sheet) -> Unit, playlist: Long? = null) =
    items(list, key = { it.id }) { t -> TrackRow(Modifier.animateItem(), t, t.id == ui.current?.id, ui.playing, actions, { actions.play(t, list) }) { onSheet(Sheet.OfTrack(t, playlist)) } }

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TrackRow(modifier: Modifier, track: Track, current: Boolean, playing: Boolean, actions: Actions, onClick: () -> Unit, onMore: () -> Unit) = Row(
    modifier.fillMaxWidth().background(animateColorAsState(if (current) MaterialTheme.colorScheme.primary.copy(alpha = .1f) else Color.Transparent, label = "ligne").value)
        .combinedClickable(onClickLabel = "Écouter", onLongClickLabel = "Options", onLongClick = onMore, onClick = onClick)
        .padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Cover(track, actions, 48.dp)
    TwoLines(track.title, track.artist.ifEmpty { "Artiste inconnu" }, Modifier.weight(1f).padding(start = 14.dp), if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
    if (current) Bars(playing, MaterialTheme.colorScheme.primary)
    IconButton(onMore) { Icon(Icons.Rounded.MoreVert, "Options de ${track.title}", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
}

@Composable
fun TwoLines(title: String, detail: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurface) = Column(modifier) {
    Text(title, color = color, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Groups(groups: List<Group>, actions: Actions, round: Boolean = false, detail: (Group) -> String) = LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp)) {
    items(groups, key = { it.page.toString() }) { g -> GroupRow(g, actions, detail(g), round) }
}

@Composable
private fun Grid(groups: List<Group>, actions: Actions, search: Batch?, detail: (Group) -> String) =
    LazyVerticalGrid(GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        if (search != null) item(span = { GridItemSpan(maxLineSpan) }) {
            Text("Recherche des albums : ${search.done} sur ${search.total}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        gridItems(groups, key = { it.page.toString() }) { g ->
            val touch = remember { MutableInteractionSource() }
            Column(Modifier.yields(touch).clip(RoundedCornerShape(16.dp)).clickable(touch, LocalIndication.current) { actions.open(g.page) }) {
                CoverBox(rememberArt(g.tracks.firstOrNull(), actions), Modifier.fillMaxWidth().aspectRatio(1f), RoundedCornerShape(16.dp))
                Text(g.title, Modifier.padding(start = 4.dp, end = 4.dp, top = 8.dp), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(detail(g), Modifier.padding(start = 4.dp, end = 4.dp, bottom = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }

@Composable
private fun GroupRow(g: Group, actions: Actions, detail: String, round: Boolean = false) =
        Row(Modifier.fillMaxWidth().clickable { actions.open(g.page) }.padding(horizontal = 20.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            Cover(g.tracks.firstOrNull(), actions, 56.dp, round)
            TwoLines(g.title, detail, Modifier.weight(1f).padding(start = 14.dp))
        }

@Composable
private fun Playlists(ui: UiState, actions: Actions, onSheet: (Sheet) -> Unit, onAsk: (Ask) -> Unit) = LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp)) {
    items(AutoList.entries) { l ->
        val icon = when (l) {
            AutoList.FAVORITES -> Icons.Rounded.Favorite
            AutoList.RECENT -> Icons.Rounded.Schedule
            AutoList.MOST_PLAYED -> Icons.Rounded.BarChart
            AutoList.TO_CHECK -> Icons.Rounded.Hearing
            AutoList.WITHOUT -> Icons.Rounded.SpeakerNotesOff
        }
        ListRow(icon, l.label, songs(ui.auto(l).size)) { actions.open(Page.Auto(l)) }
    }
    item { HorizontalDivider(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.surfaceVariant) }
    items(ui.lists.playlists, key = { it.id }) { p ->
        val g = ui.group(Page.OfPlaylist(p.id))
        Row(Modifier.fillMaxWidth().clickable { actions.open(g.page) }.padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Cover(g.tracks.firstOrNull(), actions, 48.dp)
            TwoLines(p.name, songs(g.tracks.size), Modifier.weight(1f).padding(start = 14.dp))
            IconButton({ onSheet(Sheet.OfPlaylist(p.id)) }) { Icon(Icons.Rounded.MoreVert, "Options de ${p.name}", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
    item { ListRow(Icons.Rounded.Add, "Nouvelle playlist", "") { onAsk(Ask.NewPlaylist(null)) } }
}

@Composable
private fun ListRow(icon: ImageVector, title: String, detail: String, onClick: () -> Unit) =
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 6.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(48.dp), Alignment.Center) { Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        TwoLines(title, detail, Modifier.weight(1f).padding(start = 14.dp))
    }

@Composable
private fun GroupPage(ui: UiState, g: Group, actions: Actions, onSheet: (Sheet) -> Unit) {
    val playlist = (g.page as? Page.OfPlaylist)?.id
    val auto = g.page is Page.Auto
    val art = rememberArt(g.tracks.firstOrNull().takeIf { !auto }, actions)
    val ground = MaterialTheme.colorScheme.background
    val tint = rememberTint(art)?.copy(alpha = .42f)?.compositeOver(ground) ?: ground
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
        item(key = "titre") {
            Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(tint, ground))).statusBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Back(actions)
                    Spacer(Modifier.weight(1f))
                    if (playlist != null) IconButton({ onSheet(Sheet.OfPlaylist(playlist)) }) { Icon(Icons.Rounded.MoreVert, "Options de la playlist") }
                }
                if (!auto) CoverBox(art, Modifier.size(208.dp), if (g.page is Page.Artist) CircleShape else RoundedCornerShape(14.dp))
                Text(g.title, Modifier.padding(start = 24.dp, end = 24.dp, top = 16.dp), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
                if (g.page is Page.Album && g.detail.isNotEmpty()) TextButton({ actions.open(Page.Artist(ui.credits(g.tracks.first()).first().key)) }) { Text(g.detail) }
                Text(total(g.tracks), Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (g.tracks.isNotEmpty()) Row(Modifier.padding(horizontal = 20.dp, vertical = 16.dp).widthIn(max = 420.dp), Arrangement.spacedBy(12.dp)) {
                    Button({ actions.playAll(g.tracks, false) }, Modifier.weight(1f)) { Icon(Icons.Rounded.PlayArrow, null, Modifier.size(20.dp)); Text("Lecture", Modifier.padding(start = 6.dp), maxLines = 1) }
                    FilledTonalButton({ actions.playAll(g.tracks, true) }, Modifier.weight(1f)) { Icon(Icons.Rounded.Shuffle, null, Modifier.size(20.dp)); Text("Aléatoire", Modifier.padding(start = 6.dp), maxLines = 1) }
                }
            }
        }
        if (g.page is Page.Artist) {
            val partners = ui.partners(g.page.key)
            if (partners.isNotEmpty()) item(key = "avec") {
                Heading("Chante avec")
                FlowRow(Modifier.padding(horizontal = 8.dp)) { partners.forEach { (c, n) -> TextButton({ actions.open(Page.Artist(c.key)) }) { Text(if (n > 1) "${c.name} ($n)" else c.name) } } }
            }
            val albums = ui.albumsOf(g.page.key)
            if (albums.isNotEmpty()) {
                item(key = "albums") { Heading("Albums") }
                items(albums, key = { "a" + it.page }) { GroupRow(it, actions, songs(it.tracks.size)) }
                item(key = "morceaux") { Heading("Morceaux") }
            }
        }
        if (g.tracks.isEmpty()) item {
            when ((g.page as? Page.Auto)?.list) {
                AutoList.FAVORITES -> Nothing("Pas encore de favoris", "Touchez le cœur dans le lecteur pour en ajouter.")
                AutoList.MOST_PLAYED -> Nothing("Pas encore d'écoutes", "Un morceau compte après trente secondes de lecture.")
                AutoList.TO_CHECK -> Nothing("Rien à vérifier", "Les morceaux dont le calage est estimé apparaîtront ici.")
                AutoList.WITHOUT -> Nothing("Toutes les paroles sont calées", "")
                else -> Nothing("Cette liste est vide", "Ajoutez un morceau depuis ses options.")
            }
        }
        if (g.page == Page.Auto(AutoList.WITHOUT) && ui.searchable > 0 && ui.batch == null) item {
            TextButton(actions::searchMissing, Modifier.padding(horizontal = 8.dp)) { Text("Chercher les paroles de ${songs(ui.searchable)}") }
        }
        trackRows(ui, g.tracks, actions, onSheet, playlist)
    }
}

@Composable
private fun Heading(text: String) = Text(text, Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 4.dp), style = MaterialTheme.typography.titleMedium)

@Composable
private fun Back(actions: Actions) = IconButton({ actions.open(null) }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Retour") }

@Composable
private fun SearchPage(ui: UiState, actions: Actions, onSheet: (Sheet) -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (ui.query.isEmpty()) focus.requestFocus() }
    TextField(ui.query, actions::setQuery, Modifier.fillMaxWidth().focusRequester(focus), singleLine = true,
        placeholder = { Text("Titre, artiste ou album") }, leadingIcon = { Back(actions) },
        trailingIcon = { if (ui.query.isNotEmpty()) IconButton({ actions.setQuery("") }) { Icon(Icons.Rounded.Close, "Effacer") } },
        colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
            unfocusedIndicatorColor = MaterialTheme.colorScheme.outlineVariant))
    LazyColumn(Modifier.fillMaxSize().imePadding(), contentPadding = PaddingValues(vertical = 8.dp)) {
        if (ui.query.isNotBlank() && ui.found.isEmpty()) item { Nothing("Aucun résultat pour « ${ui.query.trim()} »", "") }
        trackRows(ui, ui.found, actions, onSheet)
    }
}

@Composable
private fun UpdateRow(u: Update, actions: Actions) = Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(start = 20.dp, end = 8.dp, top = 4.dp, bottom = 4.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
    val ink = MaterialTheme.colorScheme.onSurface
    if (u.progress == null) {
        Text("Version ${u.version} disponible", Modifier.weight(1f), color = ink)
        TextButton(actions::installUpdate) { Text("Installer") }
    } else Column(Modifier.weight(1f).padding(end = 12.dp)) {
        Text("Téléchargement de la version ${u.version}", color = ink)
        LinearProgressIndicator({ u.progress }, Modifier.fillMaxWidth().padding(top = 6.dp))
    }
}

@Composable
private fun BatchRow(b: Batch, actions: Actions) = Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) {
        Text("Recherche des paroles : ${b.done} sur ${b.total}", style = MaterialTheme.typography.bodyMedium)
        LinearProgressIndicator({ b.done.toFloat() / b.total.coerceAtLeast(1) }, Modifier.fillMaxWidth().padding(top = 4.dp))
    }
    TextButton(actions::stopBatch) { Text("Arrêter") }
}

/** Montre la ligne chantée : on suit les paroles sans quitter la liste. */
@Composable
private fun MiniPlayer(ui: UiState, position: State<Long>, actions: Actions) {
    val track = ui.current ?: return
    val doc = (ui.lyrics as? LyricsState.Ready)?.doc?.takeIf { it.kind == LyricsKind.SYNCED }
    val line by remember(doc) { derivedStateOf { doc?.lines?.getOrNull(Lrc.activeIndex(doc.lines, position.value, doc.offsetMs))?.text?.ifBlank { null } } }
    val art = rememberArt(track, actions, keep = true)
    val base = (if (ui.look.palette == Palette.COVER) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.secondaryContainer)
    val ground by animateColorAsState(rememberTint(art).takeIf { ui.look.palette == Palette.COVER }?.copy(alpha = .28f)?.compositeOver(base) ?: base, tween(700), label = "fond")
    Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)).padding(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 8.dp)
        .clip(RoundedCornerShape(16.dp)).background(ground).clickable(onClickLabel = "Ouvrir le lecteur") { actions.expand(true) }) {
        Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Crossfade(art, animationSpec = tween(350), label = "pochette") { CoverBox(it, Modifier.size(46.dp), RoundedCornerShape(10.dp)) }
            TwoLines(track.title, line ?: track.artist, Modifier.weight(1f).padding(horizontal = 12.dp))
            IconButton(actions::togglePlay) { Icon(if (ui.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (ui.playing) "Pause" else "Lecture", Modifier.size(30.dp)) }
            IconButton(actions::next) { Icon(Icons.Rounded.SkipNext, "Morceau suivant", Modifier.size(28.dp)) }
        }
        LinearProgressIndicator({ (position.value.toFloat() / track.durationMs.coerceAtLeast(1)).coerceIn(0f, 1f) }, Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(2.dp),
            color = MaterialTheme.colorScheme.onSurface, trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = .14f), gapSize = 0.dp, drawStopIndicator = {})
        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun Nothing(title: String, body: String) = Column(Modifier.padding(horizontal = 20.dp, vertical = 24.dp)) {
    Text(title, style = MaterialTheme.typography.titleMedium)
    if (body.isNotEmpty()) Text(body, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun PermissionNeeded(onAsk: () -> Unit) = Column(Modifier.fillMaxSize().padding(24.dp), Arrangement.Center) {
    Text("Accès à la musique", style = MaterialTheme.typography.headlineSmall)
    Text("Lyrics Together a besoin de cet accès pour lire les morceaux du téléphone. Vos fichiers restent sur l'appareil.",
        Modifier.padding(top = 8.dp, bottom = 20.dp).widthIn(max = 460.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Button(onAsk) { Text("Autoriser") }
}
