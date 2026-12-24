package com.dinprev.relogio

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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
                    Inicio(t.aguardando, onFalar, onDigitar)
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
                is Tela.Aviso -> Aviso(t, vm::inicio, onFalar)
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

@Composable
private fun Inicio(aguardando: Int, onFalar: () -> Unit, onDigitar: () -> Unit) = Pagina {
    Fraco("O que gastou?")
    Microfone("Falar um gasto", onFalar)
    TextoBotao("Digitar", onDigitar)
    if (aguardando > 0) {
        Fraco("$aguardando na fila")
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

@Composable
private fun Microfone(descricao: String, onClick: () -> Unit, modifier: Modifier = Modifier) = IconButton(
    onClick = onClick,
    modifier = modifier.size(76.dp),
    colors = IconButtonDefaults.filledIconButtonColors(),
) {
    Icon(painterResource(R.drawable.ic_mic), descricao, Modifier.size(38.dp))
}

/** O mesmo botão, no mesmo lugar, com um halo que cresce com a voz. Tocar encerra a frase. */
@Composable
private fun Ouvindo(parcial: String, volume: () -> Float, onTerminar: () -> Unit) = Pagina {
    val halo by animateFloatAsState(volume(), label = "halo")
    Text("Ouvindo…", Modifier.padding(bottom = 6.dp), style = MaterialTheme.typography.bodySmall, color = Verde)
    Microfone(
        "Terminar de falar",
        onTerminar,
        Modifier.drawBehind { drawCircle(Roxo.copy(alpha = 0.4f), size.minDimension / 2 * (1.05f + 0.15f * halo)) },
    )
    Text(
        parcial.ifEmpty { "Diga o valor, o que foi e como pagou" },
        style = MaterialTheme.typography.bodySmall,
        color = if (parcial.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else Color.White,
        textAlign = TextAlign.Center,
        minLines = 2, // o botão não pula quando as palavras chegam
        maxLines = 3,
        overflow = TextOverflow.StartEllipsis,
        modifier = Modifier.padding(top = 8.dp),
    )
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
private fun Aviso(t: Tela.Aviso, ok: () -> Unit, onFalar: () -> Unit) = Pagina {
    t.frase?.let { Fraco("“$it”", 2) }
    Text(t.texto, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
    Botao("Falar", onClick = onFalar)
    TextoBotao("Voltar", ok)
}
