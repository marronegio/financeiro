@file:OptIn(ExperimentalTextApi::class)

package com.dinprev.relogio

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Typography

// O tema escuro do app (src/styles.css, [data-theme="dark"]), com os mesmos papéis.
val Fundo = Color(0xFF0B1220)
val Cartao = Color(0xFF111C2E)
val Cartao2 = Color(0xFF18243C)
val Fio = Color(0xFF233048)
val FioForte = Color(0xFF33425E)
val Tinta = Color(0xFFE7EDF5)
val Suave = Color(0xFFA3B1C6) // texto secundário
val Roxo = Color(0xFF635BFF)
val RoxoClaro = Color(0xFF7C75FF)
val Verde = Color(0xFF34D399)
val Vermelho = Color(0xFFF1796B)
val Perigo = Color(0xFFD94B41) // botão de excluir, com letra branca por cima
val Credito = Color(0xFFE6A93B)
val Debito = Color(0xFF6B9BD6)
val Assinatura = Color(0xFF9B6BFF)

/** Hanken Grotesk, a mesma do app. */
val Hanken = FontFamily(
    listOf(400, 500, 600, 700, 800).map {
        Font(R.font.hanken_grotesk, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it)))
    }
)

/** IBM Plex Mono: títulos de cartão e valores, como no app. */
val Mono = FontFamily(
    Font(R.font.ibm_plex_mono_medium, FontWeight.Medium),
    Font(R.font.ibm_plex_mono_semibold, FontWeight.SemiBold),
)

// Os estilos do Wear já vêm com fonte própria: precisa trocar um a um.
private val Letras = Typography().run {
    fun TextStyle.hanken(peso: Int) = copy(
        fontFamily = Hanken, fontWeight = FontWeight(peso), letterSpacing = 0.sp,
    )
    copy(
        displayMedium = displayMedium.hanken(600),
        titleMedium = titleMedium.hanken(600),
        titleSmall = titleSmall.hanken(600),
        labelMedium = labelMedium.hanken(600),
        bodyLarge = bodyLarge.hanken(400),
        bodyMedium = bodyMedium.hanken(500),
        bodySmall = bodySmall.hanken(500),
        bodyExtraSmall = bodyExtraSmall.hanken(500),
    )
}

@Composable
fun Tema(conteudo: @Composable () -> Unit) = MaterialTheme(
    colorScheme = ColorScheme(
        primary = Roxo,
        onPrimary = Color.White,
        background = Fundo,
        onBackground = Tinta,
        onSurface = Tinta,
        onSurfaceVariant = Suave,
    ),
    typography = Letras,
    content = conteudo,
)
