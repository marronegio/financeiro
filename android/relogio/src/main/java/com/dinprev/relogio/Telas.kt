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

@Composable
fun MrDinApp(
    vm: MrDinViewModel,
    onFalar: () -> Unit,
    onTerminar: () -> Unit,
    onCancelar: () -> Unit,
    onDigitar: () -> Unit,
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
            BackHandler(enabled = t is Tela.Lancado || t is Tela.Aviso || t is Tela.Excluir) { vm.inicio() }
            BackHandler(enabled = t is Tela.Ouvindo, onBack = onCancelar)
            when (t) {
                is Tela.Conectar -> Conectar(t, vm::parear)
                is Tela.Inicio -> {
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
    extra: (@Composable () -> Unit)? = null,
    topo: @Composable ColumnScope.() -> Unit,
) {
    val lado = LocalConfiguration.current.screenWidthDp
    Column(
        Modifier.fillMaxSize().bordasSuaves(baixo = false).verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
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
        if (extra != null) {
            extra()
            Spacer(Modifier.height((lado * 0.2f).dp))
        }
    }
}

/** O cartão "Resultado do mês" do app: a sobra em destaque e a fatura na linha de baixo. */
@Composable
private fun Inicio(resumo: Resumo?, aguardando: Int, onFalar: () -> Unit, onDigitar: () -> Unit) =
    PaginaMicrofone("Falar um gasto", onFalar, { 0f }, extra = { TextoBotao("Digitar", onDigitar) }) {
        Column(Modifier.fillMaxWidth().cartao().padding(horizontal = 13.dp, vertical = 9.dp)) {
            Titulo("Sobra disponível")
            Valor(
                resumo?.sobra ?: "…", 28.sp, Modifier.fillMaxWidth(),
                if (resumo?.negativa == true) Vermelho else Verde, destaque = true,
            )
            Box(Modifier.padding(vertical = 6.dp).fillMaxWidth().height(1.dp).background(Fio))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Ponto(Credito)
                Text("Cartão", Modifier.padding(start = 6.dp, end = 8.dp), style = MaterialTheme.typography.bodySmall, color = Suave)
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { Valor(resumo?.cartao ?: "…", 14.sp) }
            }
        }
        if (aguardando > 0) Text("$aguardando na fila", style = MaterialTheme.typography.bodyExtraSmall, color = Suave)
    }

/** O mesmo botão, no mesmo lugar, com o halo seguindo a voz. Tocar encerra a frase. */
@Composable
private fun Ouvindo(parcial: String, volume: () -> Float, onTerminar: () -> Unit) {
    val voz = animateFloatAsState(volume(), label = "voz")
    PaginaMicrofone("Terminar de falar", onTerminar, { 0.15f + 0.85f * voz.value }) {
        Titulo("Ouvindo", cor = RoxoClaro)
        Text(
            parcial.ifEmpty { "Diga o valor, o que foi e como pagou" },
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
