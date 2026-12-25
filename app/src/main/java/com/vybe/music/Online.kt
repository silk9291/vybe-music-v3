package com.vybe.music

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import org.json.JSONObject

// Optional free key from https://api.audius.co/plans (never put a secret or bearer token here)
private const val API_KEY = ""
private const val BASE = "https://api.audius.co/v1/tracks"

fun searchAudius(q: String): List<Track> {
    val auth = "app_name=VybeMusic" + if (API_KEY.isEmpty()) "" else "&api_key=$API_KEY"
    val c = URL("$BASE/search?query=${URLEncoder.encode(q, "UTF-8")}&$auth").openConnection() as HttpURLConnection
    c.connectTimeout = 10000
    c.readTimeout = 10000
    try {
        val data = JSONObject(c.inputStream.bufferedReader().readText()).getJSONArray("data")
        return (0 until data.length()).map {
            val o = data.getJSONObject(it)
            val url = "$BASE/${o.getString("id")}/stream?$auth"
            Track(url, o.getString("title").replace('\t', ' '), o.getJSONObject("user").getString("name").replace('\t', ' '), url)
        }.distinctBy { it.id }
    } finally { c.disconnect() }
}
