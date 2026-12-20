package app.taxicom.commandos.ui.layout

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/** Material 3 window-size compact/medium cap. Same idea as the iOS readable content guide. */
val ReadableMaxWidth = 640.dp

/**
 * Status bar, display cutout, gesture or 3-button bar.
 * Screens inside a Scaffold already get these from the scaffold padding.
 */
@Composable
fun Modifier.safeScreenPadding(): Modifier = safeDrawingPadding()

/**
 * Bottom spacer so a scrolling form can move its last controls above the keyboard.
 * Apply inside [androidx.compose.foundation.verticalScroll], not outside it:
 * an outside inset leaves a dead zone that does not scroll.
 * Compose's own ime inset stays 0 on this edge-to-edge window; the root view
 * still reports the real IME height.
 */
@Composable
fun Modifier.imeOverlapPadding(): Modifier = padding(bottom = keyboardOverlap())

@Composable
private fun keyboardOverlap(): Dp {
    val view = LocalView.current
    val density = LocalDensity.current
    var imePx by remember { mutableIntStateOf(0) }
    LaunchedEffect(view) {
        while (isActive) {
            val next = ViewCompat.getRootWindowInsets(view)
                ?.getInsets(WindowInsetsCompat.Type.ime())
                ?.bottom ?: 0
            if (next != imePx) imePx = next
            delay(32)
        }
    }
    val navPx = WindowInsets.navigationBars.getBottom(density)
    return with(density) { (imePx - navPx).coerceAtLeast(0).toDp() }
}

/** Full width on a phone; centered measure on a tablet or in landscape. */
fun Modifier.readableWidth(): Modifier =
    widthIn(max = ReadableMaxWidth).fillMaxHeight().fillMaxWidth()
