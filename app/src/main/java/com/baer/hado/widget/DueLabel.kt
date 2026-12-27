package com.baer.hado.widget

import com.baer.hado.almondia.AgendaGroup
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/** How a due date is drawn on a row: a red pill when late, a pill for a time of day, plain words for a day. */
internal enum class DueKind { LATE, TIME, PLAIN }

internal data class DueLabel(val kind: DueKind, val text: String)

/** The words a due date is written with. An interface so the rules below are tested without Android. */
internal interface DueWords {
    fun daysAgo(days: Long): String
    val yesterday: String
    val today: String
    val tomorrow: String
    fun todayAt(time: String): String
    fun tomorrowAt(time: String): String
    fun inDays(days: Long): String
}

internal object DueLabels {

    /**
     * What a row says about its due date, or null when there is nothing to add.
     *
     * [section] is the agenda group the row stands in, or null in the by-list layout. A row under Today or
     * Tomorrow does not repeat the day: it shows the time when it has one and nothing otherwise. Without a
     * group above it, a time today stands alone and any other day is named.
     */
    fun of(
        today: LocalDate,
        dueDate: LocalDate?,
        dueTime: LocalDateTime?,
        overdue: Boolean,
        section: AgendaGroup?,
        clock: (LocalDateTime) -> String,
        shortDate: (LocalDate) -> String,
        words: DueWords
    ): DueLabel? {
        val day = dueTime?.toLocalDate() ?: dueDate ?: return null
        val diff = ChronoUnit.DAYS.between(today, day)
        val time = dueTime?.let(clock)
        val underToday = section == AgendaGroup.TODAY
        val underTomorrow = section == AgendaGroup.TOMORROW
        val text: String? = when {
            diff < -1L -> words.daysAgo(-diff)
            diff == -1L -> words.yesterday
            diff == 0L -> when {
                time != null -> if (underToday || section == null) time else words.todayAt(time)
                underToday -> null
                else -> words.today
            }
            diff == 1L -> when {
                time != null -> if (underTomorrow) time else words.tomorrowAt(time)
                underTomorrow -> null
                else -> words.tomorrow
            }
            diff <= 7L -> words.inDays(diff)
            else -> shortDate(day)
        }
        if (text == null) return null
        val kind = when {
            overdue -> DueKind.LATE
            time != null && (diff == 0L || diff == 1L) -> DueKind.TIME
            else -> DueKind.PLAIN
        }
        return DueLabel(kind, text)
    }
}
