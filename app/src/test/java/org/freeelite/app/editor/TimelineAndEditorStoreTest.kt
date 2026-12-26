// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeelite.app.editor

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import org.freeelite.app.editor.math.EasingPresets
import org.freeelite.app.editor.model.GraphMode
import org.freeelite.app.editor.model.KeyBeatRef
import org.freeelite.app.editor.model.PresetCatalog
import org.freeelite.app.editor.model.PresetJsonCodec
import org.freeelite.app.editor.model.PropertyChannel
import org.freeelite.app.editor.state.EditorStateStore
import org.freeelite.app.editor.state.TimelineEngine
import org.freeelite.app.editor.state.TimelineViewport
import org.freeelite.model.Ease
import org.freeelite.model.Fit
import org.freeelite.model.ParseResult
import org.freeelite.model.PresetParser
import org.freeelite.model.Property

class TimelineAndEditorStoreTest {

    private fun createStore(): EditorStateStore {
        val effects = PresetCatalog.defaultEffectsMap()
        val docs = PresetCatalog.builtInPresetTemplates.mapNotNull { (id, raw) ->
            PresetCatalog.parsePresetDocument(id, raw, effects, isBuiltIn = true).first
        }
        return EditorStateStore(docs, effects)
    }

    @Test
    fun builtInPresetsRoundTripCleanlyThroughPresetParser() {
        val effects = PresetCatalog.defaultEffectsMap()
        val parser = PresetParser(effects)
        for ((id, raw) in PresetCatalog.builtInPresetTemplates) {
            val (doc, errors) = PresetCatalog.parsePresetDocument(id, raw, effects, isBuiltIn = true)
            assertTrue(errors.isEmpty(), "$id failed initial parse: $errors")
            val serialized = PresetJsonCodec.serialize(doc!!.preset, doc.beatLinks)
            val reparsed = assertIs<ParseResult.Ok>(parser.parse(serialized), "$id failed round-trip parse")
            assertEquals(doc.preset.name, reparsed.preset.name)
            assertEquals(doc.preset.layers.size, reparsed.preset.layers.size)
        }
        // Verify beat link extraction on 3-photo-beat-zoom (layer l2 key at beat 1)
        val firstDoc = PresetCatalog.parsePresetDocument(
            "three_photo_beat_zoom",
            PresetCatalog.builtInPresetTemplates.first().second,
            effects,
        ).first!!
        assertEquals(1, firstDoc.beatLinks[KeyBeatRef("l2", PropertyChannel.TransformScale.id, 0)])
    }

    @Test
    fun dragTransactionRecordsSingleUndoAndCancelRollsBack() {
        val store = createStore()
        val originalKeys = store.state.selectedKeys

        store.beginDragTransaction()
        store.dragSelectedKeyframe(0, 120.0, 1.45, 1000f, 400f, 0f)
        store.dragSelectedKeyframe(0, 180.0, 1.65, 1000f, 400f, 0f)
        store.commitDragTransaction()

        assertTrue(store.state.canUndo)
        assertEquals(180, store.state.selectedKeys[0].timeMs)
        assertEquals(1.65, store.state.selectedKeys[0].value, 1e-4)

        // One single undo must restore the pre-drag state completely
        store.undo()
        assertEquals(originalKeys, store.state.selectedKeys)
        assertFalse(store.state.canUndo)
        assertTrue(store.state.canRedo)

        store.redo()
        assertEquals(180, store.state.selectedKeys[0].timeMs)

        // Cancelled drag transaction must restore immediately
        store.beginDragTransaction()
        store.dragSelectedKeyframe(0, 250.0, 2.0, 1000f, 400f, 0f)
        assertEquals(250, store.state.selectedKeys[0].timeMs)
        store.cancelDragTransaction()
        assertEquals(180, store.state.selectedKeys[0].timeMs)
    }

    @Test
    fun curveAndLayerOperationsProduceValidPreset() {
        val store = createStore()
        store.applyEaseChip(EasingPresets.easyEase.ease)
        assertEquals(EasingPresets.easyEase.ease, store.state.selectedKeys[0].ease)

        store.toggleGraphMode()
        assertEquals(GraphMode.SPEED, store.state.graphMode)
        store.toggleGraphMode()
        assertEquals(GraphMode.VALUE, store.state.graphMode)

        store.setPlayheadMs(300)
        store.addOrToggleKeyframeAtPlayhead()
        assertEquals(3, store.state.selectedKeys.size)

        store.selectChannel(PropertyChannel.TransformRotation)
        store.applyEaseChip(Ease.Hold)
        assertIs<Property.Animated>(store.state.selectedProperty)

        store.addNewLayer()
        assertEquals(4, store.state.preset.layers.size)
        store.setLayerFit(Fit.CONTAIN)
        assertEquals(Fit.CONTAIN, store.state.selectedLayer.fit)

        store.addEffectToSelectedLayer("exposure@1")
        assertEquals(1, store.state.selectedLayer.effects.size)

        store.generateBpmBeats(120)
        assertTrue(store.state.preset.audio!!.beatsMs.isNotEmpty())
        assertTrue(store.state.validationErrors.isEmpty(), "Validation errors: ${store.state.validationErrors}")
    }

    @Test
    fun timelineViewportZoomPreservesAnchorTimeAndTicksScale() {
        val vp = TimelineViewport(scrollTimeMs = 0.0, pixelsPerMs = 0.1)
        val anchorPx = 200f
        val anchorTimeBefore = vp.pxToTime(anchorPx)
        val zoomed = vp.zoomAt(anchorPx, zoomFactor = 2.0f)
        val anchorTimeAfter = zoomed.pxToTime(anchorPx)
        assertEquals(anchorTimeBefore, anchorTimeAfter, 1e-6)

        val ticksZoomedOut = TimelineEngine.computeRulerTicks(0.0, 10_000.0, 0.05)
        val ticksZoomedIn = TimelineEngine.computeRulerTicks(0.0, 2_000.0, 0.5)
        assertTrue(ticksZoomedOut.isNotEmpty())
        assertTrue(ticksZoomedIn.size >= ticksZoomedOut.count { it.timeMs <= 2000 })
    }

    @Test
    fun multiPhotoProjectAppendSplitAndMotionPresetsWorkCleanly() {
        val store = createStore()
        val initialSlots = store.createProjectFromPhotos("p_multi", "Holiday Reel", photoCount = 5)
        assertEquals(listOf("photo1", "photo2", "photo3", "photo4", "photo5"), initialSlots)
        assertEquals(5, store.state.preset.layers.size)
        assertEquals(10_000, store.state.preset.canvas.durationMs)
        assertTrue(store.state.validationErrors.isEmpty(), "Initial multi-photo invalid: ${store.state.validationErrors}")

        val appendedSlots = store.appendPhotoLayers(3)
        assertEquals(listOf("photo6", "photo7", "photo8"), appendedSlots)
        assertEquals(8, store.state.preset.layers.size)
        assertEquals(16_000, store.state.preset.canvas.durationMs)
        assertEquals(10_000, store.state.preset.layers[5].startMs)
        assertEquals(16_000, store.state.preset.layers[7].endMs)

        // Split clip 0 (0..2000) at 1000ms
        store.selectLayer(0)
        store.setPlayheadMs(1000)
        store.splitSelectedLayerAtPlayhead()
        assertEquals(9, store.state.preset.layers.size)
        assertEquals(0, store.state.preset.layers[0].startMs)
        assertEquals(1000, store.state.preset.layers[0].endMs)
        assertEquals(1000, store.state.preset.layers[1].startMs)
        assertEquals(2000, store.state.preset.layers[1].endMs)

        // Apply CapCut/Alight Motion one-tap preset & preview drag/scale
        store.applyMotionPreset("pop_bounce")
        assertIs<Property.Animated>(store.state.selectedLayer.scale)
        assertIs<Property.Animated>(store.state.selectedLayer.opacity)

        store.setSelectedLayerDuration(3500)
        assertEquals(4500, store.state.selectedLayer.endMs)

        store.moveSelectedLayerOnCanvas(45.0, -30.0)
        store.scaleSelectedLayerOnCanvas(1.1)
        assertTrue(store.state.validationErrors.isEmpty(), "Post-edit validation errors: ${store.state.validationErrors}")
    }
}
