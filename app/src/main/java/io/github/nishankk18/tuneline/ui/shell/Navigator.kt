package io.github.nishankk18.tuneline.ui.shell

import androidx.compose.runtime.mutableStateListOf
import io.github.nishankk18.tuneline.data.db.ChannelEntity
import io.github.nishankk18.tuneline.data.db.ContentType
import io.github.nishankk18.tuneline.data.db.ProgrammeEntity
import io.github.nishankk18.tuneline.data.db.SeriesEntity
import io.github.nishankk18.tuneline.data.db.VodEntity
import io.github.nishankk18.tuneline.player.PlayRequest

/** Where watch progress for a VOD/episode playback is saved. */
data class ProgressTarget(
    val type: ContentType,
    val itemKey: String,
    val title: String,
    val poster: String?,
)

data class CatchupTarget(val channel: ChannelEntity, val programme: ProgrammeEntity)

data class PlaybackSession(
    val request: PlayRequest,
    val progress: ProgressTarget? = null,
    val catchup: CatchupTarget? = null,
    /** Returns the next episode's session when this one ends, if any. */
    val next: (suspend () -> PlaybackSession?)? = null,
)

sealed interface Route {
    data object Live : Route
    data object Guide : Route
    data object Movies : Route
    data object Series : Route
    data object Search : Route
    data object Random : Route
    /** [withChannel]: a channel key to put on the first screen. */
    data class MultiView(val withChannel: String? = null) : Route
    data object Settings : Route
    data class PlaylistEdit(val playlistId: Long?, val firstRun: Boolean = false) : Route
    data class VodDetails(val vod: VodEntity) : Route
    data class SeriesDetails(val series: SeriesEntity) : Route
    data class Player(val session: PlaybackSession) : Route
}

/** Top-level sections reachable from the side menu. */
enum class Section(val route: Route) { TV(Route.Live), MULTIVIEW(Route.MultiView()), GUIDE(Route.Guide), MOVIES(Route.Movies), SERIES(Route.Series), SEARCH(Route.Search), RANDOM(Route.Random), SETTINGS(Route.Settings) }

/** A tiny back stack; Live TV is always at the bottom. */
class Navigator {
    val stack = mutableStateListOf<Route>(Route.Live)

    val current: Route get() = stack.last()

    fun push(route: Route) {
        stack.add(route)
    }

    fun pop(): Boolean {
        if (stack.size <= 1) return false
        stack.removeAt(stack.lastIndex)
        return true
    }

    /** Opens a top-level section: everything above Live is replaced. */
    fun openSection(section: Section) {
        while (stack.size > 1) stack.removeAt(stack.lastIndex)
        if (section.route != Route.Live) stack.add(section.route)
    }

    fun replace(route: Route) {
        if (stack.size > 1) stack[stack.lastIndex] = route else stack.add(route)
    }
}
