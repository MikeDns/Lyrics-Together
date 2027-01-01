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
import com.lyricpilote.app.listen.Model
import com.lyricpilote.app.listen.Step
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
                if (ui.canListen && t in ui.toHear) Choice("Retrouver les paroles en écoutant") { go(Sheet.Listen(t)) }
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
            Sheet.Lyrics -> LyricsMenu(ui, actions, ::done, { ask(Ask.Paste) }, adjust) { go(Sheet.Listen(ui.current)) }
            is Sheet.Listen -> ListenSheet(sheet.track, ui, actions, ::done)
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
            Sheet.NewVersion -> ui.update?.let { NewVersion(it, actions) { go(null) } }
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
private fun LyricsMenu(ui: UiState, actions: Actions, done: (() -> Unit) -> () -> Unit, onPaste: () -> Unit, onAdjust: () -> Unit, onListen: () -> Unit) {
    val doc = (ui.lyrics as? LyricsState.Ready)?.doc
    SheetTitle("Paroles et calage")
    if (doc != null && doc.plain.isNotEmpty()) {
        Part("Elles arrivent trop tôt ou trop tard")
        if (doc.kind == LyricsKind.SYNCED) Choice("Décaler toutes les paroles", "Touchez la ligne que vous entendez, le reste suit", done(onAdjust))
        Choice("Caler ligne par ligne", "Le morceau reprend au début", done(actions::startTiming))
    }
    Part(if (doc != null && doc.plain.isNotEmpty()) "Ce ne sont pas les bonnes" else "Trouver les paroles")
    if (doc != null && doc.about.isNotEmpty()) Text("Reconnu à l'écoute : ${doc.about.replace("\n", " ; ")}", Modifier.padding(horizontal = 24.dp, vertical = 6.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (ui.canListen) Choice("Retrouver en écoutant", "Le téléphone écoute le morceau et cale les paroles sur la voix", onListen)
    Choice("Choisir d'autres paroles", onClick = done { actions.searchChoices("${ui.current?.artist} ${ui.current?.title}".trim()) })
    Choice("Coller un texte", onClick = done(onPaste))
    Part("Affichage")
    TextSize(ui, actions)
    if (doc?.kind == LyricsKind.SYNCED && ui.folder != null) {
        Part("Fichier")
        Choice("Enregistrer en fichier .lrc", "À côté du morceau, lisible par d'autres lecteurs", done(actions::saveForOtherPlayers))
    }
}

/** Ce que fait l'écoute, ce qu'elle coûte, puis un seul bouton. */
@Composable
private fun ListenSheet(track: Track?, ui: UiState, actions: Actions, done: (() -> Unit) -> () -> Unit) {
    var choice by rememberSaveable { mutableStateOf(ui.received.maxByOrNull { it.value }?.key ?: ui.suited) }
    // Lancée d'ici ou déjà en cours à l'ouverture : la feuille reste et montre la suite, jusqu'au résultat.
    var follow by rememberSaveable { mutableStateOf(ui.listening != null) }
    if (follow) { ListenSteps(track, ui, actions, done) { follow = false }; return }
    SheetTitle(if (track == null) "Retrouver les paroles en écoutant" else "Écouter « ${track.title} »")
    Column(Modifier.padding(horizontal = 24.dp)) {
        Text("Le téléphone écoute le chant, cherche la chanson d'après son refrain, puis cale les paroles sur la voix. Si elle reste inconnue, il écrit ce qu'il a entendu : des mots peuvent alors être faux.", style = MaterialTheme.typography.bodyLarge)
        Text("Le son ne quitte pas le téléphone. Quelques mots du refrain sont envoyés à lrclib.net.", Modifier.padding(top = 10.dp, bottom = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (ui.model == null) Column(Modifier.selectableGroup()) {
        Part("À télécharger une seule fois")
        Model.entries.forEach { m -> Pick("${m.label}, ${m.size / 1_000_000} Mo" + (ui.received[m]?.let { ", dont ${it / 1_000_000} déjà reçus" } ?: "") + if (m == ui.suited) ", conseillé ici" else "", choice == m) { choice = m } }
    } else Text("Modèle ${ui.model.label} installé dans l'appli, ${ui.model.size / 1_000_000} Mo. Il n'y a plus rien à télécharger.", Modifier.padding(horizontal = 24.dp, vertical = 4.dp), style = MaterialTheme.typography.bodyMedium)
    val n = ui.toHear.size
    val what = if (track != null) "Écouter ce morceau" else if (n == 1) "Écouter 1 morceau" else "Écouter $n morceaux"
    Button({ actions.listen(track, ui.model ?: choice); follow = true }, Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp).heightIn(min = 52.dp), enabled = track != null || n > 0) {
        Text(if (ui.model != null) what else if (ui.received[choice] != null) "Reprendre et écouter" else "Télécharger et écouter")
    }
    if (track == null) Text("Comptez une à quelques minutes par morceau. Cela continue écran éteint et s'arrête si la batterie faiblit.", Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (track == null && ui.model != null) Choice("Supprimer le modèle", "Libère ${ui.model.size / 1_000_000} Mo ; les paroles trouvées restent", done(actions::deleteModel))
}

/** Les trois étapes, puis le résultat. */
@Composable
private fun ListenSteps(track: Track?, ui: UiState, actions: Actions, done: (() -> Unit) -> () -> Unit, again: () -> Unit) {
    val l = ui.listening
    val end = ui.outcome
    val wide = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp).heightIn(min = 52.dp)
    // Une étape déjà franchie reste cochée, même si le modèle était là avant.
    val now = when { l != null -> l.step.ordinal; end != null -> Step.entries.size; else -> if (ui.model == null) 0 else 1 }
    if (l == null && end != null) {
        SheetTitle(end.title)
        Text(end.detail, Modifier.padding(start = 24.dp, end = 24.dp, bottom = 16.dp), style = MaterialTheme.typography.bodyLarge)
        if (end.retry) Button(again, wide) { Text("Relancer") }
        else Button(done { if (track != null && track.key == ui.current?.key) actions.expand(true) }, wide) { Text("Terminé") }
        return
    }
    SheetTitle(l?.takeIf { it.step != Step.DOWNLOAD }?.track?.let { "Écoute de ${it.title}" } ?: "Préparation de l'écoute")
    listOf("Télécharger le modèle", "Écouter le morceau", "Trouver et caler les paroles").forEachIndexed { i, label ->
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 10.dp)) {
            val ink = if (i <= now) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
            Icon(when { i < now -> Icons.Rounded.CheckCircle; i == now -> Icons.Rounded.RadioButtonChecked; else -> Icons.Rounded.RadioButtonUnchecked },
                when { i < now -> "Fait"; i == now -> "En cours"; else -> "À venir" }, tint = ink)
            Column(Modifier.padding(start = 16.dp).weight(1f)) {
                Text(label, style = MaterialTheme.typography.bodyLarge, color = if (i <= now) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                if (i == now) {
                    Text(l?.detail ?: "Démarrage", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (l != null) ListeningBar(l, Modifier.fillMaxWidth().padding(top = 8.dp)) else LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
                }
            }
        }
    }
    Text("Tout s'enchaîne sans vous. Vous pouvez fermer cette fenêtre, changer d'appli ou éteindre l'écran : l'avancement reste en haut du lecteur et dans les notifications.",
        Modifier.padding(horizontal = 24.dp, vertical = 10.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (l != null && track != null && l.track?.key != track.key && track in ui.toHear) {
        var added by rememberSaveable { mutableStateOf(false) }
        FilledTonalButton({ actions.listen(track, ui.model ?: ui.suited); added = true }, wide, enabled = !added) { Text(if (added) "Ajouté à la suite" else "Écouter aussi ${track.title}", maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
    Button(done {}, wide) { Text("Continuer en arrière-plan") }
    TextButton(done(actions::stopListening), wide) { Text("Arrêter") }
}

@Composable
private fun Part(text: String) = Text(text, Modifier.padding(start = 24.dp, end = 24.dp, top = 14.dp, bottom = 2.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)

@Composable
private fun TextSize(ui: UiState, actions: Actions) = Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
    Text("Taille du texte", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
    TextSizes(ui.textSize, actions::setTextSize)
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
    val paste = ask == Ask.Paste || ask == Ask.Report
    ModalBottomSheet(close, sheetState = rememberModalBottomSheetState(true)) {
        SheetTitle(when (ask) { is Ask.Rename -> "Renommer la playlist"; Ask.Paste -> "Coller des paroles"; Ask.Report -> "Signaler un problème"; else -> "Nouvelle playlist" })
        Column(Modifier.padding(horizontal = 24.dp).imePadding()) {
            OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().then(if (paste) Modifier.heightIn(min = 160.dp, max = 320.dp) else Modifier), singleLine = !paste,
                label = { Text(if (ask == Ask.Report) "Ce qui s'est passé" else if (paste) "Une ligne chantée par ligne" else "Nom") })
            if (ask == Ask.Report) Text("Le modèle du téléphone, la version de l'appli et le dernier plantage sont ajoutés. Vous choisissez ensuite par où l'envoyer.", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button({
                when (ask) { is Ask.Rename -> actions.renamePlaylist(ask.id, text); is Ask.NewPlaylist -> actions.createPlaylist(text, ask.first); Ask.Report -> actions.report(text); else -> actions.paste(text) }
                close()
            }, Modifier.align(Alignment.End).padding(vertical = 16.dp), enabled = text.isNotBlank()) { Text(if (ask == Ask.Report) "Envoyer" else if (paste) "Utiliser ces paroles" else "Enregistrer") }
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
