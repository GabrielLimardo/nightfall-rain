package com.lluvia.nocturna

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import java.lang.ref.WeakReference

/**
 * El despertador: suena con un tono de alarma del teléfono (no con lluvia), por el canal de alarma, así que suena
 * aunque el móvil esté en silencio. El volumen sube poco a poco, vibra si se quiere, y se puede posponer.
 */
class AlarmService : Service() {
    companion object {
        const val ACTION_RING = "com.lluvia.nocturna.ALARM_RING"
        const val ACTION_SNOOZE = "com.lluvia.nocturna.ALARM_SNOOZE"
        const val ACTION_DISMISS = "com.lluvia.nocturna.ALARM_DISMISS"
        /** Extra: es una prueba desde la app (no se guarda ni se reprograma nada). */
        const val EXTRA_TEST = "test"
        /** Extra: suena de nuevo tras posponer. */
        const val EXTRA_SNOOZED = "snoozed"
        private const val CHANNEL = "alarma"
        private const val NOTIF_ID = 8
        /** Si nadie la apaga, se calla sola pasado este tiempo. */
        private const val AUTO_OFF_MIN = 20

        @Volatile var ringing = false
            private set
        @Volatile var ringStartedAt = 0L
            private set
        var screen: WeakReference<WakeActivity>? = null

        fun act(ctx: Context, action: String) = ctx.startService(Intent(ctx, AlarmService::class.java).setAction(action))

        fun test(ctx: Context) = ctx.startForegroundService(
            Intent(ctx, AlarmService::class.java).setAction(ACTION_RING).putExtra(EXTRA_TEST, true))

        /** Tono elegido, o el de alarma del teléfono si no hay uno o ya no existe. */
        fun toneUri(ctx: Context): Uri = Rain.wakeTone.takeIf { it.isNotEmpty() }?.let { Uri.parse(it) }
            ?: RingtoneManager.getActualDefaultRingtoneUri(ctx, RingtoneManager.TYPE_ALARM)
            ?: Settings.System.DEFAULT_ALARM_ALERT_URI

        fun toneName(ctx: Context): String = try {
            if (Rain.wakeTone.isEmpty()) t(R.string.phone_alarm)
            else RingtoneManager.getRingtone(ctx, Uri.parse(Rain.wakeTone))?.getTitle(ctx) ?: t(R.string.chosen_tone)
        } catch (e: Exception) { t(R.string.chosen_tone) }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var focus: AudioFocusRequest? = null
    private var savedAlarmVolume = -1
    private var appliedAlarmVolume = -1
    private var isTest = false
    private var level = 0f

    private val alarmAttrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()

    /** Sube el volumen del tono de a poco durante los minutos elegidos. */
    private val ramp = object : Runnable {
        override fun run() {
            val p = player ?: return
            val total = Rain.wakeRamp * 60_000f
            level = if (total <= 0f) 1f else (0.08f + 0.92f * (System.currentTimeMillis() - ringStartedAt) / total).coerceAtMost(1f)
            // Curva cuadrática: el oído percibe el volumen de forma logarítmica.
            val v = level * level
            try { p.setVolume(v, v) } catch (e: IllegalStateException) { }
            if (level < 1f) handler.postDelayed(this, 1000)
        }
    }

    private val autoOff = Runnable { dismiss() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_RING -> ring(intent.getBooleanExtra(EXTRA_TEST, false), intent.getBooleanExtra(EXTRA_SNOOZED, false))
            ACTION_SNOOZE -> snooze()
            ACTION_DISMISS -> dismiss()
            else -> if (!ringing) stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun ring(test: Boolean, snoozed: Boolean) {
        Rain.load(this)
        isTest = test
        startForegroundNow()
        if (!test) {
            if (!snoozed) {
                prefs().edit().putInt("alarmSnoozes", 0).apply()
                Scheduler.clearAdjusted(this)
            }
            Scheduler.schedule(this) // programa el próximo día
        }
        if (ringing) return
        ringing = true
        ringStartedAt = System.currentTimeMillis()
        RainService.stop(this) // si quedó lluvia sonando, se apaga

        wakeLock = (getSystemService(POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "lluvia:alarma").apply {
                setReferenceCounted(false); acquire((AUTO_OFF_MIN + 2) * 60_000L)
            }
        raiseAlarmVolume(Rain.wakeVolume)
        val am = getSystemService(AUDIO_SERVICE) as AudioManager
        focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(alarmAttrs).build()
        am.requestAudioFocus(focus!!)
        startTone()
        if (Rain.wakeVibrate) startVibration()
        handler.post(ramp)
        handler.postDelayed(autoOff, AUTO_OFF_MIN * 60_000L)
        // Con la pantalla encendida y desbloqueada el sistema no abre la pantalla completa: se abre a mano.
        if (test) startActivity(Intent(this, WakeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun startTone() {
        val candidates = listOfNotNull(
            toneUri(this),
            RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM),
            Settings.System.DEFAULT_ALARM_ALERT_URI,
            Settings.System.DEFAULT_RINGTONE_URI,
        ).distinct()
        for (uri in candidates) {
            try {
                player = MediaPlayer().apply {
                    setAudioAttributes(alarmAttrs)
                    setDataSource(this@AlarmService, uri)
                    isLooping = true
                    prepare()
                    setVolume(0.01f, 0.01f)
                    start()
                }
                return
            } catch (e: Exception) {
                player?.release(); player = null
            }
        }
        // Sin ningún tono disponible: al menos vibra.
        startVibration()
    }

    private fun startVibration() {
        val v = if (Build.VERSION.SDK_INT >= 31) getSystemService(VibratorManager::class.java)?.defaultVibrator
        else @Suppress("DEPRECATION") getSystemService(VIBRATOR_SERVICE) as? Vibrator
        if (v == null || !v.hasVibrator()) return
        vibrator = v
        val effect = VibrationEffect.createWaveform(longArrayOf(0, 700, 700), 0)
        @Suppress("DEPRECATION") v.vibrate(effect, alarmAttrs)
    }

    private fun snooze() {
        if (!ringing) { stopSelf(); return }
        val at = System.currentTimeMillis() + Rain.wakeSnooze * 60_000L
        if (!isTest) {
            val n = prefs().getInt("alarmSnoozes", 0) + 1
            prefs().edit().putInt("alarmSnoozes", n).apply()
            Scheduler.snooze(this, at)
        }
        silence()
        val nm = getSystemService(NotificationManager::class.java)
        if (!isTest) nm.notify(NOTIF_ID + 1, Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_drop)
            .setContentTitle(t(R.string.snoozed))
            .setContentText(t(R.string.rings_again, java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(at))))
            .addAction(Notification.Action.Builder(null, t(R.string.off_now),
                PendingIntent.getService(this, 61, Intent(this, AlarmService::class.java).setAction(ACTION_DISMISS),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).build())
            .setOngoing(false).build())
        finishService()
    }

    private fun dismiss() {
        val wasSnoozed = prefs().getInt("alarmSnoozes", 0)
        Scheduler.cancelSnooze(this)
        getSystemService(NotificationManager::class.java).cancel(NOTIF_ID + 1)
        if ((ringing || wasSnoozed > 0) && !isTest) {
            SleepLog.recordAlarm(this, System.currentTimeMillis(), wasSnoozed)
            prefs().edit().putInt("alarmSnoozes", 0).apply()
        }
        silence()
        finishService()
    }

    private fun silence() {
        handler.removeCallbacks(ramp); handler.removeCallbacks(autoOff)
        player?.let { try { it.stop() } catch (e: IllegalStateException) { }; it.release() }
        player = null
        vibrator?.cancel(); vibrator = null
        focus?.let { (getSystemService(AUDIO_SERVICE) as AudioManager).abandonAudioFocusRequest(it) }
        focus = null
        restoreAlarmVolume()
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        ringing = false
        screen?.get()?.finish()
    }

    private fun finishService() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        if (ringing) silence()
        super.onDestroy()
    }

    private fun prefs() = getSharedPreferences("lluvia", Context.MODE_PRIVATE)

    // ---------------------------------------------------------------- volumen de alarma

    private fun raiseAlarmVolume(pct: Int) {
        val am = getSystemService(AUDIO_SERVICE) as AudioManager
        try {
            val max = am.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            val target = Math.round(max * pct / 100f).coerceIn(1, max)
            val prev = am.getStreamVolume(AudioManager.STREAM_ALARM)
            if (prev < target) {
                am.setStreamVolume(AudioManager.STREAM_ALARM, target, 0)
                savedAlarmVolume = prev; appliedAlarmVolume = am.getStreamVolume(AudioManager.STREAM_ALARM)
            }
        } catch (e: SecurityException) { }
    }

    private fun restoreAlarmVolume() {
        if (savedAlarmVolume < 0) return
        val am = getSystemService(AUDIO_SERVICE) as AudioManager
        try {
            if (am.getStreamVolume(AudioManager.STREAM_ALARM) == appliedAlarmVolume)
                am.setStreamVolume(AudioManager.STREAM_ALARM, savedAlarmVolume, 0)
        } catch (e: SecurityException) { }
        savedAlarmVolume = -1; appliedAlarmVolume = -1
    }

    // ---------------------------------------------------------------- notificación

    private fun startForegroundNow() {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, t(R.string.alarm), NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null) // el tono lo pone el servicio
                enableVibration(false)
                setBypassDnd(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            })
        }
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val full = PendingIntent.getActivity(this, 60,
            Intent(this, WakeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION), flags)
        val snooze = PendingIntent.getService(this, 62, Intent(this, AlarmService::class.java).setAction(ACTION_SNOOZE), flags)
        val off = PendingIntent.getService(this, 63, Intent(this, AlarmService::class.java).setAction(ACTION_DISMISS), flags)
        val n = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_drop)
            .setContentTitle(t(R.string.alarm))
            .setContentText(java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date()))
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setContentIntent(full)
            .setFullScreenIntent(full, true)
            .addAction(Notification.Action.Builder(null, t(R.string.snooze_n, Rain.wakeSnooze), snooze).build())
            .addAction(Notification.Action.Builder(null, t(R.string.turn_off), off).build())
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        else startForeground(NOTIF_ID, n)
    }
}
