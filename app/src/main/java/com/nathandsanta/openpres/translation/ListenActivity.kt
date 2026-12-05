package com.nathandsanta.openpres.translation

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.nathandsanta.openpres.translation.Ui.dp

/**
 * A server's translation channels, like a music app: the one playing on top, with a big Stop
 * (and its live text under it, like lyrics, when the channel has it), and the channels that are
 * on in a list below; tap one to listen. It keeps playing with the
 * screen off and from the notification; the phone's volume buttons set the volume. When the
 * server can't be reached, it's looked for on the network: if its address changed, it moves
 * there.
 */
class ListenActivity : Activity() {
    private lateinit var address: String
    private var serverId: String? = null
    private var serverName: String? = null
    private var discovery: Discovery? = null
    private lateinit var title: TextView
    private lateinit var subtitle: TextView
    private lateinit var player: LinearLayout
    private lateinit var textCard: LinearLayout
    private lateinit var textBody: TextView
    private var liveText: LiveText? = null
    private var transcript = Transcript()
    private val prefs by lazy { getSharedPreferences("openpres", MODE_PRIVATE) }
    private lateinit var channels: TextView
    private lateinit var list: LinearLayout
    private lateinit var info: TextView
    private val main = Handler(Looper.getMainLooper())
    private var tracks: List<Track> = emptyList()
    private var problem = ""
    private var shown: ListenService.Status? = null
    private var visible = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        address = intent.getStringExtra(EXTRA_ADDRESS) ?: return finish()
        serverId = intent.getStringExtra(EXTRA_ID)?.takeIf { it.isNotEmpty() }
        volumeControlStream = AudioManager.STREAM_MUSIC

        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val change = Ui.text(this, getString(R.string.other_server), 14f, Ui.ACCENT, bold = true).apply {
            setPadding(dp(12), dp(10), dp(12), dp(10))
            Ui.touchable(this, Ui.rounded(context, Ui.CARD, radius = 20))
            setOnClickListener {
                ListenService.stop(this@ListenActivity)
                finish()
            }
        }
        val bar = Ui.appBar(this, getString(R.string.app_name), address.removePrefix("http://"), change)
        title = bar.findViewWithTag("title")
        subtitle = bar.findViewWithTag("subtitle")
        content.addView(bar)
        player = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            visibility = View.GONE
        }
        content.addView(player, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            setMargins(dp(16), dp(16), dp(16), 0)
        })
        textCard = textCard()
        content.addView(textCard, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            setMargins(dp(16), dp(12), dp(16), 0)
        })
        channels = Ui.section(this, getString(R.string.channels))
        content.addView(channels)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(list)
        info = Ui.text(this, getString(R.string.looking_for_tracks), 15f, Ui.MUTED).apply {
            gravity = Gravity.CENTER
            setPadding(dp(32), dp(48), dp(32), dp(48))
        }
        content.addView(info)
        content.addView(Ui.text(this, getString(R.string.volume_note), 13f, Ui.MUTED).apply {
            gravity = Gravity.CENTER
            setPadding(dp(32), dp(8), dp(32), dp(32))
        })

        setContentView(ScrollView(this).apply {
            setBackgroundColor(Ui.BACKGROUND)
            isFillViewport = true
            addView(content)
        })
        window.statusBarColor = Ui.SURFACE
        window.navigationBarColor = Ui.BACKGROUND
    }

    override fun onResume() {
        super.onResume()
        visible = true
        Updates.resumed(this)
        refresh()
        tick()
    }

    override fun onPause() {
        visible = false
        discovery?.stop()
        discovery = null
        follow(null)
        main.removeCallbacksAndMessages(null)
        Updates.paused(this)
        super.onPause()
    }

    /** Asks the server for its channels now, then every few seconds while the screen is open. */
    private fun refresh() {
        val server = address
        val askName = serverName == null
        Thread {
            val result = runCatching { Tracks.fetch(server) }
            val name = if (askName && result.isSuccess) Tracks.serverName(server) else null
            main.post {
                result.onSuccess {
                    tracks = it
                    problem = ""
                }.onFailure {
                    problem = getString(R.string.cant_reach, address.removePrefix("http://"), it.message ?: it.javaClass.simpleName)
                    lookForServer()
                }
                if (name != null) {
                    serverName = name
                    title.text = name
                }
                show()
                if (visible) main.postDelayed({ refresh() }, 5_000)
            }
        }.start()
    }

    /** The server, on the network: when it answers at another address now, that's used. */
    private fun lookForServer() {
        val id = serverId ?: return
        if (discovery != null || !visible) return
        discovery = Discovery(this) { servers ->
            val moved = servers.firstOrNull { it.id == id && it.address != address } ?: return@Discovery
            val old = address
            address = moved.address
            subtitle.text = address.removePrefix("http://")
            getSharedPreferences("openpres", MODE_PRIVATE).edit().putString(MainActivity.LAST_SERVER, address).apply()
            // Listening to it at the old address: go on at the new one.
            val status = ListenService.status
            if (status.listening && status.language != null && ListenService.server == old) {
                ListenService.start(this, address, Track(status.language, status.name ?: status.language, true))
            }
            refresh()
        }.also { it.start() }
    }

    /** What the player is doing, twice a second. */
    private fun tick() {
        if (!visible) return
        if (ListenService.status != shown) show()
        main.postDelayed({ tick() }, 500)
    }

    private fun show() {
        val status = ListenService.status
        shown = status
        val live = tracks.filter { it.live }
        val playing = live.firstOrNull { status.listening && status.language == it.language }
            ?: if (status.listening && status.language != null) Track(status.language, status.name ?: status.language, false) else null
        showPlayer(playing, status)
        follow(playing?.takeIf { it.captions })

        list.removeAllViews()
        for ((i, track) in live.withIndex()) {
            val now = status.listening && status.language == track.language
            val trailing: View = if (now) {
                LiveBars(this).apply {
                    this.playing = true
                    layoutParams = LinearLayout.LayoutParams(dp(22), dp(20)).apply { marginEnd = dp(12) }
                }
            } else {
                Ui.roundButton(this, R.drawable.ic_play, 44, filled = false, getString(R.string.listen_to, track.name)) { listen(track) }
            }
            val detail = listOfNotNull(
                getString(R.string.voice_and_text).takeIf { track.captions },
                getString(if (now) R.string.playing_now else R.string.tap_to_listen),
            ).joinToString(" · ")
            if (i > 0) list.addView(Ui.divider(this, indent = 84))
            list.addView(
                Ui.listRow(this, Ui.avatar(this, Ui.initials(track.lang, track.name), 48, live = true), track.name, detail, trailing) {
                    if (!now) listen(track)
                },
            )
        }
        channels.visibility = if (live.isEmpty()) View.GONE else View.VISIBLE
        info.text = when {
            problem.isNotEmpty() -> problem
            live.isEmpty() && tracks.isNotEmpty() -> getString(R.string.no_translation_now)
            live.isEmpty() -> getString(R.string.no_tracks)
            else -> ""
        }
        info.setTextColor(if (problem.isNotEmpty()) Ui.ERROR else Ui.MUTED)
        info.visibility = if (info.text.isEmpty()) View.GONE else View.VISIBLE
    }

    /** The channel playing, like a music app's player: its picture, its name, how it's going and Stop. */
    private fun showPlayer(track: Track?, status: ListenService.Status) {
        player.removeAllViews()
        if (track == null) {
            player.visibility = View.GONE
            return
        }
        player.visibility = View.VISIBLE
        player.background = Ui.rounded(this, Ui.CARD, radius = 20)
        player.setPadding(dp(20), dp(24), dp(20), dp(24))
        val heard = status.message == getString(R.string.listening_to, track.name)
        // Smaller when the text comes under it.
        player.addView(Ui.avatar(this, Ui.initials(track.lang, track.name), if (track.captions) 72 else 96, live = heard, behind = Ui.CARD))
        player.addView(Ui.text(this, track.name, 24f, bold = true).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(14), 0, dp(6))
        })
        val state = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        if (heard) {
            state.addView(Ui.pill(this, getString(R.string.live), Ui.LIVE))
            state.addView(LiveBars(this).apply {
                playing = true
                layoutParams = LinearLayout.LayoutParams(dp(18), dp(14)).apply { marginStart = dp(10) }
            })
        } else {
            state.addView(Ui.text(this, status.message, 14f, Ui.MUTED).apply { gravity = Gravity.CENTER })
        }
        player.addView(state)
        player.addView(
            Ui.roundButton(this, R.drawable.ic_stop, 72, filled = true, getString(R.string.stop_track, track.name)) { ListenService.stop(this) }.apply {
                layoutParams = LinearLayout.LayoutParams(dp(72), dp(72)).apply { topMargin = dp(20) }
            },
        )
    }

    /** The live text's card: a title, smaller and larger text, and the words. */
    private fun textCard(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        visibility = View.GONE
        background = Ui.rounded(context, Ui.CARD, radius = 20)
        setPadding(dp(20), dp(14), dp(12), dp(20))
        val head = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(Ui.text(context, getString(R.string.live_text), 13f, Ui.MUTED, bold = true), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(sizeButton("A−", getString(R.string.smaller_text), -2))
            addView(sizeButton("A+", getString(R.string.larger_text), 2))
        }
        addView(head)
        textBody = Ui.text(context, "", textSize(), Ui.TEXT).apply {
            setPadding(0, dp(8), dp(8), 0)
            setLineSpacing(0f, 1.2f)
        }
        addView(textBody)
    }

    private fun sizeButton(label: String, description: String, by: Int): TextView = Ui.text(this, label, 16f, Ui.TEXT, bold = true).apply {
        gravity = Gravity.CENTER
        contentDescription = description
        background = Ui.oval(Ui.SURFACE)
        Ui.touchable(this, Ui.oval(Ui.SURFACE))
        layoutParams = LinearLayout.LayoutParams(dp(44), dp(44)).apply { marginStart = dp(6) }
        setOnClickListener {
            val size = (textSize() + by).coerceIn(MIN_TEXT, MAX_TEXT)
            prefs.edit().putFloat(TEXT_SIZE, size).apply()
            textBody.textSize = size
        }
    }

    private fun textSize(): Float = prefs.getFloat(TEXT_SIZE, DEFAULT_TEXT)

    /** Follows the live text of the channel playing (none: stops following). */
    private fun follow(track: Track?) {
        val wanted = track?.let { "$address ${it.language}" }
        if (liveText?.follows == wanted && wanted != null) return
        liveText?.stop()
        liveText = null
        transcript = Transcript()
        if (track == null || !visible) {
            textCard.visibility = View.GONE
            return
        }
        textCard.visibility = View.VISIBLE
        showText()
        liveText = LiveText(address, track.language) {
            transcript = it
            showText()
        }
    }

    /** The last lines, faded, and the one being spoken, with its newest words lighter. */
    private fun showText() {
        val text = SpannableStringBuilder()
        val earlier = transcript.lines.takeLast(EARLIER_LINES)
        for (line in earlier) {
            if (text.isNotEmpty()) text.append("\n")
            text.append(line, ForegroundColorSpan(Ui.MUTED), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        if (transcript.current.isNotEmpty()) {
            if (text.isNotEmpty()) text.append("\n")
            val words = if (transcript.text.isEmpty()) transcript.partial.trimStart() else transcript.partial
            text.append(transcript.text.trimStart())
            text.append(words, ForegroundColorSpan(Ui.TEXT and 0x00FFFFFF or (0x99 shl 24)), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        if (text.isEmpty()) text.append(getString(R.string.text_waiting), ForegroundColorSpan(Ui.MUTED), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        textBody.text = text
    }

    private fun listen(track: Track) {
        // Android 13+: the notification (with its Stop button) needs permission; playing doesn't.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        ListenService.start(this, address, track)
        show()
    }

    companion object {
        const val EXTRA_ADDRESS = "address"
        const val EXTRA_ID = "id"
        private const val TEXT_SIZE = "textSize"
        private const val DEFAULT_TEXT = 22f
        private const val MIN_TEXT = 16f
        private const val MAX_TEXT = 36f
        /** Finished lines shown above the one being spoken. */
        private const val EARLIER_LINES = 3
    }
}
