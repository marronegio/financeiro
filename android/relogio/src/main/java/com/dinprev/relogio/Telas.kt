package com.dinprev.relogio

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.CurvedTextStyle
import androidx.wear.compose.foundation.curvedComposable
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.foundation.pager.HorizontalPager
import androidx.wear.compose.foundation.pager.rememberPagerState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.HorizontalPagerScaffold
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TextButton
import androidx.wear.compose.material3.TimeText
import androidx.wear.compose.material3.curvedText
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private const val MAX_ITENS = 20

@Composable
fun MrDinApp(
    vm: MrDinViewModel,
    onFalar: () -> Unit,
    onTerminar: () -> Unit,
    onCancelar: () -> Unit,
    onDigitar: () -> Unit,
    onHaLembretes: () -> Unit,
) {
    Tema {
        AppScaffold(timeText = { Hora() }) {
            val t = vm.tela
            FundoDoApp()
            // Aqui fora para a lista voltar no mesmo ponto depois de excluir.
            val compras = rememberScalingLazyListState(initialCenterItemIndex = 0)
            val parcelas = rememberScalingLazyListState(initialCenterItemIndex = 0)
            // Copiando o código ou esperando a resposta: a tela não pode apagar.
            val view = LocalView.current
            SideEffect { view.keepScreenOn = t is Tela.Conectar && t.codigo != null || t is Tela.Pensando || t is Tela.Ouvindo }
            BackHandler(enabled = t is Tela.Lancado || t is Tela.Aviso || t is Tela.Conta || t is Tela.Excluir) { vm.inicio() }
            BackHandler(enabled = t is Tela.Ouvindo, onBack = onCancelar)
            when (t) {
                is Tela.Conectar -> Conectar(t, vm::parear)
                is Tela.Inicio -> {
                    val haLembretes = vm.resumo?.lembretes?.isNotEmpty() == true
                    LaunchedEffect(haLembretes) { if (haLembretes) onHaLembretes() }
                    val paginas = rememberPagerState(vm.pagina) { 3 }
                    LaunchedEffect(paginas.currentPage) { vm.pagina = paginas.currentPage }
                    // As bolinhas ficam sempre à vista: são o único sinal de que há mais ao lado.
                    HorizontalPagerScaffold(paginas, pageIndicatorAnimationSpec = null) {
                        HorizontalPager(paginas) {
                            when (it) {
                                0 -> Inicio(vm.resumo, t.aguardando, onFalar, onDigitar)
                                1 -> Compras(vm.resumo, vm.semRede, compras, vm::querExcluir)
                                else -> Parcelas(vm.resumo, vm.semRede, parcelas)
                            }
                        }
                    }
                    // A fila esvazia por fora (EnvioWorker): acompanha enquanto houver algo.
                    if (t.aguardando > 0) LaunchedEffect(Unit) {
                        while (true) {
                            delay(2_000)
                            vm.inicio()
                        }
                    }
                }
                is Tela.Ouvindo -> Ouvindo(t.parcial, { vm.volume }, onTerminar)
                is Tela.Pensando -> Pensando(t.texto)
                is Tela.Forma -> Forma(t.pendente, vm)
                is Tela.Lancado -> Lancado(t, vm, onFalar)
                is Tela.Excluir -> Excluir(t, vm)
                is Tela.Conta -> Conta(t.resposta, vm::inicio, onFalar)
                is Tela.Aviso -> Aviso(t, vm::inicio, onFalar, onDigitar)
            }
        }
    }
}

/** Logo e hora no alto, como a barra do app. */
@Composable
private fun Hora() = TimeText(backgroundColor = Color.Transparent) { hora ->
    curvedComposable { Image(painterResource(R.drawable.logo), null, Modifier.padding(end = 5.dp).size(16.dp)) }
    curvedText(
        hora,
        style = CurvedTextStyle(fontSize = 14.sp, color = Tinta, fontWeight = FontWeight.SemiBold, fontFamily = Hanken),
    )
}

/** Coluna central que rola quando a letra está grande; as margens fogem da borda redonda. */
@Composable
private fun Pagina(conteudo: @Composable ColumnScope.() -> Unit) {
    val lado = LocalConfiguration.current.screenWidthDp
    Box(Modifier.fillMaxSize().bordasSuaves(baixo = false), contentAlignment = Alignment.Center) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = (lado * 0.1f).dp, vertical = (lado * 0.13f).dp),
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = conteudo,
        )
    }
}

@Composable
private fun Fraco(texto: String, linhas: Int = 4) = Text(
    texto,
    Modifier.fillMaxWidth(0.84f), // no alto do relógio redondo a linha é mais curta
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    textAlign = TextAlign.Center,
    maxLines = linhas,
)

@Composable
private fun Conectar(t: Tela.Conectar, tentar: () -> Unit) = Pagina {
    when {
        t.erro -> {
            Text("Não conectou", style = MaterialTheme.typography.titleMedium)
            Fraco("Confira a internet do relógio e gere outro código.")
            Botao("Tentar de novo", onClick = tentar)
        }
        t.codigo == null -> CircularProgressIndicator()
        else -> {
            Fraco("No DinPrev, abra Configurações → Relógio e digite")
            Text(
                "${t.codigo.take(3)} ${t.codigo.drop(3)}",
                style = MaterialTheme.typography.displayMedium,
                maxLines = 1,
            )
            Fraco("Vale por 10 minutos")
        }
    }
}

/** Conteúdo em cima, microfone embaixo, no centro. Se a letra for grande, rola. O [extra] vem abaixo da dobra. */
@Composable
private fun PaginaMicrofone(
    descricao: String,
    onClick: () -> Unit,
    volume: () -> Float,
    atras: @Composable () -> Unit = {},
    extra: (@Composable () -> Unit)? = null,
    topo: @Composable ColumnScope.() -> Unit,
) {
    val lado = LocalConfiguration.current.screenWidthDp
    Column(
        Modifier.fillMaxSize().bordasSuaves(baixo = false).verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(contentAlignment = Alignment.TopCenter) {
        Box(Modifier.size(lado.dp)) { atras() }
        Column(
            Modifier.fillMaxWidth().heightIn(min = lado.dp).padding(top = (lado * 0.17f).dp, bottom = (lado * 0.09f).dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                Modifier.fillMaxWidth(0.75f).padding(bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                content = topo,
            )
            Microfone(descricao, onClick, volume, (lado * 0.24f).dp.coerceAtLeast(48.dp), Modifier)
        }
        }
        if (extra != null) {
            extra()
            Spacer(Modifier.height((lado * 0.2f).dp))
        }
    }
}

/** As cores da "Resumo da fatura" do app. */
private fun corDaParte(id: String) = when (id) {
    "vista" -> Credito
    "parcelas" -> Debito
    "assinaturas" -> Assinatura
    "futuras" -> Debito.copy(alpha = 0.55f)
    else -> Verde
}

/** Os números soltos no centro e, na borda, um arco para cada um. Abaixo da dobra, a conta aberta. */
@Composable
private fun Inicio(resumo: Resumo?, aguardando: Int, onFalar: () -> Unit, onDigitar: () -> Unit) {
    val lado = LocalConfiguration.current.screenWidthDp
    val partes = resumo?.partes.orEmpty()
    PaginaMicrofone(
        "Falar com o Mr. Din", onFalar, { 0f },
        atras = {
            Arcos(
                esquerda = partes.map { it.fracao to corDaParte(it.id) },
                direita = listOf((resumo?.sobraFracao ?: 0f) to Verde),
                textoEsquerda = when {
                    partes.isEmpty() -> ""
                    resumo?.limitePct != null -> "${resumo.limitePct}% do limite"
                    else -> "Fatura"
                },
                textoDireita = when {
                    partes.isEmpty() -> ""
                    resumo?.negativa == true -> "Sem sobra"
                    else -> "${((resumo?.sobraFracao ?: 0f) * 100).roundToInt()}% da renda"
                },
                alertaDireita = resumo?.negativa == true,
                alertaEsquerda = (resumo?.limitePct ?: 0) > 100,
            )
        },
        extra = {
            Column(Modifier.fillMaxWidth(0.76f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                for (p in partes) if (p.fracao > 0f || p.id == "abates") LinhaDaConta(corDaParte(p.id), p.nome, p.valor)
                resumo?.limiteLivre?.let { LinhaDaConta(null, "Limite livre", it) }
            }
            TextoBotao("Digitar", onDigitar)
        },
    ) {
        Titulo("Sobra", Modifier.padding(top = (lado * 0.03f).dp), tamanho = letraDaTela(0.046f))
        Valor(
            resumo?.sobra ?: "…", letraDaTela(0.117f), Modifier.widthIn(max = (lado * 0.56f).dp),
            if (resumo?.negativa == true) Vermelho else Verde, destaque = true,
        )
        Titulo("Cartão", Modifier.padding(top = (lado * 0.02f).dp), tamanho = letraDaTela(0.046f))
        Valor(resumo?.cartao ?: "…", letraDaTela(0.084f), Modifier.widthIn(max = (lado * 0.56f).dp), destaque = true)
        if (aguardando > 0) Text("$aguardando na fila", style = MaterialTheme.typography.bodyExtraSmall, color = Suave)
    }
}

@Composable
private fun LinhaDaConta(cor: Color?, nome: String, valor: String) = Row(verticalAlignment = Alignment.CenterVertically) {
    if (cor != null) Ponto(cor)
    Text(
        nome, Modifier.padding(start = if (cor != null) 6.dp else 0.dp, end = 6.dp),
        style = MaterialTheme.typography.bodySmall, color = Suave, maxLines = 1,
    )
    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { Valor(valor, 13.sp) }
}

/** O mesmo botão, no mesmo lugar, com o halo seguindo a voz. Tocar encerra a frase. */
@Composable
private fun Ouvindo(parcial: String, volume: () -> Float, onTerminar: () -> Unit) {
    val voz = animateFloatAsState(volume(), label = "voz")
    PaginaMicrofone("Terminar de falar", onTerminar, { 0.15f + 0.85f * voz.value }) {
        Titulo("Ouvindo", cor = RoxoClaro)
        Text(
            parcial.ifEmpty { "Diga um gasto ou faça uma pergunta" },
            Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.titleSmall,
            color = if (parcial.isEmpty()) Suave else Tinta,
            textAlign = TextAlign.Center,
            maxLines = 3,
            overflow = TextOverflow.StartEllipsis,
        )
    }
}

/** Botão só de texto, com altura de toque confortável. */
@Composable
private fun TextoBotao(texto: String, onClick: () -> Unit) =
    TextButton(onClick = onClick, modifier = Modifier.fillMaxWidth(0.7f)) { Text(texto) }

@Composable
private fun Pensando(texto: String) = Pagina {
    CircularProgressIndicator()
    Fraco(texto, 3)
}

@Composable
private fun Forma(p: Pendente, vm: MrDinViewModel) = Pagina {
    Fraco("“${p.texto}”", 2)
    Text("Como pagou?", style = MaterialTheme.typography.titleMedium)
    // As cores do crédito e do débito nas legendas do app.
    Botao("Crédito", secundario = true, ponto = Credito) { vm.escolheu(p, "credito") }
    Botao("Débito/Pix", secundario = true, ponto = Debito) { vm.escolheu(p, "debito") }
    TextoBotao("Cancelar") { vm.descartar(p) }
}

@Composable
private fun Lancado(t: Tela.Lancado, vm: MrDinViewModel, onFalar: () -> Unit) = Pagina {
    val vibrar = LocalHapticFeedback.current
    LaunchedEffect(t.id) { vibrar.performHapticFeedback(HapticFeedbackType.Confirm) }
    Titulo("Lançado", cor = Verde)
    for (i in t.itens) Column(Modifier.fillMaxWidth().cartao().padding(horizontal = 14.dp, vertical = 8.dp)) {
        Text(i.nome, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Valor(i.valor, if (t.itens.size == 1) 24.sp else 16.sp, Modifier.fillMaxWidth(), destaque = t.itens.size == 1)
        Text("em ${i.onde}", style = MaterialTheme.typography.bodySmall, color = Suave)
    }
    Botao("Desfazer", secundario = true) { vm.desfazer(t.id) }
    Botao("Lançar outro", onClick = onFalar)
}

/** A soma em destaque e, embaixo, o que entrou nela: a pessoa confere sem abrir o celular. */
@Composable
private fun Conta(r: Resposta.Conta, ok: () -> Unit, onFalar: () -> Unit) = Pagina {
    Titulo(r.titulo, Modifier.fillMaxWidth(0.8f).wrapContentWidth())
    Valor(r.valor, 30.sp, destaque = true)
    Column(
        Modifier.fillMaxWidth().cartao().padding(horizontal = 14.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        for ((nome, valor) in r.itens.take(MAX_ITENS)) Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                nome, Modifier.weight(1f).padding(end = 8.dp),
                style = MaterialTheme.typography.bodySmall, color = Suave, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Valor(valor, 13.sp)
        }
        val resto = r.itens.size - MAX_ITENS
        if (resto > 0) Text("e mais $resto", style = MaterialTheme.typography.bodySmall, color = Suave)
    }
    Botao("Falar", onClick = onFalar)
    TextoBotao("Voltar", ok)
}

@Composable
private fun Excluir(t: Tela.Excluir, vm: MrDinViewModel) = Pagina {
    Text(if (t.falhou) "Sem conexão" else "Excluir gasto?", style = MaterialTheme.typography.titleSmall)
    Column(Modifier.fillMaxWidth().cartao().padding(horizontal = 14.dp, vertical = 8.dp)) {
        Text(t.compra.nome, style = MaterialTheme.typography.bodySmall, color = Suave, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Valor(t.compra.valor, 22.sp, Modifier.fillMaxWidth(), destaque = true)
    }
    Botao(if (t.falhou) "Tentar de novo" else "Excluir", cor = Perigo) { vm.excluir(t) }
    TextoBotao("Cancelar", vm::inicio)
}

@Composable
private fun Aviso(t: Tela.Aviso, ok: () -> Unit, onFalar: () -> Unit, onDigitar: () -> Unit) = Pagina {
    t.frase?.let { Fraco("“$it”", 2) }
    Text(t.texto, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
    Botao("Falar", onClick = onFalar)
    if (t.digitar) Botao("Digitar", secundario = true, onClick = onDigitar)
    TextoBotao("Voltar", ok)
}
