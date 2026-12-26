// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeelite.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.viewmodel.compose.viewModel
import org.freeelite.app.editor.model.EditorToolSheet
import org.freeelite.app.ui.AppScreen
import org.freeelite.app.ui.FreeEliteViewModel
import org.freeelite.app.ui.screens.PresetHubScreen
import org.freeelite.app.ui.screens.StudioEditorScreen
import org.freeelite.app.ui.theme.FreeEliteTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            FreeEliteTheme {
                val vm: FreeEliteViewModel = viewModel()
                val screen by vm.currentScreen.collectAsState()
                val state by vm.uiState.collectAsState()
                val bitmaps by vm.slotBitmaps.collectAsState()

                when (screen) {
                    AppScreen.PRESET_HUB -> PresetHubScreen(
                        library = state.library,
                        effectsSpec = state.effectsSpec,
                        onCreateFromPhotos = { uris -> vm.createProjectFromPickedPhotos(uris) },
                        onUseTemplateWithPhotos = { doc, uris -> vm.fillTemplateWithPickedPhotos(doc, uris) },
                        onOpenEditor = { vm.openInEditor(it) },
                        onCreateBlankProject = { name, w, h, fps, dur ->
                            vm.createNewProject(name, w, h, fps, dur, "#0A0D12")
                        },
                        onImportJson = { raw -> vm.importJsonPreset(raw) },
                    )
                    AppScreen.STUDIO_EDITOR -> {
                        BackHandler {
                            if (state.activeToolSheet != EditorToolSheet.NONE) {
                                vm.setToolSheet(EditorToolSheet.NONE)
                            } else {
                                vm.navigateToHub()
                            }
                        }
                        StudioEditorScreen(
                            state = state,
                            slotBitmaps = bitmaps,
                            viewModel = vm,
                            onBack = { vm.navigateToHub() },
                        )
                    }
                }
            }
        }
    }
}
