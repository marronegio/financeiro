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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonColors
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButton
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TextButton
import kotlinx.coroutines.delay

private val Roxo = Color(0xFF635BFF) // a cor da marca (styles.css)
private val RoxoClaro = Color(0xFF8B7BFF)
private val Vermelho = Color(0xFFFF8A80)
private val Verde = Color(0xFF4ADE9F)
private val Cores = ColorScheme(primary = Roxo, onPrimary = Color.White)

@Composable
fun MrDinApp(
    vm: MrDinViewModel,
    onFalar: () -> Unit,
    onTerminar: () -> Unit,
    onCancelar: () -> Unit,
    onDigitar: () -> Unit,
) {
    MaterialTheme(colorScheme = Cores) {
        AppScaffold {
            val t = vm.tela
            // Copiando o código ou esperando a resposta: a tela não pode apagar.
            val view = LocalView.current
            SideEffect { view.keepScreenOn = t is Tela.Conectar && t.codigo != null || t is Tela.Pensando || t is Tela.Ouvindo }
            BackHandler(enabled = t is Tela.Lancado || t is Tela.Aviso) { vm.inicio() }
            BackHandler(enabled = t is Tela.Ouvindo, onBack = onCancelar)
            when (t) {
                is Tela.Conectar -> Conectar(t, vm::parear)
                is Tela.Inicio -> {
                    Inicio(vm.resumo, t.aguardando, onFalar, onDigitar)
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
                is Tela.Aviso -> Aviso(t, vm::inicio, onFalar, onDigitar)
            }
        }
    }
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
            Column(
                Modifier.align(Alignment.TopCenter).fillMaxWidth(0.8f).padding(top = (lado * 0.15f).dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                content = topo,
            )
            Microfone(
                descricao, onClick, brilho, (lado * 0.4f).dp,
                Modifier.align(Alignment.BottomCenter).padding(bottom = (lado * 0.09f).dp),
            )
        }
        if (extra != null) {
            extra()
            Spacer(Modifier.height((lado * 0.2f).dp))
        }
    }
}

/** O botão da marca: disco em degradê com um brilho roxo que cresce de 0 a 1. */
@Composable
private fun Microfone(descricao: String, onClick: () -> Unit, brilho: () -> Float, tamanho: Dp, modifier: Modifier) =
    IconButton(
        onClick = onClick,
        modifier = modifier
            .size(tamanho)
            .drawBehind {
                val b = brilho()
                val raio = size.minDimension / 2 * (1.35f + 0.3f * b)
                drawCircle(
                    Brush.radialGradient(
                        0.5f to RoxoClaro.copy(alpha = 0.55f + 0.35f * b),
                        1f to Color.Transparent,
                        radius = raio,
                    ),
                    raio,
                )
            }
            .background(Brush.verticalGradient(listOf(RoxoClaro, Roxo)), CircleShape),
        colors = IconButtonDefaults.iconButtonColors(contentColor = Color.White),
    ) {
        Icon(painterResource(R.drawable.ic_mic), descricao, Modifier.size(tamanho * 0.48f))
    }

@Composable
private fun Inicio(resumo: Resumo?, aguardando: Int, onFalar: () -> Unit, onDigitar: () -> Unit) {
    val respiro = rememberInfiniteTransition(label = "brilho").animateFloat(
        0f, 0.6f, infiniteRepeatable(tween(1_800), RepeatMode.Reverse), label = "brilho",
    )
    PaginaMicrofone("Falar um gasto", onFalar, { respiro.value }, extra = { TextoBotao("Digitar", onDigitar) }) {
        Total("Cartão", resumo?.cartao)
        Total("Sobra", resumo?.sobra, if (resumo?.negativa == true) Vermelho else Verde)
        if (aguardando > 0) Text(
            "$aguardando na fila",
            style = MaterialTheme.typography.bodyExtraSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun Total(rotulo: String, valor: String?, cor: Color = Color.White) = Row(
    horizontalArrangement = Arrangement.spacedBy(6.dp),
) {
    Text(
        rotulo,
        Modifier.alignByBaseline(),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(valor ?: "…", Modifier.alignByBaseline(), style = MaterialTheme.typography.titleSmall, color = cor, maxLines = 1)
}

/** O mesmo botão, no mesmo lugar, com o brilho seguindo a voz. Tocar encerra a frase. */
@Composable
private fun Ouvindo(parcial: String, volume: () -> Float, onTerminar: () -> Unit) {
    val voz = animateFloatAsState(volume(), label = "voz")
    PaginaMicrofone("Terminar de falar", onTerminar, { voz.value }) {
        Text("Ouvindo…", style = MaterialTheme.typography.bodySmall, color = Verde)
        Text(
            parcial.ifEmpty { "Diga o valor, o que foi e como pagou" },
            style = MaterialTheme.typography.bodySmall,
            color = if (parcial.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else Color.White,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.StartEllipsis,
        )
    }
}

@Composable
private fun Botao(
    texto: String,
    cores: ButtonColors = ButtonDefaults.buttonColors(),
    onClick: () -> Unit,
) = Button(onClick = onClick, modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp), colors = cores) {
    Text(texto, Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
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
    Botao("Crédito") { vm.escolheu(p, "credito") }
    Botao("Débito/Pix") { vm.escolheu(p, "debito") }
    TextoBotao("Cancelar") { vm.descartar(p) }
}

@Composable
private fun Lancado(t: Tela.Lancado, vm: MrDinViewModel, onFalar: () -> Unit) = Pagina {
    val vibrar = LocalHapticFeedback.current
    LaunchedEffect(t.id) { vibrar.performHapticFeedback(HapticFeedbackType.Confirm) }
    Text("✓ Lançado", style = MaterialTheme.typography.labelMedium, color = Verde)
    for (i in t.itens) {
        Text(i.nome, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, maxLines = 2)
        Text("${i.valor} · ${i.onde}", style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
    }
    Botao("Desfazer", ButtonDefaults.filledTonalButtonColors()) { vm.desfazer(t.id) }
    Botao("Lançar outro", onClick = onFalar)
}

@Composable
private fun Aviso(t: Tela.Aviso, ok: () -> Unit, onFalar: () -> Unit, onDigitar: () -> Unit) = Pagina {
    t.frase?.let { Fraco("“$it”", 2) }
    Text(t.texto, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
    Botao("Falar", onClick = onFalar)
    if (t.digitar) Botao("Digitar", ButtonDefaults.filledTonalButtonColors(), onDigitar)
    TextoBotao("Voltar", ok)
}
