package com.navegador.offline

import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Cálculos geográficos simples (distância, rumo, distância até um trecho de rua). */
object Geo {
    private const val R = 6371000.0
    private fun rad(d: Double) = Math.toRadians(d)

    /** Distância em metros entre dois pontos. */
    fun dist(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = rad(lat2 - lat1)
        val dLon = rad(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(rad(lat1)) * cos(rad(lat2)) * sin(dLon / 2) * sin(dLon / 2)
        return 2 * R * asin(sqrt(a.coerceIn(0.0, 1.0)))
    }

    /** Rumo de 1 para 2, em graus de 0 a 360 (0 = norte). */
    fun bearing(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val y = sin(rad(lon2 - lon1)) * cos(rad(lat2))
        val x = cos(rad(lat1)) * sin(rad(lat2)) - sin(rad(lat1)) * cos(rad(lat2)) * cos(rad(lon2 - lon1))
        return (Math.toDegrees(atan2(y, x)) + 360) % 360
    }

    /** Diferença entre dois ângulos, de 0 a 180. */
    fun angDiff(a: Double, b: Double): Double = abs(((a - b) % 360 + 540) % 360 - 180)

    /** Ponto a [m] metros de distância no rumo [brg]. */
    fun offset(lat: Double, lon: Double, brg: Double, m: Double): DoubleArray {
        val d = m / R
        val b = rad(brg)
        val la1 = rad(lat)
        val lo1 = rad(lon)
        val la2 = asin(sin(la1) * cos(d) + cos(la1) * sin(d) * cos(b))
        val lo2 = lo1 + atan2(sin(b) * sin(d) * cos(la1), cos(d) - sin(la1) * sin(la2))
        return doubleArrayOf(Math.toDegrees(la2), Math.toDegrees(lo2))
    }

    /** Graus de latitude/longitude que equivalem a [m] metros perto de [lat]. */
    fun degLat(m: Double) = m / 111320.0
    fun degLon(m: Double, lat: Double) = m / (111320.0 * cos(rad(lat)).coerceAtLeast(0.01))

    /** Distância (m) do ponto P ao segmento A-B, numa projeção plana local. */
    fun distToSegment(pLat: Double, pLon: Double, aLat: Double, aLon: Double, bLat: Double, bLon: Double): Double {
        val k = cos(rad(pLat)) * 111320.0
        val ax = (aLon - pLon) * k; val ay = (aLat - pLat) * 111320.0
        val bx = (bLon - pLon) * k; val by = (bLat - pLat) * 111320.0
        val dx = bx - ax; val dy = by - ay
        val len2 = dx * dx + dy * dy
        val t = if (len2 < 1e-9) 0.0 else (-(ax * dx + ay * dy) / len2).coerceIn(0.0, 1.0)
        val cx = ax + t * dx; val cy = ay + t * dy
        return sqrt(cx * cx + cy * cy)
    }

    /** Distância formatada para a fala e para a tela. */
    fun fmt(m: Double): String {
        val r = (Math.round(m / 10.0) * 10).toInt()
        return if (r >= 1000) String.format("%.1f km", r / 1000.0).replace('.', ',') else "$r m"
    }
}
