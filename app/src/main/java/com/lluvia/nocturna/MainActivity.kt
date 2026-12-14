package com.lluvia.nocturna

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.TimePickerDialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.speech.RecognizerIntent
import android.text.InputType
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.random.Random

/**
 * Pantalla principal con 5 pestañas: Inicio (lo esencial, sin bajar), Sonidos, Mezclas, Sueño y Ajustes.
 * Las opciones viven en secciones desplegables; solo una está abierta a la vez.
 */
class MainActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private val ui = Ui(this)
    private lateinit var rainView: RainView
    private lateinit var pages: FrameLayout
    private val tabViews = ArrayList<View>()
    private val navItems = ArrayList<LinearLayout>()
    private var tab = 0

    // Inicio
    private lateinit var stateText: TextView
    private lateinit var nameText: TextView
    private lateinit var hintText: TextView
    private lateinit var playBtn: ImageView
    private lateinit var countText: TextView
    private lateinit var heard: TextView
    private lateinit var micBtn: ImageView

    // Mezclas
    private lateinit var mixBox: LinearLayout
    private var editing: MutableList<Pair<String, Double>>? = null
    private var editingName = ""
    private var editingOriginal: String? = null

    // Estadísticas
    private lateinit var chart: WeekChart
    private lateinit var statsText: TextView

    // Sueño
    private lateinit var lastBox: LinearLayout
    private lateinit var sleepChart: WeekChart
    private lateinit var sleepText: TextView
    private var sleepPeriod = 7
    private var nights: List<SleepAnalyzer.Night> = emptyList()

    // Pantalla negra
    private var black: FrameLayout? = null

    // Ajustes: para abrir "Apoyar" desde una función Plus
    private lateinit var settingsAcc: Accordion
    private var supportIdx = 0
    private lateinit var supportBox: LinearLayout

    private var wasPlaying = false
    private var askedPermission = false
    private var pendingListen = false

    private val uiTick = object : Runnable {
        override fun run() {
            if (wasPlaying != Rain.playing) render() else renderTimer()
            handler.postDelayed(this, 500)
        }
    }

    override fun attachBaseContext(base: Context) = super.attachBaseContext(App.wrap(base))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Rain.load(this)
        setContentView(buildRoot())
        registerBack()
        askedPermission = askNotificationPermission()
        Scheduler.schedule(this)
        Store.listener = { if (!isFinishing) { fillSupport(); render() } }
        Store.onPurchased = { id -> toast(t(if (id == Plus.PLUS) R.string.plus_thanks else R.string.tip_thanks)); fillSupport(); render() }
        Store.init(this)
        showTab(0)
        render()
        if (savedInstanceState == null) handleIntent(intent, fresh = true)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent, fresh = false)
    }

    override fun onResume() {
        super.onResume()
        // Vuelve de Ajustes (acceso al uso, alarmas): se recalcula.
        if (tab == 3) refreshSleep()
        Store.init(this)
        fillSupport()
        render()
        handler.post(uiTick)
        rainView.start()
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(uiTick)
        rainView.stop()
    }

    @Deprecated("Activity API")
    override fun onBackPressed() {
        if (!handleBack()) @Suppress("DEPRECATION") super.onBackPressed()
    }

    /** Atrás: cierra la pantalla negra, el editor de mezclas o vuelve a Inicio. false = no había nada que cerrar. */
    private fun handleBack(): Boolean {
        when {
            black != null -> hideBlack()
            tab == 2 && editing != null -> { editing = null; buildMixes() }
            tab != 0 -> showTab(0)
            else -> return false
        }
        return true
    }

    /**
     * Con targetSdk 36 (Android 16) el sistema ya no llama a onBackPressed: el gesto atrás llega por este callback.
     * En Inicio, sin nada abierto, se manda la app al fondo (lo mismo que hace Android con la pantalla principal).
     */
    private fun registerBack() {
        if (Build.VERSION.SDK_INT >= 33) onBackInvokedDispatcher.registerOnBackInvokedCallback(
            android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT) { if (!handleBack()) moveTaskToBack(true) }
    }

    // ================================================================ estructura

    private fun buildRoot(): View {
        val root = FrameLayout(this).apply { setBackgroundColor(getColor(R.color.bg)) }
        rainView = RainView(this).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
        root.addView(rainView, FrameLayout.LayoutParams(-1, -1))

        val col = ui.vbox()
        pages = FrameLayout(this)
        col.addView(pages, LinearLayout.LayoutParams(-1, 0, 1f))
        val nav = ui.hbox().apply { setBackgroundResource(R.drawable.bg_nav) }
        listOf(
            R.drawable.ic_nav_home to t(R.string.tab_home), R.drawable.ic_nav_sounds to t(R.string.tab_sounds), R.drawable.ic_nav_mix to t(R.string.tab_mixes),
            R.drawable.ic_nav_sleep to t(R.string.tab_sleep), R.drawable.ic_nav_settings to t(R.string.tab_settings),
        ).forEachIndexed { i, (icon, name) ->
            val item = ui.vbox().apply {
                gravity = Gravity.CENTER
                setPadding(0, ui.dp(8), 0, ui.dp(8))
                isClickable = true; isFocusable = true
                setBackgroundResource(R.drawable.bg_row)
                contentDescription = name
                setOnClickListener { showTab(i) }
            }
            item.addView(ImageView(this).apply {
                setImageResource(icon); imageTintList = getColorStateList(R.color.nav_tint)
                isDuplicateParentStateEnabled = true
            }, LinearLayout.LayoutParams(ui.dp(24), ui.dp(24)))
            item.addView(ui.text(name, 11f).apply {
                setTextColor(getColorStateList(R.color.nav_tint)); isDuplicateParentStateEnabled = true
                gravity = Gravity.CENTER; maxLines = 1
            }, LinearLayout.LayoutParams(-1, -2))
            nav.addView(item, LinearLayout.LayoutParams(0, -2, 1f))
            navItems += item
        }
        col.addView(nav, LinearLayout.LayoutParams(-1, -2))
        root.addView(col, FrameLayout.LayoutParams(ui.contentWidth(), -1, Gravity.CENTER_HORIZONTAL))

        // Respeta la barra de estado y la de navegación (Android 15+ dibuja de borde a borde).
        col.setOnApplyWindowInsetsListener { _, insets ->
            val top: Int; val bottom: Int
            if (Build.VERSION.SDK_INT >= 30) {
                val b = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()); top = b.top; bottom = b.bottom
            } else {
                @Suppress("DEPRECATION") run { top = insets.systemWindowInsetTop; bottom = insets.systemWindowInsetBottom }
            }
            pages.setPadding(0, top, 0, 0)
            nav.setPadding(0, 0, 0, bottom)
            insets
        }

        tabViews += buildHome(); tabViews += scrollPage(t(R.string.tab_sounds), t(R.string.sub_sounds), buildSounds())
        mixBox = ui.vbox(); tabViews += scrollPage(t(R.string.tab_mixes), t(R.string.sub_mixes), mixBox); buildMixes()
        tabViews += scrollPage(t(R.string.tab_sleep), t(R.string.sub_sleep), buildSleep())
        tabViews += scrollPage(t(R.string.tab_settings), t(R.string.sub_settings), buildSettings())
        tabViews.forEach { pages.addView(it, FrameLayout.LayoutParams(-1, -1)); it.visibility = View.GONE }
        return root
    }

    private fun scrollPage(title: String, subtitle: String, body: View): View {
        val col = ui.vbox().apply { setPadding(ui.dp(20), ui.dp(16), ui.dp(20), ui.dp(16)) }
        col.addView(ui.title(title))
        col.addView(ui.text(subtitle, 13f, R.color.muted), ui.lp(top = 2))
        col.addView(body, ui.lp(top = 12))
        return ScrollView(this).apply { isVerticalScrollBarEnabled = false; addView(col) }
    }

    private fun showTab(i: Int) {
        tab = i
        tabViews.forEachIndexed { k, v -> v.visibility = if (k == i) View.VISIBLE else View.GONE }
        navItems.forEachIndexed { k, v -> v.isSelected = k == i }
        if (i == 3) { refreshStats(); refreshSleep() }
        if (i == 2 && editing == null) buildMixes()
        render()
    }

    // ================================================================ Inicio

    private fun buildHome(): View {
        val col = ui.vbox().apply { setPadding(ui.dp(20), ui.dp(12), ui.dp(20), ui.dp(12)) }

        val header = ui.hbox()
        header.addView(ui.text("Nightfall Rain", 22f, serif = true), LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(ui.icon(R.drawable.ic_moon, t(R.string.black_screen_desc)) { showBlack() }.apply {
            imageTintList = getColorStateList(R.color.accent_list)
        })
        col.addView(header)
        col.addView(ui.space(1f))

        // Tarjeta del sonido actual: tocarla lleva a la pestaña Sonidos.
        val card = ui.vbox(18).apply {
            setBackgroundResource(R.drawable.bg_card)
            isClickable = true; isFocusable = true
            setOnClickListener { showTab(1) }
        }
        stateText = ui.label("")
        nameText = ui.text("", 28f, serif = true)
        val hintRow = ui.hbox()
        hintText = ui.text("", 13f, R.color.muted)
        hintRow.addView(hintText, LinearLayout.LayoutParams(0, -2, 1f))
        hintRow.addView(ui.text(t(R.string.change), 13f, R.color.accent))
        card.addView(stateText); card.addView(nameText, ui.lp(top = 2)); card.addView(hintRow, ui.lp(top = 4))
        col.addView(card)
        // Qué viene esta noche (alarma, inicio automático): llena el hueco y lleva a Sueño.
        val upcoming = ui.text("", 13f, R.color.accent).apply {
            setPadding(ui.dp(4), ui.dp(10), ui.dp(4), ui.dp(4))
            isClickable = true; isFocusable = true
            setOnClickListener { showTab(3) }
        }
        col.addView(upcoming)
        ui.refreshers += {
            val parts = listOfNotNull(
                Scheduler.nextWake(this)?.let { t(R.string.home_alarm, SimpleDateFormat("EEE HH:mm", Locale.getDefault()).format(Date(it))) },
                Scheduler.next(Rain.nightHour, Rain.nightMinute, Rain.nightDays)?.takeIf { Rain.nightEnabled }
                    ?.let { t(R.string.home_night, Rain.fmtTime(Rain.nightHour, Rain.nightMinute)) },
            )
            upcoming.text = parts.joinToString("  ·  ")
            upcoming.visibility = if (parts.isEmpty()) View.GONE else View.VISIBLE
        }
        col.addView(ui.space(.6f))

        playBtn = ImageView(this).apply {
            setBackgroundResource(R.drawable.bg_play_big)
            scaleType = ImageView.ScaleType.CENTER
            imageTintList = getColorStateList(R.color.ink_list)
            isClickable = true; isFocusable = true
            setOnClickListener { if (Rain.playing) stopRain() else play() }
        }
        col.addView(playBtn, LinearLayout.LayoutParams(ui.dp(104), ui.dp(104)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        countText = ui.text("", 14f, R.color.muted).apply { gravity = Gravity.CENTER }
        col.addView(countText, ui.lp(top = 12))
        col.addView(ui.space(.6f))

        // Siesta (20 min con alarma) y Dormir (30 min sin alarma): un toque y suena.
        val presets = ui.hbox()
        QuickMode.values().forEachIndexed { i, p ->
            val b = ui.vbox(12).apply {
                gravity = Gravity.CENTER
                setBackgroundResource(if (p.alarm) R.drawable.bg_preset_nap else R.drawable.bg_preset_sleep)
                isClickable = true; isFocusable = true
                contentDescription = p.title + ", " + p.subtitle
                setOnClickListener { startPreset(p) }
            }
            b.addView(ui.text(p.title, 17f, if (p.alarm) R.color.ink else R.color.fg, bold = true, serif = true))
            b.addView(ui.text(p.subtitle, 12f, if (p.alarm) R.color.ink else R.color.muted), ui.lp(top = 2))
            presets.addView(b, LinearLayout.LayoutParams(0, -2, 1f).apply { if (i > 0) marginStart = ui.dp(10) })
        }
        col.addView(presets, ui.lp(top = 4))
        col.addView(ui.space(.6f))

        val timerHead = ui.hbox()
        val timerLabel = ui.label("")
        timerHead.addView(timerLabel, LinearLayout.LayoutParams(0, -2, 1f))
        timerHead.addView(ui.text(t(R.string.other_link), 13f, R.color.accent).apply {
            setPadding(ui.dp(8), ui.dp(4), 0, ui.dp(4)); isClickable = true; setOnClickListener { askMinutes() }
        })
        ui.refreshers += {
            timerLabel.text = if (Rain.timerMinutes in Rain.PRESETS) t(R.string.timer_minutes) else t(R.string.timer_value, Rain.fmtMin(Rain.timerMinutes).uppercase())
        }
        col.addView(timerHead)
        col.addView(ui.chips(Rain.PRESETS.map { it to (if (it == 0) "∞" else "$it") }, { Rain.timerMinutes }) { setTimer(it) }, ui.lp(top = 6))

        val vol = ui.hbox()
        vol.addView(ui.label(t(R.string.volume)))
        vol.addView(ui.slider({ Rain.volume }) { setVolume(it) }, LinearLayout.LayoutParams(0, -2, 1f))
        col.addView(vol, ui.lp(top = 16))

        val voice = ui.hbox()
        micBtn = ui.icon(R.drawable.ic_mic, t(R.string.speak)) { listen() }
        voice.addView(micBtn)
        heard = ui.text(t(R.string.voice_hint), 13f, R.color.muted).apply { maxLines = 2 }
        voice.addView(heard, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = ui.dp(12) })
        col.addView(voice, ui.lp(top = 14))
        return col
    }

    /** Etiqueta corta para los botones de tiempo: 15, 30, 45, 1 h, 1½ h, ∞. */
    private fun shortMin(m: Int) = when {
        m == 0 -> "∞"
        m % 60 == 0 -> "${m / 60} h"
        m > 60 && m % 60 == 30 -> "${m / 60}½ h"
        else -> "$m min"
    }

    private fun askMinutes() {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER; hint = t(R.string.minutes_hint)
            setTextColor(getColor(R.color.fg)); setHintTextColor(getColor(R.color.muted))
        }
        dialog().setTitle(t(R.string.other_time)).setView(FrameLayout(this).apply {
            setPadding(ui.dp(24), ui.dp(8), ui.dp(24), 0); addView(input)
        }).setPositiveButton(t(R.string.set)) { _, _ ->
            input.text.toString().toIntOrNull()?.takeIf { it > 0 }?.let { setTimer(it.coerceAtMost(Rain.MAX_MINUTES)) }
        }.setNegativeButton(t(R.string.cancel), null).show()
    }

    // ================================================================ Sonidos

    private fun buildSounds(): View {
        val acc = Accordion(ui)
        val currentGroup = Rain.find(Rain.sound)?.group ?: -1
        Rain.GROUPS.forEachIndexed { g, gname ->
            val list = Rain.SOUNDS.filter { it.group == g }
            acc.section(gname, {
                val playing = list.firstOrNull { it.id == Rain.sound }
                tp(R.plurals.n_sounds, list.size).let { n -> playing?.let { t(if (Rain.playing) R.string.group_playing else R.string.group_chosen, n, it.name) } ?: n }
            }, { body -> body.addView(soundGrid(list)) }, open = g == currentGroup || (currentGroup < 0 && g == 0))
        }
        return acc.view
    }

    private fun soundGrid(list: List<Sound>): View {
        val grid = GridLayout(this).apply { columnCount = 2 }
        for (s in list) {
            val tile = ui.vbox(12).apply {
                setBackgroundResource(R.drawable.bg_option)
                isClickable = true; isFocusable = true
                contentDescription = s.name
                setOnClickListener { pickSound(s.id); if (!Rain.playing) play() }
            }
            tile.addView(ui.text(s.name, 14f, bold = true))
            tile.addView(ui.text(s.hint, 11f, R.color.muted))
            grid.addView(tile, GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f)).apply {
                width = 0; setMargins(ui.dp(3), ui.dp(3), ui.dp(3), ui.dp(3))
            })
            ui.refreshers += { tile.isSelected = s.id == Rain.sound }
        }
        return grid
    }

    // ================================================================ Mezclas

    /** La pestaña Mezclas se rehace entera al cambiar (lista o editor). */
    private fun buildMixes() {
        mixBox.removeAllViews()
        val e = editing
        if (e == null) buildMixList() else buildMixEditor(e)
    }

    private fun buildMixList() {
        if (Rain.mixes.isEmpty()) {
            mixBox.addView(ui.text(t(R.string.mix_empty), 14f, R.color.muted))
            val ex = ui.hbox()
            ex.addView(ui.button(t(R.string.mix_ex1_btn)) {
                startEditing(t(R.string.mix_ex1), listOf("suave" to 1.0, "fogata" to .6, "grillos" to .3), null)
            })
            ex.addView(View(this), LinearLayout.LayoutParams(ui.dp(8), 1))
            ex.addView(ui.button(t(R.string.mix_ex2)) {
                startEditing(t(R.string.mix_ex2), listOf("mar" to .8, "truenos" to .6, "lejana" to .7), null)
            })
            mixBox.addView(ex, ui.lp(top = 10))
        }
        for (m in Rain.mixes) {
            val row = ui.hbox().apply { setBackgroundResource(R.drawable.bg_card); setPadding(ui.dp(16), ui.dp(12), ui.dp(8), ui.dp(12)) }
            val col = ui.vbox()
            val selected = Rain.sound == "mix:${m.name}"
            col.addView(ui.text(m.name, 16f, if (selected) R.color.accent else R.color.fg, bold = true))
            col.addView(ui.text(m.parts.joinToString(" + ") { Rain.name(it.first) }, 12f, R.color.muted).apply { maxLines = 2 })
            row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
            val mid = "mix:${m.name}"
            val mOn = Rain.playing && Rain.sound == mid
            row.addView(ui.icon(if (mOn) R.drawable.ic_pause else R.drawable.ic_play_small,
                if (mOn) t(R.string.stop) else t(R.string.listen_x, m.name), 40, R.drawable.bg_widget_btn) {
                if (Rain.playing && Rain.sound == mid) stopRain() else { pickSound(mid); if (!Rain.playing) play() }
                buildMixes()
            })
            row.addView(View(this), LinearLayout.LayoutParams(ui.dp(6), 1))
            row.addView(ui.icon(R.drawable.ic_nav_settings, t(R.string.edit_x, m.name), 40) {
                startEditing(m.name, m.parts, m.name)
            }.apply { imageTintList = getColorStateList(R.color.accent_list) })
            mixBox.addView(row, ui.lp(top = 8))
        }
        mixBox.addView(ui.button(t(R.string.new_mix), primary = true) {
            startEditing(t(R.string.my_mix_n, Rain.mixes.size + 1), listOf(Rain.parts(Rain.sound).first().first to 1.0), null)
        }, ui.lp(top = 16))

        // Mezclas que trae la app: se escuchan tal cual o se copian para cambiarlas.
        mixBox.addView(ui.label(t(R.string.pm_title)), ui.lp(top = 24))
        mixBox.addView(ui.text(t(R.string.pm_sub), 12f, R.color.muted), ui.lp(top = 2))
        for (p in Rain.PRESETS_MIX) {
            val id = "preset:${p.key}"
            val pname = t(p.nameRes)
            val row = ui.hbox().apply { setBackgroundResource(R.drawable.bg_card); setPadding(ui.dp(16), ui.dp(12), ui.dp(8), ui.dp(12)) }
            val col = ui.vbox()
            col.addView(ui.text(pname, 15f, if (Rain.sound == id) R.color.accent else R.color.fg, bold = true))
            col.addView(ui.text(p.parts.joinToString(" + ") { Rain.name(it.first) }, 12f, R.color.muted).apply { maxLines = 2 })
            row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
            val pOn = Rain.playing && Rain.sound == id
            row.addView(ui.icon(if (pOn) R.drawable.ic_pause else R.drawable.ic_play_small,
                if (pOn) t(R.string.stop) else t(R.string.listen_x, pname), 40, R.drawable.bg_widget_btn) {
                if (Rain.playing && Rain.sound == id) stopRain() else { pickSound(id); if (!Rain.playing) play() }
                buildMixes()
            })
            row.addView(View(this), LinearLayout.LayoutParams(ui.dp(6), 1))
            row.addView(ui.icon(R.drawable.ic_add, t(R.string.pm_copy, pname), 40) {
                startEditing(uniqueMixName(pname), p.parts, null)
            }.apply { imageTintList = getColorStateList(R.color.accent_list) })
            mixBox.addView(row, ui.lp(top = 8))
        }
    }

    /** "Cabaña", y si ya hay una mezcla propia con ese nombre, "Cabaña 2", "Cabaña 3"... */
    private fun uniqueMixName(base: String): String {
        if (Rain.mixes.none { it.name == base }) return base
        var n = 2
        while (Rain.mixes.any { it.name == "$base $n" }) n++
        return "$base $n"
    }

    private fun startEditing(name: String, parts: List<Pair<String, Double>>, original: String?) {
        editing = parts.toMutableList(); editingName = name; editingOriginal = original
        buildMixes()
    }

    private fun buildMixEditor(parts: MutableList<Pair<String, Double>>) {
        val name = EditText(this).apply {
            setText(editingName); textSize = 18f
            setTextColor(getColor(R.color.fg)); setBackgroundResource(R.drawable.bg_field)
            setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10))
            setSingleLine()
        }
        mixBox.addView(ui.label(t(R.string.name)))
        mixBox.addView(name, ui.lp(top = 6))
        mixBox.addView(ui.label(t(R.string.layers)), ui.lp(top = 16))
        parts.forEachIndexed { i, (id, g) ->
            val row = ui.hbox()
            row.addView(ui.text(Rain.name(id), 14f), LinearLayout.LayoutParams(ui.dp(120), -2))
            val bar = android.widget.SeekBar(this).apply {
                max = 100; progress = (g * 100).toInt()
                progressTintList = getColorStateList(R.color.accent_list); thumbTintList = getColorStateList(R.color.accent_list)
                setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: android.widget.SeekBar, p: Int, fromUser: Boolean) {
                        if (!fromUser) return
                        parts[i] = id to (p / 100.0).coerceAtLeast(.02)
                        if (Rain.playing && Rain.sound == previewId()) RainService.layer(this@MainActivity, id, parts[i].second)
                    }
                    override fun onStartTrackingTouch(sb: android.widget.SeekBar) {}
                    override fun onStopTrackingTouch(sb: android.widget.SeekBar) {}
                })
            }
            row.addView(bar, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(ui.icon(R.drawable.ic_close, t(R.string.remove_x, Rain.name(id)), 36) {
                if (parts.size > 1) { editingName = name.text.toString(); parts.removeAt(i); buildMixes() }
            }.apply { imageTintList = getColorStateList(R.color.nav_tint) })
            mixBox.addView(row, ui.lp(top = 6))
        }
        mixBox.addView(ui.button(t(R.string.add_layer_btn)) {
            editingName = name.text.toString()
            pickSoundDialog(t(R.string.add_layer), includeLast = false, includeMixes = false) { id ->
                if (parts.none { it.first == id }) parts += id to .6
                buildMixes()
            }
        }, ui.lp(top = 10).apply { width = -2 })

        val actions = ui.hbox()
        actions.addView(ui.button(t(R.string.try_it)) {
            editingName = name.text.toString().ifBlank { t(R.string.my_mix) }
            saveMix(parts, keepEditing = true)
            pickSound(previewId()); if (!Rain.playing) play()
        })
        actions.addView(View(this), LinearLayout.LayoutParams(ui.dp(8), 1))
        actions.addView(ui.button(t(R.string.save), primary = true) {
            editingName = name.text.toString().ifBlank { t(R.string.my_mix) }
            saveMix(parts, keepEditing = false)
        })
        actions.addView(ui.space())
        if (editingOriginal != null) actions.addView(ui.button(t(R.string.delete)) {
            val target = editingOriginal
            dialog().setMessage(t(R.string.delete_mix_q, target ?: ""))
                .setPositiveButton(t(R.string.delete)) { _, _ ->
                    Rain.mixes.removeAll { it.name == target }
                    if (Rain.sound == "mix:$target") Rain.sound = "suave"
                    Rain.save(this); editing = null; buildMixes(); render()
                }.setNegativeButton(t(R.string.cancel), null).show()
        })
        mixBox.addView(actions, ui.lp(top = 18))
        mixBox.addView(ui.text(t(R.string.mix_live_hint), 12f, R.color.muted), ui.lp(top = 10))
        mixBox.addView(ui.button(t(R.string.back)) { editing = null; buildMixes() }, ui.lp(top = 12).apply { width = -2 })
    }

    private fun previewId() = "mix:$editingName"

    /** Guarda la mezcla que se está editando (si cambió de nombre, sustituye a la anterior). */
    private fun saveMix(parts: List<Pair<String, Double>>, keepEditing: Boolean) {
        val old = editingOriginal
        if (old != null && old != editingName) Rain.mixes.removeAll { it.name == old }
        Rain.mixes.removeAll { it.name == editingName }
        Rain.mixes += Mix(editingName, parts.toList())
        if (old != null && Rain.sound == "mix:$old") Rain.sound = previewId()
        editingOriginal = editingName
        Rain.save(this)
        if (!keepEditing) { editing = null; toast(t(R.string.mix_saved)) }
        buildMixes(); render()
    }

    // ================================================================ Sueño

    private fun buildSleep(): View {
        val acc = Accordion(ui)
        acc.section(t(R.string.last_night), { lastNightSummary() }, { b ->
            lastBox = ui.vbox(); b.addView(lastBox)
        }, open = true)
        acc.section(t(R.string.alarm), {
            if (!Rain.wakeEnabled) t(R.string.off)
            else t(if (Rain.wakeSmart) R.string.alarm_sum_cycles else R.string.alarm_sum, Rain.fmtTime(Rain.wakeHour, Rain.wakeMinute), Rain.fmtDays(Rain.wakeDays))
        }, { b -> buildAlarm(b) })
        acc.section(t(R.string.calc_title), {
            val goal = SleepCalc.targetHours(Rain.sleepGoal, Rain.age)
            t(R.string.calc_sum, Rain.cycle, fmtHours(goal))
        }, { b -> buildCalc(b) })
        acc.section(t(R.string.night_title), {
            if (Rain.nightEnabled) t(R.string.night_on, Rain.fmtTime(Rain.nightHour, Rain.nightMinute), Rain.fmtDays(Rain.nightDays)) else t(R.string.off)
        }, { b ->
            b.addView(ui.toggle(t(R.string.enable), t(R.string.night_enable_sub), { Rain.nightEnabled }) { Rain.nightEnabled = it; changed() })
            b.addView(alarmPermissionRow())
            b.addView(ui.valueRow(t(R.string.time), { Rain.fmtTime(Rain.nightHour, Rain.nightMinute) }) {
                pickTime(Rain.nightHour, Rain.nightMinute) { h, m -> Rain.nightHour = h; Rain.nightMinute = m; changed() }
            }, ui.lp(top = 6))
            b.addView(ui.days({ Rain.nightDays }) { Rain.nightDays = it; changed() }, ui.lp(top = 4))
            b.addView(ui.valueRow(t(R.string.sound), { Rain.name(Rain.nightSound) }) {
                pickSoundDialog(t(R.string.night_sound)) { Rain.nightSound = it; changed() }
            }, ui.lp(top = 6))
            b.addView(ui.label(t(R.string.turns_off_after)), ui.lp(top = 8))
            b.addView(ui.chips(Rain.PRESETS.map { it to shortMin(it) }, { Rain.nightTimer }) {
                Rain.nightTimer = it; changed()
            }, ui.lp(top = 6))
        })
        acc.section(t(R.string.remind_section), {
            if (Rain.remindEnabled) t(R.string.remind_on, Rain.fmtTime(Rain.remindHour, Rain.remindMinute), Rain.fmtDays(Rain.remindDays)) else t(R.string.off)
        }, { b ->
            b.addView(ui.toggle(t(R.string.enable), t(R.string.remind_sub), { Rain.remindEnabled }) { Rain.remindEnabled = it; changed() })
            b.addView(ui.valueRow(t(R.string.time), { Rain.fmtTime(Rain.remindHour, Rain.remindMinute) }) {
                pickTime(Rain.remindHour, Rain.remindMinute) { h, m -> Rain.remindHour = h; Rain.remindMinute = m; changed() }
            }, ui.lp(top = 6))
            b.addView(ui.days({ Rain.remindDays }) { Rain.remindDays = it; changed() }, ui.lp(top = 4))
            b.addView(ui.button(t(R.string.remind_test)) { BedtimeReceiver.notify(this) }, ui.lp(top = 10).apply { width = -2 })
        })
        acc.section(t(R.string.sleep_stats), {
            val s = SleepAnalyzer.summary(periodNights(), SleepCalc.targetHours(Rain.sleepGoal, Rain.age))
            when {
                !Rain.statsEnabled -> t(R.string.stats_off)
                s == null -> t(R.string.no_nights)
                else -> t(R.string.sleep_stats_sum, tp(R.plurals.n_nights, s.nights), Rain.fmtMin(s.avgSleep))
            }
        }, { b ->
            b.addView(ui.chips(listOf(7 to tp(R.plurals.n_nights, 7), 30 to tp(R.plurals.n_nights, 30), 0 to t(R.string.all)), { sleepPeriod }) {
                sleepPeriod = it; fillSleepStats(); render()
            })
            b.addView(ui.label(t(R.string.hours_slept_7)), ui.lp(top = 10))
            sleepChart = WeekChart(this)
            b.addView(sleepChart, LinearLayout.LayoutParams(-1, ui.dp(130)).apply { topMargin = ui.dp(6) })
            sleepText = ui.text("", 14f)
            b.addView(sleepText, ui.lp(top = 8))
            b.addView(ui.text(t(R.string.sleep_note), 12f, R.color.muted), ui.lp(top = 8))
            b.addView(ui.hbox().apply {
                addView(ui.button(t(R.string.csv_export)) {
                    if (!requirePlus()) return@button
                    if (nights.isEmpty()) { toast(t(R.string.ss_none)); return@button }
                    createDocument("text/csv", Backup.csvName(), REQ_CSV)
                })
                addView(plusBadge(), LinearLayout.LayoutParams(-2, -2).apply { marginStart = ui.dp(8) })
            }, ui.lp(top = 10).apply { width = -2 })
        })
        acc.section(t(R.string.rain_stats), {
            val s = Stats.summary(Stats.load(this))
            if (!Rain.statsEnabled) t(R.string.stats_off) else t(R.string.rain_stats_sum, tp(R.plurals.n_nights, s.nights), Rain.fmtMin(s.totalMinutes))
        }, { b ->
            chart = WeekChart(this)
            b.addView(ui.label(t(R.string.last_7)))
            b.addView(chart, LinearLayout.LayoutParams(-1, ui.dp(130)).apply { topMargin = ui.dp(6) })
            statsText = ui.text("", 14f)
            b.addView(statsText, ui.lp(top = 8))
            b.addView(ui.toggle(t(R.string.save_stats), t(R.string.save_stats_sub), { Rain.statsEnabled }) { Rain.statsEnabled = it; changed() }, ui.lp(top = 10))
            b.addView(ui.button(t(R.string.delete_stats)) {
                dialog().setMessage(t(R.string.delete_stats_q))
                    .setPositiveButton(t(R.string.delete)) { _, _ -> Stats.clear(this); SleepLog.clear(this); nights = emptyList(); refreshStats(); refreshSleep(); render() }
                    .setNegativeButton(t(R.string.cancel), null).show()
            }, ui.lp(top = 8).apply { width = -2 })
            b.addView(ui.button(t(R.string.wipe_all)) {
                dialog().setTitle(t(R.string.wipe_all)).setMessage(t(R.string.wipe_all_q))
                    .setPositiveButton(t(R.string.delete)) { _, _ -> wipeAll() }
                    .setNegativeButton(t(R.string.cancel), null).show()
            }, ui.lp(top = 8).apply { width = -2 })
        })
        return acc.view
    }

    /** Borra todos los datos locales (menos el estado de compra), cancela alarmas y reinicia la app. */
    private fun wipeAll() {
        RainService.stop(this)
        Rain.playing = false; Rain.endAt = 0L
        stopService(Intent(this, AlarmService::class.java))
        Scheduler.cancelNap(this); Scheduler.cancelSnooze(this)
        // Con todo apagado, schedule() cancela el inicio nocturno, el despertador y el recordatorio.
        Rain.nightEnabled = false; Rain.wakeEnabled = false; Rain.remindEnabled = false
        Scheduler.schedule(this)
        DataWipe.wipe(this)
        RainWidget.refresh(this)
        toast(t(R.string.wipe_done))
        // Los ajustes viven en memoria: se reinicia el proceso para volver a los valores de fábrica.
        window.decorView.postDelayed({
            finishAndRemoveTask()
            android.os.Process.killProcess(android.os.Process.myPid())
        }, 900)
    }

    // ---------------------------------------------------------------- despertador

    private fun buildAlarm(b: LinearLayout) {
        b.addView(ui.toggle(t(R.string.enable), t(R.string.alarm_enable_sub), { Rain.wakeEnabled }) {
            Rain.wakeEnabled = it; wakeChanged()
        })
        b.addView(alarmPermissionRow())
        b.addView(fullScreenRow())
        b.addView(ui.valueRow(t(R.string.time), { Rain.fmtTime(Rain.wakeHour, Rain.wakeMinute).let { if (Rain.wakeSmart) t(R.string.time_latest, it) else it } }) {
            pickTime(Rain.wakeHour, Rain.wakeMinute) { h, m -> Rain.wakeHour = h; Rain.wakeMinute = m; wakeChanged() }
        }, ui.lp(top = 6))
        b.addView(ui.days({ Rain.wakeDays }) { Rain.wakeDays = it; wakeChanged() }, ui.lp(top = 4))

        b.addView(ui.toggle(t(R.string.wake_cycle), t(R.string.wake_cycle_sub, Rain.cycle),
            { Rain.wakeSmart }) { Rain.wakeSmart = it; wakeChanged() }, ui.lp(top = 8))
        val smart = ui.vbox()
        smart.addView(usageRow())
        smart.addView(ui.label(t(R.string.can_ring_earlier)), ui.lp(top = 8))
        smart.addView(ui.chips(Rain.WINDOWS.map { it to "$it min" }, { Rain.wakeWindow }) { Rain.wakeWindow = it; wakeChanged() }, ui.lp(top = 6))
        b.addView(smart)
        ui.refreshers += { smart.visibility = if (Rain.wakeSmart) View.VISIBLE else View.GONE }
        val nextText = ui.text("", 13f, R.color.accent)
        b.addView(nextText, ui.lp(top = 8))
        ui.refreshers += { nextText.text = nextAlarmText() }

        b.addView(ui.valueRow(t(R.string.tone), { AlarmService.toneName(this) }) { pickTone() }, ui.lp(top = 10))
        b.addView(ui.toggle(t(R.string.vibrate), null, { Rain.wakeVibrate }) { Rain.wakeVibrate = it; changed() }, ui.lp(top = 4))
        b.addView(ui.label(t(R.string.snooze)), ui.lp(top = 8))
        b.addView(ui.chips(Rain.SNOOZES.map { it to "$it min" }, { Rain.wakeSnooze }) { Rain.wakeSnooze = it; changed() }, ui.lp(top = 6))
        b.addView(ui.label(t(R.string.ramp)), ui.lp(top = 10))
        b.addView(ui.chips(Rain.RAMPS.map { it to (if (it == 0) t(R.string.at_once) else "$it min") }, { Rain.wakeRamp }) { Rain.wakeRamp = it; changed() }, ui.lp(top = 6))
        b.addView(ui.label(t(R.string.alarm_volume)), ui.lp(top = 10))
        b.addView(ui.chips(Rain.WAKE_VOLUMES.map { it to Rain.pct(it) }, { Rain.wakeVolume }) { Rain.wakeVolume = it; changed() }, ui.lp(top = 6))
        b.addView(ui.toggle(t(R.string.puzzle_toggle), t(R.string.puzzle_sub), { Rain.wakePuzzle && Plus.active(this) }, badge = plusBadge()) {
            if (it && !requirePlus()) { render(); return@toggle }
            Rain.wakePuzzle = it; changed()
        }, ui.lp(top = 10))
        b.addView(ui.button(t(R.string.test_alarm)) { AlarmService.test(this) }, ui.lp(top = 10).apply { width = -2 })
    }

    /** Cambió la hora, los días o el modo: la hora adelantada por ciclos ya no vale. */
    private fun wakeChanged() { Scheduler.clearAdjusted(this); changed() }

    private fun nextAlarmText(): String {
        if (!Rain.wakeEnabled) return ""
        val at = Scheduler.nextWake(this) ?: return t(R.string.no_days_chosen)
        val limit = Scheduler.next(Rain.wakeHour, Rain.wakeMinute, Rain.wakeDays) ?: at
        val day = SimpleDateFormat("EEEE HH:mm", Locale.getDefault()).format(Date(at))
        return when {
            at < limit -> t(R.string.next_adjusted, day)
            Rain.wakeSmart && SleepLog.hasAccess(this) -> t(R.string.next_smart, day, Rain.wakeWindow + 5)
            Rain.wakeSmart -> t(R.string.next_need_access, day)
            else -> t(R.string.next_plain, day)
        }
    }

    private fun pickTone() {
        val current = if (Rain.wakeTone.isEmpty()) Settings.System.DEFAULT_ALARM_ALERT_URI else Uri.parse(Rain.wakeTone)
        val i = Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, t(R.string.tone_title))
            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI, Settings.System.DEFAULT_ALARM_ALERT_URI)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, current)
        try { @Suppress("DEPRECATION") startActivityForResult(i, REQ_TONE) }
        catch (e: ActivityNotFoundException) { toast(t(R.string.no_tone_picker)) }
    }

    private fun fullScreenRow(): View {
        val v = ui.button(t(R.string.allow_fullscreen)) {
            if (Build.VERSION.SDK_INT >= 34) try {
                startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:$packageName")))
            } catch (e: ActivityNotFoundException) { }
        }
        ui.refreshers += {
            val ok = Build.VERSION.SDK_INT < 34 || getSystemService(android.app.NotificationManager::class.java).canUseFullScreenIntent()
            v.visibility = if (ok || !Rain.wakeEnabled) View.GONE else View.VISIBLE
        }
        return v
    }

    private fun usageRow(): View {
        val box = ui.vbox()
        box.addView(ui.text(t(R.string.usage_explain), 12f, R.color.muted), ui.lp(top = 6))
        box.addView(ui.button(t(R.string.allow_usage), primary = true) { openUsageAccess() }, ui.lp(top = 6).apply { width = -2 })
        ui.refreshers += { box.visibility = if (Build.VERSION.SDK_INT >= 28 && !SleepLog.hasAccess(this)) View.VISIBLE else View.GONE }
        return box
    }

    /** Play exige un aviso claro y un "sí" explícito antes de mandar a la persona al permiso de acceso al uso. */
    private fun openUsageAccess() {
        dialog().setTitle(t(R.string.usage_title))
            .setMessage(t(R.string.usage_dialog))
            .setPositiveButton(t(R.string.accept_continue)) { _, _ -> openUsageSettings() }
            .setNegativeButton(t(R.string.not_now), null).show()
    }

    private fun openUsageSettings() {
        try { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:$packageName"))) }
        catch (e: Exception) {
            try { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) } catch (e2: ActivityNotFoundException) { }
        }
    }

    // ---------------------------------------------------------------- sueño: anoche y estadísticas

    private fun lastNight(): SleepAnalyzer.Night? {
        val n = nights.lastOrNull() ?: return null
        // Solo si es la de anoche o la de antes de anoche
        return n.takeIf { System.currentTimeMillis() - it.wake < 36 * 3_600_000L }
    }

    private fun lastNightSummary(): String = when {
        Build.VERSION.SDK_INT < 28 -> t(R.string.needs_android9)
        !Rain.statsEnabled -> t(R.string.stats_disabled)
        !SleepLog.hasAccess(this) -> t(R.string.missing_usage)
        else -> lastNight()?.let { t(R.string.last_sum, fmtSleep(it.sleepMinutes), fmtCycles(it.cycles)) } ?: t(R.string.no_data_yet)
    }

    private fun fmtSleep(m: Int) = if (m % 60 == 0) "${m / 60} h" else "${m / 60} h ${m % 60} min"
    private fun fmtCycles(c: Double) = dec1(c)
    private fun hhmm(t: Long) = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(t))

    /** Vuelve a leer las noches (fuera del hilo principal) y repinta "Anoche" y las estadísticas. */
    private fun refreshSleep() {
        if (!::lastBox.isInitialized) return
        Thread {
            val list = try { SleepLog.update(this) } catch (e: Exception) { SleepLog.load(this) }
            runOnUiThread { nights = list; fillLastNight(); fillSleepStats(); render() }
        }.start()
    }

    private fun fillLastNight() {
        val b = lastBox
        b.removeAllViews()
        if (Build.VERSION.SDK_INT < 28) { b.addView(ui.text(t(R.string.ln_android9), 13f, R.color.muted)); return }
        if (!Rain.statsEnabled) { b.addView(ui.text(t(R.string.ln_stats_off), 13f, R.color.muted)); return }
        if (!SleepLog.hasAccess(this)) {
            b.addView(ui.text(t(R.string.ln_need_access), 13f, R.color.muted))
            b.addView(ui.button(t(R.string.allow_usage), primary = true) { openUsageAccess() }, ui.lp(top = 8).apply { width = -2 })
            return
        }
        val n = lastNight()
        if (n == null) {
            b.addView(ui.text(t(R.string.ln_no_night), 13f, R.color.muted))
            return
        }
        val goal = (SleepCalc.targetHours(Rain.sleepGoal, Rain.age) * 60).toInt()
        val head = ui.hbox()
        head.addView(ui.text(fmtSleep(n.sleepMinutes), 30f, serif = true))
        head.addView(ui.text("  " + t(R.string.cycles_x, fmtCycles(n.cycles)), 14f, R.color.muted))
        b.addView(head)
        val diff = n.sleepMinutes - goal
        b.addView(ui.text(if (diff >= -15) t(R.string.goal_reached, fmtHours(goal / 60.0))
            else t(R.string.goal_missed, fmtSleep(-diff), fmtHours(goal / 60.0)),
            13f, if (diff >= -15) R.color.accent else R.color.warm), ui.lp(top = 2))

        val lines = ArrayList<String>()
        lines += t(R.string.ln_times, hhmm(n.phoneDown), hhmm(n.asleep), hhmm(n.wake))
        lines += if (n.awakenings == 0) t(R.string.ln_no_wakings) else tp(R.plurals.ln_wakings, n.awakenings, n.awakeMinutes)
        val into = ((n.wake - n.asleep) / 60_000L % n.cycleMin).toInt()
        lines += if (n.wokeAtCycleEnd) t(R.string.ln_cycle_end) else t(R.string.ln_mid_cycle, into, n.cycleMin)
        if (n.alarmAt > 0) lines += if (n.snoozes > 0) tp(R.plurals.ln_alarm_snoozed, n.snoozes, hhmm(n.alarmAt))
            else t(R.string.ln_alarm_off, hhmm(n.alarmAt))
        b.addView(ui.text(lines.joinToString("\n"), 13f), ui.lp(top = 8))

        if (n.hadRain) {
            val dur = ((n.rainEnd - n.rainStart) / 60_000L).toInt()
            val what = t(R.string.rain_what, Rain.name(n.rainSound), Rain.fmtMin(dur), hhmm(n.rainStart))
            val verdict = when {
                n.rainAfterAsleep -> t(R.string.v_after, what)
                n.sleptWithRain && n.phoneAfterRain == 0 -> t(R.string.v_slept_down, what)
                n.sleptWithRain -> t(R.string.v_slept, what, n.phoneAfterRain)
                else -> {
                    val need = ((n.asleep - n.rainStart) / 60_000L).toInt() + 10
                    val sug = Rain.PRESETS.filter { it > 0 }.firstOrNull { it >= need }
                    t(R.string.v_ended, what, n.phoneAfterRain) + " " +
                        (if (sug != null) t(R.string.v_try, Rain.fmtMin(sug)) else t(R.string.v_try2))
                }
            }
            b.addView(ui.text(verdict, 13f, when { n.sleptWithRain -> R.color.accent; n.rainAfterAsleep -> R.color.muted; else -> R.color.warm }), ui.lp(top = 8))
        }
        b.addView(ui.text(t(R.string.estimated), 11f, R.color.muted), ui.lp(top = 8))
    }

    private fun periodNights(): List<SleepAnalyzer.Night> = if (sleepPeriod == 0) nights else nights.takeLast(sleepPeriod)

    private fun fillSleepStats() {
        if (!::sleepChart.isInitialized) return
        val goalH = SleepCalc.targetHours(Rain.sleepGoal, Rain.age)
        val last = SleepAnalyzer.nightOf(System.currentTimeMillis())
        // Si todavía no es de mañana, la noche en curso no tiene datos: el gráfico termina en la anterior.
        val prev = java.util.Calendar.getInstance().apply { timeInMillis = last; add(java.util.Calendar.DAY_OF_YEAR, -1) }.timeInMillis
        val lastDone = if (nights.lastOrNull()?.night == last) last else prev
        sleepChart.values = SleepAnalyzer.week(nights, lastDone)
        sleepChart.goal = (goalH * 60).toInt()
        val days = Rain.DAY_LETTERS
        sleepChart.labels = (6 downTo 0).map { d ->
            val c = java.util.Calendar.getInstance().apply { timeInMillis = lastDone; add(java.util.Calendar.DAY_OF_YEAR, -d) }
            days[(c.get(java.util.Calendar.DAY_OF_WEEK) + 5) % 7]
        }
        val s = SleepAnalyzer.summary(periodNights(), goalH)
        if (s == null) {
            sleepText.text = if (!SleepLog.hasAccess(this)) t(R.string.ss_need_access) else t(R.string.ss_none)
            return
        }
        val regular = when { s.bedSpread <= 30 -> R.string.ss_reg_very; s.bedSpread <= 60 -> R.string.ss_reg_fair; else -> R.string.ss_reg_irr }
        val nn = tp(R.plurals.n_nights, s.nights)
        val lines = ArrayList<String>()
        lines += t(R.string.ss_avg, fmtSleep(s.avgSleep), fmtHours(goalH))
        lines += t(R.string.ss_times, Stats.fmtNoon(s.avgAsleep), Stats.fmtNoon(s.avgWake))
        lines += t(regular, SleepAnalyzer.fmtSpread(s.bedSpread))
        lines += if (s.debt > 0) t(R.string.ss_debt, fmtSleep(s.debt), nn) else t(R.string.ss_nodebt, fmtSleep(-s.debt), nn)
        lines += t(R.string.ss_goal, s.goalShare)
        lines += t(R.string.ss_checks, fmtCycles(s.avgAwakenings))
        lines += t(R.string.ss_cycle, s.cycleEndShare)
        if (s.rainNights > 0) {
            if (s.avgSleepRain != null && s.avgSleepNoRain != null)
                lines += t(R.string.ss_rain_vs, fmtSleep(s.avgSleepRain), fmtSleep(s.avgSleepNoRain))
            s.avgPhoneAfterRain?.let { lines += t(R.string.ss_phone_after, it) }
            s.sleptWithRainShare?.let { lines += t(R.string.ss_with_rain, it) }
            s.bestSound?.let { lines += t(R.string.ss_best, Rain.name(it)) }
        }
        if (s.avgSnoozes > 0) lines += t(R.string.ss_snooze, fmtCycles(s.avgSnoozes))
        sleepText.text = lines.joinToString("\n")
    }

    // ---------------------------------------------------------------- calculadora de ciclos

    private fun fmtHours(h: Double) = if (h % 1.0 == 0.0) "${h.toInt()} h" else "${h.toInt()} h ${((h % 1.0) * 60).toInt()} min"

    private fun buildCalc(b: LinearLayout) {
        b.addView(ui.chips(listOf(0 to t(R.string.now), 1 to t(R.string.bed_at), 2 to t(R.string.wake_at)), { Rain.calcMode }) {
            Rain.calcMode = it; changed()
        })
        val hourRow = ui.valueRow(t(R.string.time), { Rain.fmtTime(Rain.calcHour, Rain.calcMinute) }) {
            pickTime(Rain.calcHour, Rain.calcMinute) { h, m -> Rain.calcHour = h; Rain.calcMinute = m; changed() }
        }
        b.addView(hourRow, ui.lp(top = 6))
        ui.refreshers += { hourRow.visibility = if (Rain.calcMode == 0) View.GONE else View.VISIBLE }

        b.addView(ui.valueRow(t(R.string.your_age), {
            if (Rain.age <= 0) t(R.string.age_unset) else tp(R.plurals.age_value, Rain.age, SleepCalc.need(Rain.age).fmt())
        }) { askAge() }, ui.lp(top = 2))
        b.addView(ui.label(t(R.string.sleep_hours)), ui.lp(top = 8))
        b.addView(ui.chips(Rain.GOALS.map { it to (if (it == 0.0) t(R.string.my_age) else if (it % 1.0 == 0.0) "${it.toInt()} h" else "${it.toInt()}½ h") }, { Rain.sleepGoal }) {
            Rain.sleepGoal = it; changed()
        }, ui.lp(top = 6))
        b.addView(ui.label(t(R.string.latency)), ui.lp(top = 10))
        b.addView(ui.chips(Rain.LATENCIES.map { it to "$it'" }, { Rain.latency }) { Rain.latency = it; changed() }, ui.lp(top = 6))
        b.addView(ui.label(t(R.string.cycle_len)), ui.lp(top = 10))
        b.addView(ui.chips(Rain.CYCLES.map { it to "$it min" }, { Rain.cycle }) { Rain.cycle = it; changed() }, ui.lp(top = 6))

        val results = ui.vbox()
        b.addView(results, ui.lp(top = 14))
        ui.refreshers += { fillCalc(results) }
        b.addView(ui.text(t(R.string.calc_note), 12f, R.color.muted), ui.lp(top = 10))
    }

    private fun fillCalc(box: LinearLayout) {
        box.removeAllViews()
        val hours = SleepCalc.targetHours(Rain.sleepGoal, Rain.age)
        val reverse = Rain.calcMode == 2
        val base = if (Rain.calcMode == 0) System.currentTimeMillis() else {
            val c = java.util.Calendar.getInstance()
            c.set(java.util.Calendar.HOUR_OF_DAY, Rain.calcHour); c.set(java.util.Calendar.MINUTE, Rain.calcMinute)
            c.set(java.util.Calendar.SECOND, 0); c.set(java.util.Calendar.MILLISECOND, 0)
            if (c.timeInMillis < System.currentTimeMillis()) c.add(java.util.Calendar.DAY_OF_YEAR, 1)
            c.timeInMillis
        }
        val opts = if (reverse) SleepCalc.bedOptions(base, hours, Rain.latency, Rain.cycle)
        else SleepCalc.wakeOptions(base, hours, Rain.latency, Rain.cycle)
        box.addView(ui.label(t(if (reverse) R.string.go_to_bed_at else R.string.wake_up_at)))
        val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        val row = ui.hbox()
        for (o in opts) {
            val card = ui.vbox(10).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                setBackgroundResource(if (o.kind == 0) R.drawable.bg_option_selected else R.drawable.bg_card)
                isClickable = true; isFocusable = true
                setOnClickListener { useOption(o, reverse) }
            }
            card.addView(ui.text(t(when (o.kind) { -1 -> R.string.one_less; 0 -> R.string.recommended; else -> R.string.one_more }), 11f,
                if (o.kind == 0) R.color.accent else R.color.muted, bold = true))
            card.addView(ui.text(fmt.format(Date(o.time)), 24f, serif = true))
            card.addView(ui.text(tp(R.plurals.n_cycles, o.cycles), 11f, R.color.muted))
            card.addView(ui.text(fmtHours(o.minutesAsleep / 60.0), 11f, R.color.muted))
            row.addView(card, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = ui.dp(6) })
        }
        box.addView(row, ui.lp(top = 6))
        box.addView(ui.text(t(if (reverse) R.string.tap_bed else R.string.tap_wake), 12f, R.color.muted), ui.lp(top = 6))
    }

    private fun useOption(o: SleepCalc.Option, reverse: Boolean) {
        val c = java.util.Calendar.getInstance().apply { timeInMillis = o.time }
        val h = c.get(java.util.Calendar.HOUR_OF_DAY); val m = c.get(java.util.Calendar.MINUTE)
        val dayBit = 1 shl ((c.get(java.util.Calendar.DAY_OF_WEEK) + 5) % 7)
        if (reverse) {
            Rain.nightHour = h; Rain.nightMinute = m; Rain.nightEnabled = true; Rain.nightDays = Rain.nightDays or dayBit
            toast(t(R.string.toast_rain_at, Rain.fmtTime(h, m)))
        } else {
            Rain.wakeHour = h; Rain.wakeMinute = m; Rain.wakeEnabled = true; Rain.wakeDays = Rain.wakeDays or dayBit
            Scheduler.clearAdjusted(this)
            toast(t(R.string.toast_alarm_at, Rain.fmtTime(h, m)))
        }
        changed()
    }

    private fun askAge() {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER; hint = t(R.string.years)
            if (Rain.age > 0) setText("${Rain.age}")
            setTextColor(getColor(R.color.fg)); setHintTextColor(getColor(R.color.muted))
        }
        dialog().setTitle(t(R.string.your_age)).setView(FrameLayout(this).apply {
            setPadding(ui.dp(24), ui.dp(8), ui.dp(24), 0); addView(input)
        }).setPositiveButton(t(R.string.save)) { _, _ ->
            Rain.age = input.text.toString().toIntOrNull()?.coerceIn(0, 120) ?: 0; changed()
        }.setNegativeButton(t(R.string.cancel), null).show()
    }

    private fun refreshStats() {
        if (!::chart.isInitialized) return
        val list = Stats.load(this)
        val s = Stats.summary(list)
        chart.values = s.week
        val days = Rain.DAY_LETTERS
        val afterNoon = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY) >= 12
        chart.labels = (6 downTo 0).map { d ->
            val c = java.util.Calendar.getInstance().apply { add(java.util.Calendar.DAY_OF_YEAR, -d - if (afterNoon) 0 else 1) }
            days[(c.get(java.util.Calendar.DAY_OF_WEEK) + 5) % 7]
        }
        statsText.text = if (list.isEmpty()) t(R.string.rs_none)
        else listOfNotNull(
            s.favorite?.let { t(R.string.rs_fav, Rain.name(it)) },
            s.avgStop?.let { t(R.string.rs_avg_stop, Stats.fmtNoon(it)) },
            t(R.string.rs_timer, s.timerShare),
        ).joinToString("\n")
    }

    private fun alarmPermissionRow(): View {
        val v = ui.button(t(R.string.allow_exact)) {
            if (Build.VERSION.SDK_INT >= 31) try {
                startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")))
            } catch (e: ActivityNotFoundException) { }
        }
        ui.refreshers += { v.visibility = if (Scheduler.canSchedule(this)) View.GONE else View.VISIBLE }
        return v
    }

    // ================================================================ Ajustes

    private fun buildSettings(): View {
        val acc = Accordion(ui)
        acc.section(t(R.string.language), { langName(App.lang()) }, { b ->
            for (code in App.LANGS) b.addView(ui.button(langName(code), primary = code == App.lang()) {
                if (code == App.lang()) return@button
                App.setLang(code)
                // Android 13+ vuelve a crear la pantalla solo; en versiones anteriores se rehace a mano.
                if (Build.VERSION.SDK_INT < 33) recreate()
            }, ui.lp(top = 6).apply { width = -1 })
        })
        acc.section(t(R.string.fade_title), { t(R.string.fade_sum, Rain.fmtFade(Rain.fadeSeconds)) }, { b ->
            b.addView(ui.chips(Rain.FADES.map { it to Rain.fmtFade(it) }, { Rain.fadeSeconds }) { Rain.fadeSeconds = it; changed() })
            b.addView(ui.text(t(R.string.fade_note), 12f, R.color.muted), ui.lp(top = 8))
        })
        acc.section(t(R.string.open_title), {
            when (Rain.openMode) { Rain.OPEN_PLAY -> t(R.string.open_play_s); Rain.OPEN_LISTEN -> t(R.string.open_listen_s); else -> t(R.string.open_nothing_s) }
        }, { b ->
            b.addView(ui.chips(listOf(Rain.OPEN_PLAY to t(R.string.open_play), Rain.OPEN_LISTEN to t(R.string.open_listen), Rain.OPEN_NOTHING to t(R.string.nothing)),
                { Rain.openMode }) { Rain.openMode = it; changed() })
            b.addView(ui.text(t(R.string.open_note), 12f, R.color.muted), ui.lp(top = 8))
        })
        acc.section(t(R.string.pv_title), { if (Rain.phoneVolume == 0) t(R.string.pv_keep_s) else t(R.string.pv_sum, Rain.phoneVolume) }, { b ->
            b.addView(ui.chips(Rain.PHONE_VOLUMES.map { it to (if (it == 0) t(R.string.pv_keep) else Rain.pct(it)) }, { Rain.phoneVolume }) { Rain.phoneVolume = it; changed() })
            b.addView(ui.text(t(R.string.pv_note), 12f, R.color.muted), ui.lp(top = 8))
        })
        acc.section(t(R.string.hp_title), { if (Rain.stopOnUnplug) t(R.string.hp_stop_s) else t(R.string.hp_keep_s) }, { b ->
            b.addView(ui.toggle(t(R.string.hp_toggle), t(R.string.hp_sub), { Rain.stopOnUnplug }) {
                Rain.stopOnUnplug = it; changed()
            })
        })
        acc.section(t(R.string.bs_title), { if (Rain.blackClock) t(R.string.bs_clock, Rain.blackDim) else t(R.string.bs_noclock) }, { b ->
            b.addView(ui.toggle(t(R.string.bs_show), t(R.string.bs_show_sub), { Rain.blackClock }) { Rain.blackClock = it; changed() })
            b.addView(ui.label(t(R.string.bs_bright)), ui.lp(top = 8))
            b.addView(ui.chips(Rain.DIMS.map { it to Rain.pct(it) }, { Rain.blackDim }) { Rain.blackDim = it; changed() }, ui.lp(top = 6))
            b.addView(ui.button(t(R.string.bs_test)) { showBlack() }, ui.lp(top = 10).apply { width = -2 })
        })
        acc.section(t(R.string.widget), { "${Rain.fmtMin(Rain.widgetMinutes)} · ${Rain.name(Rain.widgetSound)}" }, { b ->
            b.addView(ui.label(t(R.string.widget_min)))
            b.addView(ui.chips(Rain.WIDGET_MINUTES.map { it to Rain.fmtMin(it) }, { Rain.widgetMinutes }) { Rain.widgetMinutes = it; changed() }, ui.lp(top = 6))
            b.addView(ui.valueRow(t(R.string.sound), { Rain.name(Rain.widgetSound) }) {
                pickSoundDialog(t(R.string.widget_sound)) { Rain.widgetSound = it; changed() }
            }, ui.lp(top = 6))
        })
        acc.section(t(R.string.voice_title), { t(R.string.how_to) }, { b ->
            b.addView(ui.text(t(R.string.voice_help), 13f, R.color.muted))
        })
        acc.section(t(R.string.battery_title), {
            t(if (batteryUnrestricted()) R.string.battery_ok else R.string.battery_optimized)
        }, { b ->
            b.addView(ui.text(t(R.string.battery_help) + "\n\n" + t(batteryBrandHelp()), 13f, R.color.muted))
            b.addView(ui.button(t(R.string.battery_open), primary = true) { openBatterySettings() }, ui.lp(top = 10).apply { width = -2 })
        })
        acc.section(t(R.string.backup_title), { t(R.string.backup_sum) }, { b ->
            b.addView(ui.text(t(R.string.backup_help), 13f, R.color.muted))
            val row = ui.hbox()
            row.addView(ui.button(t(R.string.backup_export), primary = true) { createDocument("application/json", Backup.fileName(), REQ_EXPORT) })
            row.addView(View(this), LinearLayout.LayoutParams(ui.dp(8), 1))
            row.addView(ui.button(t(R.string.backup_import)) { openDocument(REQ_IMPORT) })
            b.addView(row, ui.lp(top = 10))
        })
        supportIdx = acc.section(t(R.string.support_title), {
            when {
                !Store.HAS_BILLING -> t(R.string.support_sum_free)
                else -> when (Plus.state(this)) {
                    Plus.State.PURCHASED -> t(R.string.plus_active)
                    Plus.State.FREE_FOR_ALL -> t(R.string.plus_free_sum)
                    Plus.State.GRACE -> t(R.string.plus_grace_sum, fmtDate(Plus.graceUntil(this)))
                    Plus.State.LOCKED -> t(R.string.support_sum)
                }
            }
        }, { b -> supportBox = ui.vbox(); b.addView(supportBox); fillSupport() })
        acc.section(t(R.string.about_title), { t(R.string.about_sum, appVersion()) }, { b ->
            b.addView(ui.text(t(R.string.about_body), 13f, R.color.muted))
            b.addView(ui.button(t(R.string.about_source)) { openUrl(Plus.REPO_URL) }, ui.lp(top = 10).apply { width = -1 })
            b.addView(ui.button(t(R.string.about_issue)) { openUrl(Plus.ISSUES_URL) }, ui.lp(top = 6).apply { width = -1 })
            b.addView(ui.button(t(R.string.about_privacy)) { openUrl(Plus.PRIVACY_URL) }, ui.lp(top = 6).apply { width = -1 })
        })
        acc.section(t(R.string.credits), { t(R.string.credits_sum) }, { b ->
            b.addView(ui.text((Extra.SOUNDS.mapNotNull { s -> s.credit?.let { "• ${s.name}: $it" } } + Extra.PUBLIC.map { "• $it" })
                .joinToString("\n") + "\n\n" + Extra.SOURCE, 12f, R.color.muted))
        })
        settingsAcc = acc
        return acc.view
    }

    // ---------------------------------------------------------------- Plus, apoyo y "acerca de"

    private fun appVersion(): String = try { packageManager.getPackageInfo(packageName, 0).versionName ?: "" } catch (e: Exception) { "" }

    /** " · Plus" junto al nombre de una función Plus (solo en la versión de Google Play). */
    private fun plusBadge(): View = ui.badge(when {
        !Store.HAS_BILLING -> t(R.string.plus_badge_included)
        Plus.state(this) == Plus.State.PURCHASED -> "PLUS"
        Plus.state(this) == Plus.State.LOCKED -> "PLUS"
        else -> t(R.string.plus_badge_free)
    })

    /** true si Plus está activo; si no, lleva a Ajustes > Apoyar con un aviso. */
    private fun requirePlus(): Boolean {
        if (Plus.active(this)) return true
        toast(t(R.string.plus_needed))
        showTab(4)
        if (::settingsAcc.isInitialized) settingsAcc.open(supportIdx)
        return false
    }

    /** Arma la sección "Apoyar": Plus y propinas en Google Play; en la versión libre, links al proyecto. */
    private fun fillSupport() {
        if (!::supportBox.isInitialized) return
        val b = supportBox
        b.removeAllViews()
        if (!Store.HAS_BILLING) {
            b.addView(ui.text(t(R.string.support_free), 13f, R.color.muted))
            if (Plus.DONATE_URL.isNotEmpty()) b.addView(ui.button(t(R.string.donate), primary = true) { openUrl(Plus.DONATE_URL) }, ui.lp(top = 10).apply { width = -1 })
            b.addView(ui.button(t(R.string.star_repo)) { openUrl(Plus.REPO_URL) }, ui.lp(top = 8).apply { width = -1 })
            return
        }
        b.addView(ui.text(t(R.string.plus_what), 13f, R.color.muted))
        val st = Plus.state(this)
        if (st == Plus.State.PURCHASED) {
            b.addView(ui.text(t(R.string.plus_active), 15f, R.color.accent, bold = true), ui.lp(top = 10))
        } else if (st == Plus.State.FREE_FOR_ALL) {
            b.addView(ui.text(t(R.string.plus_free_now), 15f, R.color.accent, bold = true), ui.lp(top = 10))
        } else {
            if (st == Plus.State.GRACE) b.addView(ui.text(t(R.string.plus_grace, fmtDate(Plus.graceUntil(this))), 14f, R.color.accent), ui.lp(top = 10))
            val price = Store.price(Plus.PLUS)
            b.addView(ui.button(if (price != null) t(R.string.plus_buy_price, price) else t(R.string.plus_buy), primary = true) {
                if (!Store.buy(this, Plus.PLUS)) toast(t(R.string.store_unavailable))
            }, ui.lp(top = 10).apply { width = -1 })
        }
        b.addView(ui.label(t(R.string.tips_title)), ui.lp(top = 16))
        b.addView(ui.text(t(R.string.tips_sub), 12f, R.color.muted), ui.lp(top = 2))
        val row = ui.hbox()
        Plus.TIPS.forEachIndexed { i, id ->
            if (i > 0) row.addView(View(this), LinearLayout.LayoutParams(ui.dp(8), 1))
            row.addView(ui.button(Store.price(id) ?: listOf("☕", "☕☕", "☕☕☕")[i]) {
                if (!Store.buy(this, id)) toast(t(R.string.store_unavailable))
            }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        b.addView(row, ui.lp(top = 8))
        if (!Store.ready()) b.addView(ui.text(t(R.string.store_unavailable), 12f, R.color.muted), ui.lp(top = 8))
    }

    private fun fmtDate(t: Long) = java.text.DateFormat.getDateInstance(java.text.DateFormat.LONG, App.locale()).format(Date(t))

    private fun openUrl(url: String) {
        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (e: ActivityNotFoundException) { toast(url) }
    }

    // ---------------------------------------------------------------- batería

    private fun batteryUnrestricted() = getSystemService(android.os.PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)

    /** Pasos según la marca del teléfono (son las que más cortan apps en segundo plano). */
    private fun batteryBrandHelp(): Int = Build.MANUFACTURER.lowercase().let { m ->
        when {
            "samsung" in m -> R.string.battery_samsung
            listOf("xiaomi", "redmi", "poco").any { it in m } -> R.string.battery_xiaomi
            listOf("huawei", "honor").any { it in m } -> R.string.battery_huawei
            listOf("oneplus", "oppo", "realme", "vivo").any { it in m } -> R.string.battery_oppo
            else -> R.string.battery_other
        }
    }

    /** Abre la lista de optimización de batería; si el teléfono no la tiene, la ficha de la app. */
    private fun openBatterySettings() {
        try { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
        catch (e: Exception) {
            try { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) }
            catch (e2: ActivityNotFoundException) { }
        }
    }

    // ---------------------------------------------------------------- archivos (copia de seguridad y CSV)

    private fun createDocument(mime: String, name: String, req: Int) {
        val i = Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(mime).putExtra(Intent.EXTRA_TITLE, name)
        try { @Suppress("DEPRECATION") startActivityForResult(i, req) } catch (e: ActivityNotFoundException) { toast(t(R.string.no_file_picker)) }
    }

    private fun openDocument(req: Int) {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
        try { @Suppress("DEPRECATION") startActivityForResult(i, req) } catch (e: ActivityNotFoundException) { toast(t(R.string.no_file_picker)) }
    }

    private fun onDocument(req: Int, uri: Uri) {
        when (req) {
            REQ_EXPORT -> try { Backup.export(this, uri); toast(t(R.string.backup_saved)) } catch (e: Exception) { toast(t(R.string.backup_error)) }
            REQ_CSV -> try { Backup.exportCsv(this, uri, nights); toast(t(R.string.csv_saved)) } catch (e: Exception) { toast(t(R.string.backup_error)) }
            REQ_IMPORT -> dialog().setTitle(t(R.string.backup_import)).setMessage(t(R.string.backup_import_q))
                .setPositiveButton(t(R.string.backup_replace)) { _, _ ->
                    try {
                        if (Rain.playing) stopRain()
                        Backup.restore(this, uri)
                        Rain.load(this); Scheduler.clearAdjusted(this); Scheduler.schedule(this); RainWidget.refresh(this)
                        toast(t(R.string.backup_restored))
                        recreate()
                    } catch (e: IllegalArgumentException) { toast(t(R.string.backup_invalid)) }
                    catch (e: Exception) { toast(t(R.string.backup_error)) }
                }.setNegativeButton(t(R.string.cancel), null).show()
        }
    }

    private fun langName(code: String) = if (code.isEmpty()) t(R.string.lang_system) else App.LANG_NAMES[code] ?: code

    /** Guarda, vuelve a programar las alarmas y repinta. */
    private fun changed() {
        Rain.save(this); Scheduler.schedule(this); RainWidget.refresh(this); render()
    }

    // ================================================================ diálogos

    private fun dialog() = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)

    private fun pickTime(h: Int, m: Int, onPick: (Int, Int) -> Unit) {
        TimePickerDialog(this, android.R.style.Theme_DeviceDefault_Dialog_Alert, { _, hh, mm -> onPick(hh, mm) }, h, m, true).show()
    }

    private fun pickSoundDialog(title: String, includeLast: Boolean = true, includeMixes: Boolean = true, onPick: (String) -> Unit) {
        val ids = (if (includeLast) listOf("last") else emptyList()) +
            (if (includeMixes) Rain.mixes.map { "mix:${it.name}" } else emptyList()) + Rain.SOUNDS.map { it.id }
        val names = ids.map { id -> if (id.startsWith("mix:")) t(R.string.mix_prefix, Rain.name(id)) else Rain.name(id) }.toTypedArray()
        dialog().setTitle(title).setItems(names) { _, i -> onPick(ids[i]) }.show()
    }

    private fun toast(s: String) = android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_SHORT).show()

    // ================================================================ pantalla negra

    private fun showBlack() {
        if (black != null) return
        val fl = FrameLayout(this).apply { setBackgroundColor(0xFF000000.toInt()) }
        val clock = TextView(this).apply {
            textSize = 56f; setTextColor(0xFFFFFFFF.toInt()); alpha = Rain.blackDim / 100f
            typeface = android.graphics.Typeface.create("sans-serif-thin", android.graphics.Typeface.NORMAL)
            visibility = if (Rain.blackClock) View.VISIBLE else View.GONE
        }
        val hint = ui.text(t(R.string.dbl_tap_exit), 13f, R.color.muted).apply { alpha = .6f }
        fl.addView(clock, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        fl.addView(hint, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = ui.dp(48) })
        handler.postDelayed({ hint.animate().alpha(0f).setDuration(1500).start() }, 3000)
        val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        val tick = object : Runnable {
            override fun run() {
                if (black == null) return
                clock.text = fmt.format(Date())
                // Cambia un poco de sitio cada minuto para no marcar la pantalla OLED.
                clock.translationX = (Random.nextFloat() - .5f) * minOf(ui.dp(120).toFloat(), fl.width * 0.3f)
                clock.translationY = (Random.nextFloat() - .5f) * minOf(ui.dp(300).toFloat(), fl.height * 0.6f)
                handler.postDelayed(this, 60_000)
            }
        }
        val gd = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent) = true
            override fun onDoubleTap(e: MotionEvent): Boolean { hideBlack(); return true }
        })
        fl.setOnTouchListener { _, ev -> gd.onTouchEvent(ev) }
        (window.decorView as FrameLayout).addView(fl, FrameLayout.LayoutParams(-1, -1))
        black = fl
        tick.run()
        window.attributes = window.attributes.apply { screenBrightness = 0.01f }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= 30) window.insetsController?.hide(WindowInsets.Type.systemBars())
    }

    private fun hideBlack() {
        val b = black ?: return
        (window.decorView as FrameLayout).removeView(b)
        black = null
        window.attributes = window.attributes.apply { screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE }
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= 30) window.insetsController?.show(WindowInsets.Type.systemBars())
    }

    // ================================================================ estado

    private fun render() {
        wasPlaying = Rain.playing
        ui.refreshers.forEach { it() }
        stateText.text = t(if (Rain.playing) R.string.st_playing else R.string.st_ready)
        stateText.setTextColor(getColor(if (Rain.playing) R.color.warm else R.color.muted))
        nameText.text = Rain.name(Rain.sound)
        hintText.text = Rain.mix(Rain.sound)?.let { m -> t(R.string.mix_hint, m.parts.joinToString(" + ") { Rain.name(it.first) }) }
            ?: Rain.find(Rain.sound)?.hint ?: ""
        playBtn.setImageResource(if (Rain.playing) R.drawable.ic_pause_big else R.drawable.ic_play_big)
        playBtn.contentDescription = t(if (Rain.playing) R.string.stop else R.string.play)
        val layers = Rain.parts(Rain.sound).map { it.first }
        rainView.intensity = if (!Rain.playing) .15f else when (layers.mapNotNull { Rain.find(it)?.group }.filter { it < 3 }.maxOrNull()) {
            0 -> .3f; 1 -> .6f; 2 -> 1f; else -> .2f
        }
        rainView.storm = Rain.playing && layers.any { it in setOf("tormenta", "tormenta_real", "porche_trueno", "tormenta_ciudad", "truenos") }
        renderTimer()
    }

    private fun renderTimer() {
        if (Rain.playing && Rain.endAt > 0) {
            val left = maxOf(0L, (Rain.endAt - System.currentTimeMillis()) / 1000)
            val h = left / 3600; val m = left % 3600 / 60; val s = left % 60
            countText.textSize = 40f; countText.setTextColor(getColor(R.color.warm))
            countText.typeface = android.graphics.Typeface.MONOSPACE
            countText.text = if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s) else String.format(Locale.US, "%d:%02d", m, s)
        } else {
            countText.textSize = 14f; countText.setTextColor(getColor(R.color.muted))
            countText.typeface = android.graphics.Typeface.DEFAULT
            countText.text = when {
                Rain.timerMinutes == 0 -> t(R.string.no_timer_until)
                Rain.playing -> t(R.string.playing_no_timer)
                else -> t(R.string.will_stop_after, Rain.fmtMin(Rain.timerMinutes))
            }
        }
    }

    // ================================================================ acciones

    private fun play() {
        Rain.save(this)
        if (Rain.timerMinutes > 0 && Rain.endAt == 0L) Rain.endAt = System.currentTimeMillis() + Rain.timerMinutes * 60_000L
        RainService.play(this)
        Rain.playing = true
        render()
    }

    private fun startPreset(p: QuickMode) {
        RainService.preset(this, p)
        Rain.sound = Rain.resolve(Rain.widgetSound)
        Rain.timerMinutes = p.minutes
        Rain.endAt = p.endAt(System.currentTimeMillis())
        Rain.playing = true
        render()
    }

    private fun stopRain() {
        RainService.stop(this)
        Rain.playing = false; Rain.endAt = 0L
        Rain.timerMinutes = Rain.defaultTimer
        render()
    }

    private fun pickSound(id: String) {
        Rain.sound = id; Rain.save(this); RainService.update(this); RainWidget.refresh(this); render()
    }

    private fun setVolume(v: Float) {
        Rain.volume = v.coerceIn(0f, 1f); Rain.save(this); RainService.update(this)
    }

    private fun setTimer(m: Int) {
        Rain.timerMinutes = m
        Rain.defaultTimer = m
        Rain.save(this)
        Rain.endAt = if (m > 0 && Rain.playing) System.currentTimeMillis() + m * 60_000L else 0L
        RainService.update(this); render()
    }

    private fun apply(c: Command): String {
        when {
            c.stop -> stopRain()
            c.volumeDelta != 0f -> { setVolume(Rain.volume + c.volumeDelta); render() }
            else -> {
                c.sound?.let { Rain.sound = it }
                c.minutes?.let { Rain.timerMinutes = it; Rain.defaultTimer = it; Rain.endAt = 0L }
                if (Rain.playing) {
                    if (Rain.timerMinutes > 0 && Rain.endAt == 0L) Rain.endAt = System.currentTimeMillis() + Rain.timerMinutes * 60_000L
                    Rain.save(this); RainService.update(this); render()
                } else play()
            }
        }
        return VoiceParser.describe(c)
    }

    // ================================================================ voz y enlaces

    /**
     * Entradas posibles:
     *  - lluvia://play?sound=tormenta&min=45   (atajos y Google Assistant)
     *  - lluvia://voz                          (atajo "Comando de voz")
     *  - extra "feature" de Google Assistant
     *  - ACTION_PLAY_NOW                       (botón de Ajustes rápidos si el sistema no deja iniciar el sonido)
     *  - abrir la app normal: según "Al abrir la app" suena sola, escucha o no hace nada
     */
    private fun handleIntent(i: Intent?, fresh: Boolean) {
        val data = i?.data
        val feature = i?.getStringExtra("feature")
        when {
            i?.action == ACTION_PLAY_NOW -> if (!Rain.playing) handler.postDelayed({ if (!Rain.playing) play() }, 300)
            data?.scheme == "lluvia" && data.host == "voz" -> listen()
            data?.scheme == "lluvia" && data.host == "play" -> {
                val s = data.getQueryParameter("sound")
                val m = data.getQueryParameter("min")?.toIntOrNull()
                val c = Command(
                    sound = s?.takeIf { Rain.exists(it) } ?: s?.let { VoiceParser.parse(it)?.sound },
                    minutes = m?.coerceIn(0, Rain.MAX_MINUTES), play = true,
                )
                heard.text = t(R.string.started, apply(c))
            }
            !feature.isNullOrBlank() -> {
                val c = VoiceParser.parse(feature)
                if (c != null) heard.text = t(R.string.started, apply(c)) else listen()
            }
            fresh && !Rain.playing && i?.action == Intent.ACTION_MAIN -> when (Rain.openMode) {
                // "Ok Google, abre Nightfall Rain" -> empieza a sonar sola con el último sonido y temporizador.
                Rain.OPEN_PLAY -> handler.postDelayed({
                    if (Rain.playing) return@postDelayed
                    play()
                    heard.text = t(R.string.auto_started, Rain.name(Rain.sound),
                        if (Rain.timerMinutes > 0) Rain.fmtMin(Rain.timerMinutes) else t(R.string.no_limit))
                }, 300)
                Rain.OPEN_LISTEN -> if (askedPermission) pendingListen = true else listen()
                else -> {}
            }
        }
    }

    private fun listen() {
        val lang = App.locale().toLanguageTag()
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
            .putExtra(RecognizerIntent.EXTRA_PROMPT, t(R.string.voice_prompt))
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
        try {
            micBtn.isActivated = true
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQ_VOICE)
        } catch (e: ActivityNotFoundException) {
            micBtn.isActivated = false
            heard.text = t(R.string.no_recognizer)
        }
    }

    @Deprecated("Activity API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_EXPORT || requestCode == REQ_IMPORT || requestCode == REQ_CSV) {
            val uri = data?.data
            if (resultCode == RESULT_OK && uri != null) onDocument(requestCode, uri)
            return
        }
        if (requestCode == REQ_TONE) {
            if (resultCode != RESULT_OK) return
            @Suppress("DEPRECATION")
            val uri = data?.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            Rain.wakeTone = if (uri == null || uri == Settings.System.DEFAULT_ALARM_ALERT_URI) "" else uri.toString()
            changed()
            return
        }
        if (requestCode != REQ_VOICE) return
        micBtn.isActivated = false
        if (resultCode != RESULT_OK) return
        val options = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS).orEmpty()
        for (phrase in options) {
            val c = VoiceParser.parse(phrase, App.locale().language) ?: continue
            heard.text = t(R.string.heard, phrase, apply(c))
            return
        }
        heard.text = t(R.string.not_understood, options.firstOrNull() ?: "")
    }

    private fun askNotificationPermission(): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) { requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIF); return true }
        return false
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_NOTIF && pendingListen) { pendingListen = false; listen() }
    }

    companion object {
        /** Abrir y empezar a sonar (lo usa el botón de Ajustes rápidos si el sistema no deja iniciar el sonido directo). */
        const val ACTION_PLAY_NOW = "com.lluvia.nocturna.PLAY_NOW"
        private const val REQ_VOICE = 41
        private const val REQ_NOTIF = 42
        private const val REQ_TONE = 43
        private const val REQ_EXPORT = 44
        private const val REQ_IMPORT = 45
        private const val REQ_CSV = 46
    }
}
