package com.qalam.app.core

import kotlin.math.roundToInt

/**
 * The number shown for a pen thickness: ten times the width, so equal steps of the number are equal
 * steps of thickness everywhere (20 to 40 grows as much as 80 to 100).
 */
object PenNumber {
    fun width(number: Int): Float = number.coerceAtLeast(1) / 10f

    fun of(width: Float): Int = (width * 10f).roundToInt().coerceAtLeast(1)
}
