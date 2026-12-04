package io.github.nishankk18.tuneline.ui.shell

import androidx.annotation.OptIn
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.SubtitleView
import androidx.media3.ui.compose.ContentFrame
import androidx.media3.ui.compose.SURFACE_TYPE_SURFACE_VIEW
import io.github.nishankk18.tuneline.player.AspectMode
import io.github.nishankk18.tuneline.player.PlayStatus
import io.github.nishankk18.tuneline.player.PlayerController
import io.github.nishankk18.tuneline.ui.theme.Palette

/** The video surface. It stays at the bottom of the shell; screens and overlays draw over it. */
@OptIn(UnstableApi::class)
@Composable
fun VideoLayer(controller: PlayerController, modifier: Modifier = Modifier) {
    val player by controller.player.collectAsStateWithLifecycle()
    val state by controller.state.collectAsStateWithLifecycle()

    // Keep the screen awake (and the ambient screensaver away) while something is playing.
    val view = LocalView.current
    val awake = state.status == PlayStatus.PLAYING || state.status == PlayStatus.BUFFERING || state.status == PlayStatus.LOADING
    DisposableEffect(awake) {
        view.keepScreenOn = awake
        onDispose { view.keepScreenOn = false }
    }

    Box(modifier.background(Color.Black)) {
        val p = player
        if (p != null) {
            // 16:9 and 4:3 squeeze the picture into a box of that shape, centered.
            val forced = when (state.aspect) {
                AspectMode.WIDE -> 16f / 9f
                AspectMode.STANDARD -> 4f / 3f
                else -> null
            }
            ContentFrame(
                player = p,
                modifier = if (forced != null) Modifier.fillMaxSize().wrapContentSize().aspectRatio(forced) else Modifier.fillMaxSize(),
                surfaceType = SURFACE_TYPE_SURFACE_VIEW,
                contentScale = when (state.aspect) {
                    AspectMode.FIT -> ContentScale.Fit
                    AspectMode.FILL, AspectMode.WIDE, AspectMode.STANDARD -> ContentScale.FillBounds
                    AspectMode.ZOOM -> ContentScale.Crop
                },
            )
            Subtitles(p, state.subtitleScale, state.subtitleLift)
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun Subtitles(player: Player, scale: Float, lift: Float) {
    AndroidView(
        factory = { ctx -> SubtitleView(ctx).apply { setUserDefaultStyle() } },
        modifier = Modifier.fillMaxSize(),
        update = { sv ->
            sv.setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * scale)
            sv.setBottomPaddingFraction(SubtitleView.DEFAULT_BOTTOM_PADDING_FRACTION + lift)
            val listener = object : Player.Listener {
                override fun onCues(cueGroup: CueGroup) = sv.setCues(cueGroup.cues)
            }
            (sv.tag as? Pair<*, *>)?.let { (oldPlayer, oldListener) ->
                (oldPlayer as? Player)?.removeListener(oldListener as Player.Listener)
            }
            player.addListener(listener)
            sv.tag = player to listener
        },
        onRelease = { sv ->
            (sv.tag as? Pair<*, *>)?.let { (oldPlayer, oldListener) ->
                (oldPlayer as? Player)?.removeListener(oldListener as Player.Listener)
            }
        },
    )
}

@Composable
fun Spinner(modifier: Modifier = Modifier, size: Dp = 44.dp, color: Color = Palette.Primary) {
    val t = rememberInfiniteTransition(label = "spin")
    val angle by t.animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart), label = "a")
    Canvas(modifier.size(size).graphicsLayer { rotationZ = angle }) {
        drawArc(
            color = color,
            startAngle = 0f,
            sweepAngle = 270f,
            useCenter = false,
            style = Stroke(width = size.toPx() / 10f, cap = StrokeCap.Round),
        )
    }
}
