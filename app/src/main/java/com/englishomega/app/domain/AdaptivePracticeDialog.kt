package com.englishomega.app.domain

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.englishomega.app.data.room.ExerciseAttemptEntity
import com.englishomega.app.data.room.LearningDao
import kotlinx.coroutines.launch

@Composable
fun AdaptivePracticeDialog(
    dao: LearningDao,
    level: CefrLevel,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val saved by dao.observeExerciseAttempts().collectAsState(initial = emptyList())
    val attempts = remember(saved) {
        saved.map {
            ExerciseAttempt(it.exerciseId, CefrLevel.from(it.level),
                runCatching { ExerciseType.valueOf(it.type) }.getOrDefault(ExerciseType.GRAMMAR),
                it.correct, it.answeredAt)
        }
    }
    val recommendation = remember(attempts, level) {
        AdaptiveLearningEngine().recommend(attempts, level)
    }
    val levelQuestions = remember(level) {
        CefrPlacementAssessment.questions.filter { it.level == level }
    }
    val question = levelQuestions.getOrNull(attempts.count { it.level == level } % levelQuestions.size.coerceAtLeast(1))
    var selected by remember(question?.id) { mutableIntStateOf(-1) }
    var feedback by remember(question?.id) { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("تدريب تكيفي · ${level.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("عدد المحاولات: ${attempts.size} · الدقة الأخيرة: ${recommendation.accuracy}%")
                Text("مجال التركيز المقترح: ${recommendation.focus.name}")
                if (question == null) {
                    Text("لا توجد أسئلة لهذا المستوى حالياً.")
                } else {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(Modifier.fillMaxWidth().padding(12.dp)) {
                            Text(question.prompt, style = MaterialTheme.typography.titleMedium)
                            question.choices.forEachIndexed { index, choice ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    RadioButton(selected = selected == index, onClick = { selected = index })
                                    Text(choice)
                                }
                            }
                        }
                    }
                    feedback?.let { Text(it, color = MaterialTheme.colorScheme.secondary) }
                }
                if (recommendation.shouldAdvance) {
                    Text("أظهرت المحاولات أداءً يسمح بتجربة المستوى ${recommendation.nextLevel.name}.", color = MaterialTheme.colorScheme.primary)
                }
            }
        },
        confirmButton = {
            Button(
                enabled = question != null && selected >= 0 && feedback == null && !busy,
                onClick = {
                    val q = question ?: return@Button
                    val correct = selected == q.correctIndex
                    feedback = if (correct) "صحيح. ${q.explanationArabic}"
                        else "الإجابة الصحيحة: ${q.choices[q.correctIndex]}. ${q.explanationArabic}"
                    busy = true
                    scope.launch {
                        dao.insertExerciseAttempt(
                            ExerciseAttemptEntity(
                                exerciseId = q.id,
                                level = q.level.name,
                                type = ExerciseType.GRAMMAR.name,
                                correct = correct
                            )
                        )
                        busy = false
                    }
                }
            ) { Text("تحقق من الإجابة") }
        },
        dismissButton = {
            Row {
                if (feedback != null) {
                    TextButton(onClick = {
                        selected = -1
                        feedback = null
                    }) { Text("السؤال التالي") }
                }
                TextButton(onClick = onDismiss) { Text("إغلاق") }
            }
        }
    )
}
