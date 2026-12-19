package com.beatix.music

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

private val Bg = Color(0xFF090B12)
private val Panel = Color(0xFF151925)
private val Accent = Color(0xFFB8FF3B)
private val Muted = Color(0xFF9299AA)

data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val duration: String
)

class MainActivity : ComponentActivity() {
    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .callTimeout(30, TimeUnit.SECONDS)
        .build()
    private lateinit var player: ExoPlayer

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        player = ExoPlayer.Builder(this).build()

        setContent {
            var query by remember { mutableStateOf("") }
            var tracks by remember { mutableStateOf(emptyList<Track>()) }
            var current by remember { mutableStateOf<Track?>(null) }
            var loading by remember { mutableStateOf(false) }
            var error by remember { mutableStateOf<String?>(null) }
            var playing by remember { mutableStateOf(false) }

            MaterialTheme(colorScheme = darkColorScheme(
                background = Bg, surface = Panel, primary = Accent,
                onPrimary = Bg, onBackground = Color.White, onSurface = Color.White
            )) {
                Column(
                    Modifier.fillMaxSize().background(Bg).statusBarsPadding()
                        .padding(horizontal = 20.dp)
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 22.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("BEATIX", color = Accent, fontSize = 28.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
                            Text("YOUR SOUND. YOUR WORLD.", color = Muted, fontSize = 10.sp, letterSpacing = 2.sp)
                        }
                        Box(Modifier.size(42.dp).background(Panel, CircleShape), contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Equalizer, null, tint = Accent)
                        }
                    }

                    Text("Feel every", color = Color.White, fontSize = 31.sp, fontWeight = FontWeight.Bold)
                    Text("BEAT.", color = Accent, fontSize = 37.sp, fontWeight = FontWeight.Black)
                    Spacer(Modifier.height(18.dp))

                    Row(
                        Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Search, null, tint = Muted)
                        Spacer(Modifier.width(8.dp))
                        androidx.compose.material3.TextField(
                            value = query,
                            onValueChange = { query = it },
                            modifier = Modifier.weight(1f),
                            placeholder = { Text("Search songs, artists...", color = Muted) },
                            singleLine = true,
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent
                            )
                        )
                        IconButton(onClick = {
                            if (query.isBlank()) return@IconButton
                            loading = true; error = null
                            lifecycleScope.launch {
                                try {
                                    val result = withContext(Dispatchers.IO) { searchSongs(query.trim()) }
                                    tracks = result
                                    if (result.isEmpty()) error = "No songs found. Try another search."
                                } catch (e: Exception) {
                                    error = "Search failed. Check your connection and try again."
                                } finally { loading = false }
                            }
                        }) { Icon(Icons.Default.ArrowForward, "Search", tint = Accent) }
                    }

                    Spacer(Modifier.height(22.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("DISCOVER MUSIC", color = Color.White, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp, modifier = Modifier.weight(1f))
                        Text("${tracks.size} TRACKS", color = Muted, fontSize = 10.sp)
                    }
                    Spacer(Modifier.height(12.dp))

                    when {
                        loading -> Box(Modifier.fillMaxWidth().padding(30.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = Accent)
                        }
                        error != null -> Text(error!!, color = Color(0xFFFF8A8A), modifier = Modifier.padding(vertical = 16.dp))
                        tracks.isEmpty() -> Box(
                            Modifier.fillMaxWidth().background(
                                Brush.linearGradient(listOf(Color(0xFF202B31), Color(0xFF171B27))),
                                RoundedCornerShape(20.dp)
                            ).padding(20.dp)
                        ) {
                            Column {
                                Text("Find your next favourite.", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(6.dp))
                                Text("Search a song or artist to get started.", color = Muted, fontSize = 13.sp)
                            }
                        }
                        else -> LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 12.dp)) {
                            items(tracks, key = { it.id }) { track ->
                                Row(
                                    Modifier.fillMaxWidth().clickable {
                                        current = track
                                        try {
                                            player.setMediaItem(MediaItem.fromUri(streamUrl(track.id)))
                                            player.prepare()
                                            player.play()
                                            playing = true
                                        } catch (_: Exception) { error = "Unable to start playback." }
                                    }.padding(vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(Modifier.size(48.dp).background(
                                        Brush.linearGradient(listOf(Color(0xFF34443A), Color(0xFF222638))),
                                        RoundedCornerShape(12.dp)
                                    ), contentAlignment = Alignment.Center) {
                                        Icon(Icons.Default.MusicNote, null, tint = Accent)
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(track.title, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                        Text(track.artist, color = Muted, fontSize = 12.sp, maxLines = 1)
                                    }
                                    Text(track.duration, color = Muted, fontSize = 11.sp)
                                    Spacer(Modifier.width(8.dp))
                                    Icon(Icons.Default.PlayCircle, null, tint = Accent, modifier = Modifier.size(28.dp))
                                }
                                HorizontalDivider(color = Color(0xFF252A37))
                            }
                        }
                    }

                    current?.let { track ->
                        Row(
                            Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(18.dp)).padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Album, null, tint = Accent, modifier = Modifier.size(34.dp))
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(track.title, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1)
                                Text(track.artist, color = Muted, fontSize = 11.sp)
                            }
                            IconButton(onClick = {
                                if (player.isPlaying) { player.pause(); playing = false }
                                else { player.play(); playing = true }
                            }) {
                                Icon(if (playing) Icons.Default.PauseCircle else Icons.Default.PlayCircle,
                                    null, tint = Accent, modifier = Modifier.size(34.dp))
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text("BEATIX  •  VERSION 1.0", color = Color(0xFF626A7B), fontSize = 9.sp,
                        modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 8.dp))
                }
            }
        }
    }

    private fun searchSongs(q: String): List<Track> {
        val encoded = URLEncoder.encode(q, "UTF-8")
        val url = "https://apisparrow.site/sparrow/search?q=$encoded&limit=24"
        val request = Request.Builder().url(url).header("User-Agent", "BEATIX/1.0 (Android)").build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("HTTP ${response.code}")
            val body = response.body?.string() ?: error("Empty response")
            val json = JSONObject(body)
            val array = json.optJSONArray("results") ?: return emptyList()
            return (0 until array.length()).mapNotNull { i ->
                val item = array.optJSONObject(i) ?: return@mapNotNull null
                val id = item.optString("video_id").ifBlank { item.optString("id") }
                if (id.length < 5) return@mapNotNull null
                val seconds = item.optInt("duration_seconds", item.optInt("duration", 0))
                val duration = if (seconds > 0) "%d:%02d".format(seconds / 60, seconds % 60) else item.optString("duration_min", "0:00")
                Track(
                    id = id,
                    title = item.optString("title").ifBlank { "Unknown track" },
                    artist = item.optString("channel").ifBlank { item.optString("author").ifBlank { "Unknown artist" } },
                    duration = duration
                )
            }.distinctBy { it.id }
        }
    }

    private fun streamUrl(id: String): String =
        "https://apisparrow.site/stream?id=$id&type=audio"

    override fun onDestroy() {
        if (::player.isInitialized) player.release()
        super.onDestroy()
    }
}
