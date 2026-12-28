package pl.radiodrive.app.audio.playback

/** How often [ProgressTicker] looks at what plays. */
internal object TickPace {
    const val CLOSE_MS = 250L
    const val RELAXED_MS = 1_000L

    /**
     * With the screen off nobody watches the position, so once a second is enough, which lets the
     * processor rest between. Not so when something has to happen at an exact moment.
     */
    fun delayMs(screenOn: Boolean, exactMomentNear: Boolean): Long =
        if (screenOn || exactMomentNear) CLOSE_MS else RELAXED_MS

    /**
     * The number of the next tick, counted in [CLOSE_MS]: what is done every n-th one keeps its pace.
     * A relaxed tick goes to the next full second.
     */
    fun next(tick: Int, delayMs: Long): Int = if (delayMs < RELAXED_MS) tick + 1 else (tick / 4 + 1) * 4

    /** How much was heard since the last look, [sinceMs] ago; after a break only the time between two looks. */
    fun heardMs(sinceMs: Long, heardThen: Boolean): Long =
        if (heardThen) sinceMs.coerceIn(0L, 2 * RELAXED_MS) else CLOSE_MS
}
