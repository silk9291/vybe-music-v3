package com.vybe.music

import android.app.Application
import android.content.ComponentName
import android.content.ContentUris
import android.content.Intent
import android.provider.OpenableColumns
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.runtime.*
import androidx.core.content.ContextCompat
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collect

private val android.content.Context.store by preferencesDataStore("vybe")
private val ADDED = stringSetPreferencesKey("added")
private val LISTS = stringSetPreferencesKey("playlists")
private val LIKED = stringSetPreferencesKey("liked")

class PlayerViewModel(app: Application) : AndroidViewModel(app) {
    var player by mutableStateOf<MediaController?>(null); private set
    private var local by mutableStateOf(emptyList<Track>())
    private var added by mutableStateOf(emptyList<Track>())
    private var online by mutableStateOf(emptyList<Track>())
    private var queue by mutableStateOf(emptyList<Track>())
    var playlists by mutableStateOf(emptyMap<String, List<String>>()); private set
    var status by mutableStateOf(""); private set
    val library get() = (added + local + demoTracks).distinctBy { it.id }
    val tracks get() = (library + online + queue).distinctBy { it.id }
    val results get() = online
    var liked by mutableStateOf(emptySet<String>()); private set
    var currentId by mutableStateOf<String?>(null); private set
    var playing by mutableStateOf(false); private set
    var shuffle by mutableStateOf(false); private set
    var repeat by mutableStateOf(Player.REPEAT_MODE_OFF); private set
    var speed by mutableStateOf(1f); private set
    var position by mutableStateOf(0L); private set
    var duration by mutableStateOf(0L); private set
    var error by mutableStateOf<String?>(null); private set

    private val future = MediaController.Builder(
        app, SessionToken(app, ComponentName(app, PlaybackService::class.java))
    ).buildAsync()

    init {
        future.addListener({ player = future.get() }, ContextCompat.getMainExecutor(app))
        viewModelScope.launch { app.store.data.collect { liked = it[LIKED] ?: emptySet()
            added = (it[ADDED] ?: emptySet()).map { row ->
                val p = row.split("\t")
                Track(p[0], p[1], p.getOrElse(2) { "Added by you" }, p[0])
            }.sortedBy { t -> t.title }
            playlists = (it[LISTS] ?: emptySet()).map { row -> row.split("\t") }.groupBy({ p -> p[0] }, { p -> p[1] }) } }
        viewModelScope.launch {
            while (isActive) {
                player?.let {
                    currentId = it.currentMediaItem?.mediaId
                    playing = it.isPlaying
                    shuffle = it.shuffleModeEnabled
                    repeat = it.repeatMode
                    speed = it.playbackParameters.speed
                    position = it.currentPosition
                    duration = it.duration.coerceAtLeast(0)
                    error = it.playerError?.let { "Couldn't play this track. Check your connection and tap it again." }
                }
                delay(300)
            }
        }
    }

    fun play(list: List<Track>, index: Int): Unit? = player?.run {
        queue = list
        setMediaItems(list.map {
            MediaItem.Builder().setMediaId(it.id)
                .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(Uri.parse(it.url)).build())
                .setMediaMetadata(MediaMetadata.Builder().setTitle(it.title).setArtist(it.artist).build())
                .build()
        }, index, 0L)
        prepare(); play()
    }

    fun toggle(): Unit? = player?.run { if (isPlaying) pause() else { prepare(); play() } }
    fun next() = player?.seekToNext()
    fun previous() = player?.seekToPrevious()
    fun seek(ms: Long) = player?.seekTo(ms)
    fun toggleShuffle() = player?.run { shuffleModeEnabled = !shuffleModeEnabled }
    fun cycleRepeat() = player?.run { repeatMode = (repeatMode + 1) % 3 }
    fun cycleSpeed() = player?.run { setPlaybackSpeed(if (speed >= 2f) 0.75f else speed + 0.25f) }

    suspend fun searchOnline(q: String) {
        online = emptyList()
        if (q.isBlank()) { status = ""; return }
        status = "Searching online…"
        try {
            online = withContext(Dispatchers.IO) { searchAudius(q.trim()) }
            status = if (online.isEmpty()) "No online results." else "From Audius"
        } catch (e: CancellationException) { throw e
        } catch (e: Exception) { status = "Online search failed. Check your connection or add an API key." }
    }

    private suspend fun keep(t: Track) {
        if (t.id.startsWith("https")) save(listOf("${t.url}\t${t.title}\t${t.artist}"))
    }

    fun addTo(name: String, t: Track) = viewModelScope.launch {
        val n = name.trim().replace('\t', ' ')
        if (n.isNotEmpty()) {
            keep(t)
            getApplication<Application>().store.edit { it[LISTS] = (it[LISTS] ?: emptySet()) + "$n\t${t.id}" }
        }
    }

    fun removeFrom(name: String, id: String?) = viewModelScope.launch {
        getApplication<Application>().store.edit {
            it[LISTS] = (it[LISTS] ?: emptySet()).filterNot { row ->
                if (id == null) row.startsWith("$name\t") else row == "$name\t$id"
            }.toSet()
        }
    }

    fun sleep(minutes: Int) {
        val app = getApplication<Application>()
        app.startService(Intent(app, PlaybackService::class.java).setAction("SLEEP").putExtra("minutes", minutes))
    }

    fun like(t: Track) = viewModelScope.launch {
        val id = t.id
        keep(t)
        getApplication<Application>().store.edit {
            val old = it[LIKED] ?: emptySet()
            it[LIKED] = if (id in old) old - id else old + id
        }
    }

    fun addFiles(uris: List<Uri>) = viewModelScope.launch {
        val resolver = getApplication<Application>().contentResolver
        val rows = withContext(Dispatchers.IO) {
            uris.map { uri ->
                runCatching { resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "My song"
                "$uri\t${name.substringBeforeLast('.')}"
            }
        }
        save(rows)
    }

    fun addLink(link: String) = viewModelScope.launch {
        val url = link.trim()
        if (url.startsWith("https://")) save(listOf("$url\t" + (Uri.parse(url).lastPathSegment ?: "Online song")))
    }

    private suspend fun save(rows: List<String>) {
        getApplication<Application>().store.edit { it[ADDED] = (it[ADDED] ?: emptySet()) + rows }
    }

    fun loadLocal() = viewModelScope.launch {
        val found = withContext(Dispatchers.IO) {
            val base = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            val out = mutableListOf<Track>()
            getApplication<Application>().contentResolver.query(
                base, arrayOf("_id", "title", "artist"), "is_music != 0", null, "title"
            )?.use {
                while (it.moveToNext()) {
                    val id = it.getLong(0)
                    out += Track("local$id", it.getString(1) ?: "Untitled", it.getString(2) ?: "Unknown artist",
                        ContentUris.withAppendedId(base, id).toString())
                }
            }
            out
        }
        this@PlayerViewModel.local = found
    }

    override fun onCleared() = MediaController.releaseFuture(future)
}
