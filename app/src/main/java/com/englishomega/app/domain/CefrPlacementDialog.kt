package com.englishomega.app.domain

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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

@Composable
fun CefrPlacementDialog(
    onDismiss: () -> Unit,
    onComplete: (PlacementResult) -> Unit
) {
    var answers by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    var result by remember { mutableStateOf<PlacementResult?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("اختبار تحديد المستوى CEFR") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (result == null) {
                    Text("اختر إجابة لكل سؤال. النتيجة تقديرية وليست شهادة رسمية.")
                    LazyColumn(Modifier.heightIn(max = 480.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(CefrPlacementAssessment.questions, key = { it.id }) { question ->
                            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                                Column(Modifier.fillMaxWidth().padding(10.dp)) {
                                    Text("${question.level.name} · ${question.prompt}", style = MaterialTheme.typography.titleSmall)
                                    question.choices.forEachIndexed { index, choice ->
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            RadioButton(
                                                selected = answers[question.id] == index,
                                                onClick = { answers = answers + (question.id to index) }
                                            )
                                            Text(choice, style = MaterialTheme.typography.bodyMedium)
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Text("المستوى التقديري: ${result!!.estimatedLevel.name}", style = MaterialTheme.typography.headlineSmall)
                    Text("الإجابات الصحيحة: ${result!!.correct} من ${result!!.answered}")
                    Text(result!!.confidence, style = MaterialTheme.typography.bodySmall)
                    result!!.scoreByLevel.forEach { (level, score) ->
                        Text("${level.name}: $score / 3")
                    }
                }
            }
        },
        confirmButton = {
            if (result == null) {
                Button(enabled = answers.isNotEmpty(), onClick = {
                    result = CefrPlacementAssessment.assess(answers)
                    onComplete(result!!)
                }) { Text("تصحيح الاختبار") }
            } else {
                Button(onClick = onDismiss) { Text("إنهاء") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إغلاق") } }
    )
}
