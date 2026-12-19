package pl.radiodrive.app.alarm

import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.TimeZone

enum class AlarmSource(val code: String, val label: String) {
    LAST_STATION("last", "Ostatnia stacja"),
    STATION("station", "Wybrana stacja"),
    PLAYLIST("playlist", "Playlista"),
    RESUME("resume", "Wznów ostatnie");

    companion object {
        fun of(code: String?) = entries.firstOrNull { it.code == code } ?: LAST_STATION
    }
}

/**
 * Wake-up alarm. [days] holds Calendar.DAY_OF_WEEK values (MONDAY..SUNDAY); empty means a one-off
 * alarm at the next [hour]:[minute].
 */
data class AlarmConfig(
    val enabled: Boolean = false,
    val hour: Int = 7,
    val minute: Int = 0,
    val days: Set<Int> = setOf(Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY, Calendar.THURSDAY, Calendar.FRIDAY),
    val source: AlarmSource = AlarmSource.LAST_STATION,
    val stationId: String = "",
    val playlistId: String = "",
    val fadeInSec: Int = 60
) {
    val isRepeating: Boolean get() = days.isNotEmpty()

    fun encode(): String = JSONObject()
        .put("enabled", enabled)
        .put("hour", hour)
        .put("minute", minute)
        .put("days", JSONArray(days.sorted()))
        .put("source", source.code)
        .put("station", stationId)
        .put("playlist", playlistId)
        .put("fade", fadeInSec)
        .toString()

    companion object {
        val DAY_ORDER = listOf(
            Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY, Calendar.THURSDAY,
            Calendar.FRIDAY, Calendar.SATURDAY, Calendar.SUNDAY
        )
        val DAY_SHORT = listOf("Pn", "Wt", "Śr", "Cz", "Pt", "So", "Nd")

        fun decode(raw: String?): AlarmConfig {
            if (raw.isNullOrBlank()) return AlarmConfig()
            return runCatching {
                val o = JSONObject(raw)
                val arr = o.optJSONArray("days")
                val days = if (arr == null) AlarmConfig().days
                else (0 until arr.length()).map { arr.optInt(it) }.filter { it in Calendar.SUNDAY..Calendar.SATURDAY }.toSet()
                AlarmConfig(
                    enabled = o.optBoolean("enabled", false),
                    hour = o.optInt("hour", 7).coerceIn(0, 23),
                    minute = o.optInt("minute", 0).coerceIn(0, 59),
                    days = days,
                    source = AlarmSource.of(o.optString("source")),
                    stationId = o.optString("station"),
                    playlistId = o.optString("playlist"),
                    fadeInSec = o.optInt("fade", 60).coerceIn(0, 300)
                )
            }.getOrDefault(AlarmConfig())
        }

        /** Next wall-clock trigger strictly after [nowMs], or null when the alarm is off. */
        fun nextTriggerMs(config: AlarmConfig, nowMs: Long, tz: TimeZone = TimeZone.getDefault()): Long? {
            if (!config.enabled) return null
            val cal = Calendar.getInstance(tz).apply {
                timeInMillis = nowMs
                set(Calendar.HOUR_OF_DAY, config.hour)
                set(Calendar.MINUTE, config.minute)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            repeat(8) {
                if (cal.timeInMillis > nowMs && (config.days.isEmpty() || cal.get(Calendar.DAY_OF_WEEK) in config.days)) {
                    return cal.timeInMillis
                }
                cal.add(Calendar.DAY_OF_MONTH, 1)
                cal.set(Calendar.HOUR_OF_DAY, config.hour)
                cal.set(Calendar.MINUTE, config.minute)
            }
            return null
        }

        fun daysLabel(days: Set<Int>): String = when {
            days.isEmpty() -> "Jednorazowo"
            days.size == 7 -> "Codziennie"
            days == DAY_ORDER.take(5).toSet() -> "Dni robocze"
            days == setOf(Calendar.SATURDAY, Calendar.SUNDAY) -> "Weekend"
            else -> DAY_ORDER.indices.filter { DAY_ORDER[it] in days }.joinToString(", ") { DAY_SHORT[it] }
        }
    }
}
