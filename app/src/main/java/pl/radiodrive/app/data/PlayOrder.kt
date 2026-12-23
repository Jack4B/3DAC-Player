package pl.radiodrive.app.data

import kotlin.random.Random
import pl.radiodrive.app.model.OfflineTrack

/** The shuffled order of a queue: places of its tracks, in the order they play. */
object PlayOrder {
    /** [first] plays first, so that everything else still follows it. */
    fun shuffled(count: Int, first: Int, random: Random = Random): List<Int> {
        val rest = (0 until count).filter { it != first }.shuffled(random)
        return if (first in 0 until count) listOf(first) + rest else rest
    }

    /** [count] tracks came into the queue at [at] and play from [position] on. */
    fun withNew(order: List<Int>, at: Int, count: Int, position: Int): List<Int> {
        val shifted = order.map { if (it >= at) it + count else it }
        val p = position.coerceIn(0, shifted.size)
        return shifted.take(p) + (at until at + count) + shifted.drop(p)
    }

    /** What is at [from] goes to [to]. */
    fun <T> moved(list: List<T>, from: Int, to: Int): List<T> =
        if (from !in list.indices || to !in list.indices || from == to) list
        else list.toMutableList().apply { add(to, removeAt(from)) }

    /** The places in the order they are shown: [order], as long as it fits [count] tracks (empty: not shuffled). */
    fun shown(count: Int, order: List<Int>): List<Int> = if (order.size == count && order.all { it < count }) order else (0 until count).toList()

    /** What is left to hear from [position] of [tracks] on, [playedMs] into that track; 0 when a length is not known. */
    fun leftMs(tracks: List<OfflineTrack>, position: Int, playedMs: Long): Long {
        val rest = tracks.drop(position.coerceAtLeast(0))
        if (rest.isEmpty() || rest.any { it.durationMs <= 0L }) return 0L
        return (rest.sumOf { it.durationMs } - playedMs.coerceIn(0L, rest.first().durationMs)).coerceAtLeast(0L)
    }
}
