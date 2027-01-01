package com.lyricpilote.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lyricpilote.app.BuildConfig
import com.lyricpilote.app.listen.Step

@Composable
fun SettingsPage(ui: UiState, actions: Actions, host: Host, onSheet: (Sheet) -> Unit, onAsk: (Ask) -> Unit) = Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally,
) {
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 20.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton({ actions.open(null) }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Retour") }
        Text("Réglages", Modifier.padding(start = 4.dp), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
    }
    Column(Modifier.widthIn(max = 640.dp).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        ui.update?.let { UpdateCard(it) { onSheet(Sheet.NewVersion) } }
        Look(ui, actions)
        Panel("Paroles") {
            Coverage(ui, actions)
            if (ui.canListen) Listen(ui, actions) { onSheet(Sheet.Listen(null)) }
            Line(Icons.Rounded.TextFields, "Taille du texte", trailing = { TextSizes(ui.textSize, actions::setTextSize) })
            Toggle(Icons.Rounded.Lock, "Sur l'écran de verrouillage", "La ligne chantée, à la place de l'artiste", ui.lockLine, actions::setLockLine)
            Toggle(Icons.Rounded.TravelExplore, "Recherche automatique", "Seuls le titre et l'artiste sont envoyés, à lrclib.net", ui.autoSearch, actions::setAutoSearch)
            Toggle(Icons.Rounded.Share, "Partager avec d'autres lecteurs", ui.folder?.let { "Paroles rangées à côté des morceaux, dans $it" } ?: "Samsung Music, Musicolet et ceux qui lisent les fichiers .lrc", ui.folder != null) {
                if (it) host.linkFolder() else actions.stopSharing()
            }
        }
        Panel("Appli") {
            Line(Icons.Rounded.Refresh, "Chercher une mise à jour", "Version ${BuildConfig.VERSION_NAME}", actions::checkUpdate)
            Toggle(Icons.Rounded.NewReleases, "Me proposer les nouvelles versions", "À l'ouverture de l'appli", ui.autoUpdate, actions::setAutoUpdate)
            Toggle(Icons.Rounded.Science, "Recevoir les versions d'essai", "Plus tôt, mais avec parfois des défauts. Sinon, seulement les stables", ui.trials, actions::setTrials)
            Line(Icons.Rounded.BugReport, "Signaler un problème", if (ui.crashed) "L'appli s'est fermée toute seule la dernière fois" else "Vous relisez tout avant d'envoyer", { onAsk(Ask.Report) })
        }
    }
}

@Composable
private fun Panel(title: String, content: @Composable ColumnScope.() -> Unit) = Column {
    Text(title, Modifier.padding(start = 20.dp, bottom = 8.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(vertical = 6.dp), content = content)
}

@Composable
private fun Line(icon: ImageVector, title: String, detail: String? = null, onClick: (() -> Unit)? = null, trailing: @Composable (() -> Unit)? = null) =
    Body(icon, title, detail, if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier, trailing)

@Composable
private fun Toggle(icon: ImageVector, title: String, detail: String, on: Boolean, onChange: (Boolean) -> Unit) =
    Body(icon, title, detail, Modifier.toggleable(on, role = Role.Switch, onValueChange = onChange)) { Switch(on, null) }

@Composable
private fun Body(icon: ImageVector, title: String, detail: String?, modifier: Modifier, trailing: @Composable (() -> Unit)?) =
    Row(modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        trailing?.invoke()
    }

/** Trois A de plus en plus grands : le choix se voit sans se lire. */
@Composable
fun TextSizes(size: Int, onPick: (Int) -> Unit) = Row(Modifier.selectableGroup()) {
    listOf("Petite" to 15.sp, "Moyenne" to 20.sp, "Grande" to 26.sp).forEachIndexed { i, (name, s) ->
        val ground by animateColorAsState(if (size == i) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent, label = "taille")
        Box(Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(ground).selectable(size == i, role = Role.RadioButton) { onPick(i) }.semantics { contentDescription = name }, Alignment.Center) {
            Text("A", fontSize = s, fontWeight = FontWeight.SemiBold, color = if (size == i) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Où en est la bibliothèque, et de quoi la compléter. */
@Composable
private fun Coverage(ui: UiState, actions: Actions) {
    if (ui.tracks.isEmpty()) return
    val part by animateFloatAsState(ui.synced.toFloat() / ui.tracks.size, spring(stiffness = 120f), label = "part")
    Column(Modifier.padding(start = 20.dp, end = 12.dp, top = 10.dp, bottom = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text("${ui.synced} sur ${ui.tracks.size}", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("morceaux ont leurs paroles calées", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (ui.batch != null) TextButton(actions::stopBatch) { Text("Arrêter") }
            else if (ui.searchable > 0) FilledTonalButton(actions::searchMissing) { Text("Compléter") }
        }
        LinearProgressIndicator({ part }, Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 6.dp, end = 8.dp).height(8.dp), gapSize = 0.dp, drawStopIndicator = {})
        ui.batch?.let { Text("Recherche en cours : ${it.done} sur ${it.total}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
private fun Listen(ui: UiState, actions: Actions, onOpen: () -> Unit) {
    val l = ui.listening
    val n = ui.toHear.size
    if (l == null) Line(Icons.Rounded.Hearing, "Retrouver en écoutant", if (n == 0) "Même si le nom du fichier est faux" else if (n == 1) "1 morceau pourrait y gagner ses paroles" else "$n morceaux pourraient y gagner leurs paroles", onOpen)
    else Column(Modifier.padding(start = 20.dp, end = 12.dp, top = 6.dp, bottom = 10.dp)) { ListeningRow(l, actions, onOpen) }
    if (ui.model != null) Toggle(Icons.Rounded.Autorenew, "Écouter sans demander", "Quand la recherche par le titre ne trouve rien", ui.autoListen, actions::setAutoListen)
}

@Composable
fun ListeningBar(l: com.lyricpilote.app.listen.Listening, modifier: Modifier) =
    if (l.measured) LinearProgressIndicator({ l.progress.coerceIn(0f, 1f) }, modifier) else LinearProgressIndicator(modifier)

/** L'écoute en cours, ici et en haut de la bibliothèque. */
@Composable
fun ListeningRow(l: com.lyricpilote.app.listen.Listening, actions: Actions, onOpen: () -> Unit, modifier: Modifier = Modifier) = Row(modifier.fillMaxWidth().clickable(onClickLabel = "Voir les étapes", onClick = onOpen), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) {
        Text(l.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(l.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        ListeningBar(l, Modifier.fillMaxWidth().padding(top = 4.dp))
    }
    TextButton(actions::stopListening) { Text("Arrêter") }
}

@Composable
private fun Look(ui: UiState, actions: Actions) = Panel("Apparence") {
    val look = ui.look
    val cover = rememberTint(rememberArt(ui.current, actions, keep = true))
    val seed = look.palette.seed ?: cover.takeIf { look.palette == Palette.COVER } ?: MaterialTheme.colorScheme.primary
    val light = remember(seed) { schemeOf(seed, false, false) }
    val dark = remember(seed, look.black) { schemeOf(seed, true, look.black) }
    // L'appli en miniature, dans ses vraies couleurs.
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).selectableGroup()) {
        Mode.entries.forEach { m ->
            val on = look.mode == m
            Column(Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).selectable(on, role = Role.RadioButton) { actions.setLook(look.copy(mode = m)) }.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                val edge by animateDpAsState(if (on) 3.dp else 1.dp, label = "contour")
                val ink by animateColorAsState(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, label = "contour")
                Canvas(Modifier.widthIn(max = 104.dp).fillMaxWidth().aspectRatio(.72f).border(edge, ink, RoundedCornerShape(16.dp)).padding(edge).clip(RoundedCornerShape(14.dp))) {
                    mini(if (m == Mode.DARK) dark else light)
                    if (m == Mode.SYSTEM) clipPath(Path().apply { moveTo(size.width, 0f); lineTo(size.width, size.height); lineTo(0f, size.height); close() }) { mini(dark) }
                }
                Text(m.label, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false, overflow = TextOverflow.Visible, color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp).selectableGroup()) {
        Palette.entries.forEach { p -> Swatch(p, look.palette == p, cover) { actions.setLook(look.copy(palette = p)) } }
    }
    AnimatedVisibility(look.mode != Mode.LIGHT) { Toggle(Icons.Rounded.DarkMode, "Noir complet", "Fond tout à fait noir en mode sombre", look.black) { actions.setLook(look.copy(black = it)) } }
}

private fun DrawScope.mini(c: ColorScheme) {
    val u = size.width / 20
    fun block(color: Color, x: Float, y: Float, w: Float, h: Float, r: Float = h / 2) = drawRoundRect(color, Offset(x * u, y * u), Size(w * u, h * u), CornerRadius(r * u))
    drawRect(c.surface)
    drawRect(Brush.verticalGradient(listOf(c.primary.copy(alpha = .28f), Color.Transparent), endY = size.height * .4f))
    block(c.onSurface, 2f, 3f, 9f, 1.6f)
    for (i in 0..2) {
        val y = 7f + i * 4.3f
        block(if (i == 0) c.primary else c.surfaceVariant, 2f, y, 3f, 3f, .8f)
        block(if (i == 0) c.primary else c.onSurface.copy(alpha = .7f), 6.2f, y + .4f, 8f - i, .9f)
        block(c.onSurfaceVariant.copy(alpha = .5f), 6.2f, y + 1.9f, 5.5f + i, .7f)
    }
    val foot = size.height / u - 5.4f
    block(c.secondaryContainer, 1f, foot, 18f, 4.4f, 1.4f)
    block(c.primary, 15f, foot + 1.1f, 2.2f, 2.2f)
}

@Composable
private fun Swatch(p: Palette, on: Boolean, cover: Color?, onClick: () -> Unit) =
    Column(Modifier.widthIn(min = 68.dp).clip(RoundedCornerShape(16.dp)).selectable(on, role = Role.RadioButton, onClick = onClick).padding(vertical = 8.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        val seed = p.seed ?: cover.takeIf { p == Palette.COVER }
        val fill = if (seed != null) remember(seed) { Tones(seed).of(60f, 43f) } else MaterialTheme.colorScheme.surfaceContainerHighest
        val corner by animateDpAsState(if (on) 14.dp else 24.dp, spring(dampingRatio = .55f, stiffness = 500f), label = "pastille")
        Box(Modifier.size(48.dp).background(fill, RoundedCornerShape(corner)), Alignment.Center) {
            val icon = when { on -> Icons.Rounded.Check; p == Palette.COVER -> Icons.Rounded.Album; p == Palette.PHONE -> Icons.Rounded.PhoneAndroid; else -> null }
            if (icon != null) Icon(icon, null, tint = if (seed != null) Color.White else MaterialTheme.colorScheme.onSurface)
        }
        Text(p.label, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelMedium, maxLines = 1, color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
    }

@Composable
private fun UpdateCard(u: Update, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.primary).clickable(onClick = onClick).padding(20.dp), verticalAlignment = Alignment.CenterVertically,
) {
    val ink = MaterialTheme.colorScheme.onPrimary
    Icon(Icons.Rounded.SystemUpdate, null, tint = ink)
    Text(if (u.progress == null) if (u.trial) "Version d'essai ${u.version} disponible" else "Version ${u.version} disponible" else "Téléchargement de la version ${u.version}", Modifier.weight(1f).padding(horizontal = 16.dp), ink, style = MaterialTheme.typography.titleMedium)
    Icon(Icons.Rounded.ChevronRight, null, tint = ink)
}

/** Proposée à l'ouverture : ce qui change, puis un seul geste. */
@Composable
fun NewVersion(u: Update, actions: Actions, close: () -> Unit) = Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
    Text(if (u.trial) "Essayer la version ${u.version} ?" else "La version ${u.version} est là", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
    Text("Vous avez la ${BuildConfig.VERSION_NAME}. Vos listes et vos réglages restent en place.", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (u.trial) Text("C'est une version d'essai : elle peut avoir des défauts, et vous ne pourrez pas revenir à l'ancienne sans désinstaller l'appli.", Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodyMedium)
    Spacer(Modifier.height(16.dp))
    u.news.forEach { n ->
        Row(Modifier.padding(vertical = 5.dp)) {
            Icon(Icons.Rounded.Check, null, Modifier.padding(top = 2.dp).size(20.dp), tint = MaterialTheme.colorScheme.primary)
            Text(n, Modifier.padding(start = 14.dp), style = MaterialTheme.typography.bodyLarge)
        }
    }
    Spacer(Modifier.height(16.dp))
    if (u.progress == null) {
        Button(actions::installUpdate, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(if (u.size > 0) "Installer, %.1f Mo".format(java.util.Locale.FRANCE, u.size / 1e6) else "Installer") }
        TextButton({ actions.laterUpdate(); close() }, Modifier.fillMaxWidth().padding(top = 4.dp)) { Text(if (u.trial) "Garder ma version" else "Plus tard") }
    } else {
        Text("Téléchargement : ${(u.progress * 100).toInt()} %", style = MaterialTheme.typography.bodyLarge)
        LinearProgressIndicator({ u.progress }, Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 20.dp).height(8.dp))
    }
}
