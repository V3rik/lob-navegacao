package com.navegador.offline

import java.util.Calendar

/**
 * Rodízio municipal de veículos de São Paulo.
 * Segunda a sexta, das 7h às 10h e das 17h às 20h, dentro do centro expandido (minianel viário).
 * Final da placa: seg 1 e 2 · ter 3 e 4 · qua 5 e 6 · qui 7 e 8 · sex 9 e 0.
 * Não considera feriados nem suspensões anunciadas pela Prefeitura.
 */
object Rodizio {
    // Contorno aproximado do centro expandido (lon, lat): Marginais Tietê e Pinheiros, Av. dos Bandeirantes,
    // Av. Afonso D'Escragnolle Taunay, Complexo Maria Maluf, Av. Tancredo Neves, Av. das Juntas Provisórias,
    // Viaduto Grande São Paulo, Av. Luís Inácio de Anhaia Melo e Av. Salim Farah Maluf.
    private val area = doubleArrayOf(
        -46.7480, -23.5280, -46.7300, -23.5160, -46.7000, -23.5140, -46.6600, -23.5120, -46.6300, -23.5130,
        -46.6050, -23.5170, -46.5850, -23.5230, -46.5770, -23.5300, -46.5760, -23.5450, -46.5790, -23.5650,
        -46.5880, -23.5850, -46.6000, -23.6040, -46.6150, -23.6110, -46.6380, -23.6150, -46.6650, -23.6110,
        -46.6900, -23.6060, -46.6990, -23.6000, -46.7020, -23.5900, -46.7120, -23.5750, -46.7200, -23.5620,
        -46.7350, -23.5480
    )

    /** Último dígito da placa (vale para placa antiga e Mercosul), ou null. */
    fun finalDaPlaca(placa: String?): Int? = placa?.trim()?.lastOrNull { it.isDigit() }?.digitToInt()

    fun placaValida(placa: String): Boolean {
        val p = placa.uppercase().replace("-", "").replace(" ", "")
        return Regex("^[A-Z]{3}[0-9][A-Z0-9][0-9]{2}$").matches(p)
    }

    /** O dia da semana (Calendar) em que a placa com esse final fica no rodízio. */
    fun diaDoFinal(f: Int): Int = when (f) {
        1, 2 -> Calendar.MONDAY; 3, 4 -> Calendar.TUESDAY; 5, 6 -> Calendar.WEDNESDAY
        7, 8 -> Calendar.THURSDAY; else -> Calendar.FRIDAY
    }

    fun nomeDoDia(f: Int) = when (diaDoFinal(f)) {
        Calendar.MONDAY -> "segunda-feira"; Calendar.TUESDAY -> "terça-feira"; Calendar.WEDNESDAY -> "quarta-feira"
        Calendar.THURSDAY -> "quinta-feira"; else -> "sexta-feira"
    }

    fun hojeE(f: Int, c: Calendar = Calendar.getInstance()) = c.get(Calendar.DAY_OF_WEEK) == diaDoFinal(f)

    /** Está no horário restrito agora (7h–10h ou 17h–20h)? */
    fun noHorario(c: Calendar = Calendar.getInstance()): Boolean {
        val m = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
        return m in (7 * 60) until (10 * 60) || m in (17 * 60) until (20 * 60)
    }

    /** Ainda vai ter horário restrito hoje? */
    fun aindaHoje(c: Calendar = Calendar.getInstance()) = c.get(Calendar.HOUR_OF_DAY) < 20

    /** Perto da cidade de São Paulo (raio de ~45 km do centro)? */
    fun naRegiao(lat: Double, lon: Double) = Geo.dist(lat, lon, -23.55, -46.64) < 45_000

    /** Dentro do centro expandido? (teste de ponto no polígono) */
    fun naArea(lat: Double, lon: Double): Boolean {
        var dentro = false
        val n = area.size / 2
        var j = n - 1
        for (i in 0 until n) {
            val xi = area[i * 2]; val yi = area[i * 2 + 1]
            val xj = area[j * 2]; val yj = area[j * 2 + 1]
            if ((yi > lat) != (yj > lat) && lon < (xj - xi) * (lat - yi) / (yj - yi) + xi) dentro = !dentro
            j = i
        }
        return dentro
    }
}
