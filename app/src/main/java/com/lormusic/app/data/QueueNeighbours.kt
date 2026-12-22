package com.lormusic.app.data

import com.lormusic.app.model.RepeatMode
import com.lormusic.app.model.Song

/** The tracks a swipe from [current] leads to: previous and next, null where the queue ends. */
fun queueNeighbours(queue: List<Song>, current: Song, repeat: RepeatMode): Pair<Song?, Song?> {
    val index = queue.indexOfFirst { it.id == current.id }
    if (index < 0 || queue.size < 2) return null to null
    val previous = queue.getOrNull(index - 1) ?: queue.last().takeIf { repeat == RepeatMode.ALL }
    val next = queue.getOrNull(index + 1) ?: queue.first().takeIf { repeat != RepeatMode.OFF }
    return previous to next
}

/**
 * Where a cover carousel comes to rest: -1 for the previous cover, 1 for the next one, 0 for the same.
 * [offset] is the position of the current cover in pages (negative: moved left), [velocity] is in pages per second.
 */
fun swipeTarget(offset: Float, velocity: Float): Int = when {
    offset < 0f && velocity < 1.6f && (offset < -.28f || velocity < -1.6f) -> 1
    offset > 0f && velocity > -1.6f && (offset > .28f || velocity > 1.6f) -> -1
    else -> 0
}

/** 0 when a cover stands in the centre, 1 halfway between two covers. */
fun swipeBlur(offset: Float): Float {
    val away = kotlin.math.abs(offset) % 1f
    return LiquidGeometry.smooth(.04f, .42f, minOf(away, 1f - away))
}
