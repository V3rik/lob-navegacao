package com.navegador.offline

import android.util.JsonReader
import java.io.File
import java.io.InputStreamReader
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL

/**
 * Baixa o mapa (.pmtiles) a partir de um link.
 * O link pode ser:
 *  - direto para um arquivo .pmtiles (ex.: arquivo de um "Release" do GitHub);
 *  - uma lista de mapas (.json) com vários estados, para escolher qual baixar.
 * Se a internet cair, o download continua de onde parou na próxima tentativa.
 */
object BaixarMapa {

    /** Um mapa da lista. Mapas grandes (Brasil) vêm em [partes] que o app junta num arquivo só. */
    class Item(val nome: String, val arquivo: String, val url: String, val mb: Int,
               val partes: List<String> = emptyList(), val tamanhos: List<Long> = emptyList(),
               val bytes: Long = 0, val extras: List<Extra> = emptyList(), val bbox: DoubleArray? = null) {
        fun contem(lat: Double, lon: Double) = bbox != null && lon >= bbox[0] && lat >= bbox[1] && lon <= bbox[2] && lat <= bbox[3]
        fun area() = if (bbox == null) Double.MAX_VALUE else (bbox[2] - bbox[0]) * (bbox[3] - bbox[1])
    }

    /** Arquivo que acompanha o mapa (pacote de rotas e de busca do estado). */
    class Extra(val arquivo: String, val url: String, val bytes: Long)

    /** Assinatura esperada no começo de cada tipo de arquivo. */
    fun assinatura(arquivo: String) = when {
        arquivo.endsWith(".rotas") -> "LOBROTA"
        arquivo.endsWith(".busca") -> "SQLite "
        else -> "PMTiles"
    }

    @Volatile var cancelar = false

    fun ehLista(url: String) = url.substringBefore('?').endsWith(".json", true)

    /** Lê a lista de mapas: {"mapas":[{"nome":"São Paulo","arquivo":"sp.pmtiles","url":"...","mb":420}]} */
    fun lerLista(url: String): List<Item> {
        val con = abrir(url, 0)
        val out = ArrayList<Item>()
        JsonReader(InputStreamReader(con.inputStream, Charsets.UTF_8)).use { r ->
            r.beginObject()
            while (r.hasNext()) {
                if (r.nextName() != "mapas") { r.skipValue(); continue }
                r.beginArray()
                while (r.hasNext()) {
                    var nome = ""; var arq = ""; var u = ""; var mb = 0; var bytes = 0L
                    val partes = ArrayList<String>(); val tams = ArrayList<Long>()
                    val extras = ArrayList<Extra>()
                    var bbox: DoubleArray? = null
                    r.beginObject()
                    while (r.hasNext()) when (r.nextName()) {
                        "nome" -> nome = r.nextString()
                        "arquivo" -> arq = r.nextString()
                        "url" -> u = r.nextString()
                        "mb" -> mb = r.nextInt()
                        "partes" -> { r.beginArray(); while (r.hasNext()) partes.add(resolver(r.nextString(), url)); r.endArray() }
                        "tamanhos" -> { r.beginArray(); while (r.hasNext()) tams.add(r.nextLong()); r.endArray() }
                        "bytes" -> bytes = r.nextLong()
                        "bbox" -> { val l = ArrayList<Double>(); r.beginArray(); while (r.hasNext()) l.add(r.nextDouble()); r.endArray(); if (l.size == 4) bbox = l.toDoubleArray() }
                        "extras" -> {
                            r.beginArray()
                            while (r.hasNext()) {
                                var ea = ""; var eu = ""; var eb = 0L
                                r.beginObject()
                                while (r.hasNext()) when (r.nextName()) {
                                    "arquivo" -> ea = r.nextString(); "url" -> eu = r.nextString(); "bytes" -> eb = r.nextLong()
                                    else -> r.skipValue()
                                }
                                r.endObject()
                                if (eu.isNotEmpty()) extras.add(Extra(ea.ifEmpty { nomeDoLink(eu) }, resolver(eu, url), eb))
                            }
                            r.endArray()
                        }
                        else -> r.skipValue()
                    }
                    r.endObject()
                    if (u.isNotEmpty() || partes.isNotEmpty() || extras.isNotEmpty())
                        out.add(Item(nome.ifEmpty { arq }, arq.ifEmpty { if (u.isEmpty()) "" else nomeDoLink(u) },
                            if (u.isEmpty()) "" else resolver(u, url), mb,
                            partes, if (tams.size == partes.size) tams else emptyList(), bytes, extras, bbox))
                }
                r.endArray()
            }
            r.endObject()
        }
        con.disconnect()
        return out
    }

    /** Baixa [url] para [destino]. Usa "destino.parcial" e retoma se já houver um pedaço baixado. */
    fun baixar(url: String, destino: File, progresso: (Long, Long) -> Unit) {
        cancelar = false
        val tmp = File(destino.parentFile, destino.name + ".parcial")
        var feito = if (tmp.exists()) tmp.length() else 0L
        val con = abrir(url, feito)
        val total: Long
        if (feito > 0 && con.responseCode == 206) {
            total = feito + con.contentLength.toLong().let { if (it < 0) -1L else it }
        } else {
            feito = 0
            tmp.delete()
            total = con.contentLength.toLong()
        }
        RandomAccessFile(tmp, "rw").use { f ->
            f.seek(feito)
            con.inputStream.use { ent ->
                val buf = ByteArray(1 shl 16)
                var ultimo = 0L
                while (true) {
                    if (cancelar) throw InterruptedException("cancelado")
                    val n = ent.read(buf)
                    if (n < 0) break
                    f.write(buf, 0, n)
                    feito += n
                    if (feito - ultimo > 2_000_000) { ultimo = feito; progresso(feito, total) }
                }
            }
        }
        con.disconnect()
        if (total > 0 && feito < total) throw RuntimeException("download incompleto, tente de novo para continuar")
        // Confere se o arquivo é do tipo certo (mapa, rotas ou busca)
        val cab = ByteArray(7)
        RandomAccessFile(tmp, "r").use { it.readFully(cab) }
        if (String(cab, Charsets.US_ASCII) != assinatura(destino.name)) {
            tmp.delete()
            throw RuntimeException("o link não é um arquivo de mapa válido")
        }
        destino.delete()
        if (!tmp.renameTo(destino)) throw RuntimeException("não consegui salvar o arquivo")
        progresso(feito, feito)
    }

    /** Baixa um mapa dividido em partes, juntando tudo num arquivo só. Também retoma de onde parou. */
    fun baixarPartes(partes: List<String>, tamanhos: List<Long>, destino: File, progresso: (Long, Long) -> Unit) {
        if (tamanhos.size != partes.size) throw RuntimeException("lista de partes incompleta")
        cancelar = false
        val tmp = File(destino.parentFile, destino.name + ".parcial")
        val total = tamanhos.sum()
        var feito = if (tmp.exists()) tmp.length() else 0L
        if (feito > total) { tmp.delete(); feito = 0 }
        RandomAccessFile(tmp, "rw").use { f ->
            var inicio = 0L
            for ((i, url) in partes.withIndex()) {
                val fim = inicio + tamanhos[i]
                if (feito >= fim) { inicio = fim; continue }
                var desde = feito - inicio
                val con = abrir(url, desde)
                if (desde > 0 && con.responseCode != 206) desde = 0  // servidor não retomou: refaz esta parte
                feito = inicio + desde
                f.setLength(feito)
                f.seek(feito)
                con.inputStream.use { ent ->
                    val buf = ByteArray(1 shl 16)
                    var ultimo = 0L
                    while (true) {
                        if (cancelar) throw InterruptedException("cancelado")
                        val n = ent.read(buf)
                        if (n < 0) break
                        f.write(buf, 0, n)
                        feito += n
                        if (feito - ultimo > 2_000_000) { ultimo = feito; progresso(feito, total) }
                    }
                }
                con.disconnect()
                if (feito != fim) throw RuntimeException("parte ${i + 1} incompleta, tente de novo para continuar")
                inicio = fim
            }
        }
        val cab = ByteArray(7)
        RandomAccessFile(tmp, "r").use { it.readFully(cab) }
        if (String(cab, Charsets.US_ASCII) != "PMTiles") { tmp.delete(); throw RuntimeException("as partes não formam um mapa válido") }
        destino.delete()
        if (!tmp.renameTo(destino)) throw RuntimeException("não consegui salvar o arquivo")
        progresso(total, total)
    }

    fun nomeDoLink(url: String): String {
        val n = url.substringBefore('?').substringAfterLast('/')
        return if (n.endsWith(".pmtiles", true)) n.replace(' ', '_') else "mapa.pmtiles"
    }

    private fun resolver(u: String, base: String): String =
        if (u.startsWith("http")) u else base.substringBeforeLast('/') + "/" + u

    /** Abre a conexão seguindo redirecionamentos (o GitHub redireciona os downloads). */
    private fun abrir(url: String, desde: Long): HttpURLConnection {
        var atual = url
        repeat(6) {
            val con = URL(atual).openConnection() as HttpURLConnection
            con.instanceFollowRedirects = false
            con.connectTimeout = 20000
            con.readTimeout = 60000
            con.setRequestProperty("User-Agent", "LobNavegacao/0.1")
            if (desde > 0) con.setRequestProperty("Range", "bytes=$desde-")
            val c = con.responseCode
            if (c in 300..399) {
                val loc = con.getHeaderField("Location") ?: throw RuntimeException("redirecionamento sem destino")
                atual = URL(URL(atual), loc).toString()
                con.disconnect()
                return@repeat
            }
            if (c == 416 && desde > 0) { con.disconnect(); return abrir(url, 0) }
            if (c != 200 && c != 206) throw RuntimeException("o link respondeu com erro $c")
            return con
        }
        throw RuntimeException("redirecionamentos demais")
    }
}
