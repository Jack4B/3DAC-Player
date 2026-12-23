package pl.radiodrive.app.data

/** What to do when an episode does not play: listening in the car or in bed should not end on a deleted one. */
object EpisodeTrouble {
    enum class Action {
        /** The same episode once more, from the same moment (a stream that broke off). */
        RETRY,
        /** On to the next one, telling about it. */
        SKIP,
        /** The next one failed to load while the last seconds of this one played: nothing wrong with this one. */
        MOVE_ON,
        STOP
    }

    /** One after another: more than that is no longer about the episodes. */
    const val MAX_SKIPPED = 3
    /** This close to its end an episode counts as heard. */
    const val END_MS = 5_000L
    const val SAME_PLACE_MS = 60_000L

    /**
     * [aboutTheFile]: the address or the file is at fault, not the phone's sound. [played]: it has
     * already played since it was started. [chosen]: picked by hand, so another one must not start in its place.
     */
    fun decide(
        aboutTheFile: Boolean,
        online: Boolean,
        nearEnd: Boolean,
        played: Boolean,
        retried: Boolean,
        chosen: Boolean,
        canGoOn: Boolean,
        skippedInRow: Int
    ): Action = when {
        !aboutTheFile || !online -> Action.STOP
        nearEnd -> if (canGoOn) Action.MOVE_ON else Action.STOP
        played && !retried -> Action.RETRY
        chosen && !played -> Action.STOP
        !canGoOn || skippedInRow >= MAX_SKIPPED -> Action.STOP
        else -> Action.SKIP
    }

    fun message(title: String, online: Boolean): String =
        if (online) "Nie udało się odtworzyć „$title”. Autor mógł go usunąć."
        else "Brak internetu. Naciśnij odtwarzanie, gdy połączenie wróci."
}
