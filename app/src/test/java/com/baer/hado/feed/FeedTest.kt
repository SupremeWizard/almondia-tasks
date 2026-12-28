package com.baer.hado.feed

import com.baer.hado.widget.MoneyView
import com.baer.hado.widget.TileKind
import com.baer.hado.widget.TileLooks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.time.LocalDate

class FeedTest {

    // --- People ---

    @Test
    fun `people come in meeting order with their lines`() {
        val feed = FeedParser.people(
            """{"v":1,"date":"2026-01-15","people":[
              {"id":"b-2","name":"Zoe","know":[{"text":"no time"}]},
              {"id":"a-1","name":"Sam","at":"2026-01-15T14:00:00-08:00","ask":[{"kind":"owe","text":"The map"},{"kind":"reply","text":"Dinner"}]},
              {"id":"c-3","name":"Dana","at":"2026-01-15T17:30:00Z","event":"Coffee","ask":[{"kind":"ask","text":"The  move"}],"private":2}]}"""
        )!!
        assertEquals(listOf("Dana", "Sam", "Zoe"), feed.people.map { it.name })
        assertEquals(LocalDate.of(2026, 1, 15), feed.date)
        assertEquals(AskLine(AskKind.ASK, "The move"), feed.people[0].ask.single())
        assertEquals(2, feed.people[0].privateCount)
        assertEquals(listOf(AskKind.OWE, AskKind.REPLY), feed.people[1].ask.map { it.kind })
    }

    @Test
    fun `a broken row is dropped, not the feed`() {
        val feed = FeedParser.people(
            """{"v":1,"people":[{"id":"../settings","name":"Bad id"},{"name":"No id"},{"id":"a1"},7,null,
              {"id":"a2","name":"Fine","at":"soon","ask":[{"kind":"x"},{"text":5},{"text":"ok"}],"know":"none","private":-3}]}"""
        )!!
        val person = feed.people.single()
        assertEquals("Fine", person.name)
        assertNull(person.at)
        assertEquals("ok", person.ask.single().text)
        assertTrue(person.know.isEmpty())
        assertEquals(0, person.privateCount)
    }

    @Test
    fun `long feeds and texts are cut`() {
        val rows = (1..80).joinToString(",") { i ->
            """{"id":"$i","name":"P$i","know":[${(1..9).joinToString(",") { "{\"text\":\"${"x".repeat(400)}\"}" }}]}"""
        }
        val feed = FeedParser.people("""{"v":1,"people":[$rows]}""")!!
        assertEquals(FeedParser.MAX_PEOPLE, feed.people.size)
        assertEquals(FeedParser.MAX_LINES, feed.people[0].know.size)
        assertEquals(140, feed.people[0].know[0].length)
    }

    @Test
    fun `an empty day is a feed, other answers are not`() {
        assertTrue(FeedParser.people("""{"v":1,"people":[]}""")!!.people.isEmpty())
        assertNull(FeedParser.people("""{"v":2,"people":[]}"""))
        assertNull(FeedParser.people("""{"error":"sign in"}"""))
        assertNull(FeedParser.people("<!doctype html>"))
        assertNull(FeedParser.people(""))
        assertNull(FeedParser.money("""{"v":1}"""))
        assertNull(FeedParser.money("[]"))
    }

    // --- Money ---

    @Test
    fun `money views parse, missing numbers stay unknown`() {
        val feed = FeedParser.money(
            """{"v":1,"worth":{"net":100,"assets":300,"debts":200,"points":[{"on":"2026-01-15","net":100},{"on":"bad","net":1},{"on":"2026-01-01","net":80}],
              "groups":[{"name":"Cash","value":300},{"name":"Cards","value":200,"owed":true}]},
              "portfolio":{"value":500,"dayChange":null,"positions":[{"ticker":"ABC","value":10},{"name":"No value"}],"more":4}}"""
        )!!
        assertEquals(listOf(80L, 100L), feed.worth!!.points.map { it.net })
        assertEquals(listOf(false, true), feed.worth!!.groups.map { it.owed })
        assertNull(feed.portfolio!!.dayChange)
        assertNull(feed.portfolio!!.gain)
        assertEquals("ABC", feed.portfolio!!.positions.single().name)
        assertEquals(4, feed.portfolio!!.more)
    }

    @Test
    fun `one missing half does not hide the other`() {
        assertNull(FeedParser.money("""{"v":1,"worth":{"net":1}}""")!!.portfolio)
        assertNull(FeedParser.money("""{"v":1,"worth":{},"portfolio":{"value":1}}""")!!.worth)
    }

    @Test
    fun `positions past the limit are counted`() {
        val rows = (1..40).joinToString(",") { """{"name":"P$it","value":$it}""" }
        val p = FeedParser.money("""{"v":1,"portfolio":{"value":1,"positions":[$rows],"more":3}}""")!!.portfolio!!
        assertEquals(FeedParser.MAX_POSITIONS, p.positions.size)
        assertEquals(18, p.more)
    }

    @Test
    fun `home view parses, odd rows are dropped`() {
        val feed = FeedParser.money(
            """{"v":1,"worth":null,"portfolio":null,"home":{
              "checking":{"name":"Everyday Checking","balance":841200,"at":"2026-12-24T21:10:00-08:00"},
              "horizon":45,"minimum":100000,"lowest":{"on":"2027-01-03","amount":250000},"needsTransfer":false,
              "points":[{"on":"2026-12-26","low":700000},{"on":"2026-12-25","low":841200},{"on":"x","low":1},{"on":"2026-12-27"}],
              "transfers":[{"from":"Savings","amount":300000,"sendOn":"2026-12-28","neededOn":"2026-12-31","late":true},{"amount":5}],
              "onTheWay":[{"from":"Brokerage","amount":50000,"expectedOn":"2026-12-26","overdue":false}],
              "coming":[{"on":"2026-12-26","label":"Mortgage","amount":-412300,"balance":428900,"kind":"bill","estimate":true},
                        {"on":"2026-12-28","label":"From Savings","amount":300000,"balance":728900,"kind":"transfer"},
                        {"label":"No day","amount":1},{"on":"2026-12-29","amount":1},{"on":"2026-12-30","label":"No amount"}],
              "more":4,"attention":2}}"""
        )!!
        assertTrue(feed.homeSent)
        val home = feed.home!!
        assertEquals("Everyday Checking", home.checking)
        assertEquals(841200L, home.balance)
        assertEquals(java.time.Instant.parse("2026-12-25T05:10:00Z"), home.at)
        assertEquals(45, home.horizon)
        assertEquals(100000L, home.minimum)
        assertEquals(HomePoint(LocalDate.parse("2027-01-03"), 250000), home.lowest)
        assertFalse(home.needsTransfer)
        assertEquals(listOf(841200L, 700000L), home.points.map { it.amount })
        assertEquals(listOf("Savings"), home.transfers.map { it.from })
        assertTrue(home.transfers.single().late)
        assertEquals(LocalDate.parse("2026-12-31"), home.transfers.single().neededOn)
        assertEquals(listOf("Brokerage"), home.onTheWay.map { it.from })
        assertEquals(listOf("Mortgage", "From Savings"), home.coming.map { it.label })
        assertEquals(listOf(true, false), home.coming.map { it.estimate })
        assertEquals(listOf(false, true), home.coming.map { it.transfer })
        assertEquals(4, home.more)
        assertEquals(2, home.attention)
    }

    @Test
    fun `checks not cashed are part of home, odd rows are dropped`() {
        val home = FeedParser.money(
            """{"v":1,"home":{"checking":{"name":"A","balance":100},"checks":{"total":162500,"count":4,"out":[
              {"payee":"Sample Plumber","amount":42500,"writtenOn":"2026-12-20","expectedOn":"2026-12-30","number":"1042","account":"Sample Bank checking","by":"Dana","stale":false},
              {"payee":"Sample School","amount":-120000,"writtenOn":"2026-10-01","expectedOn":null,"number":"12345678901","account":"Line 12345678","stale":true},
              {"payee":"Acct 1234567890","amount":500,"writtenOn":"x","number":"7"},
              {"payee":"No amount","writtenOn":"2026-12-20"},
              {"payee":"Zero","amount":0}]}}}"""
        )!!.home!!
        val checks = home.checks!!
        assertEquals(162500L, checks.total)
        assertEquals(4, checks.count)
        assertEquals(listOf("Sample Plumber", "Sample School", null), checks.out.map { it.payee })
        assertEquals(listOf(42500L, 120000L, 500L), checks.out.map { it.amount })
        assertEquals(listOf("1042", null, "7"), checks.out.map { it.number })
        assertEquals(LocalDate.parse("2026-12-30"), checks.out[0].expectedOn)
        assertNull(checks.out[1].expectedOn)
        assertEquals(LocalDate.parse("2026-10-01"), checks.out[1].writtenOn)
        assertNull(checks.out[2].writtenOn)
        assertEquals(listOf(false, true, false), checks.out.map { it.stale })
        // A name that could hold an account number is not shown; a Money from before 0.47.0 sends no account.
        assertEquals(listOf("Sample Bank checking", null, null), checks.out.map { it.account })
    }

    @Test
    fun `the add check button opens Money's form for a new check`() {
        assertEquals("https://money.example.com/?check=new", FeedAddress.page("https://money.example.com", FeedAddress.ADD_CHECK))
        assertEquals("https://money.example.com:8443/?check=new", FeedAddress.page("https://money.example.com:8443/", FeedAddress.ADD_CHECK))
        assertEquals("https://money.example.com/cards", FeedAddress.page("https://money.example.com/", "/cards"))
    }

    @Test
    fun `checks are optional, capped, and counted even without totals`() {
        // A Money from before checks sends no "checks" at all.
        assertNull(FeedParser.money("""{"v":1,"home":{"checking":{"balance":1}}}""")!!.home!!.checks)
        assertNull(FeedParser.money("""{"v":1,"home":{"checking":{"balance":1},"checks":null}}""")!!.home!!.checks)
        val none = FeedParser.money("""{"v":1,"home":{"checking":{"balance":1},"checks":{"total":0,"count":0,"out":[]}}}""")!!.home!!.checks!!
        assertEquals(0, none.count)
        assertTrue(none.out.isEmpty())
        val rows = (1..14).joinToString(",") { """{"payee":"P$it","amount":${it * 100}}""" }
        val many = FeedParser.money("""{"v":1,"home":{"checking":{"balance":1},"checks":{"out":[$rows]}}}""")!!.home!!.checks!!
        assertEquals(FeedParser.MAX_CHECKS, many.out.size)
        // No count and no total came: both are worked out from the rows.
        assertEquals(14, many.count)
        assertEquals((1..14).sumOf { it * 100L }, many.total)
        val more = FeedParser.money("""{"v":1,"home":{"checking":{"balance":1},"checks":{"total":900,"count":23,"out":[{"amount":100}]}}}""")!!.home!!.checks!!
        assertEquals(23, more.count)
        assertEquals(900L, more.total)
        assertNull(more.out.single().payee)
    }

    @Test
    fun `home is optional, and an older Money is told apart from no checking balance`() {
        val old = FeedParser.money("""{"v":1,"worth":{"net":1}}""")!!
        assertNull(old.home)
        assertFalse(old.homeSent)
        val none = FeedParser.money("""{"v":1,"worth":{"net":1},"home":null}""")!!
        assertNull(none.home)
        assertTrue(none.homeSent)
        // Without a balance there is nothing to show; the other views stay.
        assertNull(FeedParser.money("""{"v":1,"worth":{"net":1},"home":{"checking":{"name":"A"}}}""")!!.home)
        assertNull(FeedParser.money("""{"v":1,"home":{"horizon":45}}"""))
        // Home alone is a feed.
        assertEquals(5L, FeedParser.money("""{"v":1,"home":{"checking":{"balance":5}}}""")!!.home!!.balance)
    }

    @Test
    fun `coming up past the limit is counted, lists are capped`() {
        val rows = (1..40).joinToString(",") { """{"on":"2027-01-01","label":"R$it","amount":-$it}""" }
        val moves = (1..9).joinToString(",") { """{"from":"S$it","amount":$it}""" }
        val days = (0..199).joinToString(",") { """{"on":"${LocalDate.parse("2027-01-01").plusDays(it.toLong())}","low":$it}""" }
        val home = FeedParser.money(
            """{"v":1,"home":{"checking":{"balance":1},"coming":[$rows],"more":3,"transfers":[$moves],"onTheWay":[$moves],"points":[$days],"attention":500}}"""
        )!!.home!!
        assertEquals(FeedParser.MAX_COMING, home.coming.size)
        assertEquals(18, home.more)
        assertEquals(FeedParser.MAX_TRANSFERS, home.transfers.size)
        assertEquals(FeedParser.MAX_TRANSFERS, home.onTheWay.size)
        assertEquals(FeedParser.MAX_POINTS, home.points.size)
        assertEquals(99, home.attention)
    }

    @Test
    fun `cards view parses, a long number is never taken for a card`() {
        val feed = FeedParser.money(
            """{"v":1,"cards":{"asOf":"2026-12-25","owed":431800,"pending":31050,"pendingCount":4,"month":234000,"lastMonth":210500,
              "cards":[{"name":"Travel","last4":"1234","balance":251800,"pending":21050,"statement":198000,"dueOn":"2027-01-03","month":140000},
                       {"name":"Store","last4":"4111111111111111","balance":null},
                       {"name":"4111 1111 1111 1111","last4":"9999"},
                       {"name":"4111-1111-1111-1111"},
                       {"last4":"12a4"}],
              "recent":[{"on":"2026-12-25","label":"Bakery","amount":-1250,"kind":"charge","pending":true,"card":"1234"},
                        {"on":"2026-12-24","label":"Card payment","amount":150000,"kind":"payment","card":"Travel"},
                        {"on":"2026-12-24","label":"Returns","amount":4599,"kind":"refund","card":"4111111111111111"},
                        {"on":"2026-12-23","label":"Odd kind out","amount":-5,"kind":"x"},
                        {"on":"2026-12-23","label":"Odd kind in","amount":5},
                        {"label":"No day","amount":-1},{"on":"2026-12-22","amount":-1},{"on":"2026-12-22","label":"No amount"}],
              "more":31}}"""
        )!!
        assertTrue(feed.cardsSent)
        val cards = feed.cards!!
        assertEquals(LocalDate.parse("2026-12-25"), cards.asOf)
        assertEquals(431800L, cards.owed)
        assertEquals(31050L, cards.pending)
        assertEquals(4, cards.pendingCount)
        assertEquals(234000L, cards.month)
        assertEquals(210500L, cards.lastMonth)
        assertEquals(listOf("Travel", "Store", "9999"), cards.cards.map { it.name })
        assertEquals(listOf("1234", null, "9999"), cards.cards.map { it.last4 })
        assertEquals(LocalDate.parse("2027-01-03"), cards.cards.first().dueOn)
        assertNull(cards.cards[1].balance)
        assertEquals(listOf("Bakery", "Card payment", "Returns", "Odd kind out", "Odd kind in"), cards.recent.map { it.label })
        assertEquals(
            listOf(ChargeKind.CHARGE, ChargeKind.PAYMENT, ChargeKind.REFUND, ChargeKind.CHARGE, ChargeKind.REFUND),
            cards.recent.map { it.kind }
        )
        assertEquals(listOf("1234", "Travel", null, null, null), cards.recent.map { it.card })
        assertEquals(listOf(true, false, false, false, false), cards.recent.map { it.pending })
        assertEquals(31, cards.more)
        // Nothing the widget could show holds a run of digits that long.
        val shown = cards.cards.flatMap { listOf(it.name, it.last4) } + cards.recent.map { it.card }
        assertTrue(shown.filterNotNull().none { text -> text.count { it.isDigit() } >= 8 })
    }

    @Test
    fun `cards is optional, and an older Money is told apart from no cards`() {
        val old = FeedParser.money("""{"v":1,"worth":{"net":1}}""")!!
        assertNull(old.cards)
        assertFalse(old.cardsSent)
        val none = FeedParser.money("""{"v":1,"worth":{"net":1},"cards":null}""")!!
        assertNull(none.cards)
        assertTrue(none.cardsSent)
        assertNull(FeedParser.money("""{"v":1,"worth":{"net":1},"cards":{"cards":[]}}""")!!.cards)
        assertEquals(0L, FeedParser.money("""{"v":1,"cards":{"owed":0}}""")!!.cards!!.owed)
        // The other views are as before.
        assertEquals(5L, FeedParser.money("""{"v":1,"home":{"checking":{"balance":5}},"cards":{"owed":7}}""")!!.home!!.balance)
    }

    @Test
    fun `cards and charges past the limits are capped and counted`() {
        val list = (1..30).joinToString(",") { """{"name":"C$it","balance":$it}""" }
        val rows = (1..40).joinToString(",") { """{"on":"2026-12-01","label":"R$it","amount":-$it}""" }
        val cards = FeedParser.money("""{"v":1,"cards":{"owed":1,"pendingCount":5000,"cards":[$list],"recent":[$rows],"more":3}}""")!!.cards!!
        assertEquals(FeedParser.MAX_CARDS, cards.cards.size)
        assertEquals(FeedParser.MAX_CHARGES, cards.recent.size)
        assertEquals(18, cards.more)
        assertEquals(999, cards.pendingCount)
    }

    private fun worth(net: Long, vararg points: Pair<String, Long>) =
        WorthFeed(net, net, 0, points.map { WorthPoint(LocalDate.parse(it.first), it.second) }, emptyList())

    @Test
    fun `net worth compares with 30 days back or the oldest day`() {
        val long = worth(120, "2025-11-01" to 10, "2025-12-14" to 100, "2025-12-20" to 5, "2026-01-15" to 120)
        assertEquals(WorthChange(20, 0.2, LocalDate.of(2025, 12, 14)), FeedParser.change(long))
        val short = worth(90, "2026-01-10" to 100, "2026-01-15" to 90)
        assertEquals(WorthChange(-10, -0.1, LocalDate.of(2026, 1, 10)), FeedParser.change(short))
        assertNull(FeedParser.change(worth(90, "2026-01-15" to 90)))
        assertNull(FeedParser.change(worth(90)))
        assertNull(FeedParser.change(worth(90, "2026-01-10" to -5, "2026-01-15" to 90))!!.pct)
    }

    @Test
    fun `amounts read as money`() {
        assertEquals("$1,234,568", MoneyFormat.amount(123_456_750))
        assertEquals("-$1,234", MoneyFormat.amount(-123_400))
        assertEquals("$0", MoneyFormat.amount(-20))
        assertEquals("+$12", MoneyFormat.change(1_200))
        assertEquals("-$12", MoneyFormat.change(-1_200))
        assertEquals("$0", MoneyFormat.change(0))
        assertEquals("$0", MoneyFormat.change(20))
        assertEquals("+1.2%", MoneyFormat.percent(0.0123))
        assertEquals("-0.5%", MoneyFormat.percent(-0.005))
        assertEquals("0.0%", MoneyFormat.percent(-0.0001))
        // Cards view: a charge and a payment as the amount itself, a refund with a plus.
        assertEquals("$13", MoneyFormat.cardRow(-1_250, charge = true))
        assertEquals("$1,500", MoneyFormat.cardRow(-150_000, charge = false))
        assertEquals("+$46", MoneyFormat.cardRow(4_599, charge = false))
        assertEquals("$5", MoneyFormat.cardRow(500, charge = true))
        assertTrue(MoneyFormat.cardRow(-150_000, charge = false, hidden = true).none { it.isDigit() })
        assertTrue(MoneyFormat.amount(123_456_700, hidden = true).none { it.isDigit() })
        assertTrue(MoneyFormat.change(123_456_700, hidden = true).none { it.isDigit() })
    }

    // --- Address ---

    @Test
    fun `only https addresses are taken`() {
        assertEquals("https://people.example.com", FeedAddress.normalize(" people.example.com/ "))
        assertEquals("https://people.example.com:8443", FeedAddress.normalize("https://people.example.com:8443/x?y=1"))
        assertNull(FeedAddress.normalize("http://people.example.com"))
        assertNull(FeedAddress.normalize("https://user:pw@people.example.com"))
        assertNull(FeedAddress.normalize("people"))
        assertNull(FeedAddress.normalize(""))
    }

    @Test
    fun `the default address sits next to the Home Assistant one`() {
        assertEquals("https://people.example.com", FeedAddress.sibling("https://home.example.com:8123", "people"))
        assertNull(FeedAddress.sibling("https://example.com", "people"))
        assertNull(FeedAddress.sibling("http://home.example.com", "people"))
        assertNull(FeedAddress.sibling("https://192.168.1.5:8123", "people"))
        assertNull(FeedAddress.sibling(null, "people"))
    }

    // --- Client ---

    /** A one-page server: [code] and [body] to every request. Returns the answer and the requests seen. */
    private fun answer(code: Int, body: String, extra: String = ""): Pair<FeedClient.Answer, List<String>> {
        val seen = java.util.Collections.synchronizedList(mutableListOf<String>())
        ServerSocket(0, 5, InetAddress.getLoopbackAddress()).use { server ->
            val thread = Thread {
                try {
                    while (true) server.accept().use { socket ->
                        val lines = generateSequence(socket.getInputStream().bufferedReader()::readLine).takeWhile { it.isNotEmpty() }.toList()
                        seen += lines.first() + " | " + lines.firstOrNull { it.startsWith("Authorization:") }
                        val bytes = body.toByteArray()
                        socket.getOutputStream().apply {
                            write("HTTP/1.1 $code X\r\nContent-Length: ${bytes.size}\r\n${extra}Connection: close\r\n\r\n".toByteArray())
                            write(bytes)
                            flush()
                        }
                    }
                } catch (_: IOException) {
                    // The test closed the server, or the client hung up early.
                }
            }
            thread.isDaemon = true
            thread.start()
            return FeedClient().fetch(FeedKind.PEOPLE, "http://127.0.0.1:${server.localPort}", "t0") to seen.toList()
        }
    }

    @Test
    fun `a good answer is kept as it came`() {
        val body = """{"v":1,"people":[]}"""
        val (got, seen) = answer(200, body)
        assertEquals(FeedClient.Answer(FeedStatus.OK, body), got)
        assertEquals(listOf("GET /api/widget HTTP/1.1 | Authorization: Bearer t0"), seen)
    }

    @Test
    fun `each failure says what is wrong`() {
        assertEquals(FeedStatus.BAD_TOKEN, answer(401, "{}").first.status)
        assertEquals(FeedStatus.UNREACHABLE, answer(403, "Forbidden").first.status)
        assertEquals(FeedStatus.UNREACHABLE, answer(429, """{"error":"too many tries"}""").first.status)
        assertEquals(FeedStatus.NO_FEED, answer(404, "{}").first.status)
        assertEquals(FeedStatus.UNREACHABLE, answer(502, "bad gateway").first.status)
        assertEquals(FeedStatus.NO_FEED, answer(200, "<html>sign in</html>").first.status)
        assertEquals(FeedStatus.NO_FEED, answer(200, "x".repeat(600_000)).first.status)
        assertEquals(FeedStatus.UNREACHABLE, FeedClient().fetch(FeedKind.PEOPLE, "http://127.0.0.1:1", "t").status)
        assertEquals(FeedStatus.NOT_SET_UP, FeedClient().fetch(FeedKind.PEOPLE, "http://127.0.0.1:1", "a\nb").status)
    }

    @Test
    fun `a redirect to a sign-in page is not followed`() {
        val (got, seen) = answer(302, "", "Location: /login\r\n")
        assertEquals(FeedStatus.NO_FEED, got.status)
        assertEquals(1, seen.size)
    }

    @Test
    fun `only a page of a saved web app opens in the app's page window`() {
        val saved = listOf("https://money.example.com", "people.example.com:8443", null, "")
        assertTrue(FeedPage.allowed("https://money.example.com/?check=photo", saved))
        assertTrue(FeedPage.allowed("https://money.example.com/cards", saved))
        assertTrue(FeedPage.allowed("https://people.example.com:8443/people/12", saved))
        // Another site, another port, plain http, a login in the address, or no address at all.
        assertFalse(FeedPage.allowed("https://example.org/", saved))
        assertFalse(FeedPage.allowed("https://money.example.com.example.org/", saved))
        assertFalse(FeedPage.allowed("https://people.example.com/people/12", saved))
        assertFalse(FeedPage.allowed("http://money.example.com/", saved))
        assertFalse(FeedPage.allowed("https://someone@money.example.com/", saved))
        assertFalse(FeedPage.allowed("intent://money.example.com/#Intent;end", saved))
        assertFalse(FeedPage.allowed(null, saved))
        assertFalse(FeedPage.allowed("https://money.example.com/", emptyList()))
    }

    @Test
    fun `the check photo button opens the picture step of Money's check form`() {
        assertEquals("https://money.example.com/?check=photo", FeedAddress.page("https://money.example.com", FeedAddress.CHECK_PHOTO))
        assertEquals("https://money.example.com/?check=photo", FeedAddress.page("https://money.example.com/", FeedAddress.CHECK_PHOTO))
    }

    @Test
    fun `a tile is picked from whole words of a name`() {
        val looks = TileLooks
        assertEquals(TileKind.UTILITIES, looks.ofName("Sample Electric"))
        assertEquals(TileKind.UTILITIES, looks.ofName("City Water and Sewer"))
        assertEquals(TileKind.BANK, looks.ofName("Sample Mortgage"))
        assertEquals(TileKind.CARD, looks.ofName("Sample Card"))
        assertEquals(TileKind.CARD, looks.ofName("Sample Store Card"))
        assertEquals(TileKind.INSURANCE, looks.ofName("Sample Insurance"))
        assertEquals(TileKind.PHONE, looks.ofName("Sample Internet"))
        assertEquals(TileKind.GROCERIES, looks.ofName("Sample Grocer"))
        assertEquals(TileKind.FOOD, looks.ofName("Sample Diner"))
        assertEquals(TileKind.FOOD, looks.ofName("Corner Coffee"))
        assertEquals(TileKind.INCOME, looks.ofName("Sample Paycheck"))
        assertEquals(TileKind.HOME, looks.ofName("Sample Plumber"))
        // Parts of words do not count: a carpet is not a car or a pet, and coffee is not a fee.
        assertNull(looks.ofName("Carpet Warehouse"))
        assertNull(looks.ofName("Sample Books"))
        assertEquals(TileKind.BANK, looks.ofGroup("Cash"))
        assertEquals(TileKind.INVESTING, looks.ofGroup("Investments"))
        assertEquals(TileKind.INVESTING, looks.ofGroup("Retirement"))
        assertEquals(TileKind.HOME, looks.ofGroup("Property"))
        assertEquals(TileKind.CARD, looks.ofGroup("Cards"))
        assertEquals(TileKind.BANK, looks.ofGroup("Mortgage"))
        assertNull(looks.ofGroup("Other"))
    }

    @Test
    fun `a name without a picture gets its first letter and a steady color`() {
        val looks = TileLooks
        assertEquals("S", looks.letter("sample Books"))
        assertEquals("4", looks.letter("  401 Main"))
        assertEquals("?", looks.letter("--"))
        assertEquals(looks.hueOf("Sample Books"), looks.hueOf("SAMPLE BOOKS"))
        assertTrue(looks.hueOf("Sample Books") in 0..359)
        assertTrue(looks.hueOf("Dana Levin") != looks.hueOf("Sam Ortiz"))
    }

    @Test
    fun `parts Money keeps from a person are dropped, also when an answer still carries them`() {
        val worth = """"worth":{"net":100,"assets":150,"debts":50}"""
        val portfolio = """"portfolio":{"value":500}"""
        val home = """"home":{"checking":{"name":"Checking","balance":100}}"""
        // As Money sends it for a viewer: the two parts as null, and named in "hidden".
        val viewer = FeedParser.money("""{"v":1,"worth":null,"portfolio":null,$home,"hidden":["worth","portfolio"]}""")!!
        assertNull(viewer.worth)
        assertNull(viewer.portfolio)
        assertEquals(100L, viewer.home!!.balance)
        assertEquals(setOf(MoneyPart.WORTH, MoneyPart.PORTFOLIO), viewer.hidden)
        // The list decides, not what else is in the answer.
        val leaky = FeedParser.money("""{"v":1,$worth,$portfolio,$home,"hidden":["worth","portfolio","nonsense",7]}""")!!
        assertNull(leaky.worth)
        assertNull(leaky.portfolio)
        assertEquals(setOf(MoneyPart.WORTH, MoneyPart.PORTFOLIO), leaky.hidden)
        // No list, an empty one, or something that is not a list: everything, as before.
        for (tail in listOf("", ""","hidden":[]""", ""","hidden":"worth"""", ""","hidden":null""")) {
            val all = FeedParser.money("""{"v":1,$worth,$portfolio,$home$tail}""")!!
            assertEquals(100L, all.worth!!.net)
            assertEquals(500L, all.portfolio!!.value)
            assertTrue(all.hidden.isEmpty())
        }
        // Everything withheld is still an answer, so the widget can say so instead of calling it an error.
        val nothing = FeedParser.money("""{"v":1,"hidden":["home","worth","portfolio","cards"]}""")!!
        assertEquals(4, nothing.hidden.size)
    }

    @Test
    fun `the Money widget offers only the tabs a person may see`() {
        val all = emptySet<MoneyPart>()
        val viewer = setOf(MoneyPart.WORTH, MoneyPart.PORTFOLIO)
        assertEquals(listOf(MoneyView.HOME, MoneyView.NET_WORTH, MoneyView.PORTFOLIO, MoneyView.CARDS), MoneyView.shown(all))
        assertEquals(listOf(MoneyView.HOME, MoneyView.CARDS), MoneyView.shown(viewer))
        // A tab picked earlier stays, unless it was taken away since.
        assertEquals(MoneyView.PORTFOLIO, MoneyView.pick("PORTFOLIO", hasHome = true, hidden = all))
        assertEquals(MoneyView.HOME, MoneyView.pick("PORTFOLIO", hasHome = true, hidden = viewer))
        assertEquals(MoneyView.CARDS, MoneyView.pick("CARDS", hasHome = true, hidden = viewer))
        // Nothing picked yet: Home once Money sends it, else Net worth, else whatever is left.
        assertEquals(MoneyView.HOME, MoneyView.pick(null, hasHome = true, hidden = all))
        assertEquals(MoneyView.NET_WORTH, MoneyView.pick(null, hasHome = false, hidden = all))
        assertEquals(MoneyView.HOME, MoneyView.pick(null, hasHome = false, hidden = viewer))
        assertEquals(MoneyView.CARDS, MoneyView.pick(null, hasHome = true, hidden = setOf(MoneyPart.HOME, MoneyPart.WORTH, MoneyPart.PORTFOLIO)))
        assertNull(MoneyView.pick("HOME", hasHome = true, hidden = MoneyPart.entries.toSet()))
    }
}
