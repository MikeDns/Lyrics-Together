package com.lyricpilote.app.ui

import android.graphics.Bitmap
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.ui.draw.shadow
import kotlin.math.abs
import kotlinx.coroutines.launch
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.zIndex
import androidx.core.graphics.scale
import androidx.media3.common.Player
import com.lyricpilote.app.core.Lrc
import com.lyricpilote.app.data.LyricsDoc
import com.lyricpilote.app.data.LyricsKind
import com.lyricpilote.app.data.LyricsSource
import kotlinx.coroutines.delay

private val Soft = Color.White.copy(alpha = .75f)
private val Dim = Color.White.copy(alpha = .55f)

/** La teinte de la pochette, assez claire pour se lire sur le fond sombre du lecteur. */
private val LocalAccent = compositionLocalOf { Color.White }

@Composable
private fun rememberAccent(art: Bitmap?): Color {
    val tint = rememberTint(art)
    return animateColorAsState(remember(tint) { tint?.let { Tones(it).of(26f, 90f) } ?: Color.White }, tween(700), label = "accent").value
}

enum class Pane { ART, LYRICS, QUEUE }

@Composable
fun PlayerScreen(ui: UiState, position: State<Long>, actions: Actions, onSheet: (Sheet) -> Unit, modifier: Modifier = Modifier, docked: Boolean = false, adjusting: Boolean = false, onAdjust: (Boolean) -> Unit = {}) {
    val track = ui.current ?: return
    val art = rememberArt(track, actions, large = true)
    var chosen by rememberSaveable { mutableStateOf(Pane.ART) }
    // Le lecteur recouvre la liste : il retient les appuis dans le vide.
    BoxWithConstraints(modifier.background(Color(0xFF1A1B1D)).pointerInput(Unit) {}) {
        Backdrop(art)
        // Téléphone couché : pas la place pour la pochette, on garde les paroles et une barre fine.
        val low = maxHeight < 480.dp
        val pane = when { ui.timing != null || adjusting -> Pane.LYRICS; low && chosen == Pane.ART -> Pane.LYRICS; else -> chosen }
        BackHandler(!docked || ui.timing != null || adjusting) { if (ui.timing != null) actions.cancelTiming() else if (adjusting) onAdjust(false) else if (pane != Pane.ART && !low) chosen = Pane.ART else actions.expand(false) }
        KeepScreenOn(pane == Pane.LYRICS && ui.playing)
        CompositionLocalProvider(LocalContentColor provides Color.White, LocalAccent provides rememberAccent(art)) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing), horizontalAlignment = Alignment.CenterHorizontally) {
                TopBar(ui, pane, docked, actions, onSheet)
                // Visible quel que soit le volet : on sait toujours où en est l'écoute.
                ui.listening?.let { l ->
                    Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().clickable(onClickLabel = "Voir les étapes") { onSheet(Sheet.Listen(track)) }.padding(horizontal = 24.dp, vertical = 6.dp)) {
                        Text(l.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (!low) Text(l.detail, color = Soft, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val bar = Modifier.fillMaxWidth().padding(top = 6.dp)
                        if (l.measured) LinearProgressIndicator({ l.progress.coerceIn(0f, 1f) }, bar, LocalAccent.current, Color.White.copy(alpha = .2f), drawStopIndicator = {})
                        else LinearProgressIndicator(bar, LocalAccent.current, Color.White.copy(alpha = .2f))
                    }
                }
                val area = Modifier.weight(1f).widthIn(max = 640.dp).fillMaxWidth()
                AnimatedContent(pane, area, transitionSpec = {
                    (fadeIn(tween(260, 60)) + scaleIn(tween(320), .94f)) togetherWith (fadeOut(tween(140)) + scaleOut(tween(200), .97f))
                }, label = "volet") { shown ->
                    when (shown) {
                        Pane.ART -> ArtPane(ui, art, position, actions, Modifier.fillMaxSize()) { chosen = Pane.LYRICS }
                        Pane.LYRICS -> LyricsArea(ui, position, actions, Modifier.fillMaxSize(), adjusting, onAdjust) { onSheet(Sheet.Listen(track)) }
                        Pane.QUEUE -> QueuePane(ui, actions, Modifier.fillMaxSize())
                    }
                }
                Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(horizontal = 12.dp)) {
                    if (low) Row(verticalAlignment = Alignment.CenterVertically) {
                        Transport(ui, actions, small = true)
                        Seek(ui, position, actions, Modifier.weight(1f))
                        PaneButtons(pane) { chosen = it; onAdjust(false) }
                    } else {
                        AnimatedVisibility(pane == Pane.ART) { TitleRow(ui, actions) }
                        Seek(ui, position, actions)
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                            Toggle(Icons.Rounded.Shuffle, if (ui.shuffle) "Lecture aléatoire activée" else "Lecture aléatoire désactivée", ui.shuffle, actions::toggleShuffle)
                            Transport(ui, actions, small = false)
                            Toggle(if (ui.repeat == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                                when (ui.repeat) { Player.REPEAT_MODE_ONE -> "Répéter ce morceau"; Player.REPEAT_MODE_ALL -> "Répéter la liste"; else -> "Répétition désactivée" },
                                ui.repeat != Player.REPEAT_MODE_OFF, actions::cycleRepeat)
                        }
                        Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp), Arrangement.SpaceBetween) {
                            PaneButtons(pane) { chosen = it; onAdjust(false) }
                        }
                    }
                }
            }
        }
    }
}

/** La pochette, réduite à quelques points puis étirée, donne le fond ; le voile garde le texte lisible. */
@Composable
private fun Backdrop(art: Bitmap?) {
    val vivid = remember { ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(1.6f) }) }
    Crossfade(art, animationSpec = tween(900), label = "fond") { shown ->
        if (shown != null) Image(remember(shown) { shown.scale(6, 6).asImageBitmap() }, null, Modifier.fillMaxSize().then(if (Build.VERSION.SDK_INT >= 31) Modifier.blur(64.dp) else Modifier), contentScale = ContentScale.FillBounds, colorFilter = vivid, filterQuality = FilterQuality.High)
    }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .42f), Color.Black.copy(alpha = .7f)))))
}

@Composable
private fun KeepScreenOn(on: Boolean) {
    val view = LocalView.current
    DisposableEffect(on) { view.keepScreenOn = on; onDispose { view.keepScreenOn = false } }
}

@Composable
private fun TopBar(ui: UiState, pane: Pane, docked: Boolean, actions: Actions, onSheet: (Sheet) -> Unit) = Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
    val track = ui.current ?: return@Row
    if (!docked) IconButton({ actions.expand(false) }) { Icon(Icons.Rounded.KeyboardArrowDown, "Revenir à la liste", Modifier.size(30.dp)) }
    Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
        if (pane != Pane.ART) {
            Text(track.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(track.artist, color = Soft, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    IconButton({ onSheet(Sheet.Playing) }) { Icon(Icons.Rounded.MoreVert, "Options du morceau") }
}

@Composable
private fun ArtPane(ui: UiState, art: Bitmap?, position: State<Long>, actions: Actions, modifier: Modifier, onLyrics: () -> Unit) = Column(modifier.padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(vertical = 12.dp), Alignment.Center) {
        // Une miniature YouTube garde sa largeur d'origine, une pochette carrée reste carrée.
        val ratio = art?.let { (it.width.toFloat() / it.height).coerceIn(1f, 1.78f) } ?: 1f
        val width = minOf(maxWidth, maxHeight * ratio)
        // En pause, la pochette recule d'un pas. Glissée de côté, elle change de morceau.
        val near by animateFloatAsState(if (ui.playing) 1f else .9f, spring(dampingRatio = .6f, stiffness = 260f), label = "pochette")
        var slide by remember { mutableFloatStateOf(0f) }
        val far = with(LocalDensity.current) { width.toPx() }
        val shape = RoundedCornerShape(20.dp)
        Box(Modifier.size(width, width / ratio).graphicsLayer {
            scaleX = near; scaleY = near
            translationX = slide; rotationZ = slide / far * 5f; alpha = 1f - (abs(slide) / far).coerceAtMost(1f) * .6f
        }.draggable(rememberDraggableState { slide += it }, Orientation.Horizontal, onDragStopped = { speed ->
            if (abs(slide) > far * .28f || abs(speed) > 1800f && slide * speed > 0f) {
                val way = if (slide < 0f) -1f else 1f
                animate(slide, way * far * 1.2f, animationSpec = tween(140)) { v, _ -> slide = v }
                if (way < 0f) actions.next() else actions.previous()
                slide = -way * far * .5f
            }
            animate(slide, 0f, animationSpec = spring(dampingRatio = .75f, stiffness = 320f)) { v, _ -> slide = v }
        }).shadow(if (art == null) 0.dp else 28.dp, shape).clip(shape).background(Color.White.copy(alpha = .08f)), Alignment.Center) {
            Crossfade(art, animationSpec = tween(420), label = "image") { shown ->
                Box(Modifier.fillMaxSize(), Alignment.Center) {
                    if (shown != null) Image(remember(shown) { shown.asImageBitmap() }, "Pochette", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    else Icon(Icons.Rounded.MusicNote, null, Modifier.size(width * .3f), tint = Dim)
                }
            }
        }
    }
    val doc = (ui.lyrics as? LyricsState.Ready)?.doc
    val lines = doc?.lines.orEmpty()
    val at by remember(doc) { derivedStateOf { if (doc == null) -1 else Lrc.activeIndex(lines, position.value, doc.offsetMs) } }
    // Hauteur fixe, à la mesure du texte : la pochette ne bouge pas quand une ligne est longue ou vide.
    Column(Modifier.fillMaxWidth().height(with(LocalDensity.current) { 68.sp.toDp() }).clickable(onClickLabel = "Voir les paroles", onClick = onLyrics), Arrangement.Center, Alignment.CenterHorizontally) {
        if (lines.isNotEmpty()) {
            Text(lines.getOrNull(at)?.text?.ifBlank { "♪" } ?: "♪", style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(lines.getOrNull(at + 1)?.text.orEmpty(), Modifier.padding(top = 4.dp), color = Dim, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        } else Text(if (ui.hearsCurrent && doc?.kind != LyricsKind.PLAIN) "Les paroles arrivent" else when (doc?.kind) {
            LyricsKind.PLAIN -> "Lire les paroles"
            LyricsKind.INSTRUMENTAL -> "Morceau instrumental"
            LyricsKind.NOT_FOUND -> "Paroles introuvables"
            else -> if (ui.lyrics == LyricsState.Loading) "" else "Chercher les paroles"
        }, color = Soft, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun TitleRow(ui: UiState, actions: Actions) = Row(Modifier.fillMaxWidth().padding(start = 12.dp, top = 4.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
    val track = ui.current ?: return@Row
    val loved = ui.isFavorite(track)
    Column(Modifier.weight(1f)) {
        Text(track.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(track.artist.ifEmpty { "Artiste inconnu" }, color = Soft, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    val beat = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    IconButton({
        actions.toggleFavorite(track)
        if (!loved) scope.launch { beat.animateTo(1.4f, tween(110)); beat.animateTo(1f, spring(dampingRatio = .35f, stiffness = 420f)) }
    }) {
        Icon(if (loved) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, if (loved) "Retirer des favoris" else "Ajouter aux favoris",
            Modifier.graphicsLayer { scaleX = beat.value; scaleY = beat.value }, tint = if (loved) LocalAccent.current else Color.White)
    }
}

@Composable
private fun PaneButtons(pane: Pane, onPick: (Pane) -> Unit) {
    Toggle(Icons.Rounded.Lyrics, "Paroles", pane == Pane.LYRICS) { onPick(if (pane == Pane.LYRICS) Pane.ART else Pane.LYRICS) }
    Toggle(Icons.AutoMirrored.Rounded.QueueMusic, "File d'attente", pane == Pane.QUEUE) { onPick(if (pane == Pane.QUEUE) Pane.ART else Pane.QUEUE) }
}

@Composable
private fun QueuePane(ui: UiState, actions: Actions, modifier: Modifier) {
    val order = remember(ui.queue) { ui.queue.toMutableStateList() }
    val list = rememberLazyListState((ui.queue.indexOfFirst { it.track.id == ui.current?.id } - 1).coerceAtLeast(0))
    var held by remember { mutableStateOf<String?>(null) }
    var dy by remember { mutableFloatStateOf(0f) }
    val row = with(LocalDensity.current) { 60.dp.toPx() }
    LazyColumn(modifier, list) {
        items(order, key = { it.key }) { item ->
            val now = item.index == ui.queueIndex
            Row(
                Modifier.fillMaxWidth().height(60.dp).zIndex(if (held == item.key) 1f else 0f).graphicsLayer { translationY = if (held == item.key) dy else 0f }
                    .background(if (held == item.key) Color(0xFF35373A) else Color.Transparent).clickable(onClickLabel = "Écouter") { actions.jumpTo(item.index) }.padding(start = 24.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (now) { Bars(ui.playing, LocalAccent.current); Spacer(Modifier.width(12.dp)) }
                Column(Modifier.weight(1f)) {
                    Text(item.track.title, fontWeight = if (now) FontWeight.SemiBold else FontWeight.Normal, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(item.track.artist, color = Soft, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (!now) IconButton({ actions.removeFromQueue(item.index) }) { Icon(Icons.Rounded.Close, "Retirer ${item.track.title} de la file", Modifier.size(20.dp), tint = Soft) }
                // En aléatoire, l'ordre appartient au lecteur : rien à déplacer.
                if (!ui.shuffle) Box(Modifier.size(48.dp).pointerInput(item.key, order) {
                    detectDragGestures({ held = item.key; dy = 0f }, {
                        val to = order.indexOfFirst { it.key == held }
                        held = null
                        if (to >= 0 && to != item.index) actions.moveInQueue(item.index, to)
                    }, { held = null }) { change, amount ->
                        change.consume(); dy += amount.y
                        val from = order.indexOfFirst { it.key == held }
                        if (dy > row / 2 && from in 0 until order.lastIndex) { order.add(from + 1, order.removeAt(from)); dy -= row }
                        else if (dy < -row / 2 && from > 0) { order.add(from - 1, order.removeAt(from)); dy += row }
                    }
                }, Alignment.Center) { Icon(Icons.Rounded.DragHandle, "Déplacer ${item.track.title}", tint = Soft) }
            }
        }
    }
}

@Composable
private fun LyricsArea(ui: UiState, position: State<Long>, actions: Actions, modifier: Modifier, adjusting: Boolean, onAdjust: (Boolean) -> Unit, onListen: () -> Unit) {
    val size = listOf(21.sp, 27.sp, 34.sp)[ui.textSize.coerceIn(0, 2)]
    val timing = ui.timing
    if (timing != null) { TimingArea(timing, actions, size, modifier); return }
    val doc = (ui.lyrics as? LyricsState.Ready)?.doc
    if (ui.hearsCurrent && (doc == null || doc.kind == LyricsKind.NOT_FOUND)) {
        Notice("Les paroles arrivent", "Elles s'afficheront ici dès que le téléphone aura fini d'écouter le morceau. Vous pouvez continuer à utiliser l'appli ou éteindre l'écran.", modifier) { Plain("Voir les étapes", onListen) }; return
    }
    when (val s = ui.lyrics) {
        LyricsState.Loading -> Notice("Recherche des paroles…", null, modifier)
        LyricsState.Offline -> Notice("Pas de réponse du service de paroles", "Vérifiez la connexion, puis relancez la recherche.", modifier) { Plain("Chercher à nouveau", actions::searchAgain) }
        LyricsState.NotSearched -> Notice("Pas encore de paroles", null, modifier) { Plain("Chercher les paroles", actions::searchAgain) }
        is LyricsState.Ready -> when (s.doc.kind) {
            LyricsKind.SYNCED -> Synced(s.doc, position, actions, size, modifier, adjusting, onAdjust)
            LyricsKind.PLAIN -> PlainText(s.doc, actions, size, modifier)
            LyricsKind.INSTRUMENTAL -> Notice("Morceau instrumental", "Il n'y a pas de paroles à suivre.", modifier)
            LyricsKind.NOT_FOUND -> Notice("Paroles introuvables", if (s.doc.source == LyricsSource.HEARD) "L'écoute n'a pas distingué de voix. Essayez avec un autre titre, ou collez le texte." else "Le nom du fichier ne suffit pas toujours. Essayez un autre titre, ou collez le texte depuis les options des paroles.", modifier) {
                if (ui.canListen && s.doc.source != LyricsSource.HEARD) Button(onListen, Modifier.padding(bottom = 4.dp), colors = ButtonDefaults.buttonColors(LocalAccent.current, Color(0xFF17181A))) { Text("Écouter le morceau") }
                Plain("Chercher autrement") { actions.searchChoices("${ui.current?.artist} ${ui.current?.title}".trim()) }
            }
        }
    }
}

@Composable
private fun Synced(doc: LyricsDoc, position: State<Long>, actions: Actions, textSize: TextUnit, modifier: Modifier, adjusting: Boolean, onAdjust: (Boolean) -> Unit) = Column(modifier) {
    val list = rememberLazyListState()
    val lines = doc.lines
    val active by remember(doc) { derivedStateOf { Lrc.activeIndex(lines, position.value, doc.offsetMs) } }
    val dragged by list.interactionSource.collectIsDraggedAsState()
    var follow by remember { mutableStateOf(true) }
    LaunchedEffect(dragged, list.isScrollInProgress) {
        if (dragged) follow = false
        else if (!follow && !list.isScrollInProgress) { delay(3500); follow = true }
    }
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        val anchor = maxHeight * .32f
        val px = with(LocalDensity.current) { anchor.roundToPx() }
        var placed by remember(lines) { mutableStateOf(false) }
        LaunchedEffect(active, follow, px, lines) {
            if (!follow) return@LaunchedEffect
            val target = active.coerceAtLeast(0)
            // Le premier placement est immédiat ; ensuite le défilement accompagne le chant.
            if (placed) list.animateScrollToItem(target) else list.scrollToItem(target)
            placed = true
        }
        LazyColumn(state = list, contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = anchor, bottom = maxHeight * .6f), modifier = Modifier.fillMaxSize().fadingEdges()) {
            itemsIndexed(lines) { i, line ->
                val now = i == active
                val tint by animateColorAsState(if (now) Color.White else Dim, label = "ligne")
                // La ligne chantée s'avance, les autres restent en retrait.
                val size by animateFloatAsState(if (now) 1f else .93f, spring(dampingRatio = .75f, stiffness = 300f), label = "taille")
                Text(
                    line.text.ifBlank { "♪" }, color = tint, style = lyricStyle(textSize),
                    modifier = Modifier.fillMaxWidth().graphicsLayer { scaleX = size; scaleY = size; transformOrigin = TransformOrigin(0f, .5f) }.semantics { selected = now }
                        .clickable(remember { MutableInteractionSource() }, null, onClickLabel = if (adjusting) "Cette ligne commence maintenant" else "Aller à cette ligne") {
                            follow = true
                            // En réglage, toucher la ligne qu'on entend la fait commencer à cet instant.
                            if (adjusting) actions.shift(position.value - line.timeMs - doc.offsetMs - REACTION_MS) else actions.seek(line.timeMs + doc.offsetMs)
                        }
                        .padding(vertical = 8.dp),
                )
            }
        }
    }
    if (adjusting) ShiftBar(doc, actions) { if (doc.toCheck) actions.confirmTiming(); onAdjust(false) }
    else if (doc.toCheck) TextButton({ onAdjust(true) }, Modifier.align(Alignment.CenterHorizontally)) { Text(if (doc.source == LyricsSource.HEARD && doc.about.isEmpty()) "Transcrit à l'écoute, des mots peuvent être faux" else "Paroles décalées ? Régler", color = Soft) }
}

private fun Modifier.fadingEdges() = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    drawRect(Brush.verticalGradient(0f to Color.Transparent, .08f to Color.Black, .88f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
}

private fun lyricStyle(size: TextUnit) = TextStyle(fontWeight = FontWeight.Bold, fontSize = size, lineHeight = size * 1.28f)

/** Temps de réaction entre la voix et le doigt. */
private const val REACTION_MS = 200L

/** N'apparaît que si on la demande, depuis « Paroles et calage ». */
@Composable
private fun ShiftBar(doc: LyricsDoc, actions: Actions, onDone: () -> Unit) = Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = .12f)).padding(top = 14.dp, start = 4.dp, end = 4.dp)) {
    Text("Touchez la ligne que vous entendez.", Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.titleMedium)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton({ actions.shift(-250) }) { Icon(Icons.Rounded.Remove, "Avancer les paroles d'un quart de seconde") }
        Text("%+.2f s".format(java.util.Locale.FRANCE, doc.offsetMs / 1000.0), Modifier.widthIn(min = 64.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
        IconButton({ actions.shift(250) }) { Icon(Icons.Rounded.Add, "Retarder les paroles d'un quart de seconde") }
        Spacer(Modifier.weight(1f))
        if (doc.offsetMs != 0L) Plain("Annuler", onClick = actions::resetShift)
        Plain("Terminé", onClick = onDone)
    }
}

@Composable
private fun PlainText(doc: LyricsDoc, actions: Actions, size: TextUnit, modifier: Modifier) = Column(modifier) {
    LazyColumn(Modifier.weight(1f).fillMaxWidth().fadingEdges(), contentPadding = PaddingValues(horizontal = 24.dp, vertical = 24.dp)) {
        itemsIndexed(doc.plain) { _, l -> Text(l, Modifier.padding(vertical = 4.dp), style = lyricStyle(size * .85f).copy(fontWeight = FontWeight.Normal)) }
    }
    Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Ces paroles ne suivent pas la musique.", Modifier.weight(1f), color = Soft, style = MaterialTheme.typography.bodyMedium)
        Plain("Les caler", onClick = actions::startTiming)
    }
}

@Composable
private fun TimingArea(t: Timing, actions: Actions, size: TextUnit, modifier: Modifier) = Column(modifier.padding(horizontal = 24.dp)) {
    val next = t.times.size
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(if (t.done) "Toutes les lignes sont calées" else "Ligne ${next + 1} sur ${t.lines.size}", Modifier.weight(1f), color = Soft, style = MaterialTheme.typography.bodyMedium)
        Plain("Abandonner", onClick = actions::cancelTiming)
    }
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), Arrangement.Center) {
        if (next > 0) Text(t.lines[next - 1], color = Dim, style = MaterialTheme.typography.titleLarge)
        if (!t.done) {
            Text(t.lines[next], Modifier.padding(vertical = 14.dp).semantics { liveRegion = LiveRegionMode.Polite }, style = lyricStyle(size))
            t.lines.getOrNull(next + 1)?.let { Text(it, color = Dim, style = MaterialTheme.typography.titleLarge) }
        }
    }
    Button(if (t.done) actions::finishTiming else actions::markLine, Modifier.fillMaxWidth().heightIn(min = 64.dp), shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(Color.White, Color(0xFF17181A))) {
        Text(if (t.done) "Enregistrer le calage" else "Touchez quand cette ligne commence", style = MaterialTheme.typography.titleMedium)
    }
    Plain("Reprendre la ligne précédente", Modifier.align(Alignment.CenterHorizontally), next > 0, actions::undoLine)
}

@Composable
private fun Notice(title: String, body: String?, modifier: Modifier, action: @Composable () -> Unit = {}) =
    Column(modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        if (body != null) Text(body, Modifier.padding(top = 8.dp).widthIn(max = 420.dp), color = Soft, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.height(12.dp)); action()
    }

@Composable
private fun Plain(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) =
    TextButton(onClick, modifier, enabled, colors = ButtonDefaults.textButtonColors(contentColor = Color.White, disabledContentColor = Color.White.copy(alpha = .4f))) { Text(text, maxLines = 1) }

@Composable
private fun Plain(text: String, onClick: () -> Unit) = Plain(text, Modifier, true, onClick)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Seek(ui: UiState, position: State<Long>, actions: Actions, modifier: Modifier = Modifier) = Column(modifier.fillMaxWidth()) {
    val total = (ui.current?.durationMs ?: 1).coerceAtLeast(1)
    var held by remember { mutableStateOf<Float?>(null) }
    val accent = LocalAccent.current
    val grip by animateFloatAsState(if (held != null) 1.6f else 1f, spring(dampingRatio = .6f, stiffness = 600f), label = "curseur")
    val shown = held ?: position.value.coerceIn(0, total).toFloat()
    val colors = SliderDefaults.colors(activeTrackColor = LocalAccent.current, inactiveTrackColor = Color.White.copy(alpha = .28f))
    Slider(
        shown, { held = it }, Modifier.fillMaxWidth().padding(horizontal = 12.dp).height(28.dp)
            .semantics { contentDescription = "Position dans le morceau"; stateDescription = "${clock(shown.toLong())} sur ${clock(total)}" },
        valueRange = 0f..total.toFloat(), onValueChangeFinished = { held?.let { actions.seek(it.toLong()) }; held = null },
        thumb = { Box(Modifier.size(12.dp).graphicsLayer { scaleX = grip; scaleY = grip }.background(accent, CircleShape)) },
        track = { SliderDefaults.Track(it, Modifier.height(3.dp), colors = colors, thumbTrackGapSize = 0.dp, drawStopIndicator = null) },
    )
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        Text(clock(shown.toLong()), Modifier.weight(1f), color = Soft, style = MaterialTheme.typography.bodySmall)
        Text(clock(total), color = Soft, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun Transport(ui: UiState, actions: Actions, small: Boolean) {
    IconButton(actions::previous, Modifier.size(if (small) 44.dp else 56.dp)) { Icon(Icons.Rounded.SkipPrevious, "Morceau précédent", Modifier.size(if (small) 28.dp else 40.dp)) }
    // Rond à l'arrêt, plus carré pendant la lecture.
    val corner by animateDpAsState(if (ui.playing) 24.dp else 36.dp, spring(dampingRatio = .6f, stiffness = 400f), label = "bouton")
    val touch = remember { MutableInteractionSource() }
    IconButton(actions::togglePlay, Modifier.yields(touch, .9f).size(if (small) 48.dp else 72.dp).then(if (small) Modifier else Modifier.background(LocalAccent.current, RoundedCornerShape(corner))), interactionSource = touch) {
        AnimatedContent(ui.playing, transitionSpec = { (scaleIn(tween(180), .6f) + fadeIn(tween(180))) togetherWith (scaleOut(tween(120), .6f) + fadeOut(tween(120))) }, label = "lecture") { on ->
            Icon(if (on) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (on) "Pause" else "Lecture", Modifier.size(if (small) 36.dp else 42.dp), tint = if (small) Color.White else Color(0xFF17181A))
        }
    }
    IconButton(actions::next, Modifier.size(if (small) 44.dp else 56.dp)) { Icon(Icons.Rounded.SkipNext, "Morceau suivant", Modifier.size(if (small) 28.dp else 40.dp)) }
}

/** Allumé : blanc plein avec un point dessous, pour ne pas compter sur la seule nuance. */
@Composable
private fun Toggle(icon: ImageVector, label: String, on: Boolean, onClick: () -> Unit) = IconButton(onClick, Modifier.semantics { selected = on }) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, label, tint = if (on) LocalAccent.current else Color.White.copy(alpha = .65f))
        Box(Modifier.padding(top = 2.dp).size(4.dp).background(if (on) LocalAccent.current else Color.Transparent, CircleShape))
    }
}
