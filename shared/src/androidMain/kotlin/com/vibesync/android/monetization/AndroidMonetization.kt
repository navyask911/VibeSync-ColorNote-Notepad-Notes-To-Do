package com.vibesync.android.monetization

import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Base64
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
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
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.KeyStore
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyProperties
import android.content.SharedPreferences
import javax.crypto.SecretKeyFactory
import kotlin.coroutines.resume

const val PREMIUM_PRODUCT_ID = "vibesync_premium_annual"

fun isAnnualAutoRenewingBillingPhase(billingPeriod: String, recurrenceMode: Int): Boolean =
    billingPeriod == "P1Y" &&
        recurrenceMode == ProductDetails.RecurrenceMode.INFINITE_RECURRING
private const val ENTITLEMENT_ALIAS = "vibesync.premium.entitlement.v1"
private const val ENTITLEMENT_PREFS = "vibesync.premium.entitlement"
private const val ENTITLEMENT_CACHE_KEY = "encrypted_entitlement_v1"
private const val ENTITLEMENT_CACHE_AAD = "VibeSync-Premium-Entitlement-v1"
private const val MILLIS_PER_HOUR = 60L * 60L * 1000L
private const val MILLIS_PER_DAY = 24L * MILLIS_PER_HOUR
private const val ANNUAL_OFFLINE_CONTINUITY_MILLIS = 365L * MILLIS_PER_DAY
private const val FREE_CACHE_VALIDITY_MILLIS = 6L * MILLIS_PER_HOUR
private const val ADS_APPLICATION_ID_META = "com.google.android.gms.ads.APPLICATION_ID"
private const val ADS_BANNER_META = "com.vibesync.android.ADMOB_BANNER_ID"
private const val PLAY_PUBLIC_KEY_META = "com.vibesync.android.PLAY_BILLING_PUBLIC_KEY"
private const val TESTING_BILLING_KEY_PLACEHOLDER = "TESTING_BILLING_KEY_PLACEHOLDER"

enum class EntitlementTier { UNKNOWN, FREE, PREMIUM }

data class EntitlementStatus(
    val tier: EntitlementTier,
    val expiresAtMillis: Long = 0L,
    val verifiedAtMillis: Long = 0L,
    val pendingPurchase: Boolean = false,
    val source: String = "none"
) {
    val isPremium: Boolean get() = tier == EntitlementTier.PREMIUM
    val isResolved: Boolean get() = tier != EntitlementTier.UNKNOWN
    val canShowFreeAds: Boolean get() = tier == EntitlementTier.FREE

    companion object {
        val Unknown = EntitlementStatus(EntitlementTier.UNKNOWN)
    }
}

data class EntitlementSnapshot(
    val tier: EntitlementTier,
    val productId: String,
    val expiresAtMillis: Long,
    val verifiedAtMillis: Long,
    val purchaseTimeMillis: Long
)

data class ProductListing(
    val formattedPrice: String,
    val billingPeriod: String,
    val title: String
)

data class StorePurchase(
    val productIds: List<String>,
    val purchased: Boolean,
    val pending: Boolean,
    val purchaseTimeMillis: Long,
    val originalJson: String,
    val signature: String,
    val purchaseToken: String,
    val acknowledged: Boolean
)

data class VerifiedPurchase(
    val productId: String,
    val purchaseTimeMillis: Long,
    val purchaseToken: String,
    val acknowledged: Boolean
)

sealed interface PurchasesQuery {
    data class Success(val purchases: List<StorePurchase>) : PurchasesQuery
    data class Unavailable(val message: String) : PurchasesQuery
}

interface BillingGateway {
    fun setOnPurchasesUpdatedListener(listener: () -> Unit)
    suspend fun queryOwnedSubscriptions(): PurchasesQuery
    suspend fun queryProductListing(): ProductListing?
    suspend fun launchAnnualPurchase(activity: Activity): Boolean
    suspend fun acknowledgePurchase(purchaseToken: String)
}

fun interface PurchaseVerifier {
    fun verify(purchase: StorePurchase): VerifiedPurchase?
}

interface ProtectedEntitlementStore {
    fun load(): EntitlementSnapshot?
    fun save(snapshot: EntitlementSnapshot): Boolean
    fun clear()
    fun protectionLevel(): String
}

class GooglePlayPurchaseVerifier(
    private val publicKeyBase64: String,
    private val expectedPackageName: String? = null
) : PurchaseVerifier {
    override fun verify(purchase: StorePurchase): VerifiedPurchase? = runCatching {
        val configuredPublicKey = publicKeyBase64.trim()
        if (configuredPublicKey.isBlank() || configuredPublicKey == TESTING_BILLING_KEY_PLACEHOLDER) return null
        if (PREMIUM_PRODUCT_ID !in purchase.productIds || !purchase.purchased || purchase.pending) return null
        require(purchase.purchaseTimeMillis > 0L)
        val publicKeyBytes = Base64.decode(configuredPublicKey, Base64.DEFAULT)
        val publicKey = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(publicKeyBytes))
        publicKeyBytes.fill(0)
        val verifier = Signature.getInstance("SHA1withRSA")
        verifier.initVerify(publicKey)
        verifier.update(purchase.originalJson.toByteArray(StandardCharsets.UTF_8))
        val signatureBytes = Base64.decode(purchase.signature, Base64.DEFAULT)
        val valid = verifier.verify(signatureBytes)
        signatureBytes.fill(0)
        if (!valid) return null
        val signedJson = JSONObject(purchase.originalJson)
        if (signedJson.optString("productId") != PREMIUM_PRODUCT_ID) return null
        if (signedJson.optLong("purchaseTime") != purchase.purchaseTimeMillis) return null
        if (signedJson.optString("purchaseToken") != purchase.purchaseToken) return null
        if (signedJson.optInt("purchaseState", 0) != 0) return null
        if (!expectedPackageName.isNullOrBlank() &&
            signedJson.optString("packageName") != expectedPackageName) return null
        VerifiedPurchase(
            productId = PREMIUM_PRODUCT_ID,
            purchaseTimeMillis = purchase.purchaseTimeMillis,
            purchaseToken = purchase.purchaseToken,
            acknowledged = purchase.acknowledged
        )
    }.getOrNull()
}

/**
 * The entitlement is encrypted with a non-exportable Android Keystore AES-GCM key.
 * Android Keystore hardware backing varies by device; protectionLevel() reports the
 * actual security level rather than assuming StrongBox/TEE is always available.
 */
class AndroidKeystoreEntitlementStore(context: Context) : ProtectedEntitlementStore {
    private val preferences: SharedPreferences =
        context.applicationContext.getSharedPreferences(ENTITLEMENT_PREFS, Context.MODE_PRIVATE)

    override fun load(): EntitlementSnapshot? = runCatching {
        val encoded = preferences.getString(ENTITLEMENT_CACHE_KEY, null) ?: return null
        val envelope = Base64.decode(encoded, Base64.NO_WRAP)
        require(envelope.size > 12 + 16)
        val iv = envelope.copyOfRange(0, 12)
        val ciphertext = envelope.copyOfRange(12, envelope.size)
        val key = getOrCreateKey()
        requireHardwareBackedKey(key)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        cipher.updateAAD(ENTITLEMENT_CACHE_AAD.toByteArray(StandardCharsets.UTF_8))
        val plaintext = cipher.doFinal(ciphertext)
        val json = JSONObject(String(plaintext, StandardCharsets.UTF_8))
        val tier = EntitlementTier.valueOf(json.getString("tier"))
        val snapshot = EntitlementSnapshot(
            tier = tier,
            productId = json.optString("productId"),
            expiresAtMillis = json.getLong("expiresAtMillis"),
            verifiedAtMillis = json.getLong("verifiedAtMillis"),
            purchaseTimeMillis = json.optLong("purchaseTimeMillis")
        )
        iv.fill(0)
        ciphertext.fill(0)
        plaintext.fill(0)
        envelope.fill(0)
        snapshot
    }.getOrNull()

    override fun save(snapshot: EntitlementSnapshot): Boolean = runCatching {
        val json = JSONObject()
            .put("tier", snapshot.tier.name)
            .put("productId", snapshot.productId)
            .put("expiresAtMillis", snapshot.expiresAtMillis)
            .put("verifiedAtMillis", snapshot.verifiedAtMillis)
            .put("purchaseTimeMillis", snapshot.purchaseTimeMillis)
        val plaintext = json.toString().toByteArray(StandardCharsets.UTF_8)
        val key = getOrCreateKey()
        requireHardwareBackedKey(key)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        cipher.updateAAD(ENTITLEMENT_CACHE_AAD.toByteArray(StandardCharsets.UTF_8))
        val ciphertext = cipher.doFinal(plaintext)
        val envelope = cipher.iv + ciphertext
        val encoded = Base64.encodeToString(envelope, Base64.NO_WRAP)
        val saved = preferences.edit().putString(ENTITLEMENT_CACHE_KEY, encoded).commit()
        plaintext.fill(0)
        ciphertext.fill(0)
        envelope.fill(0)
        saved
    }.getOrDefault(false)

    override fun clear() {
        preferences.edit().remove(ENTITLEMENT_CACHE_KEY).commit()
    }

    override fun protectionLevel(): String = runCatching {
        val key = getOrCreateKey()
        val factory = SecretKeyFactory.getInstance(key.algorithm, "AndroidKeyStore")
        val info = factory.getKeySpec(key, KeyInfo::class.java) as KeyInfo
        if (info.isInsideSecureHardware) "hardware-backed Keystore" else "software-backed Android Keystore"
    }.getOrDefault("unknown")

    private fun getOrCreateKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = store.getKey(ENTITLEMENT_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val generator = KeyGenerator.getInstance("AES", "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                ENTITLEMENT_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private fun requireHardwareBackedKey(key: SecretKey) {
        val factory = SecretKeyFactory.getInstance(key.algorithm, "AndroidKeyStore")
        val info = factory.getKeySpec(key, KeyInfo::class.java) as KeyInfo
        check(info.isInsideSecureHardware) {
            "VibeSync Premium requires a hardware-backed Android Keystore for offline entitlement storage."
        }
    }
}

class SubscriptionRepository(
    private val billing: BillingGateway,
    private val cache: ProtectedEntitlementStore,
    private val verifier: PurchaseVerifier,
    private val clockMillis: () -> Long = { System.currentTimeMillis() }
) {
    private val _status = MutableStateFlow(EntitlementStatus.Unknown)
    val status: StateFlow<EntitlementStatus> = _status.asStateFlow()
    private val _product = MutableStateFlow<ProductListing?>(null)
    val product: StateFlow<ProductListing?> = _product.asStateFlow()
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init {
        billing.setOnPurchasesUpdatedListener {
            scope.launch { refresh() }
        }
    }

    fun restoreCachedEntitlement(): EntitlementStatus {
        val cached = readCachedSnapshot(clockMillis())
        val restored = cached?.toStatus("protected offline cache") ?: EntitlementStatus.Unknown
        _status.value = restored
        return restored
    }

    suspend fun refresh(): EntitlementStatus {
        val now = clockMillis()
        val cached = readCachedSnapshot(now)
        _status.value = cached?.toStatus("protected offline cache") ?: EntitlementStatus.Unknown

        val query: PurchasesQuery = try {
            billing.queryOwnedSubscriptions()
        } catch (failure: Exception) {
            PurchasesQuery.Unavailable(failure.message ?: "Google Play Billing is unavailable.")
        }
        return when (query) {
            is PurchasesQuery.Unavailable -> {
                // Keep a still-valid protected cache for offline continuity.
                _message.value = query.message
                _status.value
            }
            is PurchasesQuery.Success -> {
                val matching = query.purchases.filter { PREMIUM_PRODUCT_ID in it.productIds }
                val verified = matching.asSequence()
                    .filter { it.purchased && !it.pending }
                    .mapNotNull(verifier::verify)
                    .maxByOrNull { it.purchaseTimeMillis }
                if (verified != null) {
                    // Purchase.purchaseTime is the original subscription signup time and does not
                    // advance on renewal. queryPurchasesAsync returns only currently owned active
                    // subscriptions, so anchor the offline continuity window to this successful
                    // ownership check instead of the stale signup timestamp.
                    val expiry = now + ANNUAL_OFFLINE_CONTINUITY_MILLIS
                    if (expiry > now) {
                        val snapshot = EntitlementSnapshot(
                            tier = EntitlementTier.PREMIUM,
                            productId = PREMIUM_PRODUCT_ID,
                            expiresAtMillis = expiry,
                            verifiedAtMillis = now,
                            purchaseTimeMillis = verified.purchaseTimeMillis
                        )
                        val cacheSaved = cache.save(snapshot)
                        if (!verified.acknowledged) {
                            runCatching { billing.acknowledgePurchase(verified.purchaseToken) }
                        }
                        if (cacheSaved) {
                            _status.value = snapshot.toStatus("Google Play purchase signature")
                            _message.value = "VibeSync Premium is active."
                        } else {
                            // Do not grant a Premium state unless its offline entitlement is sealed by hardware.
                            _status.value = EntitlementStatus.Unknown
                            _message.value = "Google Play confirmed Premium, but this device cannot store the entitlement in hardware-backed Android Keystore. Premium remains locked on this device."
                        }
                    } else {
                        _status.value = saveFree(now, matching.any { it.pending })
                        _message.value = "The annual Premium entitlement has expired. Renew through Google Play to restore Premium."
                    }
                } else {
                    val pending = matching.any { it.pending }
                    _status.value = saveFree(now, pending)
                    _message.value = if (pending) {
                        "Your Google Play payment is pending. Premium activates after Google confirms payment."
                    } else {
                        "Free tier is active."
                    }
                }
                _status.value
            }
        }
    }

    suspend fun refreshProductListing(): ProductListing? {
        val listing = runCatching { billing.queryProductListing() }.getOrNull()
        _product.value = listing
        return listing
    }

    suspend fun restorePurchases(): EntitlementStatus {
        _message.value = "Checking purchases with Google Play…"
        return refresh()
    }

    suspend fun startPurchase(activity: Activity): Boolean {
        _message.value = "Opening Google Play…"
        val launched = runCatching { billing.launchAnnualPurchase(activity) }.getOrDefault(false)
        if (!launched) _message.value = "The annual subscription is not available from Google Play right now."
        return launched
    }

    fun clearMessage() {
        _message.value = null
    }

    private fun readCachedSnapshot(now: Long): EntitlementSnapshot? =
        runCatching { cache.load() }.getOrNull()
            ?.takeIf {
                it.productId == PREMIUM_PRODUCT_ID &&
                    it.expiresAtMillis > now &&
                    (it.tier == EntitlementTier.FREE || it.tier == EntitlementTier.PREMIUM)
            }

    private fun saveFree(now: Long, pending: Boolean): EntitlementStatus {
        val snapshot = EntitlementSnapshot(
            tier = EntitlementTier.FREE,
            productId = PREMIUM_PRODUCT_ID,
            expiresAtMillis = now + FREE_CACHE_VALIDITY_MILLIS,
            verifiedAtMillis = now,
            purchaseTimeMillis = 0L
        )
        cache.save(snapshot)
        return snapshot.toStatus("Google Play ownership query").copy(pendingPurchase = pending)
    }

    private fun EntitlementSnapshot.toStatus(sourceLabel: String) = EntitlementStatus(
        tier = tier,
        expiresAtMillis = expiresAtMillis,
        verifiedAtMillis = verifiedAtMillis,
        source = sourceLabel
    )
}

class GooglePlayBillingGateway(context: Context) : BillingGateway {
    private val appContext = context.applicationContext
    private var purchaseUpdateListener: () -> Unit = {}
    private val client: BillingClient = BillingClient.newBuilder(appContext)
        .setListener { _, _ -> purchaseUpdateListener() }
        .enablePendingPurchases(
            PendingPurchasesParams.newBuilder().enableOneTimeProducts().build()
        )
        .enableAutoServiceReconnection()
        .build()

    override fun setOnPurchasesUpdatedListener(listener: () -> Unit) {
        purchaseUpdateListener = listener
    }

    private suspend fun ensureConnected() {
        if (client.isReady) return
        withTimeout(8_000L) {
            suspendCancellableCoroutine<Unit> { continuation ->
                client.startConnection(object : BillingClientStateListener {
                    override fun onBillingSetupFinished(result: com.android.billingclient.api.BillingResult) {
                        if (!continuation.isActive) return
                        if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                            continuation.resume(Unit)
                        } else {
                            continuation.resumeWith(Result.failure(
                                IllegalStateException(result.debugMessage.ifBlank { "Google Play Billing connection failed." })
                            ))
                        }
                    }

                    override fun onBillingServiceDisconnected() {
                        if (continuation.isActive) {
                            continuation.resumeWith(Result.failure(
                                IllegalStateException("Google Play Billing service disconnected.")
                            ))
                        }
                    }
                })
            }
        }
    }

    override suspend fun queryOwnedSubscriptions(): PurchasesQuery = withContext(Dispatchers.Main.immediate) {
        try {
            ensureConnected()
            suspendCancellableCoroutine<PurchasesQuery> { continuation ->
                val params = QueryPurchasesParams.newBuilder()
                    .setProductType(BillingClient.ProductType.SUBS)
                    .build()
                client.queryPurchasesAsync(params) { result, purchases ->
                    if (!continuation.isActive) return@queryPurchasesAsync
                    if (result.responseCode != BillingClient.BillingResponseCode.OK) {
                        continuation.resume(PurchasesQuery.Unavailable(result.debugMessage))
                    } else {
                        continuation.resume(PurchasesQuery.Success(purchases.map(::toStorePurchase)))
                    }
                }
            }
        } catch (failure: Exception) {
            PurchasesQuery.Unavailable(failure.message ?: "Google Play Billing is unavailable.")
        }
    }

    override suspend fun queryProductListing(): ProductListing? = withContext(Dispatchers.Main.immediate) {
        runCatching {
            ensureConnected()
            suspendCancellableCoroutine { continuation ->
                val product = QueryProductDetailsParams.Product.newBuilder()
                    .setProductId(PREMIUM_PRODUCT_ID)
                    .setProductType(BillingClient.ProductType.SUBS)
                    .build()
                val params = QueryProductDetailsParams.newBuilder()
                    .setProductList(listOf(product))
                    .build()
                client.queryProductDetailsAsync(params) { result, response ->
                    if (!continuation.isActive) return@queryProductDetailsAsync
                    if (result.responseCode != BillingClient.BillingResponseCode.OK) {
                        continuation.resume(null)
                    } else {
                        val details = response.productDetailsList.firstOrNull()
                        val offer = details?.subscriptionOfferDetails?.firstOrNull { candidate ->
                            candidate.pricingPhases.pricingPhaseList.lastOrNull()?.let { phase ->
                                isAnnualAutoRenewingBillingPhase(phase.billingPeriod, phase.recurrenceMode)
                            } == true
                        }
                        val annualPhase = offer?.pricingPhases?.pricingPhaseList?.lastOrNull()
                        continuation.resume(
                            if (details == null || annualPhase == null) null
                            else ProductListing(
                                formattedPrice = annualPhase.formattedPrice,
                                billingPeriod = annualPhase.billingPeriod,
                                title = details.title
                            )
                        )
                    }
                }
            }
        }.getOrNull()
    }

    override suspend fun launchAnnualPurchase(activity: Activity): Boolean =
        withContext(Dispatchers.Main.immediate) {
            runCatching {
                ensureConnected()
                suspendCancellableCoroutine { continuation ->
                    val product = QueryProductDetailsParams.Product.newBuilder()
                        .setProductId(PREMIUM_PRODUCT_ID)
                        .setProductType(BillingClient.ProductType.SUBS)
                        .build()
                    val query = QueryProductDetailsParams.newBuilder().setProductList(listOf(product)).build()
                    client.queryProductDetailsAsync(query) { result, response ->
                        if (!continuation.isActive) return@queryProductDetailsAsync
                        val details = response.productDetailsList.firstOrNull()
                        val offer = details?.subscriptionOfferDetails?.firstOrNull { candidate ->
                            candidate.pricingPhases.pricingPhaseList.lastOrNull()?.let { phase ->
                                isAnnualAutoRenewingBillingPhase(phase.billingPeriod, phase.recurrenceMode)
                            } == true
                        }
                        if (result.responseCode != BillingClient.BillingResponseCode.OK ||
                            details == null || offer == null) {
                            continuation.resume(false)
                            return@queryProductDetailsAsync
                        }
                        val item = BillingFlowParams.ProductDetailsParams.newBuilder()
                            .setProductDetails(details)
                            .setOfferToken(offer.offerToken)
                            .build()
                        val flow = BillingFlowParams.newBuilder()
                            .setProductDetailsParamsList(listOf(item))
                            .build()
                        continuation.resume(
                            client.launchBillingFlow(activity, flow).responseCode ==
                                BillingClient.BillingResponseCode.OK
                        )
                    }
                }
            }.getOrDefault(false)
        }

    override suspend fun acknowledgePurchase(purchaseToken: String) = withContext(Dispatchers.Main.immediate) {
        suspendCancellableCoroutine { continuation ->
            val params = AcknowledgePurchaseParams.newBuilder()
                .setPurchaseToken(purchaseToken)
                .build()
            client.acknowledgePurchase(params) { result ->
                if (continuation.isActive) continuation.resume(Unit)
            }
        }
    }

    private fun toStorePurchase(purchase: Purchase) = StorePurchase(
        productIds = purchase.productsList.map { it.productId },
        purchased = purchase.purchaseState == Purchase.PurchaseState.PURCHASED,
        pending = purchase.purchaseState == Purchase.PurchaseState.PENDING,
        purchaseTimeMillis = purchase.purchaseTime,
        originalJson = purchase.originalJson,
        signature = purchase.signature,
        purchaseToken = purchase.purchaseToken,
        acknowledged = purchase.isAcknowledged
    )
}

object PremiumFeatureAccess {
    fun canExportPdf(isPremium: Boolean): Boolean = isPremium
    fun canScheduleBackups(isPremium: Boolean): Boolean = isPremium
    fun canUseCustomHexThemes(isPremium: Boolean): Boolean = isPremium
    fun canUseTypographyControls(isPremium: Boolean): Boolean = isPremium
    fun canViewNinetyDayHistory(isPremium: Boolean): Boolean = isPremium
    fun canCreateVaultLocks(isPremium: Boolean): Boolean = isPremium
}

/** A small injectable gate so tests can prove Premium never invokes UMP or AdMob. */
class AdsStartupGate(
    private val isPremiumNow: () -> Boolean,
    private val requestConsent: suspend () -> Boolean,
    private val initializeAds: suspend () -> Unit
) {
    suspend fun prepare(): Boolean {
        if (isPremiumNow()) return false
        if (!requestConsent()) return false
        if (isPremiumNow()) return false
        initializeAds()
        return true
    }
}

class GoogleAdsController(private val context: Context) {
    companion object {
        private fun buildInitializationConfig(appId: String): InitializationConfig =
            InitializationConfig.Builder(appId)
                // Do not let the advertising SDK register its default uncaught-exception handler.
                .disableSdkCrashReporting()
                .setRequestConfiguration(
                    RequestConfiguration.Builder()
                        .setCoarseLocationCollectionEnabled(false)
                        .build()
                )
                .build()

        /** Uses the same builder path as production initialization for instrumentation verification. */
        fun isSdkCrashReportingDisabledForTesting(): Boolean =
            buildInitializationConfig("ca-app-pub-3940256099942544~3347511713")
                .sdkCrashReportingDisabled
    }

    private var initialized = false
    private val initializationMutex = Mutex()
    private val consentInformation: ConsentInformation by lazy {
        UserMessagingPlatform.getConsentInformation(context.applicationContext)
    }

    suspend fun prepare(activity: Activity, isPremiumNow: () -> Boolean): Boolean {
        val gate = AdsStartupGate(
            isPremiumNow = isPremiumNow,
            requestConsent = { requestConsent(activity) },
            initializeAds = { initializeAds() }
        )
        return gate.prepare()
    }

    fun privacyOptionsRequired(isPremium: Boolean = false): Boolean = !isPremium &&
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
                        // UMP may have a valid consent decision cached from a prior launch.
                        continuation.resume(consentInformation.canRequestAds())
                    }
                }
            )
        }

    private suspend fun initializeAds() {
        initializationMutex.withLock {
            if (initialized) return
            // UMP has already completed. Initialize GMA Next-Gen only after the Premium gate.
            val appId = appMetadataString(context, ADS_APPLICATION_ID_META)
            check(appId.isNotBlank()) { "A Google Mobile Ads application ID is required for Free-tier advertising." }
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

class AndroidMonetizationRuntime(context: Context) {
    private val appContext = context.applicationContext
    private val metadata = appContext.packageManager
        .getApplicationInfo(appContext.packageName, PackageManager.GET_META_DATA).metaData ?: Bundle()
    val subscriptionRepository = SubscriptionRepository(
        billing = GooglePlayBillingGateway(appContext),
        cache = AndroidKeystoreEntitlementStore(appContext),
        verifier = GooglePlayPurchaseVerifier(metadata.getString(PLAY_PUBLIC_KEY_META).orEmpty(), appContext.packageName)
    )
    private val adsController = GoogleAdsController(appContext)

    suspend fun start() {
        // Resolve any protected Premium cache first; then refresh Store ownership and the localized SKU price.
        subscriptionRepository.refresh()
        subscriptionRepository.refreshProductListing()
    }

    suspend fun prepareFreeAds(activity: Activity, isPremiumNow: () -> Boolean): Boolean {
        if (isPremiumNow()) return false
        return adsController.prepare(activity, isPremiumNow)
    }

    fun privacyOptionsRequired(isPremium: Boolean = false): Boolean =
        if (isPremium) false else adsController.privacyOptionsRequired(isPremium)

    fun showPrivacyOptions(activity: Activity, onDismissed: () -> Unit) {
        adsController.showPrivacyOptions(activity, onDismissed)
    }

    fun entitlementProtectionLevel(): String =
        AndroidKeystoreEntitlementStore(appContext).protectionLevel()
}

private fun appMetadataString(context: Context, key: String): String {
    val metadata = context.packageManager
        .getApplicationInfo(context.packageName, PackageManager.GET_META_DATA).metaData ?: return ""
    return metadata.getString(key).orEmpty()
}

fun nonPersonalizedAdRequestExtras(): Bundle =
    Bundle().apply { putInt("npa", 1) }

@Composable
fun AdMobFeedBanner(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val isPreviewMode = LocalInspectionMode.current
    val bannerUnitId = remember(context) { appMetadataString(context, ADS_BANNER_META) }
    if (bannerUnitId.isBlank()) return
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val widthDp = maxWidth.value.toInt().coerceAtLeast(1)
        val adView = remember(context, bannerUnitId, widthDp) { AdView(context) }
        AndroidView(factory = { adView }, modifier = Modifier.fillMaxWidth().height(50.dp))
        LaunchedEffect(adView, bannerUnitId, widthDp, isPreviewMode) {
            if (!isPreviewMode) {
                val adSize = AdSize.BANNER
                val request = BannerAdRequest.Builder(bannerUnitId, adSize)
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
