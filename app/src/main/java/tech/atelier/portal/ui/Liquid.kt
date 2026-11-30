package tech.atelier.portal.ui

import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import kotlin.math.atan2

/**
 * Liquid Glass, drawn by hand. Android won't let an overlay see the screen behind it, so there is
 * no true lensing; instead the glass is built from the cues the eye reads as thick, clear glass:
 *
 *  - a very transparent body (Clear) or a frosted one (Tinted),
 *  - a thin specular rim that is brightest where the light comes from and on the opposite edge,
 *  - a soft bright band just inside the edge, where real glass bends light (its "thickness"),
 *  - a faint sheen across the top,
 *  - controls that light up from the point you touch.
 *
 * The light comes from the top left and drifts toward the pointer when you hover.
 */
class LiquidGlass(private val ctx: Context, private val pal: Palette) {
    private val body = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val bloom = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val band = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val sheen = Paint(Paint.ANTI_ALIAS_FLAG)
    private val touch = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val m = Matrix()

    private val rimHi = if (pal.dark) 0.85f else 1f
    private val rimLo = if (pal.dark) 0.10f else 0.35f

    private var rimFor = 0L
    private var bandFor = 0L
    private var sheenFor = 0L

    private fun white(a: Float) = Color.argb((a.coerceIn(0f, 1f) * 255).toInt(), 255, 255, 255)

    private fun rimShader(cx: Float, cy: Float, angleDeg: Float, strength: Float): Shader {
        // Bright toward the light, a softer echo on the opposite edge, dim at the sides.
        val hi = white(rimHi * strength)
        val echo = white(rimHi * 0.55f * strength)
        val lo = white(rimLo * strength)
        val g = SweepGradient(cx, cy,
            intArrayOf(hi, white(rimHi * 0.5f * strength), lo, lo, echo, lo, lo, white(rimHi * 0.5f * strength), hi),
            floatArrayOf(0f, 0.08f, 0.2f, 0.38f, 0.5f, 0.62f, 0.8f, 0.92f, 1f))
        m.reset()
        m.setRotate(angleDeg, cx, cy)
        g.setLocalMatrix(m)
        return g
    }

    /**
     * Draws a glass surface in [r] with corner radius [radius].
     * [lightX], [lightY]: where the light comes from, -1..1 relative to the centre.
     * [thick]: 1 for the shelf, smaller for controls inside it.
     */
    fun draw(c: Canvas, r: RectF, radius: Float, lightX: Float, lightY: Float, fill: Int, thick: Float = 1f) {
        path.reset()
        path.addRoundRect(r, radius, radius, Path.Direction.CW)

        body.color = fill
        c.drawRoundRect(r, radius, radius, body)

        c.save()
        c.clipPath(path)

        // Inner refraction band: the edge of thick glass catches more light.
        val bw = ctx.dp(12f) * thick
        val bk = (bw * 100).toLong() xor (if (pal.dark) 1L else 2L)
        if (bandFor != bk) {
            bandFor = bk
            band.strokeWidth = bw
            band.maskFilter = BlurMaskFilter(bw * 0.6f, BlurMaskFilter.Blur.NORMAL)
        }
        band.color = white(if (pal.dark) 0.07f else 0.32f)
        c.drawPath(path, band)

        // Sheen across the top third.
        val sk = (r.top * 7 + r.height()).toLong()
        if (sheenFor != sk) {
            sheenFor = sk
            sheen.shader = LinearGradient(0f, r.top, 0f, r.top + r.height() * 0.45f,
                white(if (pal.dark) 0.09f else 0.30f), white(0f), Shader.TileMode.CLAMP)
        }
        c.drawRect(r, sheen)
        c.restore()

        // Specular rim and its bloom.
        val angle = Math.toDegrees(atan2(lightY.toDouble(), lightX.toDouble())).toFloat()
        val key = (angle * 10).toLong() * 31 + (r.width() * 3 + r.height()).toLong()
        if (rimFor != key) {
            rimFor = key
            rim.shader = rimShader(r.centerX(), r.centerY(), angle, 1f)
            bloom.shader = rimShader(r.centerX(), r.centerY(), angle, 0.45f)
        }
        val inset = ctx.dp(0.6f)
        r.inset(inset, inset)
        rim.strokeWidth = ctx.dp(1.1f)
        bloom.strokeWidth = ctx.dp(3f) * thick.coerceAtLeast(0.6f)
        bloom.maskFilter = BlurMaskFilter(ctx.dp(2.5f), BlurMaskFilter.Blur.NORMAL)
        c.drawRoundRect(r, radius - inset, radius - inset, bloom)
        c.drawRoundRect(r, radius - inset, radius - inset, rim)
        r.inset(-inset, -inset)
    }

    /** The light that blooms from a touch or the pointer on interactive glass. [amount] 0..1. */
    fun drawTouchLight(c: Canvas, r: RectF, radius: Float, x: Float, y: Float, amount: Float, tint: Int) {
        if (amount <= 0.01f) return
        val reach = maxOf(r.width(), r.height()) * 0.9f
        val core = (tint and 0x00FFFFFF) or ((0.35f * amount * 255).toInt().coerceIn(0, 255) shl 24)
        touch.shader = RadialGradient(x, y, reach, intArrayOf(white(0.38f * amount), core, 0), floatArrayOf(0f, 0.35f, 1f), Shader.TileMode.CLAMP)
        c.drawRoundRect(r, radius, radius, touch)
    }
}
