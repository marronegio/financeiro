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

// As cores saem do logo: a metade violeta, a metade azul e o roxo do meio.
val Noite = Color(0xFF080B22)
val Violeta = Color(0xFF8A14F5)
val Roxo = Color(0xFF635BFF)
val Azul = Color(0xFF0A84FF)
val Alerta = Color(0xFFE5304F)
val Ok = Color(0xFF5CF0B4)
val Nevoa = Color(0xFFCFD3F5) // texto secundário

/** Hanken Grotesk, a mesma do app. */
val Hanken = FontFamily(
    listOf(400, 500, 600, 700).map {
        Font(R.font.hanken_grotesk, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it)))
    }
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
        background = Noite,
        onBackground = Color.White,
        onSurface = Color.White,
        onSurfaceVariant = Nevoa,
    ),
    typography = Letras,
    content = conteudo,
)
