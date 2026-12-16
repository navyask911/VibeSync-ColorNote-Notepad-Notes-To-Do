package com.vibesync.desktop

import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import com.vibesync.shared.VibeSyncApp

fun main() = application {
    Window(
        onCloseRequest = ::exitApplication,
        title = "VibeSync"
    ) {
        VibeSyncApp()
    }
}
