package com.navegador.offline

import android.util.JsonReader
import android.util.JsonToken
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Sincronização com o OpenStreetMap (Overpass API) quando a multimídia tem internet.
 * Baixa radares, lombadas e postos policiais num raio grande e os limites de velocidade
 * das ruas num raio menor. Tudo vai para o banco local e continua valendo offline.
 */
class OsmSync(private val db: AlertDb) {

    class Resultado(val alertas: Int, val vias: Int)

    private val servidores = listOf(
        "https://overpass-api.de/api/interpreter",
        "https://overpass.private.coffee/api/interpreter",
        "https://overpass.kumi.systems/api/interpreter"
    )

    /** Precisa sincronizar os alertas deste lugar? (longe do último ponto ou dados velhos) */
    fun precisaAlertas(lat: Double, lon: Double): Boolean = precisa("alertas", lat, lon, 15000.0)
    fun precisaVias(lat: Double, lon: Double): Boolean = precisa("vias", lat, lon, 3000.0)

    private fun precisa(chave: String, lat: Double, lon: Double, distMax: Double): Boolean {
        val s = db.meta("sync_$chave") ?: return true
        val p = s.split(',')
        if (p.size < 3) return true
        val idade = System.currentTimeMillis() - p[2].toLong()
        return idade > 7L * 24 * 3600 * 1000 || Geo.dist(lat, lon, p[0].toDouble(), p[1].toDouble()) > distMax
    }

    /** Executa em segundo plano (nunca na thread da tela). */
    fun sincronizar(lat: Double, lon: Double, forcar: Boolean = false): Resultado {
        var nA = 0
        var nV = 0
        if (forcar || precisaAlertas(lat, lon)) {
            nA = baixarAlertas(lat, lon, 20000)
            db.setMeta("sync_alertas", "$lat,$lon,${System.currentTimeMillis()}")
        }
        if (forcar || precisaVias(lat, lon)) {
            nV = baixarVias(lat, lon, 5000)
            db.setMeta("sync_vias", "$lat,$lon,${System.currentTimeMillis()}")
        }
        db.setMeta("sync_ultima", System.currentTimeMillis().toString())
        return Resultado(nA, nV)
    }

    /** Um elemento do OSM lido da resposta (só o que o app usa). */
    private class Elem {
        var tipo = ""; var id = 0L
        var lat = Double.NaN; var lon = Double.NaN
        val tags = HashMap<String, String>()
        var geom: DoubleArray? = null
    }

    private fun baixarAlertas(lat: Double, lon: Double, raio: Int): Int {
        val a = "(around:$raio,$lat,$lon)"
        val q = """
            [out:json][timeout:120];
            (
              node["highway"="speed_camera"]$a;
              node["traffic_calming"~"^(bump|hump|table|cushion|yes)$"]$a;
              node["amenity"="police"]["name"~"Rodovi|PRF|PRE|Posto|Base|Comando Rodov",i]$a;
              way["amenity"="police"]["name"~"Rodovi|PRF|PRE|Posto|Base|Comando Rodov",i]$a;
              node["amenity"="police"]["operator"~"Rodovi|PRF",i]$a;
            );
            out center tags;
        """.trimIndent()
        val lista = ArrayList<Alerta>()
        val ids = ArrayList<String>()
        consultar(q) { e ->
            if (e.lat.isNaN()) return@consultar
            val tipo = when {
                e.tags["highway"] == "speed_camera" -> Tipo.RADAR
                e.tags.containsKey("traffic_calming") -> Tipo.LOMBADA
                else -> Tipo.POLICIA
            }
            lista.add(Alerta(0, tipo, e.lat, e.lon, numero(e.tags["maxspeed"]), e.tags["direction"]?.toDoubleOrNull(), "osm"))
            ids.add(e.tipo + "/" + e.id)
        }
        db.salvarOsm(lista, ids)
        return lista.size
    }

    private fun baixarVias(lat: Double, lon: Double, raio: Int): Int {
        val q = """
            [out:json][timeout:120];
            way["highway"]["maxspeed"](around:$raio,$lat,$lon);
            out tags geom;
        """.trimIndent()
        val lote = ArrayList<Via>()
        var total = 0
        consultar(q) { e ->
            val lim = numero(e.tags["maxspeed"]) ?: return@consultar
            val g = e.geom ?: return@consultar
            if (g.size < 4) return@consultar
            val mao = e.tags["oneway"] == "yes" || e.tags["junction"] == "roundabout" || e.tags["highway"] == "motorway"
            lote.add(Via(e.id, lim, mao, e.tags["name"] ?: e.tags["ref"], g))
            total++
            if (lote.size >= 500) { db.salvarVias(lote); lote.clear() }  // grava aos poucos
        }
        if (lote.isNotEmpty()) db.salvarVias(lote)
        return total
    }

    /** "60", "60 km/h" → 60. Valores como "BR:urban" ou "none" são ignorados. */
    private fun numero(s: String?): Int? {
        if (s.isNullOrBlank()) return null
        val n = s.trim().takeWhile { it.isDigit() }.toIntOrNull() ?: return null
        return if (s.contains("mph")) (n * 1.609).toInt() else n.takeIf { it in 5..150 }
    }

    /** Faz a consulta e lê a resposta aos pedaços (pouca memória, mesmo com muitos dados). */
    private fun consultar(q: String, cada: (Elem) -> Unit) {
        var ultimoErro: Exception? = null
        for (url in servidores) {
            try {
                val con = URL(url).openConnection() as HttpURLConnection
                con.requestMethod = "POST"
                con.connectTimeout = 20000
                con.readTimeout = 150000
                con.doOutput = true
                con.setRequestProperty("User-Agent", "LobNavegacao/0.1 (app pessoal)")
                con.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                OutputStreamWriter(con.outputStream, Charsets.UTF_8).use { it.write("data=" + URLEncoder.encode(q, "UTF-8")) }
                if (con.responseCode != 200) throw RuntimeException("servidor ocupado (HTTP ${con.responseCode})")
                // Servidores com problema às vezes respondem uma página de erro em vez de dados
                if (con.contentType?.contains("json") != true) throw RuntimeException("servidor de radares com problema")
                JsonReader(InputStreamReader(con.inputStream, Charsets.UTF_8)).use { r -> lerResposta(r, cada) }
                con.disconnect()
                return
            } catch (e: Exception) {
                ultimoErro = e
            }
        }
        throw ultimoErro ?: RuntimeException("sem servidor")
    }

    private fun lerResposta(r: JsonReader, cada: (Elem) -> Unit) {
        r.beginObject()
        while (r.hasNext()) {
            if (r.nextName() != "elements") { r.skipValue(); continue }
            r.beginArray()
            while (r.hasNext()) cada(lerElem(r))
            r.endArray()
        }
        r.endObject()
    }

    private fun lerElem(r: JsonReader): Elem {
        val e = Elem()
        r.beginObject()
        while (r.hasNext()) {
            when (r.nextName()) {
                "type" -> e.tipo = r.nextString()
                "id" -> e.id = r.nextLong()
                "lat" -> e.lat = r.nextDouble()
                "lon" -> e.lon = r.nextDouble()
                "center" -> { r.beginObject(); while (r.hasNext()) when (r.nextName()) { "lat" -> e.lat = r.nextDouble(); "lon" -> e.lon = r.nextDouble(); else -> r.skipValue() }; r.endObject() }
                "tags" -> { r.beginObject(); while (r.hasNext()) { val k = r.nextName(); if (r.peek() == JsonToken.STRING) e.tags[k] = r.nextString() else r.skipValue() }; r.endObject() }
                "geometry" -> {
                    val pts = ArrayList<Double>()
                    r.beginArray()
                    while (r.hasNext()) {
                        if (r.peek() != JsonToken.BEGIN_OBJECT) { r.skipValue(); continue }
                        var la = Double.NaN; var lo = Double.NaN
                        r.beginObject(); while (r.hasNext()) when (r.nextName()) { "lat" -> la = r.nextDouble(); "lon" -> lo = r.nextDouble(); else -> r.skipValue() }; r.endObject()
                        if (!la.isNaN()) { pts.add(la); pts.add(lo) }
                    }
                    r.endArray()
                    e.geom = pts.toDoubleArray()
                }
                else -> r.skipValue()
            }
        }
        r.endObject()
        return e
    }
}
