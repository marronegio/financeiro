package com.dinprev.relogio

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.LongTextComplicationData
import androidx.wear.watchface.complications.data.MonochromaticImage
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.RangedValueComplicationData
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService

/** O que aparece no mostrador: [curto] cabe em 7 letras, [cheio] vai de 0 a 1. */
data class NoMostrador(val titulo: String, val curto: String, val longo: String, val cheio: Float)

/**
 * "R$ 1.234,56" em até 7 letras, sem os centavos: 918, 1.234, 12,3mil, 1,2 mi.
 * Trunca em vez de arredondar, para nunca mostrar mais do que a pessoa tem.
 */
fun curto(reais: String): String {
    val sinal = if (reais.contains('-')) "−" else ""
    val n = reais.substringBefore(',').filter(Char::isDigit).toLongOrNull() ?: return "—"
    // Da forma mais precisa para a mais curta: vale a primeira que cabe.
    fun partes(por: Long, nome: String): String {
        val inteiro = n / por
        val decimo = n % por / (por / 10)
        return listOf("$inteiro,$decimo $nome", "$inteiro,$decimo$nome", "$inteiro $nome", "$inteiro$nome")
            .drop(if (decimo == 0L) 2 else 0).first { (sinal + it).length <= 7 || it == "$inteiro$nome" }
    }
    return sinal + when {
        n < 1_000 -> "$n"
        n < 10_000 -> "${n / 1000}.${"%03d".format(n % 1000)}"
        n < 1_000_000 -> partes(1_000, "mil")
        else -> partes(1_000_000, "mi")
    }
}

/** Usa o que já está guardado no relógio; quem busca é o app e o [AvisosWorker]. */
abstract class FonteDoMostrador(private val icone: Int) : SuspendingComplicationDataSourceService() {
    abstract fun ler(r: Resumo): NoMostrador
    abstract val exemplo: NoMostrador

    override fun onComplicationActivated(complicationInstanceId: Int, type: ComplicationType) {
        Guarda(this).run { mostradores = mostradores + complicationInstanceId }
        Avisos.agendar(applicationContext)
    }

    override fun onComplicationDeactivated(complicationInstanceId: Int) {
        Guarda(this).run { mostradores = mostradores - complicationInstanceId }
        Avisos.agendar(applicationContext)
    }

    override fun getPreviewData(type: ComplicationType) = montar(type, exemplo)

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        val guarda = Guarda(this)
        val r = guarda.resumo.takeIf { guarda.conectado }
        return montar(request.complicationType, r?.let(::ler) ?: NoMostrador("DinPrev", "—", "Abra para conectar", 0f))
    }

    private fun montar(tipo: ComplicationType, d: NoMostrador): ComplicationData? {
        fun t(s: String) = PlainComplicationText.Builder(s).build()
        val abrir = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val imagem = MonochromaticImage.Builder(Icon.createWithResource(this, icone)).build()
        val descricao = t("${d.titulo}: ${d.longo}")
        // Nos espaços pequenos, só ícone e número: com o título junto, transborda.
        return when (tipo) {
            ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(t(d.curto), descricao)
                .setMonochromaticImage(imagem).setTapAction(abrir).build()
            ComplicationType.RANGED_VALUE -> RangedValueComplicationData.Builder(d.cheio * 100, 0f, 100f, descricao)
                .setText(t(d.curto)).setMonochromaticImage(imagem).setTapAction(abrir).build()
            ComplicationType.LONG_TEXT -> LongTextComplicationData.Builder(t(d.longo), descricao)
                .setTitle(t(d.titulo)).setMonochromaticImage(imagem).setTapAction(abrir).build()
            else -> null
        }
    }

    companion object {
        /** Os números mudaram: pede ao mostrador para ler de novo. */
        fun atualizar(context: Context) {
            for (fonte in listOf(FonteSobra::class.java, FonteLimite::class.java))
                ComplicationDataSourceUpdateRequester.create(context, ComponentName(context, fonte)).requestUpdateAll()
        }
    }
}

class FonteSobra : FonteDoMostrador(R.drawable.ic_sobra) {
    override fun ler(r: Resumo) = NoMostrador("Sobra", curto(r.sobra), r.sobra, r.sobraFracao)
    override val exemplo = NoMostrador("Sobra", "850", "R$ 850,00", 0.3f)
}

/** Sem limite informado no app, mostra a fatura, que é o que se sabe do cartão. */
class FonteLimite : FonteDoMostrador(R.drawable.ic_cartao) {
    override fun ler(r: Resumo) = r.limitePct?.let {
        NoMostrador("Limite", "$it%", "$it% usado", (it / 100f).coerceIn(0f, 1f))
    } ?: NoMostrador("Cartão", curto(r.cartao), r.cartao, 0f)
    override val exemplo = NoMostrador("Limite", "45%", "45% usado", 0.45f)
}
