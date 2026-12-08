package com.lluvia.nocturna

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh
import kotlin.random.Random

/**
 * Mezcla los sonidos de lluvia en tiempo real: sintetizados o grabaciones reales en bucle.
 * [loader] decodifica una grabación (assets/sounds/<nombre>.ogg); en las pruebas puede ser falso.
 */
class RainEngine(private val loader: ((String) -> Clip?)? = null) {
    private val sr = 44100.0
    private val lock = Any()
    private val layers = ArrayList<Src>()
    private var thread: Thread? = null
    @Volatile private var running = false

    private var volume = 0.7
    private var volTarget = 0.7
    private var fade = 1.0
    private var fadeStep = 0.0
    private var fadeTarget = 1.0

    /** Momento (System.currentTimeMillis) del último trueno, para la UI. */
    @Volatile var lastThunder = 0L

    fun start(sound: String) {
        synchronized(lock) {
            fade = 1.0; fadeStep = 0.0; fadeTarget = 1.0
            if (layers.none { it.target > 0 }) for ((id, g) in Rain.parts(sound)) layers.add(makeLayer(id, g))
        }
        if (running) return
        running = true
        thread = Thread({ loop() }, "rain-audio").apply {
            priority = Thread.MAX_PRIORITY
            start()
        }
    }

    fun stop() {
        running = false
        thread?.join(1500)
        thread = null
        synchronized(lock) { layers.clear() }
    }

    /** Cambia a un sonido o a una mezcla ("mix:<nombre>") con un cruce suave. */
    fun setSound(sound: String) = setMix(Rain.parts(sound))

    /** Hace sonar varias capas a la vez, cada una con su volumen (0..1). */
    fun setMix(parts: List<Pair<String, Double>>) = synchronized(lock) {
        layers.forEach { it.target = 0.0 }
        for ((id, g) in parts) layers.add(makeLayer(id, g))
    }

    /** Cambia el volumen de una capa que ya suena (para el mezclador, sin cortar el sonido). */
    fun setGain(id: String, g: Double) = synchronized(lock) {
        val l = layers.lastOrNull { it.id == id && it.target > 0 }
        if (l != null) l.target = g.coerceIn(0.001, 1.0) else if (g > 0) layers.add(makeLayer(id, g))
    }

    private fun makeLayer(id: String, mixGain: Double = 1.0): Src {
        val s = Rain.find(id)
        val group = s?.group ?: 1
        // Suaves más bajos, intensos más altos (el control de volumen sigue mandando).
        val g = when (group) { 0 -> .45; 1, 3 -> .7; else -> 1.0 }
        val src = if (s?.file != null) SampleLayer(s.file, g) else Layer(id, g)
        src.id = id; src.target = mixGain.coerceIn(0.001, 1.0)
        return src
    }

    fun setVolume(v: Float) = synchronized(lock) { volTarget = v.toDouble().coerceIn(0.0, 1.0) }

    /** Baja el volumen hasta [to] en [seconds] (para el final del temporizador). */
    fun fadeTo(to: Double, seconds: Double) = synchronized(lock) {
        fadeTarget = to
        fadeStep = if (seconds <= 0) 1.0 else abs(to - fade) / (seconds * sr)
    }

    fun resetFade() = synchronized(lock) { fade = 1.0; fadeTarget = 1.0; fadeStep = 0.0 }

    /** Empieza en silencio y sube hasta el volumen normal en [seconds] (despertador). */
    fun fadeIn(seconds: Double) = synchronized(lock) {
        fade = 0.0; fadeTarget = 1.0; fadeStep = 1.0 / (maxOf(seconds, 1.0) * sr)
    }

    private fun loop() {
        val minBuf = AudioTrack.getMinBufferSize(
            sr.toInt(), AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_FLOAT
        )
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(sr.toInt())
                    .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                    .build()
            )
            .setBufferSizeInBytes(maxOf(minBuf * 2, 8192 * 4))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        val frames = 1024
        val buf = FloatArray(frames * 2)
        track.play()
        try {
            while (running) {
                render(buf, frames)
                track.write(buf, 0, buf.size, AudioTrack.WRITE_BLOCKING)
            }
        } finally {
            track.stop()
            track.release()
        }
    }

    internal val layerCount get() = synchronized(lock) { layers.size }

    internal fun render(out: FloatArray, frames: Int) = synchronized(lock) {
        for (i in 0 until frames) {
            var l = 0.0
            var r = 0.0
            val it = layers.iterator()
            while (it.hasNext()) {
                val layer = it.next()
                layer.next()
                l += layer.outL; r += layer.outR
                if (layer.dead()) it.remove()
            }
            volume += (volTarget - volume) * 0.0005
            if (fade != fadeTarget) {
                fade = if (fade > fadeTarget) maxOf(fadeTarget, fade - fadeStep) else min(fadeTarget, fade + fadeStep)
            }
            val g = volume * fade
            out[i * 2] = tanh(l * g).toFloat()
            out[i * 2 + 1] = tanh(r * g).toFloat()
        }
    }

    // ---------------------------------------------------------------- bloques de sonido

    private class Biquad(type: Int, f: Double, q: Double, sr: Double) {
        private var b0 = 0.0; private var b1 = 0.0; private var b2 = 0.0
        private var a1 = 0.0; private var a2 = 0.0
        private var x1 = 0.0; private var x2 = 0.0; private var y1 = 0.0; private var y2 = 0.0
        private val t = type; private val q0 = q; private val rate = sr

        init { set(f) }

        fun set(f: Double) {
            val w = 2 * PI * min(f, rate * 0.45) / rate
            val c = cos(w); val alpha = sin(w) / (2 * q0)
            when (t) {
                LP -> { b0 = (1 - c) / 2; b1 = 1 - c; b2 = (1 - c) / 2 }
                HP -> { b0 = (1 + c) / 2; b1 = -(1 + c); b2 = (1 + c) / 2 }
                else -> { b0 = alpha; b1 = 0.0; b2 = -alpha }
            }
            val a0 = 1 + alpha
            a1 = -2 * c / a0; a2 = (1 - alpha) / a0
            b0 /= a0; b1 /= a0; b2 /= a0
        }

        fun p(x: Double): Double {
            val y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
            x2 = x1; x1 = x; y2 = y1; y1 = y
            return y
        }

        companion object { const val LP = 0; const val HP = 1; const val BP = 2 }
    }

    private class Noise(val type: Int) {
        private var b0 = 0.0; private var b1 = 0.0; private var b2 = 0.0; private var b3 = 0.0
        private var b4 = 0.0; private var b5 = 0.0; private var b6 = 0.0; private var last = 0.0

        fun next(): Double {
            val w = Random.nextDouble() * 2 - 1
            return when (type) {
                WHITE -> w
                PINK -> {
                    b0 = .99886 * b0 + w * .0555179; b1 = .99332 * b1 + w * .0750759
                    b2 = .969 * b2 + w * .153852; b3 = .8665 * b3 + w * .3104856
                    b4 = .55 * b4 + w * .5329522; b5 = -.7616 * b5 - w * .016898
                    val o = (b0 + b1 + b2 + b3 + b4 + b5 + b6 + w * .5362) * .11
                    b6 = w * .115926; o
                }
                else -> { last = (last + .02 * w) / 1.02; last * 3.5 }
            }
        }

        companion object { const val WHITE = 0; const val PINK = 1; const val BROWN = 2 }
    }

    /** Ruido de fondo continuo en estéreo. */
    private inner class Bed(type: Int, hp: Double, lp: Double, val g: Double, val lfo: Double = 0.0, val lfoRate: Double = 0.1) {
        private val nL = Noise(type); private val nR = Noise(type)
        private val hL = Biquad(Biquad.HP, hp, .707, sr); private val hR = Biquad(Biquad.HP, hp, .707, sr)
        private val lL = Biquad(Biquad.LP, lp, .707, sr); private val lR = Biquad(Biquad.LP, lp, .707, sr)
        private var phase = Random.nextDouble() * 2 * PI
        var l = 0.0; var r = 0.0
        fun next() {
            var gg = g
            if (lfo != 0.0) { phase += 2 * PI * lfoRate / sr; gg += lfo * sin(phase) }
            l = lL.p(hL.p(nL.next())) * gg
            r = lR.p(hR.p(nR.next())) * gg
        }
    }

    private abstract class Ev {
        var l = 0.0; var r = 0.0; var done = false
        abstract fun next()
        protected fun panGains(pan: Double): Pair<Double, Double> {
            val a = (pan + 1) * PI / 4
            return Pair(cos(a) * sqrt(2.0), sin(a) * sqrt(2.0))
        }
    }

    /** Gota: ráfaga corta de ruido filtrado. */
    private inner class Drop(f: Double, q: Double, val g: Double, val dur: Double) : Ev() {
        private val bp = Biquad(Biquad.BP, f, q, sr)
        private val n = Noise(Noise.WHITE)
        private val pg = panGains(Random.nextDouble() * 1.6 - .8)
        private val att = .002
        private val k = ln(g / .0001) / (dur - att)
        private var t = 0.0
        override fun next() {
            val env = if (t < att) g * t / att else g * exp(-(t - att) * k)
            val s = bp.p(n.next()) * env
            l = s * pg.first; r = s * pg.second
            t += 1 / sr
            if (t > dur + .01) done = true
        }
    }

    /** Gotita tonal (cae en vidrio o en una hoja). */
    private inner class Blip(val f: Double, val g: Double) : Ev() {
        private val pg = panGains(Random.nextDouble() * 1.4 - .7)
        private var t = 0.0; private var ph = 0.0
        override fun next() {
            val fr = f * exp(ln(.55) * min(t / .08, 1.0))
            ph += 2 * PI * fr / sr
            val env = if (t < .003) g * t / .003 else g * exp(-(t - .003) * ln(g / .0001) / .117)
            val s = sin(ph) * env
            l = s * pg.first; r = s * pg.second
            t += 1 / sr
            if (t > .13) done = true
        }
    }

    /** Canto de grillo: pulsos agudos muy rápidos. */
    private inner class Chirp(val f: Double, val g: Double) : Ev() {
        private val pg = panGains(Random.nextDouble() * 1.6 - .8)
        private val pulses = 3 + Random.nextInt(4)
        private val len = pulses * .045
        private var t = 0.0; private var ph = 0.0
        override fun next() {
            ph += 2 * PI * f / sr
            val inPulse = (t % .045) < .025
            val env = if (inPulse) g * sin(PI * (t % .045) / .025) else 0.0
            val s = sin(ph) * env
            l = s * pg.first; r = s * pg.second
            t += 1 / sr
            if (t > len) done = true
        }
    }

    /** Trueno lejano. */
    private inner class Thunder : Ev() {
        private val n = Noise(Noise.BROWN)
        private val lp = Biquad(Biquad.LP, 900.0, .707, sr)
        private val peak = .6 + Random.nextDouble() * .6
        private val len = 5 + Random.nextDouble() * 5
        private val atk = .25 + Random.nextDouble() * .8
        private var t = 0.0; private var c = 0
        override fun next() {
            if (c++ % 256 == 0) lp.set(900 * exp(ln(120.0 / 900) * min(t / 6, 1.0)))
            val env = when {
                t < atk -> peak * t / atk
                t < 1.6 -> peak - (peak * .5) * (t - atk) / (1.6 - atk)
                t < 2.2 -> peak * .5 + peak * .2 * (t - 1.6) / .6
                else -> peak * .7 * exp(ln(.001 / (peak * .7)) * (t - 2.2) / (len - 2.2))
            }
            val s = lp.p(n.next()) * env
            l = s; r = s
            t += 1 / sr
            if (t > len) done = true
        }
    }

    // ---------------------------------------------------------------- recetas

    private abstract class Src {
        var id = ""
        var gain = 0.0; var target = 1.0
        var outL = 0.0; var outR = 0.0
        abstract fun next()
        fun dead() = target == 0.0 && gain <= 0.0
    }

    /** Grabación real en bucle, con un cruce de 2 s entre el final y el principio para que no se note el corte. */
    private inner class SampleLayer(val file: String, val level: Double) : Src() {
        @Volatile private var clip: Clip? = null
        private var pos = 0
        private val ramp = 1 / (2.5 * sr)

        init {
            Thread({ clip = try { loader?.invoke(file) } catch (e: Exception) { null } }, "rain-load").start()
        }

        override fun next() {
            val c = clip
            if (c == null || c.frames < sr * 6) { outL = 0.0; outR = 0.0; if (target == 0.0) gain = 0.0; return }
            if (gain < target) gain = min(target, gain + ramp) else if (gain > target) gain = maxOf(target, gain - ramp)
            val n = c.frames; val xf = (2 * sr).toInt(); val start = n - xf
            var l = c.l(pos); var r = c.r(pos)
            if (pos >= start) {
                val k = (pos - start).toDouble() / xf * PI / 2
                val a = cos(k); val b = sin(k); val h = pos - start
                l = l * a + c.l(h) * b; r = r * a + c.r(h) * b
            }
            pos++
            if (pos >= n) pos = xf
            outL = l * gain * level; outR = r * gain * level
        }
    }

    private inner class Layer(sound: String, private val groupGain: Double) : Src() {
        private val beds = ArrayList<Bed>()
        private val evs = ArrayList<Ev>()
        private var rate = 10.0
        private var spawn: () -> Ev = { Drop(3000.0, 2.0, .05, .03) }
        private var rare: (() -> Ev)? = null
        private var rareMin = 0.0; private var rareMax = 0.0
        private var nextEv = 0.0; private var nextRare = 0.0; private var t = 0.0
        /** Ganancia para que todos los sonidos suenen con un volumen parecido (medido en las pruebas). */
        private var level = 1.0
        private val ramp = 1 / (2.5 * sr)

        private fun rnd(a: Double, b: Double) = a + Random.nextDouble() * (b - a)

        init {
            when (sound) {
                "fuerte" -> {
                    level = 2.0
                    beds += Bed(Noise.WHITE, 300.0, 9000.0, .22, .04, .07)
                    beds += Bed(Noise.PINK, 80.0, 2500.0, .55)
                    beds += Bed(Noise.BROWN, 20.0, 400.0, .25)
                    rate = 40.0; spawn = { Drop(rnd(1500.0, 6500.0), 1.5, rnd(.05, .15), .05) }
                }
                "tormenta" -> {
                    level = 1.5
                    beds += Bed(Noise.WHITE, 300.0, 8000.0, .2, .06, .05)
                    beds += Bed(Noise.PINK, 60.0, 2200.0, .6)
                    beds += Bed(Noise.BROWN, 20.0, 300.0, .35)
                    rate = 35.0; spawn = { Drop(rnd(1500.0, 6000.0), 1.5, rnd(.05, .14), .05) }
                    rare = { lastThunder = System.currentTimeMillis(); Thunder() }
                    rareMin = 14.0; rareMax = 35.0; nextRare = rnd(3.0, 11.0)
                }
                "techo" -> {
                    level = 8.0
                    beds += Bed(Noise.PINK, 300.0, 5000.0, .25)
                    rate = 30.0
                    spawn = { val x = Random.nextDouble(); Drop(rnd(1800.0, 5300.0), rnd(8.0, 20.0), .08 + x * .22, .06 + x * .06) }
                }
                "ventana" -> {
                    level = 8.0
                    beds += Bed(Noise.PINK, 400.0, 4000.0, .18)
                    beds += Bed(Noise.BROWN, 20.0, 250.0, .12)
                    rate = 7.0
                    spawn = { if (Random.nextDouble() < .55) Blip(rnd(900.0, 2700.0), rnd(.03, .09)) else Drop(rnd(3000.0, 6000.0), 4.0, .06, .03) }
                }
                "bosque" -> {
                    level = 3.5
                    beds += Bed(Noise.PINK, 200.0, 3500.0, .4)
                    beds += Bed(Noise.BROWN, 60.0, 600.0, .3, .22, .06)
                    rate = 12.0
                    spawn = { if (Random.nextDouble() < .25) Blip(rnd(700.0, 1600.0), .03) else Drop(rnd(1200.0, 4200.0), 3.0, rnd(.06, .14), .06) }
                }
                "lejana" -> { // llovizna lejana: oscura y sin gotas cercanas
                    level = 6.0
                    beds += Bed(Noise.PINK, 150.0, 1800.0, .45, .06, .03)
                    beds += Bed(Noise.BROWN, 40.0, 500.0, .12)
                    rate = 6.0; spawn = { Drop(rnd(900.0, 2200.0), 1.5, rnd(.02, .05), .05) }
                }
                "goteo" -> { // gotas sueltas después de la lluvia
                    level = 18.0
                    beds += Bed(Noise.BROWN, 40.0, 300.0, .06)
                    rate = 2.5
                    spawn = { if (Random.nextDouble() < .7) Blip(rnd(500.0, 1500.0), rnd(.06, .12)) else Drop(rnd(1500.0, 3500.0), 6.0, .08, .04) }
                }
                "carpa" -> { // lluvia sobre la tela de una carpa
                    level = 7.0
                    beds += Bed(Noise.PINK, 120.0, 1500.0, .28)
                    rate = 28.0
                    spawn = { val x = Random.nextDouble(); Drop(rnd(300.0, 1000.0), rnd(2.0, 5.0), .12 + x * .25, .05 + x * .04) }
                }
                "rosa" -> { level = 2.9; beds += Bed(Noise.PINK, 20.0, 16000.0, .35) }
                "marron" -> { level = 2.4; beds += Bed(Noise.BROWN, 20.0, 16000.0, .35) }
                "blanco" -> { level = 1.1; beds += Bed(Noise.WHITE, 20.0, 16000.0, .3) }
                "ventilador" -> {
                    level = 2.0
                    beds += Bed(Noise.BROWN, 40.0, 700.0, .4, .04, 9.0)
                    beds += Bed(Noise.PINK, 200.0, 2500.0, .07)
                    rate = 0.0001
                }
                "mar" -> {
                    level = 2.2
                    beds += Bed(Noise.PINK, 100.0, 3000.0, .3, .28, .08)
                    beds += Bed(Noise.BROWN, 20.0, 400.0, .25, .2, .08)
                    rate = 0.0001
                }
                "viento" -> {
                    level = 3.5
                    beds += Bed(Noise.BROWN, 80.0, 900.0, .35, .25, .05)
                    beds += Bed(Noise.PINK, 400.0, 1800.0, .08, .07, .11)
                    rate = 0.0001
                }
                "fogata" -> {
                    level = 6.0
                    beds += Bed(Noise.BROWN, 20.0, 300.0, .15)
                    rate = 9.0
                    spawn = { if (Random.nextDouble() < .85) Drop(rnd(1500.0, 5000.0), .8, rnd(.08, .35), rnd(.008, .02)) else Drop(rnd(400.0, 900.0), 1.0, rnd(.3, .5), .04) }
                }
                "grillos" -> {
                    level = 8.0
                    beds += Bed(Noise.PINK, 2000.0, 6000.0, .01)
                    rate = 3.0; spawn = { Chirp(rnd(4200.0, 5200.0), rnd(.04, .1)) }
                }
                "truenos" -> {
                    level = 3.2
                    beds += Bed(Noise.BROWN, 20.0, 200.0, .03)
                    rate = 0.0001
                    rare = { lastThunder = System.currentTimeMillis(); Thunder() }
                    rareMin = 12.0; rareMax = 30.0; nextRare = rnd(2.0, 6.0)
                }
                else -> { // suave
                    level = 6.0
                    beds += Bed(Noise.PINK, 500.0, 7000.0, .35)
                    beds += Bed(Noise.WHITE, 4000.0, 12000.0, .04)
                    rate = 18.0; spawn = { Drop(rnd(2500.0, 6500.0), 2.0, rnd(.05, .13), .03) }
                }
            }
            if (rare == null) nextRare = Double.MAX_VALUE
            if (rate < 0.01) nextEv = Double.MAX_VALUE // solo fondo continuo, sin gotas
            level *= groupGain
        }

        override fun next() {
            if (gain < target) gain = min(target, gain + ramp) else if (gain > target) gain = maxOf(target, gain - ramp)
            if (t >= nextEv) { evs += spawn(); nextEv = t - ln(1 - Random.nextDouble()) / rate }
            if (t >= nextRare) { rare?.let { evs += it() }; nextRare = t + rnd(rareMin, rareMax) }
            var l = 0.0; var r = 0.0
            for (b in beds) { b.next(); l += b.l; r += b.r }
            var i = 0
            while (i < evs.size) {
                val e = evs[i]; e.next(); l += e.l; r += e.r
                if (e.done) evs.removeAt(i) else i++
            }
            outL = l * gain * level; outR = r * gain * level
            t += 1 / sr
        }
    }
}
