package pl.radiodrive.app.audio

import pl.radiodrive.app.model.RadioStation

/**
 * What to try when a station does not play or stops: its spare stream, the plain connection, the
 * same again after a while, or waiting for the network. A station that has already played keeps
 * its own connection (rewinding, advert stripping), however often the network drops.
 */
internal class RadioRetry {
    enum class Step { SPARE_STREAM, PLAIN_CONNECTION, AGAIN, WHEN_ONLINE, GIVE_UP }

    /**
     * Stations whose custom ICY/ad-stripping source delivered nothing: they are then played
     * through Media3's own HTTP + ICY stack (no pre-roll stripping, but they start).
     */
    private val plain = mutableSetOf<String>()
    private val worked = mutableSetOf<String>()
    private var attempt = 0

    var onSpareStream = false
        private set

    /** How long to wait before [Step.AGAIN]. */
    val delayMs: Long get() = (2_000L shl (attempt - 1).coerceIn(0, 3))

    fun usesPlainConnection(station: RadioStation): Boolean = station.id in plain

    /** A station starts from its main stream; [byHand]: chosen now, with all the tries ahead. */
    fun starting(byHand: Boolean) {
        onSpareStream = false
        if (byHand) attempt = 0
    }

    fun playing(station: RadioStation?) {
        attempt = 0
        if (station != null && station.id !in plain) worked += station.id
    }

    /** [silent]: connected, but no sound came. */
    fun next(station: RadioStation, online: Boolean, silent: Boolean = false): Step = when {
        !online -> Step.WHEN_ONLINE
        !onSpareStream && station.backupStreamUrl.isNotBlank() -> {
            onSpareStream = true
            Step.SPARE_STREAM
        }
        station.id !in worked && plain.add(station.id) -> {
            onSpareStream = false
            Step.PLAIN_CONNECTION
        }
        silent && station.id !in worked -> Step.GIVE_UP
        attempt >= MAX_ATTEMPTS -> Step.GIVE_UP
        else -> {
            attempt++
            Step.AGAIN
        }
    }

    private companion object {
        const val MAX_ATTEMPTS = 6
    }
}
