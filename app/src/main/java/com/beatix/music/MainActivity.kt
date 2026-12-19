package com.beatix.music

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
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
import androidx.palette.graphics.Palette
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar

private val Black = Color(0xFF000000)
private val Bg = Color(0xFF121212)
private val Card = Color(0xFF1C1C1C)
private val Surface2 = Color(0xFF282828)
private val Green = Color(0xFF1DB954)
private val GreenDeep = Color(0xFF173B25)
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
    val duration: Long = 0L,
    val shuffle: Boolean = false,
    val repeat: Int = Player.REPEAT_MODE_OFF,
    val speed: Float = 1f,
    val track: Track? = null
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

fun audioPermission(): String =
    if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
    else Manifest.permission.READ_EXTERNAL_STORAGE

fun hasAudioPermission(ctx: Context): Boolean =
    ContextCompat.checkSelfPermission(ctx, audioPermission()) == PackageManager.PERMISSION_GRANTED

fun greeting(): String {
    val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    return when {
        h < 12 -> "Good morning"
        h < 17 -> "Good afternoon"
        h < 21 -> "Good evening"
        else -> "Good night"
    }
}

fun Track.toMediaItem(): MediaItem = MediaItem.Builder()
    .setMediaId(id)
    .setUri(uri)
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setArtworkUri(artwork?.let { Uri.parse(it) })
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
            val item = p.currentMediaItem
            val artwork = p.mediaMetadata.artworkUri?.toString()
            val title = p.mediaMetadata.title?.toString().orEmpty()
            val artist = p.mediaMetadata.artist?.toString().orEmpty()
            val length = p.duration.coerceAtLeast(0L)
            now = NowPlaying(
                hasItem = item != null,
                title = title,
                artist = artist,
                artwork = artwork,
                isPlaying = p.isPlaying,
                position = p.currentPosition,
                duration = length,
                shuffle = p.shuffleModeEnabled,
                repeat = p.repeatMode,
                speed = p.playbackParameters.speed,
                track = item?.let {
                    Track(
                        id = it.mediaId,
                        title = title,
                        artist = artist,
                        duration = formatTime(length),
                        artwork = artwork,
                        uri = it.localConfiguration?.uri?.toString().orEmpty()
                    )
                }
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
fun rememberArtTint(url: String?): Color {
    val ctx = LocalContext.current
    var tint by remember { mutableStateOf(Color(0xFF2E4D3A)) }

    LaunchedEffect(url) {
        if (url == null) return@LaunchedEffect
        val bmp = withContext(Dispatchers.IO) {
            val req = ImageRequest.Builder(ctx)
                .data(url)
                .allowHardware(false)
                .size(200)
                .build()
            val result = ImageLoader(ctx).execute(req)
            ((result as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap
        }
        if (bmp != null) {
            val dominant = Palette.from(bmp).generate().getDominantColor(0xFF2E4D3A.toInt())
            tint = lerp(Color(dominant), Bg, 0.45f)
        }
    }
    return tint
}

@Composable
fun BeatixApp() {
    MaterialTheme(colorScheme = BeatixColors) {
        val ctx = LocalContext.current
        val controller = rememberController()
        val now = rememberNowPlaying(controller)
        val scope = rememberCoroutineScope()
        val navColors = NavigationBarItemDefaults.colors(
            indicatorColor = Surface2,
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
        var favorites by remember { mutableStateOf(Store.favorites(ctx)) }
        var history by remember { mutableStateOf(Store.history(ctx)) }
        var playlists by remember { mutableStateOf(Store.playlists(ctx)) }
        var hasAudio by remember { mutableStateOf(hasAudioPermission(ctx)) }
        var localSongs by remember { mutableStateOf<List<Track>>(emptyList()) }
        var addTrack by remember { mutableStateOf<Track?>(null) }
        var sleepMin by remember { mutableIntStateOf(0) }
        var sleepUntil by remember { mutableStateOf<Long?>(null) }
        var boost by remember { mutableStateOf(Store.boostOn(ctx)) }

        val audioLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted -> hasAudio = granted }

        LaunchedEffect(Unit) {
            trending = withContext(Dispatchers.IO) {
                runCatching { SparrowApi.search("trending hindi songs") }.getOrDefault(emptyList())
            }
            trendingLoaded = true
        }

        LaunchedEffect(hasAudio) {
            if (hasAudio) {
                localSongs = withContext(Dispatchers.IO) { LocalMusic.load(ctx) }
            }
        }

        LaunchedEffect(sleepUntil) {
            val until = sleepUntil ?: return@LaunchedEffect
            delay((until - System.currentTimeMillis()).coerceAtLeast(0L))
            controller?.pause()
            sleepUntil = null
            sleepMin = 0
        }

        LaunchedEffect(controller) {
            controller?.sendCustomCommand(
                PlaybackService.BOOST_CMD,
                Bundle().apply { putBoolean("on", boost) }
            )
        }

        fun toggleBoost() {
            boost = !boost
            Store.setBoost(ctx, boost)
            controller?.sendCustomCommand(
                PlaybackService.BOOST_CMD,
                Bundle().apply { putBoolean("on", boost) }
            )
        }

        fun playList(list: List<Track>, index: Int, shuffle: Boolean = false) {
            val c = controller ?: return
            if (list.isEmpty() || index !in list.indices) return
            c.setMediaItems(list.map { it.toMediaItem() }, index, 0L)
            c.shuffleModeEnabled = shuffle
            c.prepare()
            c.play()
            Store.addHistory(ctx, list[index])
            history = Store.history(ctx)
        }

        fun togglePlay() {
            val c = controller ?: return
            if (c.isPlaying) c.pause() else c.play()
        }

        fun toggleFav(track: Track) {
            Store.toggleFavorite(ctx, track)
            favorites = Store.favorites(ctx)
        }

        fun refreshPlaylists() {
            playlists = Store.playlists(ctx)
        }

        fun cycleSleep() {
            sleepMin = when (sleepMin) {
                0 -> 15
                15 -> 30
                30 -> 60
                else -> 0
            }
            sleepUntil = if (sleepMin == 0) null else System.currentTimeMillis() + sleepMin * 60_000L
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
                    when (tab) {
                        0 -> HomeScreen(
                            trending = trending,
                            loaded = trendingLoaded,
                            onPlay = { index -> playList(trending, index) },
                            onAdd = { addTrack = it }
                        )
                        1 -> SearchScreen(
                            query = query,
                            onQuery = { query = it },
                            onSearch = { runSearch() },
                            results = results,
                            searching = searching,
                            message = message,
                            onPlay = { index -> playList(results, index) },
                            onAdd = { addTrack = it }
                        )
                        else -> LibraryScreen(
                            favorites = favorites,
                            history = history,
                            localSongs = localSongs,
                            playlists = playlists,
                            hasAudioPermission = hasAudio,
                            onRequestAudio = { audioLauncher.launch(audioPermission()) },
                            onPlay = { list, index, shuffle -> playList(list, index, shuffle) },
                            onAdd = { addTrack = it },
                            onCreatePlaylist = { name ->
                                Store.createPlaylist(ctx, name)
                                refreshPlaylists()
                            },
                            onDeletePlaylist = { id ->
                                Store.deletePlaylist(ctx, id)
                                refreshPlaylists()
                            },
                            onRemoveFromPlaylist = { id, track ->
                                Store.removeFromPlaylist(ctx, id, track)
                                refreshPlaylists()
                            }
                        )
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
                    NavigationBarItem(
                        selected = tab == 2,
                        onClick = { tab = 2 },
                        icon = { Icon(Icons.Default.LibraryMusic, null) },
                        label = { Text("Library") },
                        colors = navColors
                    )
                }
            }

            if (showFull && now.hasItem) {
                val liked = now.track?.let { t -> favorites.any { it.uri == t.uri } } ?: false
                FullPlayer(
                    now = now,
                    controller = controller,
                    isFav = liked,
                    sleepMin = sleepMin,
                    onFav = { now.track?.let { toggleFav(it) } },
                    onAdd = { now.track?.let { addTrack = it } },
                    onSleep = { cycleSleep() },
                    boostOn = boost,
                    onBoost = { toggleBoost() },
                    onClose = { showFull = false }
                )
            }

            addTrack?.let { track ->
                AddToPlaylistDialog(
                    playlists = playlists,
                    onPick = { playlist ->
                        Store.addToPlaylist(ctx, playlist.id, track)
                        refreshPlaylists()
                        addTrack = null
                    },
                    onDismiss = { addTrack = null }
                )
            }
        }
    }
}

@Composable
fun SectionTitle(text: String) {
    Text(text, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
}

@Composable
fun AddButton(onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(Icons.Default.PlaylistAdd, "Playlist mein add karo", tint = Muted)
    }
}

@Composable
fun HomeScreen(
    trending: List<Track>,
    loaded: Boolean,
    onPlay: (Int) -> Unit,
    onAdd: (Track) -> Unit
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(GreenDeep, Bg, Bg)))
    ) {
        LazyColumn(contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp)) {
            item {
                Text(greeting(), color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
                Spacer(Modifier.height(4.dp))
                Text("Aaj kya sunna hai?", color = Muted, fontSize = 14.sp)
                Spacer(Modifier.height(26.dp))
                SectionTitle("Trending now")
                Spacer(Modifier.height(12.dp))
            }
            item {
                when {
                    !loaded -> Box(
                        Modifier.fillMaxWidth().height(200.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = Green)
                    }
                    trending.isEmpty() -> Text(
                        "Abhi trending nahi mila. Internet check karo ya Search use karo.",
                        color = Muted
                    )
                    else -> LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        itemsIndexed(trending.take(10)) { i, track ->
                            TrendCard(track) { onPlay(i) }
                        }
                    }
                }
            }
            item {
                Spacer(Modifier.height(30.dp))
                SectionTitle("Popular songs")
                Spacer(Modifier.height(8.dp))
            }
            itemsIndexed(trending) { i, track ->
                TrackRow(track, number = i + 1, trailing = { AddButton { onAdd(track) } }) {
                    onPlay(i)
                }
            }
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
    onPlay: (Int) -> Unit,
    onAdd: (Track) -> Unit
) {
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 12.dp)) {
        Text("Search", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
        Spacer(Modifier.height(16.dp))

        TextField(
            value = query,
            onValueChange = onQuery,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            placeholder = { Text("Gaane, artist dhoondo", color = Color(0xFF6A6A6A)) },
            leadingIcon = { Icon(Icons.Default.Search, null, tint = Color.Black) },
            shape = RoundedCornerShape(12.dp),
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

        Spacer(Modifier.height(14.dp))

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
                    TrackRow(track, trailing = { AddButton { onAdd(track) } }) { onPlay(i) }
                }
            }
        }
    }
}

@Composable
fun LibraryScreen(
    favorites: List<Track>,
    history: List<Track>,
    localSongs: List<Track>,
    playlists: List<Playlist>,
    hasAudioPermission: Boolean,
    onRequestAudio: () -> Unit,
    onPlay: (List<Track>, Int, Boolean) -> Unit,
    onAdd: (Track) -> Unit,
    onCreatePlaylist: (String) -> Unit,
    onDeletePlaylist: (String) -> Unit,
    onRemoveFromPlaylist: (String, Track) -> Unit
) {
    var section by remember { mutableIntStateOf(0) }
    var openId by remember { mutableStateOf<String?>(null) }
    val labels = listOf("Liked", "Playlists", "Recent", "Phone")

    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 12.dp)) {
        Text("Your Library", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
        Spacer(Modifier.height(14.dp))

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(labels) { i, label ->
                FilterChip(
                    selected = section == i,
                    onClick = {
                        section = i
                        openId = null
                    },
                    label = { Text(label) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Green,
                        selectedLabelColor = Black
                    )
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        if (section == 1) {
            val open = playlists.find { it.id == openId }
            if (open != null) {
                PlaylistDetail(
                    playlist = open,
                    onBack = { openId = null },
                    onPlay = { list, index, shuffle -> onPlay(list, index, shuffle) },
                    onRemove = { track -> onRemoveFromPlaylist(open.id, track) },
                    onDelete = {
                        onDeletePlaylist(open.id)
                        openId = null
                    }
                )
            } else {
                PlaylistsSection(
                    playlists = playlists,
                    modifier = Modifier.weight(1f),
                    onOpen = { openId = it },
                    onCreate = onCreatePlaylist
                )
            }
        } else {
            val list = when (section) {
                0 -> favorites
                2 -> history
                else -> localSongs
            }
            when {
                section == 3 && !hasAudioPermission -> {
                    Text("Phone ke gaane dikhane ke liye access do.", color = Muted)
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = onRequestAudio,
                        colors = ButtonDefaults.buttonColors(containerColor = Green, contentColor = Black)
                    ) {
                        Text("Allow access")
                    }
                }
                list.isEmpty() -> Text("Abhi kuch nahi hai yahan.", color = Muted)
                else -> LazyColumn(Modifier.weight(1f)) {
                    itemsIndexed(list) { i, track ->
                        TrackRow(track, trailing = { AddButton { onAdd(track) } }) {
                            onPlay(list, i, false)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PlaylistsSection(
    playlists: List<Playlist>,
    modifier: Modifier,
    onOpen: (String) -> Unit,
    onCreate: (String) -> Unit
) {
    var showCreate by remember { mutableStateOf(false) }

    Column(modifier.fillMaxWidth()) {
        Button(
            onClick = { showCreate = true },
            colors = ButtonDefaults.buttonColors(containerColor = Green, contentColor = Black)
        ) {
            Icon(Icons.Default.Add, null)
            Spacer(Modifier.width(6.dp))
            Text("Nayi playlist")
        }
        Spacer(Modifier.height(12.dp))

        if (playlists.isEmpty()) {
            Text("Abhi koi playlist nahi. Ek banao!", color = Muted)
        } else {
            LazyColumn {
                items(playlists) { p ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onOpen(p.id) }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier
                                .size(56.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Surface2),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.QueueMusic, null, tint = Green)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(p.name, color = Color.White, fontWeight = FontWeight.SemiBold)
                            Text("${p.tracks.size} gaane", color = Muted, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }

    if (showCreate) {
        CreatePlaylistDialog(
            onCreate = { name ->
                onCreate(name)
                showCreate = false
            },
            onDismiss = { showCreate = false }
        )
    }
}

@Composable
fun PlaylistDetail(
    playlist: Playlist,
    onBack: () -> Unit,
    onPlay: (List<Track>, Int, Boolean) -> Unit,
    onRemove: (Track) -> Unit,
    onDelete: () -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, "Wapas", tint = Color.White)
            }
            Column(Modifier.weight(1f)) {
                Text(
                    playlist.name,
                    color = Color.White,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text("${playlist.tracks.size} gaane", color = Muted, fontSize = 13.sp)
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, "Playlist delete karo", tint = Muted)
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = { onPlay(playlist.tracks, 0, false) },
                enabled = playlist.tracks.isNotEmpty(),
                colors = ButtonDefaults.buttonColors(containerColor = Green, contentColor = Black)
            ) {
                Icon(Icons.Default.PlayArrow, null)
                Spacer(Modifier.width(4.dp))
                Text("Play")
            }
            OutlinedButton(
                onClick = { onPlay(playlist.tracks, playlist.tracks.indices.random(), true) },
                enabled = playlist.tracks.isNotEmpty()
            ) {
                Icon(Icons.Default.Shuffle, null)
                Spacer(Modifier.width(4.dp))
                Text("Shuffle")
            }
        }

        Spacer(Modifier.height(12.dp))

        if (playlist.tracks.isEmpty()) {
            Text("Ye playlist khaali hai. Gaane ke aage ⋮ wala + dabake add karo.", color = Muted)
        } else {
            LazyColumn(Modifier.weight(1f)) {
                itemsIndexed(playlist.tracks) { i, track ->
                    TrackRow(
                        track,
                        trailing = {
                            IconButton(onClick = { onRemove(track) }) {
                                Icon(Icons.Default.Close, "Hatao", tint = Muted)
                            }
                        }
                    ) { onPlay(playlist.tracks, i, false) }
                }
            }
        }
    }
}

@Composable
fun CreatePlaylistDialog(onCreate: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Card,
        title = { Text("Nayi playlist", color = Color.White) },
        text = {
            TextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                placeholder = { Text("Naam likho") }
            )
        },
        confirmButton = {
            TextButton(onClick = { if (name.isNotBlank()) onCreate(name.trim()) }) {
                Text("Banao", color = Green)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = Muted) }
        }
    )
}

@Composable
fun AddToPlaylistDialog(
    playlists: List<Playlist>,
    onPick: (Playlist) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Card,
        title = { Text("Playlist mein add karo", color = Color.White) },
        text = {
            if (playlists.isEmpty()) {
                Text("Pehle Library mein playlist banao.", color = Muted)
            } else {
                Column {
                    playlists.forEach { p ->
                        TextButton(onClick = { onPick(p) }, modifier = Modifier.fillMaxWidth()) {
                            Text(p.name, color = Color.White, modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Band karo", color = Green) }
        }
    )
}

@Composable
fun TrendCard(track: Track, onClick: () -> Unit) {
    Column(Modifier.width(150.dp).clickable(onClick = onClick)) {
        AsyncImage(
            model = track.artwork,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(150.dp)
                .shadow(10.dp, RoundedCornerShape(14.dp))
                .clip(RoundedCornerShape(14.dp))
                .background(Card)
        )
        Spacer(Modifier.height(10.dp))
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
fun TrackRow(
    track: Track,
    number: Int? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (number != null) {
            Text("$number", color = Muted, fontSize = 14.sp, modifier = Modifier.width(26.dp))
        }
        AsyncImage(
            model = track.artwork,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)).background(Card)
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
        Text(track.duration, color = Muted, fontSize = 12.sp)
        if (trailing != null) trailing()
    }
}

@Composable
fun MiniPlayer(now: NowPlaying, onToggle: () -> Unit, onOpen: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Surface2)
            .clickable(onClick = onOpen)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AsyncImage(
                model = now.artwork,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(46.dp).clip(RoundedCornerShape(8.dp)).background(Card)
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
        LinearProgressIndicator(
            progress = {
                if (now.duration > 0) (now.position.toFloat() / now.duration.toFloat()).coerceIn(0f, 1f)
                else 0f
            },
            modifier = Modifier.fillMaxWidth().height(3.dp),
            color = Green,
            trackColor = Color(0xFF3A3A3A)
        )
    }
}

@Composable
fun FullPlayer(
    now: NowPlaying,
    controller: MediaController?,
    isFav: Boolean,
    sleepMin: Int,
    onFav: () -> Unit,
    onAdd: () -> Unit,
    onSleep: () -> Unit,
    boostOn: Boolean,
    onBoost: () -> Unit,
    onClose: () -> Unit
) {
    var drag by remember { mutableStateOf<Float?>(null) }
    val haptic = LocalHapticFeedback.current
    val max = if (now.duration > 0) now.duration.toFloat() else 1f
    val tint = rememberArtTint(now.artwork)
    val animTint by animateColorAsState(targetValue = tint, animationSpec = tween(700), label = "tint")
    val artScale by animateFloatAsState(
        targetValue = if (now.isPlaying) 1f else 0.9f,
        animationSpec = spring(dampingRatio = 0.7f),
        label = "art"
    )
    val nextRepeat = when (now.repeat) {
        Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
        Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
        else -> Player.REPEAT_MODE_OFF
    }
    val speeds = listOf(1f, 1.25f, 1.5f, 2f, 0.75f)
    val nextSpeed = speeds[(speeds.indexOf(now.speed) + 1) % speeds.size]
    val speedLabel = if (now.speed % 1f == 0f) "${now.speed.toInt()}x" else "${now.speed}x"

    Column(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(animTint, Bg, Bg)))
            .statusBarsPadding()
            .padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) {
                Icon(Icons.Default.KeyboardArrowDown, "Close", tint = Color.White)
            }
            Spacer(Modifier.weight(1f))
            Text("PLAYING FROM BEATIX", color = Muted, fontSize = 11.sp, letterSpacing = 1.5.sp)
            Spacer(Modifier.weight(1f))
            Spacer(Modifier.size(48.dp))
        }

        Spacer(Modifier.height(16.dp))

        AsyncImage(
            model = now.artwork,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .graphicsLayer {
                    scaleX = artScale
                    scaleY = artScale
                }
                .shadow(24.dp, RoundedCornerShape(16.dp))
                .clip(RoundedCornerShape(16.dp))
                .background(Card)
        )

        Spacer(Modifier.height(24.dp))

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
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
            IconButton(onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onFav()
            }) {
                Icon(
                    if (isFav) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    "Like",
                    tint = if (isFav) Green else Color.White
                )
            }
        }

        Spacer(Modifier.height(12.dp))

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

        Spacer(Modifier.height(14.dp))

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = {
                controller?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled }
            }) {
                Icon(
                    Icons.Default.Shuffle,
                    "Shuffle",
                    tint = if (now.shuffle) Green else Muted,
                    modifier = Modifier.size(26.dp)
                )
            }
            IconButton(onClick = { controller?.seekToPrevious() }) {
                Icon(Icons.Default.SkipPrevious, null, tint = Color.White, modifier = Modifier.size(40.dp))
            }
            Box(
                Modifier
                    .size(74.dp)
                    .shadow(12.dp, CircleShape)
                    .clip(CircleShape)
                    .background(Color.White)
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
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
            IconButton(onClick = {
                controller?.let { it.repeatMode = nextRepeat }
            }) {
                Icon(
                    if (now.repeat == Player.REPEAT_MODE_ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
                    "Repeat",
                    tint = if (now.repeat == Player.REPEAT_MODE_OFF) Muted else Green,
                    modifier = Modifier.size(26.dp)
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = { controller?.setPlaybackSpeed(nextSpeed) }) {
                Text(
                    speedLabel,
                    color = if (now.speed != 1f) Green else Muted,
                    fontWeight = FontWeight.Bold
                )
            }
            TextButton(onClick = onSleep) {
                Icon(
                    Icons.Default.Timer,
                    null,
                    tint = if (sleepMin > 0) Green else Muted,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    if (sleepMin > 0) "${sleepMin}m" else "Sleep",
                    color = if (sleepMin > 0) Green else Muted
                )
            }
            TextButton(onClick = onBoost) {
                Icon(
                    Icons.Default.Equalizer,
                    null,
                    tint = if (boostOn) Green else Muted,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(if (boostOn) "Bass on" else "Bass", color = if (boostOn) Green else Muted)
            }
            TextButton(onClick = onAdd) {
                Icon(Icons.Default.PlaylistAdd, null, tint = Muted, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Playlist", color = Muted)
            }
        }
    }
}
