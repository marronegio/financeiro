package com.dinprev.relogio

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButton
import androidx.wear.compose.material3.IconButtonDefaults

/** Quanto do que a pessoa tem está no cartão (0 a 1). Meio a meio quando não há números. */
fun Resumo.divisao(): Float {
    fun centavos(s: String) = s.filter(Char::isDigit).toLongOrNull() ?: 0L
    val c = if (cartao.contains('-')) 0L else centavos(cartao)
    val s = if (negativa) 0L else centavos(sobra)
    return if (c + s == 0L) 0.5f else c.toFloat() / (c + s)
}

/**
 * O fundo é o logo virado paisagem: a luz violeta é o cartão, a azul é a sobra, e
 * o corte na diagonal entre elas anda conforme a proporção dos dois.
 * [forca] 1 na tela inicial; menor nas outras, para o texto mandar.
 * [soCartao] nas listas, que são do cartão: o violeta toma a tela inteira.
 */
@Composable
fun Fundo(divisao: Float, negativa: Boolean, forca: Float, soCartao: Boolean) {
    // Abre no meio e desliza até o lugar: é o único movimento de entrada.
    var alvo by remember { mutableStateOf(0.5f) }
    LaunchedEffect(divisao) { alvo = divisao }
    val d by animateFloatAsState(alvo, tween(900, easing = FastOutSlowInEasing), label = "divisao")
    val f by animateFloatAsState(forca, tween(450), label = "forca")
    val aberto by animateFloatAsState(if (soCartao) 1f else 0f, tween(450, easing = FastOutSlowInEasing), label = "aberto")
    val direita by animateColorAsState(if (negativa) Alerta else Azul, tween(450), label = "direita")

    Canvas(Modifier.fillMaxSize()) {
        drawRect(Noite)
        // O corte anda só um pouco para cada lado: os números precisam caber.
        val topo = size.width * (0.555f + 0.08f * (d - 0.5f) + 0.7f * aberto)
        val base = topo - size.width * 0.2f
        // Nasce fechado, atrás da hora, e abre na direção do microfone.
        val fresta = size.width * 0.001f
        val vao = size.width * 0.016f
        metade(Path().apply {
            moveTo(0f, 0f); lineTo(topo - fresta, 0f); lineTo(base - vao, size.height); lineTo(0f, size.height); close()
        }, Violeta, Offset(size.width * 0.12f, size.height * 0.16f), f)
        metade(Path().apply {
            moveTo(topo + fresta, 0f); lineTo(size.width, 0f); lineTo(size.width, size.height); lineTo(base + vao, size.height); close()
        }, direita, Offset(size.width * 0.9f, size.height * 0.2f), f)
    }
}

private fun DrawScope.metade(forma: Path, cor: Color, foco: Offset, forca: Float) = clipPath(forma) {
    val lado = size.width
    drawRect(
        Brush.radialGradient(
            0f to cor.copy(alpha = 0.95f * forca),
            0.4f to cor.copy(alpha = 0.66f * forca),
            0.75f to cor.copy(alpha = 0.24f * forca),
            1f to Color.Transparent,
            center = foco,
            radius = lado * 1.02f,
        )
    )
    // A curva do D (e do P), enorme e quase apagada: dá profundidade à luz.
    drawCircle(
        Brush.radialGradient(
            0.36f to Color.Transparent, 0.99f to lerp(cor, Color.White, 0.3f).copy(alpha = 0.4f * forca), 1f to Color.Transparent,
            center = foco, radius = lado * 0.44f,
        ),
        radius = lado * 0.44f, center = foco,
    )
}

/** O botão da marca, onde as duas luzes se encontram. O brilho cresce de 0 a 1. */
@Composable
fun Microfone(descricao: String, onClick: () -> Unit, brilho: () -> Float, tamanho: Dp, modifier: Modifier) =
    IconButton(
        onClick = onClick,
        modifier = modifier
            .size(tamanho)
            .drawBehind {
                val b = brilho()
                val raio = size.minDimension / 2 * (1.4f + 0.3f * b)
                // Um respiro escuro separa o botão da luz do fundo.
                drawCircle(Brush.radialGradient(0.6f to Noite.copy(alpha = 0.85f), 1f to Color.Transparent, radius = raio * 1.12f), raio * 1.12f)
                drawCircle(
                    Brush.radialGradient(
                        0.55f to Color(0xFF8B5CFF).copy(alpha = 0.6f + 0.4f * b), 1f to Color.Transparent, radius = raio,
                    ),
                    raio,
                )
            }
            .background(Brush.linearGradient(listOf(Color(0xFFA23BFF), Roxo, Color(0xFF2E8BFF))), CircleShape)
            .drawBehind {
                // Fio de luz na borda de cima, como vidro.
                val fio = size.minDimension * 0.012f
                drawCircle(
                    Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.65f), Color.Transparent)),
                    size.minDimension / 2 - fio / 2, style = Stroke(fio),
                )
            },
        colors = IconButtonDefaults.iconButtonColors(contentColor = Color.White),
    ) {
        Icon(painterResource(R.drawable.ic_mic), descricao, Modifier.size(tamanho * 0.46f))
    }
