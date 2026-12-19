package com.vibesync.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.vibesync.android.monetization.AdsStartupGate
import com.vibesync.android.monetization.GoogleAdsController
import com.vibesync.android.monetization.nonPersonalizedAdRequestExtras
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MonetizationWorkflowTest {
    @Test
    fun umpConsentIsProcessedBeforeAdsInitialization() = runBlocking {
        val events = mutableListOf<String>()
        val gate = AdsStartupGate(
            requestConsent = { events += "ump-consent"; true },
            initializeAds = { events += "gma-initialize" }
        )

        assertTrue(gate.prepare())
        assertEquals(listOf("ump-consent", "gma-initialize"), events)
    }

    @Test
    fun deniedOrUnavailableConsentNeverInitializesAds() = runBlocking {
        var initializationCount = 0
        val gate = AdsStartupGate(
            requestConsent = { false },
            initializeAds = { initializationCount++ }
        )

        assertFalse(gate.prepare())
        assertEquals(0, initializationCount)
    }

    @Test
    fun bannerRequestsDefaultToNonPersonalizedAds() {
        val extras = nonPersonalizedAdRequestExtras()

        assertEquals(1, extras.getInt("npa"))
        assertEquals(setOf("npa"), extras.keySet())
    }

    @Test
    fun googleMobileAdsInitializationDisablesSdkCrashHandler() {
        assertTrue(GoogleAdsController.isSdkCrashReportingDisabledForTesting())
    }
}
