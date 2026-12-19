package pl.radiodrive.app.alarm

import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.TimeZone

/**
 * A scheduled radio recording: [stationName] from [hour]:[minute] for [durationMin] minutes, on
 * [days] (Calendar.DAY_OF_WEEK values; empty = once, at the next occurrence).
 */
data class RecordingSchedule(
    val id: String,
    val stationId: String,
    val stationName: String,
    val streamUrl: String,
    val hour: Int,
    val minute: Int,
    val durationMin: Int,
    val days: Set<Int> = emptySet(),
    val enabled: Boolean = true
) {
    val isRepeating: Boolean get() = days.isNotEmpty()

    fun encode(): JSONObject = JSONObject()
        .put("id", id)
        .put("st", stationId)
        .put("name", stationName)
        .put("url", streamUrl)
        .put("h", hour)
        .put("m", minute)
        .put("dur", durationMin)
        .put("days", JSONArray(days.sorted()))
        .put("on", enabled)

    fun label(): String {
        val time = "%02d:%02d".format(hour, minute)
        val end = (hour * 60 + minute + durationMin) % (24 * 60)
        return "${AlarmConfig.daysLabel(days)} · $time–${"%02d:%02d".format(end / 60, end % 60)}"
    }

    companion object {
        const val MAX_DURATION_MIN = 180

        fun decode(o: JSONObject): RecordingSchedule? {
            val id = o.optString("id").ifBlank { return null }
            val url = o.optString("url").ifBlank { return null }
            val arr = o.optJSONArray("days")
            return RecordingSchedule(
                id = id,
                stationId = o.optString("st"),
                stationName = o.optString("name").ifBlank { "Radio" },
                streamUrl = url,
                hour = o.optInt("h").coerceIn(0, 23),
                minute = o.optInt("m").coerceIn(0, 59),
                durationMin = o.optInt("dur", 60).coerceIn(1, MAX_DURATION_MIN),
                days = if (arr == null) emptySet()
                else (0 until arr.length()).map { arr.optInt(it) }.filter { it in Calendar.SUNDAY..Calendar.SATURDAY }.toSet(),
                enabled = o.optBoolean("on", true)
            )
        }

        fun encodeList(list: List<RecordingSchedule>): JSONArray = JSONArray().apply { list.forEach { put(it.encode()) } }

        fun decodeList(arr: JSONArray?): List<RecordingSchedule> =
            if (arr == null) emptyList() else (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let(::decode) }

        /** Next start strictly after [nowMs], or null when disabled. */
        fun nextStartMs(s: RecordingSchedule, nowMs: Long, tz: TimeZone = TimeZone.getDefault()): Long? =
            if (!s.enabled) null
            else AlarmConfig.nextTriggerMs(AlarmConfig(enabled = true, hour = s.hour, minute = s.minute, days = s.days), nowMs, tz)

        /** The schedule that starts first after [nowMs], with its start time. */
        fun nextOf(list: List<RecordingSchedule>, nowMs: Long, tz: TimeZone = TimeZone.getDefault()): Pair<RecordingSchedule, Long>? =
            list.mapNotNull { s -> nextStartMs(s, nowMs, tz)?.let { s to it } }.minByOrNull { it.second }
    }
}
