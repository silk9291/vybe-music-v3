package com.vybe.music

data class Track(val id: String, val title: String, val artist: String, val url: String)

val demoTracks = (1..8).map {
    Track("demo$it", "SoundHelix Song $it", "T. Schürger", "https://www.soundhelix.com/examples/mp3/SoundHelix-Song-$it.mp3")
}

fun List<Track>.search(q: String) =
    filter { it.title.contains(q.trim(), true) || it.artist.contains(q.trim(), true) }
