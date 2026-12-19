package com.vibesync.android.monetization

import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.libraries.ads.mobile.sdk.MobileAds
import com.google.android.libraries.ads.mobile.sdk.banner.AdSize
import com.google.android.libraries.ads.mobile.sdk.banner.AdView
import com.google.android.libraries.ads.mobile.sdk.banner.BannerAd
import com.google.android.libraries.ads.mobile.sdk.banner.BannerAdRequest
import com.google.android.libraries.ads.mobile.sdk.common.AdLoadCallback
import com.google.android.libraries.ads.mobile.sdk.common.LoadAdError
import com.google.android.libraries.ads.mobile.sdk.common.RequestConfiguration
import com.google.android.libraries.ads.mobile.sdk.initialization.InitializationConfig
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

private const val ADS_APPLICATION_ID_META = "com.google.android.gms.ads.APPLICATION_ID"
private const val ADS_BANNER_META = "com.vibesync.android.ADMOB_BANNER_ID"

/** UMP consent must be processed before the Google Mobile Ads SDK initializes. */
class AdsStartupGate(
    private val requestConsent: suspend () -> Boolean,
    private val initializeAds: suspend () -> Unit
) {
    suspend fun prepare(): Boolean {
        if (!requestConsent()) return false
        initializeAds()
        return true
    }
}

class GoogleAdsController(private val context: Context) {
    companion object {
        private fun buildInitializationConfig(appId: String): InitializationConfig =
            InitializationConfig.Builder(appId)
                .disableSdkCrashReporting()
                .setRequestConfiguration(
                    RequestConfiguration.Builder()
                        .setCoarseLocationCollectionEnabled(false)
                        .build()
                )
                .build()

        /** Uses the production initialization path for instrumentation verification. */
        fun isSdkCrashReportingDisabledForTesting(): Boolean =
            buildInitializationConfig("ca-app-pub-3940256099942544~3347511713")
                .sdkCrashReportingDisabled
    }

    private var initialized = false
    private val initializationMutex = Mutex()
    private val consentInformation: ConsentInformation by lazy {
        UserMessagingPlatform.getConsentInformation(context.applicationContext)
    }

    suspend fun prepare(activity: Activity): Boolean {
        val gate = AdsStartupGate(
            requestConsent = { requestConsent(activity) },
            initializeAds = { initializeAds() }
        )
        return gate.prepare()
    }

    fun privacyOptionsRequired(): Boolean =
        consentInformation.privacyOptionsRequirementStatus ==
            ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED

    fun showPrivacyOptions(activity: Activity, onDismissed: () -> Unit) {
        UserMessagingPlatform.showPrivacyOptionsForm(activity) { onDismissed() }
    }

    private suspend fun requestConsent(activity: Activity): Boolean =
        suspendCancellableCoroutine { continuation ->
            val parameters = ConsentRequestParameters.Builder().build()
            consentInformation.requestConsentInfoUpdate(
                activity,
                parameters,
                {
                    UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) {
                        if (continuation.isActive) {
                            continuation.resume(consentInformation.canRequestAds())
                        }
                    }
                },
                {
                    if (continuation.isActive) {
                        // UMP can use a valid consent decision cached from an earlier launch.
                        continuation.resume(consentInformation.canRequestAds())
                    }
                }
            )
        }

    private suspend fun initializeAds() {
        initializationMutex.withLock {
            if (initialized) return
            val appId = appMetadataString(context, ADS_APPLICATION_ID_META)
            check(appId.isNotBlank()) {
                "A Google Mobile Ads application ID is required for advertising."
            }
            withContext(Dispatchers.IO) {
                suspendCancellableCoroutine<Unit> { continuation ->
                    val config = buildInitializationConfig(appId)
                    MobileAds.initialize(context.applicationContext, config) {
                        initialized = true
                        if (continuation.isActive) continuation.resume(Unit)
                    }
                }
            }
        }
    }
}

/** Android 1.1.0 uses consent-gated AdMob Home Feed banners and has no in-app purchases. */
class AndroidMonetizationRuntime(context: Context) {
    private val adsController = GoogleAdsController(context.applicationContext)

    suspend fun prepareFreeAds(activity: Activity): Boolean =
        adsController.prepare(activity)

    fun privacyOptionsRequired(): Boolean =
        adsController.privacyOptionsRequired()

    fun showPrivacyOptions(activity: Activity, onDismissed: () -> Unit) {
        adsController.showPrivacyOptions(activity, onDismissed)
    }
}

private fun appMetadataString(context: Context, key: String): String {
    val metadata = context.packageManager
        .getApplicationInfo(context.packageName, PackageManager.GET_META_DATA).metaData
        ?: return ""
    return metadata.getString(key).orEmpty()
}

/** Every banner request uses the non-personalized-ad flag by default. */
fun nonPersonalizedAdRequestExtras(): Bundle =
    Bundle().apply { putInt("npa", 1) }

@Composable
fun AdMobFeedBanner(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val isPreviewMode = LocalInspectionMode.current
    val bannerUnitId = remember(context) {
        appMetadataString(context, ADS_BANNER_META)
    }
    if (bannerUnitId.isBlank()) return

    BoxWithConstraints(modifier.fillMaxWidth()) {
        val widthDp = maxWidth.value.toInt().coerceAtLeast(1)
        val adView = remember(context, bannerUnitId, widthDp) { AdView(context) }
        AndroidView(
            factory = { adView },
            modifier = Modifier.fillMaxWidth().height(50.dp)
        )
        LaunchedEffect(adView, bannerUnitId, widthDp, isPreviewMode) {
            if (!isPreviewMode) {
                val request = BannerAdRequest.Builder(bannerUnitId, AdSize.BANNER)
                    .setGoogleExtrasBundle(nonPersonalizedAdRequestExtras())
                    .build()
                adView.loadAd(request, object : AdLoadCallback<BannerAd> {
                    override fun onAdLoaded(ad: BannerAd) = Unit
                    override fun onAdFailedToLoad(adError: LoadAdError) = Unit
                })
            }
        }
        DisposableEffect(adView) {
            onDispose { adView.destroy() }
        }
    }
}
