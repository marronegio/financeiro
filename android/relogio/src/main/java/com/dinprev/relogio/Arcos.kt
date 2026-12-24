package com.dinprev.relogio

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.wear.compose.foundation.AnchorType
import androidx.wear.compose.foundation.CurvedDirection
import androidx.wear.compose.foundation.CurvedLayout
import androidx.wear.compose.foundation.CurvedTextStyle
import androidx.wear.compose.material3.curvedText

// Ângulos do Canvas: 0 é 3 horas, sentido horário. Em cima fica a hora; embaixo, o microfone.
private const val BASE = 128f
private const val GIRO = 106f

/**
 * Duas barras de progresso coladas na borda, enchendo de baixo para cima. A da
 * esquerda aceita vários pedaços, em (fração, cor), que se somam até 1.
 */
@Composable
fun Arcos(
    esquerda: List<Pair<Float, Color>>,
    direita: List<Pair<Float, Color>>,
    textoEsquerda: String,
    textoDireita: String,
    alertaEsquerda: Boolean,
    alertaDireita: Boolean,
) {
    val lado = LocalConfiguration.current.screenWidthDp
    val grossura = (lado * 0.036f).dp
    val margem = (lado * 0.022f).dp
    // Enche uma vez, quando os números chegam.
    val cheio = remember { Animatable(0f) }
    val temDados = esquerda.isNotEmpty()
    LaunchedEffect(temDados) { if (temDados) cheio.animateTo(1f, tween(800, easing = FastOutSlowInEasing)) }

    Canvas(Modifier.fillMaxSize().padding(margem + grossura / 2)) {
        arco(BASE, GIRO, esquerda, cheio.value, grossura.toPx())
        arco(180f - BASE, -GIRO, direita, cheio.value, grossura.toPx())
    }

    val estilo = CurvedTextStyle(fontFamily = Mono, fontWeight = FontWeight.SemiBold, fontSize = letraDaTela(0.046f), letterSpacing = 0.04.em)
    val dentro = Modifier.fillMaxSize().padding(margem + grossura + (lado * 0.014f).dp)
    CurvedLayout(dentro, anchor = 180f, anchorType = AnchorType.Center, angularDirection = CurvedDirection.Angular.Normal) {
        curvedText(textoEsquerda, style = estilo, color = if (alertaEsquerda) Vermelho else Suave)
    }
    CurvedLayout(dentro, anchor = 0f, anchorType = AnchorType.Center, angularDirection = CurvedDirection.Angular.Normal) {
        curvedText(textoDireita, style = estilo, color = if (alertaDireita) Vermelho else Suave)
    }
}

private fun DrawScope.arco(inicio: Float, giro: Float, pedacos: List<Pair<Float, Color>>, cheio: Float, grossura: Float) {
    fun traco(de: Float, ate: Float, cor: Color, ponta: StrokeCap) = drawArc(
        cor, inicio + giro * de, giro * (ate - de), useCenter = false,
        topLeft = Offset.Zero, size = Size(size.width, size.height), style = Stroke(grossura, cap = ponta),
    )
    traco(0f, 1f, Fio, StrokeCap.Round)
    val visiveis = pedacos.filter { it.first > 0f }
    if (visiveis.isEmpty()) return
    val total = visiveis.sumOf { it.first.toDouble() }.toFloat().coerceAtMost(1f) * cheio
    // De trás para a frente, cada um da base até onde termina: a ponta redonda de
    // um cobre o começo do seguinte e não sobra fresta.
    var fim = total
    for ((fracao, cor) in visiveis.asReversed()) {
        // Um fundo opaco evita que uma cor transparente deixe ver o que está atrás.
        if (cor.alpha < 1f) traco(0f, fim, Fundo, StrokeCap.Round)
        traco(0f, fim, cor, StrokeCap.Round)
        fim -= fracao * cheio
    }
}
