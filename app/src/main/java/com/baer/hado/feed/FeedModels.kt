package com.baer.hado.feed

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * What the People and Money widgets show, read from each app's GET /api/widget (docs/WIDGET-FEEDS.md).
 * Parsed by hand from JSON: a missing or odd field drops that field or row, never the whole widget.
 */
data class PeopleFeed(val date: LocalDate?, val people: List<TodayPerson>)

data class TodayPerson(
    val id: String,
    val name: String,
    val at: Instant?,
    val event: String?,
    /** What to know before seeing them. */
    val know: List<String>,
    /** What to ask, what you owe them, and mail they wait on. */
    val ask: List<AskLine>,
    /** Facts marked sensitive: the feed sends only how many there are. */
    val privateCount: Int
)

data class AskLine(val kind: AskKind, val text: String)

enum class AskKind { ASK, OWE, REPLY }

data class MoneyFeed(val worth: WorthFeed?, val portfolio: PortfolioFeed?)

/** Amounts are in cents. */
data class WorthFeed(
    val net: Long,
    val assets: Long,
    val debts: Long,
    val points: List<WorthPoint>,
    val groups: List<WorthGroup>
)

data class WorthPoint(val on: LocalDate, val net: Long)

data class WorthGroup(val name: String, val value: Long, val owed: Boolean)

data class PortfolioFeed(
    val value: Long,
    val dayChange: Long?,
    val dayPct: Double?,
    val gain: Long?,
    val gainPct: Double?,
    val positions: List<PositionFeed>,
    val more: Int
)

data class PositionFeed(val ticker: String?, val name: String, val value: Long, val dayPct: Double?)

/** Net worth now against an earlier day. */
data class WorthChange(val amount: Long, val pct: Double?, val since: LocalDate)

object FeedParser {
    const val MAX_PEOPLE = 25
    const val MAX_LINES = 3
    const val MAX_POSITIONS = 25
    const val MAX_GROUPS = 12
    private const val MAX_TEXT = 140

    private val ID = Regex("[0-9a-fA-F-]{1,64}")

    /** Null when [json] is not a People feed. */
    fun people(json: String): PeopleFeed? {
        val root = root(json) ?: return null
        val rows = root.array("people") ?: return null
        val people = rows.mapNotNull { it.obj() }.mapNotNull { p ->
            val id = p.text("id")?.takeIf { ID.matches(it) } ?: return@mapNotNull null
            val name = p.text("name") ?: return@mapNotNull null
            TodayPerson(
                id = id,
                name = name,
                at = p.text("at")?.let { runCatching { java.time.OffsetDateTime.parse(it).toInstant() }.getOrNull() },
                event = p.text("event"),
                know = p.array("know").orEmpty().mapNotNull { it.obj()?.text("text") }.take(MAX_LINES),
                ask = p.array("ask").orEmpty().mapNotNull { it.obj() }.mapNotNull { line ->
                    val text = line.text("text") ?: return@mapNotNull null
                    val kind = when (line.text("kind")) {
                        "owe" -> AskKind.OWE
                        "reply" -> AskKind.REPLY
                        else -> AskKind.ASK
                    }
                    AskLine(kind, text)
                }.take(MAX_LINES),
                privateCount = p.long("private")?.coerceIn(0, 99)?.toInt() ?: 0
            )
        }
        // In the order you meet them; people without a time last.
        val ordered = people.sortedWith(compareBy<TodayPerson, Instant?>(nullsLast()) { it.at }.thenBy { it.name.lowercase() })
        return PeopleFeed(root.day("date"), ordered.take(MAX_PEOPLE))
    }

    /** Null when [json] is not a Money feed. */
    fun money(json: String): MoneyFeed? {
        val root = root(json) ?: return null
        val worth = root["worth"].obj()?.let { w ->
            WorthFeed(
                net = w.long("net") ?: return@let null,
                assets = w.long("assets") ?: 0,
                debts = w.long("debts") ?: 0,
                points = w.array("points").orEmpty().mapNotNull { it.obj() }.mapNotNull { p ->
                    WorthPoint(p.day("on") ?: return@mapNotNull null, p.long("net") ?: return@mapNotNull null)
                }.sortedBy { it.on },
                groups = w.array("groups").orEmpty().mapNotNull { it.obj() }.mapNotNull { g ->
                    WorthGroup(
                        g.text("name") ?: return@mapNotNull null,
                        g.long("value") ?: return@mapNotNull null,
                        g.flag("owed")
                    )
                }.take(MAX_GROUPS)
            )
        }
        val portfolio = root["portfolio"].obj()?.let { p ->
            val positions = p.array("positions").orEmpty().mapNotNull { it.obj() }.mapNotNull { x ->
                PositionFeed(
                    ticker = x.text("ticker"),
                    name = x.text("name") ?: x.text("ticker") ?: return@mapNotNull null,
                    value = x.long("value") ?: return@mapNotNull null,
                    dayPct = x.number("dayPct")
                )
            }
            PortfolioFeed(
                value = p.long("value") ?: return@let null,
                dayChange = p.long("dayChange"),
                dayPct = p.number("dayPct"),
                gain = p.long("gain"),
                gainPct = p.number("gainPct"),
                positions = positions.take(MAX_POSITIONS),
                more = (p.long("more") ?: 0).coerceIn(0, 9999).toInt() + (positions.size - MAX_POSITIONS).coerceAtLeast(0)
            )
        }
        return if (worth == null && portfolio == null) null else MoneyFeed(worth, portfolio)
    }

    /** Change of the net worth over about [days] days, or since the first saved day when there are fewer. */
    fun change(worth: WorthFeed, days: Long = 30): WorthChange? {
        val last = worth.points.lastOrNull() ?: return null
        val from = last.on.minus(days, ChronoUnit.DAYS)
        val base = worth.points.lastOrNull { it.on <= from } ?: worth.points.first()
        if (base.on == last.on) return null
        val amount = worth.net - base.net
        return WorthChange(amount, if (base.net > 0) amount.toDouble() / base.net else null, base.on)
    }

    private fun root(json: String): JsonObject? =
        runCatching { JsonParser.parseString(json) }.getOrNull().obj()?.takeIf { it.long("v") == 1L }

    private fun JsonElement?.obj(): JsonObject? = this?.takeIf { it.isJsonObject }?.asJsonObject
    private fun JsonObject.array(key: String) = this[key]?.takeIf { it.isJsonArray }?.asJsonArray?.toList()
    private fun JsonObject.primitive(key: String) = this[key]?.takeIf { it.isJsonPrimitive }?.asJsonPrimitive
    private fun JsonObject.text(key: String): String? = primitive(key)?.takeIf { it.isString }?.asString
        ?.replace(Regex("\\s+"), " ")?.trim()?.takeIf { it.isNotEmpty() }
        ?.let { if (it.length > MAX_TEXT) it.take(MAX_TEXT - 1).trimEnd() + "\u2026" else it }
    private fun JsonObject.number(key: String): Double? =
        primitive(key)?.takeIf { it.isNumber }?.asDouble?.takeIf { it.isFinite() }
    private fun JsonObject.long(key: String): Long? = number(key)?.let { Math.round(it) }
    private fun JsonObject.flag(key: String): Boolean = primitive(key)?.takeIf { it.isBoolean }?.asBoolean == true
    private fun JsonObject.day(key: String): LocalDate? =
        text(key)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
}
