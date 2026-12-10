package com.lluvia.nocturna

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import kotlin.random.Random

/** Fondo animado de lluvia cayendo. */
class RainView @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : View(ctx, attrs) {
    var intensity = .15f
    var storm = false
    private var running = false
    private val bg = ctx.getColor(R.color.bg)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ctx.getColor(R.color.accent); strokeWidth = 1.2f * resources.displayMetrics.density
        strokeCap = Paint.Cap.ROUND
    }
    private val glow = Paint()
    private val flash = Paint().apply { color = 0xFFBED2EB.toInt() }
    private var drops = Array(0) { FloatArray(5) }
    private var nextFlash = 0L
    private var flashStart = 0L

    fun start() { running = true; postInvalidateOnAnimation() }
    fun stop() { running = false }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        val d = resources.displayMetrics.density
        drops = Array(220) { mk(w, h, d, true) }
        glow.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), 0x59283E54, 0x000B1118, Shader.TileMode.CLAMP)
    }

    private fun mk(w: Int, h: Int, d: Float, any: Boolean) = floatArrayOf(
        Random.nextFloat() * w * 1.2f,
        if (any) Random.nextFloat() * h else -20f,
        (8 + Random.nextFloat() * 22) * d,
        (3 + Random.nextFloat() * 5) * d,
        .08f + Random.nextFloat() * .25f,
    )

    override fun onDraw(c: Canvas) {
        c.drawColor(bg)
        c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), glow)
        val now = System.currentTimeMillis()
        if (storm) {
            if (nextFlash == 0L) nextFlash = now + 4000 + Random.nextLong(10000)
            if (now > nextFlash) { flashStart = now; nextFlash = now + 14000 + Random.nextLong(21000) }
            val since = now - flashStart
            if (since in 0..350) {
                flash.alpha = (46 * (1 - since / 350f)).toInt()
                c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), flash)
            }
        } else nextFlash = 0L
        val n = (drops.size * intensity.coerceAtMost(1f)).toInt()
        val sp = if (intensity > .15f) 1f else .5f
        val d = resources.displayMetrics.density
        for (i in 0 until n) {
            val p = drops[i]
            paint.alpha = (p[4] * 255).toInt()
            c.drawLine(p[0], p[1], p[0] - p[2] * .18f, p[1] + p[2], paint)
            p[1] += p[3] * sp * (.6f + intensity * .6f)
            p[0] -= p[3] * .18f * sp
            if (p[1] > height || p[0] < -20) drops[i] = mk(width, height, d, false)
        }
        if (running) postInvalidateOnAnimation()
    }
}
