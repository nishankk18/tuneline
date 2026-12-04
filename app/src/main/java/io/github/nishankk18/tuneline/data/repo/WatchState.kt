package io.github.nishankk18.tuneline.data.repo

import io.github.nishankk18.tuneline.data.db.ProgressEntity

enum class WatchState { NONE, IN_PROGRESS, WATCHED }

/** Under 30 s doesn't count as started; 95 % counts as finished (the end credits). */
fun ProgressEntity.watchState(): WatchState = when {
    durationMs > 0 && positionMs >= durationMs * 0.95 -> WatchState.WATCHED
    positionMs > 30_000 -> WatchState.IN_PROGRESS
    else -> WatchState.NONE
}

fun ProgressEntity.fraction(): Float = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f

data class SeriesWatch(val seriesId: String, val state: WatchState, val latest: ProgressEntity)

/**
 * Per-series status from its episodes' progress (keys are "seriesId/episodeId"). A series is
 * Watched once every episode we know of is finished (episodes are saved when its page is
 * opened); any started episode makes it In progress.
 */
fun seriesWatch(progress: List<ProgressEntity>, episodeCounts: Map<String, Int>): Map<String, SeriesWatch> =
    progress.groupBy { it.itemKey.substringBefore('/') }.mapValues { (id, eps) ->
        val states = eps.map { it.watchState() }
        val finished = states.count { it == WatchState.WATCHED }
        val total = episodeCounts[id] ?: 0
        val state = when {
            total > 0 && finished >= total -> WatchState.WATCHED
            states.any { it != WatchState.NONE } -> WatchState.IN_PROGRESS
            else -> WatchState.NONE
        }
        SeriesWatch(id, state, eps.maxBy { it.updatedAt })
    }
