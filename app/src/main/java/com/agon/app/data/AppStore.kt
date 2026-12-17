package com.agon.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.agon.app.data.model.AppSettings
import com.agon.app.data.model.PlaybackPosition
import com.agon.app.data.model.Playlist
import com.agon.app.data.model.RecentEntry
import com.agon.app.data.model.StoredItem
import com.agon.app.data.model.StoredQueue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import java.io.IOException

private val Context.prefsStore: DataStore<Preferences> by preferencesDataStore(name = "share_to_share")

/** Local, on-device persistence. Nothing here is uploaded anywhere. */
class AppStore(context: Context) {

    private val ds = context.applicationContext.prefsStore
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private fun raw(key: String): Flow<String?> = ds.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { it[stringPreferencesKey(key)] }

    private inline fun <reified T> decode(value: String?): T? =
        value?.let { runCatching { json.decodeFromString<T>(it) }.getOrNull() }

    private suspend fun write(key: String, value: String) {
        ds.edit { it[stringPreferencesKey(key)] = value }
    }

    // ---- settings ----
    val settings: Flow<AppSettings> = raw("settings").map { decode<AppSettings>(it) ?: AppSettings() }

    suspend fun currentSettings(): AppSettings = settings.first()

    suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val next = transform(currentSettings())
        write("settings", json.encodeToString(next))
    }

    // ---- favourites ----
    val favorites: Flow<Set<String>> = raw("favorites").map { decode<List<String>>(it)?.toSet() ?: emptySet() }

    suspend fun toggleFavorite(uri: String) {
        val current = favorites.first().toMutableSet()
        if (!current.add(uri)) current.remove(uri)
        write("favorites", json.encodeToString(current.toList()))
    }

    // ---- playlists ----
    val playlists: Flow<List<Playlist>> = raw("playlists").map { decode<List<Playlist>>(it) ?: emptyList() }

    private suspend fun savePlaylists(list: List<Playlist>) {
        write("playlists", json.encodeToString(list))
    }

    suspend fun createPlaylist(name: String, items: List<StoredItem> = emptyList()): Playlist {
        val now = System.currentTimeMillis()
        val playlist = Playlist(
            id = "pl_${now}_${(0..9999).random()}",
            name = name.trim().ifBlank { "قائمة جديدة" },
            items = items,
            createdAt = now,
            updatedAt = now,
        )
        savePlaylists(playlists.first() + playlist)
        return playlist
    }

    suspend fun renamePlaylist(id: String, name: String) {
        val now = System.currentTimeMillis()
        savePlaylists(playlists.first().map {
            if (it.id == id) it.copy(name = name.trim().ifBlank { it.name }, updatedAt = now) else it
        })
    }

    suspend fun deletePlaylist(id: String) {
        savePlaylists(playlists.first().filterNot { it.id == id })
    }

    suspend fun addToPlaylist(id: String, items: List<StoredItem>) {
        val now = System.currentTimeMillis()
        savePlaylists(playlists.first().map { pl ->
            if (pl.id != id) pl else {
                val existing = pl.items.map { it.uri }.toSet()
                pl.copy(items = pl.items + items.filterNot { it.uri in existing }, updatedAt = now)
            }
        })
    }

    suspend fun removeFromPlaylist(id: String, uri: String) {
        val now = System.currentTimeMillis()
        savePlaylists(playlists.first().map { pl ->
            if (pl.id != id) pl else pl.copy(items = pl.items.filterNot { it.uri == uri }, updatedAt = now)
        })
    }

    suspend fun reorderPlaylist(id: String, from: Int, to: Int) {
        val now = System.currentTimeMillis()
        savePlaylists(playlists.first().map { pl ->
            if (pl.id != id) return@map pl
            val list = pl.items.toMutableList()
            if (from !in list.indices || to !in list.indices) return@map pl
            val item = list.removeAt(from)
            list.add(to, item)
            pl.copy(items = list, updatedAt = now)
        })
    }

    // ---- history ----
    val recents: Flow<List<RecentEntry>> = raw("recents").map { decode<List<RecentEntry>>(it) ?: emptyList() }

    suspend fun addRecent(entry: RecentEntry) {
        if (currentSettings().incognito) return
        val list = recents.first().filterNot { it.uri == entry.uri }
        val next = (listOf(entry) + list).take(200)
        write("recents", json.encodeToString(next))
    }

    suspend fun clearRecents() {
        write("recents", "[]")
    }

    suspend fun removeRecent(uri: String) {
        write("recents", json.encodeToString(recents.first().filterNot { it.uri == uri }))
    }

    // ---- playback positions ----
    val positions: Flow<Map<String, PlaybackPosition>> = raw("positions")
        .map { decode<List<PlaybackPosition>>(it)?.associateBy { p -> p.uri } ?: emptyMap() }

    suspend fun positionFor(uri: String): PlaybackPosition? = positions.first()[uri]

    suspend fun savePosition(uri: String, positionMs: Long, durationMs: Long) {
        if (currentSettings().incognito) return
        val list = positions.first().values.toMutableList()
        list.removeAll { it.uri == uri }
        list.add(PlaybackPosition(uri, positionMs, durationMs, System.currentTimeMillis()))
        val pruned = list.sortedByDescending { it.updatedAtMs }.take(400)
        write("positions", json.encodeToString(pruned))
    }

    suspend fun clearPositions() {
        write("positions", "[]")
    }

    // ---- queue ----
    val queue: Flow<StoredQueue?> = raw("queue").map { decode<StoredQueue>(it) }

    suspend fun saveQueue(queue: StoredQueue?) {
        write("queue", if (queue == null) "" else json.encodeToString(queue))
    }
}