package com.vuhpquang.appdepot.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class CardFitTest {
    private val names = listOf("App Depot", "CalSlide", "Nightgrain", "Personal Wiki", "ZenTask")

    /** Dp on a 360 dp phone: the card's inside, and what is left of it beside the icon and the menu. */
    private val line = 296
    private val room = 164

    /** About Roboto's: 8 dp a letter in a name, 41 dp for "Install", both growing with the font. */
    private fun need(font: Float) = widestWord(names) { (it.length * 8 * font).toInt() } + (41 * font).toInt() + 32

    private fun place(font: Float, status: Int, button: Int = (41 * font).toInt() + 32) =
        buttonPlace(room = room, need = need(font), line = line, status = status, button = button, gap = 16)

    @Test fun aNameWrapsBetweenItsWordsNeverInsideOne() {
        assertEquals("Nightgrain".length, widestWord(names) { it.length })
        assertEquals("Personal".length, widestWord(listOf("Personal Wiki")) { it.length })
        assertEquals(0, widestWord(emptyList()) { it.length })
    }

    @Test fun theButtonStaysBesideTheNameAtTheNormalSize() {
        assertEquals(ButtonPlace.Beside, place(font = 1f, status = 80))
        assertEquals(ButtonPlace.Beside, buttonPlace(room = 164, need = 164, line = line, status = 80, button = 73, gap = 16))
    }

    @Test fun aLargeFontMovesItToTheLineWithTheVersion() {
        listOf(1.3f, 1.5f, 2f).forEach { assertEquals("font $it", ButtonPlace.StatusLine, place(it, status = (68 * it).toInt())) }
    }

    @Test fun aFullStatusLineLeavesItALineOfItsOwn() {
        // At 2.0: "Update available" and Update don't fit on one line; "Up to date" over "Installed 1.0.0" and Open do.
        assertEquals(ButtonPlace.Under, place(font = 2f, status = 208, button = 117))
        assertEquals(ButtonPlace.StatusLine, place(font = 2f, status = 160, button = 105))
        assertEquals(ButtonPlace.StatusLine, buttonPlace(room = 164, need = 200, line = 296, status = 196, button = 84, gap = 16))
        assertEquals(ButtonPlace.Under, buttonPlace(room = 164, need = 200, line = 296, status = 197, button = 84, gap = 16))
    }

    @Test fun aWiderCardKeepsItBesideForLonger() {
        // The list pane of a tablet (400 dp) and the full list of one held upright (720 dp).
        fun at(width: Int, font: Float) = buttonPlace(room + width - 360, need(font), line + width - 360, 80, 73, 16)
        assertEquals(ButtonPlace.Beside, at(400, 1.3f))
        assertEquals(ButtonPlace.StatusLine, at(400, 1.5f))
        assertEquals(ButtonPlace.Beside, at(720, 2f))
    }
}
