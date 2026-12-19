package com.vibesync.android

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.appcompat.app.AppCompatActivity
import com.vibesync.android.navigation.VibeSyncNavigationApp
import com.vibesync.shared.data.AutoSaveLifecycle
import com.vibesync.shared.security.AndroidVaultManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

class MainActivity : AppCompatActivity() {
    private var deepLinkRoute by mutableStateOf<String?>(null)
    private var appLocked by mutableStateOf(false)
    private lateinit var vaultManager: AndroidVaultManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        vaultManager = AndroidVaultManager(applicationContext)
        appLocked = vaultManager.shouldLockOnLaunch()
        deepLinkRoute = intent?.dataString
        setContent {
            VibeSyncNavigationApp(
                startRoute = deepLinkRoute,
                appLocked = appLocked,
                onAppUnlocked = {
                    vaultManager.clearBackgroundMarker()
                    appLocked = false
                }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        deepLinkRoute = intent.dataString
    }

    override fun onResume() {
        super.onResume()
        if (::vaultManager.isInitialized) {
            if (vaultManager.shouldLockAfterBackground()) appLocked = true
            else vaultManager.clearBackgroundMarker()
        }
    }

    override fun onStop() {
        if (::vaultManager.isInitialized) vaultManager.recordBackground()
        runBlocking(Dispatchers.IO) { AutoSaveLifecycle.flushAll() }
        super.onStop()
    }
}
