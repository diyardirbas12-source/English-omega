package com.englishomega.app.domain

enum class CefrLevel(val title: String, val descriptionArabic: String) {
    A1("Beginner", "مبتدئ: عبارات يومية وجمل بسيطة"),
    A2("Elementary", "أساسي: تواصل مباشر في مواقف مألوفة"),
    B1("Intermediate", "متوسط: التعامل مع موضوعات العمل والحياة"),
    B2("Upper-Intermediate", "فوق المتوسط: نقاش واضح ومفصل"),
    C1("Advanced", "متقدم: استخدام مرن ودقيق للغة"),
    C2("Proficient", "إتقان: فهم وإنتاج لغة بمستوى عالٍ جداً");

    companion object {
        fun from(value: String): CefrLevel =
            entries.firstOrNull { it.name == value.uppercase() } ?: B1
    }
}
