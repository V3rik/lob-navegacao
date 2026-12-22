package com.navegador.offline

import java.io.File
import java.util.PriorityQueue
import java.util.Random

/** Confere o cálculo de rota fora do Android. Uso: TesteRotasKt <arquivo.rotas> [quantas rotas] */
fun main(args: Array<String>) {
    System.setOut(java.io.PrintStream(java.io.FileOutputStream(java.io.FileDescriptor.out), true, "UTF-8"))
    val g = GrafoRotas(File(args[0]))
    val qtd = args.getOrNull(1)?.toInt() ?: 200
    println("nós ${g.n}, arestas ${g.e}, conversões proibidas ${g.qtdProibicoes}")
    val origem = IntArray(g.e)
    for (no in 0 until g.n) for (a in g.primeira(no) until g.fim(no)) origem[a] = no
    val sorte = Random(7)
    var violou = 0; var planoB = 0; var quebrou = 0; var sem = 0; var tempo = 0L; var piorMs = 0L
    fun ponto(): GrafoRotas.Encaixe {
        val a = sorte.nextInt(g.e); val ao = g.metros(a) * sorte.nextDouble()
        return GrafoRotas.Encaixe(a, origem[a], ao, g.latNo(g.destino(a)), g.lonNo(g.destino(a)), 0.0)
    }
    fun confere(c: GrafoRotas.Caminho) {
        for (i in 1 until c.trechos.size) {
            val x = c.trechos[i - 1].aresta; val y = c.trechos[i].aresta
            if (g.destino(x) != origem[y]) quebrou++
            if (!g.podeVirar(x, y)) { if (g.ignorouProibicoes) planoB++ else violou++ }
        }
    }
    repeat(qtd) {
        val o = ponto(); val d = ponto()
        val t = System.nanoTime()
        val c = g.calcular(o, d)
        val ms = (System.nanoTime() - t) / 1_000_000
        tempo += ms; piorMs = maxOf(piorMs, ms)
        if (c == null) sem++ else confere(c)
    }
    println("rotas $qtd: sem caminho $sem, conversões proibidas usadas por erro $violou (sem outra saída: $planoB), emendas quebradas $quebrou, média ${tempo / qtd} ms, pior $piorMs ms")

    // Prova por força bruta (Dijkstra rua a rua) em destinos próximos: o tempo tem que bater
    var difere = 0; var comparadas = 0; var maior = 0.0
    repeat(minOf(qtd, 150)) {
        val o = ponto()
        // destino a poucos quarteirões, para a força bruta terminar rápido
        var a = o.aresta
        repeat(12) { val v = g.destino(a); a = g.primeira(v) + sorte.nextInt(g.fim(v) - g.primeira(v)) }
        val d = GrafoRotas.Encaixe(a, origem[a], g.metros(a) * 0.5, g.latNo(origem[a]), g.lonNo(origem[a]), 0.0)
        if (a == o.aresta) return@repeat
        val c = g.calcular(o, d) ?: return@repeat
        confere(c)
        val dist = HashMap<Int, Double>(); val fila = PriorityQueue<Pair<Double, Int>>(compareBy { it.first })
        fun por(x: Int, t: Double) { if (t < (dist[x] ?: Double.MAX_VALUE)) { dist[x] = t; fila += Pair(t, x) } }
        por(o.aresta, g.segundos(o.aresta) * (1 - o.ao / maxOf(0.1, g.metros(o.aresta))))
        val volta = g.gemea(o.aresta, o.origem)
        if (volta >= 0) por(volta, g.segundos(volta) * o.ao / maxOf(0.1, g.metros(volta)) + 25)
        val gd = g.gemea(d.aresta, d.origem)
        var certo = Double.MAX_VALUE
        while (fila.isNotEmpty()) {
            val (t, x) = fila.poll()
            if (t > certo) break
            if (t > dist[x]!!) continue
            val v = g.destino(x)
            for (y in g.primeira(v) until g.fim(v)) {
                if (!g.podeVirar(x, y) || (g.geomOff(x) == g.geomOff(y) && dist[x] != null && x != o.aresta && x != volta)) continue
                if (y == d.aresta || y == gd) certo = minOf(certo, t + g.segundos(y) * 0.5)
                por(y, t + g.segundos(y))
            }
        }
        comparadas++
        if (c.segundos - certo > 0.5) { difere++; maior = maxOf(maior, c.segundos - certo) }
    }
    println("força bruta: $comparadas comparadas, $difere mais lentas que o ideal (maior diferença ${"%.1f".format(maior)} s)")
}
