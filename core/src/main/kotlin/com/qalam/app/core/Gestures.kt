package com.qalam.app.core

import kotlin.math.abs
import kotlin.math.hypot

/** The finger gestures the reader can switch on and off. [byDefault]: the ones the app always had. */
enum class Gesture(val title: String, val help: String, val byDefault: Boolean, val kind: Touch, val fingers: Int) {
    UNDO("تراجع", "لمسة سريعة بالصوابع.", true, Touch.TAP, 2),
    REDO("إعادة", "لمسة سريعة بالصوابع.", true, Touch.TAP, 3),
    TURN("تقليب الصفحات", "سحبة: لليمين للصفحة التالية، ولليسار للسابقة.", false, Touch.SWIPE, 3),
    BAR("إخفاء الشريط", "سحبة لتحت تختفي الأشرطة، ولفوق ترجع.", false, Touch.SWIPE, 3),
    ERASER("ممحاة", "ثبّت صوابعك نص ثانية من غير حركة: تتحول للممحاة، وكررها ترجع للقلم.", false, Touch.HOLD, 2),
    FIT("ملء العرض", "لمسة سريعة: الصفحة ترجع لعرض الشاشة.", false, Touch.TAP, 4);

    /** The numbers of fingers that can be chosen: a drag with two is how the page is moved. */
    val choices get() = if (kind == Touch.SWIPE) listOf(3, 4, 5) else listOf(2, 3, 4, 5)

    companion object {
        val defaults: Map<Gesture, Int> get() = entries.filter { it.byDefault }.associateWith { it.fingers }

        /**
         * Gives [gesture] that many fingers (0 switches it off). Another gesture made the same way with
         * the same fingers is switched off; the two swipes differ in direction, so they may share.
         */
        fun choose(on: Map<Gesture, Int>, gesture: Gesture, count: Int): Map<Gesture, Int> {
            val next = LinkedHashMap(on)
            next.remove(gesture)
            if (count > 0) {
                if (gesture.kind != Touch.SWIPE) next.entries.removeAll { it.key.kind == gesture.kind && it.value == count }
                next[gesture] = count
            }
            return next
        }

        /**
         * What a touch of several fingers meant when the last one lifted. [dx] and [dy] are how far three
         * or more fingers travelled together, in dp; [travelled] is all the movement of the touch, in dp.
         * [on] holds the gestures switched on, each with its number of fingers.
         */
        fun of(
            fingers: Int, millis: Long, travelled: Float, dx: Float, dy: Float,
            on: Map<Gesture, Int> = entries.associateWith { it.fingers },
        ): Gesture? {
            fun match(gesture: Gesture) = gesture.takeIf { on[it] == fingers }
            if (fingers >= 3 && hypot(dx, dy) >= 70f) return when {
                millis > 1500 -> null
                abs(dx) > abs(dy) * 1.5f -> match(TURN)
                abs(dy) > abs(dx) * 1.5f -> match(BAR)
                else -> null
            }
            if (millis >= 350 || travelled >= 12f * (fingers - 1).coerceAtLeast(1)) return null
            return entries.firstOrNull { it.kind == Touch.TAP && on[it] == fingers }
        }
    }
}

/** How a gesture is made. */
enum class Touch { TAP, SWIPE, HOLD }
