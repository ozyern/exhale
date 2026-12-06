/*
 * Adapted from BitChord (https://github.com/kushagrasinghx/BitChord), Copyright (c) kushagrasinghx, GPLv3
 */

package com.ozyern.exhale.ui.component.share

/**
 * How many characters of lyrics one share card takes.
 *
 * About five short lines: where the size ladder still lands near its top rung and the type stays
 * big enough to read in a chat. Past it the only ways on would be to shrink the type or grow the
 * card past 9:16, so the pick stops instead: the line is not added and a toast says why. Nothing
 * already picked is ever dropped.
 */
const val SHARE_CARD_CHAR_BUDGET = 250

/** Whether a line of [text] can still join a card already holding [taken] characters. */
fun fitsOnCard(taken: Int, text: String?): Boolean = taken + (text?.length ?: 0) <= SHARE_CARD_CHAR_BUDGET
