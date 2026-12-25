package com.vybe.music

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Pink = Color(0xFFFF5C8A)
private fun tint(id: String) = Color.hsv((id.hashCode().mod(360)).toFloat(), 0.65f, 0.95f)

class MainActivity : ComponentActivity() {
    private val vm: PlayerViewModel by viewModels()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(darkColorScheme(primary = Pink, background = Color.Black, surface = Color.Black)) {
                Surface(Modifier.fillMaxSize()) { App(vm) }
            }
        }
    }
}

@Composable
fun Art(t: Track, modifier: Modifier) = Box(
    modifier.clip(RoundedCornerShape(8.dp)).background(Brush.linearGradient(listOf(tint(t.id), Color(0xFF1B1030)))),
    Alignment.Center
) { Text(t.title.take(1).uppercase(), fontSize = 24.sp, fontWeight = FontWeight.Black) }

@Composable
fun Btn(icon: ImageVector, label: String, active: Boolean = false, onClick: () -> Unit) =
    IconButton(onClick) { Icon(icon, label, tint = if (active) Pink else Color.White) }

@Composable
fun App(vm: PlayerViewModel) {
    var tab by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var full by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) vm.loadLocal() }
    var mine by remember { mutableStateOf(false) }
    var linking by remember { mutableStateOf(false) }
    var link by remember { mutableStateOf("") }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { vm.addFiles(it) }
    var picking by remember { mutableStateOf<Track?>(null) }
    var newName by remember { mutableStateOf("") }
    var open by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(query) { kotlinx.coroutines.delay(600); vm.searchOnline(query) }
    val current = vm.tracks.find { it.id == vm.currentId }
    BackHandler(full) { full = false }

    Box {
        Scaffold(bottomBar = {
            Column {
                current?.let { t ->
                    LinearProgressIndicator({ vm.position.toFloat() / vm.duration.coerceAtLeast(1) }, Modifier.fillMaxWidth().height(2.dp))
                    Row(Modifier.fillMaxWidth().background(Color(0xFF141414)).clickable { full = true }.padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Art(t, Modifier.size(44.dp))
                        Text(t.title, Modifier.weight(1f).padding(start = 12.dp), maxLines = 1)
                        Btn(if (vm.playing) Icons.Default.Pause else Icons.Default.PlayArrow, "Play or pause") { vm.toggle() }
                        Btn(Icons.Default.SkipNext, "Next") { vm.next() }
                    }
                }
                NavigationBar(containerColor = Color.Black) {
                    listOf("Home" to Icons.Default.Home, "Search" to Icons.Default.Search,
                        "Liked" to Icons.Default.Favorite,
                        "Playlists" to Icons.Default.LibraryMusic).forEachIndexed { i, (name, icon) ->
                        NavigationBarItem(tab == i, { tab = i }, { Icon(icon, null) }, label = { Text(name) })
                    }
                }
            }
        }) { pad ->
            val list = when (tab) {
                1 -> (vm.library.search(query) + vm.results).distinctBy { it.id }
                2 -> vm.tracks.filter { it.id in vm.liked }
                3 -> vm.playlists[open].orEmpty().mapNotNull { id -> vm.tracks.find { it.id == id } }
                else -> if (mine) vm.library.filterNot { it.id.startsWith("demo") } else vm.library
            }
            Column(Modifier.padding(pad).fillMaxSize()) {
                Text(listOf("VYBE", "Search", "Liked songs", "Playlists")[tab], Modifier.padding(20.dp),
                    fontSize = 34.sp, fontWeight = FontWeight.Black)
                vm.error?.let { Text(it, Modifier.padding(horizontal = 20.dp), color = Pink) }
                if (tab == 0) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    Arrangement.spacedBy(8.dp)) {
                    FilterChip(!mine, { mine = false }, { Text("All") })
                    FilterChip(mine, { mine = true }, { Text("My music") })
                    AssistChip({ pick.launch(arrayOf("audio/*")) }, { Text("Add songs") })
                    AssistChip({ ask.launch(if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
                        else Manifest.permission.READ_EXTERNAL_STORAGE) }, { Text("Scan phone") })
                    AssistChip({ linking = true }, { Text("Add link") })
                }
                if (tab == 1) OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                    placeholder = { Text("Song or artist") }, singleLine = true)
                if (tab == 1) Text(vm.status, Modifier.padding(horizontal = 20.dp))
                if (tab == 3) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    Arrangement.spacedBy(8.dp)) {
                    vm.playlists.keys.sorted().forEach { n -> FilterChip(open == n, { open = n }, { Text(n) }) }
                }
                if (tab == 3) open?.takeIf { it in vm.playlists }?.let { n ->
                    TextButton({ vm.removeFrom(n, null); open = null }) { Text("Delete playlist") }
                }
                if (list.isEmpty()) Text(if (tab == 3) "Pick a playlist, or tap + beside a song to make one." else if (tab == 2) "Tap a heart to save a song here." else "No songs yet. Tap Add songs on Home.",
                    Modifier.padding(20.dp))
                LazyColumn {
                    if (tab == 0 && list.isNotEmpty()) item {
                        Text("Quick picks", Modifier.padding(16.dp), fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            itemsIndexed(list.take(10)) { i, t ->
                                Column(Modifier.width(150.dp).clickable { vm.play(list, i) }) {
                                    Art(t, Modifier.size(150.dp))
                                    Text(t.title, maxLines = 1)
                                }
                            }
                        }
                    }
                    itemsIndexed(list, key = { _, t -> t.id }) { i, t ->
                        ListItem(
                            headlineContent = { Text(t.title, color = if (t.id == vm.currentId) Pink else Color.White) },
                            supportingContent = { Text(t.artist) },
                            leadingContent = { Art(t, Modifier.size(52.dp)) },
                            trailingContent = {
                                Row {
                                    Btn(if (t.id in vm.liked) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                        "Like", t.id in vm.liked) { vm.like(t) }
                                    if (tab == 3) Btn(Icons.Default.Close, "Remove from playlist") { open?.let { vm.removeFrom(it, t.id) } }
                                    else Btn(Icons.Default.Add, "Add to playlist") { picking = t }
                                }
                            },
                            modifier = Modifier.clickable { vm.play(list, i) }
                        )
                    }
                }
            }
        }
        picking?.let { t ->
            AlertDialog(
                onDismissRequest = { picking = null },
                title = { Text("Add to playlist") },
                text = {
                    Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
                        vm.playlists.keys.sorted().forEach { n -> TextButton({ vm.addTo(n, t); picking = null }) { Text(n) } }
                        OutlinedTextField(newName, { newName = it }, placeholder = { Text("New playlist name") })
                    }
                },
                confirmButton = { TextButton({ vm.addTo(newName, t); newName = ""; picking = null }) { Text("Create and add") } }
            )
        }
        if (linking) AlertDialog(
            onDismissRequest = { linking = false },
            title = { Text("Add a song link") },
            text = { OutlinedTextField(link, { link = it }, placeholder = { Text("https://…/song.mp3") }) },
            confirmButton = { TextButton({ vm.addLink(link); link = ""; linking = false }) { Text("Add song") } }
        )
        AnimatedVisibility(full && current != null, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
            current?.let { NowPlaying(vm, it) { full = false } }
        }
    }
}

@Composable
fun NowPlaying(vm: PlayerViewModel, t: Track, close: () -> Unit) {
    var drag by remember { mutableStateOf<Float?>(null) }
    fun time(ms: Long) = "%d:%02d".format(ms / 60000, ms / 1000 % 60)
    Column(Modifier.fillMaxSize()
        .background(Brush.verticalGradient(listOf(tint(t.id).copy(alpha = .35f), Color.Black)))
        .background(Color.Black.copy(alpha = .3f))
        .clickable(enabled = true, onClick = {})
        .systemBarsPadding().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Btn(Icons.Default.KeyboardArrowDown, "Close player", onClick = close)
        Box(Modifier.weight(1f).fillMaxWidth().pointerInput(Unit) {
            var x = 0f
            detectHorizontalDragGestures(onDragStart = { x = 0f },
                onDragEnd = { if (x < -100) vm.next() else if (x > 100) vm.previous() }) { _, d -> x += d }
        }, Alignment.Center) {
            Crossfade(t, label = "art") { Art(it, Modifier.fillMaxWidth().aspectRatio(1f, true)) }
        }
        Text(t.title, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text(t.artist)
        Slider(drag ?: vm.position.toFloat(), { drag = it },
            valueRange = 0f..vm.duration.coerceAtLeast(1).toFloat(),
            onValueChangeFinished = { drag?.let { vm.seek(it.toLong()) }; drag = null })
        Text("${time(vm.position)} / ${time(vm.duration)}")
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
            Btn(Icons.Default.Shuffle, "Shuffle", vm.shuffle) { vm.toggleShuffle() }
            Btn(Icons.Default.SkipPrevious, "Previous") { vm.previous() }
            FilledIconButton({ vm.toggle() }, Modifier.size(72.dp), shape = CircleShape) {
                Icon(if (vm.playing) Icons.Default.Pause else Icons.Default.PlayArrow, "Play or pause")
            }
            Btn(Icons.Default.SkipNext, "Next") { vm.next() }
            Btn(if (vm.repeat == 1) Icons.Default.RepeatOne else Icons.Default.Repeat, "Repeat", vm.repeat != 0) { vm.cycleRepeat() }
        }
        TextButton({ vm.cycleSpeed() }) { Text("Speed ${vm.speed}x") }
        Row { listOf(15, 30, 60, 0).forEach { n -> TextButton({ vm.sleep(n) }) { Text(if (n == 0) "Timer off" else "Sleep ${n}m") } } }
    }
}
