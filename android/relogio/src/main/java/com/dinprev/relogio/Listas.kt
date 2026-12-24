package com.dinprev.relogio

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.ScalingLazyListState
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text

/** Compras do crédito à vista, cada uma com sua lixeira. */
@Composable
fun Compras(resumo: Resumo?, semRede: Boolean, estado: ScalingLazyListState, onExcluir: (Compra) -> Unit) =
    Lista("Crédito à vista", resumo?.totalCompras, resumo?.compras, "Nenhum gasto neste mês.", semRede, estado) {
        Item(it.nome, it.valor) {
            BotaoExcluir("Excluir ${it.nome}") { onExcluir(it) }
        }
    }

/** Parcelas em aberto: só para ver. */
@Composable
fun Parcelas(resumo: Resumo?, semRede: Boolean, estado: ScalingLazyListState) =
    Lista("Parcelas do mês", resumo?.totalParcelas, resumo?.parcelas, "Nenhuma parcela em aberto.", semRede, estado) {
        Item(it.nome, it.valor, it.parcela, it.pago)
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
        Modifier.fillMaxSize().bordasSuaves(baixo = true),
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
                Titulo(titulo, Modifier.widthIn(max = (lado * 0.68f).dp))
                if (total != null) Valor(total, 24.sp, Modifier.widthIn(max = (lado * 0.78f).dp), destaque = true)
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

@Composable
private fun Nota(texto: String) = Text(
    texto, Modifier.fillMaxWidth(0.8f),
    style = MaterialTheme.typography.bodySmall, color = Suave, textAlign = TextAlign.Center,
)

/** Uma linha do app: nome em cima, valor embaixo. Com [pago], a barra das parcelas. */
@Composable
private fun Item(
    nome: String, valor: String, detalhe: String? = null, pago: Float? = null, botao: (@Composable () -> Unit)? = null,
) = Row(
    Modifier.fillMaxWidth().cartao().heightIn(min = 58.dp).padding(start = 14.dp, top = 6.dp, bottom = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f).padding(end = if (botao == null) 14.dp else 2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                nome, Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall, color = Tinta, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (detalhe != null) Text(
                detalhe, Modifier.padding(start = 8.dp),
                fontFamily = Mono, fontWeight = FontWeight.Medium, fontSize = 11.sp, color = Suave, maxLines = 1,
            )
        }
        Valor(valor, 14.sp, cor = if (pago == null) Tinta else Credito)
        if (pago != null) Box(
            Modifier.padding(top = 5.dp).fillMaxWidth().height(5.dp).clip(CircleShape).background(Fio),
        ) {
            Box(Modifier.fillMaxWidth(pago).fillMaxHeight().background(Credito))
        }
    }
    botao?.invoke()
}
