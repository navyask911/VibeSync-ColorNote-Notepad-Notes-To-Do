package com.vibesync.shared

import com.vibesync.shared.R
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight

val TinosFontFamily = FontFamily(
    Font(R.font.tinos_regular, weight = FontWeight.Normal),
    Font(R.font.tinos_bold, weight = FontWeight.Bold),
    Font(R.font.tinos_italic, weight = FontWeight.Normal, style = FontStyle.Italic),
    Font(R.font.tinos_bold_italic, weight = FontWeight.Bold, style = FontStyle.Italic)
)
fun resolveVibeSyncAndroidFontFamily(choice: String): FontFamily = when (choice) {
    "serif" -> TinosFontFamily
    "mono" -> FontFamily.Monospace
    "cursive" -> FontFamily.Cursive
    else -> FontFamily.SansSerif
}
