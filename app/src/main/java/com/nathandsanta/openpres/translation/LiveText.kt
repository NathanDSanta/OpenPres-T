package com.nathandsanta.openpres.translation

import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * What's said on a channel with live text: finished lines, the line in progress (`text`, its
 * words won't change) and its newest words (`partial`, they still may). The server numbers
 * the lines and sends the last few with every change; `merge` adds those past the ones kept.
 */
data class Transcript(val done: Long = 0, val lines: List<String> = emptyList(), val text: String = "", val partial: String = "") {
    /** The line in progress, as it sounds now. */
    val current: String get() = (text + partial).trim()

    fun merge(json: JSONObject): Transcript {
        val done = json.optLong("done")
        val list = json.optJSONArray("lines")
        val sent = if (list == null) emptyList() else (0 until list.length()).map { list.optString(it) }
        // The first line sent is number `done - sent.size + 1`; the ones kept go up to `this.done`.
        val lines = if (done < this.done) {
            // The server started over.
            sent
        } else {
            val known = (this.done - (done - sent.size)).coerceIn(0, sent.size.toLong()).toInt()
            this.lines + sent.drop(known)
        }
        return Transcript(done, lines.takeLast(KEEP), json.optString("text"), json.optString("partial"))
    }

    companion object {
        /** Lines kept on the phone. */
        const val KEEP = 100
    }
}

/**
 * Follows a channel's live text while the screen shows it: reads the server's lines of JSON,
 * reconnects after a drop (the server sends the last lines again), and calls `onChange` on the
 * main thread with the whole transcript.
 */
class LiveText(private val server: String, private val key: String, private val onChange: (Transcript) -> Unit) {
    @Volatile private var running = true
    @Volatile private var connection: HttpURLConnection? = null
    private var transcript = Transcript()
    private val main = Handler(Looper.getMainLooper())
    private val thread = Thread({ run() }, "openpres-text").apply { start() }

    /** Who it follows: a server's channel. */
    val follows: String get() = "$server $key"

    private fun run() {
        while (running) {
            try {
                follow()
            } catch (e: IOException) {
                // Wi-Fi drop, or the channel stopped having text: try again.
            } catch (e: org.json.JSONException) {
                // Not what was expected: try again.
            }
            try {
                Thread.sleep(3_000)
            } catch (e: InterruptedException) {
                return
            }
        }
    }

    private fun follow() {
        val c = URL(Tracks.textUrl(server, key)).openConnection() as HttpURLConnection
        connection = c
        c.connectTimeout = 5_000
        // An empty line comes every 10 seconds of silence: none for this long, the connection's gone.
        c.readTimeout = 25_000
        try {
            if (c.responseCode != 200) throw IOException("the server answered ${c.responseCode}")
            c.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                while (running) {
                    val line = reader.readLine() ?: break
                    if (line.isBlank()) continue
                    val next = transcript.merge(JSONObject(line))
                    transcript = next
                    main.post { if (running) onChange(next) }
                }
            }
        } finally {
            c.disconnect()
            connection = null
        }
    }

    fun stop() {
        running = false
        connection?.disconnect()
        thread.interrupt()
    }
}
