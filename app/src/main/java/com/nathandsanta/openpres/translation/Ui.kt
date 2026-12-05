package com.nathandsanta.openpres.translation

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.sin

/**
 * OpenPres's colours and the app's views, in the style of the apps people already know: lists
 * like a chat app's, round pictures with a ring while a channel is live, a player like a music
 * app's. The app uses no extra libraries.
 */
object Ui {
    val BACKGROUND = Color.parseColor("#0F0E14")
    val SURFACE = Color.parseColor("#17161F")
    val CARD = Color.parseColor("#1B1A24")
    val BORDER = Color.parseColor("#2E2C3B")
    val DIVIDER = Color.parseColor("#22212C")
    val TEXT = Color.parseColor("#ECEBF5")
    val MUTED = Color.parseColor("#A19FB3")
    val ACCENT = Color.parseColor("#8B72FF")
    val ACCENT_SOFT = Color.parseColor("#2B2448")
    val LIVE = Color.parseColor("#FF4D5E")
    val ERROR = Color.parseColor("#FF9AA6")

    /** The ring around a channel that's on now. */
    private val RING = intArrayOf(
        Color.parseColor("#8B72FF"),
        Color.parseColor("#D65CF0"),
        Color.parseColor("#FF7A6B"),
        Color.parseColor("#FFB45C"),
        Color.parseColor("#8B72FF"),
    )

    fun Context.dp(value: Int): Int = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()

    fun rounded(context: Context, fill: Int, stroke: Int? = null, radius: Int = 12): GradientDrawable = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = context.dp(radius).toFloat()
        if (stroke != null) setStroke(context.dp(1), stroke)
    }

    fun oval(fill: Int): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(fill)
    }

    /** Shows a touch on a view, within `shape`. */
    fun touchable(view: View, shape: Drawable? = null) {
        view.isClickable = true
        view.isFocusable = true
        view.foreground = RippleDrawable(ColorStateList.valueOf(Color.argb(40, 255, 255, 255)), null, shape ?: GradientDrawable().apply { setColor(Color.WHITE) })
    }

    fun text(context: Context, value: CharSequence, size: Float = 15f, color: Int = TEXT, bold: Boolean = false): TextView = TextView(context).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    /** A pill-shaped button: filled for the main action. */
    fun button(context: Context, label: CharSequence, primary: Boolean = false, onClick: () -> Unit): Button = Button(context).apply {
        text = label
        isAllCaps = false
        textSize = 15f
        typeface = Typeface.DEFAULT_BOLD
        stateListAnimator = null
        setTextColor(if (primary) Color.WHITE else TEXT)
        background = rounded(context, if (primary) ACCENT else CARD, if (primary) null else BORDER, radius = 24)
        setPadding(context.dp(20), 0, context.dp(20), 0)
        minHeight = context.dp(48)
        setOnClickListener { onClick() }
    }

    /** A round button with an icon: filled for play/stop, an outline in lists. */
    fun roundButton(context: Context, icon: Int, size: Int, filled: Boolean, description: CharSequence, onClick: () -> Unit): ImageView = ImageView(context).apply {
        setImageResource(icon)
        imageTintList = ColorStateList.valueOf(if (filled) Color.WHITE else ACCENT)
        background = if (filled) oval(ACCENT) else GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.TRANSPARENT)
            setStroke(context.dp(2), ACCENT)
        }
        val pad = context.dp(size) / 4
        setPadding(pad, pad, pad, pad)
        contentDescription = description
        touchable(this, oval(Color.WHITE))
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(context.dp(size), context.dp(size))
    }

    /**
     * A round picture with a short label (a language code, a server's initial). While `live`,
     * a coloured ring goes around it, on the `behind` colour.
     */
    fun avatar(context: Context, label: String, size: Int, live: Boolean, behind: Int = BACKGROUND): FrameLayout = FrameLayout(context).apply {
        val ring = context.dp(if (size >= 72) 3 else 2)
        if (live) {
            background = LayerDrawable(
                arrayOf(
                    GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, RING).apply {
                        shape = GradientDrawable.OVAL
                        gradientType = GradientDrawable.SWEEP_GRADIENT
                    },
                    oval(behind),
                ),
            ).apply { setLayerInset(1, ring, ring, ring, ring) }
        }
        val inset = if (live) ring * 2 else 0
        addView(
            TextView(context).apply {
                text = label
                gravity = Gravity.CENTER
                textSize = size * 0.3f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(TEXT)
                background = oval(ACCENT_SOFT)
            },
            FrameLayout.LayoutParams(context.dp(size) - 2 * inset, context.dp(size) - 2 * inset, Gravity.CENTER),
        )
        layoutParams = LinearLayout.LayoutParams(context.dp(size), context.dp(size))
    }

    /** A channel's picture label: its language code, or its name's first letters. */
    fun initials(code: String, name: String): String =
        code.takeIf { it.isNotBlank() }?.uppercase()?.take(3)
            ?: name.split(' ').filter { it.isNotBlank() }.take(2).joinToString("") { it.take(1) }.uppercase().ifEmpty { "?" }

    /** A small coloured label, like a video app's LIVE. */
    fun pill(context: Context, label: CharSequence, color: Int): TextView = TextView(context).apply {
        text = label
        textSize = 11f
        typeface = Typeface.DEFAULT_BOLD
        letterSpacing = 0.06f
        setTextColor(Color.WHITE)
        background = rounded(context, color, radius = 4)
        setPadding(context.dp(6), context.dp(2), context.dp(6), context.dp(2))
    }

    /** The name of a part of a screen, above it. */
    fun section(context: Context, label: CharSequence): TextView = text(context, label, 13f, MUTED, bold = true).apply {
        letterSpacing = 0.04f
        setPadding(context.dp(20), context.dp(20), context.dp(20), context.dp(8))
    }

    fun divider(context: Context, indent: Int = 0): View = View(context).apply {
        setBackgroundColor(DIVIDER)
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1).apply { marginStart = context.dp(indent) }
    }

    /** The top of a screen: a title, a smaller line under it, and an action on the right. */
    fun appBar(context: Context, title: CharSequence, subtitle: CharSequence, action: View? = null): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setBackgroundColor(SURFACE)
        setPadding(context.dp(20), context.dp(20), context.dp(12), context.dp(16))
        val titles = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(text(context, title, 22f, bold = true).apply { tag = "title" })
            addView(text(context, subtitle, 13f, MUTED).apply { tag = "subtitle" })
        }
        addView(titles, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        if (action != null) addView(action)
    }

    /** A row of a list: a picture, a name, a line under it and something on the right. */
    fun listRow(context: Context, picture: View, title: CharSequence, detail: CharSequence, trailing: View?, onClick: (() -> Unit)?): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(context.dp(20), context.dp(12), context.dp(16), context.dp(12))
            minimumHeight = context.dp(72)
            addView(picture)
            val texts = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(context.dp(16), 0, context.dp(12), 0)
                addView(text(context, title, 17f, bold = true).apply { maxLines = 1 })
                addView(text(context, detail, 14f, MUTED).apply { maxLines = 2 })
            }
            addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            if (trailing != null) addView(trailing)
            if (onClick != null) {
                touchable(this)
                setOnClickListener { onClick() }
            }
        }
}

/** Three bars that move while something plays, like a music app's "now playing". */
class LiveBars(context: Context) : View(context) {
    var playing = false
        set(value) {
            field = value
            invalidate()
        }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Ui.ACCENT }

    override fun onDraw(canvas: Canvas) {
        val seconds = android.os.SystemClock.uptimeMillis() / 1000.0
        val bar = width / 5f
        for (i in 0 until 3) {
            val level = if (playing) 0.3 + 0.7 * abs(sin(seconds * (2.3 + i * 0.8) + i * 1.7)) else 0.3
            val top = height - (height * level).toFloat()
            val x = bar * i * 2
            canvas.drawRoundRect(x, top, x + bar, height.toFloat(), bar / 2, bar / 2, paint)
        }
        // About 16 pictures a second is enough, and light on cheap phones.
        if (playing) postInvalidateDelayed(60)
    }
}
