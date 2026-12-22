package pl.radiodrive.app.util

/** The Polish noun form for [n]: 1 utwór, 2 utwory, 5 utworów, 12 utworów, 22 utwory. */
fun pluralForm(n: Int, one: String, few: String, many: String): String {
    val abs = kotlin.math.abs(n)
    return when {
        abs == 1 -> one
        abs % 10 in 2..4 && abs % 100 !in 12..14 -> few
        else -> many
    }
}

/** "5 utworów": the number with its noun. */
fun plural(n: Int, one: String, few: String, many: String): String = "$n ${pluralForm(n, one, few, many)}"
