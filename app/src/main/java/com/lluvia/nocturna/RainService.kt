package com.lluvia.nocturna

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager

/** Reproduce la lluvia en segundo plano (con la pantalla apagada), lleva el temporizador y el despertador. */
class RainService : Service() {
    companion object {
        const val ACTION_PLAY = "com.lluvia.nocturna.PLAY"
        const val ACTION_STOP = "com.lluvia.nocturna.STOP"
        const val ACTION_UPDATE = "com.lluvia.nocturna.UPDATE"
        /** Botón del widget: sonido y minutos del widget (no cambia el temporizador guardado). */
        const val ACTION_WIDGET_PLAY = "com.lluvia.nocturna.WIDGET_PLAY"
        /** Suma 15 minutos al temporizador (notificación). */
        const val ACTION_ADD15 = "com.lluvia.nocturna.ADD15"
        /** Inicia la última lluvia con el temporizador guardado (Ajustes rápidos). */
        const val ACTION_QUICK_PLAY = "com.lluvia.nocturna.QUICK_PLAY"
        /** Inicio automático por la noche (alarma programada). */
        const val ACTION_NIGHT = "com.lluvia.nocturna.NIGHT"
        /** Cambia el volumen de una capa de la mezcla mientras suena (mezclador). */
        const val ACTION_LAYER = "com.lluvia.nocturna.LAYER"
        /** Siesta o Dormir (extra [QuickMode.EXTRA]): lluvia con su duración y, en la siesta, alarma al terminar. */
        const val ACTION_PRESET = "com.lluvia.nocturna.PRESET"
        private const val CHANNEL = "lluvia"
        private const val NOTIF_ID = 7

        fun presetIntent(ctx: Context, p: QuickMode) =
            Intent(ctx, RainService::class.java).setAction(ACTION_PRESET).putExtra(QuickMode.EXTRA, p.code)

        fun preset(ctx: Context, p: QuickMode) = ctx.startForegroundService(presetIntent(ctx, p))

        fun play(ctx: Context) = ctx.startForegroundService(Intent(ctx, RainService::class.java).setAction(ACTION_PLAY))

        /** Aplica cambios de sonido, volumen o temporizador si ya está sonando. */
        fun update(ctx: Context) {
            if (Rain.playing) ctx.startService(Intent(ctx, RainService::class.java).setAction(ACTION_UPDATE))
        }

        fun stop(ctx: Context) {
            if (Rain.playing) ctx.startService(Intent(ctx, RainService::class.java).setAction(ACTION_STOP))
        }

        fun layer(ctx: Context, id: String, gain: Double) {
            if (Rain.playing) ctx.startService(Intent(ctx, RainService::class.java).setAction(ACTION_LAYER)
                .putExtra("id", id).putExtra("gain", gain))
        }
    }

    private val engine by lazy { RainEngine { name -> AudioLoader.load(applicationContext, name) } }
    private val handler = Handler(Looper.getMainLooper())
    private var currentSound = ""
    private var engineOn = false
    /** Volumen del teléfono antes de que la app lo cambiara (-1 = no se cambió) y el que puso la app. */
    private var savedPhoneVolume = -1
    private var appliedPhoneVolume = -1
    private var fading = false
    /** Otra app (por ejemplo una llamada) tiene el audio por un rato: la lluvia queda en silencio. */
    private var interrupted = false
    private fun baseVolume() = if (interrupted) 0f else Rain.volume
    private var wakeLock: PowerManager.WakeLock? = null
    private var focusRequest: AudioFocusRequest? = null
    private var lastNotifText = ""
    private var noisyRegistered = false
    private var startedAt = 0L
    private var stopReason = Stats.MANUAL

    /** Se desconectaron los auriculares (cable o Bluetooth): se detiene para que no suene por el altavoz. */
    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY && engineOn && Rain.stopOnUnplug) {
                stopReason = Stats.UNPLUGGED; stopAll()
            }
        }
    }

    private val ticker = object : Runnable {
        override fun run() {
            checkTimer()
            if (Rain.playing) handler.postDelayed(this, 500)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> { Scheduler.cancelNap(this); stopReason = Stats.MANUAL; stopAll(); return START_NOT_STICKY }
            ACTION_PRESET -> {
                val p = QuickMode.from(intent.getStringExtra(QuickMode.EXTRA)) ?: return START_NOT_STICKY
                if (!Rain.playing && !engineOn) Rain.load(this) // la app puede estar cerrada
                val now = System.currentTimeMillis()
                // Misma mezcla que el widget de 30 min: la última que sonó (o la elegida para el widget).
                Rain.sound = Rain.resolve(Rain.widgetSound)
                Rain.timerMinutes = p.minutes
                Rain.endAt = p.endAt(now)
                Scheduler.cancelNap(this)
                p.alarmAt(now)?.let { Scheduler.nap(this, it) }
                startPlaying()
                QuickMode.active = p
                RainWidget.refresh(this); NapWidget.refresh(this)
                // Aviso de que empezó (desde el widget no hay otra señal).
                android.widget.Toast.makeText(this, p.alarmAt(now)?.let {
                    t(R.string.preset_started_alarm, p.title, java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(it)))
                } ?: t(R.string.preset_started_plain, p.title, p.minutes), android.widget.Toast.LENGTH_LONG).show()
            }
            ACTION_UPDATE -> applyState()
            ACTION_ADD15 -> addMinutes(15)
            ACTION_LAYER -> intent.getStringExtra("id")?.let { if (engineOn) engine.setGain(it, intent.getDoubleExtra("gain", 1.0)) }
            ACTION_WIDGET_PLAY -> {
                QuickMode.active = null
                if (!Rain.playing && !engineOn) Rain.load(this) // la app puede estar cerrada
                Rain.sound = Rain.resolve(Rain.widgetSound)
                Rain.timerMinutes = Rain.widgetMinutes
                Rain.endAt = System.currentTimeMillis() + Rain.widgetMinutes * 60_000L
                startPlaying()
            }
            ACTION_QUICK_PLAY -> {
                QuickMode.active = null
                if (!Rain.playing && !engineOn) { Rain.load(this); Rain.endAt = 0L }
                startPlaying()
            }
            ACTION_NIGHT -> {
                QuickMode.active = null
                Rain.load(this)
                Scheduler.schedule(this) // programa la próxima noche
                if (engineOn) return START_NOT_STICKY // ya suena: no se interrumpe
                Rain.sound = Rain.resolve(Rain.nightSound)
                Rain.timerMinutes = Rain.nightTimer
                Rain.endAt = if (Rain.nightTimer > 0) System.currentTimeMillis() + Rain.nightTimer * 60_000L else 0L
                startPlaying()
            }
            else -> { QuickMode.active = null; startPlaying() }
        }
        return START_NOT_STICKY
    }

    private fun startPlaying() {
        createChannel()
        val n = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        else startForeground(NOTIF_ID, n)

        requestFocus()
        if (!noisyRegistered) {
            registerReceiver(noisyReceiver, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
            noisyRegistered = true
        }
        if (wakeLock == null) {
            wakeLock = (getSystemService(POWER_SERVICE) as PowerManager)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "lluvia:play").apply {
                    setReferenceCounted(false)
                    acquire((Rain.MAX_MINUTES + 10) * 60_000L)
                }
        }
        engine.setVolume(baseVolume())
        fading = false
        // Se usa el estado propio del motor: la pantalla marca Rain.playing antes de que llegue esta orden.
        if (!engineOn) {
            raisePhoneVolume(Rain.phoneVolume)
            engine.resetFade()
            engine.start(Rain.sound)
            currentSound = Rain.sound
            engineOn = true
            startedAt = System.currentTimeMillis()
            stopReason = Stats.MANUAL
        } else {
            engine.resetFade()
            if (currentSound != Rain.sound) { engine.setSound(Rain.sound); currentSound = Rain.sound }
        }
        Rain.playing = true
        Rain.endAt = if (Rain.timerMinutes > 0 && Rain.endAt == 0L)
            System.currentTimeMillis() + Rain.timerMinutes * 60_000L else Rain.endAt
        handler.removeCallbacks(ticker)
        handler.post(ticker)
        lastNotifText = ""
        refreshNotification()
    }

    private fun applyState() {
        if (!engineOn) return
        if (currentSound != Rain.sound) { engine.setSound(Rain.sound); currentSound = Rain.sound }
        engine.setVolume(baseVolume())
        if (Rain.timerMinutes > 0 && Rain.endAt == 0L) Rain.endAt = System.currentTimeMillis() + Rain.timerMinutes * 60_000L
        if (Rain.timerMinutes == 0) Rain.endAt = 0L
        if (fading) { engine.resetFade(); fading = false }
        lastNotifText = ""
        refreshNotification()
    }

    /** "+15 min": alarga el temporizador (o lo crea si no había) sin cambiar el guardado. */
    private fun addMinutes(m: Int) {
        if (!engineOn) return
        val base = if (Rain.endAt > System.currentTimeMillis()) Rain.endAt else System.currentTimeMillis()
        Rain.endAt = base + m * 60_000L
        if (Rain.timerMinutes == 0) Rain.timerMinutes = m
        if (fading) { engine.resetFade(); fading = false }
        lastNotifText = ""
        refreshNotification()
    }

    private fun checkTimer() {
        if (!Rain.playing || Rain.endAt == 0L) return
        val left = (Rain.endAt - System.currentTimeMillis()) / 1000.0
        // El apagado dura lo elegido en Ajustes, pero nunca más que lo que queda.
        if (left <= Rain.fadeSeconds && !fading) { fading = true; engine.fadeTo(0.0, maxOf(left, 0.5)) }
        if (left <= 0) { stopReason = Stats.TIMER; stopAll(); return }
        refreshNotification()
    }

    private fun stopAll() {
        handler.removeCallbacks(ticker)
        if (engineOn && startedAt > 0) Stats.record(this, startedAt, System.currentTimeMillis(), currentSound, stopReason)
        startedAt = 0L
        Rain.playing = false
        Rain.endAt = 0L
        QuickMode.active = null
        // El widget, la noche o "+15 min" solo valen para esta vez: se vuelve al temporizador guardado.
        Rain.timerMinutes = Rain.defaultTimer
        engine.stop()
        engineOn = false
        currentSound = ""
        abandonFocus()
        restorePhoneVolume()
        if (noisyRegistered) { try { unregisterReceiver(noisyReceiver) } catch (e: IllegalArgumentException) { }; noisyRegistered = false }
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        lastNotifText = ""
        RainWidget.refresh(this)
        NapWidget.refresh(this)
        RainTile.refresh(this)
        stopSelf()
    }

    override fun onDestroy() {
        if (engineOn || Rain.playing) stopAll()
        super.onDestroy()
    }

    // ---------------------------------------------------------------- volumen del teléfono

    /** Sube el volumen multimedia del teléfono al porcentaje pedido si está más bajo (nunca lo baja). */
    private fun raisePhoneVolume(pct: Int) {
        if (pct <= 0) return
        val am = getSystemService(AUDIO_SERVICE) as AudioManager
        try {
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val target = Math.round(max * pct / 100f).coerceIn(1, max)
            val prev = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            if (prev < target) {
                am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
                savedPhoneVolume = prev
                appliedPhoneVolume = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            }
        } catch (e: SecurityException) {
            // Con "No molestar" algunos teléfonos no dejan cambiar el volumen: se sigue sin cambiarlo.
        }
    }

    /** Devuelve el volumen anterior, salvo que la persona lo haya cambiado mientras sonaba. */
    private fun restorePhoneVolume() {
        if (savedPhoneVolume < 0) return
        val am = getSystemService(AUDIO_SERVICE) as AudioManager
        try {
            if (am.getStreamVolume(AudioManager.STREAM_MUSIC) == appliedPhoneVolume)
                am.setStreamVolume(AudioManager.STREAM_MUSIC, savedPhoneVolume, 0)
        } catch (e: SecurityException) { }
        savedPhoneVolume = -1; appliedPhoneVolume = -1
    }

    // ---------------------------------------------------------------- foco de audio

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS -> { stopReason = Stats.MANUAL; stopAll() }
            // Llamada, alarma de otra app, etc.: se silencia mientras dure (el temporizador sigue corriendo).
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> { interrupted = true; engine.setVolume(0f) }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> engine.setVolume(Rain.volume * 0.2f)
            AudioManager.AUDIOFOCUS_GAIN -> { interrupted = false; engine.setVolume(Rain.volume) }
        }
    }

    private fun requestFocus() {
        if (focusRequest != null) return
        val am = getSystemService(AUDIO_SERVICE) as AudioManager
        focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
            )
            .setOnAudioFocusChangeListener(focusListener, handler)
            .build()
        am.requestAudioFocus(focusRequest!!)
    }

    private fun abandonFocus() {
        interrupted = false
        focusRequest?.let { (getSystemService(AUDIO_SERVICE) as AudioManager).abandonAudioFocusRequest(it) }
        focusRequest = null
    }

    // ---------------------------------------------------------------- notificación

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, t(R.string.channel_name), NotificationManager.IMPORTANCE_LOW).apply {
                    setShowBadge(false)
                }
            )
        }
    }

    private fun statusText(): String {
        if (Rain.endAt == 0L) return t(R.string.notif_no_timer)
        val left = maxOf(0L, Rain.endAt - System.currentTimeMillis())
        val min = ((left + 59_999) / 60_000).toInt()
        return t(R.string.notif_timer, Rain.fmtMin(min))
    }

    private fun refreshNotification() {
        val text = Rain.name(Rain.sound) + statusText()
        if (text == lastNotifText) return
        RainWidget.refresh(this)
        NapWidget.refresh(this)
        RainTile.refresh(this)
        lastNotifText = text
        getSystemService(NotificationManager::class.java).notify(NOTIF_ID, buildNotification())
    }

    private fun buildNotification(): Notification {
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), flags)
        val stop = PendingIntent.getService(this, 1, Intent(this, RainService::class.java).setAction(ACTION_STOP), flags)
        val add = PendingIntent.getService(this, 2, Intent(this, RainService::class.java).setAction(ACTION_ADD15), flags)
        val b = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_drop)
            .setContentTitle(Rain.name(Rain.sound))
            .setContentText(statusText())
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_TRANSPORT)
        b.addAction(Notification.Action.Builder(null, t(R.string.add15), add).build())
        b.addAction(Notification.Action.Builder(null, t(R.string.stop), stop).build())
        // Cuenta atrás en vivo junto a la hora de la notificación.
        if (Rain.endAt > 0) b.setWhen(Rain.endAt).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true)
        else b.setShowWhen(false)
        return b.build()
    }
}
