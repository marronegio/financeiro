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

/** O que fica no relógio: o segredo do aparelho, se está conectado e a fila. */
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

    /** Os últimos totais vistos: aparecem na hora, enquanto os novos chegam. */
    var resumo: Resumo?
        get() = prefs.getString("resumo", null)?.let(::JSONObject)
            ?.let { Resumo(it.getString("cartao"), it.getString("sobra"), it.getBoolean("negativa")) }
        set(r) = prefs.edit {
            putString("resumo", r?.let {
                JSONObject().put("cartao", it.cartao).put("sobra", it.sobra).put("negativa", it.negativa).toString()
            })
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
