package com.lyricpilote.app.ui

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lyricpilote.app.BuildConfig
import com.lyricpilote.app.core.Candidate
import com.lyricpilote.app.data.LyricsKind
import com.lyricpilote.app.data.Track
import kotlin.math.abs

@Composable
fun SheetContent(sheet: Sheet, ui: UiState, actions: Actions, host: Host, go: (Sheet?) -> Unit, ask: (Ask) -> Unit, adjust: () -> Unit) =
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
        /** Ferme la feuille, puis agit. */
        fun done(action: () -> Unit): () -> Unit = { go(null); action() }
        when (sheet) {
            is Sheet.OfTrack -> {
                val t = sheet.track
                Row(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Cover(t, actions, 48.dp); TwoLines(t.title, t.artist, Modifier.padding(start = 14.dp))
                }
                Choice("Lire ensuite", onClick = done { actions.playNext(t) })
                Choice("Ajouter à la file d'attente", onClick = done { actions.enqueue(t) })
                Choice("Ajouter à une playlist") { go(Sheet.AddTo(t)) }
                if (sheet.playlist != null) Choice("Retirer de cette playlist", onClick = done { actions.removeFromPlaylist(sheet.playlist, t) })
                Choice(if (ui.isFavorite(t)) "Retirer des favoris" else "Ajouter aux favoris", onClick = done { actions.toggleFavorite(t) })
                ui.credits(t).forEach { c -> Choice("Voir ${c.name}", onClick = done { actions.open(Page.Artist(c.key)) }) }
                if (ui.album(t).isNotEmpty()) Choice("Voir l'album", ui.album(t), done { actions.open(ui.albumPage(t)) })
                Choice("Partager", onClick = done { host.share(t) })
                Choice("Détails") { go(Sheet.Info(t)) }
            }
            Sheet.Playing -> ui.current?.let { t ->
                Row(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Cover(t, actions, 52.dp); TwoLines(t.title, t.artist, Modifier.padding(start = 14.dp))
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 8.dp)) {
                    Tile(Icons.AutoMirrored.Rounded.PlaylistAdd, "Playlist", false, Modifier.weight(1f)) { go(Sheet.AddTo(t)) }
                    Tile(Icons.Rounded.Bedtime, "Minuterie", ui.sleep != null, Modifier.weight(1f)) { go(Sheet.SleepTimer) }
                    Tile(Icons.Rounded.Speed, "Vitesse", ui.speed != 1f, Modifier.weight(1f)) { go(Sheet.Speed) }
                    Tile(Icons.Rounded.Equalizer, "Égaliseur", false, Modifier.weight(1f), done(host.equalizer))
                }
                ui.credits(t).forEach { c -> Choice("Voir ${c.name}", onClick = done { actions.open(Page.Artist(c.key)) }) }
                if (ui.album(t).isNotEmpty()) Choice("Voir l'album", ui.album(t), done { actions.open(ui.albumPage(t)) })
                Choice("Partager", onClick = done { host.share(t) })
                Choice("Paroles et calage") { go(Sheet.Lyrics) }
                Choice("Détails du morceau") { go(Sheet.Info(t)) }
            }
            is Sheet.AddTo -> {
                SheetTitle("Ajouter à une playlist")
                ui.lists.playlists.forEach { p -> Choice(p.name, songs(p.keys.size), done { actions.addToPlaylist(p.id, sheet.track) }) }
                Choice("Nouvelle playlist", onClick = done { ask(Ask.NewPlaylist(sheet.track)) })
            }
            is Sheet.Info -> {
                val t = sheet.track
                SheetTitle("Détails")
                listOf("Titre" to t.title, "Artiste" to t.artist, "Album" to ui.album(t), "Durée" to clock(t.durationMs), "Fichier" to t.fileName, "Dossier" to t.folder,
                    "Écoutes" to (ui.lists.plays[t.key] ?: 0).toString()).filter { it.second.isNotBlank() }.forEach { (label, value) ->
                    Row(Modifier.padding(horizontal = 24.dp, vertical = 6.dp)) {
                        Text(label, Modifier.width(88.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(value, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            is Sheet.OfPlaylist -> ui.playlist(sheet.id)?.let { p ->
                SheetTitle(p.name)
                Choice("Renommer", onClick = done { ask(Ask.Rename(p.id, p.name)) })
                Choice("Supprimer la playlist", onClick = done { ask(Ask.Delete(p.id, p.name)) })
            }
            Sheet.Lyrics -> LyricsMenu(ui, actions, ::done, { ask(Ask.Paste) }, adjust)
            Sheet.SortBy -> { SheetTitle("Trier par"); Sort.entries.forEach { s -> Pick(s.label, ui.sort == s, done { actions.setSort(s) }) }
                Spacer(Modifier.height(12.dp)); SheetTitle("Afficher"); Filter.entries.forEach { f -> Pick(f.label, ui.filter == f, done { actions.setFilter(f) }) } }
            Sheet.SleepTimer -> {
                SheetTitle("Minuterie de veille")
                val s = ui.sleep
                if (s != null) Text(if (s.endsAt == null) "La musique s'arrêtera à la fin du morceau." else "La musique s'arrêtera dans ${((s.endsAt - SystemClock.elapsedRealtime()) / 60_000 + 1).coerceAtLeast(1)} min.",
                    Modifier.padding(horizontal = 24.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                listOf(15, 30, 45, 60).forEach { m -> Choice("$m minutes", onClick = done { actions.sleepIn(m) }) }
                Choice("À la fin du morceau", onClick = done(actions::sleepAtEnd))
                if (s != null) Choice("Désactiver", onClick = done { actions.sleepIn(null) })
            }
            Sheet.Speed -> {
                SheetTitle("Vitesse de lecture")
                listOf(.5f, .75f, 1f, 1.25f, 1.5f, 2f).forEach { v ->
                    Pick(if (v == 1f) "Normale" else "× " + v.toString().removeSuffix(".0").replace('.', ','), ui.speed == v, done { actions.setSpeed(v) })
                }
            }
            Sheet.Look -> Appearance(ui, actions)
            Sheet.Settings -> Settings(ui, actions, done(host.linkFolder)) { go(Sheet.Look) }
        }
    }

@Composable
private fun Tile(icon: ImageVector, label: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) =
    Column(modifier.padding(4.dp).clip(RoundedCornerShape(14.dp)).background(if (on) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest)
        .clickable(onClick = onClick).padding(vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null)
        Text(label, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }

@Composable
private fun LyricsMenu(ui: UiState, actions: Actions, done: (() -> Unit) -> () -> Unit, onPaste: () -> Unit, onAdjust: () -> Unit) {
    val doc = (ui.lyrics as? LyricsState.Ready)?.doc
    SheetTitle("Paroles et calage")
    if (doc != null && doc.plain.isNotEmpty()) {
        Part("Elles arrivent trop tôt ou trop tard")
        if (doc.kind == LyricsKind.SYNCED) Choice("Décaler toutes les paroles", "Touchez la ligne que vous entendez, le reste suit", done(onAdjust))
        Choice("Caler ligne par ligne", "Le morceau reprend au début", done(actions::startTiming))
    }
    Part(if (doc != null && doc.plain.isNotEmpty()) "Ce ne sont pas les bonnes" else "Trouver les paroles")
    Choice("Choisir d'autres paroles", onClick = done { actions.searchChoices("${ui.current?.artist} ${ui.current?.title}".trim()) })
    Choice("Coller un texte", onClick = done(onPaste))
    Part("Affichage")
    TextSize(ui, actions)
    if (doc?.kind == LyricsKind.SYNCED && ui.folder != null) {
        Part("Autres applis")
        Choice("Copier dans Samsung Music", "Remplace le fichier .lrc à côté du morceau", done(actions::saveForOtherPlayers))
    }
}

@Composable
private fun Part(text: String) = Text(text, Modifier.padding(start = 24.dp, end = 24.dp, top = 14.dp, bottom = 2.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)

@Composable
private fun TextSize(ui: UiState, actions: Actions) = Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
    Text("Taille du texte", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
    listOf("Petite", "Moyenne", "Grande").forEachIndexed { i, label ->
        TextButton({ actions.setTextSize(i) }, Modifier.selectable(ui.textSize == i) { actions.setTextSize(i) }, contentPadding = PaddingValues(horizontal = 8.dp)) {
            Text(label, color = if (ui.textSize == i) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Settings(ui: UiState, actions: Actions, onLinkFolder: () -> Unit, onLook: () -> Unit) {
    SheetTitle("Réglages")
    Choice("Apparence", "${ui.look.mode.label}, ${ui.look.palette.label.lowercase()}", onLook)
    if (ui.tracks.isNotEmpty()) Text("${ui.synced} morceaux sur ${ui.tracks.size} ont des paroles synchronisées.", Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp),
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (ui.searchable > 0 && ui.batch == null) Choice("Chercher les paroles manquantes", songs(ui.searchable), actions::searchMissing)
    Choice(if (ui.folder == null) "Partager les paroles avec Samsung Music" else "Changer de dossier de musique",
        if (ui.folder == null) "Facultatif. Android demande de choisir le dossier Music une fois." else "Dossier relié : ${ui.folder}", onLinkFolder)
    SwitchRow("Paroles sur l'écran de verrouillage", "La ligne chantée y prend la place de l'artiste.", ui.lockLine, actions::setLockLine)
    SwitchRow("Chercher les paroles automatiquement", "Le titre et l'artiste sont envoyés à lrclib.net. L'audio ne quitte jamais l'appareil.", ui.autoSearch, actions::setAutoSearch)
    SwitchRow("Vérifier les mises à jour", "Demande à GitHub, deux fois par jour au plus.", ui.autoUpdate, actions::setAutoUpdate)
    if (ui.update != null) Choice("Installer la version ${ui.update.version}", "Version actuelle : ${BuildConfig.VERSION_NAME}", actions::installUpdate)
    else Choice("Vérifier maintenant", "Version ${BuildConfig.VERSION_NAME}", actions::checkUpdate)
}

@Composable
private fun Appearance(ui: UiState, actions: Actions) {
    val look = ui.look
    SheetTitle("Apparence")
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp)) {
        Mode.entries.forEachIndexed { i, m ->
            SegmentedButton(look.mode == m, { actions.setLook(look.copy(mode = m)) }, SegmentedButtonDefaults.itemShape(i, Mode.entries.size), icon = {}) { Text(m.label, maxLines = 1) }
        }
    }
    Part("Couleur")
    val cover = rememberTint(rememberArt(ui.current, actions, keep = true))
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).selectableGroup(), maxItemsInEachRow = 5) {
        Palette.entries.forEach { p -> Swatch(p, look.palette == p, cover, Modifier.weight(1f)) { actions.setLook(look.copy(palette = p)) } }
    }
    if (look.palette == Palette.COVER) Text("L'appli prend la couleur du morceau en cours.", Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    SwitchRow("Noir complet", "En mode sombre, le fond devient tout à fait noir.", look.black) { actions.setLook(look.copy(black = it)) }
}

@Composable
private fun Swatch(p: Palette, on: Boolean, cover: Color?, modifier: Modifier, onClick: () -> Unit) =
    Column(modifier.selectable(on, role = Role.RadioButton, onClick = onClick).padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        val seed = p.seed ?: cover.takeIf { p == Palette.COVER }
        val fill = if (seed != null) remember(seed) { Tones(seed).of(60f, 43f) } else MaterialTheme.colorScheme.surfaceContainerHighest
        val corner by animateDpAsState(if (on) 14.dp else 24.dp, spring(dampingRatio = .55f, stiffness = 500f), label = "pastille")
        Box(Modifier.size(48.dp).background(fill, RoundedCornerShape(corner)), Alignment.Center) {
            val icon = when { on -> Icons.Rounded.Check; p == Palette.COVER -> Icons.Rounded.Album; p == Palette.PHONE -> Icons.Rounded.PhoneAndroid; else -> null }
            if (icon != null) Icon(icon, null, tint = if (seed != null) Color.White else MaterialTheme.colorScheme.onSurface)
        }
        Text(p.label, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
    }

@Composable
private fun SwitchRow(title: String, detail: String, on: Boolean, onChange: (Boolean) -> Unit) =
    Row(Modifier.fillMaxWidth().toggleable(on, onValueChange = onChange).padding(horizontal = 24.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(on, null)
    }

@Composable
fun ChoicesSheet(ui: UiState, choices: Choices, actions: Actions) = Column(Modifier.imePadding()) {
    var text by rememberSaveable(ui.current?.id) { mutableStateOf(choices.query) }
    SheetTitle("Choisir d'autres paroles")
    OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().padding(horizontal = 24.dp), singleLine = true, shape = RoundedCornerShape(10.dp),
        label = { Text("Artiste et titre") }, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { if (text.isNotBlank()) actions.searchChoices(text.trim()) }))
    when {
        choices.loading -> LinearProgressIndicator(Modifier.fillMaxWidth().padding(24.dp))
        choices.failed -> Text("Pas de réponse du service. Vérifiez la connexion, puis relancez depuis le clavier.", Modifier.padding(24.dp))
        choices.results.isEmpty() -> Text("Aucun résultat. Essayez avec moins de mots.", Modifier.padding(24.dp))
        else -> LazyColumn(contentPadding = PaddingValues(vertical = 12.dp)) { items(choices.results, key = { it.id }) { Result(it, ui.current, actions) } }
    }
}

@Composable
private fun Result(c: Candidate, track: Track?, actions: Actions) {
    val gap = c.durationMs - (track?.durationMs ?: 0)
    val sync = if (c.synced != null) "Synchronisées" else "Texte seul"
    val length = if (abs(gap) < 1000) "même durée" else "${seconds(gap)} de ${if (gap > 0) "plus" else "moins"} que votre fichier"
    Choice(c.title, "${c.artist}\n$sync, $length") { actions.pick(c) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AskDialog(ask: Ask, actions: Actions, close: () -> Unit) {
    if (ask is Ask.Delete) {
        AlertDialog(close, title = { Text("Supprimer « ${ask.name} » ?") }, text = { Text("Les morceaux restent sur le téléphone.") },
            confirmButton = { TextButton({ actions.deletePlaylist(ask.id); close() }) { Text("Supprimer") } }, dismissButton = { TextButton(close) { Text("Annuler") } })
        return
    }
    var text by rememberSaveable { mutableStateOf((ask as? Ask.Rename)?.name.orEmpty()) }
    val paste = ask == Ask.Paste
    ModalBottomSheet(close, sheetState = rememberModalBottomSheetState(true)) {
        SheetTitle(when (ask) { is Ask.Rename -> "Renommer la playlist"; Ask.Paste -> "Coller des paroles"; else -> "Nouvelle playlist" })
        Column(Modifier.padding(horizontal = 24.dp).imePadding()) {
            OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().then(if (paste) Modifier.heightIn(min = 160.dp, max = 320.dp) else Modifier), singleLine = !paste,
                label = { Text(if (paste) "Une ligne chantée par ligne" else "Nom") })
            Button({
                when (ask) { is Ask.Rename -> actions.renamePlaylist(ask.id, text); is Ask.NewPlaylist -> actions.createPlaylist(text, ask.first); else -> actions.paste(text) }
                close()
            }, Modifier.align(Alignment.End).padding(vertical = 16.dp), enabled = text.isNotBlank()) { Text(if (paste) "Utiliser ces paroles" else "Enregistrer") }
        }
    }
}

@Composable
private fun SheetTitle(text: String) = Text(text, Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp), style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)

@Composable
private fun Choice(title: String, detail: String = "", onClick: () -> Unit) = Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 12.dp)) {
    Text(title, style = MaterialTheme.typography.bodyLarge)
    if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Pick(label: String, on: Boolean, onClick: () -> Unit) = Row(Modifier.fillMaxWidth().selectable(on, onClick = onClick).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
    RadioButton(on, null, Modifier.padding(12.dp)); Text(label, style = MaterialTheme.typography.bodyLarge)
}
