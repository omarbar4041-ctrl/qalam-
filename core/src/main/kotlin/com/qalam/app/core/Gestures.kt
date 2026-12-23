package com.qalam.app.core

import kotlin.math.abs
import kotlin.math.hypot

/** The finger gestures the reader can switch on and off. [byDefault]: the ones the app always had. */
enum class Gesture(val title: String, val help: String, val byDefault: Boolean) {
    UNDO("تراجع بصباعين", "المس الشاشة بصباعين لمسة سريعة وارفعهم.", true),
    REDO("إعادة بثلاث صوابع", "المس الشاشة بثلاث صوابع لمسة سريعة وارفعهم.", true),
    TURN("تقليب الصفحات بثلاث صوابع", "اسحب بثلاث صوابع: لليمين للصفحة التالية، ولليسار للسابقة.", false),
    BAR("إخفاء الشريط بثلاث صوابع", "اسحب بثلاث صوابع لتحت تختفي الأشرطة وتملا الشاشة، ولفوق ترجع.", false),
    ERASER("ممحاة بالضغط بصباعين", "ثبّت صباعين نص ثانية من غير حركة: تتحول للممحاة، وكررها ترجع للقلم.", false),
    FIT("ملء العرض بأربع صوابع", "المس بأربع صوابع لمسة سريعة: الصفحة ترجع لعرض الشاشة.", false);

    companion object {
        /**
         * What a touch of several fingers meant when the last one lifted. [dx] and [dy] are how far three
         * or more fingers travelled together, in dp; [travelled] is all the movement of the touch, in dp.
         */
        fun of(fingers: Int, millis: Long, travelled: Float, dx: Float, dy: Float): Gesture? {
            if (fingers == 3 && hypot(dx, dy) >= 70f) return when {
                millis > 1500 -> null
                abs(dx) > abs(dy) * 1.5f -> TURN
                abs(dy) > abs(dx) * 1.5f -> BAR
                else -> null
            }
            if (millis >= 350 || travelled >= 12f * (fingers - 1).coerceAtLeast(1)) return null
            return when (fingers) {
                2 -> UNDO
                3 -> REDO
                4 -> FIT
                else -> null
            }
        }
    }
}
