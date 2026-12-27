// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeelite.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import org.freeelite.engine.loadEffects
import androidx.compose.ui.graphics.Color

val Background = Color(0xFF0E0F12)
val Surface = Color(0xFF16181D)
val Accent = Color(0xFFC8F250)
val OnAccent = Color(0xFF14180A)
val Muted = Color(0xFF9AA0AC)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val colors = darkColorScheme(
            primary = Accent,
            onPrimary = OnAccent,
            background = Background,
            onBackground = Color.White,
            surface = Surface,
            onSurface = Color.White,
        )
        setContent { MaterialTheme(colorScheme = colors) { App() } }
    }
}

/** Two screens: the project list and the editor. */
@Composable
fun App() {
    val context = LocalContext.current
    val effects = remember { loadEffects(context.assets) }
    val store = remember { Store(context, effects) }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    val project = remember(open) { open?.let { store.load(it) } }
    if (project == null) {
        HomeScreen(store, effects) { open = it }
    } else {
        EditorScreen(project, store, effects) { open = null }
    }
}
