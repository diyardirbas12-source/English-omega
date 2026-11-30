package com.englishomega.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color

private val EnglishOmegaColorScheme = darkColorScheme(
    primary = Color(0xFFB4A7FF),
    secondary = Color(0xFF65D6C4),
    background = Color(0xFF090C14),
    surface = Color(0xFF151B29),
    onBackground = Color(0xFFF4F4FA),
    onSurface = Color(0xFFF4F4FA)
)

/** Single Android entry point. The WebView hosts the same PWA used by the web edition. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = EnglishOmegaColorScheme) {
                PwaExperienceScreen()
            }
        }
    }
}
