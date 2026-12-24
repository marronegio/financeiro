package com.dinprev.relogio

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * Ouve pelo reconhecedor do relógio sem abrir a tela dele: quem mostra que está
 * ouvindo é o nosso botão. Usar só na thread principal.
 */
class Ouvidor(private val context: Context, private val saida: Saida) {

    interface Saida {
        fun pronto()
        fun parcial(texto: String)
        fun volume(nivel: Float) // 0 a 1
        fun ouviu(texto: String)
        fun naoOuviu(erro: Int)
    }

    private var atual: SpeechRecognizer? = null

    fun disponivel() = SpeechRecognizer.isRecognitionAvailable(context)

    fun comecar() {
        cancelar()
        val r = SpeechRecognizer.createSpeechRecognizer(context)
        atual = r
        r.setRecognitionListener(Escuta(r))
        r.startListening(
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                // Uma pausa para lembrar do valor não encerra a frase.
                .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1_800L)
        )
    }

    /** Para de gravar e entrega o que já ouviu. */
    fun terminar() {
        atual?.stopListening()
    }

    /** Joga fora. O destroy também solta o microfone. */
    fun cancelar() {
        atual?.destroy()
        atual = null
    }

    private inner class Escuta(private val dono: SpeechRecognizer) : RecognitionListener {
        private var ultimo = ""

        // Um retorno atrasado de uma escuta já cancelada não pode lançar nada.
        private inline fun seAtual(f: () -> Unit) {
            if (atual === dono) f()
        }

        private fun frase(b: Bundle?) =
            b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty().trim()

        override fun onReadyForSpeech(params: Bundle?) = seAtual { saida.pronto() }

        override fun onRmsChanged(db: Float) = seAtual { saida.volume(((db + 2) / 12).coerceIn(0f, 1f)) }

        override fun onPartialResults(b: Bundle?) = seAtual {
            val t = frase(b)
            if (t.isNotEmpty()) {
                ultimo = t
                saida.parcial(t)
            }
        }

        override fun onResults(b: Bundle?) = seAtual {
            val t = frase(b).ifEmpty { ultimo }
            cancelar()
            if (t.isEmpty()) saida.naoOuviu(SpeechRecognizer.ERROR_NO_MATCH) else saida.ouviu(t)
        }

        override fun onError(erro: Int) = seAtual {
            cancelar()
            saida.naoOuviu(erro)
        }

        override fun onBeginningOfSpeech() = Unit
        override fun onEndOfSpeech() = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEvent(tipo: Int, params: Bundle?) = Unit
    }
}
