package com.dinprev.relogio

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import org.json.JSONObject
import java.io.IOException
import java.util.UUID

/** O botão "Paguei" do lembrete. Guarda o toque antes de tudo: vale mesmo sem internet. */
class PagueiReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val conta = intent.getStringExtra(CONTA) ?: return
        val app = context.applicationContext
        Guarda(app).pagar(Pagamento(UUID.randomUUID().toString(), conta))
        Avisos.agendar(app) // tira da tela os avisos desta conta
        PagamentoWorker.agendar(app)
        Toast.makeText(app, "Marcada como paga", Toast.LENGTH_SHORT).show()
    }

    companion object {
        const val CONTA = "conta"
    }
}

/** Leva ao servidor as contas marcadas, assim que houver internet. */
class PagamentoWorker(context: Context, params: WorkerParameters) : Worker(context, params) {

    override fun doWork(): Result {
        val guarda = Guarda(applicationContext)
        val api = Api(guarda.segredo)
        try {
            for (p in guarda.pagamentos()) {
                val erro = when (val r = api.pagar(p)) {
                    is Resposta.Pago -> null
                    is Resposta.Mensagem -> r.texto
                    else -> "O relógio foi desconectado. Marque no celular."
                }
                // A lista nova vem antes de esquecer o toque; senão o aviso voltaria.
                Avisos.buscar(applicationContext)
                guarda.tirarPagamento(p.id)
                if (erro != null) {
                    val nome = JSONObject(p.conta).optString("nome").trim().ifEmpty { "Conta" }
                    Avisos.notificar(applicationContext, p.id.hashCode(), "Não marquei: $nome", erro)
                }
            }
        } catch (_: IOException) {
            return Result.retry()
        }
        Avisos.agendar(applicationContext)
        return Result.success()
    }

    companion object {
        fun agendar(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                "pagamentos", ExistingWorkPolicy.REPLACE, // o novo leva todos os que faltam
                OneTimeWorkRequestBuilder<PagamentoWorker>()
                    .setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED)).build(),
            )
        }
    }
}
