package com.baer.hado.feed

import org.junit.Assert.assertEquals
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
}
