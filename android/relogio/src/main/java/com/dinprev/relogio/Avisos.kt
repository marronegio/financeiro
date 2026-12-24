package com.dinprev.relogio

import android.Manifest.permission.POST_NOTIFICATIONS
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.wear.phone.interactions.notifications.BridgingConfig
import androidx.wear.phone.interactions.notifications.BridgingManager
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.io.IOException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

/**
 * Lembrete de despesa fixa. [dia] em 'AAAA-MM-DD'; o aviso sai às [Avisos.HORA] do relógio.
 * [conta] volta igual ao servidor para marcar como paga; null = guardado por uma versão antiga.
 */
data class Lembrete(val id: Int, val dia: String, val titulo: String, val texto: String, val conta: String?)

/**
 * Os mesmos lembretes do celular, avisados pelo próprio relógio: funcionam com o
 * celular longe. O servidor diz quais são; aqui só se marca a hora e se mostra.
 */
object Avisos {
    const val HORA = 9
    private const val ATE = 21 // recuperar um aviso perdido, sim; acordar alguém, não
    private const val CANAL = "vencimentos"

    fun permitidos(context: Context) = Build.VERSION.SDK_INT < 33 ||
        context.checkSelfPermission(POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED

    /** Põe em dia o que vive fora do app: mostrador e próximo aviso. Chamar sempre que o resumo mudar. */
    fun agendar(context: Context) {
        val guarda = Guarda(context)
        FonteDoMostrador.atualizar(context)
        val lembretes = guarda.lembretes
        // Conta paga (aqui ou no celular), dia que passou ou relógio desconectado: o aviso sai da tela.
        val (valem, venceram) = guarda.avisados.partition { id -> lembretes.any { it.id == id } }
        if (venceram.isNotEmpty()) {
            for (id in venceram) NotificationManagerCompat.from(context).cancel(id)
            guarda.avisados = valem.toSet()
        }
        val alarmes = context.getSystemService(AlarmManager::class.java)
        val tocar = PendingIntent.getBroadcast(
            context, 0, Intent(context, AvisosReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val agora = LocalDateTime.now()
        val proximo = lembretes.map { LocalDate.parse(it.dia).atTime(HORA, 0) }.filter { it > agora }.minOrNull()
        if (proximo == null) alarmes.cancel(tocar)
        else alarmes.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP, proximo.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), tocar,
        )

        // De tempos em tempos busca a lista: a conta pode ter sido criada ou paga no celular.
        // Com os números no mostrador, mais vezes: ali a pessoa olha sem abrir o app.
        val trabalhos = WorkManager.getInstance(context)
        if (guarda.conectado) trabalhos.enqueueUniquePeriodicWork(
            "avisos", ExistingPeriodicWorkPolicy.UPDATE,
            PeriodicWorkRequestBuilder<AvisosWorker>(if (guarda.mostradores.isEmpty()) 6 else 1, TimeUnit.HOURS)
                .setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED)).build(),
        ) else trabalhos.cancelUniqueWork("avisos")

        // O sistema copia para cá as notificações do celular. Com o relógio avisando
        // sozinho, a cópia viria em dobro; sem permissão aqui, ela é a que resta.
        runCatching {
            BridgingManager.fromContext(context).setConfig(
                BridgingConfig.Builder(context, !(guarda.conectado && permitidos(context))).build()
            )
        }.onFailure { Log.w("DinPrev", "cópia das notificações do celular", it) }
    }

    /** Traz a lista nova. Bloqueante. IOException = sem rede, fica a guardada. */
    fun buscar(context: Context) {
        val guarda = Guarda(context)
        if (!guarda.conectado) return
        val api = Api(guarda.segredo)
        val novo = api.resumo()
        if (novo != null) guarda.resumo = novo
        // Desconectado pelo celular: este relógio não mostra mais nada da conta.
        else if (!api.conectado()) {
            guarda.conectado = false
            guarda.resumo = null
        }
    }

    /** Mostra os de hoje que ainda não saíram e marca o próximo. */
    @SuppressLint("MissingPermission") // conferida em permitidos()
    fun mostrar(context: Context) {
        val guarda = Guarda(context)
        val agora = LocalDateTime.now()
        if (permitidos(context) && agora.hour in HORA until ATE) {
            val hoje = agora.toLocalDate().toString()
            val novos = guarda.lembretes.filter { it.dia == hoje && it.id !in guarda.avisados }
            if (novos.isNotEmpty()) {
                for (l in novos) notificar(context, l.id, l.titulo, l.texto, l.conta)
                guarda.avisados += novos.map { it.id }
            }
        }
        agendar(context)
    }

    /** Com [conta], o aviso leva o botão "Paguei". */
    @SuppressLint("MissingPermission")
    fun notificar(context: Context, id: Int, titulo: String, texto: String, conta: String? = null) {
        if (!permitidos(context)) return
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CANAL, "Vencimentos", NotificationManager.IMPORTANCE_HIGH)
        )
        val abrir = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val aviso = NotificationCompat.Builder(context, CANAL)
            .setSmallIcon(R.drawable.ic_aviso)
            .setColor(0xFF635BFF.toInt())
            .setContentTitle(titulo)
            .setContentText(texto)
            .setStyle(NotificationCompat.BigTextStyle().bigText(texto))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(abrir)
            .setAutoCancel(true)
        if (conta != null) aviso.addAction(
            R.drawable.ic_pago, "Paguei",
            PendingIntent.getBroadcast(
                context, id, Intent(context, PagueiReceiver::class.java).putExtra(PagueiReceiver.CONTA, conta),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ),
        )
        NotificationManagerCompat.from(context).notify(id, aviso.build())
    }
}

/** Deu a hora, ou o relógio ligou, atualizou o app ou mudou de fuso. */
class AvisosReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext // o deste receptor não pode falar com serviços
        val fim = goAsync()
        Thread {
            try {
                // Confere antes se a conta já foi paga; sem resposta logo, vale o guardado.
                val busca = FutureTask { Avisos.buscar(app) }
                Thread(busca).start()
                runCatching { busca.get(7, TimeUnit.SECONDS) }
                Avisos.mostrar(app)
            } finally {
                fim.finish()
            }
        }.start()
    }
}

class AvisosWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result = try {
        Avisos.buscar(applicationContext)
        Avisos.mostrar(applicationContext)
        Result.success()
    } catch (_: IOException) {
        Result.retry()
    }
}
