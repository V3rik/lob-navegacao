package com.navegador.offline

import kotlin.math.max
import kotlin.math.min

/** Tipo de manobra: decide a seta e o texto. */
enum class Manobra { RETO, LEVE_DIR, DIR, FORTE_DIR, LEVE_ESQ, ESQ, FORTE_ESQ, ROTATORIA, SAIDA_DIR, SAIDA_ESQ, CHEGADA, RETORNO }

class Instrucao(
    val tipo: Manobra,
    val aoLongo: Double,      // metros desde o início da rota até a manobra
    val rua: String,          // rua para onde vai
    val saida: Int = 0,       // nº da saída na rotatória
    val angulo: Double = 0.0, // ângulo da curva (para desenhar a seta)
) {
    fun acao(): String = when (tipo) {
        Manobra.RETO -> "Siga em frente"
        Manobra.LEVE_DIR -> "Mantenha-se à direita"
        Manobra.DIR -> "Vire à direita"
        Manobra.FORTE_DIR -> "Vire acentuadamente à direita"
        Manobra.LEVE_ESQ -> "Mantenha-se à esquerda"
        Manobra.ESQ -> "Vire à esquerda"
        Manobra.FORTE_ESQ -> "Vire acentuadamente à esquerda"
        Manobra.ROTATORIA -> "Na rotatória, pegue a ${saida}ª saída"
        Manobra.SAIDA_DIR -> "Pegue a saída à direita"
        Manobra.SAIDA_ESQ -> "Pegue a saída à esquerda"
        Manobra.CHEGADA -> "Você chegou ao destino"
        Manobra.RETORNO -> "Faça o retorno"
    }

    /** Ação falada, mais curta que a da tela. */
    private fun acaoFalada(): String = when (tipo) {
        Manobra.RETO -> "siga em frente"
        Manobra.LEVE_DIR -> "mantenha à direita"
        Manobra.DIR, Manobra.FORTE_DIR -> "vire à direita"
        Manobra.LEVE_ESQ -> "mantenha à esquerda"
        Manobra.ESQ, Manobra.FORTE_ESQ -> "vire à esquerda"
        Manobra.ROTATORIA -> "${saida}ª saída da rotatória"
        Manobra.SAIDA_DIR -> "saída à direita"
        Manobra.SAIDA_ESQ -> "saída à esquerda"
        Manobra.CHEGADA -> "destino"
        Manobra.RETORNO -> "faça o retorno"
    }

    /** Frase falada com antecedência, com o nome da rua: "Em 300 metros, vire à direita na Rua Campos Salles". */
    fun fala(dist: Double): String {
        val naRua = if (rua.isEmpty() || tipo == Manobra.CHEGADA) "" else when (tipo) {
            Manobra.ROTATORIA, Manobra.SAIDA_DIR, Manobra.SAIDA_ESQ -> ", $rua"
            else -> " ${artigo(rua, "no", "na")} $rua"
        }
        return "Em ${falaDist(dist)}, ${acaoFalada()}$naRua"
    }

    /** Frase da hora de virar, bem curta (o nome da rua já foi dito): "Vire à direita". */
    fun falaAgora(): String = acaoFalada().replaceFirstChar { it.uppercase() }

    companion object {
        // Vias com nome masculino: "no Trevo", "no Viaduto"... As outras: "na Rua", "na Avenida"...
        private val masculinos = setOf("trevo", "viaduto", "acesso", "anel", "rodoanel", "largo", "retorno", "complexo",
            "elevado", "túnel", "tunel", "contorno", "caminho", "beco", "parque", "jardim", "boulevard", "corredor",
            "ramal", "eixo", "minianel", "pátio", "patio", "terminal", "binário", "binario", "conjunto", "loteamento")

        fun artigo(rua: String, masc: String, fem: String): String {
            val p = rua.trim().substringBefore(' ').lowercase()
            return if (p in masculinos) masc else fem
        }

        fun falaDist(m: Double): String = when {
            m >= 950 -> { val km = Math.round(m / 100.0) / 10.0; if (km == km.toLong().toDouble()) "${km.toLong()} quilômetro${if (km >= 2) "s" else ""}" else "${km.toString().replace('.', ',')} quilômetros" }
            m >= 100 -> "${(Math.round(m / 50.0) * 50).toInt()} metros"
            else -> "${max(10, (Math.round(m / 10.0) * 10).toInt())} metros"
        }
    }
}

/** Rota pronta: a linha para desenhar e as instruções. */
class RotaPronta(
    val lats: DoubleArray, val lons: DoubleArray,
    val acum: DoubleArray,              // metros acumulados em cada ponto
    val instrucoes: List<Instrucao>,
    val segundos: Double,
    val destinoNome: String,
    val destLat: Double, val destLon: Double,
) {
    val total get() = acum.last()

    /** Pedaço da linha entre [de] e [ate] metros (para desenhar a seta da manobra). Lista de (lat, lon). */
    fun trecho(de: Double, ate: Double): List<DoubleArray> {
        val out = ArrayList<DoubleArray>()
        val a = de.coerceIn(0.0, total); val b = ate.coerceIn(0.0, total)
        if (b <= a) return out
        fun ponto(m: Double): DoubleArray {
            var i = java.util.Arrays.binarySearch(acum, m)
            if (i >= 0) return doubleArrayOf(lats[i], lons[i])
            i = -i - 2
            if (i < 0) return doubleArrayOf(lats[0], lons[0])
            if (i >= lats.size - 1) return doubleArrayOf(lats.last(), lons.last())
            val f = (m - acum[i]) / (acum[i + 1] - acum[i])
            return doubleArrayOf(lats[i] + (lats[i + 1] - lats[i]) * f, lons[i] + (lons[i + 1] - lons[i]) * f)
        }
        out += ponto(a)
        for (i in acum.indices) if (acum[i] > a && acum[i] < b) out += doubleArrayOf(lats[i], lons[i])
        out += ponto(b)
        return out
    }

    companion object {
        /** Monta a rota a partir do caminho no grafo. */
        fun montar(gr: GrafoRotas, c: GrafoRotas.Caminho, nomeDestino: String, dLat: Double, dLon: Double): RotaPronta {
            val la = ArrayList<Double>(); val lo = ArrayList<Double>(); val ac = ArrayList<Double>()
            val inicioTrecho = DoubleArray(c.trechos.size)
            fun add(a: Double, b: Double) {
                if (la.isNotEmpty()) {
                    val d = Geo.dist(la.last(), lo.last(), a, b)
                    if (d < 0.3) return
                    ac += ac.last() + d
                } else ac += 0.0
                la += a; lo += b
            }
            for ((k, t) in c.trechos.withIndex()) {
                inicioTrecho[k] = if (ac.isEmpty()) 0.0 else ac.last()
                pontosDoTrecho(gr, t) { a, b -> add(a, b) }
            }
            if (la.size < 2) { la += la.firstOrNull() ?: dLat; lo += lo.firstOrNull() ?: dLon; ac += 0.0 }

            val ins = ArrayList<Instrucao>()
            var k = 1
            while (k < c.trechos.size) {
                val a = c.trechos[k - 1].aresta
                val b = c.trechos[k].aresta
                val posicao = inicioTrecho[k]
                val ruaB = gr.nome(b)
                // rotatória: conta as saídas até sair dela
                if (gr.rotatoria(b) && !gr.rotatoria(a)) {
                    var saidas = 0
                    var j = k
                    while (j < c.trechos.size && gr.rotatoria(c.trechos[j].aresta)) {
                        val no = gr.destino(c.trechos[j].aresta)
                        for (x in gr.primeira(no) until gr.fim(no)) if (!gr.rotatoria(x)) { saidas++; break }
                        j++
                    }
                    val ruaSaida = if (j < c.trechos.size) gr.nome(c.trechos[j].aresta) else ""
                    ins += Instrucao(Manobra.ROTATORIA, posicao, ruaSaida, max(1, saidas))
                    k = j + 1
                    continue
                }
                if (gr.rotatoria(a)) { k++; continue }
                val ang = angulo(gr, a, b)
                val no = gr.destino(a)
                var opcoes = 0
                for (x in gr.primeira(no) until gr.fim(no)) if (gr.geomOff(x) != gr.geomOff(a)) opcoes++  // sem contar a volta pela mesma rua
                val mudouNome = ruaB != gr.nome(a)
                val tipo = when {
                    ang > 150 || ang < -150 -> Manobra.RETORNO
                    gr.classe(b) == 7 && gr.classe(a) <= 4 && gr.classe(a) != 7 -> if (ang >= 0) Manobra.SAIDA_DIR else Manobra.SAIDA_ESQ
                    ang in 25.0..55.0 -> if (opcoes >= 2) Manobra.LEVE_DIR else null
                    ang in -55.0..-25.0 -> if (opcoes >= 2) Manobra.LEVE_ESQ else null
                    ang in 55.0..135.0 -> if (opcoes >= 2 || mudouNome) Manobra.DIR else null
                    ang in -135.0..-55.0 -> if (opcoes >= 2 || mudouNome) Manobra.ESQ else null
                    ang > 135 -> Manobra.FORTE_DIR
                    ang < -135 -> Manobra.FORTE_ESQ
                    else -> null
                }
                if (tipo != null) {
                    // junta manobras muito próximas na mesma rua (ex.: cruzamento com canteiro central)
                    val ult = ins.lastOrNull()
                    if (ult != null && posicao - ult.aoLongo < 15 && ult.tipo == tipo) { k++; continue }
                    ins += Instrucao(tipo, posicao, ruaB, angulo = ang)
                }
                k++
            }
            ins += Instrucao(Manobra.CHEGADA, ac.last(), nomeDestino)
            return RotaPronta(la.toDoubleArray(), lo.toDoubleArray(), ac.toDoubleArray(), ins, c.segundos, nomeDestino, dLat, dLon)
        }

        private fun pontosDoTrecho(gr: GrafoRotas, t: GrafoRotas.Trecho, f: (Double, Double) -> Unit) {
            val a = t.aresta
            val q = gr.qtdPontos(a)
            // percorre os pontos medindo, recortando entre [de, ate]
            var acum = 0.0
            var pla = gr.pontoLat(a, 0); var plo = gr.pontoLon(a, 0)
            val escala = run {  // ajusta a soma real à distância gravada
                var s = 0.0; var xa = pla; var xo = plo
                for (i in 1 until q) { val ya = gr.pontoLat(a, i); val yo = gr.pontoLon(a, i); s += Geo.dist(xa, xo, ya, yo); xa = ya; xo = yo }
                if (s > 0) gr.metros(a) / s else 1.0
            }
            if (t.de <= 0.0) f(pla, plo)
            for (i in 1 until q) {
                val qla = gr.pontoLat(a, i); val qlo = gr.pontoLon(a, i)
                val seg = Geo.dist(pla, plo, qla, qlo) * escala
                val ini = acum; val fim = acum + seg
                if (fim > t.de && ini < t.ate) {
                    if (t.de > ini && seg > 0) { val r = (t.de - ini) / seg; f(pla + (qla - pla) * r, plo + (qlo - plo) * r) }
                    if (t.ate < fim && seg > 0) { val r = (t.ate - ini) / seg; f(pla + (qla - pla) * r, plo + (qlo - plo) * r); return }
                    f(qla, qlo)
                }
                acum = fim
                pla = qla; plo = qlo
            }
        }

        /** Ângulo da curva entre o fim da aresta a e o começo da b (positivo = direita). */
        private fun angulo(gr: GrafoRotas, a: Int, b: Int): Double {
            val qa = gr.qtdPontos(a)
            // usa ~20 m antes e depois do cruzamento para não ser enganado por pontinhos colados
            var i = qa - 2
            val fla = gr.pontoLat(a, qa - 1); val flo = gr.pontoLon(a, qa - 1)
            while (i > 0 && Geo.dist(gr.pontoLat(a, i), gr.pontoLon(a, i), fla, flo) < 20) i--
            val r1 = Geo.bearing(gr.pontoLat(a, i), gr.pontoLon(a, i), fla, flo)
            val qb = gr.qtdPontos(b)
            var j = 1
            while (j < qb - 1 && Geo.dist(fla, flo, gr.pontoLat(b, j), gr.pontoLon(b, j)) < 20) j++
            val r2 = Geo.bearing(fla, flo, gr.pontoLat(b, j), gr.pontoLon(b, j))
            return ((r2 - r1) % 360 + 540) % 360 - 180
        }
    }
}

/**
 * Acompanha o carro na rota: quanto falta, qual a próxima manobra, quando falar e quando recalcular.
 */
class Guia(val rota: RotaPronta, private val preparar: (String) -> Unit = {}, private val falar: (String) -> Unit) {
    var feito = 0.0           // metros já percorridos na rota
        private set
    var foraDaRota = false
        private set
    var chegou = false
        private set
    private var idx = 0       // segmento atual da linha
    private var foraCont = 0
    private val faladas = HashMap<Int, Int>()  // instrução → nível já falado (1 longe, 2 perto, 3 agora)

    val proxima: Instrucao? get() = rota.instrucoes.firstOrNull { it.aoLongo > feito + 3 }
    val falta get() = max(0.0, rota.total - feito)

    /** A primeira instrução é falada ao tocar em Iniciar: não repete logo em seguida. */
    fun jaAnunciada(p: Instrucao) {
        faladas[rota.instrucoes.indexOf(p)] = if (p.aoLongo < 300) 2 else if (p.aoLongo < 700) 1 else 0
        preparar(p.falaAgora())
    }

    fun posicao(la: Double, lo: Double, kmh: Double, precisao: Float) {
        // procura o ponto da linha mais perto, a partir de onde estava (e um pouco antes)
        val ini = max(0, idx - 3)
        val fim = min(rota.lats.size - 2, idx + 60)
        var melhorD = Double.MAX_VALUE; var melhorI = idx; var melhorFeito = feito
        for (i in ini..fim) {
            val d = Geo.distToSegment(la, lo, rota.lats[i], rota.lons[i], rota.lats[i + 1], rota.lons[i + 1])
            if (d < melhorD) {
                melhorD = d; melhorI = i
                val seg = rota.acum[i + 1] - rota.acum[i]
                val ate = Geo.dist(rota.lats[i], rota.lons[i], la, lo)
                melhorFeito = rota.acum[i] + min(seg, ate)
            }
        }
        val tolerancia = max(35.0, precisao * 1.5)
        if (melhorD > tolerancia) {
            foraCont++
            if (foraCont >= 3) foraDaRota = true
            return
        }
        foraCont = 0
        idx = melhorI
        feito = max(feito, melhorFeito)

        if (falta < 25) {
            if (!chegou) { chegou = true; falar("Você chegou") }
            return
        }
        val p = proxima ?: return
        val dist = p.aoLongo - feito
        val n = rota.instrucoes.indexOf(p)
        val ja = faladas[n] ?: 0
        val longe = when { kmh > 80 -> 1500.0; kmh > 50 -> 600.0; else -> 300.0 }
        val perto = when { kmh > 80 -> 500.0; kmh > 50 -> 200.0; else -> 100.0 }
        val agora = max(20.0, kmh / 3.6 * 3)
        when {
            dist <= agora && ja < 3 -> { faladas[n] = 3; if (p.tipo != Manobra.CHEGADA) falar(p.falaAgora()) }
            dist <= perto && ja < 2 && dist > agora * 1.5 -> { faladas[n] = 2; falar(p.fala(dist)); if (p.tipo != Manobra.CHEGADA) preparar(p.falaAgora()) }
            dist <= longe && ja < 1 && dist > perto * 1.5 -> { faladas[n] = 1; falar(p.fala(dist)); preparar(p.fala(perto)) }
        }
    }

}
