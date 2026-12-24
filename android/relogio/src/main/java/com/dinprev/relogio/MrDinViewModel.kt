package com.dinprev.relogio

import android.app.Application
import android.net.ConnectivityManager
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.UUID

sealed interface Tela {
    data class Conectar(val codigo: String?, val erro: Boolean = false) : Tela
    data class Inicio(val aguardando: Int = 0) : Tela
    data class Ouvindo(val parcial: String) : Tela
    data class Pensando(val texto: String) : Tela
    data class Forma(val pendente: Pendente) : Tela
    data class Lancado(val id: String, val itens: List<Linha>) : Tela
    data class Conta(val resposta: Resposta.Conta) : Tela
    /** [id] é do pedido e não muda ao tentar de novo. */
    data class Excluir(val compra: Compra, val id: String, val falhou: Boolean = false) : Tela
    data class Aviso(val texto: String, val frase: String? = null, val digitar: Boolean = false) : Tela
}

class MrDinViewModel(app: Application) : AndroidViewModel(app) {
    private val guarda = Guarda(app)
    private val api = Api(guarda.segredo)
    private var pareando: Job? = null

    var tela by mutableStateOf<Tela>(if (guarda.conectado) Tela.Inicio() else Tela.Conectar(null))
        private set

    var resumo by mutableStateOf(guarda.resumo)
        private set
    private var atualizando: Job? = null

    /** A última atualização não chegou: o que está na tela pode ser antigo. */
    var semRede by mutableStateOf(false)
        private set

    /** Página aberta no começo: 0 microfone, 1 crédito à vista, 2 parcelas. */
    var pagina by mutableIntStateOf(0)

    /** Altura da voz agora (0 a 1), para o botão reagir. */
    var volume by mutableFloatStateOf(0f)

    val conectado get() = guarda.conectado

    /** Chamado ao abrir e ao voltar para o app. */
    fun retomar() {
        if (!guarda.conectado) return parear()
        if (guarda.pagamentos().isNotEmpty()) PagamentoWorker.agendar(getApplication())
        if (guarda.fila().any { !it.esperaPessoa } && tela !is Tela.Pensando) EnvioWorker.agendar(getApplication())
        if (tela is Tela.Inicio) {
            inicio()
            atualizarResumo()
        }
    }

    /** Volta ao começo, mostrando antes o que ficou esperando uma resposta. */
    fun inicio() {
        if (!guarda.conectado) return parear()
        val fila = guarda.fila()
        val p = fila.firstOrNull { it.esperaPessoa }
        // Voltou de outra tela, ou a fila andou: os totais podem ter mudado.
        if (tela != Tela.Inicio(fila.size)) atualizarResumo()
        tela = when {
            p == null -> Tela.Inicio(fila.size)
            p.pedeForma -> Tela.Forma(p)
            else -> {
                guarda.tirar(p.id)
                Tela.Aviso(p.aviso.orEmpty(), p.texto)
            }
        }
    }

    private fun atualizarResumo() {
        atualizando?.cancel()
        atualizando = viewModelScope.launch {
            // Sem rede, ficam os últimos.
            val novo = try {
                val r = io { api.resumo() }
                semRede = false
                // Desconectado pelo celular: os números somem daqui e do mostrador na hora.
                if (r == null && !io { api.conectado() }) {
                    guarda.conectado = false
                    // Fora deste trabalho: parear() o cancela.
                    viewModelScope.launch { parear() }
                }
                r
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                semRede = true
                null
            } ?: return@launch
            resumo = novo
            guarda.resumo = novo
            Avisos.agendar(getApplication())
        }
    }

    fun parear() {
        if (pareando?.isActive == true) return
        // Pode conectar em outra conta: os totais desta não podem aparecer lá.
        atualizando?.cancel()
        resumo = null
        guarda.resumo = null
        Avisos.agendar(getApplication())
        tela = Tela.Conectar(null)
        pareando = viewModelScope.launch {
            try {
                val codigo = io { api.parear("${Build.MANUFACTURER} ${Build.MODEL}") }
                if (codigo != null) {
                    tela = Tela.Conectar(codigo)
                    // O código vale 10 min; para um pouco antes de vencer.
                    var falta = 190
                    while (!(runCatching { io { api.conectado() } }.getOrDefault(false))) {
                        if (falta-- == 0) throw IOException("código venceu")
                        delay(3_000)
                    }
                }
                guarda.conectado = true
                EnvioWorker.agendar(getApplication())
                inicio()
            } catch (_: IOException) {
                tela = Tela.Conectar(null, erro = true)
            }
        }
    }

    fun ouvindo(parcial: String) {
        if (parcial.isEmpty()) volume = 0f
        pagina = 0
        tela = Tela.Ouvindo(parcial)
    }

    fun parouDeOuvir() {
        if (tela is Tela.Ouvindo) inicio()
    }

    fun avisar(texto: String) {
        tela = Tela.Aviso(texto, digitar = true)
    }

    fun falou(texto: String?) {
        if (texto.isNullOrBlank()) return inicio()
        enviar(Pendente(UUID.randomUUID().toString(), texto.trim()))
    }

    fun escolheu(p: Pendente, forma: String) = enviar(p.copy(forma = forma, pedeForma = false))

    fun descartar(p: Pendente) {
        guarda.tirar(p.id)
        inicio()
    }

    private fun enviar(p: Pendente) {
        tela = Tela.Pensando(p.texto)
        viewModelScope.launch {
            // Guarda antes de mandar e deixa um reenvio marcado: se a pessoa sair
            // no meio, ele termina o serviço; se der certo aqui, acha a fila vazia.
            guarda.salvar(p)
            EnvioWorker.agendar(getApplication(), daquiSegundos = 60)
            try {
                if (!temRede()) throw IOException("sem rede")
                when (val r = io { api.falar(p.id, p.texto, p.forma) }) {
                    is Resposta.Lancado -> {
                        guarda.tirar(p.id)
                        tela = Tela.Lancado(p.id, r.itens)
                        // Já, e não ao voltar: a pessoa pode ir direto para o mostrador.
                        atualizarResumo()
                    }
                    is Resposta.PedeForma -> p.copy(pedeForma = true).let {
                        guarda.salvar(it)
                        tela = Tela.Forma(it)
                    }
                    is Resposta.Desconectado -> {
                        guarda.conectado = false
                        parear()
                    }
                    is Resposta.Conta -> {
                        guarda.tirar(p.id)
                        tela = Tela.Conta(r)
                    }
                    is Resposta.Mensagem -> {
                        guarda.tirar(p.id)
                        tela = Tela.Aviso(r.texto, p.texto)
                    }
                    is Resposta.Desfeito, is Resposta.Excluido, is Resposta.Pago -> inicio()
                }
            } catch (_: IOException) {
                EnvioWorker.agendar(getApplication())
                tela = Tela.Aviso("Sem conexão. Guardei e resolvo assim que a internet voltar.", p.texto)
            }
        }
    }

    fun desfazer(id: String) {
        tela = Tela.Pensando("Desfazendo…")
        viewModelScope.launch {
            tela = try {
                when (val r = io { api.desfazer(id) }.also { atualizarResumo() }) {
                    is Resposta.Desfeito -> Tela.Aviso("Lançamento desfeito.")
                    is Resposta.Mensagem -> Tela.Aviso(r.texto)
                    else -> Tela.Aviso("Relógio desconectado. Ajuste no celular.")
                }
            } catch (_: IOException) {
                Tela.Aviso("Sem conexão. Desfaça pelo celular.")
            }
        }
    }

    fun querExcluir(c: Compra) {
        tela = Tela.Excluir(c, UUID.randomUUID().toString())
    }

    fun excluir(t: Tela.Excluir) {
        tela = Tela.Pensando("Excluindo…")
        // Uma lista pedida antes da exclusão não pode chegar depois e trazer o gasto de volta.
        atualizando?.cancel()
        viewModelScope.launch {
            try {
                if (!temRede()) throw IOException("sem rede")
                when (val r = io { api.excluir(t.id, t.compra) }) {
                    is Resposta.Excluido -> {
                        // Some na hora; os totais chegam logo atrás.
                        resumo = resumo?.let { it.copy(compras = it.compras?.minus(t.compra), totalCompras = null) }
                        inicio()
                    }
                    is Resposta.Desconectado -> {
                        guarda.conectado = false
                        parear()
                    }
                    is Resposta.Mensagem -> tela = Tela.Aviso(r.texto)
                    else -> inicio()
                }
            } catch (_: IOException) {
                tela = t.copy(falhou = true)
            }
        }
    }

    /** Sem isto, o relógio desligado da rede passa vários segundos tentando. */
    private fun temRede() =
        getApplication<Application>().getSystemService(ConnectivityManager::class.java)?.activeNetwork != null

    private suspend fun <T> io(f: () -> T): T = withContext(Dispatchers.IO) { f() }
}
