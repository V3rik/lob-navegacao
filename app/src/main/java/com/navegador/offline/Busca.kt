package com.navegador.offline

import android.database.sqlite.SQLiteDatabase
import java.io.File
import java.text.Normalizer
import kotlin.math.ln

/** Um resultado da pesquisa. */
class Lugar(val nome: String, val detalhe: String, val tipo: Int, val lat: Double, val lon: Double, val peso: Int,
            val aproximado: Boolean = false) {
    var distancia = 0.0
    fun tipoTexto() = when (tipo) { 0 -> "Cidade"; 1 -> "Bairro"; 2 -> "Rua"; 3 -> "Endereço"; else -> "Local" }
}

/**
 * Busca offline de cidades, bairros, ruas, endereços e lugares (arquivos .busca, um por estado).
 */
object Busca {
    private val bancos = ArrayList<SQLiteDatabase>()
    private var carregadoDe = ""

    @Synchronized
    fun carregar(pasta: File) {
        val arquivos = pasta.listFiles()?.filter { it.name.endsWith(".busca") }?.sortedBy { it.name } ?: emptyList()
        val chave = arquivos.joinToString { it.name + it.length() }
        if (chave == carregadoDe) return
        bancos.forEach { try { it.close() } catch (_: Exception) {} }
        bancos.clear()
        for (f in arquivos) try {
            bancos += SQLiteDatabase.openDatabase(f.absolutePath, null,
                SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS)
        } catch (_: Exception) {}
        carregadoDe = chave
    }

    fun temAlgum() = bancos.isNotEmpty()

    fun normalizar(s: String): List<String> {
        val sem = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")
        return sem.replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim().split(' ').filter { it.isNotEmpty() }
    }

    // abreviações comuns que as pessoas digitam
    private val abrev = mapOf("r" to "rua", "av" to "avenida", "al" to "alameda", "rod" to "rodovia",
        "estr" to "estrada", "pca" to "praca", "pc" to "praca", "tv" to "travessa", "dr" to "doutor",
        "prof" to "professor", "sta" to "santa", "sto" to "santo", "pres" to "presidente", "eng" to "engenheiro")

    @Synchronized
    fun pesquisar(texto: String, lat: Double, lon: Double, limite: Int = 25): List<Lugar> {
        val tokens = normalizar(texto).map { abrev[it] ?: it }
        if (tokens.isEmpty()) return emptyList()
        var res = consultar(tokens, lat, lon, false)
        val semNumero = tokens.filter { t -> !t.all { it.isDigit() } }
        if (res.isEmpty() && semNumero.size < tokens.size && semNumero.isNotEmpty())
            res = consultar(semNumero, lat, lon, true)  // número que não está no mapa: vai para a rua
        return res.take(limite)
    }

    // palavras que aparecem em quase tudo: deixam a busca lenta e não ajudam a achar
    private val genericas = setOf("rua", "avenida", "alameda", "travessa", "praca", "estrada", "rodovia", "largo",
        "viela", "de", "da", "do", "dos", "das", "e")

    private fun consultar(tokens: List<String>, lat: Double, lon: Double, aproximado: Boolean): List<Lugar> {
        // o último pedaço pode estar incompleto (prefixo); os outros também, se forem curtos demais para serem palavra inteira
        val fortes = tokens.filter { it !in genericas || it.length > 8 }
        val usados = if (fortes.isNotEmpty()) fortes else tokens
        val consulta = usados.joinToString(" ") { if (it.all { c -> c.isDigit() }) it else "$it*" }
        val lista = ArrayList<Lugar>()
        val vistos = HashSet<Long>()
        val d = 0.25  // ~27 km em volta de onde a pessoa está
        for (db in bancos) {
            // 1) os mais importantes do estado (a tabela já vem ordenada por importância)  2) os mais perto
            for (perto in listOf(false, true)) try {
                val sql = "SELECT l.id, l.nome, l.detalhe, l.tipo, l.lat, l.lon, l.peso FROM busca JOIN lugares l ON l.id = busca.docid " +
                    "WHERE busca MATCH ?" + (if (perto) " AND l.lat BETWEEN ? AND ? AND l.lon BETWEEN ? AND ?" else "") + " LIMIT 250"
                val args = if (perto) arrayOf(consulta, "${lat - d}", "${lat + d}", "${lon - d}", "${lon + d}") else arrayOf(consulta)
                db.rawQuery(sql, args).use { c ->
                    while (c.moveToNext()) {
                        if (!vistos.add(c.getLong(0) * 64 + bancos.indexOf(db))) continue
                        lista += Lugar(c.getString(1), c.getString(2) ?: "", c.getInt(3), c.getDouble(4), c.getDouble(5), c.getInt(6), aproximado)
                    }
                }
            } catch (_: Exception) {}
        }
        // as palavras genéricas que ficaram de fora da consulta precisam estar no nome/detalhe
        val faltam = tokens.filter { it !in usados }
        if (faltam.isNotEmpty()) lista.retainAll { l ->
            val pal = normalizar(l.nome + " " + l.detalhe)
            faltam.all { f -> pal.any { it.startsWith(f) } }
        }
        val primeiro = tokens.first()
        for (l in lista) l.distancia = Geo.dist(lat, lon, l.lat, l.lon)
        fun nota(l: Lugar): Double {
            var n = l.peso.toDouble()
            val nn = normalizar(l.nome)
            if (nn.firstOrNull()?.startsWith(primeiro) == true) n += 6
            if (nn.joinToString(" ") == tokens.joinToString(" ")) n += 10
            n -= ln(1 + l.distancia / 1000.0) * 5  // mais perto vem antes
            return n
        }
        // tira repetidos (mesmo nome muito perto)
        val ordenada = lista.sortedByDescending { nota(it) }
        val saida = ArrayList<Lugar>()
        for (l in ordenada) {
            if (saida.any { it.nome == l.nome && Geo.dist(it.lat, it.lon, l.lat, l.lon) < 800 }) continue
            saida += l
            if (saida.size >= 40) break
        }
        return saida
    }
}
