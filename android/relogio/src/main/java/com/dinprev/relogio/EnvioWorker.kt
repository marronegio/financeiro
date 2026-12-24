package com.dinprev.relogio

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Manda as frases guardadas quando a internet volta. O id de cada uma impede duplicar. */
class EnvioWorker(context: Context, params: WorkerParameters) : Worker(context, params) {

    override fun doWork(): Result {
        val guarda = Guarda(applicationContext)
        val api = Api(guarda.segredo)
        var lancou = false
        for (p in guarda.fila().filterNot { it.esperaPessoa }) {
            try {
                when (val r = api.falar(p.id, p.texto, p.forma)) {
                    is Resposta.PedeForma -> guarda.salvar(p.copy(pedeForma = true))
                    is Resposta.Mensagem -> guarda.salvar(p.copy(aviso = r.texto))
                    is Resposta.Conta -> guarda.salvar(p.copy(aviso = r.texto))
                    // Fica na fila: volta a andar quando reconectar.
                    is Resposta.Desconectado -> {
                        guarda.conectado = false
                        return Result.success()
                    }
                    else -> {
                        guarda.tirar(p.id)
                        lancou = true
                    }
                }
            } catch (_: IOException) {
                return Result.retry()
            }
        }
        // Os totais mudaram: o mostrador não pode ficar com os de antes.
        if (lancou) runCatching { Avisos.buscar(applicationContext) }.onSuccess { Avisos.agendar(applicationContext) }
        return Result.success()
    }

    companion object {
        /** Um envio por vez: agendar de novo troca o que estava marcado. */
        fun agendar(context: Context, daquiSegundos: Long = 0) {
            val pedido = OneTimeWorkRequestBuilder<EnvioWorker>()
                .setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED))
                .setInitialDelay(daquiSegundos, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork("envio", ExistingWorkPolicy.REPLACE, pedido)
        }
    }
}
