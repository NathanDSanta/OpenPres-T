package com.nathandsanta.openpres.translation

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import com.nathandsanta.openpres.translation.Ui.dp

/**
 * The first screen: the OpenPres servers on the network, or a typed address. The server used
 * last opens by itself, so a phone handed out at the door only needs opening: a found one at
 * its address of today (found by its id: the computer's address can change), else at the
 * address used last.
 */
class MainActivity : Activity() {
    private lateinit var discovery: Discovery
    private lateinit var list: LinearLayout
    private lateinit var empty: LinearLayout
    private lateinit var error: TextView
    private val prefs by lazy { getSharedPreferences("openpres", Context.MODE_PRIVATE) }
    private val main = Handler(Looper.getMainLooper())
    /** The server used last, while it's being looked for on the network (its id). */
    private var reopening: String? = null
    private var reopenAt: String? = null
    private val reopenAnyway = Runnable {
        val address = reopenAt
        if (reopening != null && address != null) {
            reopening = null
            open(address, remember = false)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Opening the app opens the server used last; Back from it comes here to choose another.
        var last = prefs.getString(LAST_SERVER, null)
        if (last != null && Addresses.isIpv6(last)) {
            // Saved by 0.1.0, which could take a server's IPv6 address: servers listen on IPv4.
            prefs.edit().remove(LAST_SERVER).remove(LAST_SERVER_ID).apply()
            last = null
        }
        val lastId = prefs.getString(LAST_SERVER_ID, null)
        Updates.start(last)
        if (last != null && savedInstanceState == null) {
            if (lastId.isNullOrEmpty()) {
                open(last, remember = false)
            } else {
                reopening = lastId
                reopenAt = last
                main.postDelayed(reopenAnyway, REOPEN_WAIT_MS)
            }
        }

        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(Ui.appBar(this, getString(R.string.app_name), getString(R.string.choose_server)))

        // The servers found on the Wi-Fi, as a list (usually one: it opens by itself).
        content.addView(Ui.section(this, getString(R.string.on_this_wifi)))
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(list)
        empty = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(12))
            addView(
                ProgressBar(context).apply { indeterminateTintList = ColorStateList.valueOf(Ui.ACCENT) },
                LinearLayout.LayoutParams(dp(24), dp(24)),
            )
            addView(Ui.text(context, getString(R.string.looking), 14f, Ui.MUTED).apply { setPadding(dp(12), 0, 0, 0) })
        }
        content.addView(empty)

        // The field and the button are as tall as each other, with room for the text at any
        // font size; the explanation goes above, so the field only holds an address.
        content.addView(Ui.section(this, getString(R.string.address_label)))
        val address = EditText(this).apply {
            hint = getString(R.string.address_hint)
            textSize = 16f
            setTextColor(Ui.TEXT)
            setHintTextColor(Ui.MUTED)
            background = Ui.rounded(context, Ui.CARD, Ui.BORDER, radius = 24)
            setPadding(dp(18), dp(12), dp(18), dp(12))
            minHeight = dp(FIELD_HEIGHT)
            isSingleLine = true
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_GO
            setText(prefs.getString(LAST_SERVER, "")?.removePrefix("http://"))
        }
        val connect = { connectTo(address.text.toString()) }
        address.setOnEditorActionListener { _, action, event ->
            val enter = action == EditorInfo.IME_ACTION_GO || (event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)
            if (enter) connect()
            enter
        }
        val typed = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), 0, dp(20), 0)
            addView(address, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(
                Ui.button(context, getString(R.string.connect), primary = true) { connect() }.apply { minHeight = dp(FIELD_HEIGHT) },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.MATCH_PARENT).apply { marginStart = dp(8) },
            )
        }
        content.addView(typed)
        error = Ui.text(this, "", 14f, Ui.ERROR).apply { setPadding(dp(20), dp(8), dp(20), 0) }
        content.addView(error)
        content.addView(Ui.text(this, getString(R.string.server_note), 13f, Ui.MUTED).apply { setPadding(dp(20), dp(24), dp(20), dp(24)) })

        setContentView(ScrollView(this).apply {
            setBackgroundColor(Ui.BACKGROUND)
            isFillViewport = true
            addView(content)
        })
        window.statusBarColor = Ui.SURFACE
        window.navigationBarColor = Ui.BACKGROUND
        discovery = Discovery(this) { show(it) }
    }

    override fun onResume() {
        super.onResume()
        discovery.start()
        Updates.resumed(this)
    }

    override fun onPause() {
        discovery.stop()
        Updates.paused(this)
        super.onPause()
    }

    private fun show(servers: List<FoundServer>) {
        reopening?.let { id ->
            servers.firstOrNull { it.id == id }?.let {
                reopening = null
                main.removeCallbacks(reopenAnyway)
                open(it.address, id = it.id)
            }
        }
        list.removeAllViews()
        empty.visibility = if (servers.isEmpty()) View.VISIBLE else View.GONE
        for ((i, s) in servers.withIndex()) {
            val detail = listOf(s.address.removePrefix("http://"), s.version.takeIf { it.isNotEmpty() }?.let { "OpenPres $it" }).filterNotNull().joinToString(" · ")
            val arrow = ImageView(this).apply {
                setImageResource(R.drawable.ic_chevron)
                imageTintList = ColorStateList.valueOf(Ui.MUTED)
                layoutParams = LinearLayout.LayoutParams(dp(22), dp(22))
            }
            if (i > 0) list.addView(Ui.divider(this, indent = 84))
            list.addView(Ui.listRow(this, Ui.avatar(this, Ui.initials("", s.name), 48, live = false), s.name, detail, arrow) { open(s.address, id = s.id) })
        }
    }

    private fun connectTo(typed: String) {
        if (Addresses.isIpv6(typed)) {
            error.text = getString(R.string.ipv6_address)
            return
        }
        val address = Addresses.normalize(typed)
        if (address == null) {
            error.text = getString(R.string.not_an_address)
            return
        }
        error.text = ""
        open(address)
    }

    /** `id`: a found server's (it finds the server again when its address changes). */
    private fun open(address: String, remember: Boolean = true, id: String? = null) {
        // Chosen by hand before the server used last turned up: that's the one.
        reopening = null
        main.removeCallbacks(reopenAnyway)
        if (remember) {
            val edit = prefs.edit().putString(LAST_SERVER, address)
            if (id.isNullOrEmpty()) edit.remove(LAST_SERVER_ID) else edit.putString(LAST_SERVER_ID, id)
            edit.apply()
        }
        val serverId = id ?: prefs.getString(LAST_SERVER_ID, null).takeIf { !remember }
        startActivity(
            Intent(this, ListenActivity::class.java)
                .putExtra(ListenActivity.EXTRA_ADDRESS, address)
                .putExtra(ListenActivity.EXTRA_ID, serverId),
        )
    }

    override fun onDestroy() {
        main.removeCallbacks(reopenAnyway)
        super.onDestroy()
    }

    companion object {
        const val LAST_SERVER = "lastServer"
        const val LAST_SERVER_ID = "lastServerId"
        /** How long the app looks for the server used last before opening its saved address. */
        private const val REOPEN_WAIT_MS = 3_000L
        /** The address field's and the Connect button's height (dp). */
        private const val FIELD_HEIGHT = 52
    }
}
