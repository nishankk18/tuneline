package io.github.nishankk18.tuneline.ui.vod

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import io.github.nishankk18.tuneline.AppContainer
import io.github.nishankk18.tuneline.data.db.PlaylistEntity
import io.github.nishankk18.tuneline.data.db.SeriesEntity
import io.github.nishankk18.tuneline.data.db.VodEntity
import io.github.nishankk18.tuneline.data.meta.Artwork
import io.github.nishankk18.tuneline.data.meta.MetaTitle
import io.github.nishankk18.tuneline.data.meta.withOnline
import io.github.nishankk18.tuneline.provider.VodDetails
import io.github.nishankk18.tuneline.provider.stalker.StalkerClient
import io.github.nishankk18.tuneline.ui.theme.Palette

/** What the spotlight shows for the focused poster: list data now, details once loaded. */
data class SpotlightItem(
    val key: String,
    val title: String,
    val poster: String?,
    val year: String? = null,
    val rating: String? = null,
    val plot: String? = null,
    val backdrop: String? = null,
    val genre: String? = null,
    val vod: VodEntity? = null,
    val series: SeriesEntity? = null,
    /** Continue watching movies: looked up by id when details are needed. */
    val vodId: String? = null,
) {
    companion object {
        fun of(v: VodEntity) = SpotlightItem("m:${v.id}", v.name, v.poster, v.year, v.rating, v.plot, v.backdrop, v.genre, vod = v)
        fun of(s: SeriesEntity) = SpotlightItem("s:${s.id}", s.name, s.poster, s.year, s.rating, s.plot, s.backdrop, s.genre, series = s)
    }
}

/** The focused title, shared by the grid (writes) and the spotlight (reads). */
class SpotlightState {
    var item by mutableStateOf<SpotlightItem?>(null)
}

/**
 * Plot, artwork, runtime and genre for the spotlight. Movies come from the provider's details
 * (cached, and reused when the details page opens); series from the list data. TMDB/TVmaze fill
 * a missing backdrop or plot when online info is on.
 */
suspend fun spotlightDetails(c: AppContainer, p: PlaylistEntity, item: SpotlightItem): VodDetails? {
    val vod = item.vod ?: item.vodId?.let { c.vod.vod(p.id, it) }
    if (vod != null && vod.container != StalkerClient.SERIES_IN_VOD) {
        val d = c.vod.vodDetails(p, vod)
        val withList = (d ?: VodDetails()).let {
            it.copy(plot = it.plot ?: vod.plot, genre = it.genre ?: vod.genre, year = it.year ?: vod.year, rating = it.rating ?: vod.rating)
        }
        return if (withList.backdrop == null || withList.plot == null) withList.withOnline(c.meta.movie(vod.name)) else withList
    }
    val base = VodDetails(plot = item.plot, backdrop = item.backdrop, poster = item.poster, genre = item.genre, year = item.year, rating = item.rating)
    return if (base.backdrop == null || base.plot == null) base.withOnline(c.meta.series(item.title)) else base
}

/** A picture for the spotlight; a [poster] standing in for missing artwork is shown blurred. */
data class SpotlightImage(val url: String, val poster: Boolean)

/**
 * Background picture: the first of [images] that loads, crossfaded in once it has loaded so the
 * old one stays meanwhile. If none load it fades out: keeping the previous title's artwork behind
 * this one would be misleading.
 */
@Composable
fun SpotlightBackdrop(images: List<SpotlightImage>, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    var shown by remember { mutableStateOf<SpotlightImage?>(null) }
    LaunchedEffect(images) {
        val loader = SingletonImageLoader.get(ctx)
        shown = images.firstOrNull { loader.execute(backdropRequest(ctx, it)) is SuccessResult }
    }
    Crossfade(targetState = shown, animationSpec = tween(500), modifier = modifier, label = "spotlight-backdrop") { s ->
        if (s != null) {
            AsyncImage(
                model = remember(s) { backdropRequest(ctx, s) },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter,
                modifier = Modifier.fillMaxSize().then(if (s.poster) Modifier.blur(40.dp) else Modifier),
            )
        }
    }
}

/** Backdrops at full HD from TMDB's original artwork; a poster stand-in is blurred, so small is fine. */
private fun backdropRequest(ctx: android.content.Context, image: SpotlightImage) =
    if (image.poster) ImageRequest.Builder(ctx).data(image.url).size(480, 720).build()
    else ImageRequest.Builder(ctx).data(Artwork.backdrop(image.url)).size(1920, 1080).build()

private val TextShadow = Shadow(color = Color(0x99000000), blurRadius = 10f)

private fun TextStyle.shadowed() = copy(shadow = TextShadow)

/** Title, facts and plot of the focused title, above the grid. */
@Composable
fun SpotlightInfo(item: SpotlightItem?, details: VodDetails?, modifier: Modifier = Modifier) {
    AnimatedContent(
        targetState = item,
        contentKey = { it?.key },
        transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(140)) },
        modifier = modifier,
        label = "spotlight-info",
    ) { it ->
        if (it == null) return@AnimatedContent
        val parsed = remember(it.title) { MetaTitle.parse(it.title) }
        // Details belong to whatever is focused now; ignore them if they're for the previous title.
        val d = details.takeIf { _ -> it.key == item?.key }
        Column(Modifier.fillMaxSize().padding(start = 12.dp, end = 32.dp, top = 4.dp)) {
            Text(
                parsed.title,
                style = MaterialTheme.typography.headlineLarge.shadowed(),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(0.9f),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                metaLine(it, d, parsed.year),
                style = MaterialTheme.typography.titleSmall.shadowed(),
                color = Palette.TextDim,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(10.dp))
            val plot = d?.plot ?: it.plot
            AnimatedVisibility(visible = plot != null, enter = fadeIn(tween(250))) {
                Text(
                    plot.orEmpty(),
                    style = MaterialTheme.typography.bodyLarge.shadowed(),
                    color = Palette.Text.copy(alpha = 0.88f),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(0.8f),
                )
            }
        }
    }
}

private fun metaLine(item: SpotlightItem, d: VodDetails?, parsedYear: String?): String {
    val year = d?.year ?: item.year ?: parsedYear
    val providerRating = item.rating?.toDoubleOrNull()?.takeIf { it > 0 }
    val detailRating = d?.rating?.toDoubleOrNull()?.takeIf { it > 0 }
    val rating = when {
        detailRating != null -> "★ %.1f".format(detailRating) + (d.source?.let { " $it" } ?: "")
        providerRating != null -> "★ %.1f".format(providerRating)
        else -> null
    }
    val runtime = d?.durationSec?.takeIf { it > 0 }?.let { s -> if (s >= 3600) "${s / 3600}h ${(s % 3600) / 60}m" else "${s / 60}m" }
    val genres = (d?.genre ?: item.genre)?.split(',', '/', '|', ';')?.map { it.trim() }?.filter { it.isNotEmpty() }?.take(2)?.joinToString(" · ")
    return listOfNotNull(year, rating, runtime, genres?.ifBlank { null }).joinToString("   ·   ")
}

/** Height of the spotlight text area above the grid. */
val SpotlightHeight = 200.dp

