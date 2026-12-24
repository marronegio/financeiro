package com.dinprev.relogio

import android.app.Activity
import android.app.RemoteInput
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.activity.viewModels
import androidx.wear.input.RemoteInputIntentHelper

class MainActivity : ComponentActivity() {
    private val vm by viewModels<MrDinViewModel>()

    private val voz = registerForActivityResult(StartActivityForResult()) { r ->
        val frases = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
        vm.falou(if (r.resultCode == Activity.RESULT_OK) frases?.firstOrNull() else null)
    }

    // Entrada de texto do sistema (voz ou teclado): reserva para relógio sem
    // reconhecimento de voz, e para quem está num lugar barulhento.
    private val texto = registerForActivityResult(StartActivityForResult()) { r ->
        vm.falou(r.data?.let(RemoteInput::getResultsFromIntent)?.getCharSequence(CAMPO)?.toString())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MrDinApp(vm, onFalar = ::ouvir, onDigitar = ::digitar) }
        if (savedInstanceState == null) abrirPeloAtalho(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        abrirPeloAtalho(intent)
    }

    override fun onResume() {
        super.onResume()
        vm.retomar()
    }

    /** O tile manda `falar=true`: já abre ouvindo. */
    private fun abrirPeloAtalho(intent: Intent) {
        if (intent.getBooleanExtra(EXTRA_FALAR, false) && vm.conectado) ouvir()
    }

    private fun ouvir() {
        val pedido = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "O que você gastou?")
        try {
            voz.launch(pedido)
        } catch (_: ActivityNotFoundException) {
            digitar()
        }
    }

    private fun digitar() {
        val pedido = RemoteInputIntentHelper.createActionRemoteInputIntent()
        RemoteInputIntentHelper.putRemoteInputsExtra(
            pedido, listOf(RemoteInput.Builder(CAMPO).setLabel("O que você gastou?").build())
        )
        try {
            texto.launch(pedido)
        } catch (_: ActivityNotFoundException) {
            vm.falou(null)
        }
    }

    companion object {
        const val EXTRA_FALAR = "falar"
        private const val CAMPO = "frase"
    }
}
