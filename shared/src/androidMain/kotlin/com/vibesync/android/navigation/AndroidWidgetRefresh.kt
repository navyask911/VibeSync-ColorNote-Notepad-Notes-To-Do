package com.vibesync.android.navigation

import android.content.Context
import android.content.Intent

/**
 * Crosses the shared-app to Android-widget boundary without introducing a dependency from
 * the shared module back to the application module. The broadcasts are explicit and local.
 */
object AndroidWidgetRefresh {
    const val ACTION_REFRESH_WIDGETS = "com.vibesync.android.widgets.action.REFRESH"

    private val providerClasses = listOf(
        "com.vibesync.android.widgets.QuickStickyWidgetProvider",
        "com.vibesync.android.widgets.SingleNoteWidgetProvider",
        "com.vibesync.android.widgets.ChecklistWidgetProvider"
    )

    fun request(context: Context) {
        val appContext = context.applicationContext
        providerClasses.forEach { className ->
            appContext.sendBroadcast(
                Intent(ACTION_REFRESH_WIDGETS).setClassName(appContext, className)
            )
        }
    }
}
