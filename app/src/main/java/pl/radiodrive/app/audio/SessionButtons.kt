package pl.radiodrive.app.audio

import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionCommands
import java.util.Locale
import kotlin.math.abs
import pl.radiodrive.app.model.PlaybackSource

/**
 * Source-specific media buttons for the notification, lock screen and Android Auto:
 * audiobook −30 s / +30 s / speed / bookmark, podcast −30 s / +30 s / speed / bookmark, music favorite / shuffle, radio skip-ad / favorite.
 */
@OptIn(UnstableApi::class)
object SessionButtons {
    const val BACK_30 = "pl.radiodrive.app.BACK_30"
    const val FWD_30 = "pl.radiodrive.app.FWD_30"
    const val SPEED = "pl.radiodrive.app.SPEED"
    const val BOOKMARK = "pl.radiodrive.app.BOOKMARK"
    const val FAV_TRACK = "pl.radiodrive.app.FAV_TRACK"
    const val SHUFFLE = "pl.radiodrive.app.SHUFFLE"
    const val SKIP_AD = "pl.radiodrive.app.SKIP_AD"
    const val FAV_STATION = "pl.radiodrive.app.FAV_STATION"
    const val GO_LIVE = "pl.radiodrive.app.GO_LIVE"
    const val SAVE_SONG = "pl.radiodrive.app.SAVE_SONG"
    const val SALON = "pl.radiodrive.app.SALON"

    val ALL_ACTIONS = listOf(BACK_30, FWD_30, SPEED, BOOKMARK, FAV_TRACK, SHUFFLE, SKIP_AD, FAV_STATION, GO_LIVE, SAVE_SONG, SALON)

    val SPEED_STEPS = listOf(0.8f, 1.0f, 1.2f, 1.5f, 1.8f, 2.0f)

    data class State(
        val source: PlaybackSource,
        val favorite: Boolean = false,
        val shuffle: Boolean = false,
        val speed: Float = 1.0f,
        val adOverrideActive: Boolean = false,
        /** Radio timeshift on, and how far behind live (0 = live). */
        val timeshift: Boolean = false,
        val behindLive: Boolean = false,
        /** Salon mode usable with these headphones, and on now. */
        val salonAvailable: Boolean = false,
        val salonActive: Boolean = false,
        /** A podcast episode: moves within the episode, like an audiobook. */
        val podcast: Boolean = false
    )

    data class Spec(val action: String, val icon: Int, val label: String, val slot: Int)

    /** Next step of the speed cycle; values between steps jump to the next higher one, 2.0 wraps to 0.8. */
    fun nextSpeed(current: Float): Float =
        SPEED_STEPS.firstOrNull { it > current + 0.01f } ?: SPEED_STEPS.first()

    fun specs(state: State): List<Spec> {
        if (state.adOverrideActive) {
            return listOf(Spec(SKIP_AD, CommandButton.ICON_SKIP_BACK, "Wróć do radia", CommandButton.SLOT_OVERFLOW))
        }
        return sourceSpecs(state) + salonSpecs(state)
    }

    private fun salonSpecs(state: State): List<Spec> = if (!state.salonAvailable) emptyList() else listOf(
        Spec(
            SALON,
            if (state.salonActive) CommandButton.ICON_CHECK_CIRCLE_FILLED else CommandButton.ICON_CHECK_CIRCLE_UNFILLED,
            if (state.salonActive) "Tryb Salon: wyłącz" else "Tryb Salon: włącz",
            CommandButton.SLOT_OVERFLOW
        )
    )

    private fun radioTimeshiftSpecs(state: State): List<Spec> = if (!state.timeshift) emptyList() else buildList {
        add(Spec(BACK_30, CommandButton.ICON_SKIP_BACK_30, "Cofnij radio 30 s", CommandButton.SLOT_BACK))
        if (state.behindLive) add(Spec(GO_LIVE, CommandButton.ICON_SKIP_FORWARD, "Wróć na żywo", CommandButton.SLOT_FORWARD))
        add(Spec(SAVE_SONG, CommandButton.ICON_PLUS_CIRCLE_UNFILLED, "Zapisz ten utwór", CommandButton.SLOT_OVERFLOW))
    }

    private fun sourceSpecs(state: State): List<Spec> {
        if (state.podcast) {
            return listOf(
                Spec(BACK_30, CommandButton.ICON_SKIP_BACK_30, "Cofnij 30 s", CommandButton.SLOT_BACK),
                Spec(FWD_30, CommandButton.ICON_SKIP_FORWARD_30, "Naprzód 30 s", CommandButton.SLOT_FORWARD),
                Spec(SPEED, speedIcon(state.speed), "Prędkość ${fmtSpeed(state.speed)}×", CommandButton.SLOT_OVERFLOW),
                Spec(BOOKMARK, CommandButton.ICON_BOOKMARK_UNFILLED, "Dodaj zakładkę", CommandButton.SLOT_OVERFLOW)
            )
        }
        return when (state.source) {
            PlaybackSource.AUDIOBOOK -> listOf(
                Spec(BACK_30, CommandButton.ICON_SKIP_BACK_30, "Cofnij 30 s", CommandButton.SLOT_BACK),
                Spec(FWD_30, CommandButton.ICON_SKIP_FORWARD_30, "Naprzód 30 s", CommandButton.SLOT_FORWARD),
                Spec(SPEED, speedIcon(state.speed), "Prędkość ${fmtSpeed(state.speed)}×", CommandButton.SLOT_OVERFLOW),
                Spec(BOOKMARK, CommandButton.ICON_BOOKMARK_UNFILLED, "Dodaj zakładkę", CommandButton.SLOT_OVERFLOW)
            )
            PlaybackSource.OFFLINE -> listOf(
                Spec(
                    FAV_TRACK,
                    if (state.favorite) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED,
                    if (state.favorite) "Usuń z ulubionych" else "Dodaj do ulubionych",
                    CommandButton.SLOT_OVERFLOW
                ),
                Spec(
                    SHUFFLE,
                    if (state.shuffle) CommandButton.ICON_SHUFFLE_ON else CommandButton.ICON_SHUFFLE_OFF,
                    if (state.shuffle) "Wyłącz losowanie" else "Włącz losowanie",
                    CommandButton.SLOT_OVERFLOW
                )
            )
            PlaybackSource.RADIO -> radioTimeshiftSpecs(state) + listOf(
                Spec(SKIP_AD, CommandButton.ICON_SKIP_FORWARD, "Pomiń reklamę", CommandButton.SLOT_OVERFLOW),
                Spec(
                    FAV_STATION,
                    if (state.favorite) CommandButton.ICON_STAR_FILLED else CommandButton.ICON_STAR_UNFILLED,
                    if (state.favorite) "Usuń stację z ulubionych" else "Dodaj stację do ulubionych",
                    CommandButton.SLOT_OVERFLOW
                )
            )
        }
    }

    fun build(state: State): List<CommandButton> = specs(state).map { spec ->
        CommandButton.Builder(spec.icon)
            .setDisplayName(spec.label)
            .setSessionCommand(SessionCommand(spec.action, Bundle.EMPTY))
            .setSlots(spec.slot)
            .build()
    }

    fun withCustomCommands(base: SessionCommands): SessionCommands =
        base.buildUpon().apply { ALL_ACTIONS.forEach { add(SessionCommand(it, Bundle.EMPTY)) } }.build()

    private fun speedIcon(speed: Float): Int = when {
        abs(speed - 0.8f) < 0.05f -> CommandButton.ICON_PLAYBACK_SPEED_0_8
        abs(speed - 1.0f) < 0.05f -> CommandButton.ICON_PLAYBACK_SPEED_1_0
        abs(speed - 1.2f) < 0.05f -> CommandButton.ICON_PLAYBACK_SPEED_1_2
        abs(speed - 1.5f) < 0.05f -> CommandButton.ICON_PLAYBACK_SPEED_1_5
        abs(speed - 1.8f) < 0.05f -> CommandButton.ICON_PLAYBACK_SPEED_1_8
        abs(speed - 2.0f) < 0.05f -> CommandButton.ICON_PLAYBACK_SPEED_2_0
        else -> CommandButton.ICON_PLAYBACK_SPEED
    }

    private fun fmtSpeed(speed: Float): String =
        if (speed == speed.toInt().toFloat()) "${speed.toInt()}.0" else "%.2f".format(Locale.US, speed).trimEnd('0')
}
