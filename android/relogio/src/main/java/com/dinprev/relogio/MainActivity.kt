package com.dinprev.relogio

import android.Manifest.permission.POST_NOTIFICATIONS
import android.Manifest.permission.RECORD_AUDIO
import android.app.RemoteInput
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.SpeechRecognizer
import android.util.Log
import android.view.HapticFeedbackConstants
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.activity.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withResumed
import androidx.wear.input.RemoteInputIntentHelper
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val vm by viewModels<MrDinViewModel>()

    private val ouvidor by lazy { Ouvidor(this, saida) }

    private val saida = object : Ouvidor.Saida {
        override fun pronto() = vibrar()
        override fun parcial(texto: String) = vm.ouvindo(texto)
        override fun volume(nivel: Float) {
            vm.volume = nivel
        }
        override fun ouviu(texto: String) = vm.falou(texto)
        override fun naoOuviu(erro: Int) = when (erro) {
            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                vm.avisar("Não ouvi nada. Toque em Falar e tente de novo.")
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                vm.avisar("Sem conexão para ouvir. Tente de novo ou use Digitar.")
            else -> {
                Log.w("DinPrev", "reconhecimento de voz: erro $erro")
                vm.avisar("Não consegui ouvir agora. Tente de novo ou use Digitar.")
            }
        }
    }

    private val permissao = registerForActivityResult(RequestPermission()) { deu ->
        if (deu) escutar() else vm.avisar("Permita o microfone para o DinPrev nas configurações do relógio, ou use Digitar.")
    }

    private val permissaoAvisos = registerForActivityResult(RequestPermission()) { Avisos.agendar(this) }

    /** Só pede quando há conta para lembrar: aí a pergunta faz sentido. */
    private fun pedirAvisos() {
        val guarda = Guarda(this)
        if (Build.VERSION.SDK_INT < 33 || Avisos.permitidos(this) || guarda.pediuAvisos) return
        guarda.pediuAvisos = true
        permissaoAvisos.launch(POST_NOTIFICATIONS)
    }

    // Entrada de texto do sistema: o "Digitar", e a reserva para relógio sem
    // reconhecimento de voz.
    private val texto = registerForActivityResult(StartActivityForResult()) { r ->
        vm.falou(r.data?.let(RemoteInput::getResultsFromIntent)?.getCharSequence(CAMPO)?.toString())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MrDinApp(vm, ::ouvir, ouvidor::terminar, ::calar, ::digitar, ::pedirAvisos) }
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

    // Saiu da tela (ou baixou o pulso até ela apagar): solta o microfone.
    override fun onStop() {
        super.onStop()
        calar()
    }

    private fun calar() {
        ouvidor.cancelar()
        vm.parouDeOuvir()
    }

    /** O tile manda `falar=true`: já abre ouvindo. */
    private fun abrirPeloAtalho(intent: Intent) {
        if (intent.getBooleanExtra(EXTRA_FALAR, false) && vm.conectado) ouvir()
    }

    private fun ouvir() = when {
        !ouvidor.disponivel() -> digitar()
        checkSelfPermission(RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED -> escutar()
        else -> permissao.launch(RECORD_AUDIO)
    }

    /** O microfone só é liberado com o app na frente, e o atalho chega antes disso. */
    private fun escutar() {
        lifecycleScope.launch {
            lifecycle.withResumed {
                vm.ouvindo("")
                ouvidor.comecar()
            }
        }
    }

    private fun vibrar() {
        window.decorView.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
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
