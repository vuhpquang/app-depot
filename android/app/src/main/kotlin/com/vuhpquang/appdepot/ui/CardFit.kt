package com.vuhpquang.appdepot.ui

/** Where a list card has its button (or the web icon of an app for another platform). */
enum class ButtonPlace {
    /** Beside the name. */
    Beside,
    /** Below the name, at the end of the line with the state and the version (which may take two lines beside it). */
    StatusLine,
    /** On a line of its own under that one. */
    Under,
}

/**
 * Names are never cut, so the button gives way. It is beside the name while [need] (the widest word of any name in the
 * list and the widest button, together) fits in [room]: the same answer for every card, so the buttons stay in one column.
 * Else it goes below, where [status] (at its narrowest) and [button] share the card's whole [line] if they fit with [gap]
 * between them.
 */
fun buttonPlace(room: Int, need: Int, line: Int, status: Int, button: Int, gap: Int): ButtonPlace = when {
    need <= room -> ButtonPlace.Beside
    status + gap + button <= line -> ButtonPlace.StatusLine
    else -> ButtonPlace.Under
}

/** The widest word of [names]: a name may wrap between its words, never inside one. */
fun widestWord(names: List<String>, width: (String) -> Int): Int = names.flatMap { it.split(' ') }.maxOfOrNull(width) ?: 0
