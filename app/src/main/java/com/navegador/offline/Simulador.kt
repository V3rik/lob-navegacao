package com.navegador.offline

import android.location.Location
import android.os.Handler
import android.os.Looper
import kotlin.math.sin

/**
 * Simulação de viagem para testar o app parado (ou no computador).
 * O carro anda sozinho; segurar o dedo no mapa escolhe para onde ele vai.
 */
class Simulador(private val saida: (Location) -> Unit) {
    var ativo = false
        private set
    private val h = Handler(Looper.getMainLooper())
    private var lat = 0.0
    private var lon = 0.0
    private var rumo = 0.0
    private var kmh = 0.0
    private var t = 0.0
    private var alvo: DoubleArray? = null

    fun iniciar(lat0: Double, lon0: Double, rumo0: Double) {
        lat = lat0; lon = lon0; rumo = rumo0; kmh = 0.0; t = 0.0; alvo = null
        ativo = true
        h.removeCallbacksAndMessages(null)
        h.post(passo)
    }

    fun parar() { ativo = false; h.removeCallbacksAndMessages(null) }

    fun irPara(la: Double, lo: Double) { alvo = doubleArrayOf(la, lo); rLat = null }

    // ---- seguir uma rota calculada (o carro anda sozinho pelo caminho)
    private var rLat: DoubleArray? = null
    private var rLon = DoubleArray(0)
    private var rAc = DoubleArray(0)
    private var s = 0.0
    private var seg = 0

    fun seguirRota(la: DoubleArray, lo: DoubleArray, ac: DoubleArray) {
        rLat = la; rLon = lo; rAc = ac; s = 0.0; seg = 0; alvo = null
        lat = la[0]; lon = lo[0]
        if (la.size > 1) rumo = Geo.bearing(la[0], lo[0], la[1], lo[1])
    }

    fun pararRota() { rLat = null }

    private val passo = object : Runnable {
        override fun run() {
            if (!ativo) return
            val dt = 0.5
            t += dt
            // Velocidade varia entre ~45 e ~75 km/h para testar o aviso de excesso
            val desejada = 60 + 16 * sin(t / 9)
            kmh += (desejada - kmh) * 0.15
            val rl = rLat
            if (rl != null) {
                s += kmh / 3.6 * dt
                if (s >= rAc.last()) { s = rAc.last(); kmh = 0.0 }
                while (seg < rl.size - 2 && rAc[seg + 1] <= s) seg++
                val l = rAc[seg + 1] - rAc[seg]
                val f = if (l > 0) ((s - rAc[seg]) / l).coerceIn(0.0, 1.0) else 1.0
                lat = rl[seg] + (rl[seg + 1] - rl[seg]) * f
                lon = rLon[seg] + (rLon[seg + 1] - rLon[seg]) * f
                if (l > 0.5) rumo = Geo.bearing(rl[seg], rLon[seg], rl[seg + 1], rLon[seg + 1])
                emitir()
                h.postDelayed(this, (dt * 1000).toLong())
                return
            }
            alvo?.let { a ->
                val d = Geo.dist(lat, lon, a[0], a[1])
                if (d < 15) { alvo = null } else {
                    val b = Geo.bearing(lat, lon, a[0], a[1])
                    var dif = ((b - rumo) % 360 + 540) % 360 - 180
                    dif = dif.coerceIn(-12.0, 12.0)
                    rumo = (rumo + dif + 360) % 360
                }
            }
            val p = Geo.offset(lat, lon, rumo, kmh / 3.6 * dt)
            lat = p[0]; lon = p[1]
            emitir()
            h.postDelayed(this, (dt * 1000).toLong())
        }
    }

    private fun emitir() {
        val loc = Location("simulacao").apply {
            latitude = lat; longitude = lon; bearing = rumo.toFloat(); speed = (kmh / 3.6).toFloat()
            accuracy = 4f; time = System.currentTimeMillis()
        }
        saida(loc)
    }
}
