package com.baer.hado.feed

import java.time.LocalDate

/*
 * How the People and Money widgets show what their feeds send: the person's own choices on the phone. They
 * leave things out or reorder them; they never add anything, and what Money keeps from a person stays kept.
 */

enum class FeedTextSize(val scale: Float) { SMALL(0.9f), MEDIUM(1f), LARGE(1.15f) }

/** [maxPeople] and [maxLines] are 0 for no limit. [background] is how solid the widget's backdrop is, 0 to 1. */
data class PeopleLook(
    val ask: Boolean = true,
    val owe: Boolean = true,
    val reply: Boolean = true,
    val know: Boolean = true,
    val privateCount: Boolean = true,
    val maxPeople: Int = 0,
    val maxLines: Int = 0,
    val textSize: FeedTextSize = FeedTextSize.MEDIUM,
    val background: Float = 1f
) {
    /** The people to show, and how many more there are. */
    fun people(all: List<TodayPerson>): Pair<List<TodayPerson>, Int> =
        if (maxPeople in 1 until all.size) all.take(maxPeople) to (all.size - maxPeople) else all to 0

    /** One person's lines: the kinds that are on, what to ask first, cut at [maxLines]. */
    fun lines(person: TodayPerson): PersonLines {
        val asks = person.ask.filter {
            when (it.kind) {
                AskKind.ASK -> ask
                AskKind.OWE -> owe
                AskKind.REPLY -> reply
            }
        }
        val knows = if (know) person.know else emptyList()
        val private = if (privateCount) person.privateCount else 0
        if (maxLines <= 0) return PersonLines(asks, knows, private, 0)
        val keptAsk = asks.take(maxLines)
        val keptKnow = knows.take(maxLines - keptAsk.size)
        return PersonLines(keptAsk, keptKnow, private, asks.size + knows.size - keptAsk.size - keptKnow.size)
    }
}

/** [more] counts the lines of the kinds that are on which [PeopleLook.maxLines] cut. */
data class PersonLines(val ask: List<AskLine>, val know: List<String>, val privateCount: Int, val more: Int) {
    val isEmpty: Boolean get() = ask.isEmpty() && know.isEmpty() && privateCount == 0 && more == 0
}

/**
 * [order] is the tabs left to right; [off] are tabs the person switched off; [first] is the tab a widget shows
 * until another is tapped (null: the first one that has something). [comingDays] is 0 for everything Money sends.
 */
data class MoneyLook(
    val order: List<MoneyPart> = MoneyPart.entries,
    val off: Set<MoneyPart> = emptySet(),
    val first: MoneyPart? = null,
    val transfers: Boolean = true,
    val onTheWay: Boolean = true,
    val checks: Boolean = true,
    val coming: Boolean = true,
    val comingDays: Int = 0,
    val checkButtons: Boolean = true,
    val textSize: FeedTextSize = FeedTextSize.MEDIUM,
    val background: Float = 1f
) {
    /** Every part once, in the person's order; parts the saved order does not know yet come last. */
    val fullOrder: List<MoneyPart> get() = (order + MoneyPart.entries).distinct()

    /**
     * The tabs to show. Money's own [hidden] always wins. Switching every tab off shows them all again, so a
     * widget is never left empty by a setting.
     */
    fun tabs(hidden: Set<MoneyPart>): List<MoneyPart> {
        val allowed = fullOrder.filter { it !in hidden }
        return allowed.filter { it !in off }.ifEmpty { allowed }
    }

    /** The rows of Coming up within [comingDays] of [today]. */
    fun coming(rows: List<HomeRow>, today: LocalDate): List<HomeRow> =
        if (comingDays <= 0) rows else rows.filter { !it.on.isAfter(today.plusDays(comingDays.toLong())) }

    /** [part] moved one place left ([by] -1) or right (+1); unchanged at the ends. */
    fun moved(part: MoneyPart, by: Int): MoneyLook {
        val list = fullOrder.toMutableList()
        val from = list.indexOf(part)
        val to = from + by
        if (from < 0 || to !in list.indices) return this
        list.add(to, list.removeAt(from))
        return copy(order = list)
    }
}
