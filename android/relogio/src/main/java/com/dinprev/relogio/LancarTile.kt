package com.dinprev.relogio

import androidx.concurrent.futures.CallbackToFutureAdapter
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.DimensionBuilders.sp
import androidx.wear.protolayout.LayoutElementBuilders.Box
import androidx.wear.protolayout.LayoutElementBuilders.Column
import androidx.wear.protolayout.LayoutElementBuilders.FontStyle
import androidx.wear.protolayout.LayoutElementBuilders.Image
import androidx.wear.protolayout.LayoutElementBuilders.Spacer
import androidx.wear.protolayout.LayoutElementBuilders.Text
import androidx.wear.protolayout.ModifiersBuilders.Background
import androidx.wear.protolayout.ModifiersBuilders.Clickable
import androidx.wear.protolayout.ModifiersBuilders.Corner
import androidx.wear.protolayout.ModifiersBuilders.Modifiers
import androidx.wear.protolayout.ModifiersBuilders.Semantics
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders.Timeline
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders.Tile
import androidx.wear.tiles.TileService
import com.google.common.util.concurrent.ListenableFuture

/** Atalho ao lado do mostrador: um toque e já está ouvindo. */
class LancarTile : TileService() {

    override fun onTileRequest(r: RequestBuilders.TileRequest): ListenableFuture<Tile> = pronto(
        Tile.Builder()
            .setResourcesVersion(VERSAO)
            .setTileTimeline(Timeline.fromLayoutElement(layout()))
            .build()
    )

    override fun onTileResourcesRequest(
        r: RequestBuilders.ResourcesRequest,
    ): ListenableFuture<ResourceBuilders.Resources> = pronto(
        ResourceBuilders.Resources.Builder()
            .setVersion(VERSAO)
            .addIdToImageMapping(
                "mic",
                ResourceBuilders.ImageResource.Builder().setAndroidResourceByResId(
                    ResourceBuilders.AndroidImageResourceByResId.Builder()
                        .setResourceId(R.drawable.ic_mic).build()
                ).build()
            )
            .build()
    )

    private fun layout(): Box {
        val abrir = ActionBuilders.LaunchAction.Builder().setAndroidActivity(
            ActionBuilders.AndroidActivity.Builder()
                .setPackageName(packageName)
                .setClassName(MainActivity::class.java.name)
                .addKeyToExtraMapping(MainActivity.EXTRA_FALAR, ActionBuilders.booleanExtra(true))
                .build()
        ).build()
        val clique = Clickable.Builder().setId("falar").setOnClick(abrir).build()
        val botao = Box.Builder()
            .setWidth(dp(80f)).setHeight(dp(80f))
            .setModifiers(
                Modifiers.Builder().setBackground(
                    Background.Builder().setColor(argb(0xFF635BFF.toInt()))
                        .setCorner(Corner.Builder().setRadius(dp(40f)).build()).build()
                ).build()
            )
            .addContent(Image.Builder().setResourceId("mic").setWidth(dp(40f)).setHeight(dp(40f)).build())
            .build()
        return Box.Builder()
            .setWidth(expand()).setHeight(expand())
            .setModifiers(
                Modifiers.Builder().setClickable(clique)
                    .setSemantics(Semantics.Builder().setContentDescription("Falar um gasto").build())
                    .build()
            )
            .addContent(
                Column.Builder()
                    .addContent(rotulo("DinPrev", 0xFFB9B5D0.toInt()))
                    .addContent(Spacer.Builder().setHeight(dp(10f)).build())
                    .addContent(botao)
                    .addContent(Spacer.Builder().setHeight(dp(10f)).build())
                    .addContent(rotulo("Falar um gasto", 0xFFFFFFFF.toInt()))
                    .build()
            )
            .build()
    }

    private fun rotulo(texto: String, cor: Int) = Text.Builder().setText(texto)
        .setFontStyle(FontStyle.Builder().setSize(sp(15f)).setColor(argb(cor)).build()).build()

    private fun <T> pronto(v: T): ListenableFuture<T> =
        CallbackToFutureAdapter.getFuture { it.set(v); "tile" }

    private companion object {
        const val VERSAO = "1"
    }
}
