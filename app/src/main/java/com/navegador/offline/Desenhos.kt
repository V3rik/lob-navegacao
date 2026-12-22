package com.navegador.offline

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.View
import kotlin.math.min

/** Imagens desenhadas no próprio app: seta do carro e marcadores de alerta no mapa. */
object Desenhos {

    fun carro(ctx: Context): Bitmap {
        val d = ctx.resources.displayMetrics.density
        val s = (64 * d).toInt()
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val cx = s / 2f
        // base branca redonda
        p.color = Color.argb(70, 0, 0, 0); c.drawCircle(cx, cx + 2 * d, 27 * d, p)
        p.color = Color.WHITE; c.drawCircle(cx, cx, 27 * d, p)
        // seta azul
        val seta = Path().apply {
            moveTo(cx, cx - 20 * d); lineTo(cx + 14 * d, cx + 16 * d); lineTo(cx, cx + 8 * d); lineTo(cx - 14 * d, cx + 16 * d); close()
        }
        p.color = Color.parseColor("#2A7BE0"); c.drawPath(seta, p)
        val meia = Path().apply { moveTo(cx, cx - 20 * d); lineTo(cx, cx + 8 * d); lineTo(cx - 14 * d, cx + 16 * d); close() }
        p.color = Color.parseColor("#5AA8FF"); c.drawPath(meia, p)
        return bmp
    }

    /** Ponta da seta de manobra desenhada sobre a rota (branca com borda azul-escura), apontando para cima. */
    fun pontaSeta(ctx: Context): Bitmap {
        val d = ctx.resources.displayMetrics.density
        val s = (40 * d).toInt()
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val cx = s / 2f
        val tri = Path().apply { moveTo(cx, 3 * d); lineTo(s - 4 * d, s - 6 * d); lineTo(4 * d, s - 6 * d); close() }
        p.style = Paint.Style.STROKE; p.strokeWidth = 4 * d; p.strokeJoin = Paint.Join.ROUND
        p.color = Color.parseColor("#123E7C"); c.drawPath(tri, p)
        p.style = Paint.Style.FILL; p.color = Color.WHITE; c.drawPath(tri, p)
        return bmp
    }

    /** Marcador em forma de gota com o ícone do alerta. */
    fun marcador(ctx: Context, cor: Int, icone: Int): Bitmap {
        val d = ctx.resources.displayMetrics.density
        val w = (44 * d).toInt(); val h = (56 * d).toInt()
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val r = 20 * d; val cx = w / 2f; val cy = r + 2 * d
        val gota = Path().apply {
            addCircle(cx, cy, r, Path.Direction.CW)
            moveTo(cx - 9 * d, cy + r - 4 * d); lineTo(cx, h - 1f); lineTo(cx + 9 * d, cy + r - 4 * d); close()
        }
        p.color = Color.WHITE; c.drawPath(gota, p)
        p.color = cor; c.drawCircle(cx, cy, r - 3 * d, p)
        val dr = ctx.getDrawable(icone)!!.mutate()
        val m = (11 * d).toInt()
        dr.setBounds((cx - r + m).toInt(), (cy - r + m).toInt(), (cx + r - m).toInt(), (cy + r - m).toInt())
        dr.setTint(Color.WHITE)
        dr.draw(c)
        return bmp
    }

    /** Fundo "vidro" arredondado dos painéis. */
    fun vidro(ctx: Context, noite: Boolean, raioDp: Float = 18f): GradientDrawable {
        val d = ctx.resources.displayMetrics.density
        return GradientDrawable().apply {
            cornerRadius = raioDp * d
            setColor(if (noite) Color.argb(205, 10, 16, 30) else Color.argb(222, 255, 255, 255))
            setStroke((1 * d).toInt(), if (noite) Color.argb(50, 120, 170, 255) else Color.argb(160, 255, 255, 255))
        }
    }

    fun redondo(cor: Int, raioPx: Float) = GradientDrawable().apply { cornerRadius = raioPx; setColor(cor) }

    fun placaLimite(ctx: Context): GradientDrawable {
        val d = ctx.resources.displayMetrics.density
        return GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.WHITE)
            setStroke((4.5f * d).toInt(), Color.parseColor("#E24B4A"))
        }
    }

    fun gradienteAzul(ctx: Context): GradientDrawable {
        val d = ctx.resources.displayMetrics.density
        return GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(Color.parseColor("#2F80ED"), Color.parseColor("#1A56B8"))).apply {
            cornerRadius = 18 * d
        }
    }
}

/** Velocímetro circular (arco que enche conforme a velocidade). */
class SpeedView @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : View(ctx, attrs) {
    var kmh = 0
        set(v) { if (field != v) { field = v; invalidate() } }
    var acima = false
        set(v) { if (field != v) { field = v; invalidate() } }
    var noite = false
        set(v) { field = v; invalidate() }

    private val d = resources.displayMetrics.density
    private val fundo = Paint(Paint.ANTI_ALIAS_FLAG)
    private val arco = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeWidth = 7 * d }
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; isFakeBoldText = true }
    private val oval = RectF()

    override fun onDraw(c: Canvas) {
        val s = min(width, height).toFloat()
        val cx = width / 2f; val cy = height / 2f
        fundo.color = if (noite) Color.argb(205, 10, 16, 30) else Color.argb(222, 255, 255, 255)
        c.drawCircle(cx, cy, s / 2f - 1, fundo)
        val r = s / 2f - 12 * d
        oval.set(cx - r, cy - r, cx + r, cy + r)
        arco.color = if (noite) Color.argb(70, 160, 170, 190) else Color.argb(60, 90, 100, 120)
        c.drawArc(oval, 135f, 270f, false, arco)
        arco.color = if (acima) Color.parseColor("#E24B4A") else Color.parseColor("#2F80ED")
        c.drawArc(oval, 135f, 270f * (kmh.coerceIn(0, 140) / 140f), false, arco)
        txt.color = if (acima) Color.parseColor("#E24B4A") else if (noite) Color.parseColor("#EAF2FF") else Color.parseColor("#13202F")
        txt.textSize = 34 * d
        c.drawText(kmh.toString(), cx, cy + 10 * d, txt)
        txt.textSize = 11 * d
        txt.isFakeBoldText = false
        txt.color = if (noite) Color.parseColor("#93A6C4") else Color.parseColor("#55637A")
        c.drawText("km/h", cx, cy + 27 * d, txt)
        txt.isFakeBoldText = true
    }
}
