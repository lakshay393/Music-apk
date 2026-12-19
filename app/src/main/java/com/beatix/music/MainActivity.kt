package com.beatix.music

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.draw.blur
import androidx.compose.ui.unit.Dp
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.material.icons.rounded.*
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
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

// Currently playing track ka uri, poori app mein TrackRow ko highlight karne ke liye
val LocalCurrentUri = compositionLocalOf<String?> { null }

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
                .transformations(BlackBarTrim())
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

        var splash by remember { mutableStateOf(true) }
        var tab by remember { mutableIntStateOf(0) }
        var showFull by remember { mutableStateOf(false) }
        var trending by remember { mutableStateOf<List<Track>>(emptyList()) }
        var trendingLoaded by remember { mutableStateOf(false) }
        var query by remember { mutableStateOf("") }
        var results by remember { mutableStateOf<List<Track>>(emptyList()) }
        var searching by remember { mutableStateOf(false) }
        var message by remember { mutableStateOf<String?>(null) }
        var searches by remember { mutableStateOf(Store.searchHistory(ctx)) }
        var favorites by remember { mutableStateOf(Store.favorites(ctx)) }
        var history by remember { mutableStateOf(Store.history(ctx)) }
        var playlists by remember { mutableStateOf(Store.playlists(ctx)) }
        var hasAudio by remember { mutableStateOf(hasAudioPermission(ctx)) }
        var localSongs by remember { mutableStateOf<List<Track>>(emptyList()) }
        var addTrack by remember { mutableStateOf<Track?>(null) }
        var sleepMin by remember { mutableIntStateOf(0) }
        var sleepUntil by remember { mutableStateOf<Long?>(null) }

        val audioLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted -> hasAudio = granted }

        LaunchedEffect(Unit) { delay(3500); splash = false }

        fun loadTrending() {
            trendingLoaded = false
            scope.launch {
                trending = withContext(Dispatchers.IO) {
                    runCatching { SparrowApi.search("trending hindi songs") }.getOrDefault(emptyList())
                }
                trendingLoaded = true
            }
        }

        LaunchedEffect(Unit) { loadTrending() }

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

        fun playList(list: List<Track>, index: Int, shuffle: Boolean = false) {
            val c = controller
            if (c == null) {
                Toast.makeText(ctx, "Player is getting ready, try again in a moment", Toast.LENGTH_SHORT).show()
                return
            }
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

        fun runSearch(term: String) {
            val clean = term.trim()
            if (clean.isBlank()) return
            query = clean
            Store.addSearch(ctx, clean)
            searches = Store.searchHistory(ctx)
            searching = true
            message = null
            results = emptyList()
            scope.launch {
                try {
                    results = withContext(Dispatchers.IO) { SparrowApi.search(clean) }
                    if (results.isEmpty()) message = "No songs found. Try a different search."
                } catch (e: Exception) {
                    message = "Search failed. Check your connection and try again."
                } finally {
                    searching = false
                }
            }
        }

        BackHandler(enabled = showFull) { showFull = false }

        CompositionLocalProvider(LocalCurrentUri provides now.track?.uri) {
            Box(Modifier.fillMaxSize().background(Bg)) {
                Column(Modifier.fillMaxSize().statusBarsPadding()) {
                    Box(Modifier.weight(1f)) {
                        when (tab) {
                            0 -> HomeScreen(
                                trending = trending,
                                loaded = trendingLoaded,
                                history = history,
                                onRetry = { loadTrending() },
                                onPlay = { index -> playList(trending, index) },
                                onPlayHistory = { index -> playList(history, index) },
                                onAdd = { addTrack = it }
                            )
                            1 -> SearchScreen(
                                query = query,
                                onQuery = { query = it },
                                onSubmit = { runSearch(query) },
                                searches = searches,
                                onPickSearch = { runSearch(it) },
                                onClearSearches = {
                                    Store.clearSearches(ctx)
                                    searches = emptyList()
                                },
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
                            icon = { Icon(Icons.Rounded.Home, null) },
                            label = { Text("Home") },
                            colors = navColors
                        )
                        NavigationBarItem(
                            selected = tab == 1,
                            onClick = { tab = 1 },
                            icon = { Icon(Icons.Rounded.Search, null) },
                            label = { Text("Search") },
                            colors = navColors
                        )
                        NavigationBarItem(
                            selected = tab == 2,
                            onClick = { tab = 2 },
                            icon = { Icon(Icons.Rounded.LibraryMusic, null) },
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

                AnimatedVisibility(
                    visible = splash,
                    modifier = Modifier.fillMaxSize(),
                    exit = fadeOut(animationSpec = tween(600))
                ) {
                    SplashScreen()
                }
            }
        }
    }
}

@Composable
fun SplashScreen() {
    var show by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(150)
        show = true
    }
    val logoScale by animateFloatAsState(
        targetValue = if (show) 1f else 0.5f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessLow),
        label = "logo"
    )
    val titleAlpha by animateFloatAsState(
        targetValue = if (show) 1f else 0f,
        animationSpec = tween(durationMillis = 900, delayMillis = 400),
        label = "title"
    )
    val subAlpha by animateFloatAsState(
        targetValue = if (show) 1f else 0f,
        animationSpec = tween(durationMillis = 900, delayMillis = 900),
        label = "sub"
    )

    Column(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(GreenDeep, Bg, Bg))),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            Modifier
                .size(136.dp)
                .graphicsLayer {
                    scaleX = logoScale
                    scaleY = logoScale
                }
                .shadow(28.dp, CircleShape)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(Color(0xFF1ED760), Color(0xFF0B6B35)))),
            contentAlignment = Alignment.Center
        ) {
            BarsLogo(unit = 68.dp)
        }
        Spacer(Modifier.height(30.dp))
        Text(
            "BEATIX",
            color = Color.White,
            fontSize = 36.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = 7.sp,
            modifier = Modifier.graphicsLayer { alpha = titleAlpha }
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "by Lakshay",
            color = Muted,
            fontSize = 14.sp,
            letterSpacing = 1.sp,
            modifier = Modifier.graphicsLayer { alpha = subAlpha }
        )
    }
}

@Composable
fun SectionTitle(text: String) {
    Text(text, color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.3f).sp)
}

@Composable
fun AddButton(onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(Icons.Rounded.PlaylistAdd, "Add to playlist", tint = Muted)
    }
}

@Composable
fun RetryButton(onClick: () -> Unit) {
    OutlinedButton(onClick = onClick) {
        Icon(Icons.Rounded.Refresh, null)
        Spacer(Modifier.width(6.dp))
        Text("Try again")
    }
}

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    body: String,
    action: (@Composable () -> Unit)? = null
) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier.size(84.dp).clip(CircleShape).background(Surface2),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, tint = Green, modifier = Modifier.size(40.dp))
        }
        Spacer(Modifier.height(16.dp))
        Text(
            title,
            color = Color.White,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(6.dp))
        Text(body, color = Muted, fontSize = 14.sp, textAlign = TextAlign.Center)
        if (action != null) {
            Spacer(Modifier.height(16.dp))
            action()
        }
    }
}

@Composable
fun ShimmerList(rows: Int) {
    val transition = rememberInfiniteTransition(label = "shimmer")
    val alpha by transition.animateFloat(
        initialValue = 0.2f,
        targetValue = 0.55f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "shimmerAlpha"
    )
    Column {
        repeat(rows) {
            Row(
                Modifier.fillMaxWidth().padding(vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.White.copy(alpha = alpha))
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Box(
                        Modifier
                            .fillMaxWidth(0.7f)
                            .height(14.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color.White.copy(alpha = alpha))
                    )
                    Spacer(Modifier.height(8.dp))
                    Box(
                        Modifier
                            .fillMaxWidth(0.4f)
                            .height(12.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color.White.copy(alpha = alpha))
                    )
                }
            }
        }
    }
}

@Composable
fun HomeScreen(
    trending: List<Track>,
    loaded: Boolean,
    history: List<Track>,
    onRetry: () -> Unit,
    onPlay: (Int) -> Unit,
    onPlayHistory: (Int) -> Unit,
    onAdd: (Track) -> Unit
) {
    val tintTarget = rememberArtTint(trending.firstOrNull()?.artwork)
    val tint by animateColorAsState(targetValue = tintTarget, animationSpec = tween(900), label = "homeTint")

    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(tint, Bg, Bg)))
    ) {
        LazyColumn(contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BarsLogo(unit = 22.dp)
                    Spacer(Modifier.width(10.dp))
                    Text("BEATIX", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Black, letterSpacing = 3.sp)
                }
                Spacer(Modifier.height(18.dp))
                Text(greeting(), color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5f).sp)
                Text("What do you want to listen to?", color = Muted, fontSize = 14.sp)
                Spacer(Modifier.height(18.dp))
                HeroCard(track = trending.firstOrNull(), onPlay = { onPlay(0) })
                Spacer(Modifier.height(26.dp))
            }

            if (history.isNotEmpty()) {
                item {
                    SectionTitle("Recently played")
                    Spacer(Modifier.height(12.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        itemsIndexed(history.take(10)) { i, track ->
                            TrendCard(track) { onPlayHistory(i) }
                        }
                    }
                    Spacer(Modifier.height(28.dp))
                }
            }

            item {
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
                    trending.isEmpty() -> EmptyState(
                        icon = Icons.Rounded.Info,
                        title = "Couldn't load trending songs",
                        body = "Check your internet connection and try again.",
                        action = { RetryButton(onRetry) }
                    )
                    else -> LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        itemsIndexed(trending.take(10)) { i, track ->
                            StaggeredItem(i) { TrendCard(track) { onPlay(i) } }
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(30.dp))
                SectionTitle("Popular songs")
                Spacer(Modifier.height(8.dp))
            }
            if (!loaded) {
                item { ShimmerList(5) }
            }
            itemsIndexed(trending) { i, track ->
                StaggeredItem(i) {
                    TrackRow(track, number = i + 1, trailing = { AddButton { onAdd(track) } }) {
                        onPlay(i)
                    }
                }
            }
        }
    }
}

@Composable
fun HeroCard(track: Track?, onPlay: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(220.dp)
            .shadow(18.dp, RoundedCornerShape(26.dp))
            .clip(RoundedCornerShape(26.dp))
            .background(Card)
    ) {
        AsyncImage(
            model = rememberArtModel(track?.artwork),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xF2000000)), startY = 90f))
        )
        Column(Modifier.align(Alignment.BottomStart).padding(20.dp)) {
            Text(
                "START LISTENING",
                color = Green,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.5.sp
            )
            Spacer(Modifier.height(4.dp))
            Text(
                track?.title ?: "Find your music",
                color = Color.White,
                fontSize = 24.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                track?.artist ?: "Search any song to begin",
                color = Color(0xFFCFCFCF),
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (track != null) {
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = onPlay,
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(containerColor = Green, contentColor = Black)
                ) {
                    Icon(Icons.Rounded.PlayArrow, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Play", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun StaggeredItem(index: Int, content: @Composable () -> Unit) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(minOf(index, 12) * 45L)
        visible = true
    }
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(animationSpec = tween(350)) +
            slideInVertically(animationSpec = tween(350), initialOffsetY = { it / 3 })
    ) {
        content()
    }
}

@Composable
fun BarsLogo(unit: Dp, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "bars")
    val h1 by t.animateFloat(
        initialValue = 0.3f, targetValue = 1f,
        animationSpec = infiniteRepeatable(animation = tween(durationMillis = 520, easing = FastOutSlowInEasing), repeatMode = RepeatMode.Reverse),
        label = "b1"
    )
    val h2 by t.animateFloat(
        initialValue = 1f, targetValue = 0.35f,
        animationSpec = infiniteRepeatable(animation = tween(durationMillis = 680, easing = FastOutSlowInEasing), repeatMode = RepeatMode.Reverse),
        label = "b2"
    )
    val h3 by t.animateFloat(
        initialValue = 0.5f, targetValue = 1f,
        animationSpec = infiniteRepeatable(animation = tween(durationMillis = 460, easing = FastOutSlowInEasing), repeatMode = RepeatMode.Reverse),
        label = "b3"
    )
    val h4 by t.animateFloat(
        initialValue = 0.8f, targetValue = 0.3f,
        animationSpec = infiniteRepeatable(animation = tween(durationMillis = 600, easing = FastOutSlowInEasing), repeatMode = RepeatMode.Reverse),
        label = "b4"
    )
    Row(
        modifier = modifier.height(unit),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(unit / 6)
    ) {
        listOf(h1, h2, h3, h4).forEach { h ->
            Box(
                Modifier
                    .width(unit / 5)
                    .height(unit * h)
                    .clip(RoundedCornerShape(50))
                    .background(Green)
            )
        }
    }
}

@Composable
fun SearchScreen(
    query: String,
    onQuery: (String) -> Unit,
    onSubmit: () -> Unit,
    searches: List<String>,
    onPickSearch: (String) -> Unit,
    onClearSearches: () -> Unit,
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
            placeholder = { Text("Find songs or artists", color = Color(0xFF6A6A6A)) },
            leadingIcon = { Icon(Icons.Rounded.Search, null, tint = Color.Black) },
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
            keyboardActions = KeyboardActions(onSearch = { onSubmit() })
        )

        Spacer(Modifier.height(14.dp))

        when {
            searching -> ShimmerList(5)
            message != null -> EmptyState(
                icon = Icons.Rounded.Info,
                title = "Nothing to show",
                body = message,
                action = { RetryButton(onSubmit) }
            )
            results.isEmpty() -> {
                if (searches.isNotEmpty()) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Recent searches", color = Color.White, fontWeight = FontWeight.Bold)
                        TextButton(onClick = onClearSearches) {
                            Text("Clear", color = Muted)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(searches) { s ->
                            AssistChip(onClick = { onPickSearch(s) }, label = { Text(s) })
                        }
                    }
                } else {
                    EmptyState(
                        icon = Icons.Rounded.Search,
                        title = "Search for music",
                        body = "Try a song name, an artist, or a movie."
                    )
                }
            }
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
                section == 3 && !hasAudioPermission -> EmptyState(
                    icon = Icons.Rounded.MusicNote,
                    title = "Allow access to your songs",
                    body = "BEATIX needs permission to show the songs saved on your phone.",
                    action = {
                        Button(
                            onClick = onRequestAudio,
                            colors = ButtonDefaults.buttonColors(containerColor = Green, contentColor = Black)
                        ) {
                            Text("Allow access")
                        }
                    }
                )
                list.isEmpty() -> when (section) {
                    0 -> EmptyState(
                        icon = Icons.Rounded.FavoriteBorder,
                        title = "No liked songs yet",
                        body = "Tap the heart on the player to save songs here."
                    )
                    2 -> EmptyState(
                        icon = Icons.Rounded.PlayArrow,
                        title = "Nothing played yet",
                        body = "Songs you play will show up here."
                    )
                    else -> EmptyState(
                        icon = Icons.Rounded.MusicNote,
                        title = "No songs found",
                        body = "Songs saved on this phone will appear here."
                    )
                }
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
            Icon(Icons.Rounded.Add, null)
            Spacer(Modifier.width(6.dp))
            Text("New playlist")
        }
        Spacer(Modifier.height(12.dp))

        if (playlists.isEmpty()) {
            EmptyState(
                icon = Icons.Rounded.QueueMusic,
                title = "No playlists yet",
                body = "Create your first playlist and start building your own collection."
            )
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
                            Icon(Icons.Rounded.QueueMusic, null, tint = Green)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(p.name, color = Color.White, fontWeight = FontWeight.SemiBold)
                            Text("${p.tracks.size} songs", color = Muted, fontSize = 13.sp)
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
                Icon(Icons.Rounded.ArrowBack, "Back", tint = Color.White)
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
                Text("${playlist.tracks.size} songs", color = Muted, fontSize = 13.sp)
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Rounded.Delete, "Delete playlist", tint = Muted)
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = { onPlay(playlist.tracks, 0, false) },
                enabled = playlist.tracks.isNotEmpty(),
                colors = ButtonDefaults.buttonColors(containerColor = Green, contentColor = Black)
            ) {
                Icon(Icons.Rounded.PlayArrow, null)
                Spacer(Modifier.width(4.dp))
                Text("Play")
            }
            OutlinedButton(
                onClick = { onPlay(playlist.tracks, playlist.tracks.indices.random(), true) },
                enabled = playlist.tracks.isNotEmpty()
            ) {
                Icon(Icons.Rounded.Shuffle, null)
                Spacer(Modifier.width(4.dp))
                Text("Shuffle")
            }
        }

        Spacer(Modifier.height(12.dp))

        if (playlist.tracks.isEmpty()) {
            EmptyState(
                icon = Icons.Rounded.QueueMusic,
                title = "This playlist is empty",
                body = "Tap the + icon next to any song to add it here."
            )
        } else {
            LazyColumn(Modifier.weight(1f)) {
                itemsIndexed(playlist.tracks) { i, track ->
                    TrackRow(
                        track,
                        trailing = {
                            IconButton(onClick = { onRemove(track) }) {
                                Icon(Icons.Rounded.Close, "Remove", tint = Muted)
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
        title = { Text("New playlist", color = Color.White) },
        text = {
            TextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                placeholder = { Text("Playlist name") }
            )
        },
        confirmButton = {
            TextButton(onClick = { if (name.isNotBlank()) onCreate(name.trim()) }) {
                Text("Create", color = Green)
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
        title = { Text("Add to playlist", color = Color.White) },
        text = {
            if (playlists.isEmpty()) {
                Text("Create a playlist in Library first.", color = Muted)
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
            TextButton(onClick = onDismiss) { Text("Close", color = Green) }
        }
    )
}

@Composable
fun TrendCard(track: Track, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val scale by animateFloatAsState(targetValue = if (pressed) 0.95f else 1f, label = "pressCard")
    Column(
        Modifier
            .width(150.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clickable(interactionSource = src, indication = null, onClick = onClick)
    ) {
        AsyncImage(
            model = rememberArtModel(track.artwork),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(150.dp)
                .shadow(12.dp, RoundedCornerShape(16.dp))
                .clip(RoundedCornerShape(16.dp))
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
    val current = LocalCurrentUri.current
    val playing = current != null && current == track.uri
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val scale by animateFloatAsState(targetValue = if (pressed) 0.98f else 1f, label = "pressRow")

    Row(
        Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clickable(interactionSource = src, indication = null, onClick = onClick)
            .padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (number != null) {
            Box(Modifier.width(26.dp), contentAlignment = Alignment.Center) {
                if (playing) {
                    Icon(Icons.Rounded.Equalizer, null, tint = Green, modifier = Modifier.size(18.dp))
                } else {
                    Text("$number", color = Muted, fontSize = 14.sp)
                }
            }
        }
        AsyncImage(
            model = rememberArtModel(track.artwork),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(56.dp)
                .shadow(6.dp, RoundedCornerShape(12.dp))
                .clip(RoundedCornerShape(12.dp))
                .background(Card)
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                track.title,
                color = if (playing) Green else Color.White,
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
    var dragged by remember { mutableStateOf(0f) }

    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .shadow(14.dp, RoundedCornerShape(18.dp))
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xEB262626))
            .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(18.dp))
            .clickable(onClick = onOpen)
            .pointerInput(onOpen) {
                detectVerticalDragGestures(
                    onDragStart = { dragged = 0f },
                    onDragEnd = { if (dragged < -60f) onOpen() },
                    onDragCancel = { dragged = 0f },
                    onVerticalDrag = { change, amount ->
                        change.consume()
                        dragged += amount
                    }
                )
            }
    ) {
        Row(
            Modifier.fillMaxWidth().padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AsyncImage(
                model = rememberArtModel(now.artwork),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).background(Card)
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    now.title,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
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
                    if (now.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    null,
                    tint = Color.White,
                    modifier = Modifier.size(30.dp)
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
    onClose: () -> Unit
) {
    var drag by remember { mutableStateOf<Float?>(null) }
    var swipeDown by remember { mutableStateOf(0f) }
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

    Box(Modifier.fillMaxSize()) {
        AsyncImage(
            model = rememberArtModel(now.artwork),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().blur(90.dp)
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(listOf(animTint.copy(alpha = 0.7f), Color(0xEE121212), Bg))
                )
        )

        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Rounded.KeyboardArrowDown, "Close", tint = Color.White)
                }
                Spacer(Modifier.weight(1f))
                Text("NOW PLAYING", color = Muted, fontSize = 11.sp, letterSpacing = 1.5.sp)
                Spacer(Modifier.weight(1f))
                Spacer(Modifier.size(48.dp))
            }

            Spacer(Modifier.height(16.dp))

            AsyncImage(
                model = rememberArtModel(now.artwork),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .graphicsLayer {
                        scaleX = artScale
                        scaleY = artScale
                    }
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragStart = { swipeDown = 0f },
                            onDragEnd = { if (swipeDown > 120f) onClose() },
                            onDragCancel = { swipeDown = 0f },
                            onVerticalDrag = { change, amount ->
                                change.consume()
                                swipeDown += amount
                            }
                        )
                    }
                    .shadow(28.dp, RoundedCornerShape(18.dp))
                    .clip(RoundedCornerShape(18.dp))
                    .background(Card)
            )

            Spacer(Modifier.height(24.dp))

            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        now.title,
                        color = Color.White,
                        fontSize = 23.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        now.artist,
                        color = Color(0xFFCFCFCF),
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
                        if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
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
                        Icons.Rounded.Shuffle,
                        "Shuffle",
                        tint = if (now.shuffle) Green else Muted,
                        modifier = Modifier.size(26.dp)
                    )
                }
                IconButton(onClick = { controller?.seekToPrevious() }) {
                    Icon(Icons.Rounded.SkipPrevious, null, tint = Color.White, modifier = Modifier.size(40.dp))
                }
                Box(
                    Modifier
                        .size(76.dp)
                        .shadow(16.dp, CircleShape)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(Color.White, Color(0xFFDDDDDD))))
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            controller?.let { if (it.isPlaying) it.pause() else it.play() }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        if (now.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        null,
                        tint = Color.Black,
                        modifier = Modifier.size(40.dp)
                    )
                }
                IconButton(onClick = { controller?.seekToNext() }) {
                    Icon(Icons.Rounded.SkipNext, null, tint = Color.White, modifier = Modifier.size(40.dp))
                }
                IconButton(onClick = {
                    controller?.let { it.repeatMode = nextRepeat }
                }) {
                    Icon(
                        if (now.repeat == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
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
                        Icons.Rounded.Timer,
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
                TextButton(onClick = onAdd) {
                    Icon(Icons.Rounded.PlaylistAdd, null, tint = Muted, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Playlist", color = Muted)
                }
            }
        }
    }
}

