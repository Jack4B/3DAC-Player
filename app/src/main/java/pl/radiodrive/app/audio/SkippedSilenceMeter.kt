package pl.radiodrive.app.audio

/**
 * Adds up the silence left out while playing. The player counts skipped frames only since the last
 * jump, so the count going down means it started again from zero.
 */
class SkippedSilenceMeter {
    private var lastFrames = 0L

    /** All the silence skipped so far, in the recording's own time. */
    @Volatile
    var totalUs = 0L
        private set

    /** Called on the playback thread. */
    fun update(frames: Long, sampleRateHz: Int) {
        val added = if (frames >= lastFrames) frames - lastFrames else frames
        lastFrames = frames
        if (added > 0L && sampleRateHz > 0) totalUs += added * 1_000_000L / sampleRateHz
    }
}
