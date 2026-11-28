package com.englishomega.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val NightScheme = darkColorScheme(
    primary = Color(0xFF9B8CFF),
    secondary = Color(0xFF65D6C4),
    background = Color(0xFF0B0D14),
    surface = Color(0xFF151925),
    onBackground = Color(0xFFF3F4FA),
    onSurface = Color(0xFFF3F4FA)
)

data class ChatMessage(val text: String, val fromTutor: Boolean)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = NightScheme) {
                EnglishOmegaApp()
            }
        }
    }
}

@Composable
private fun EnglishOmegaApp() {
    var input by remember { mutableStateOf("") }
    var messages by remember {
        mutableStateOf(
            listOf(
                ChatMessage("Hello! I'm Emma, your English tutor. What would you like to practise today?", true),
                ChatMessage("I want to improve my English speaking.", false),
                ChatMessage("Excellent. Let's practise step by step. Tell me about your work in three sentences.", true)
            )
        )
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    modifier = Modifier.size(52.dp),
                    shape = CircleShape,
                    color = Color(0xFF292342)
                ) {
                    BoxInitials()
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("ENGLISH Ω", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text("Your personal English tutor", color = Color(0xFFAAAFC2), fontSize = 12.sp)
                }
                Spacer(Modifier.weight(1f))
                Text("B1", color = MaterialTheme.colorScheme.secondary, fontWeight = FontWeight.Bold)
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(22.dp)
            ) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Text("Today’s practice", color = Color(0xFFAAAFC2), fontSize = 12.sp)
                    Text("Speak with Emma", fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
                    Text("Conversation • Vocabulary • Corrections", color = Color(0xFFAAAFC2), fontSize = 12.sp)
                }
            }

            Text("Conversation", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(messages) { message ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = if (message.fromTutor) Arrangement.Start else Arrangement.End
                    ) {
                        Card(
                            modifier = Modifier.fillMaxWidth(0.88f),
                            colors = CardDefaults.cardColors(
                                containerColor = if (message.fromTutor) MaterialTheme.colorScheme.surface else Color(0xFF292342)
                            ),
                            shape = RoundedCornerShape(18.dp)
                        ) {
                            Text(
                                message.text,
                                modifier = Modifier.padding(14.dp),
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 14.sp
                            )
                        }
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Write in English…") },
                    shape = RoundedCornerShape(18.dp),
                    singleLine = true
                )
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = {
                        val question = input.trim()
                        if (question.isNotEmpty()) {
                            messages = messages + ChatMessage(question, false) +
                                ChatMessage(
                                    "Thanks for your answer. This starter version is using a local demo tutor; AI-powered feedback will be connected in the next implementation stage.",
                                    true
                                )
                            input = ""
                        }
                    },
                    enabled = input.isNotBlank(),
                    modifier = Modifier.size(52.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)
                ) {
                    Icon(Icons.Default.Send, contentDescription = "Send")
                }
            }
            Text(
                "Text demo is active • Voice and live AI are not connected yet",
                color = Color(0xFF858BA0),
                fontSize = 11.sp,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
        }
    }
}

@Composable
private fun BoxInitials() {
    androidx.compose.foundation.layout.Box(
        modifier = Modifier.fillMaxSize().background(Color(0xFF292342)),
        contentAlignment = Alignment.Center
    ) {
        Text("E", fontSize = 25.sp, fontWeight = FontWeight.Bold, color = Color(0xFFD8D0FF))
    }
}
