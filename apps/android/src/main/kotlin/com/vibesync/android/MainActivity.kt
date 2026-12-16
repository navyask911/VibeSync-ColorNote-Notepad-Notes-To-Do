package com.vibesync.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.vibesync.shared.VibeSyncApp
import com.vibesync.shared.data.AutoSaveLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            VibeSyncApp()
        }
    }

    override fun onStop() {
        // Complete pending local writes before Android backgrounds/stops this activity.
        runBlocking(Dispatchers.IO) {
            AutoSaveLifecycle.flushAll()
        }
        super.onStop()
    }
}
