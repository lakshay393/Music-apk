package com.beatix.music

import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val duration: String,
    val artwork: String?,
    val uri: String
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("title", title)
        .put("artist", artist)
        .put("duration", duration)
        .put("artwork", artwork ?: JSONObject.NULL)
        .put("uri", uri)

    companion object {
        fun fromJson(o: JSONObject): Track = Track(
            id = o.optString("id"),
            title = o.optString("title"),
            artist = o.optString("artist"),
            duration = o.optString("duration"),
            artwork = if (o.isNull("artwork")) null else o.optString("artwork"),
            uri = o.optString("uri")
        )
    }
}

object SparrowApi {
    private const val BASE = "https://apisparrow.site"

    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .callTimeout(30, TimeUnit.SECONDS)
        .build()

    fun search(q: String, limit: Int = 24): List<Track> {
        val url = "$BASE/sparrow/search?q=${URLEncoder.encode(q, "UTF-8")}&limit=$limit"
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "BEATIX/3.0 (Android)")
            .build()

        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("HTTP ${response.code}")
            val body = response.body?.string() ?: error("Empty response")
            val array = JSONObject(body).optJSONArray("results") ?: return emptyList()

            return (0 until array.length()).mapNotNull { i ->
                val item = array.optJSONObject(i) ?: return@mapNotNull null
                val id = item.optString("video_id").ifBlank { item.optString("id") }
                if (id.length < 5) return@mapNotNull null

                val seconds = item.optInt("duration_seconds", item.optInt("duration", 0))
                val duration = if (seconds > 0) {
                    "%d:%02d".format(seconds / 60, seconds % 60)
                } else {
                    item.optString("duration_min", "")
                }

                Track(
                    id = id,
                    title = item.optString("title").ifBlank { "Unknown track" },
                    artist = item.optString("channel")
                        .ifBlank { item.optString("author") }
                        .ifBlank { "Unknown artist" },
                    duration = duration,
                    artwork = pickThumb(item) ?: "https://i.ytimg.com/vi/$id/hqdefault.jpg",
                    uri = streamUrl(id)
                )
            }.distinctBy { it.id }
        }
    }

    private fun pickThumb(item: JSONObject): String? {
        for (key in listOf("thumbnail", "image", "artwork", "cover")) {
            val value = item.optString(key)
            if (value.startsWith("http")) return value
        }
        val thumbs = item.optJSONArray("thumbnails")
        if (thumbs != null && thumbs.length() > 0) {
            val url = thumbs.optJSONObject(thumbs.length() - 1)?.optString("url").orEmpty()
            if (url.startsWith("http")) return url
        }
        return null
    }

    fun streamUrl(id: String): String = "$BASE/stream?id=$id&type=audio"
}
