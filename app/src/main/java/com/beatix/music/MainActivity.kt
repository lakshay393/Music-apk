package com.beatix.music

import android.Manifest
import android.content.ComponentName
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Black = Color(0xFF000000)
private val Bg = Color(0xFF121212)
private val Card = Color(0xFF1C1C1C)
private val Green = Color(0xFF1DB954)
private val Muted = Color(0xFFB3B3B3)

private val BeatixColors = darkColorScheme(
    background = Bg,
    surface = Card,
    primary = Green,
    onPrimary = Black,
    onBackground = Color.White,
    onSurface = Color.White
)

data class NowPlaying(
    val hasItem: Boolean = false,
    val title: String = "",
    val artist: String = "",
    val artwork: String? = null,
    val isPlaying: Boolean = false,
    val position: Long = 0L,
    val duration: Long = 0L
)

class MainActivity : ComponentActivity() {

    private val notifPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33) {
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent { BeatixApp() }
    }
}

fun Track.toMediaItem(): MediaItem = MediaItem.Builder()
    .setMediaId(id)
    .setUri(SparrowApi.streamUrl(id))
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setArtworkUri(Uri.parse(artwork))
            .build()
    )
    .build()

fun formatTime(ms: Long): String {
    val s = ms.coerceAtLeast(0L) / 1000
    return "%d:%02d".format(s / 60, s % 60)
}

@Composable
fun rememberController(): MediaController? {
    val context = LocalContext.current
    var controller by remember { mutableStateOf<MediaController?>(null) }

    DisposableEffect(Unit) {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener(
            { controller = future.get() },
            ContextCompat.getMainExecutor(context)
        )
        onDispose { MediaController.releaseFuture(future) }
    }
    return controller
}

@Composable
fun rememberNowPlaying(controller: MediaController?): NowPlaying {
    var now by remember { mutableStateOf(NowPlaying()) }

    DisposableEffect(controller) {
        if (controller == null) return@DisposableEffect onDispose { }

        fun sync(p: Player) {
            now = NowPlaying(
                hasItem = p.currentMediaItem != null,
                title = p.mediaMetadata.title?.toString().orEmpty(),
                artist = p.mediaMetadata.artist?.toString().orEmpty(),
                artwork = p.mediaMetadata.artworkUri?.toString(),
                isPlaying = p.isPlaying,
                position = p.currentPosition,
                duration = p.duration.coerceAtLeast(0L)
            )
        }

        sync(controller)
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) = sync(player)
        }
        controller.addListener(listener)
        onDispose { controller.removeListener(listener) }
    }

    LaunchedEffect(controller) {
        while (true) {
            controller?.let { c ->
                now = now.copy(position = c.currentPosition, duration = c.duration.coerceAtLeast(0L))
            }
            delay(500)
        }
    }
    return now
}

@Composable
fun BeatixApp() {
    MaterialTheme(colorScheme = BeatixColors) {
        val controller = rememberController()
        val now = rememberNowPlaying(controller)
        val scope = rememberCoroutineScope()
        val navColors = NavigationBarItemDefaults.colors(
            indicatorColor = Card,
            selectedIconColor = Green,
            selectedTextColor = Green,
            unselectedIconColor = Muted,
            unselectedTextColor = Muted
        )

        var tab by remember { mutableIntStateOf(0) }
        var showFull by remember { mutableStateOf(false) }
        var trending by remember { mutableStateOf<List<Track>>(emptyList()) }
        var trendingLoaded by remember { mutableStateOf(false) }
        var query by remember { mutableStateOf("") }
        var results by remember { mutableStateOf<List<Track>>(emptyList()) }
        var searching by remember { mutableStateOf(false) }
        var message by remember { mutableStateOf<String?>(null) }

        LaunchedEffect(Unit) {
            trending = withContext(Dispatchers.IO) {
                runCatching { SparrowApi.search("trending hindi songs") }.getOrDefault(emptyList())
            }
            trendingLoaded = true
        }

        fun playList(list: List<Track>, index: Int) {
            val c = controller ?: return
            c.setMediaItems(list.map { it.toMediaItem() }, index, 0L)
            c.prepare()
            c.play()
        }

        fun togglePlay() {
            val c = controller ?: return
            if (c.isPlaying) c.pause() else c.play()
        }

        fun runSearch() {
            if (query.isBlank()) return
            searching = true
            message = null
            scope.launch {
                try {
                    results = withContext(Dispatchers.IO) { SparrowApi.search(query.trim()) }
                    if (results.isEmpty()) message = "Koi gaana nahi mila, kuch aur try karo."
                } catch (e: Exception) {
                    message = "Search fail hua, internet check karo."
                } finally {
                    searching = false
                }
            }
        }

        BackHandler(enabled = showFull) { showFull = false }

        Box(Modifier.fillMaxSize().background(Bg)) {
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                Box(Modifier.weight(1f)) {
                    if (tab == 0) {
                        HomeScreen(trending, trendingLoaded) { index -> playList(trending, index) }
                    } else {
                        SearchScreen(
                            query = query,
                            onQuery = { query = it },
                            onSearch = { runSearch() },
                            results = results,
                            searching = searching,
                            message = message
                        ) { index -> playList(results, index) }
                    }
                }

                if (now.hasItem) {
                    MiniPlayer(
                        now = now,
                        onToggle = { togglePlay() },
                        onOpen = { showFull = true }
                    )
                }

                NavigationBar(containerColor = Black) {
                    NavigationBarItem(
                        selected = tab == 0,
                        onClick = { tab = 0 },
                        icon = { Icon(Icons.Default.Home, null) },
                        label = { Text("Home") },
                        colors = navColors
                    )
                    NavigationBarItem(
                        selected = tab == 1,
                        onClick = { tab = 1 },
                        icon = { Icon(Icons.Default.Search, null) },
                        label = { Text("Search") },
                        colors = navColors
                    )
                }
            }

            if (showFull && now.hasItem) {
                FullPlayer(
                    now = now,
                    controller = controller,
                    onClose = { showFull = false }
                )
            }
        }
    }
}

@Composable
fun HomeScreen(trending: List<Track>, loaded: Boolean, onPlay: (Int) -> Unit) {
    LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
        item {
            Text("Good evening", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(20.dp))
            Text("Trending now", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
        }
        item {
            when {
                !loaded -> Box(
                    Modifier.fillMaxWidth().height(180.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = Green)
                }
                trending.isEmpty() -> Text(
                    "Abhi trending nahi mila. Internet check karo ya Search use karo.",
                    color = Muted
                )
                else -> LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    itemsIndexed(trending.take(10)) { i, track ->
                        TrendCard(track) { onPlay(i) }
                    }
                }
            }
        }
        item {
            Spacer(Modifier.height(24.dp))
            Text("Popular songs", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
        }
        itemsIndexed(trending) { i, track ->
            TrackRow(track) { onPlay(i) }
        }
    }
}

@Composable
fun SearchScreen(
    query: String,
    onQuery: (String) -> Unit,
    onSearch: () -> Unit,
    results: List<Track>,
    searching: Boolean,
    message: String?,
    onPlay: (Int) -> Unit
) {
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text("Search", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))

        TextField(
            value = query,
            onValueChange = onQuery,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            placeholder = { Text("Gaane, artist dhoondo", color = Color(0xFF6A6A6A)) },
            leadingIcon = { Icon(Icons.Default.Search, null, tint = Color.Black) },
            shape = RoundedCornerShape(10.dp),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color.White,
                unfocusedContainerColor = Color.White,
                focusedTextColor = Color.Black,
                unfocusedTextColor = Color.Black,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent
            ),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearch() })
        )

        Spacer(Modifier.height(12.dp))

        when {
            searching -> Box(
                Modifier.fillMaxWidth().padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = Green)
            }
            message != null -> Text(message, color = Muted)
            else -> LazyColumn(Modifier.weight(1f)) {
                itemsIndexed(results) { i, track ->
                    TrackRow(track) { onPlay(i) }
                }
            }
        }
    }
}

@Composable
fun TrackRow(track: Track, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = track.artwork,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(56.dp).clip(RoundedCornerShape(8.dp)).background(Card)
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                track.title,
                color = Color.White,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                track.artist,
                color = Muted,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(track.duration, color = Muted, fontSize = 12.sp)
    }
}

@Composable
fun TrendCard(track: Track, onClick: () -> Unit) {
    Column(Modifier.width(150.dp).clickable(onClick = onClick)) {
        AsyncImage(
            model = track.artwork,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(150.dp).clip(RoundedCornerShape(12.dp)).background(Card)
        )
        Spacer(Modifier.height(8.dp))
        Text(
            track.title,
            color = Color.White,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            track.artist,
            color = Muted,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun MiniPlayer(now: NowPlaying, onToggle: () -> Unit, onOpen: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF282828))
            .clickable(onClick = onOpen)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = now.artwork,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(44.dp).clip(RoundedCornerShape(6.dp)).background(Card)
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                now.title,
                color = Color.White,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                now.artist,
                color = Muted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(onClick = onToggle) {
            Icon(
                if (now.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                null,
                tint = Color.White
            )
        }
    }
}

@Composable
fun FullPlayer(now: NowPlaying, controller: MediaController?, onClose: () -> Unit) {
    var drag by remember { mutableStateOf<Float?>(null) }
    val max = if (now.duration > 0) now.duration.toFloat() else 1f

    Column(
        Modifier
            .fillMaxSize()
            .background(Bg)
            .statusBarsPadding()
            .padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) {
                Icon(Icons.Default.KeyboardArrowDown, "Close", tint = Color.White)
            }
            Spacer(Modifier.weight(1f))
            Text("NOW PLAYING", color = Muted, fontSize = 11.sp, letterSpacing = 1.5.sp)
            Spacer(Modifier.weight(1f))
            Spacer(Modifier.size(48.dp))
        }

        Spacer(Modifier.height(24.dp))

        AsyncImage(
            model = now.artwork,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(12.dp))
                .background(Card)
        )

        Spacer(Modifier.height(28.dp))

        Column(Modifier.fillMaxWidth()) {
            Text(
                now.title,
                color = Color.White,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                now.artist,
                color = Muted,
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(Modifier.height(16.dp))

        Slider(
            value = drag ?: now.position.toFloat().coerceIn(0f, max),
            onValueChange = { drag = it },
            onValueChangeFinished = {
                controller?.seekTo(drag?.toLong() ?: 0L)
                drag = null
            },
            valueRange = 0f..max,
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = Green,
                inactiveTrackColor = Color(0xFF535353)
            )
        )

        Row(Modifier.fillMaxWidth()) {
            Text(formatTime(drag?.toLong() ?: now.position), color = Muted, fontSize = 12.sp)
            Spacer(Modifier.weight(1f))
            Text(formatTime(now.duration), color = Muted, fontSize = 12.sp)
        }

        Spacer(Modifier.height(20.dp))

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { controller?.seekToPrevious() }) {
                Icon(Icons.Default.SkipPrevious, null, tint = Color.White, modifier = Modifier.size(40.dp))
            }
            Box(
                Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .clickable {
                        controller?.let { if (it.isPlaying) it.pause() else it.play() }
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (now.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    null,
                    tint = Color.Black,
                    modifier = Modifier.size(40.dp)
                )
            }
            IconButton(onClick = { controller?.seekToNext() }) {
                Icon(Icons.Default.SkipNext, null, tint = Color.White, modifier = Modifier.size(40.dp))
            }
        }
    }
}
