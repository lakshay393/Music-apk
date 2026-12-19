package com.beatix.music

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class Playlist(val id: String, val name: String, val tracks: List<Track>) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("name", name)
        .put("tracks", JSONArray().apply { tracks.forEach { put(it.toJson()) } })

    companion object {
        fun fromJson(o: JSONObject): Playlist {
            val arr = o.optJSONArray("tracks") ?: JSONArray()
            return Playlist(
                id = o.optString("id"),
                name = o.optString("name"),
                tracks = List(arr.length()) { Track.fromJson(arr.getJSONObject(it)) }
            )
        }
    }
}

object Store {
    private const val PREFS = "beatix_store"
    private const val FAV = "favorites"
    private const val HISTORY = "history"
    private const val PLAYLISTS = "playlists"
    private const val SEARCHES = "searches"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun readTracks(ctx: Context, key: String): List<Track> {
        val raw = prefs(ctx).getString(key, null) ?: return emptyList()
        val arr = JSONArray(raw)
        return List(arr.length()) { Track.fromJson(arr.getJSONObject(it)) }
    }

    private fun writeTracks(ctx: Context, key: String, list: List<Track>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        prefs(ctx).edit().putString(key, arr.toString()).apply()
    }

    fun favorites(ctx: Context): List<Track> = readTracks(ctx, FAV)

    fun history(ctx: Context): List<Track> = readTracks(ctx, HISTORY)

    fun toggleFavorite(ctx: Context, track: Track) {
        val list = favorites(ctx).toMutableList()
        val index = list.indexOfFirst { it.uri == track.uri }
        if (index >= 0) list.removeAt(index) else list.add(0, track)
        writeTracks(ctx, FAV, list)
    }

    fun addHistory(ctx: Context, track: Track) {
        val list = history(ctx).filterNot { it.uri == track.uri }.toMutableList()
        list.add(0, track)
        writeTracks(ctx, HISTORY, list.take(40))
    }

    fun playlists(ctx: Context): List<Playlist> {
        val raw = prefs(ctx).getString(PLAYLISTS, null) ?: return emptyList()
        val arr = JSONArray(raw)
        return List(arr.length()) { Playlist.fromJson(arr.getJSONObject(it)) }
    }

    private fun savePlaylists(ctx: Context, list: List<Playlist>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        prefs(ctx).edit().putString(PLAYLISTS, arr.toString()).apply()
    }

    fun createPlaylist(ctx: Context, name: String) {
        savePlaylists(ctx, playlists(ctx) + Playlist(UUID.randomUUID().toString(), name, emptyList()))
    }

    fun deletePlaylist(ctx: Context, id: String) {
        savePlaylists(ctx, playlists(ctx).filterNot { it.id == id })
    }

    fun addToPlaylist(ctx: Context, id: String, track: Track) {
        savePlaylists(ctx, playlists(ctx).map { p ->
            if (p.id == id && p.tracks.none { it.uri == track.uri }) p.copy(tracks = p.tracks + track) else p
        })
    }

    fun removeFromPlaylist(ctx: Context, id: String, track: Track) {
        savePlaylists(ctx, playlists(ctx).map { p ->
            if (p.id == id) p.copy(tracks = p.tracks.filterNot { it.uri == track.uri }) else p
        })
    }

    fun searchHistory(ctx: Context): List<String> {
        val raw = prefs(ctx).getString(SEARCHES, null) ?: return emptyList()
        val arr = JSONArray(raw)
        return List(arr.length()) { arr.getString(it) }
    }

    fun addSearch(ctx: Context, term: String) {
        val list = searchHistory(ctx).filterNot { it.equals(term, ignoreCase = true) }.toMutableList()
        list.add(0, term)
        val arr = JSONArray()
        list.take(8).forEach { arr.put(it) }
        prefs(ctx).edit().putString(SEARCHES, arr.toString()).apply()
    }

    fun clearSearches(ctx: Context) {
        prefs(ctx).edit().remove(SEARCHES).apply()
    }
}
