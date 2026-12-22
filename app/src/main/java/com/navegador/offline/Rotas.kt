package com.navegador.offline

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.IntBuffer
import java.nio.channels.FileChannel
import kotlin.math.cos
import kotlin.math.max

/**
 * Grafo de ruas de um estado (arquivo .rotas gerado por ferramentas/gerar-rotas.py).
 * O arquivo é lido direto do disco (memória mapeada), então não ocupa a memória do app.
 */
class GrafoRotas(val arquivo: File) {
    val n: Int; val e: Int; private val p: Int; private val m: Int
    private val versao: Int
    private val x0: Int; private val y0: Int; private val cel: Int; private val cols: Int; private val rows: Int
    private val x1: Int; private val y1: Int
    private val lat: IntBuffer; private val lon: IntBuffer; private val prim: IntBuffer; private val celIni: IntBuffer
    private val ar: IntBuffer; private val pts: IntBuffer; private val nomeOff: IntBuffer
    private val nomes: ByteBuffer
    // Conversões proibidas: para cada aresta de chegada com restrição, as arestas em que não pode entrar
    private val proibDe: IntArray      // arestas de chegada (distintas, em ordem)
    private val proibIni: IntArray     // onde começam as proibições de cada uma em proibPara
    private val proibPara: IntArray
    private val temProib: java.util.BitSet
    val qtdProibicoes: Int get() = proibPara.size

    init {
        val ch = RandomAccessFile(arquivo, "r").channel
        val buf = ch.map(FileChannel.MapMode.READ_ONLY, 0, ch.size()).order(ByteOrder.LITTLE_ENDIAN)
        ch.close()
        val mag = ByteArray(8); buf.get(mag)
        if (String(mag, Charsets.US_ASCII) != "LOBROTA1") throw IllegalArgumentException("arquivo de rotas inválido")
        val h = IntArray(13) { buf.getInt() }
        val r = buf.getInt()  // quantas conversões proibidas (0 nos pacotes antigos)
        versao = h[0]; n = h[1]; e = h[2]; p = h[3]; m = h[4]; val nb = h[5]
        x0 = h[6]; y0 = h[7]; cel = h[8]; cols = h[9]; rows = h[10]; x1 = h[11]; y1 = h[12]
        var pos = 72
        fun ints(qtd: Int): IntBuffer {
            val b = buf.duplicate().order(ByteOrder.LITTLE_ENDIAN); b.position(pos); b.limit(pos + qtd * 4)
            pos += qtd * 4
            return b.slice().order(ByteOrder.LITTLE_ENDIAN).asIntBuffer()
        }
        lat = ints(n); lon = ints(n); prim = ints(n + 1); celIni = ints(cols * rows + 1)
        ar = ints(e * 5); pts = ints(p * 2); nomeOff = ints(m + 1)
        val b = buf.duplicate(); b.position(pos); b.limit(pos + nb); nomes = b.slice()
        pos += nb
        val pares = if (r > 0 && pos + r * 8L <= buf.capacity()) ints(r * 2) else null
        val qr = if (pares == null) 0 else r
        proibPara = IntArray(qr) { pares!!.get(it * 2 + 1) }
        val des = IntArray(qr); val inis = IntArray(qr + 1)
        var k = 0
        for (i in 0 until qr) {
            val de = pares!!.get(i * 2)
            if (k == 0 || des[k - 1] != de) { des[k] = de; inis[k] = i; k++ }
        }
        inis[k] = qr
        proibDe = des.copyOf(k); proibIni = inis.copyOf(k + 1)
        temProib = java.util.BitSet()
        for (de in proibDe) temProib.set(de)
    }

    fun contem(la: Double, lo: Double): Boolean {
        val x = (lo * 1e6).toInt(); val y = (la * 1e6).toInt()
        return x in x0..x1 && y in y0..y1
    }

    fun latNo(i: Int) = lat.get(i) / 1e6
    fun lonNo(i: Int) = lon.get(i) / 1e6
    fun primeira(no: Int) = prim.get(no)
    fun fim(no: Int) = prim.get(no + 1)
    fun destino(a: Int) = ar.get(a * 5)
    fun metros(a: Int) = ar.get(a * 5 + 1) / 10.0
    fun nomeIdx(a: Int): Int {
        val x = ar.get(a * 5 + 2)
        if (versao < 2) return x
        val i = x and 0xFFFFFF
        return if (i == 0xFFFFFF) -1 else i
    }

    /** Limite oficial da via em km/h (0 = não cadastrado no OpenStreetMap). */
    fun limiteOficial(a: Int) = if (versao < 2) 0 else (ar.get(a * 5 + 2) ushr 24) and 0xFF

    /** Limite padrão do Código de Trânsito para o tipo de via, quando não há placa cadastrada. */
    fun limitePadrao(a: Int) = when (classe(a)) { 0 -> 110; 1 -> 80; 2, 3 -> 60; 4, 7 -> 40; else -> 30 }
    fun geomOff(a: Int) = ar.get(a * 5 + 3)
    private fun meta(a: Int) = ar.get(a * 5 + 4)
    fun qtdPontos(a: Int) = meta(a) and 0xFFFF
    fun reverso(a: Int) = (meta(a) shr 16) and 1 == 1
    fun classe(a: Int) = (meta(a) shr 17) and 0xF
    fun rotatoria(a: Int) = (meta(a) shr 21) and 1 == 1
    fun kmh(a: Int) = (meta(a) ushr 24) and 0xFF

    /** Segundos para percorrer a aresta (ruas de serviço contam mais caro, para só usar quando precisa). */
    fun segundos(a: Int): Double {
        val v = max(5, kmh(a)) / 3.6
        val fator = when (classe(a)) { 9 -> 2.0; 8 -> 1.5; else -> 1.0 }
        return metros(a) / v * fator
    }

    fun nome(a: Int): String {
        val i = nomeIdx(a)
        if (i < 0) return ""
        val ini = nomeOff.get(i); val fim = nomeOff.get(i + 1)
        val bytes = ByteArray(fim - ini)
        val b = nomes.duplicate(); b.position(ini); b.get(bytes)
        return String(bytes, Charsets.UTF_8)
    }

    /** i-ésimo ponto da aresta, no sentido em que ela é percorrida. */
    fun pontoLat(a: Int, i: Int): Double {
        val k = if (reverso(a)) qtdPontos(a) - 1 - i else i
        return pts.get((geomOff(a) + k) * 2) / 1e6
    }
    fun pontoLon(a: Int, i: Int): Double {
        val k = if (reverso(a)) qtdPontos(a) - 1 - i else i
        return pts.get((geomOff(a) + k) * 2 + 1) / 1e6
    }

    /** A aresta no sentido contrário (mesma rua, mão dupla), ou -1. */
    fun gemea(a: Int, origem: Int): Int {
        val v = destino(a); val g = geomOff(a)
        for (b in primeira(v) until fim(v)) if (destino(b) == origem && geomOff(b) == g) return b
        return -1
    }

    /** Pode entrar em [para] vindo por [de]? */
    fun podeVirar(de: Int, para: Int): Boolean {
        if (!temProib.get(de)) return true
        return !proibida(java.util.Arrays.binarySearch(proibDe, de), para)
    }

    private fun proibida(k: Int, para: Int): Boolean {
        for (i in proibIni[k] until proibIni[k + 1]) if (proibPara[i] == para) return true
        return false
    }

    class Encaixe(val aresta: Int, val origem: Int, val ao: Double, val lat: Double, val lon: Double, val dist: Double)

    /** Acha o ponto da rua mais perto de (la, lo). [rumo] (se >= 0) prefere ruas no mesmo sentido. */
    fun encaixar(la: Double, lo: Double, rumo: Double = -1.0, raio: Double = 300.0, viz: Int = 2): Encaixe? {
        val cx = ((lo * 1e6 - x0) / cel).toInt(); val cy = ((la * 1e6 - y0) / cel).toInt()
        var melhor: Encaixe? = null
        var melhorNota = Double.MAX_VALUE
        val kx = cos(Math.toRadians(la)) * 111320.0
        for (dy in -viz..viz) for (dx in -viz..viz) {
            val x = cx + dx; val y = cy + dy
            if (x < 0 || y < 0 || x >= cols || y >= rows) continue
            val c = y * cols + x
            for (no in celIni.get(c) until celIni.get(c + 1)) {
                for (a in primeira(no) until fim(no)) {
                    val q = qtdPontos(a)
                    var acum = 0.0
                    var pla = pontoLat(a, 0); var plo = pontoLon(a, 0)
                    for (i in 1 until q) {
                        val qla = pontoLat(a, i); val qlo = pontoLon(a, i)
                        // projeção num plano local (precisão de metros, suficiente aqui)
                        val ax = (plo - lo) * kx; val ay = (pla - la) * 111320.0
                        val bx = (qlo - lo) * kx; val by = (qla - la) * 111320.0
                        val sx = bx - ax; val sy = by - ay
                        val l2 = sx * sx + sy * sy
                        var t = if (l2 > 0) -(ax * sx + ay * sy) / l2 else 0.0
                        t = t.coerceIn(0.0, 1.0)
                        val px = ax + sx * t; val py = ay + sy * t
                        val d = Math.sqrt(px * px + py * py)
                        val seg = Math.sqrt(l2)
                        if (d < raio) {
                            var nota = d
                            if (rumo >= 0) {
                                val b = Geo.bearing(pla, plo, qla, qlo)
                                if (Geo.angDiff(b, rumo) > 60) nota += 40.0
                            }
                            if (nota < melhorNota) {
                                melhorNota = nota
                                melhor = Encaixe(a, no, acum + seg * t, la + py / 111320.0, lo + px / kx, d)
                            }
                        }
                        acum += seg
                        pla = qla; plo = qlo
                    }
                }
            }
        }
        // o comprimento somado no plano pode diferir um pouco do gravado: ajusta à escala da aresta
        return melhor
    }

    // ------------------------------------------------------------------ cálculo da rota (A*)
    private var g: FloatArray? = null
    private var pai: IntArray? = null
    private var paiNo: IntArray? = null
    private var geracao: IntArray? = null
    private var gerAtual = 0

    class Trecho(val aresta: Int, val de: Double, val ate: Double)  // metros dentro da aresta
    class Caminho(val trechos: List<Trecho>, val segundos: Double)

    /** Melhor caminho respeitando as conversões proibidas; se assim não houver caminho, tenta sem elas. */
    @Synchronized
    fun calcular(o: Encaixe, d: Encaixe): Caminho? {
        ignorouProibicoes = false
        calcular(o, d, true)?.let { return it }
        if (qtdProibicoes == 0) return null
        ignorouProibicoes = true
        return calcular(o, d, false)
    }

    /** A última rota só existiu ignorando as conversões proibidas (ex.: rua sem outra saída no mapa). */
    var ignorouProibicoes = false
        private set

    /**
     * A* sobre "estados". Quase sempre o estado é o próprio cruzamento (0 até n-1). Quando o carro chega por uma rua
     * que tem conversão proibida, ele fica num estado só dela (n + k): assim o app lembra por onde veio e não
     * oferece a saída proibida, sem precisar guardar um estado por rua (o que gastaria muita memória).
     */
    private fun calcular(o: Encaixe, d: Encaixe, respeitar: Boolean): Caminho? {
        if (g == null) {
            val t = n + proibDe.size
            g = FloatArray(t); pai = IntArray(t); paiNo = IntArray(t); geracao = IntArray(t)
        }
        val g = g!!; val pai = pai!!; val paiNo = paiNo!!; val ger = geracao!!
        gerAtual++
        if (gerAtual == Int.MAX_VALUE) { ger.fill(0); gerAtual = 1 }
        val geracao = gerAtual

        fun fracSeg(a: Int, metros: Double) = segundos(a) * (metros / max(0.1, metros(a)))
        val dLat = d.lat; val dLon = d.lon
        // estimativa do tempo que falta: distância em linha reta a 100 km/h (conta rápida, sem trigonometria por nó)
        val vmax = 100 / 3.6
        val kx = 111_320.0 * Math.cos(Math.toRadians(dLat)); val ky = 110_574.0
        fun h(no: Int): Double {
            val dx = (lonNo(no) - dLon) * kx; val dy = (latNo(no) - dLat) * ky
            return Math.sqrt(dx * dx + dy * dy) / vmax
        }
        fun noDe(estado: Int) = if (estado < n) estado else destino(proibDe[estado - n])
        fun estadoApos(a: Int) =
            if (respeitar && temProib.get(a)) n + java.util.Arrays.binarySearch(proibDe, a) else destino(a)

        // mesma rua e destino à frente: rota direta
        if (o.aresta == d.aresta && d.ao >= o.ao)
            return Caminho(listOf(Trecho(o.aresta, o.ao, d.ao)), fracSeg(o.aresta, d.ao - o.ao))

        // chegadas possíveis: pela aresta do destino, a partir da sua origem (e da gêmea, se for mão dupla)
        val gd = gemea(d.aresta, d.origem)
        val ch1 = d.origem; val ch2 = if (gd >= 0) destino(d.aresta) else -1

        val heap = Heap()
        fun relaxar(s: Int, custo: Double, arestaPai: Int, vemDe: Int) {
            if (ger[s] != geracao || custo < g[s]) {
                ger[s] = geracao; g[s] = custo.toFloat(); pai[s] = arestaPai; paiNo[s] = vemDe
                heap.push(s, (custo + h(noDe(s))).toFloat())
            }
        }
        // saídas possíveis da origem: para a frente na aresta, ou para trás pela gêmea
        val inicio = HashMap<Int, Trecho>()
        val s1 = estadoApos(o.aresta)
        relaxar(s1, fracSeg(o.aresta, metros(o.aresta) - o.ao), -1, -1)
        inicio[s1] = Trecho(o.aresta, o.ao, metros(o.aresta))
        val go = gemea(o.aresta, o.origem)
        if (go >= 0) {
            val s2 = estadoApos(go)
            relaxar(s2, fracSeg(go, o.ao) + 25.0, -1, -1)  // dar meia-volta custa um pouco
            inicio[s2] = Trecho(go, metros(o.aresta) - o.ao, metros(go))
        }

        var melhorTotal = Double.MAX_VALUE
        var melhorEstado = -1
        var ultima = -1; var ultimaAte = 0.0
        var visitados = 0
        while (heap.tamanho > 0) {
            val f = heap.chaveTopo()
            val s = heap.pop()
            if (f >= melhorTotal) break
            val no = noDe(s)
            val gn = g[s].toDouble()
            if (f > gn + h(no) + 0.01) continue  // entrada velha
            visitados++
            if (visitados > 4_000_000) break
            fun chegar(a: Int, ate: Double) {
                if (s >= n && proibida(s - n, a)) return
                val tot = gn + fracSeg(a, ate)
                if (tot < melhorTotal) { melhorTotal = tot; melhorEstado = s; ultima = a; ultimaAte = ate }
            }
            if (no == ch1) chegar(d.aresta, d.ao)
            if (no == ch2) chegar(gd, metros(d.aresta) - d.ao)
            for (a in primeira(no) until fim(no)) {
                // não volta pela mesma rua logo em seguida
                if (pai[s] >= 0 && geomOff(a) == geomOff(pai[s])) continue
                if (s >= n && proibida(s - n, a)) continue
                relaxar(estadoApos(a), gn + segundos(a), a, s)
            }
        }
        if (melhorEstado < 0) return null

        // remonta de trás para frente
        val lista = ArrayList<Trecho>()
        lista += Trecho(ultima, 0.0, ultimaAte)
        var s = melhorEstado
        var guarda = 0
        while (pai[s] >= 0 && guarda++ < 2_000_000) {
            val a = pai[s]
            lista += Trecho(a, 0.0, metros(a))
            s = paiNo[s]
        }
        inicio[s]?.let { lista += it }
        lista.reverse()
        return Caminho(lista, melhorTotal)
    }

    /** Fila de prioridade simples (heap binário) com chaves float. */
    private class Heap {
        private var nos = IntArray(1 shl 16)
        private var ch = FloatArray(1 shl 16)
        var tamanho = 0
            private set
        fun push(no: Int, k: Float) {
            if (tamanho == nos.size) { nos = nos.copyOf(tamanho * 2); ch = ch.copyOf(tamanho * 2) }
            var i = tamanho++
            while (i > 0) {
                val p = (i - 1) shr 1
                if (ch[p] <= k) break
                nos[i] = nos[p]; ch[i] = ch[p]; i = p
            }
            nos[i] = no; ch[i] = k
        }
        fun chaveTopo() = ch[0].toDouble()
        fun pop(): Int {
            val r = nos[0]
            val ultNo = nos[--tamanho]; val ultK = ch[tamanho]
            var i = 0
            while (true) {
                var f = 2 * i + 1
                if (f >= tamanho) break
                if (f + 1 < tamanho && ch[f + 1] < ch[f]) f++
                if (ch[f] >= ultK) break
                nos[i] = nos[f]; ch[i] = ch[f]; i = f
            }
            nos[i] = ultNo; ch[i] = ultK
            return r
        }
    }
}

/** Todos os pacotes de rotas baixados (um por estado). */
object Rotas {
    private val grafos = ArrayList<GrafoRotas>()
    private var carregadoDe = ""

    @Synchronized
    fun carregar(pasta: File) {
        val arquivos = pasta.listFiles()?.filter { it.name.endsWith(".rotas") }?.sortedBy { it.name } ?: emptyList()
        val chave = arquivos.joinToString { it.name + it.length() }
        if (chave == carregadoDe) return
        grafos.clear()
        for (f in arquivos) try { grafos += GrafoRotas(f) } catch (_: Exception) {}
        carregadoDe = chave
    }

    fun temAlgum() = grafos.isNotEmpty()

    /** Grafo que cobre os dois pontos (o menor deles, se houver vários). */
    @Synchronized
    fun grafoPara(la1: Double, lo1: Double, la2: Double, lo2: Double): GrafoRotas? =
        grafos.filter { it.contem(la1, lo1) && it.contem(la2, lo2) }.minByOrNull { it.n }

    fun cobre(la: Double, lo: Double) = grafos.any { it.contem(la, lo) }

    /** Limite da rua onde o carro está: (km/h, é estimado?). null se não achar a rua. */
    @Synchronized
    fun limiteEm(la: Double, lo: Double, rumo: Double): Pair<Int, Boolean>? {
        val g = grafos.filter { it.contem(la, lo) }.minByOrNull { it.n } ?: return null
        val enc = g.encaixar(la, lo, rumo, 30.0, 2) ?: return null
        val of = g.limiteOficial(enc.aresta)
        return if (of > 0) Pair(of, false) else Pair(g.limitePadrao(enc.aresta), true)
    }
}
