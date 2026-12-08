package com.teama.laserguide

object Texts {
    private val AR = mapOf(
        "title" to "الليزر — دليل السنترة",
        "header" to "🎯  دليل الليزر",
        "settings_btn" to "⚙  الإعدادات",
        "settings_close" to "✕  إغلاق",
        "language" to "🌐  اللغة",
        "camera" to "📷  الكاميرا (OTG)",
        "mask_preview" to "🔍  معاينة الليزر",
        "laser_power" to "⚡  قوة الليزر",
        "filter_section" to "🧹  إزالة التشوهات",
        "centering" to "🎯  السنترة",
        "saturation" to "التشبع",
        "min_area" to "أقل مساحة",
        "roundness" to "الاستدارة",
        "filter_check" to "تفعيل فلتر الاستدارة",
        "roi_radius" to "نصف قطر ROI",
        "deadband" to "التسامح",
        "live_data" to "📊  البيانات المباشرة",
        "credit" to "تصميم المهندس محمد طعيمه",
        "phone" to "📞  01093087546",
        "no_laser" to "لا يوجد ليزر داخل ROI",
        "waiting_cam" to "في انتظار كاميرا OTG...",
        "no_cam" to "No OTG Camera",
        "cam_disconnected" to "OTG Camera Disconnected",
        "blobs" to "النقاط"
    )

    private val EN = mapOf(
        "title" to "Laser Centering — Screw Guide",
        "header" to "🎯  LASER GUIDE",
        "settings_btn" to "⚙  Settings",
        "settings_close" to "✕  Close",
        "language" to "🌐  Language",
        "camera" to "📷  OTG Camera",
        "mask_preview" to "🔍  Laser Preview",
        "laser_power" to "⚡  Laser Power",
        "filter_section" to "🧹  De-noising",
        "centering" to "🎯  Centering",
        "saturation" to "Saturation",
        "min_area" to "Min Area",
        "roundness" to "Roundness",
        "filter_check" to "Enable roundness filter",
        "roi_radius" to "ROI Radius",
        "deadband" to "Deadband",
        "live_data" to "📊  LIVE DATA",
        "credit" to "Designed by Eng. Mohamed Teama",
        "phone" to "📞  01093087546",
        "no_laser" to "No laser in ROI",
        "waiting_cam" to "Waiting for OTG camera...",
        "no_cam" to "No OTG Camera",
        "cam_disconnected" to "OTG Camera Disconnected",
        "blobs" to "Blobs"
    )

    fun get(lang: String, key: String): String {
        val map = if (lang == "ar") AR else EN
        return map[key] ?: key
    }
}
