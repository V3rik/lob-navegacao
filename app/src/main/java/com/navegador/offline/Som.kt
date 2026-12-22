package com.navegador.offline

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import java.util.Locale
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Voz (leitura das falas) e beeps dos alertas.
 * A voz é a neural "Cadu" (VozCadu). Enquanto ela carrega, ou se o aparelho for lento demais para ela,
 * quem fala é o leitor de texto do Android em português.
 */
class Som(ctx: Context, usarCadu: Boolean) : TextToSpeech.OnInitListener {
    var vozLigada = true
        set(v) { field = v; if (!v) { cadu?.parar(); if (vozPronta) tts.stop() } }
    /** Está falando agora? (os beeps esperam, para não atropelar a voz) */
    val falando get() = cadu?.falando == true || (vozPronta && tts.isSpeaking)
    var vozPronta = false
        private set

    private val handler = Handler(Looper.getMainLooper())
    private val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val tts = TextToSpeech(ctx.applicationContext, this)
    private val atributos = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()
    private val app = ctx.applicationContext
    var cadu: VozCadu? = if (usarCadu) VozCadu(app) else null
        private set
    private var falas = 0  // falas na fila da Cadu
    private val cache = HashMap<String, ShortArray>()

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) return
        val r = tts.setLanguage(Locale("pt", "BR"))
        vozPronta = r != TextToSpeech.LANG_MISSING_DATA && r != TextToSpeech.LANG_NOT_SUPPORTED
        tts.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        )
        tts.setSpeechRate(1.05f)
    }

    /** Liga ou desliga a voz Cadu (desligada, usa a voz do Android). */
    fun trocarVoz(usarCadu: Boolean) {
        if (usarCadu == (cadu != null)) return
        cadu?.desligar()
        cadu = if (usarCadu) VozCadu(app) else null
    }

    private fun caduFala() = cadu?.estado == VozCadu.Estado.PRONTA

    /** Fala sem cortar a anterior. Do mesmo [grupo], só a mais nova fica esperando. */
    fun falar(texto: String, grupo: String = "geral") {
        if (!vozLigada) return
        val c = if (caduFala()) cadu else null
        if (c == null && !vozPronta) return
        handler.removeCallbacksAndMessages("foco")
        @Suppress("DEPRECATION")
        am.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        if (c != null) {
            falas++
            c.falar(texto, grupo) { handler.post { if (--falas == 0) soltarFoco() } }
        } else {
            tts.speak(VozCadu.paraFalar(texto), TextToSpeech.QUEUE_ADD, Bundle(), "fala")
            soltarQuandoCalar()
        }
    }

    private fun soltarQuandoCalar() {
        handler.postAtTime({ if (tts.isSpeaking) soltarQuandoCalar() else soltarFoco() }, "foco",
            android.os.SystemClock.uptimeMillis() + 1200)
    }

    @Suppress("DEPRECATION")
    private fun soltarFoco() { am.abandonAudioFocus(null) }

    /** Avisa que essa frase deve ser falada logo (a Cadu já deixa pronta). */
    fun preparar(texto: String) { if (vozLigada && caduFala()) cadu?.preparar(texto) }

    /** Beep curto em [freq] Hz durante [ms] milissegundos. */
    fun beep(freq: Int, ms: Int) {
        if (!vozLigada) return
        val dados = cache.getOrPut("$freq/$ms") { gerar(freq, ms) }
        try {
            @Suppress("DEPRECATION")
            val t = AudioTrack(
                atributos,
                AudioFormat.Builder().setSampleRate(TAXA).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build(),
                dados.size * 2, AudioTrack.MODE_STATIC, AudioManager.AUDIO_SESSION_ID_GENERATE
            )
            t.write(dados, 0, dados.size)
            t.play()
            handler.postDelayed({ try { t.release() } catch (_: Exception) {} }, ms + 300L)
        } catch (_: Exception) {
        }
    }

    /** Dois tons (aviso de posto policial). */
    fun sinal() {
        beep(660, 180)
        handler.postDelayed({ beep(990, 220) }, 200)
    }

    /** Beep duplo e agudo (acima do limite perto do radar). */
    fun beepDuplo() {
        beep(1400, 90)
        handler.postDelayed({ beep(1400, 90) }, 110)
    }

    private fun gerar(freq: Int, ms: Int): ShortArray {
        val n = TAXA * ms / 1000
        val out = ShortArray(n)
        val ataque = TAXA / 100
        for (i in 0 until n) {
            val env = if (i < ataque) i / ataque.toDouble() else exp(-5.0 * (i - ataque) / (n - ataque))
            out[i] = (sin(2 * PI * freq * i / TAXA) * env * 0.55 * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    fun desligar() {
        handler.removeCallbacksAndMessages(null)
        cadu?.desligar()
        tts.stop()
        tts.shutdown()
    }

    companion object { const val TAXA = 44100 }
}
