package com.navegador.offline

import android.app.ActivityManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.util.Log
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import java.io.File
import java.util.concurrent.Executors

/**
 * Voz neural "Cadu" (Piper), gerada no próprio aparelho, sem internet.
 * Frases já faladas ficam guardadas prontas, para sair na hora da próxima vez.
 */
class VozCadu(ctx: Context) {
    enum class Estado { CARREGANDO, PRONTA, LENTA, INDISPONIVEL }

    @Volatile var estado = Estado.CARREGANDO
        private set
    /** Tempo gasto para gerar 1 segundo de fala (medido no aparelho). */
    @Volatile var esforco = 0.0
        private set

    private val app = ctx.applicationContext
    private val fila = Executors.newSingleThreadExecutor { r -> Thread(r, "voz-cadu") }
    private val fala = Executors.newSingleThreadExecutor { r -> Thread(r, "voz-cadu-som") }  // toca enquanto a outra gera a próxima
    @Volatile private var corte = 0
    private var seq = 0
    private val ultimaDoGrupo = java.util.concurrent.ConcurrentHashMap<String, Int>()
    @Volatile var falando = false
        private set
    private var tts: OfflineTts? = null
    private var taxa = 22050
    private var tocando: AudioTrack? = null   // protegido por trava
    private val trava = Any()
    private val prontas = object : LinkedHashMap<String, ShortArray>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ShortArray>?) = size > 24
    }

    init { fila.execute { carregar() } }

    private fun carregar() {
        try {
            val am = app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            if (am.isLowRamDevice) { estado = Estado.INDISPONIVEL; return }
            val dados = File(app.filesDir, "cadu-espeak-1")
            if (!File(dados, "ok").exists()) {
                copiar("cadu/espeak-ng-data", dados)
                File(dados, "ok").writeText("1")
            }
            val nucleos = Runtime.getRuntime().availableProcessors()
            tts = OfflineTts(app.assets, OfflineTtsConfig(model = OfflineTtsModelConfig(
                vits = OfflineTtsVitsModelConfig(model = "cadu/cadu.onnx", tokens = "cadu/tokens.txt",
                    dataDir = dados.absolutePath, noiseScale = 0.5f, noiseScaleW = 0.333f, lengthScale = 1.0f),
                numThreads = if (nucleos >= 4) 2 else 1)))
            taxa = tts!!.sampleRate()
            gerar("Lob.")  // a primeira fala é sempre mais lenta: não conta na medida
            val t = System.nanoTime()
            val a = gerar("Em 300 metros, vire à direita.")
            esforco = (System.nanoTime() - t) / 1e9 / (a.size.toDouble() / taxa).coerceAtLeast(0.1)
            // acima disso a instrução chegaria tarde demais: melhor a voz do Android
            estado = if (esforco > LIMITE_ESFORCO) Estado.LENTA else Estado.PRONTA
            if (estado == Estado.LENTA) { tts?.release(); tts = null }
            Log.i("LobVoz", "Cadu $estado, esforço %.2f".format(esforco))
        } catch (e: Throwable) {
            Log.w("LobVoz", "Cadu indisponível", e)
            estado = Estado.INDISPONIVEL
        }
    }

    private fun copiar(origem: String, destino: File) {
        val itens = app.assets.list(origem) ?: emptyArray()
        if (itens.isEmpty()) {
            destino.parentFile?.mkdirs()
            app.assets.open(origem).use { e -> destino.outputStream().use { e.copyTo(it) } }
        } else for (i in itens) copiar("$origem/$i", File(destino, i))
    }

    private fun gerar(texto: String): ShortArray {
        prontas[texto]?.let { return it }
        val t0 = System.nanoTime()
        val a = tts!!.generateWithConfig(texto, com.k2fsa.sherpa.onnx.GenerationConfig(silenceScale = 1.0f)).samples  // 1 = pausas naturais
        val out = ShortArray(a.size) { (a[it].coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort() }
        prontas[texto] = out
        Log.i("LobVoz", "Cadu gerou %.1f s em %d ms: %s".format(out.size.toDouble() / taxa, (System.nanoTime() - t0) / 1_000_000, texto))
        return out
    }

    /** Deixa a frase pronta antes da hora, para sair sem atraso. */
    fun preparar(texto: String) {
        if (estado != Estado.PRONTA) return
        val t = paraFalar(texto)
        fila.execute { try { gerar(t) } catch (_: Throwable) {} }
    }

    /**
     * Põe o texto na fila. Uma fala nunca corta a outra: espera a anterior terminar.
     * Se já houver outra do mesmo [grupo] esperando, a mais nova toma o lugar dela.
     */
    fun falar(texto: String, grupo: String, fim: () -> Unit) {
        val minha = ++seq
        val corteAgora = corte
        val pedido = System.currentTimeMillis()
        ultimaDoGrupo[grupo] = minha
        fun vale() = corteAgora == corte && ultimaDoGrupo[grupo] == minha && System.currentTimeMillis() - pedido < VALIDADE_MS
        val t = paraFalar(texto)
        fila.execute {
            val som = try { if (vale()) gerar(t) else null } catch (e: Throwable) { Log.w("LobVoz", "Cadu falhou", e); null }
            fala.execute {
                try {
                    if (som != null && som.isNotEmpty() && vale()) {
                        val espera = System.currentTimeMillis() - pedido
                        val inteira = tocar(som, corteAgora)
                        Log.i("LobVoz", "falou (espera $espera ms, ${if (inteira) "inteira" else "INTERROMPIDA"}): $t")
                    } else Log.i("LobVoz", "pulou: $t")
                } catch (e: Throwable) {
                    Log.w("LobVoz", "Cadu falhou ao tocar", e)
                } finally { fim() }
            }
        }
    }

    /** Toca até o fim. Devolve false se foi interrompida (voz desligada). */
    private fun tocar(fala: ShortArray, corteAgora: Int): Boolean {
        // um respiro antes e depois: muita multimídia engole o começo ao baixar a música e o fim ao soltar o som
        val antes = taxa * 15 / 100; val depois = taxa * 30 / 100
        val som = ShortArray(antes + fala.size + depois)
        fala.copyInto(som, antes)
        val at = AudioTrack(
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build(),
            AudioFormat.Builder().setSampleRate(taxa).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build(),
            som.size * 2, AudioTrack.MODE_STATIC, AudioManager.AUDIO_SESSION_ID_GENERATE)
        try {
            at.write(som, 0, som.size)
            synchronized(trava) {
                if (corteAgora != corte) return false
                tocando = at
                falando = true
                at.play()
            }
            // espera o som sair de verdade (posição real do aparelho), com um limite de segurança
            val ate = System.currentTimeMillis() + som.size * 1000L / taxa + 2000
            while (corteAgora == corte && at.playbackHeadPosition < som.size - 1 && System.currentTimeMillis() < ate) Thread.sleep(20)
            return corteAgora == corte
        } finally {
            synchronized(trava) { falando = false; if (tocando === at) tocando = null; at.release() }
        }
    }

    /** Cala na hora e esvazia a fila (quando a pessoa desliga a voz). */
    fun parar() {
        corte++
        synchronized(trava) { try { tocando?.pause() } catch (_: Exception) {} }
    }

    fun desligar() {
        parar()
        fila.execute { tts?.release(); tts = null; estado = Estado.INDISPONIVEL; fala.shutdown() }
        fila.shutdown()
    }

    companion object {
        const val LIMITE_ESFORCO = 0.8
        private const val VALIDADE_MS = 6000L  // uma instrução que esperou mais que isso já ficou velha

        /** Escreve por extenso o que a voz leria errado (siglas de rodovia, abreviações). */
        fun paraFalar(t: String): String = t
            .replace(Regex("(\\S)\\s*\\([^)]*\\)"), "$1")
            .replace(Regex("\\b([A-Z]{2,3})-(\\d{2,3})\\b")) { m -> soletrar(m.groupValues[1]) + " " + m.groupValues[2] }
            .replace(Regex("(\\d+)ª")) { m -> ordinais.getOrNull(m.groupValues[1].toInt() - 1) ?: m.value }
            .replace("km/h", "quilômetros por hora")
            .replace(Regex("\\bAv\\."), "Avenida").replace(Regex("\\bR\\. "), "Rua ")
            .replace(Regex("\\bDr\\."), "Doutor").replace(Regex("\\bProf\\."), "Professor")

        private val ordinais = listOf("primeira", "segunda", "terceira", "quarta", "quinta", "sexta", "sétima", "oitava", "nona", "décima")
        private val letras = mapOf('A' to "á", 'B' to "bê", 'C' to "cê", 'D' to "dê", 'E' to "é", 'F' to "éfe", 'G' to "gê",
            'H' to "agá", 'I' to "i", 'J' to "jóta", 'K' to "cá", 'L' to "éle", 'M' to "ême", 'N' to "êne", 'O' to "ó", 'P' to "pê",
            'Q' to "quê", 'R' to "érre", 'S' to "ésse", 'T' to "tê", 'U' to "u", 'V' to "vê", 'X' to "xis", 'Z' to "zê")
        private fun soletrar(s: String) = s.map { letras[it] ?: it.toString() }.joinToString(" ")
    }
}
