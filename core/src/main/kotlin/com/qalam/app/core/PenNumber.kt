package com.qalam.app.core

import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * The number shown for a pen thickness. 1 and 100 are the widths they always were (0.1 and 10); between
 * them the small numbers are spread further apart, because hair lines a tenth apart look the same on a
 * screen. Above 100 a number is ten times the width.
 */
object PenNumber {
    private const val CURVE = 0.75

    fun width(number: Int): Float =
        if (number >= 100) number / 10f
        else (0.1 + 9.9 * ((number.coerceAtLeast(1) - 1) / 99.0).pow(CURVE)).toFloat()

    fun of(width: Float): Int =
        if (width >= 10f) (width * 10f).roundToInt()
        else 1 + (99.0 * ((width - 0.1f).coerceAtLeast(0f) / 9.9).pow(1 / CURVE)).roundToInt()
}
