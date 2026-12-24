package com.dinprev.relogio

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButton
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.Text

// As peças do app, em tamanho de relógio. Mudou lá (src/styles.css), muda aqui.

/** O marinho do app, com a mesma luz roxa vindo do alto à direita. */
@Composable
fun FundoDoApp() = Canvas(Modifier.fillMaxSize()) {
    drawRect(Fundo)
    drawRect(
        Brush.radialGradient(
            listOf(Roxo.copy(alpha = 0.26f), Color.Transparent),
            center = Offset(size.width * 0.8f, -size.height * 0.05f), radius = size.width * 0.75f,
        )
    )
}

/** `.card`: superfície lisa com um fio de borda. */
fun Modifier.cartao(cor: Color = Cartao, raio: Dp = 14.dp) =
    background(cor, RoundedCornerShape(raio)).border(1.dp, Fio, RoundedCornerShape(raio))

/** `.card-title`: maiúsculas espaçadas em letra de máquina. */
@Composable
fun Titulo(texto: String, modifier: Modifier = Modifier, cor: Color = Suave, tamanho: TextUnit = 11.sp) = BasicText(
    texto.uppercase(), modifier,
    style = TextStyle(fontFamily = Mono, fontWeight = FontWeight.SemiBold, letterSpacing = 0.08.em, color = cor),
    maxLines = 1, softWrap = false,
    autoSize = TextAutoSize.StepBased(minFontSize = 6.sp, maxFontSize = tamanho),
)

/** Letra presa ao tamanho da tela, e não à do sistema: para o que divide espaço com a borda. */
@Composable
fun letraDaTela(parte: Float) = with(LocalDensity.current) { (LocalConfiguration.current.screenWidthDp * parte).dp.toSp() }

/** Dinheiro sempre inteiro: encolhe em vez de cortar, porque um dígito a menos vira outro valor. */
@Composable
fun Valor(
    texto: String, tamanho: TextUnit, modifier: Modifier = Modifier, cor: Color = Tinta, destaque: Boolean = false,
) = BasicText(
    texto.replace('\u00A0', ' ').replace("-", "−"), modifier,
    style = TextStyle(
        fontFamily = if (destaque) Hanken else Mono,
        fontWeight = if (destaque) FontWeight.ExtraBold else FontWeight.SemiBold,
        letterSpacing = if (destaque) (-0.03).em else 0.sp,
        color = cor,
    ),
    maxLines = 1, softWrap = false,
    autoSize = TextAutoSize.StepBased(minFontSize = 5.sp, maxFontSize = tamanho),
)

/** O quadradinho das legendas. */
@Composable
fun Ponto(cor: Color) = Box(Modifier.size(8.dp).background(cor, RoundedCornerShape(2.dp)))

/** Principal: roxo liso. Secundário: superfície com borda. [ponto] é a cor da legenda. */
@Composable
fun Botao(texto: String, secundario: Boolean = false, cor: Color? = null, ponto: Color? = null, onClick: () -> Unit) {
    val forma = RoundedCornerShape(12.dp)
    val fundo = cor ?: if (secundario) Cartao2 else Roxo
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp)
            .then(if (secundario) Modifier.border(1.dp, FioForte, forma) else Modifier),
        shape = forma,
        colors = ButtonDefaults.buttonColors(containerColor = fundo, contentColor = if (secundario) Tinta else Color.White),
        icon = ponto?.let { { Ponto(it) } },
    ) {
        Text(
            texto, Modifier.fillMaxWidth(),
            textAlign = if (ponto == null) TextAlign.Center else TextAlign.Start, fontWeight = FontWeight.SemiBold,
        )
    }
}

/** `.del-btn`: o × numa caixinha. A área de toque é maior que o desenho. */
@Composable
fun BotaoExcluir(descricao: String, onClick: () -> Unit) =
    IconButton(onClick = onClick, modifier = Modifier.size(48.dp)) {
        val forma = RoundedCornerShape(9.dp)
        Box(
            Modifier.size(32.dp).background(Cartao2, forma).border(1.dp, FioForte, forma),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(R.drawable.ic_fechar), descricao, Modifier.size(16.dp), tint = Suave)
        }
    }

/** O botão do Mr. Din na barra do app. [volume] (0 a 1) abre um halo enquanto a pessoa fala. */
@Composable
fun Microfone(descricao: String, onClick: () -> Unit, volume: () -> Float, tamanho: Dp, modifier: Modifier) =
    IconButton(
        onClick = onClick,
        modifier = modifier
            .size(tamanho)
            .drawBehind {
                val raio = size.minDimension / 2
                val v = volume()
                if (v > 0f) drawCircle(RoxoClaro.copy(alpha = 0.28f), raio * (1f + 0.45f * v))
                drawCircle(
                    Brush.radialGradient(
                        0.6f to Roxo.copy(alpha = 0.45f), 1f to Color.Transparent, radius = raio * 1.4f,
                    ),
                    raio * 1.4f,
                )
            }
            .background(Brush.linearGradient(0f to RoxoClaro, 0.55f to Roxo, 1f to Color(0xFF4A3EE8)), CircleShape),
        colors = IconButtonDefaults.iconButtonColors(contentColor = Color.White),
    ) {
        Icon(painterResource(R.drawable.ic_mic), descricao, Modifier.size(tamanho * 0.46f))
    }

/** O que rola some antes de chegar na hora, em cima, e, com [baixo], nas bolinhas. */
fun Modifier.bordasSuaves(baixo: Boolean) =
    graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).drawWithContent {
        drawContent()
        drawRect(Brush.verticalGradient(0.08f to Color.Transparent, 0.14f to Color.Black), blendMode = BlendMode.DstIn)
        if (baixo) drawRect(
            Brush.verticalGradient(0.86f to Color.Black, 0.94f to Color.Transparent), blendMode = BlendMode.DstIn,
        )
    }
