package com.peterish8.luvlyrics.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A tab somebody comes back to is as they left it for a while, and tidy after that. */
class StayTest {
    private var now = 1_000L
    private val nav = Nav { now }
    private fun leftFor(seconds: Int, tab: Tab = Tab.Library) { nav.open(if (tab == Tab.Stream) Tab.Library else Tab.Stream); now += seconds * 1_000L; nav.open(tab) }
    private fun kinds() = nav.stack.map { it.kind }

    @Test fun `settings wait twenty seconds and then the library is the library again`() {
        nav.open(Tab.Library); nav.push(Place(Kind.Settings)); nav.push(Place(Kind.About))
        leftFor(20); assertEquals(listOf(Kind.Settings, Kind.About), kinds())
        leftFor(21); assertTrue(nav.stack.isEmpty())
    }

    @Test fun `friends do not come back on Stream`() { nav.push(Place(Kind.Friends)); leftFor(15, Tab.Stream); assertEquals(Kind.Friends, nav.top?.kind); leftFor(30, Tab.Stream); assertEquals(null, nav.top) }

    @Test fun `an album is kept for minutes, and keeps the way back under it`() {
        nav.open(Tab.Library); nav.push(Place(Kind.Friends)); nav.push(Place(Kind.Album, "a"))
        leftFor(240); assertEquals(listOf(Kind.Friends, Kind.Album), kinds()); leftFor(301); assertTrue(nav.stack.isEmpty())
    }

    @Test fun `what lies over an album goes and the album stays`() { nav.open(Tab.Library); nav.push(Place(Kind.Album, "a")); nav.push(Place(Kind.Friends)); leftFor(60); assertEquals(listOf(Kind.Album), kinds()) }

    @Test fun `each absence counts by itself`() { nav.open(Tab.Library); nav.push(Place(Kind.Settings)); repeat(4) { leftFor(15) }; assertEquals(Kind.Settings, nav.top?.kind) }

    @Test fun `a page that stays open is never taken away`() { nav.open(Tab.Library); nav.push(Place(Kind.Settings)); now += 3_600_000; nav.open(Tab.Stream); now += 5_000; nav.open(Tab.Library); assertEquals(Kind.Settings, nav.top?.kind) }

    @Test fun `the camera is gone at once, words being written are never gone`() {
        nav.open(Tab.Library); nav.push(Place(Kind.Scan)); leftFor(0); assertTrue(nav.stack.isEmpty())
        nav.push(Place(Kind.LyricsEditor, "a")); leftFor(86_400); assertEquals(Kind.LyricsEditor, nav.top?.kind)
    }

    @Test fun `a room that is on and songs being picked wait`() {
        nav.busy = { it.kind == Kind.LuvLink }; nav.open(Tab.Library); nav.push(Place(Kind.LuvLink)); leftFor(3_600); assertEquals(Kind.LuvLink, nav.top?.kind)
        nav.busy = { false }; leftFor(30); assertTrue(nav.stack.isEmpty())
        nav.push(Place(Kind.Liked)); nav.choosing = nav.key; leftFor(3_600); assertEquals(Kind.Liked, nav.top?.kind)
    }

    @Test fun `going back to Stream tidies it like opening it`() { nav.push(Place(Kind.Settings)); nav.open(Tab.Library); now += 60_000; nav.back(); assertEquals(Tab.Stream, nav.tab); assertEquals(null, nav.top) }

    @Test fun `tabs behind the open one aged while the app was closed`() {
        nav.restore(Tab.Stream, mapOf(Tab.Stream to listOf(Place(Kind.Friends)), Tab.Library to listOf(Place(Kind.Settings)), Tab.Search to listOf(Place(Kind.Album, "a"))), emptyMap(), Deck.Closed, 60_000)
        assertEquals("the open page comes back", Kind.Friends, nav.top?.kind); nav.open(Tab.Library); assertEquals(null, nav.top); nav.open(Tab.Search); assertEquals(Kind.Album, nav.top?.kind)
    }

    @Test fun `tapping the open tab goes to the top of the page, then one page back at a time`() {
        nav.open(Tab.Library); nav.push(Place(Kind.Artist, "a")); nav.push(Place(Kind.Album, "b"))
        nav.list().requestScrollToItem(6); assertTrue("down the page: to its top", nav.tap(Tab.Library)); assertEquals(listOf(Kind.Artist, Kind.Album), kinds())
        nav.list().requestScrollToItem(0); assertEquals("at the top: back", false, nav.tap(Tab.Library)); assertEquals(listOf(Kind.Artist), kinds())
        assertEquals(false, nav.tap(Tab.Library)); assertTrue(kinds().isEmpty()); assertTrue("the first page goes to its top", nav.tap(Tab.Library))
        nav.push(Place(Kind.Album, "b")); assertEquals(false, nav.tap(Tab.Stream)); assertEquals(Tab.Stream, nav.tab); nav.tap(Tab.Library); assertEquals("another tab keeps its page", listOf(Kind.Album), kinds())
    }

    @Test fun `a tab says how long it was away`() { var said: Pair<Tab, Long>? = null; nav.onReturn = { t, ms -> said = t to ms }; nav.open(Tab.Search); leftFor(7, Tab.Search); assertEquals(Tab.Search to 7_000L, said) }
}
