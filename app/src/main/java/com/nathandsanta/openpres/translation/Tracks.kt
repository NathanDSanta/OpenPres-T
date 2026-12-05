package com.nathandsanta.openpres.translation

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * A translation channel the server offers: `live` while phones can listen to it. `language` is
 * the key to listen with; `lang` its language code (empty for another language, or a server
 * that doesn't say); `captions` says it has live text (what the interpreter says, written).
 */
data class Track(val language: String, val name: String, val live: Boolean, val lang: String = "", val captions: Boolean = false)

/** The server's translation tracks (/api/translation/tracks: no login needed). */
object Tracks {
    fun parse(json: String): List<Track> {
        val list = JSONObject(json).optJSONArray("tracks") ?: return emptyList()
        return (0 until list.length())
            .map { list.getJSONObject(it) }
            .map {
                Track(it.optString("language"), it.optString("name").ifEmpty { it.optString("language") }, it.optBoolean("live"), it.optString("lang"), it.optBoolean("captions"))
            }
            .filter { it.language.isNotEmpty() }
    }

    /** Speech: 24 kHz mono, a quarter of what music would need on the Wi-Fi. */
    fun listenUrl(server: String, language: String): String =
        "$server/api/translation/tracks/${URLEncoder.encode(language, "UTF-8")}/listen?rate=24000&mono=1"

    /** A channel's live text: a line of JSON per change (see LiveText). */
    fun textUrl(server: String, language: String): String =
        "$server/api/translation/tracks/${URLEncoder.encode(language, "UTF-8")}/text"

    /** The server's name, as its managers show it (on a background thread); null if it doesn't say. */
    fun serverName(server: String): String? = runCatching {
        val connection = URL("$server/api/server").openConnection() as HttpURLConnection
        connection.connectTimeout = 5_000
        connection.readTimeout = 5_000
        try {
            if (connection.responseCode != 200) return null
            JSONObject(connection.inputStream.bufferedReader().use { it.readText() }).optString("name").ifEmpty { null }
        } finally {
            connection.disconnect()
        }
    }.getOrNull()

    /** Asks the server (on a background thread). Throws when it can't be reached. */
    fun fetch(server: String): List<Track> {
        val connection = URL("$server/api/translation/tracks").openConnection() as HttpURLConnection
        connection.connectTimeout = 5_000
        connection.readTimeout = 5_000
        try {
            val code = connection.responseCode
            if (code == 404) throw IllegalStateException("this server has no translation (it needs a newer OpenPres)")
            if (code != 200) throw IllegalStateException("the server answered $code")
            return parse(connection.inputStream.bufferedReader().use { it.readText() })
        } finally {
            connection.disconnect()
        }
    }
}
