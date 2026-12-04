package io.github.nishankk18.tuneline.ui.playback

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.nishankk18.tuneline.player.AspectMode
import io.github.nishankk18.tuneline.player.PlayerController
import io.github.nishankk18.tuneline.ui.components.DialogOption
import io.github.nishankk18.tuneline.ui.components.OptionsDialog
import io.github.nishankk18.tuneline.ui.components.OverlayDialog
import io.github.nishankk18.tuneline.ui.components.TvButton
import io.github.nishankk18.tuneline.ui.theme.Palette

enum class PlaybackDialog { MAIN, AUDIO, SUBTITLES, SUB_SYNC, SUB_SIZE, QUALITY, ASPECT, SPEED }

private val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
private val SUB_SIZES = listOf(0.75f to "Small", 1f to "Normal", 1.25f to "Large", 1.5f to "Extra large")

fun formatDelay(ms: Long): String = when {
    ms == 0L -> "In sync"
    ms > 0 -> "+%.2f s (later)".format(ms / 1000f)
    else -> "%.2f s (earlier)".format(ms / 1000f)
}

/**
 * The player options menu and its sub-dialogs, shared by Live TV and the VOD/catch-up player.
 * [extra] adds screen-specific entries (e.g. "Next episode") to the main menu.
 */
@Composable
fun PlaybackDialogs(
    which: PlaybackDialog?,
    controller: PlayerController,
    onChange: (PlaybackDialog?) -> Unit,
    title: String = "Playback",
    extra: List<DialogOption> = emptyList(),
) {
    val st by controller.state.collectAsStateWithLifecycle()
    val close = { onChange(null) }
    when (which) {
        null -> Unit
        PlaybackDialog.MAIN -> OptionsDialog(
            title,
            buildList {
                add(DialogOption("Audio", st.audioTracks.firstOrNull { it.selected }?.label ?: "Default", Icons.Default.Audiotrack) { onChange(PlaybackDialog.AUDIO) })
                add(DialogOption("Subtitles", st.textTracks.firstOrNull { it.selected }?.label ?: if (st.textTracks.isEmpty()) "None available" else "Off", Icons.Default.Subtitles) { onChange(PlaybackDialog.SUBTITLES) })
                add(DialogOption("Subtitle sync", formatDelay(st.subtitleDelayMs), Icons.Default.ClosedCaption) { onChange(PlaybackDialog.SUB_SYNC) })
                add(DialogOption("Subtitle size", SUB_SIZES.firstOrNull { it.first == st.subtitleScale }?.second ?: "Normal", Icons.Default.FormatSize) { onChange(PlaybackDialog.SUB_SIZE) })
                add(DialogOption("Video quality", if (st.videoAuto) "Auto" + (st.videoTracks.firstOrNull { it.selected }?.let { " · ${it.label}" } ?: "") else st.videoTracks.firstOrNull { it.selected }?.label, Icons.Default.HighQuality) { onChange(PlaybackDialog.QUALITY) })
                add(DialogOption("Aspect ratio", st.aspect.label, Icons.Default.AspectRatio) { onChange(PlaybackDialog.ASPECT) })
                add(DialogOption("Speed", if (st.speed == 1f) "Normal" else "${st.speed}×", Icons.Default.Speed) { onChange(PlaybackDialog.SPEED) })
                addAll(extra)
            },
            onDismiss = close,
            subtitle = st.videoInfo,
        )
        PlaybackDialog.AUDIO -> OptionsDialog(
            "Audio track",
            st.audioTracks.map { t -> DialogOption(t.label, selected = t.selected) { controller.selectAudio(t); close() } }
                .ifEmpty { listOf(DialogOption("Default") { close() }) },
            onDismiss = close,
        )
        PlaybackDialog.SUBTITLES -> OptionsDialog(
            "Subtitles",
            listOf(DialogOption("Off", selected = st.textTracks.none { it.selected }) { controller.selectText(null); close() }) +
                st.textTracks.map { t -> DialogOption(t.label, selected = t.selected) { controller.selectText(t); close() } },
            onDismiss = close,
            subtitle = if (st.textTracks.isEmpty()) "This stream has no subtitles" else null,
        )
        PlaybackDialog.SUB_SIZE -> OptionsDialog(
            "Subtitle size",
            SUB_SIZES.map { (scale, label) -> DialogOption(label, selected = st.subtitleScale == scale) { controller.setSubtitleScale(scale); close() } },
            onDismiss = close,
        )
        PlaybackDialog.QUALITY -> OptionsDialog(
            "Video quality",
            listOf(DialogOption("Auto", subtitle = "Adapts to your connection", selected = st.videoAuto) { controller.selectVideo(null); close() }) +
                st.videoTracks.map { t -> DialogOption(t.label, selected = !st.videoAuto && t.selected) { controller.selectVideo(t); close() } },
            onDismiss = close,
            subtitle = if (st.videoTracks.size <= 1) "This stream has a single quality" else null,
        )
        PlaybackDialog.ASPECT -> OptionsDialog(
            "Aspect ratio",
            AspectMode.entries.map { m ->
                DialogOption(m.label, subtitle = m.hint, selected = st.aspect == m) {
                    controller.setAspect(m)
                    close()
                }
            },
            onDismiss = close,
        )
        PlaybackDialog.SPEED -> OptionsDialog(
            "Playback speed",
            SPEEDS.map { s -> DialogOption(if (s == 1f) "Normal" else "${s}×", selected = st.speed == s) { controller.setSpeed(s); close() } },
            onDismiss = close,
        )
        PlaybackDialog.SUB_SYNC -> SubtitleSyncDialog(controller, onDismiss = close)
    }
}

@Composable
private fun SubtitleSyncDialog(controller: PlayerController, onDismiss: () -> Unit) {
    val st by controller.state.collectAsStateWithLifecycle()
    val doneFocus = remember { FocusRequester() }
    fun nudge(delta: Long) = controller.setSubtitleDelay((st.subtitleDelayMs + delta).coerceIn(-30_000, 30_000))
    OverlayDialog(onDismiss, width = 640.dp) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Text("Subtitle sync", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(6.dp))
            Text(
                "Subtitles too early? Press + to delay them. Too late? Press −.",
                style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim, textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(16.dp))
            Text(formatDelay(st.subtitleDelayMs), fontSize = 30.sp, color = if (st.subtitleDelayMs == 0L) Palette.Text else Palette.Accent)
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TvButton("−1 s", { nudge(-1000) })
                TvButton("−0.1 s", { nudge(-100) })
                TvButton("Reset", { controller.setSubtitleDelay(0) })
                TvButton("+0.1 s", { nudge(100) })
                TvButton("+1 s", { nudge(1000) })
            }
            Spacer(Modifier.height(14.dp))
            TvButton("Done", onDismiss, Modifier.focusRequester(doneFocus), primary = true)
        }
    }
    LaunchedEffect(Unit) { runCatching { doneFocus.requestFocus() } }
}
