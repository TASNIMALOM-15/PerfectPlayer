package dev.anilbeesetti.nextplayer.settings.backup

import android.content.Context
import dev.anilbeesetti.nextplayer.core.data.repository.PlaylistRepository
import dev.anilbeesetti.nextplayer.core.model.PlaylistType
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import org.koin.core.context.GlobalContext

/** Playlists, bookmarks and the button layout, stored beside the settings in the same file. */
internal object LibraryBackup {
    private val stores = listOf("player_bookmarks", "player_buttons", "player_frames")

    suspend fun addTo(context: Context, settingsJson: String): String {
        val root = JSONObject(settingsJson)
        stores.forEach { name ->
            val values = JSONObject()
            context.getSharedPreferences(name, Context.MODE_PRIVATE).all.forEach { (key, value) ->
                values.put(key, if (value is Set<*>) JSONArray(value) else value)
            }
            root.put(name, values)
        }
        GlobalContext.getOrNull()?.get<PlaylistRepository>()?.let { repository ->
            val playlists = JSONArray()
            repository.observePlaylists().first().filter { it.type == PlaylistType.LOCAL }.forEach { summary ->
                val record = repository.getPlaylist(summary.id) ?: return@forEach
                val uris = JSONArray(record.items.map { it.uri })
                playlists.put(JSONObject().put("name", summary.name).put("videos", uris))
            }
            root.put("playlists", playlists)
        }
        return root.toString(2)
    }

    suspend fun restore(context: Context, content: String) {
        val root = JSONObject(content)
        stores.forEach { name ->
            val values = root.optJSONObject(name) ?: return@forEach
            val editor = context.getSharedPreferences(name, Context.MODE_PRIVATE).edit()
            values.keys().forEach { key ->
                when (val value = values.get(key)) {
                    is JSONArray -> editor.putStringSet(key, List(value.length()) { value.getString(it) }.toSet())
                    is Int -> editor.putInt(key, value)
                    is String -> editor.putString(key, value)
                }
            }
            editor.apply()
        }
        val playlists = root.optJSONArray("playlists") ?: return
        val repository = GlobalContext.getOrNull()?.get<PlaylistRepository>() ?: return
        val existing = repository.observePlaylists().first().filter { it.type == PlaylistType.LOCAL }
        for (i in 0 until playlists.length()) {
            val playlist = playlists.getJSONObject(i)
            val name = playlist.getString("name")
            val videos = playlist.getJSONArray("videos")
            val uris = List(videos.length()) { videos.getString(it) }
            val match = existing.firstOrNull { it.name == name }
            if (match == null) repository.create(name, uris) else repository.addVideos(match.id, uris)
        }
    }
}
