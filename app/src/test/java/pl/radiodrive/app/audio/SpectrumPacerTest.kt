package pl.radiodrive.app.audio

import org.junit.Assert.assertEquals
import org.junit.Test

class SpectrumPacerTest {
    private val pending = ArrayDeque<Pair<Runnable, Long>>()
    private val shown = mutableListOf<Float>()
    private val pacer = SpectrumPacer({ r, d -> pending.addLast(r to d) }, { shown += it[0] })

    private fun step() { pending.removeFirst().first.run() }

    @Test
    fun aBurstIsShownOneFrameAtATime() {
        repeat(8) { pacer.offer(floatArrayOf(it.toFloat())) } // 8 frames arrive at once
        assertEquals(1, pending.size) // one tick scheduled, not eight
        repeat(8) { step() }
        assertEquals((0 until 8).map { it.toFloat() }, shown)
        assertEquals(32L, pending.last().second)
        step() // queue empty: stops
        assertEquals(0, pending.size)
        pacer.offer(floatArrayOf(9f)) // restarts
        assertEquals(0L, pending.last().second)
    }

    @Test
    fun aLongQueueDropsTheOldest() {
        repeat(40) { pacer.offer(floatArrayOf(it.toFloat())) }
        step()
        assertEquals(24f, shown.first()) // 40 - 16
    }

    @Test
    fun clearStopsStaleFrames() {
        repeat(5) { pacer.offer(floatArrayOf(1f)) }
        pacer.clear()
        step()
        assertEquals(emptyList<Float>(), shown)
    }
}
