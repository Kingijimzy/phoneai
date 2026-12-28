package com.phoneai.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.text.method.LinkMovementMethod
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** A round button with a drawn icon, so the composer does not depend on text labels. */
internal class IconButtonView(context: Context, glyph: Glyph, private val filled: Boolean, private val ghost: Boolean = false) : View(context) {
    enum class Glyph { PLUS, SEND, MIC, MORE }

    var glyph: Glyph = glyph
        set(v) {
            if (field != v) {
                field = v
                if (Motion.enabled(context)) {
                    animate().cancel(); scaleX = 0.72f; scaleY = 0.72f
                    animate().scaleX(1f).scaleY(1f).setDuration(Theme.MOTION_MEDIUM_MS.toLong()).setInterpolator(android.view.animation.OvershootInterpolator(2.2f)).start()
                }
                invalidate()
            }
        }

    private val bg = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val rect = RectF()

    init { isClickable = true; Motion.pressFeedback(this) }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val cx = w / 2f; val cy = h / 2f
        val s = minOf(w, h) * 0.2f
        bg.color = if (filled) Theme.SILVER else Theme.PANEL
        if (!ghost) c.drawRect(0f, 0f, w, h, bg)
        ink.color = if (filled) Theme.ON_ACCENT else Theme.TEXT
        if (!isEnabled) bg.alpha = 90
        if (!isEnabled) ink.alpha = 90
        ink.strokeWidth = minOf(w, h) * 0.055f
        ink.style = Paint.Style.STROKE
        when (glyph) {
            Glyph.PLUS -> { c.drawLine(cx - s, cy, cx + s, cy, ink); c.drawLine(cx, cy - s, cx, cy + s, ink) }
            Glyph.SEND -> {
                c.drawLine(cx, cy + s, cx, cy - s, ink)
                c.drawLine(cx - s * 0.85f, cy - s * 0.15f, cx, cy - s, ink); c.drawLine(cx + s * 0.85f, cy - s * 0.15f, cx, cy - s, ink)
            }
            Glyph.MIC -> {
                rect.set(cx - s * 0.5f, cy - s * 1.15f, cx + s * 0.5f, cy + s * 0.35f); c.drawRoundRect(rect, s * 0.5f, s * 0.5f, ink)
                rect.set(cx - s * 0.95f, cy - s * 0.55f, cx + s * 0.95f, cy + s * 0.85f); c.drawArc(rect, 20f, 140f, false, ink)
                c.drawLine(cx, cy + s * 0.85f, cx, cy + s * 1.2f, ink)
            }
            Glyph.MORE -> { ink.style = Paint.Style.FILL; for (i in -1..1) c.drawCircle(cx, cy + i * s * 0.75f, s * 0.16f, ink) }
        }
    }
}

/** Bottom composer: add (+) on the left, a rounded field, and one round button that is the mic when empty and send when there is text. */
internal class ComposerView(context: Context, acceptsImages: Boolean, hint: String) : LinearLayout(context) {
    val input = EditText(context)
    private val attach = IconButtonView(context, IconButtonView.Glyph.PLUS, false)
    private val action = IconButtonView(context, IconButtonView.Glyph.MIC, true)
    var onSend: () -> Unit = {}
    var onMic: () -> Unit = {}
    var onAttach: () -> Unit = {}
    var hasAttachment = false
        set(v) { field = v; refresh() }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    init {
        orientation = HORIZONTAL; gravity = Gravity.BOTTOM
        setPadding(dp(12), dp(8), dp(10), dp(12))
        setBackgroundColor(Theme.BG)
        // The prompt mark sits on its own line of the same monospace face as the transcript, so the
        // composer reads as the input line of the console rather than as a chat text box.
        addView(TextView(context).apply {
            text = Console.MARK_USER
            textSize = Console.SIZE_BODY
            setTextColor(Theme.SILVER)
            typeface = Typeface.create(Console.mono(), Typeface.BOLD)
        }, LayoutParams(dp(Console.GUTTER_DP), LayoutParams.WRAP_CONTENT).apply { gravity = Gravity.BOTTOM })
        if (acceptsImages) {
            addView(attach, LayoutParams(dp(44), dp(44)).apply { marginEnd = dp(6) })
            attach.contentDescription = "Attach an image"
            attach.setOnClickListener { onAttach() }
        }
        input.apply {
            this.hint = hint
            setTextColor(Theme.TEXT); setHintTextColor(Theme.MUTED)
            textSize = Console.SIZE_BODY
            typeface = Console.mono()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            maxLines = 5; minHeight = dp(Console.TOUCH_MIN_DP); gravity = Gravity.CENTER_VERTICAL
            // A terminal input has a rule above it, not a rounded pill around it.
            background = GradientDrawable().apply {
                setColor(Theme.BG)
                cornerRadius = dp(Console.CORNER_DP).toFloat()
                setStroke(Console.HAIRLINE_PX, Theme.LINE)
            }
            setHintTextColor(Theme.MUTED)
            setPadding(dp(8), dp(10), dp(8), dp(10))
            setOnFocusChangeListener { _, f ->
                (background as? GradientDrawable)?.setStroke(if (f) dp(1) else Console.HAIRLINE_PX, if (f) Theme.SILVER else Theme.LINE)
            }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { refresh() }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        addView(input, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        addView(action, LayoutParams(dp(40), dp(40)).apply { marginStart = dp(8); gravity = Gravity.BOTTOM })
        action.setOnClickListener { if (action.glyph == IconButtonView.Glyph.SEND) onSend() else onMic() }
        refresh()
    }

    private fun refresh() {
        val send = input.text.isNotBlank() || hasAttachment
        action.glyph = if (send) IconButtonView.Glyph.SEND else IconButtonView.Glyph.MIC
        action.contentDescription = if (send) "Send" else "Speak"
    }
}

/** Builds the different kinds of message cards used in the trading chat. */
internal object MessageCards {
    class Row(val mark: String?, val markColor: Int, val name: String, val detail: String)

    private fun dp(c: Context, v: Int) = (v * c.resources.displayMetrics.density).toInt()

    /** Text for one transcript line, on the shared monospace face and leading. */
    private fun line(c: Context, text: CharSequence, size: Float, color: Int, bold: Boolean = false): TextView =
        TextView(c).apply {
            this.text = text
            textSize = size
            setTextColor(color)
            typeface = if (bold) Typeface.create(Console.mono(), Typeface.BOLD) else Console.mono()
            setLineSpacing(Console.LINE_SPACING_EXTRA, Console.LINE_SPACING_MULT)
        }

    /** A body line inside a block: one monospace paragraph, opening on the gutter. */
    fun typed(c: Context, kind: ChatKinds.Kind, text: CharSequence): Pair<LinearLayout, TextView> {
        val body = line(c, text, Console.SIZE_BODY, Theme.TEXT).apply {
            setTextIsSelectable(true)
            movementMethod = LinkMovementMethod.getInstance()
        }
        return shell(c, kind, body) to body
    }

    /** A block of labelled rows: the setup check and the capability list. */
    fun rows(c: Context, kind: ChatKinds.Kind, title: String, rows: List<Row>): LinearLayout {
        val col = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        col.addView(line(c, title, Console.SIZE_BODY, Theme.TEXT, bold = true).apply { setPadding(0, 0, 0, dp(c, 6)) })
        rows.forEach { r ->
            val row = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(
                line(c, r.mark ?: " ", Console.SIZE_BODY, r.markColor, bold = true)
                    .apply { gravity = Gravity.TOP },
                LinearLayout.LayoutParams(dp(c, 18), -2)
            )
            val body = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
            body.addView(line(c, r.name, Console.SIZE_BODY, Theme.TEXT))
            body.addView(line(c, r.detail, Console.SIZE_META, Theme.MUTED))
            row.addView(body, LinearLayout.LayoutParams(0, -2, 1f))
            col.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(c, 2) })
        }
        return shell(c, kind, col)
    }

    /**
     * A console block: a hairline box with a heading rule, not a rounded card with an accent stripe.
     *
     * The stripe-and-label card is what made every message read as a dashboard tile. A terminal marks a
     * block with a horizontal rule under its name and lets the text itself carry the structure.
     */
    private fun shell(c: Context, kind: ChatKinds.Kind, content: View): LinearLayout {
        val block = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            // No left padding: the block's own gutter must start at the same x as every transcript line,
            // or the marks do not form a column and the alignment that makes a console readable is lost.
            setPadding(0, dp(c, 8), dp(c, 12), dp(c, 10))
            background = GradientDrawable().apply {
                setColor(Theme.PANEL)
                cornerRadius = dp(c, Console.CORNER_DP).toFloat()
                // A visible edge, in the one place a surface needs one.
                setStroke(Console.HAIRLINE_PX, Theme.LINE)
            }
            clipToOutline = true
        }
        block.addView(RuleRow.heading(c, kind.label, kind.color))
        block.addView(View(c).apply { setBackgroundColor(Theme.LINE) }, LinearLayout.LayoutParams(-1, Console.HAIRLINE_PX))
        // Content opens on the text column, past the gutter, exactly like a wrapped transcript line.
        val inner = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(c, Console.GUTTER_DP), dp(c, 8), 0, 0)
        }
        inner.addView(content)
        block.addView(inner, LinearLayout.LayoutParams(-1, -2))
        return block
    }
}

/** The heading line of a console block: a mark, a label, a rule, and the clock, all on one monospace line. */
internal object RuleRow {
    fun heading(c: Context, label: String, color: Int, mark: String = " "): View {
        val d = c.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val row = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row.addView(MessageCardsBody.mark(c, mark, color), LinearLayout.LayoutParams(dp(Console.GUTTER_DP), -2))
        row.addView(TextView(c).apply {
            text = label
            textSize = Console.SIZE_LABEL
            setTextColor(color)
            typeface = Typeface.create(Console.mono(), Typeface.BOLD)
            letterSpacing = 0.14f
        })
        row.addView(View(c), LinearLayout.LayoutParams(0, 1, 1f))
        row.addView(TextView(c).apply {
            text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
            textSize = Console.SIZE_LABEL
            setTextColor(Theme.MUTED)
            typeface = Console.mono()
        }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(8) })
        return row
    }
}

/** Small helpers shared by the console blocks. */
internal object MessageCardsBody {
    fun mark(c: Context, mark: String, color: Int): TextView = TextView(c).apply {
        text = mark
        textSize = Console.SIZE_BODY
        setTextColor(color)
        typeface = Typeface.create(Console.mono(), Typeface.BOLD)
        gravity = Gravity.START
    }
}

/** Dark dropdown used by the group switch and the overflow menu, with a fade and slide in. */
internal object DropMenu {
    class Item(val label: String, val hint: String? = null, val selected: Boolean = false)

    fun show(anchor: View, items: List<Item>, onPick: (Int) -> Unit) {
        val c = anchor.context
        val d = c.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val col = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL; setPadding(0, dp(6), 0, dp(6))
            background = GradientDrawable().apply { setColor(Theme.PANEL2); cornerRadius = dp(16).toFloat(); setStroke(dp(1), Theme.LINE_STRONG) }
        }
        val pw = android.widget.PopupWindow(col, LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT, true)
        pw.elevation = dp(10).toFloat()
        pw.isOutsideTouchable = true
        pw.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(0))
        items.forEachIndexed { i, it ->
            val row = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(16), 0, dp(18), 0); minimumHeight = dp(46); minimumWidth = dp(190) }
            row.addView(TextView(c).apply { text = if (it.selected) "\u2713" else ""; textSize = 14f; setTextColor(Theme.SILVER); gravity = Gravity.CENTER }, LinearLayout.LayoutParams(dp(22), -2))
            val t = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(6), dp(8), 0, dp(8)) }
            t.addView(TextView(c).apply { text = it.label; textSize = 15f; setTextColor(Theme.TEXT) })
            if (it.hint != null) t.addView(TextView(c).apply { text = it.hint; textSize = 11.5f; setTextColor(Theme.MUTED) })
            row.addView(t, LinearLayout.LayoutParams(-2, -2))
            row.isClickable = true
            Motion.pressFeedback(row)
            row.setOnClickListener { pw.dismiss(); onPick(i) }
            col.addView(row)
        }
        pw.showAsDropDown(anchor, 0, dp(6))
        if (Motion.enabled(c)) {
            col.alpha = 0f; col.translationY = -dp(8).toFloat(); col.scaleY = 0.96f
            col.animate().alpha(1f).translationY(0f).scaleY(1f).setDuration(Theme.MOTION_FAST_MS.toLong()).start()
        }
    }
}

/** A calm "thinking" indicator: the word followed by dots that cycle until the reply replaces it. */
internal object Thinking {
    fun start(v: TextView, word: String = "Thinking") {
        v.setTag(R_TAG, true)
        val h = android.os.Handler(android.os.Looper.getMainLooper())
        var n = 0
        val r = object : Runnable {
            override fun run() {
                if (v.getTag(R_TAG) != true || !v.isAttachedToWindow) return
                v.text = word + ".".repeat(n % 4); n++
                h.postDelayed(this, 340L)
            }
        }
        h.post(r)
    }
    fun stop(v: TextView) { v.setTag(R_TAG, false) }
    private const val R_TAG = 0x7f0b0001
}
