package com.vibesync.android

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.vibesync.android.navigation.VibeSyncNavigationApp
import com.vibesync.shared.data.AutoSaveLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

class MainActivity : ComponentActivity() {
    private var deepLinkRoute by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        deepLinkRoute = intent?.dataString
        setContent {
            VibeSyncNavigationApp(startRoute = deepLinkRoute)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        deepLinkRoute = intent.dataString
    }

    override fun onStop() {
        // Complete pending local writes before Android backgrounds/stops this activity.
        runBlocking(Dispatchers.IO) {
            AutoSaveLifecycle.flushAll()
        }
        super.onStop()
    }
}
