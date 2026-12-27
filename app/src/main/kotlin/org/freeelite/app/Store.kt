// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeelite.app

import android.content.Context
import org.freeelite.model.EffectSpec
import org.freeelite.model.ParseResult
import org.freeelite.model.Preset
import org.freeelite.model.PresetParser
import org.freeelite.model.toJson
import org.json.JSONObject
import java.io.File

/** A file the user picked. durationMs is 0 for photos. */
data class Media(val uri: String, val video: Boolean, val durationMs: Int)

/** A project is a preset plus the files that fill its slots. */
data class Project(val id: String, val preset: Preset, val media: Map<String, Media>)

/** One JSON file per project in app storage. */
class Store(context: Context, effects: Map<String, EffectSpec>) {
    private val folder = File(context.filesDir, "projects").apply { mkdirs() }
    private val parser = PresetParser(effects, allowEmpty = true)

    fun list(): List<Project> =
        folder.listFiles { f -> f.name.endsWith(".json") }.orEmpty()
            .sortedByDescending { it.lastModified() }
            .mapNotNull { load(it.name.removeSuffix(".json")) }

    fun load(id: String): Project? = runCatching {
        val root = JSONObject(File(folder, "$id.json").readText())
        val preset = (parser.parse(root.getString("preset")) as ParseResult.Ok).preset
        val media = root.getJSONObject("media")
        Project(
            id,
            preset,
            media.keys().asSequence().associateWith {
                val m = media.getJSONObject(it)
                Media(m.getString("uri"), m.getBoolean("video"), m.getInt("durationMs"))
            },
        )
    }.getOrNull()

    fun save(project: Project) {
        val media = JSONObject()
        project.media.forEach { (slot, m) ->
            media.put(slot, JSONObject().put("uri", m.uri).put("video", m.video).put("durationMs", m.durationMs))
        }
        val text = JSONObject().put("preset", project.preset.toJson()).put("media", media).toString()
        // write beside and rename, so a crash cannot leave half a project
        val temp = File(folder, "${project.id}.tmp")
        temp.writeText(text)
        temp.renameTo(File(folder, "${project.id}.json"))
    }

    fun delete(id: String) {
        File(folder, "$id.json").delete()
    }

    fun newId() = "p" + System.currentTimeMillis()
}
