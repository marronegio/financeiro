package com.dinprev.relogio

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

data class Linha(val nome: String, val valor: String, val onde: String)

/** Uma compra do crédito à vista. [item] é a linha do app, que volta igual para excluir. */
data class Compra(val nome: String, val valor: String, val item: String)

/** [pago] vai de 0 a 1. */
data class Parcela(val nome: String, val valor: String, val parcela: String, val pago: Float)

/** Um pedaço do arco do cartão. [fracao] (0 a 1) é sobre o limite, ou sobre a fatura se não há limite. */
data class Parte(val id: String, val nome: String, val valor: String, val fracao: Float)

/** O que as telas mostram, já escrito em reais. Listas null = guardado por uma versão antiga. */
data class Resumo(
    val cartao: String,
    val sobra: String,
    val negativa: Boolean,
    val totalCompras: String?,
    val compras: List<Compra>?,
    val totalParcelas: String?,
    val parcelas: List<Parcela>?,
    /** Sobra sobre a renda do mês, de 0 a 1. */
    val sobraFracao: Float,
    val partes: List<Parte>,
    /** Quanto do limite está ocupado, em %. null = a pessoa não informou o limite. */
    val limitePct: Int?,
    val limiteLivre: String?,
    val lembretes: List<Lembrete>,
    /** A resposta como veio, para guardar no relógio. */
    val bruto: String,
) {
    companion object {
        fun ler(texto: String): Resumo {
            val o = JSONObject(texto)
            fun <T> lista(nome: String, f: (JSONObject) -> T) =
                o.optJSONArray(nome)?.let { a -> List(a.length()) { f(a.getJSONObject(it)) } }
            return Resumo(
                o.getString("cartao"), o.getString("sobra"), o.optBoolean("negativa"),
                o.optString("totalCompras").ifEmpty { null },
                lista("compras") { Compra(it.getString("nome"), it.getString("valor"), it.getJSONObject("item").toString()) },
                o.optString("totalParcelas").ifEmpty { null },
                lista("parcelas") { Parcela(it.getString("nome"), it.getString("valor"), it.getString("parcela"), it.optInt("pct") / 100f) },
                o.optDouble("sobraFracao", 0.0).toFloat(),
                lista("partes") {
                    Parte(it.getString("id"), it.getString("nome"), it.getString("valor"), it.getDouble("fracao").toFloat())
                }.orEmpty(),
                if (o.isNull("limitePct")) null else o.getInt("limitePct"),
                if (o.isNull("limiteLivre")) null else o.getString("limiteLivre"),
                lista("avisos") {
                    Lembrete(
                        it.getInt("id"), it.getString("dia"), it.getString("titulo"), it.getString("texto"),
                        it.optJSONObject("conta")?.toString(),
                    )
                }.orEmpty(),
                texto,
            )
        }
    }
}

/** O que o servidor respondeu a um pedido. Falha de rede não entra aqui: é IOException. */
sealed interface Resposta {
    data class Lancado(val itens: List<Linha>) : Resposta
    data object PedeForma : Resposta
    /** Resposta a "quanto gastei com...". [texto] diz o mesmo numa linha. */
    data class Conta(val titulo: String, val valor: String, val itens: List<Pair<String, String>>, val texto: String) : Resposta
    data object Desfeito : Resposta
    data object Excluido : Resposta
    data object Pago : Resposta
    data class Mensagem(val texto: String) : Resposta
    data object Desconectado : Resposta
}

/** Cliente da função `relogio`. Bloqueante: chamar fora da thread principal. */
class Api(private val segredo: String) {

    /** Código de 6 dígitos, ou null se este relógio já está conectado. */
    fun parear(nome: String): String? =
        pedir("parear", "nome" to nome).second.optString("codigo").ifEmpty { null }

    fun conectado(): Boolean = pedir("situacao").second.optBoolean("conectado")

    /** null = o servidor não tem o que mostrar agora. */
    fun resumo(): Resumo? = pedir("resumo").second.let {
        if (it.has("cartao")) Resumo.ler(it.toString()) else null
    }

    fun falar(id: String, texto: String, forma: String?): Resposta =
        ler(pedir("falar", "id" to id, "texto" to texto, "forma" to forma))

    fun desfazer(id: String): Resposta = ler(pedir("desfazer", "id" to id))

    /** Repetir com o mesmo [id] é seguro: o servidor exclui uma vez só. */
    fun excluir(id: String, c: Compra): Resposta = ler(pedir("excluir", "id" to id, "item" to JSONObject(c.item)))

    /** Repetir com o mesmo id é seguro, como em [excluir]. */
    fun pagar(p: Pagamento): Resposta = ler(pedir("pagar", "id" to p.id, "conta" to JSONObject(p.conta)))

    private fun ler(r: Pair<Int, JSONObject>): Resposta {
        val (status, corpo) = r
        if (status == 401) return Resposta.Desconectado
        return when (corpo.optString("tipo")) {
            "lancado" -> {
                val a = corpo.getJSONArray("itens")
                Resposta.Lancado(List(a.length()) {
                    val o = a.getJSONObject(it)
                    Linha(o.getString("nome"), o.getString("valor"), o.getString("onde"))
                })
            }
            "forma" -> Resposta.PedeForma
            "conta" -> {
                val a = corpo.getJSONArray("itens")
                Resposta.Conta(
                    corpo.getString("titulo"), corpo.getString("valor"),
                    List(a.length()) { a.getJSONObject(it).run { getString("nome") to getString("valor") } },
                    corpo.getString("texto"),
                )
            }
            "desfeito" -> Resposta.Desfeito
            "excluido" -> Resposta.Excluido
            "pago" -> Resposta.Pago
            else -> Resposta.Mensagem(
                corpo.optString("texto").ifEmpty { corpo.optString("message") }
                    .ifEmpty { "Algo deu errado. Tente de novo." }
            )
        }
    }

    private fun pedir(acao: String, vararg campos: Pair<String, Any?>): Pair<Int, JSONObject> {
        val corpo = JSONObject().put("acao", acao)
        for ((k, v) in campos) if (v != null) corpo.put(k, v)
        val c = URL(BuildConfig.FUNCAO_URL).openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.connectTimeout = 10_000
            c.readTimeout = 35_000
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty("x-relogio", segredo)
            c.outputStream.use { it.write(corpo.toString().toByteArray()) }
            val status = c.responseCode
            // 5xx é passageiro, como estar sem rede: quem chama guarda e tenta depois.
            if (status >= 500) throw IOException("HTTP $status")
            val fluxo = if (status >= 400) c.errorStream else c.inputStream
            val texto = fluxo?.bufferedReader()?.use { it.readText() }.orEmpty()
            return status to runCatching { JSONObject(texto) }.getOrDefault(JSONObject())
        } finally {
            c.disconnect()
        }
    }
}
