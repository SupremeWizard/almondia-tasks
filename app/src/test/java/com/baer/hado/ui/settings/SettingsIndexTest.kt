package com.baer.hado.ui.settings

import com.baer.hado.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsIndexTest {

    /** The few texts the searches below need; every other id reads as its number, which no query matches. */
    private val texts = mapOf(
        R.string.section_font_size to "Font Size",
        R.string.section_item_height to "Item Height",
        R.string.settings_a5_theme to "Theme",
        R.string.label_app_language to "App language",
        R.string.feed_address to "Address",
        R.string.feed_token to "Widget token",
        R.string.money_hide_amounts to "Hide amounts",
        R.string.money_hide_amounts_desc to "Shows only percentages. The eye on the widget does the same.",
        R.string.settings_widget_mic to "Voice button",
        R.string.settings_area_app to "App",
        R.string.settings_area_todo to "ToDo widget",
        R.string.settings_area_people to "People widget",
        R.string.settings_area_money to "Money widget",
        R.string.settings_page_look to "Look",
        R.string.feed_connection to "Connection"
    )
    private val text: (Int) -> String = { texts[it] ?: "#$it" }
    private val everywhere = SettingsArea.entries.toSet()

    private fun search(query: String, areas: Set<SettingsArea> = everywhere) = SettingsIndex.search(query, areas, text)

    @Test
    fun `an empty search finds nothing`() {
        assertTrue(search("").isEmpty())
        assertTrue(search("   ").isEmpty())
    }

    @Test
    fun `a setting is found by its name, in any case`() {
        val found = search("FONT")
        assertEquals(R.string.section_font_size, found.first().title)
        assertEquals(SettingsPageId.TODO_LOOK, found.first().page)
    }

    @Test
    fun `a setting is found by other words for it`() {
        assertTrue(search("text size").any { it.title == R.string.section_font_size })
        assertTrue(search("microphone").any { it.title == R.string.settings_widget_mic })
        assertTrue(search("dark").any { it.title == R.string.settings_a5_theme })
    }

    @Test
    fun `every word has to match, in any order`() {
        assertTrue(search("amounts hide").any { it.title == R.string.money_hide_amounts })
        assertTrue(search("hide zebra").isEmpty())
    }

    @Test
    fun `a name match comes before a match in the description or the other words`() {
        // "widget" is in the name of the token rows, and only in the page or area name of many others.
        val found = search("widget")
        assertEquals(R.string.feed_token, found.first().title)
        val firstOther = found.indexOfFirst { "widget" !in text(it.title).lowercase() }
        val lastNamed = found.indexOfLast { "widget" in text(it.title).lowercase() }
        assertTrue(firstOther == -1 || lastNamed < firstOther)
    }

    @Test
    fun `a widget's own screen searches only its own settings`() {
        val money = search("address", setOf(SettingsArea.MONEY))
        assertEquals(listOf(SettingsPageId.MONEY_CONNECTION), money.map { it.page })
        assertTrue(search("language", setOf(SettingsArea.TODO)).isEmpty())
        // The same word across both feed widgets finds People's and Money's.
        assertEquals(
            setOf(SettingsPageId.PEOPLE_CONNECTION, SettingsPageId.MONEY_CONNECTION),
            search("address", setOf(SettingsArea.PEOPLE, SettingsArea.MONEY)).map { it.page }.toSet()
        )
    }

    @Test
    fun `a search for an area's name lists that area's settings`() {
        val found = search("money widget")
        assertTrue(found.isNotEmpty())
        assertTrue(found.all { it.page.area == SettingsArea.MONEY })
    }

    @Test
    fun `text size is found on all three widgets`() {
        assertEquals(
            setOf(SettingsPageId.TODO_LOOK, SettingsPageId.PEOPLE_LOOK, SettingsPageId.MONEY_LOOK),
            search("text size").map { it.page }.toSet()
        )
    }

    @Test
    fun `every page has settings and no page lists one twice`() {
        for (page in SettingsPageId.entries) {
            val onPage = SettingsIndex.entries.filter { it.page == page }
            assertTrue("$page has no settings", onPage.isNotEmpty())
            assertEquals("$page lists a setting twice", onPage.size, onPage.map { it.title }.toSet().size)
        }
    }

    @Test
    fun `a page is found by its name and belongs to one area`() {
        assertEquals(SettingsPageId.TODO_LOOK, SettingsPageId.named("TODO_LOOK"))
        assertEquals(null, SettingsPageId.named("NOPE"))
        assertEquals(null, SettingsPageId.named(null))
    }

    @Test
    fun `the three widgets have the same pages in the same order`() {
        val order = listOf(
            R.string.settings_page_content, R.string.settings_page_look,
            R.string.settings_page_actions, R.string.feed_connection
        )
        assertEquals(order, SettingsPageId.of(SettingsArea.TODO).map { it.title })
        assertEquals(order, SettingsPageId.of(SettingsArea.MONEY).map { it.title })
        // People has nothing to put under Actions; the rest is the same.
        assertEquals(order - R.string.settings_page_actions, SettingsPageId.of(SettingsArea.PEOPLE).map { it.title })
    }

    @Test
    fun `every Look page starts with theme, text size and background`() {
        val start = listOf(R.string.settings_a5_theme, R.string.section_font_size, R.string.section_bg_opacity)
        for (page in listOf(SettingsPageId.TODO_LOOK, SettingsPageId.PEOPLE_LOOK, SettingsPageId.MONEY_LOOK)) {
            assertEquals("$page", start, SettingsIndex.entries.filter { it.page == page }.map { it.title }.take(3))
        }
    }
}
