package pl.radiodrive.app.audio

/**
 * Plays spectrum frames out at the pace they were measured.
 *
 * The DSP computes a frame every ~32 ms of audio, but audio reaches it in bursts (a quarter of a
 * second of PCM at once for a WAV stream such as YouTube), so all of a burst's frames arrived
 * together and the cover's bars jumped four times a second. Frames are queued and handed on one
 * per [intervalMs]; a queue longer than [maxQueued] drops its oldest so the bars never lag behind.
 */
class SpectrumPacer(
    private val schedule: (Runnable, Long) -> Unit,
    private val publish: (FloatArray) -> Unit,
    private val intervalMs: Long = 32L,
    private val maxQueued: Int = 16
) {
    private val queue = ArrayDeque<FloatArray>()
    private var running = false

    private val tick = object : Runnable {
        override fun run() {
            val next = synchronized(queue) {
                val f = queue.removeFirstOrNull()
                if (f == null) running = false
                f
            } ?: return
            publish(next)
            schedule(this, intervalMs)
        }
    }

    /** Any thread (the audio thread calls it). */
    fun offer(frame: FloatArray) {
        val start = synchronized(queue) {
            queue.addLast(frame.copyOf())
            while (queue.size > maxQueued) queue.removeFirst()
            if (running) false else { running = true; true }
        }
        if (start) schedule(tick, 0L)
    }

    fun clear() = synchronized(queue) { queue.clear() }
}
