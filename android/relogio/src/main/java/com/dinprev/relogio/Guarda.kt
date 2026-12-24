package com.dinprev.relogio

import android.content.Context
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom

/** Frase ainda não resolvida. [aviso] = o servidor respondeu algo que a pessoa precisa ver. */
data class Pendente(
    val id: String,
    val texto: String,
    val forma: String? = null,
    val pedeForma: Boolean = false,
    val aviso: String? = null,
) {
    val esperaPessoa get() = pedeForma || aviso != null
}

/** "Paguei" tocado num lembrete e ainda não confirmado pelo servidor. [conta] é a do [Lembrete]. */
data class Pagamento(val id: String, val conta: String)

/** O que fica no relógio: o segredo do aparelho, se está conectado e as filas. */
class Guarda(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("dinprev", Context.MODE_PRIVATE)

    val segredo: String
        get() = synchronized(trava) {
            prefs.getString("segredo", null) ?: run {
                val b = ByteArray(32).also { SecureRandom().nextBytes(it) }
                b.joinToString("") { "%02x".format(it) }.also { prefs.edit(commit = true) { putString("segredo", it) } }
            }
        }

    var conectado: Boolean
        get() = prefs.getBoolean("conectado", false)
        set(v) = prefs.edit { putBoolean("conectado", v) }

    /** Lembretes que já apareceram, para não repetir. */
    var avisados: Set<Int>
        get() = prefs.getStringSet("avisados", null).orEmpty().map(String::toInt).toSet()
        set(v) = prefs.edit { putStringSet("avisados", v.map(Int::toString).toSet()) }

    /** Mostradores que usam nossos números agora. */
    var mostradores: Set<Int>
        get() = prefs.getStringSet("mostradores", null).orEmpty().map(String::toInt).toSet()
        set(v) = prefs.edit { putStringSet("mostradores", v.map(Int::toString).toSet()) }

    /** A permissão de notificar só é pedida uma vez. */
    var pediuAvisos: Boolean
        get() = prefs.getBoolean("pediuAvisos", false)
        set(v) = prefs.edit { putBoolean("pediuAvisos", v) }

    /** Os últimos totais vistos: aparecem na hora, enquanto os novos chegam. */
    var resumo: Resumo?
        get() = prefs.getString("resumo", null)?.let(Resumo::ler)
        set(r) = prefs.edit { putString("resumo", r?.bruto) }

    /** Os que valem agora: sem os de contas que a pessoa acabou de marcar como pagas. */
    val lembretes: List<Lembrete>
        get() {
            if (!conectado) return emptyList()
            val pagas = pagamentos().map { it.conta }
            return resumo?.lembretes.orEmpty().filter { it.conta == null || it.conta !in pagas }
        }

    fun pagamentos(): List<Pagamento> = synchronized(trava) {
        val a = JSONArray(prefs.getString("pagamentos", "[]"))
        List(a.length()) { a.getJSONObject(it).run { Pagamento(getString("id"), getString("conta")) } }
    }

    /** Um por conta: tocar no aviso da véspera e no do dia paga uma vez só. */
    fun pagar(p: Pagamento) = synchronized(trava) {
        if (pagamentos().none { it.conta == p.conta }) gravarPagamentos(pagamentos() + p)
    }

    fun tirarPagamento(id: String) = synchronized(trava) { gravarPagamentos(pagamentos().filter { it.id != id }) }

    private fun gravarPagamentos(l: List<Pagamento>) {
        val a = JSONArray()
        for (p in l) a.put(JSONObject().put("id", p.id).put("conta", p.conta))
        prefs.edit(commit = true) { putString("pagamentos", a.toString()) }
    }

    fun fila(): List<Pendente> = synchronized(trava) {
        val a = JSONArray(prefs.getString("fila", "[]"))
        List(a.length()) {
            val o = a.getJSONObject(it)
            Pendente(
                o.getString("id"), o.getString("texto"),
                o.optString("forma").ifEmpty { null }, o.optBoolean("pedeForma"),
                o.optString("aviso").ifEmpty { null },
            )
        }
    }

    /** Inclui, ou troca a que tem o mesmo id sem mudar a ordem. */
    fun salvar(p: Pendente) = synchronized(trava) {
        val f = fila()
        gravar(if (f.any { it.id == p.id }) f.map { if (it.id == p.id) p else it } else f + p)
    }

    fun tirar(id: String) = synchronized(trava) { gravar(fila().filter { it.id != id }) }

    private fun gravar(f: List<Pendente>) {
        val a = JSONArray()
        for (p in f) a.put(
            JSONObject().put("id", p.id).put("texto", p.texto).put("forma", p.forma ?: "")
                .put("pedeForma", p.pedeForma).put("aviso", p.aviso ?: "")
        )
        prefs.edit(commit = true) { putString("fila", a.toString()) }
    }

    private companion object {
        val trava = Any()
    }
}
