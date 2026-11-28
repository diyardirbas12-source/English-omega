package com.englishomega.app.domain

data class PlacementQuestion(
    val id: String,
    val level: CefrLevel,
    val prompt: String,
    val choices: List<String>,
    val correctIndex: Int,
    val explanationArabic: String
)

data class PlacementResult(
    val estimatedLevel: CefrLevel,
    val scoreByLevel: Map<CefrLevel, Int>,
    val answered: Int,
    val correct: Int,
    val confidence: String
)

/**
 * Compact diagnostic set for initial routing, not an official CEFR certificate.
 * Items cover core grammar and functional language; reading, listening and speaking
 * require separate skill-specific evidence before a high-stakes placement decision.
 */
object CefrPlacementAssessment {
    val questions: List<PlacementQuestion> = listOf(
        PlacementQuestion("a1-1", CefrLevel.A1, "She ___ from Syria.", listOf("am", "is", "are", "be"), 1, "نستخدم is مع المفرد الغائب she."),
        PlacementQuestion("a1-2", CefrLevel.A1, "Choose the correct greeting.", listOf("Good morning", "Yesterday", "Because", "Usually"), 0, "Good morning تحية صباحية."),
        PlacementQuestion("a1-3", CefrLevel.A1, "I have ___ apple.", listOf("a", "an", "the", "no article"), 1, "نستخدم an قبل صوت العلة في apple."),
        PlacementQuestion("a2-1", CefrLevel.A2, "They ___ to work every day.", listOf("go", "goes", "going", "gone"), 0, "مع they نستخدم الفعل بصيغته الأساسية في المضارع البسيط."),
        PlacementQuestion("a2-2", CefrLevel.A2, "There isn't ___ milk left.", listOf("some", "many", "any", "few"), 2, "تستخدم any غالباً في النفي مع الأسماء غير المعدودة."),
        PlacementQuestion("a2-3", CefrLevel.A2, "We visited Aleppo ___.", listOf("tomorrow", "last week", "now", "every day"), 1, "last week تشير إلى زمن ماضٍ منتهٍ."),
        PlacementQuestion("b1-1", CefrLevel.B1, "If I have time, I ___ study.", listOf("will", "would have", "had", "am"), 0, "الشرط الأول: If + present simple, will + base verb."),
        PlacementQuestion("b1-2", CefrLevel.B1, "I have worked here ___ 2022.", listOf("for", "since", "during", "from"), 1, "since تُستخدم مع نقطة بداية زمنية."),
        PlacementQuestion("b1-3", CefrLevel.B1, "Despite ___ tired, she finished the report.", listOf("be", "was", "being", "to be"), 2, "بعد despite يأتي اسم أو gerund، لذلك being."),
        PlacementQuestion("b2-1", CefrLevel.B2, "By the time we arrived, the meeting ___.", listOf("starts", "has started", "had started", "will start"), 2, "الماضي التام يصف حدثاً اكتمل قبل حدث آخر في الماضي."),
        PlacementQuestion("b2-2", CefrLevel.B2, "The proposal, ___ was submitted yesterday, needs review.", listOf("who", "where", "which", "whose"), 2, "which تعود على proposal غير العاقل."),
        PlacementQuestion("b2-3", CefrLevel.B2, "The editor insisted that the headline ___ revised.", listOf("is", "be", "was", "being"), 1, "بعد insist that في هذا التركيب الرسمي يمكن استخدام صيغة subjunctive: be."),
        PlacementQuestion("c1-1", CefrLevel.C1, "Hardly ___ the announcement when the phones began ringing.", listOf("had they made", "they had made", "they made", "have they made"), 0, "بعد hardly في بداية الجملة يحدث قلب: had + subject + past participle."),
        PlacementQuestion("c1-2", CefrLevel.C1, "The report was criticised for being unduly ___.", listOf("speculation", "speculative", "speculate", "speculatively"), 1, "نحتاج صفة بعد being؛ speculative تعني قائماً على التخمين."),
        PlacementQuestion("c1-3", CefrLevel.C1, "Her account is broadly consistent ___ the available evidence.", listOf("to", "at", "with", "for"), 2, "التعبير الثابت consistent with."),
        PlacementQuestion("c2-1", CefrLevel.C2, "Choose the closest meaning of 'to qualify a claim'.", listOf("To make it absolute", "To limit its scope or force", "To repeat it verbatim", "To withdraw all evidence"), 1, "qualify a claim تعني تقييد نطاق الادعاء أو تخفيف إطلاقه."),
        PlacementQuestion("c2-2", CefrLevel.C2, "The minister's remarks were deliberately ____, leaving room for several interpretations.", listOf("unequivocal", "ambiguous", "redundant", "conclusive"), 1, "ambiguous تعني ملتبسة وتحتمل أكثر من تفسير."),
        PlacementQuestion("c2-3", CefrLevel.C2, "Which phrase most precisely signals a cautious inference?", listOf("This proves beyond doubt", "It is self-evident that", "The evidence appears to suggest", "There is no conceivable alternative"), 2, "The evidence appears to suggest صياغة حذرة لا تدعي اليقين.")
    )

    fun assess(answers: Map<String, Int>): PlacementResult {
        val answeredQuestions = questions.filter { answers.containsKey(it.id) }
        val scores = CefrLevel.entries.associateWith { level ->
            questions.filter { it.level == level && answers.containsKey(it.id) }
                .count { answers[it.id] == it.correctIndex }
        }
        val totalByLevel = CefrLevel.entries.associateWith { level ->
            questions.count { it.level == level && answers.containsKey(it.id) }
        }
        var reached = CefrLevel.A1
        for (level in CefrLevel.entries) {
            val total = totalByLevel.getValue(level)
            if (total == 0) break
            if (scores.getValue(level) >= 2) reached = level else break
        }
        val correct = answeredQuestions.count { answers[it.id] == it.correctIndex }
        val confidence = when {
            answeredQuestions.size < 6 -> "منخفضة: أجب عن ستة أسئلة على الأقل"
            answeredQuestions.size < questions.size -> "متوسطة: الاختبار غير مكتمل"
            else -> "أعلى نسبياً ضمن هذا الاختبار القصير؛ يلزم تقييم المهارات الأربع"
        }
        return PlacementResult(reached, scores, answeredQuestions.size, correct, confidence)
    }
}
