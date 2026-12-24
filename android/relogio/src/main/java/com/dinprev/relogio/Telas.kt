package com.dinprev.relogio

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.CurvedTextStyle
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.foundation.pager.HorizontalPager
import androidx.wear.compose.foundation.pager.rememberPagerState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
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
            val forca = when (t) {
                is Tela.Inicio -> 1f
                is Tela.Ouvindo -> 0.6f
                else -> 0.4f
            }
            val naLista = t is Tela.Excluir || t is Tela.Inicio && vm.pagina > 0
            Fundo(vm.resumo?.divisao() ?: 0.5f, vm.resumo?.negativa == true, if (naLista) 0.6f else forca, naLista)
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

/** A hora direto sobre o fundo, sem a pastilha escura do sistema. */
@Composable
private fun Hora() = TimeText(backgroundColor = Color.Transparent) { hora ->
    curvedText(
        hora,
        style = CurvedTextStyle(fontSize = 14.sp, color = Color.White, fontWeight = FontWeight.SemiBold, fontFamily = Hanken),
    )
}

/** Coluna central que rola quando a letra está grande; as margens fogem da borda redonda. */
@Composable
private fun Pagina(conteudo: @Composable ColumnScope.() -> Unit) {
    val lado = LocalConfiguration.current.screenWidthDp
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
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

/** Informação pequena em cima, microfone grande embaixo, no centro. Abaixo da dobra vem o [extra]. */
@Composable
private fun PaginaMicrofone(
    descricao: String,
    onClick: () -> Unit,
    brilho: () -> Float,
    extra: (@Composable () -> Unit)? = null,
    topo: @Composable ColumnScope.() -> Unit,
) {
    val lado = LocalConfiguration.current.screenWidthDp
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.fillMaxWidth().height(lado.dp)) {
            // O texto vem depois para ficar por cima do brilho do botão.
            Microfone(
                descricao, onClick, brilho, (lado * 0.4f).dp,
                Modifier.align(Alignment.BottomCenter).padding(bottom = (lado * 0.09f).dp),
            )
            Column(
                Modifier.align(Alignment.TopCenter).fillMaxWidth(0.88f).padding(top = (lado * 0.18f).dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                content = topo,
            )
        }
        if (extra != null) {
            extra()
            Spacer(Modifier.height((lado * 0.2f).dp))
        }
    }
}

@Composable
private fun Inicio(resumo: Resumo?, aguardando: Int, onFalar: () -> Unit, onDigitar: () -> Unit) {
    val respiro = rememberInfiniteTransition(label = "brilho").animateFloat(
        0f, 0.6f, infiniteRepeatable(tween(1_800), RepeatMode.Reverse), label = "brilho",
    )
    PaginaMicrofone("Falar um gasto", onFalar, { respiro.value }, extra = { TextoBotao("Digitar", onDigitar) }) {
        Row(Modifier.fillMaxWidth()) {
            Total("Cartão", resumo?.cartao, Modifier.weight(1f))
            Total("Sobra", resumo?.sobra, Modifier.weight(1f))
        }
        if (aguardando > 0) Text("$aguardando na fila", style = MaterialTheme.typography.bodyExtraSmall, color = Nevoa)
    }
}

/** Um número dentro da sua metade do fundo. Os reais mandam; os centavos acompanham. */
@Composable
private fun Total(rotulo: String, valor: String?, modifier: Modifier) = Column(
    modifier.clearAndSetSemantics { contentDescription = "$rotulo: ${valor ?: "carregando"}" },
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    val numero = valor?.replace("R$", "")?.filterNot(Char::isWhitespace)?.replace("-", "−")
    val reais = numero?.substringBefore(',')
    Text(rotulo, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.86f))
    Text(
        buildAnnotatedString {
            append(reais ?: "…")
            if (numero != null) withStyle(SpanStyle(fontSize = 0.58.em, fontWeight = FontWeight.Medium)) {
                append("," + numero.substringAfter(','))
            }
        },
        // De mil para cima com sinal, ou de dez mil, encolhe para caber na metade.
        fontSize = (LocalConfiguration.current.screenWidthDp * if ((reais?.length ?: 0) > 5) 0.083f else 0.104f).sp,
        fontFamily = Hanken,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.02).em,
        color = Color.White,
        maxLines = 1,
        softWrap = false,
    )
}

/** O mesmo botão, no mesmo lugar, com o brilho seguindo a voz. Tocar encerra a frase. */
@Composable
private fun Ouvindo(parcial: String, volume: () -> Float, onTerminar: () -> Unit) {
    val voz = animateFloatAsState(volume(), label = "voz")
    PaginaMicrofone("Terminar de falar", onTerminar, { voz.value }) {
        Text("Ouvindo", style = MaterialTheme.typography.bodySmall, color = Nevoa)
        Text(
            parcial.ifEmpty { "Diga o valor, o que foi e como pagou" },
            Modifier.fillMaxWidth(0.92f),
            style = MaterialTheme.typography.titleSmall,
            color = if (parcial.isEmpty()) Nevoa else Color.White,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.StartEllipsis,
        )
    }
}

/** O principal leva o degradê da marca; o secundário é vidro sobre o fundo. */
@Composable
private fun Botao(texto: String, secundario: Boolean = false, cor: Color? = null, onClick: () -> Unit) {
    val fundo = if (cor != null) SolidColor(cor)
    else if (secundario) SolidColor(Color.White.copy(alpha = 0.16f))
    else Brush.linearGradient(listOf(Color(0xFF8E3BFF), Roxo, Color(0xFF3D7DFF)))
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp).background(fundo, CircleShape),
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent, contentColor = Color.White),
    ) {
        Text(texto, Modifier.fillMaxWidth(), textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold)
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
    // As mesmas cores do fundo: violeta é cartão, azul é o que sai da conta.
    Botao("Crédito", cor = Violeta) { vm.escolheu(p, "credito") }
    Botao("Débito/Pix", cor = Color(0xFF0B6BE0)) { vm.escolheu(p, "debito") }
    TextoBotao("Cancelar") { vm.descartar(p) }
}

@Composable
private fun Lancado(t: Tela.Lancado, vm: MrDinViewModel, onFalar: () -> Unit) = Pagina {
    val vibrar = LocalHapticFeedback.current
    LaunchedEffect(t.id) { vibrar.performHapticFeedback(HapticFeedbackType.Confirm) }
    Text("Lançado", style = MaterialTheme.typography.labelMedium, color = Ok)
    if (t.itens.size == 1) t.itens.first().let {
        Text(it.valor, fontFamily = Hanken, fontSize = 28.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.02).em, maxLines = 1)
        Text(it.nome, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, maxLines = 2)
        Fraco("em ${it.onde}")
    } else for (i in t.itens) {
        Text("${i.nome} ${i.valor}", style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
        Fraco("em ${i.onde}")
    }
    Botao("Desfazer", secundario = true) { vm.desfazer(t.id) }
    Botao("Lançar outro", onClick = onFalar)
}

@Composable
private fun Excluir(t: Tela.Excluir, vm: MrDinViewModel) = Pagina {
    Text(if (t.falhou) "Sem conexão" else "Excluir gasto?", style = MaterialTheme.typography.titleSmall)
    Text(t.compra.valor, fontFamily = Hanken, fontSize = 28.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.02).em, maxLines = 1)
    Fraco(t.compra.nome, 2)
    Botao(if (t.falhou) "Tentar de novo" else "Excluir", cor = Alerta) { vm.excluir(t) }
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
