package com.navegador.offline

/** O que mostrar no cartão de aviso. */
class AvisoAtivo(val alerta: Alerta, val distancia: Double, val limite: Int?, val alcance: Double)

/**
 * Decide qual radar/lombada/posto está à frente, quando falar e quando bipar.
 * Só considera alertas à frente do carro (no rumo em que ele anda).
 */
class MotorAlertas(private val db: AlertDb, private val som: Som, private val legenda: (String) -> Unit) {

    private var cache: List<Alerta> = emptyList()
    private var cacheLat = 0.0
    private var cacheLon = 0.0
    private val avisados = HashMap<Long, Long>()  // id → quando foi avisado
    private var proximoBeep = 0L
    var atual: AvisoAtivo? = null
        private set

    fun recarregar() { cacheLat = 0.0; cacheLon = 0.0 }

    /** Chamado a cada posição do GPS. */
    fun posicao(lat: Double, lon: Double, rumo: Double, kmh: Double, limiteVia: Int?) {
        if (cacheLat == 0.0 || Geo.dist(lat, lon, cacheLat, cacheLon) > 300) {
            cache = db.perto(lat, lon, 2500.0)
            cacheLat = lat; cacheLon = lon
        }
        val agora = System.currentTimeMillis()
        avisados.entries.removeAll { agora - it.value > 4 * 60_000 }

        var melhor: Alerta? = null
        var melhorD = Double.MAX_VALUE
        var melhorNota = Double.MAX_VALUE
        for (a in cache) {
            val d = Geo.dist(lat, lon, a.lat, a.lon)
            if (d > 900) continue
            if (d > 20) {
                val b = Geo.bearing(lat, lon, a.lat, a.lon)
                val tolerancia = if (d < 120) 45.0 else 30.0
                if (Geo.angDiff(b, rumo) > tolerancia) continue
            }
            if (a.tipo == Tipo.RADAR && a.direcao != null && Geo.angDiff(a.direcao, rumo) > 70) continue
            if (d > alcanceDe(a.tipo) + 100) continue
            // radar e posto têm preferência: uma lombada mais perto não pode esconder o radar logo depois dela
            val nota = if (a.tipo == Tipo.LOMBADA) d + 10_000 else d
            if (nota < melhorNota) { melhorNota = nota; melhorD = d; melhor = a }
        }

        val a = melhor
        if (a == null) { atual = null; return }
        // Parado em cima do alerta (ou já passando por ele): nada a avisar
        if (melhorD < 30 && (kmh < 5 || a.tipo == Tipo.LOMBADA)) { atual = null; avisados[a.id] = agora; return }
        val alcance = alcanceDe(a.tipo)
        val limite = if (a.tipo == Tipo.RADAR) (a.limite ?: limiteVia) else null
        atual = AvisoAtivo(a, melhorD, limite, alcance)

        if (melhorD <= alcance && !avisados.containsKey(a.id)) {
            avisados[a.id] = agora
            // lombada só aparece na tela, sem fala (em bairro são muitas)
            val texto = when (a.tipo) {
                Tipo.RADAR -> (if (limite != null) "Radar de $limite" else "Radar") + ", em ${falaDist(melhorD)}"
                Tipo.POLICIA -> "Posto policial à frente"
                else -> null
            }
            if (texto != null) {
                if (a.tipo == Tipo.POLICIA && !som.falando) som.sinal()
                som.falar(texto, "alerta")
                legenda(texto)
            }
        }
        if (kmh < 3) proximoBeep = Long.MAX_VALUE else if (proximoBeep == Long.MAX_VALUE) proximoBeep = 0L
    }

    /** Chamado ~10 vezes por segundo: beep do radar que acelera conforme chega perto. */
    fun tique(kmh: Double) {
        val av = atual ?: return
        if (av.alerta.tipo != Tipo.RADAR || av.distancia > av.alcance) return
        val agora = System.currentTimeMillis()
        if (agora < proximoBeep || som.falando) return  // não apita por cima da voz
        val acima = av.limite != null && kmh > av.limite + 2
        if (acima) som.beepDuplo() else som.beep(950, 110)
        val intervalo = 140 + (av.distancia / av.alcance * 1100).toLong()
        proximoBeep = agora + intervalo
    }

    private fun alcanceDe(tipo: String) = when (tipo) { Tipo.RADAR -> 500.0; Tipo.POLICIA -> 400.0; else -> 250.0 }

    private fun falaDist(m: Double): String {
        val r = (Math.round(m / 50.0) * 50).toInt().coerceAtLeast(50)
        return "$r metros"
    }
}

/** Limite de velocidade da rua atual (dados do OSM baixados na sincronização). */
class LimiteVelocidade(private val db: AlertDb) {
    private var vias: List<Via> = emptyList()
    private var vLat = 0.0
    private var vLon = 0.0
    private var candidato: Int? = null
    var limite: Int? = null
        private set
    var nomeVia: String? = null
        private set

    fun recarregar() { vLat = 0.0 }

    fun posicao(lat: Double, lon: Double, rumo: Double, kmh: Double) {
        if (vLat == 0.0 || Geo.dist(lat, lon, vLat, vLon) > 150) {
            vias = db.viasPerto(lat, lon, 400.0)
            vLat = lat; vLon = lon
        }
        var melhor: Via? = null
        var melhorD = 25.0
        for (v in vias) {
            var i = 0
            while (i + 3 < v.pts.size) {
                val d = Geo.distToSegment(lat, lon, v.pts[i], v.pts[i + 1], v.pts[i + 2], v.pts[i + 3])
                if (d < melhorD) {
                    val b = Geo.bearing(v.pts[i], v.pts[i + 1], v.pts[i + 2], v.pts[i + 3])
                    val ok = kmh < 8 || Geo.angDiff(b, rumo) < 40 || (!v.mao && Geo.angDiff(b + 180, rumo) < 40)
                    if (ok) { melhorD = d; melhor = v }
                }
                i += 2
            }
        }
        val novo = melhor?.limite
        // Só troca depois de confirmar em duas leituras seguidas (evita piscar em cruzamentos)
        if (novo == candidato) { limite = novo; nomeVia = melhor?.nome } else candidato = novo
    }
}
