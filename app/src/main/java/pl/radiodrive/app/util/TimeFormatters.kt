package pl.radiodrive.app.util

import java.util.Locale

/**
 * Unified audiobook / track time formatters.
 * Guarantees hours:minutes:seconds (H:MM:SS) for anything >= 1 hour — never e.g. "850:00" or "850 min".
 */
object TimeFormatters {

    /**
     * Seekbar, chapter duration, and bookmark timestamps:
     * - Under 1 hour: "M:SS" (e.g. "4:08", "42:15")
     * - 1 hour or more: "H:MM:SS" (e.g. "1:02:05", "14:10:00")
     */
    fun formatTimestamp(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val hours = totalSec / 3600L
        val minutes = (totalSec % 3600L) / 60L
        val seconds = totalSec % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%d:%02d", minutes, seconds)
        }
    }

    /**
     * Seconds countdown formatter (sleep timer, ad-skip timer):
     * - Under 1 hour: "M:SS"
     * - 1 hour or more: "H:MM:SS"
     */
    fun formatSeconds(totalSeconds: Int): String = formatTimestamp(totalSeconds.coerceAtLeast(0) * 1000L)

    /**
     * Human-readable remaining duration with hours, minutes, and seconds:
     * e.g. "14h 10m 05s", "42m 18s", "35s".
     * Optionally adjusts for current audiobook playback speed (Voice style).
     */
    fun formatRemainingHms(ms: Long, playbackSpeed: Float = 1.0f): String {
        val safeSpeed = playbackSpeed.coerceIn(0.5f, 3.0f)
        val adjustedMs = (ms.coerceAtLeast(0L) / safeSpeed).toLong()
        val totalSec = adjustedMs / 1000L
        val hours = totalSec / 3600L
        val minutes = (totalSec % 3600L) / 60L
        val seconds = totalSec % 60L
        return when {
            hours > 0L -> String.format(Locale.US, "%dh %02dm %02ds", hours, minutes, seconds)
            minutes > 0L -> String.format(Locale.US, "%dm %02ds", minutes, seconds)
            else -> String.format(Locale.US, "%ds", seconds)
        }
    }

    /**
     * Compact card label for audiobook grid tiles:
     * e.g. "14h 10m" or "42m 15s" (never "850m").
     */
    fun formatCompactRemaining(ms: Long, playbackSpeed: Float = 1.0f): String {
        val safeSpeed = playbackSpeed.coerceIn(0.5f, 3.0f)
        val adjustedMs = (ms.coerceAtLeast(0L) / safeSpeed).toLong()
        val totalSec = adjustedMs / 1000L
        val hours = totalSec / 3600L
        val minutes = (totalSec % 3600L) / 60L
        val seconds = totalSec % 60L
        return when {
            hours > 0L -> String.format(Locale.US, "%dh %02dm", hours, minutes)
            minutes > 0L -> String.format(Locale.US, "%dm %02ds", minutes, seconds)
            else -> String.format(Locale.US, "%ds", seconds)
        }
    }
}
