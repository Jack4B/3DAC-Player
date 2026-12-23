package pl.radiodrive.app.data

import org.json.JSONArray

/** A part of the Start screen below the player card. The order here is the order of a new phone. */
enum class HomeSection(val titlePl: String, val aboutPl: String) {
    CONTINUE("Kontynuuj", "Ostatnie książki, podcasty, płyty i stacje"),
    LISTEN_NEXT("Słuchaj dalej", "Następny odcinek podcastu"),
    EPISODE_LISTS("Listy odcinków", "Te, które mają włączone „Pokaż na Starcie”"),
    MIX("Miks", "Dobór utworów z Twojej biblioteki"),
    COMMUTE("Dojazd", "Coś na 15–90 minut jazdy"),
    STATIONS("Stacje radiowe", "Ulubione stacje na początku"),
    ALBUMS("Płyty", "Okładki z Twojej biblioteki"),
    RADIO_HISTORY("Ostatnio grane w radiu", "Trzy ostatnie utwory ze stacji"),
    PODCASTS("Skrót do podcastów", "To samo, co karta Podcasty na dole")
}

/** Which parts of the Start screen are shown, and in what order. */
data class HomeLayout(
    val order: List<HomeSection> = HomeSection.entries,
    /** The podcasts shortcut only repeats the tab at the bottom. */
    val hidden: Set<HomeSection> = DEFAULT_HIDDEN
) {
    val visible: List<HomeSection> get() = order.filterNot { it in hidden }

    /** [step] is -1 for up and 1 for down; past the ends nothing changes. */
    fun move(section: HomeSection, step: Int): HomeLayout {
        val from = order.indexOf(section)
        val to = from + step
        if (from < 0 || to !in order.indices) return this
        return copy(order = order.toMutableList().apply { add(to, removeAt(from)) })
    }

    fun show(section: HomeSection, shown: Boolean): HomeLayout = copy(hidden = if (shown) hidden - section else hidden + section)

    fun encodeOrder(): JSONArray = JSONArray(order.map { it.name })

    fun encodeHidden(): JSONArray = JSONArray(hidden.map { it.name })

    companion object {
        val DEFAULT_HIDDEN = setOf(HomeSection.PODCASTS)

        /** Sections added in a later version come after the saved ones; unknown names are left out. */
        fun decode(order: JSONArray?, hidden: JSONArray?): HomeLayout {
            val saved = order?.let { names(it) }.orEmpty()
            return HomeLayout(
                order = saved + HomeSection.entries.filterNot { it in saved },
                hidden = hidden?.let { names(it).toSet() } ?: DEFAULT_HIDDEN
            )
        }

        private fun names(array: JSONArray): List<HomeSection> = (0 until array.length())
            .mapNotNull { i -> HomeSection.entries.firstOrNull { it.name == array.optString(i) } }
            .distinct()
    }
}

/** "Kontynuuj" on the Start screen: one row for everything that can be gone back to. */
object HomeContinue {
    /**
     * [recents] without what the Start screen shows elsewhere ([shownElsewhere]: the player card,
     * the card of the next episode) and without finished books.
     *
     * [book] is the audiobook to offer first; with a [bookNote] it is the next volume of a series
     * and goes to the front. Otherwise it is added only when the history does not reach back to it:
     * one that is missing from the middle was removed by hand.
     */
    fun entries(
        recents: List<RecentPlay>,
        shownElsewhere: Set<String>,
        finishedBooks: Set<String>,
        book: RecentPlay?,
        bookNote: String
    ): List<RecentPlay> {
        val known = recents.any { it.id == book?.id }
        val row = recents.filterNot { it.id in shownElsewhere || (it.kind == RecentKind.AUDIOBOOK && it.audiobookId in finishedBooks) }
        if (book == null || book.id in shownElsewhere) return row
        return when {
            bookNote.isNotBlank() -> listOf(book.copy(subtitle = bookNote)) + row.filterNot { it.id == book.id }
            known || book.playedAtMs <= 0L -> row
            recents.all { it.playedAtMs > book.playedAtMs } -> row + book
            else -> row
        }
    }
}
