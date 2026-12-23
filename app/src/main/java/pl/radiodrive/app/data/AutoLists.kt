package pl.radiodrive.app.data

import org.json.JSONArray
import org.json.JSONObject

/** What a list that fills itself takes, from the podcasts one follows. Finished episodes are never on it. */
data class EpisodeRule(
    /** Only this group of podcasts; blank = not chosen by group. */
    val group: String = "",
    /** Only these podcasts; empty together with a blank [group] = all of them. */
    val feeds: List<String> = emptyList(),
    /** Not longer than this; 0 = of any length. */
    val maxMinutes: Int = 0,
    /** Published in this many last days; 0 = whenever. */
    val days: Int = 0,
    val order: Order = Order.NEWEST,
    /** Taken off by hand ("Ukryj na tej liście"). */
    val hidden: List<String> = emptyList()
) {
    enum class Order(val titlePl: String) { NEWEST("Od najnowszych"), OLDEST("Od najstarszych"), SHORTEST("Od najkrótszych") }
}

object AutoLists {
    const val MAX_EPISODES = 50
    private const val MAX_HIDDEN = 500
    private const val DAY_MS = 24L * 60 * 60 * 1000
    val MINUTE_CHOICES = listOf(0, 20, 40, 60, 90)
    val DAY_CHOICES = listOf(0, 7, 30)

    /** The podcasts [rule] takes from. */
    fun sources(rule: EpisodeRule, subs: List<PodcastSubscription>, extras: ExtrasSettings): List<PodcastSubscription> = when {
        rule.feeds.isNotEmpty() -> subs.filter { it.feedUrl in rule.feeds }
        rule.group.isNotBlank() -> PodcastGroups.inGroup(subs, rule.group, extras)
        else -> subs
    }

    /** Everything that fits but the length, which not every podcast gives. */
    private fun fitting(
        rule: EpisodeRule, subs: List<PodcastSubscription>, feeds: Map<String, PodcastFeed>, extras: ExtrasSettings, progress: Map<String, Long>, nowMs: Long
    ): List<QueuedEpisode> {
        val hidden = rule.hidden.toSet()
        return sources(rule, subs, extras).flatMap { sub ->
            val feed = feeds[sub.feedUrl] ?: return@flatMap emptyList()
            val merged = PodcastLibrary.mergeSubscription(sub, feed.subscription)
            feed.episodes.filter { ep ->
                ep.audioUrl !in hidden && progress[ep.audioUrl] != PodcastCodec.FINISHED && !ep.isUpcoming(nowMs) &&
                    (rule.days <= 0 || ep.pubDateMs > nowMs - rule.days * DAY_MS)
            }.map { QueuedEpisode(merged, it) }
        }.distinctBy { it.audioUrl }
    }

    private fun shortEnough(rule: EpisodeRule, q: QueuedEpisode) = rule.maxMinutes <= 0 || q.episode.durationMs in 1..rule.maxMinutes * 60_000L

    fun build(
        rule: EpisodeRule, subs: List<PodcastSubscription>, feeds: Map<String, PodcastFeed>, extras: ExtrasSettings, progress: Map<String, Long>, nowMs: Long
    ): List<QueuedEpisode> {
        val all = fitting(rule, subs, feeds, extras, progress, nowMs).filter { shortEnough(rule, it) }
        return when (rule.order) {
            EpisodeRule.Order.NEWEST -> all.sortedByDescending { it.episode.pubDateMs }
            EpisodeRule.Order.OLDEST -> all.sortedBy { it.episode.pubDateMs }
            // those of unknown length last, the newer first among equals
            EpisodeRule.Order.SHORTEST -> all.sortedWith(
                compareBy<QueuedEpisode> { it.episode.durationMs.takeIf { ms -> ms > 0L } ?: Long.MAX_VALUE }.thenByDescending { it.episode.pubDateMs }
            )
        }.take(MAX_EPISODES)
    }

    /** Left out only because their length is not known, when the rule sets one. */
    fun ofUnknownLength(
        rule: EpisodeRule, subs: List<PodcastSubscription>, feeds: Map<String, PodcastFeed>, extras: ExtrasSettings, progress: Map<String, Long>, nowMs: Long
    ): Int = if (rule.maxMinutes <= 0) 0 else fitting(rule, subs, feeds, extras, progress, nowMs).count { it.episode.durationMs <= 0L }

    /** [lists] with their episodes: those with a rule get what fits it now. */
    fun fill(
        lists: List<EpisodeList>, subs: List<PodcastSubscription>, feeds: Map<String, PodcastFeed>, extras: ExtrasSettings, progress: Map<String, Long>, nowMs: Long
    ): List<EpisodeList> = lists.map { list ->
        list.rule?.let { list.copy(episodes = build(it, subs, feeds, extras, progress, nowMs)) } ?: list
    }

    fun hide(rule: EpisodeRule, audioUrl: String): EpisodeRule = rule.copy(hidden = (rule.hidden - audioUrl + audioUrl).takeLast(MAX_HIDDEN))

    /** The rule in a few words: "Historia · do 40 min · z 30 dni · od najnowszych". */
    fun describe(rule: EpisodeRule, subs: List<PodcastSubscription>): String = listOf(
        when {
            rule.feeds.isNotEmpty() -> {
                val titles = subs.filter { it.feedUrl in rule.feeds }.map { it.title }
                if (titles.size in 1..2) titles.joinToString(" i ") else "wybrane podcasty (${titles.size})"
            }
            rule.group.isNotBlank() -> "grupa ${rule.group}"
            else -> "wszystkie podcasty"
        },
        if (rule.maxMinutes > 0) "do ${rule.maxMinutes} min" else "",
        if (rule.days > 0) "z ${rule.days} dni" else "",
        rule.order.titlePl.replaceFirstChar { it.lowercase() }
    ).filter { it.isNotEmpty() }.joinToString(" · ")

    fun encode(rule: EpisodeRule): JSONObject = JSONObject()
        .put("g", rule.group).put("f", JSONArray(rule.feeds)).put("m", rule.maxMinutes).put("d", rule.days).put("o", rule.order.name).put("h", JSONArray(rule.hidden))

    private fun strings(arr: JSONArray?): List<String> = (0 until (arr?.length() ?: 0)).mapNotNull { arr?.optString(it)?.takeIf { s -> s.isNotBlank() } }

    fun decode(o: JSONObject?): EpisodeRule? = o?.let {
        EpisodeRule(
            group = it.optString("g"),
            feeds = strings(it.optJSONArray("f")),
            maxMinutes = it.optInt("m").coerceAtLeast(0),
            days = it.optInt("d").coerceAtLeast(0),
            order = EpisodeRule.Order.entries.firstOrNull { e -> e.name == it.optString("o") } ?: EpisodeRule.Order.NEWEST,
            hidden = strings(it.optJSONArray("h")).takeLast(MAX_HIDDEN)
        )
    }
}
