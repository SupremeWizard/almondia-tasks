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

/** [homeSent] is false for a Money version from before the Home view: its answer has no "home" at all. */
data class MoneyFeed(
    val worth: WorthFeed?,
    val portfolio: PortfolioFeed?,
    val home: HomeFeed? = null,
    val homeSent: Boolean = false,
    val cards: CardsFeed? = null,
    /** False for a Money version from before the Cards view. */
    val cardsSent: Boolean = false,
    /** Parts Money keeps from this person on purpose. Their tabs are not shown, and nothing of them is kept. */
    val hidden: Set<MoneyPart> = emptySet()
)

/** The parts of Money's answer, by the names Money uses for them. */
enum class MoneyPart(val key: String) { HOME("home"), WORTH("worth"), PORTFOLIO("portfolio"), CARDS("cards") }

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

/** Money's Home page for a phone: the checking balance, how far it holds, and what is coming up. */
data class HomeFeed(
    val checking: String?,
    val balance: Long,
    val at: Instant?,
    /** How many days ahead Money looks. */
    val horizon: Int?,
    /** The least the checking account should hold. */
    val minimum: Long?,
    val lowest: HomePoint?,
    val needsTransfer: Boolean,
    /** The lowest balance of each day ahead. */
    val points: List<HomePoint>,
    val transfers: List<HomeTransfer>,
    val onTheWay: List<HomeArrival>,
    val coming: List<HomeRow>,
    val more: Int,
    /** How many things Money wants looked at; the feed sends only the count. */
    val attention: Int,
    /** Checks written and not cashed yet. Null from a Money version without checks. */
    val checks: ChecksFeed? = null
)

/** [total] and [count] cover every uncashed check; [out] holds the first few of them. */
data class ChecksFeed(val total: Long, val count: Int, val out: List<CheckFeed>)

/**
 * One check that has not been cashed. [stale] is Money's word for one out for a long time; [account] is the name of
 * the account it was written from, null from a Money version that does not say.
 */
data class CheckFeed(
    val payee: String?,
    val amount: Long,
    val writtenOn: LocalDate?,
    val expectedOn: LocalDate?,
    val number: String?,
    val stale: Boolean,
    val account: String? = null
)

data class HomePoint(val on: LocalDate, val amount: Long)

/** A transfer Money suggests, still to be made. */
data class HomeTransfer(val from: String, val amount: Long, val sendOn: LocalDate?, val neededOn: LocalDate?, val late: Boolean)

/** A transfer already sent that has not reached checking. */
data class HomeArrival(val from: String, val amount: Long, val expectedOn: LocalDate?, val overdue: Boolean)

/** One payment or deposit ahead. [amount] is negative for money out; [balance] is what checking holds after it. */
data class HomeRow(
    val on: LocalDate,
    val label: String,
    val amount: Long,
    val balance: Long?,
    val transfer: Boolean,
    val estimate: Boolean
)

/** Money's Cards page for a phone: what is owed on the credit cards, each card, and the latest charges. */
data class CardsFeed(
    val asOf: LocalDate?,
    val owed: Long,
    val pending: Long,
    val pendingCount: Int,
    /** Spent this month so far, and last month up to the same day. */
    val month: Long?,
    val lastMonth: Long?,
    val cards: List<CardFeed>,
    val recent: List<ChargeFeed>,
    val more: Int
)

/** [last4] is never more than four digits; anything else in the feed is dropped. */
data class CardFeed(
    val name: String,
    val last4: String?,
    val balance: Long?,
    val pending: Long,
    val statement: Long?,
    val dueOn: LocalDate?,
    val month: Long?
)

/** [amount] is negative for a charge. [card] says which card: its last four digits, or its name. */
data class ChargeFeed(
    val on: LocalDate,
    val label: String,
    val amount: Long,
    val kind: ChargeKind,
    val pending: Boolean,
    val card: String?
)

enum class ChargeKind { CHARGE, REFUND, PAYMENT }

data class PositionFeed(val ticker: String?, val name: String, val value: Long, val dayPct: Double?)

/** Net worth now against an earlier day. */
data class WorthChange(val amount: Long, val pct: Double?, val since: LocalDate)

object FeedParser {
    const val MAX_PEOPLE = 25
    const val MAX_LINES = 3
    const val MAX_POSITIONS = 25
    const val MAX_GROUPS = 12
    const val MAX_POINTS = 120
    const val MAX_TRANSFERS = 5
    const val MAX_COMING = 25
    const val MAX_CHECKS = 10
    const val MAX_CARDS = 12
    const val MAX_CHARGES = 25
    private const val MAX_TEXT = 140

    private val ID = Regex("[0-9a-fA-F-]{1,64}")
    private val LAST4 = Regex("[0-9]{1,4}")
    private val CHECK_NUMBER = Regex("[0-9]{1,10}")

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
        val home = root["home"].obj()?.let { homePart(it) }
        val cards = root["cards"].obj()?.let { cardsPart(it) }
        // Money decides who sees what. A part it names here is dropped even if an answer should still carry it.
        val hidden = root.array("hidden").orEmpty()
            .mapNotNull { e -> e.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString }
            .mapNotNull { name -> MoneyPart.entries.firstOrNull { it.key == name } }
            .toSet()
        return if (worth == null && portfolio == null && home == null && cards == null && hidden.isEmpty()) null
        else MoneyFeed(
            worth.takeUnless { MoneyPart.WORTH in hidden }, portfolio.takeUnless { MoneyPart.PORTFOLIO in hidden },
            home.takeUnless { MoneyPart.HOME in hidden }, homeSent = root.has("home"),
            cards = cards.takeUnless { MoneyPart.CARDS in hidden }, cardsSent = root.has("cards"), hidden = hidden
        )
    }

    private fun cardsPart(c: JsonObject): CardsFeed? {
        val recent = c.array("recent").orEmpty().mapNotNull { it.obj() }.mapNotNull { r ->
            val amount = r.long("amount") ?: return@mapNotNull null
            ChargeFeed(
                on = r.day("on") ?: return@mapNotNull null,
                label = r.text("label") ?: return@mapNotNull null,
                amount = amount,
                kind = when (r.text("kind")) {
                    "payment" -> ChargeKind.PAYMENT
                    "refund" -> ChargeKind.REFUND
                    "charge" -> ChargeKind.CHARGE
                    else -> if (amount < 0) ChargeKind.CHARGE else ChargeKind.REFUND
                },
                pending = r.flag("pending"),
                // Which card: its last four digits, or its name.
                card = r.text("card")?.takeIf { it.hasNoLongNumber() }
            )
        }
        return CardsFeed(
            asOf = c.day("asOf"),
            owed = c.long("owed") ?: return null,
            pending = c.long("pending") ?: 0,
            pendingCount = (c.long("pendingCount") ?: 0).coerceIn(0, 999).toInt(),
            month = c.long("month"),
            lastMonth = c.long("lastMonth"),
            cards = c.array("cards").orEmpty().mapNotNull { it.obj() }.mapNotNull { x ->
                val last4 = x.text("last4")?.takeIf { LAST4.matches(it) }
                CardFeed(
                    name = x.text("name")?.takeIf { it.hasNoLongNumber() } ?: last4 ?: return@mapNotNull null,
                    last4 = last4,
                    balance = x.long("balance"),
                    pending = x.long("pending") ?: 0,
                    statement = x.long("statement"),
                    dueOn = x.day("dueOn"),
                    month = x.long("month")
                )
            }.take(MAX_CARDS),
            recent = recent.take(MAX_CHARGES),
            more = (c.long("more") ?: 0).coerceIn(0, 9999).toInt() + (recent.size - MAX_CHARGES).coerceAtLeast(0)
        )
    }

    private fun homePart(h: JsonObject): HomeFeed? {
        val checking = h["checking"].obj() ?: return null
        val coming = h.array("coming").orEmpty().mapNotNull { it.obj() }.mapNotNull { r ->
            HomeRow(
                on = r.day("on") ?: return@mapNotNull null,
                label = r.text("label") ?: return@mapNotNull null,
                amount = r.long("amount") ?: return@mapNotNull null,
                balance = r.long("balance"),
                transfer = r.text("kind") == "transfer",
                estimate = r.flag("estimate")
            )
        }
        return HomeFeed(
            checking = checking.text("name"),
            balance = checking.long("balance") ?: return null,
            at = checking.text("at")?.let { runCatching { java.time.OffsetDateTime.parse(it).toInstant() }.getOrNull() },
            horizon = h.long("horizon")?.takeIf { it in 1..730 }?.toInt(),
            minimum = h.long("minimum"),
            lowest = h["lowest"].obj()?.let { l ->
                HomePoint(l.day("on") ?: return@let null, l.long("amount") ?: return@let null)
            },
            needsTransfer = h.flag("needsTransfer"),
            points = h.array("points").orEmpty().mapNotNull { it.obj() }.mapNotNull { p ->
                HomePoint(p.day("on") ?: return@mapNotNull null, p.long("low") ?: return@mapNotNull null)
            }.sortedBy { it.on }.take(MAX_POINTS),
            transfers = h.array("transfers").orEmpty().mapNotNull { it.obj() }.mapNotNull { t ->
                HomeTransfer(
                    from = t.text("from") ?: return@mapNotNull null,
                    amount = t.long("amount") ?: return@mapNotNull null,
                    sendOn = t.day("sendOn"),
                    neededOn = t.day("neededOn"),
                    late = t.flag("late")
                )
            }.take(MAX_TRANSFERS),
            onTheWay = h.array("onTheWay").orEmpty().mapNotNull { it.obj() }.mapNotNull { t ->
                HomeArrival(
                    from = t.text("from") ?: return@mapNotNull null,
                    amount = t.long("amount") ?: return@mapNotNull null,
                    expectedOn = t.day("expectedOn"),
                    overdue = t.flag("overdue")
                )
            }.take(MAX_TRANSFERS),
            coming = coming.take(MAX_COMING),
            more = (h.long("more") ?: 0).coerceIn(0, 9999).toInt() + (coming.size - MAX_COMING).coerceAtLeast(0),
            attention = (h.long("attention") ?: 0).coerceIn(0, 99).toInt(),
            checks = h["checks"].obj()?.let { checksPart(it) }
        )
    }

    private fun checksPart(k: JsonObject): ChecksFeed {
        val out = k.array("out").orEmpty().mapNotNull { it.obj() }.mapNotNull { c ->
            CheckFeed(
                payee = c.text("payee")?.takeIf { it.hasNoLongNumber() },
                amount = c.long("amount")?.let { Math.abs(it) }?.takeIf { it > 0 } ?: return@mapNotNull null,
                writtenOn = c.day("writtenOn"),
                expectedOn = c.day("expectedOn"),
                number = c.text("number")?.takeIf { CHECK_NUMBER.matches(it) },
                stale = c.flag("stale"),
                account = c.text("account")?.takeIf { it.hasNoLongNumber() }
            )
        }
        return ChecksFeed(
            total = k.long("total")?.let { Math.abs(it) } ?: out.sumOf { it.amount },
            // Never fewer than the rows that came with it.
            count = (k.long("count") ?: 0).coerceIn(out.size.toLong(), 999).toInt(),
            out = out.take(MAX_CHECKS)
        )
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

    /** A card's name may hold a few digits; a text with eight or more could be a card number and is not shown. */
    private fun String.hasNoLongNumber(): Boolean = count { it.isDigit() } < 8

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
