package com.gametranslator.app

object GameDictionary {
    private val gta = mapOf(
        "wasted" to "لقد مت", "busted" to "تم القبض عليك",
        "mission passed" to "نجحت المهمة", "mission failed" to "فشلت المهمة",
        "mission complete" to "اكتملت المهمة", "retry" to "إعادة المحاولة",
        "skip" to "تخطي", "replay" to "إعادة", "continue" to "متابعة",
        "resume" to "استئناف", "new game" to "لعبة جديدة", "load game" to "تحميل لعبة",
        "save game" to "حفظ اللعبة", "story mode" to "طور القصة", "story" to "القصة",
        "settings" to "الإعدادات", "map" to "الخريطة", "brief" to "الموجز",
        "stats" to "الإحصائيات", "game" to "اللعبة", "gallery" to "المعرض",
        "controls" to "التحكم", "audio" to "الصوت", "display" to "العرض",
        "graphics" to "الرسوميات", "weapons" to "الأسلحة", "ammo" to "الذخيرة",
        "health" to "الصحة", "armor" to "الدرع", "wanted level" to "مستوى المطاردة",
        "garage" to "الكراج", "safehouse" to "البيت الآمن", "heist" to "عملية السطو",
        "getaway vehicle" to "سيارة الهروب", "lose the cops" to "اهرب من الشرطة",
        "lose the wanted level" to "تخلص من مطاردة الشرطة",
        "get in the car" to "اركب السيارة", "quit" to "خروج", "back" to "رجوع",
        "select" to "اختيار", "confirm" to "تأكيد", "cancel" to "إلغاء"
    )

    fun lookup(text: String): String? =
        gta[text.lowercase().replace(Regex("[^a-z ]"), "").replace(Regex(" +"), " ").trim()]
}
