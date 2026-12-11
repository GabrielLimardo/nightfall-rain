package com.lluvia.nocturna

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView

/** Piezas de interfaz hechas en código (la app no usa librerías externas). */
class Ui(val ctx: Context) {
    /** Funciones que vuelven a pintar el estado de cada control; se llaman en render(). */
    val refreshers = ArrayList<() -> Unit>()

    fun dp(v: Int) = (v * ctx.resources.displayMetrics.density).toInt()

    /** Ancho de contenido: el de la ventana, con tope en [maxDp] para que en tablets y pantallas anchas no se estire. */
    fun contentWidth(maxDp: Int = 600): Int = dp(minOf(ctx.resources.configuration.screenWidthDp, maxDp))
    fun color(id: Int) = ctx.getColor(id)

    val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
    val match = ViewGroup.LayoutParams.MATCH_PARENT

    fun lp(w: Int = match, h: Int = wrap, top: Int = 0, weight: Float = 0f) =
        LinearLayout.LayoutParams(w, h, weight).apply { topMargin = dp(top) }

    fun vbox(pad: Int = 0) = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(pad), dp(pad), dp(pad), dp(pad)) }
    fun hbox() = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }

    fun text(s: CharSequence, size: Float = 14f, colorRes: Int = R.color.fg, bold: Boolean = false, serif: Boolean = false) =
        TextView(ctx).apply {
            text = s; textSize = size; setTextColor(color(colorRes))
            typeface = Typeface.create(if (serif) "serif" else "sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL)
        }

    fun label(s: String) = text(s.uppercase(), 11f, R.color.muted, bold = true).apply { letterSpacing = .12f }

    fun title(s: String) = text(s, 26f, R.color.fg, serif = true)

    fun space(weight: Float = 1f) = View(ctx).apply { layoutParams = LinearLayout.LayoutParams(0, 0, weight) }

    /** Fila de botones de opción (chips); se marca la opción actual con [current]. */
    fun <T> chips(options: List<Pair<T, String>>, current: () -> T, onPick: (T) -> Unit): View {
        val row = hbox()
        val views = options.map { (value, name) ->
            text(name, 13f).apply {
                setTextColor(ctx.getColorStateList(R.color.chip_text))
                setBackgroundResource(R.drawable.bg_chip)
                setPadding(dp(12), dp(8), dp(12), dp(8))
                isClickable = true; isFocusable = true
                setOnClickListener { onPick(value) }
                row.addView(this, LinearLayout.LayoutParams(wrap, wrap).apply { marginEnd = dp(6) })
            } to value
        }
        refreshers += { views.forEach { (v, value) -> v.isSelected = value == current() } }
        return HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; addView(row) }
    }

    /** Etiqueta chica tipo píldora (por ejemplo "PLUS · gratis por ahora"). */
    fun badge(s: String) = text(s, 10f, R.color.accent, bold = true).apply {
        letterSpacing = .06f
        background = android.graphics.drawable.GradientDrawable().apply {
            setColor(ctx.getColor(R.color.accent_soft)); cornerRadius = dp(10).toFloat(); setStroke(dp(1), ctx.getColor(R.color.accent))
        }
        setPadding(dp(8), dp(2), dp(8), dp(2))
    }

    /** Interruptor con texto y explicación opcional. */
    fun toggle(name: String, help: String? = null, get: () -> Boolean, badge: View? = null, set: (Boolean) -> Unit): View {
        val box = hbox()
        val col = vbox()
        if (badge == null) col.addView(text(name, 15f))
        else col.addView(hbox().apply {
            addView(text(name, 15f), LinearLayout.LayoutParams(wrap, wrap))
            addView(badge, LinearLayout.LayoutParams(wrap, wrap).apply { marginStart = dp(8) })
        })
        if (help != null) col.addView(text(help, 12f, R.color.muted))
        box.addView(col, LinearLayout.LayoutParams(0, wrap, 1f))
        val sw = Switch(ctx).apply {
            thumbTintList = ctx.getColorStateList(R.color.switch_thumb)
            trackTintList = ctx.getColorStateList(R.color.switch_track)
            setOnCheckedChangeListener { _, on -> if (on != get()) set(on) }
        }
        box.addView(sw)
        box.setOnClickListener { sw.toggle() }
        refreshers += { if (sw.isChecked != get()) sw.isChecked = get() }
        return box
    }

    /** Fila "nombre ........ valor >" que abre algo al tocarla (hora, sonido...). */
    fun valueRow(name: String, value: () -> String, onClick: () -> Unit): View {
        val box = hbox().apply {
            setPadding(0, dp(10), 0, dp(10))
            isClickable = true; isFocusable = true
            setBackgroundResource(R.drawable.bg_row)
            setOnClickListener { onClick() }
        }
        box.addView(text(name, 15f), LinearLayout.LayoutParams(0, wrap, 1f))
        val v = text("", 15f, R.color.accent)
        box.addView(v)
        box.addView(text("  ›", 18f, R.color.muted))
        refreshers += { v.text = value() }
        return box
    }

    /** Selector de días Lu Ma Mi Ju Vi Sá Do (bit 0 = lunes). Cada botón dice el nombre completo del día para TalkBack. */
    fun days(get: () -> Int, set: (Int) -> Unit): View {
        val row = hbox()
        // DateFormatSymbols: domingo = 1 ... sábado = 7  ->  lunes = 0 ... domingo = 6
        val full = java.text.DateFormatSymbols(App.locale()).weekdays.let { w -> (0..6).map { w[(it + 1) % 7 + 1] } }
        val views = Rain.DAY_LETTERS.mapIndexed { i, d ->
            text(d, 12f, bold = true).apply {
                gravity = Gravity.CENTER
                contentDescription = full[i]
                setTextColor(ctx.getColorStateList(R.color.chip_text))
                setBackgroundResource(R.drawable.bg_chip)
                isClickable = true
                setOnClickListener { set(get() xor (1 shl i)) }
                row.addView(this, LinearLayout.LayoutParams(dp(38), dp(38)).apply { marginEnd = dp(5) })
            }
        }
        refreshers += { views.forEachIndexed { i, v -> v.isSelected = get() and (1 shl i) != 0 } }
        return row
    }

    fun slider(get: () -> Float, onChange: (Float) -> Unit): SeekBar = SeekBar(ctx).apply {
        max = 100
        progressTintList = ctx.getColorStateList(R.color.accent_list)
        thumbTintList = ctx.getColorStateList(R.color.accent_list)
        setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar, p: Int, fromUser: Boolean) { if (fromUser) onChange(p / 100f) }
            override fun onStartTrackingTouch(sb: SeekBar) {}
            override fun onStopTrackingTouch(sb: SeekBar) {}
        })
        refreshers += { val p = (get() * 100).toInt(); if (progress != p) progress = p }
    }

    fun button(name: String, primary: Boolean = false, onClick: () -> Unit) = text(name, 14f, if (primary) R.color.ink else R.color.fg, bold = primary).apply {
        gravity = Gravity.CENTER
        setBackgroundResource(if (primary) R.drawable.bg_widget_btn else R.drawable.bg_chip)
        setPadding(dp(18), dp(10), dp(18), dp(10))
        isClickable = true; isFocusable = true
        setOnClickListener { onClick() }
    }

    fun icon(res: Int, desc: String, sizeDp: Int = 44, bg: Int = R.drawable.bg_mic, onClick: () -> Unit) = ImageView(ctx).apply {
        setImageResource(res); contentDescription = desc
        scaleType = ImageView.ScaleType.CENTER
        setBackgroundResource(bg)
        isClickable = true; isFocusable = true
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
    }
}

/**
 * Lista de secciones desplegables: solo una abierta a la vez, para que todo quepa en la pantalla sin bajar.
 */
class Accordion(private val ui: Ui) {
    val view = ui.vbox()
    private val bodies = ArrayList<View>()
    private val arrows = ArrayList<TextView>()

    /** Agrega una sección y devuelve su número (para abrirla desde otro lado con [open]). */
    fun section(title: String, summary: () -> String, build: (LinearLayout) -> Unit, open: Boolean = false): Int {
        val header = ui.hbox().apply {
            setPadding(ui.dp(4), ui.dp(14), ui.dp(4), ui.dp(14))
            isClickable = true; isFocusable = true
            setBackgroundResource(R.drawable.bg_row)
        }
        val col = ui.vbox()
        col.addView(ui.text(title, 16f, bold = true))
        val sum = ui.text("", 12f, R.color.muted)
        col.addView(sum)
        header.addView(col, LinearLayout.LayoutParams(0, ui.wrap, 1f))
        val arrow = ui.text("⌄", 20f, R.color.muted)
        header.addView(arrow)
        val body = ui.vbox().apply { setPadding(ui.dp(4), 0, ui.dp(4), ui.dp(14)); visibility = View.GONE }
        build(body)
        val idx = bodies.size
        header.setOnClickListener { toggle(idx) }
        view.addView(header)
        view.addView(body)
        view.addView(View(ui.ctx).apply { setBackgroundColor(ui.color(R.color.line)) }, LinearLayout.LayoutParams(ui.match, 1))
        bodies += body; arrows += arrow
        ui.refreshers += { sum.text = summary() }
        if (open) toggle(idx)
        return idx
    }

    /** Abre la sección [idx] (cerrando las demás) si no estaba abierta. */
    fun open(idx: Int) { if (bodies[idx].visibility != View.VISIBLE) toggle(idx) }

    fun toggle(idx: Int) {
        val opening = bodies[idx].visibility != View.VISIBLE
        bodies.forEachIndexed { i, b -> b.visibility = if (i == idx && opening) View.VISIBLE else View.GONE }
        arrows.forEachIndexed { i, a -> a.text = if (i == idx && opening) "⌃" else "⌄" }
    }
}

/** Gráfico de barras de las últimas 7 noches. */
class WeekChart(ctx: Context) : View(ctx) {
    var values: List<Int> = List(7) { 0 }
        set(v) { field = v; invalidate() }
    var labels: List<String> = List(7) { "" }
    private val d = ctx.resources.displayMetrics.density
    private val bar = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ctx.getColor(R.color.accent) }
    private val empty = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ctx.getColor(R.color.line) }
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ctx.getColor(R.color.muted); textSize = 11 * d; textAlign = Paint.Align.CENTER }
    private val num = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ctx.getColor(R.color.fg); textSize = 10 * d; textAlign = Paint.Align.CENTER }

    /** Línea de objetivo en minutos (0 = sin línea); las barras que no llegan se pintan más tenues. */
    var goal = 0
        set(v) { field = v; invalidate() }
    private val under = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ctx.getColor(R.color.accent); alpha = 110 }
    private val goalLine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ctx.getColor(R.color.muted); strokeWidth = 1 * d
        pathEffect = android.graphics.DashPathEffect(floatArrayOf(4 * d, 4 * d), 0f)
    }

    override fun onDraw(c: Canvas) {
        val top = 16 * d; val bottom = height - 18 * d
        val maxV = maxOf(60, values.maxOrNull() ?: 0, goal).toFloat()
        val slot = width / 7f; val bw = slot * .5f
        values.forEachIndexed { i, v ->
            val cx = slot * i + slot / 2
            val h = (bottom - top) * v / maxV
            if (v == 0) c.drawRect(cx - bw / 2, bottom - 2 * d, cx + bw / 2, bottom, empty)
            else {
                c.drawRoundRect(cx - bw / 2, bottom - h, cx + bw / 2, bottom, 4 * d, 4 * d, if (goal > 0 && v < goal - 15) under else bar)
                val label = if (v >= 60) (if (v % 60 >= 30 && goal > 0) "${v / 60}½h" else "${v / 60}h") else "${v}m"
                c.drawText(label, cx, bottom - h - 4 * d, num)
            }
            c.drawText(labels.getOrElse(i) { "" }, cx, height - 4 * d, txt)
        }
        if (goal > 0) {
            val y = bottom - (bottom - top) * goal / maxV
            c.drawLine(0f, y, width.toFloat(), y, goalLine)
        }
    }
}

fun roundRect(color: Int, radiusPx: Float) = GradientDrawable().apply { setColor(color); cornerRadius = radiusPx }
