package com.dinprev.relogio

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

data class Linha(val nome: String, val valor: String, val onde: String)

/** Os totais da tela inicial, já escritos em reais. */
data class Resumo(val cartao: String, val sobra: String, val negativa: Boolean)

/** O que o servidor respondeu a um pedido. Falha de rede não entra aqui: é IOException. */
sealed interface Resposta {
    data class Lancado(val itens: List<Linha>) : Resposta
    data object PedeForma : Resposta
    data object Desfeito : Resposta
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
        if (it.has("cartao")) Resumo(it.getString("cartao"), it.getString("sobra"), it.optBoolean("negativa")) else null
    }

    fun falar(id: String, texto: String, forma: String?): Resposta =
        ler(pedir("falar", "id" to id, "texto" to texto, "forma" to forma))

    fun desfazer(id: String): Resposta = ler(pedir("desfazer", "id" to id))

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
            "desfeito" -> Resposta.Desfeito
            else -> Resposta.Mensagem(
                corpo.optString("texto").ifEmpty { corpo.optString("message") }
                    .ifEmpty { "Algo deu errado. Tente de novo." }
            )
        }
    }

    private fun pedir(acao: String, vararg campos: Pair<String, String?>): Pair<Int, JSONObject> {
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
