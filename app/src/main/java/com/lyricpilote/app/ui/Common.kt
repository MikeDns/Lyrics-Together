package com.lyricpilote.app.ui

import android.graphics.Bitmap
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.scale
import com.lyricpilote.app.data.Track

/** Ce que seule l'activité peut faire. */
class Host(val askPermission: () -> Unit = {}, val linkFolder: () -> Unit = {}, val equalizer: () -> Unit = {}, val share: (Track) -> Unit = {})

@Composable
fun rememberArt(track: Track?, actions: Actions, large: Boolean = false, keep: Boolean = large): Bitmap? {
    var art by remember { mutableStateOf<Pair<Long, Bitmap?>?>(null) }
    LaunchedEffect(track?.id) { art = track?.let { it.id to actions.artwork(it, large) } }
    // En grand, l'ancienne pochette reste jusqu'à l'arrivée de la suivante ; en liste, jamais celle d'un autre.
    return art?.takeIf { keep || it.first == track?.id }?.second
}

@Composable
fun Cover(track: Track?, actions: Actions, size: Dp, round: Boolean = false) =
    CoverBox(rememberArt(track, actions), Modifier.size(size), if (round) CircleShape else RoundedCornerShape((size / 9).coerceAtMost(14.dp)))

@Composable
fun CoverBox(art: Bitmap?, modifier: Modifier, shape: Shape) = BoxWithConstraints(modifier.clip(shape).background(MaterialTheme.colorScheme.surfaceVariant), Alignment.Center) {
    if (art != null) Image(remember(art) { art.asImageBitmap() }, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    else Icon(Icons.Rounded.MusicNote, null, Modifier.size(maxWidth * .42f), tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .6f))
}

/** La couleur qui domine une pochette, ou rien si elle est grise. */
@Composable
fun rememberTint(art: Bitmap?): Color? = remember(art) {
    art ?: return@remember null
    val small = art.scale(12, 12)
    val hsv = FloatArray(3)
    val sums = Array(12) { FloatArray(4) } // par teinte : poids, rouge, vert, bleu
    for (x in 0 until 12) for (y in 0 until 12) {
        val p = small.getPixel(x, y)
        android.graphics.Color.colorToHSV(p, hsv)
        val w = hsv[1] * hsv[2]
        sums[(hsv[0] / 30).toInt().coerceIn(0, 11)].let { it[0] += w; it[1] += w * (p shr 16 and 255); it[2] += w * (p shr 8 and 255); it[3] += w * (p and 255) }
    }
    val best = sums.maxBy { it[0] }
    if (best[0] < 4f) null else Color((best[1] / best[0]).toInt(), (best[2] / best[0]).toInt(), (best[3] / best[0]).toInt())
}

/** Cède sous le doigt, puis reprend sa place. */
@Composable
fun Modifier.yields(source: InteractionSource, to: Float = .95f): Modifier {
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) to else 1f, spring(dampingRatio = .55f, stiffness = 700f), label = "appui")
    return graphicsLayer { scaleX = scale; scaleY = scale }
}

/** Trois barres qui bougent pendant la lecture et se posent en pause. */
@Composable
fun Bars(playing: Boolean, color: Color, modifier: Modifier = Modifier) {
    val beat = if (playing) rememberInfiniteTransition(label = "barres").run {
        listOf(520, 380, 640).mapIndexed { i, ms -> animateFloat(.3f + i * .1f, 1f - i * .08f, infiniteRepeatable(tween(ms, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "barre") }
    } else null
    Canvas(modifier.size(20.dp).padding(2.dp).semantics { contentDescription = if (playing) "En lecture" else "En pause" }) {
        val w = size.width / 4.6f
        for (i in 0..2) {
            val h = size.height * (beat?.get(i)?.value ?: .28f)
            drawRoundRect(color, Offset(i * w * 1.8f, size.height - h), Size(w, h), CornerRadius(w / 2))
        }
    }
}

fun clock(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

fun seconds(ms: Long): String = "%.1f s".format(java.util.Locale.FRANCE, kotlin.math.abs(ms) / 1000.0)

fun songs(n: Int) = if (n < 2) "$n morceau" else "$n morceaux"

/** « 98 morceaux, 5 h 12 » */
fun total(list: List<Track>): String {
    val min = list.sumOf { it.durationMs } / 60_000
    return songs(list.size) + if (list.isEmpty()) "" else if (min >= 60) ", ${min / 60} h %02d".format(min % 60) else ", $min min"
}
