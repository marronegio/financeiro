package com.dinprev.relogio

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.ScalingLazyListState
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButton
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text

/** Compras do crédito à vista, cada uma com sua lixeira. */
@Composable
fun Compras(resumo: Resumo?, semRede: Boolean, estado: ScalingLazyListState, onExcluir: (Compra) -> Unit) =
    Lista("Crédito à vista", resumo?.totalCompras, resumo?.compras, "Nenhum gasto neste mês.", semRede, estado) {
        Item(it.nome, it.valor) {
            IconButton(onClick = { onExcluir(it) }, modifier = Modifier.size(48.dp)) {
                Icon(painterResource(R.drawable.ic_lixeira), "Excluir ${it.nome}", Modifier.size(22.dp), tint = Color.White)
            }
        }
    }

/** Parcelas em aberto: só para ver. */
@Composable
fun Parcelas(resumo: Resumo?, semRede: Boolean, estado: ScalingLazyListState) =
    Lista("Parcelas do mês", resumo?.totalParcelas, resumo?.parcelas, "Nenhuma parcela em aberto.", semRede, estado) {
        Item(it.nome, it.valor, it.parcela)
    }

/** [itens] null = ainda não chegou nenhuma lista neste relógio. */
@Composable
private fun <T> Lista(
    titulo: String,
    total: String?,
    itens: List<T>?,
    vazia: String,
    semRede: Boolean,
    estado: ScalingLazyListState,
    linha: @Composable (T) -> Unit,
) = ScreenScaffold(scrollState = estado) {
    val lado = LocalConfiguration.current.screenWidthDp
    ScalingLazyColumn(
        Modifier.fillMaxSize().bordasSuaves(),
        state = estado,
        autoCentering = null,
        contentPadding = PaddingValues(
            start = (lado * 0.06f).dp, end = (lado * 0.06f).dp, top = (lado * 0.17f).dp, bottom = (lado * 0.28f).dp,
        ),
        verticalArrangement = Arrangement.spacedBy(5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item {
            Column(Modifier.padding(bottom = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(titulo, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.86f))
                if (total != null) Text(
                    total, fontFamily = Hanken, fontSize = 24.sp, fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.02).em, color = Color.White, maxLines = 1,
                )
                if (semRede && itens != null) Nota("Sem conexão. Pode estar desatualizado.")
            }
        }
        when {
            itens == null -> item { Nota(if (semRede) "Sem conexão. A lista aparece quando a internet voltar." else "Carregando…") }
            itens.isEmpty() -> item { Nota(vazia) }
            else -> items(itens) { linha(it) }
        }
    }
}

/** O que rola some antes de chegar na hora, em cima, e nas bolinhas, embaixo. */
private fun Modifier.bordasSuaves() = graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).drawWithContent {
    drawContent()
    drawRect(
        Brush.verticalGradient(
            0.08f to Color.Transparent, 0.17f to Color.Black, 0.86f to Color.Black, 0.94f to Color.Transparent,
        ),
        blendMode = BlendMode.DstIn,
    )
}

@Composable
private fun Nota(texto: String) = Text(
    texto, Modifier.fillMaxWidth(0.8f),
    style = MaterialTheme.typography.bodySmall, color = Nevoa, textAlign = TextAlign.Center,
)

@Composable
private fun Item(nome: String, valor: String, detalhe: String? = null, botao: (@Composable () -> Unit)? = null) = Row(
    Modifier.fillMaxWidth().background(Color.White.copy(alpha = 0.13f), RoundedCornerShape(24.dp))
        .heightIn(min = 58.dp).padding(start = 16.dp, top = 5.dp, bottom = 5.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f).padding(end = if (botao == null) 16.dp else 4.dp)) {
        Row {
            Text(
                nome, Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall, color = Nevoa, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (detalhe != null) Text(
                detalhe, Modifier.padding(start = 8.dp),
                style = MaterialTheme.typography.bodySmall, color = Nevoa, maxLines = 1,
            )
        }
        // Encolhe em vez de cortar: um dígito a menos vira outro valor.
        val letra = MaterialTheme.typography.titleMedium
        BasicText(
            valor, style = letra.copy(color = Color.White), maxLines = 1, softWrap = false,
            autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = letra.fontSize),
        )
    }
    botao?.invoke()
}
