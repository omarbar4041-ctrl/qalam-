package com.qalam.app

/** [bar] features become a button in "شريطي"; the others are switches. */
data class Feature(val id: String, val title: String, val bar: Boolean = true)

val allFeatures = listOf(
    Feature("bubble", "دائرة الأقلام والألوان العائمة", bar = false),
    Feature("flip", "شريط تقليب الصفحات (بدون تغيير القلم)", bar = false),
    Feature("pen_teacher", "حبر المنصات"), Feature("pen_ink", "حبر سائل"), Feature("pen_ball", "قلم جاف"),
    Feature("pen_pencil", "قلم رصاص"), Feature("pen_cal", "خط عربي"), Feature("pen_hl", "هايلايتر"),
    Feature("w_thin", "سمك رفيع"), Feature("w_med", "سمك متوسط"), Feature("w_thick", "سمك عريض"),
    Feature("d_light", "هايلايتر خفيف"), Feature("d_strong", "هايلايتر قوي"),
    Feature("eraser", "ممحاة"), Feature("erase_part", "ممحاة جزء/كامل"), Feature("erase_area", "ممحاة بالتحويط"),
    Feature("erase_pen", "امسح القلم فقط"), Feature("erase_hl", "امسح الهايلايتر فقط"), Feature("clear_page", "امسح الصفحة"),
    Feature("lasso", "تحديد"), Feature("snip", "قص لصفحة جديدة"),
    Feature("shape_auto", "أشكال تلقائية"), Feature("shape_arrow", "سهم"), Feature("shape_bracket", "قوس"),
    Feature("shape_link", "سهم ربط"), Feature("shape_table", "جدول"), Feature("shape_cover", "إخفاء الإجابة"),
    Feature("laser", "ليزر"), Feature("spot", "بقعة ضوء"), Feature("temp", "حبر مؤقت"), Feature("curtain", "ستارة"),
    Feature("undo", "تراجع"), Feature("redo", "إعادة"), Feature("fit", "ملء العرض"), Feature("zoom2", "زوم 2×"),
    Feature("lock", "قفل الزوم"), Feature("finger", "الكتابة بالإصبع"), Feature("scribble", "المسح بالشخبطة"),
    Feature("hand", "المسح بظهر اليد"),
    Feature("pages", "اختيار صفحة بالصور"), Feature("first", "أول صفحة"), Feature("last", "آخر صفحة"),
    Feature("new", "صفحة جديدة"), Feature("dup", "نسخ الصفحة"), Feature("del", "حذف الصفحة"),
    Feature("paper", "تغيير نوع الورق"),
    Feature("tpl_parsing", "قالب جدول إعراب"), Feature("tpl_mind", "قالب خريطة ذهنية"),
    Feature("tpl_verse", "قالب بيت شعر"), Feature("tpl_simile", "قالب أركان التشبيه"),
    Feature("replay", "إعادة الكتابة"), Feature("pdf", "تصدير PDF"), Feature("png", "تصدير صورة"),
    Feature("present", "وضع الشرح"),
)
