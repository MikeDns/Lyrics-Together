package com.lyricpilote.app.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.lyricpilote.app.data.Track

sealed interface Sheet {
    data class OfTrack(val track: Track, val playlist: Long? = null) : Sheet
    data class AddTo(val track: Track) : Sheet
    data class Info(val track: Track) : Sheet
    data class OfPlaylist(val id: Long) : Sheet
    /** Les trois points du lecteur. */
    data object Playing : Sheet
    data object Lyrics : Sheet
    data object SortBy : Sheet
    data object SleepTimer : Sheet
    data object Speed : Sheet
    data object NewVersion : Sheet
    /** Retrouver les paroles en écoutant : ce morceau, ou tous si null. */
    data class Listen(val track: Track?) : Sheet
}

/** Boîte de saisie : nouvelle playlist, nouveau nom, ou paroles à coller. */
sealed interface Ask {
    data class NewPlaylist(val first: Track?) : Ask
    data class Rename(val id: Long, val name: String) : Ask
    data class Delete(val id: Long, val name: String) : Ask
    data object Paste : Ask
    data object Report : Ask
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun App(ui: UiState, position: State<Long>, actions: Actions, host: Host) {
    var sheet by remember { mutableStateOf<Sheet?>(null) }
    var ask by remember { mutableStateOf<Ask?>(null) }
    var adjusting by remember(ui.current?.id) { mutableStateOf(false) }
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(ui.message) { ui.message?.let { snack.showSnackbar(it); actions.messageShown() } }

    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        // Tablette ou pliant ouvert en largeur : la liste et le lecteur tiennent côte à côte.
        val both = maxWidth >= 840.dp && maxHeight >= 480.dp && ui.current != null
        val open = ui.expanded && ui.current != null && !both
        // Une nouvelle version se propose d'elle-même, sans couper le lecteur ni un autre menu.
        LaunchedEffect(ui.offer, sheet == null, open) { if (ui.offer && sheet == null && !open) { sheet = Sheet.NewVersion; actions.offerShown() } }
        StatusBarIcons(light = open)
        BackHandler(ui.page != null && !open) { actions.open(null) }
        if (both) Row(Modifier.fillMaxSize()) {
            LibraryScreen(ui, position, actions, host, { sheet = it }, { ask = it }, Modifier.weight(1f).fillMaxHeight(), docked = true)
            Box(Modifier.weight(1f).fillMaxHeight().safeDrawingPadding().padding(top = 8.dp, end = 16.dp, bottom = 16.dp).clip(RoundedCornerShape(16.dp))) {
                PlayerScreen(ui, position, actions, { sheet = it }, Modifier.fillMaxSize(), true, adjusting) { adjusting = it }
            }
        } else {
        LibraryScreen(ui, position, actions, host, { sheet = it }, { ask = it }, if (open) Modifier.fillMaxSize().clearAndSetSemantics {} else Modifier.fillMaxSize())
        var pull by remember { mutableFloatStateOf(0f) }
        LaunchedEffect(open) { if (open) pull = 0f }
        val height = constraints.maxHeight
        AnimatedVisibility(open, enter = slideInVertically(spring(dampingRatio = .9f, stiffness = 380f)) { it }, exit = slideOutVertically(tween(260)) { it }) {
            // Le lecteur suit le doigt ; lâché assez bas, ou d'un geste vif, il se range.
            PlayerScreen(ui, position, actions, { sheet = it }, Modifier.fillMaxSize().graphicsLayer {
                translationY = pull
                if (pull > 0f) { shape = RoundedCornerShape(28.dp); clip = true }
            }.draggable(rememberDraggableState { pull = (pull + it).coerceAtLeast(0f) }, Orientation.Vertical, onDragStopped = { speed ->
                if (pull > height * .22f || speed > 2200f && pull > 0f) actions.expand(false)
                else animate(pull, 0f, animationSpec = spring(dampingRatio = .8f, stiffness = 500f)) { v, _ -> pull = v }
            }), false, adjusting) { adjusting = it }
        }
        }
        SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(bottom = 72.dp))
    }
    sheet?.let { s -> ModalBottomSheet({ sheet = null }, sheetState = rememberModalBottomSheetState(true)) { SheetContent(s, ui, actions, host, { sheet = it }, { ask = it }) { adjusting = true } } }
    ui.choices?.let { c -> ModalBottomSheet(actions::closeChoices, sheetState = rememberModalBottomSheetState(true)) { ChoicesSheet(ui, c, actions) } }
    ask?.let { AskDialog(it, actions) { ask = null } }
}

/** Le lecteur est toujours sombre : l'heure et la batterie y passent en blanc. */
@Composable
private fun StatusBarIcons(light: Boolean) {
    val view = LocalView.current
    val dark = LocalDark.current
    LaunchedEffect(light, dark) {
        val window = (view.context as? Activity)?.window ?: return@LaunchedEffect
        WindowCompat.getInsetsController(window, view).run { isAppearanceLightStatusBars = !light && !dark; isAppearanceLightNavigationBars = !light && !dark }
    }
}
