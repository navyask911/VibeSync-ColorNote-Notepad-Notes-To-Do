package com.vibesync.android

import android.app.Activity
import android.content.pm.PackageManager
import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.vibesync.android.monetization.GoogleAdsController
import com.vibesync.android.monetization.AdsStartupGate
import com.vibesync.android.monetization.AndroidKeystoreEntitlementStore
import com.vibesync.android.monetization.nonPersonalizedAdRequestExtras
import com.vibesync.android.monetization.isAnnualAutoRenewingBillingPhase
import com.vibesync.android.monetization.BillingGateway
import com.vibesync.android.monetization.EntitlementSnapshot
import com.vibesync.android.monetization.EntitlementStatus
import com.vibesync.android.monetization.EntitlementTier
import com.vibesync.android.monetization.PremiumFeatureAccess
import com.vibesync.android.monetization.ProductListing
import com.vibesync.android.monetization.ProtectedEntitlementStore
import com.vibesync.android.monetization.PurchaseVerifier
import com.vibesync.android.monetization.PurchasesQuery
import com.vibesync.android.monetization.StorePurchase
import com.vibesync.android.monetization.SubscriptionRepository
import com.vibesync.android.monetization.VerifiedPurchase
import com.vibesync.shared.data.AndroidEncryptedDatabase
import com.vibesync.shared.data.NotesRepository
import java.io.File
import java.util.UUID
import com.vibesync.android.monetization.GooglePlayPurchaseVerifier
import com.vibesync.android.monetization.PREMIUM_PRODUCT_ID
import com.vibesync.android.navigation.PremiumUpgradeDialog
import com.vibesync.android.navigation.AndroidRevisionRetention
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.security.KeyPairGenerator
import java.security.Signature
import kotlinx.coroutines.runBlocking

@RunWith(AndroidJUnit4::class)
class MonetizationWorkflowTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun unknownEntitlementIsNotTreatedAsConfirmedFreeForRetention() {
        assertFalse(EntitlementStatus.Unknown.isResolved)
        assertTrue(EntitlementStatus(EntitlementTier.FREE).isResolved)
        assertTrue(EntitlementStatus(EntitlementTier.PREMIUM).isResolved)
    }

    @Test
    fun freeTierIsCachedAndRestorePurchasesQueriesPlayAgain() = runBlocking {
        val clock = 1_800_000_000_000L
        val cache = MemoryEntitlementStore()
        val billing = FakeBillingGateway()
        val repository = SubscriptionRepository(billing, cache, PurchaseVerifier { null }) { clock }

        val free = repository.refresh()
        repository.refreshProductListing()
        assertEquals(EntitlementTier.FREE, free.tier)
        assertFalse(free.isPremium)
        assertEquals(PREMIUM_PRODUCT_ID, cache.snapshot?.productId)
        assertEquals("₹299.00", repository.product.value?.formattedPrice)

        val beforeRestore = billing.ownershipQueries
        val restored = repository.restorePurchases()
        assertEquals(EntitlementTier.FREE, restored.tier)
        assertEquals(beforeRestore + 1, billing.ownershipQueries)
        assertEquals(1, billing.productQueries)
    }

    @Test
    fun verifiedPremiumCacheSurvivesRepositoryRestartAndOfflinePlay() = runBlocking {
        val now = 1_800_000_000_000L
        val cache = MemoryEntitlementStore()
        val verifiedPurchase = StorePurchase(
            productIds = listOf(PREMIUM_PRODUCT_ID),
            purchased = true,
            pending = false,
            // Subscription purchaseTime remains the initial signup time after renewals.
            purchaseTimeMillis = now - 400L * 24L * 60L * 60L * 1000L,
            originalJson = "{\"productId\":\"vibesync_premium_annual\"}",
            signature = "test-signature",
            purchaseToken = "test-purchase-token",
            acknowledged = false
        )
        val onlineBilling = FakeBillingGateway(PurchasesQuery.Success(listOf(verifiedPurchase)))
        val verifier = PurchaseVerifier { purchase ->
            if (purchase.purchaseToken == "test-purchase-token" && purchase.purchased) {
                VerifiedPurchase(
                    PREMIUM_PRODUCT_ID,
                    purchase.purchaseTimeMillis,
                    purchase.purchaseToken,
                    purchase.acknowledged
                )
            } else null
        }
        val onlineRepository = SubscriptionRepository(onlineBilling, cache, verifier) { now }
        assertTrue(onlineRepository.refresh().isPremium)
        assertTrue(cache.snapshot!!.expiresAtMillis > now + 364L * 24L * 60L * 60L * 1000L)
        assertTrue(cache.snapshot!!.expiresAtMillis <= now + 365L * 24L * 60L * 60L * 1000L)
        assertEquals(listOf("test-purchase-token"), onlineBilling.acknowledgedTokens)

        val offlineBilling = FakeBillingGateway(PurchasesQuery.Unavailable("Play Store is offline.")).apply {
            listing = null
        }
        val restartedRepository = SubscriptionRepository(offlineBilling, cache, verifier) { now + 1_000L }
        val offline = restartedRepository.refresh()
        assertEquals(EntitlementTier.PREMIUM, offline.tier)
        assertTrue(offline.isPremium)
        assertEquals("protected offline cache", offline.source)

        val expiredOfflineRepository = SubscriptionRepository(
            FakeBillingGateway(PurchasesQuery.Unavailable("Play Store remains offline.")),
            cache,
            verifier
        ) { now + 366L * 24L * 60L * 60L * 1000L }
        assertEquals(EntitlementTier.UNKNOWN, expiredOfflineRepository.refresh().tier)
        assertFalse(expiredOfflineRepository.status.value.isPremium)
    }


    @Test
    fun verifiedPurchaseFailsClosedWhenHardwareBackedEntitlementCannotBeSaved() = runBlocking {
        val now = 1_800_000_000_000L
        val purchase = StorePurchase(
            productIds = listOf(PREMIUM_PRODUCT_ID),
            purchased = true,
            pending = false,
            purchaseTimeMillis = now - 100_000L,
            originalJson = "{\"productId\":\"vibesync_premium_annual\"}",
            signature = "test-signature",
            purchaseToken = "hardware-cache-unavailable",
            acknowledged = false
        )
        val billing = FakeBillingGateway(PurchasesQuery.Success(listOf(purchase)))
        val repository = SubscriptionRepository(
            billing,
            MemoryEntitlementStore(acceptWrites = false),
            PurchaseVerifier {
                VerifiedPurchase(
                    PREMIUM_PRODUCT_ID,
                    it.purchaseTimeMillis,
                    it.purchaseToken,
                    it.acknowledged
                )
            }
        ) { now }

        val status = repository.refresh()
        assertEquals(EntitlementTier.UNKNOWN, status.tier)
        assertFalse(status.isPremium)
        assertTrue(repository.message.value.orEmpty().contains("hardware-backed"))
        assertEquals(listOf("hardware-cache-unavailable"), billing.acknowledgedTokens)
    }

    @Test
    fun encryptedAndroidKeystoreEntitlementCachePersistsOrFailsClosedWithoutHardwareBacking() {
        val store = AndroidKeystoreEntitlementStore(context)
        val snapshot = EntitlementSnapshot(
            tier = EntitlementTier.PREMIUM,
            productId = PREMIUM_PRODUCT_ID,
            expiresAtMillis = System.currentTimeMillis() + 30L * 24L * 60L * 60L * 1000L,
            verifiedAtMillis = System.currentTimeMillis(),
            purchaseTimeMillis = System.currentTimeMillis()
        )
        try {
            store.clear()
            if (store.protectionLevel() != "hardware-backed Keystore") {
                // Standard CI emulators may expose software-backed Keystore only.
                // Premium must fail closed and must not create a protected entitlement cache.
                assertFalse(store.save(snapshot))
                assertNull(AndroidKeystoreEntitlementStore(context).load())
                return
            }

            assertTrue(store.save(snapshot))
            val reloaded = AndroidKeystoreEntitlementStore(context).load()
            assertNotNull(reloaded)
            assertEquals(snapshot, reloaded)
            val encoded = context.getSharedPreferences("vibesync.premium.entitlement", 0)
                .getString("encrypted_entitlement_v1", null)
            assertNotNull(encoded)
            assertFalse(requireNotNull(encoded).contains("PREMIUM"))
            assertEquals("hardware-backed Keystore", store.protectionLevel())
        } finally {
            store.clear()
        }
    }

    @Test
    fun purchaseSignatureMustVerifyBeforePremiumIsGranted() {
        assertEquals("com.vibesyncNotepad.android", context.packageName)
        val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val json = "{\"productId\":\"vibesync_premium_annual\",\"purchaseTime\":1800000000000,\"purchaseState\":0,\"packageName\":\"${context.packageName}\",\"purchaseToken\":\"signature-test-token\"}"
        val signer = Signature.getInstance("SHA1withRSA")
        signer.initSign(pair.private)
        signer.update(json.toByteArray(Charsets.UTF_8))
        val signature = Base64.encodeToString(signer.sign(), Base64.NO_WRAP)
        val publicKey = Base64.encodeToString(pair.public.encoded, Base64.NO_WRAP)
        val verifier = GooglePlayPurchaseVerifier(publicKey, context.packageName)
        val purchase = StorePurchase(
            productIds = listOf(PREMIUM_PRODUCT_ID),
            purchased = true,
            pending = false,
            purchaseTimeMillis = 1_800_000_000_000L,
            originalJson = json,
            signature = signature,
            purchaseToken = "signature-test-token",
            acknowledged = true
        )
        assertNotNull(verifier.verify(purchase))
        assertNull(verifier.verify(purchase.copy(originalJson = json.replace("1800000000000", "1800000000001"))))
        assertNull(verifier.verify(purchase.copy(pending = true)))
        assertNull(verifier.verify(purchase.copy(productIds = listOf("other.sku"))))
    }

    @Test
    fun testingBillingPlaceholderNeverVerifiesValidPurchaseOrGrantsPremium() = runBlocking {
        val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val purchaseTime = 1_800_000_000_000L
        val purchaseToken = "testing-placeholder-purchase-token"
        val json = """{"productId":"vibesync_premium_annual","purchaseTime":$purchaseTime,"purchaseState":0,"packageName":"${context.packageName}","purchaseToken":"$purchaseToken"}"""
        val signer = Signature.getInstance("SHA1withRSA")
        signer.initSign(pair.private)
        signer.update(json.toByteArray(Charsets.UTF_8))
        val signature = Base64.encodeToString(signer.sign(), Base64.NO_WRAP)
        val purchase = StorePurchase(
            productIds = listOf(PREMIUM_PRODUCT_ID),
            purchased = true,
            pending = false,
            purchaseTimeMillis = purchaseTime,
            originalJson = json,
            signature = signature,
            purchaseToken = purchaseToken,
            acknowledged = false
        )
        val verifier = GooglePlayPurchaseVerifier("TESTING_BILLING_KEY_PLACEHOLDER", context.packageName)

        assertNull(verifier.verify(purchase))

        val cache = MemoryEntitlementStore()
        val billing = FakeBillingGateway(PurchasesQuery.Success(listOf(purchase)))
        val repository = SubscriptionRepository(billing, cache, verifier) { purchaseTime }
        val status = repository.refresh()

        assertEquals(EntitlementTier.FREE, status.tier)
        assertFalse(status.isPremium)
        assertEquals(EntitlementTier.FREE, cache.snapshot?.tier)
        assertTrue(billing.acknowledgedTokens.isEmpty())
    }

    @Test
    fun gmaInitializationConfigDisablesSdkCrashHandler() {
        assertTrue(GoogleAdsController.isSdkCrashReportingDisabledForTesting())
    }

    @Test
    fun blankPlayBillingPublicKeyNeverVerifiesPurchase() {
        val purchase = StorePurchase(
            productIds = listOf(PREMIUM_PRODUCT_ID),
            purchased = true,
            pending = false,
            purchaseTimeMillis = 1_800_000_000_000L,
            originalJson = """{"productId":"vibesync_premium_annual","purchaseTime":1800000000000,"purchaseState":0,"packageName":"${context.packageName}","purchaseToken":"blank-key-test-token"}""",
            signature = "not-a-valid-signature",
            purchaseToken = "blank-key-test-token",
            acknowledged = false
        )

        assertNull(GooglePlayPurchaseVerifier("", context.packageName).verify(purchase))
    }

    @Test
    fun premiumNeverRequestsConsentOrInitializesAdsAndFreeUsesNpaGate() = runBlocking {
        var consentCalls = 0
        var initCalls = 0
        val premiumGate = AdsStartupGate(
            isPremiumNow = { true },
            requestConsent = { consentCalls++; true },
            initializeAds = { initCalls++ }
        )
        assertFalse(premiumGate.prepare())
        assertEquals(0, consentCalls)
        assertEquals(0, initCalls)

        val freeGate = AdsStartupGate(
            isPremiumNow = { false },
            requestConsent = { consentCalls++; true },
            initializeAds = { initCalls++ }
        )
        assertTrue(freeGate.prepare())
        assertEquals(1, consentCalls)
        assertEquals(1, initCalls)
        assertEquals(1, nonPersonalizedAdRequestExtras().getInt("npa"))
        assertEquals(setOf("npa"), nonPersonalizedAdRequestExtras().keySet())

        var premiumActivatedDuringConsent = false
        val upgradedDuringConsent = AdsStartupGate(
            isPremiumNow = { premiumActivatedDuringConsent },
            requestConsent = {
                consentCalls++
                premiumActivatedDuringConsent = true
                true
            },
            initializeAds = { initCalls++ }
        )
        assertFalse(upgradedDuringConsent.prepare())
        assertEquals(2, consentCalls)
        assertEquals(1, initCalls)
    }

    @Test
    fun premiumSkuRequiresAnAnnualAutoRenewingPlayBillingPhase() {
        assertTrue(isAnnualAutoRenewingBillingPhase("P1Y", 1))
        assertFalse(isAnnualAutoRenewingBillingPhase("P1M", 1))
        assertFalse(isAnnualAutoRenewingBillingPhase("P1Y", 2))
        assertFalse(isAnnualAutoRenewingBillingPhase("P1Y", 3))
    }

    @Test
    fun premiumFeaturePolicyGatesOnlyMarkedCapabilities() {
        assertFalse(PremiumFeatureAccess.canExportPdf(false))
        assertFalse(PremiumFeatureAccess.canScheduleBackups(false))
        assertFalse(PremiumFeatureAccess.canUseCustomHexThemes(false))
        assertFalse(PremiumFeatureAccess.canUseTypographyControls(false))
        assertFalse(PremiumFeatureAccess.canViewNinetyDayHistory(false))
        assertFalse(PremiumFeatureAccess.canCreateVaultLocks(false))
        assertTrue(PremiumFeatureAccess.canExportPdf(true))
        assertTrue(PremiumFeatureAccess.canScheduleBackups(true))
        assertTrue(PremiumFeatureAccess.canUseCustomHexThemes(true))
        assertTrue(PremiumFeatureAccess.canUseTypographyControls(true))
        assertTrue(PremiumFeatureAccess.canViewNinetyDayHistory(true))
        assertTrue(PremiumFeatureAccess.canCreateVaultLocks(true))
    }

    @Test
    fun revisionRetentionKeepsNinetyDayPremiumWindowAndOneFreePreviousVersion() {
        val databaseName = "monetization-revisions-" + UUID.randomUUID() + ".db"
        val databaseFile = context.getDatabasePath(databaseName)
        var now = 1_800_000_000_000L
        val database = AndroidEncryptedDatabase.open(context, databaseName)
        val repository = NotesRepository(database) { now }
        try {
            val note = repository.createNote(title = "Revision policy note")
            val ninetyDays = 90L * 24L * 60L * 60L * 1000L
            val cutoff = now - ninetyDays
            now = cutoff - 1_000L
            repository.saveRevision(note.id, "older than ninety days".toByteArray())
            now = cutoff + 1_000L
            repository.saveRevision(note.id, "inside ninety days 1".toByteArray())
            now += 1_000L
            repository.saveRevision(note.id, "inside ninety days 2".toByteArray())

            AndroidRevisionRetention.pruneNote(database, note.id, cutoff, 0)
            assertEquals(2, repository.listRevisions(note.id).size)
            assertTrue(repository.listRevisions(note.id).none {
                String(it.snapshot) == "older than ninety days"
            })

            AndroidRevisionRetention.pruneNote(database, note.id, Long.MIN_VALUE, 1)
            val freeHistory = repository.listRevisions(note.id)
            assertEquals(1, freeHistory.size)
            assertEquals("inside ninety days 2", String(freeHistory.single().snapshot))
        } finally {
            database.close()
            databaseFile.delete()
            File(databaseFile.path + "-wal").delete()
            File(databaseFile.path + "-shm").delete()
        }
    }

    @Test
    fun premiumUpgradeDialogShowsPlayPriceSkuAndRestoreAction() {
        runBlocking {
        val billing = FakeBillingGateway()
        val repository = SubscriptionRepository(
            billing,
            MemoryEntitlementStore(),
            PurchaseVerifier { null }
        ) { System.currentTimeMillis() }
        repository.refresh()
        repository.refreshProductListing()
        composeRule.setContent {
            PremiumUpgradeDialog(repository) {}
        }
        composeRule.onNodeWithText("VibeSync Notes Premium").fetchSemanticsNode()
        composeRule.onNodeWithTag("premium-localized-price").fetchSemanticsNode()
        composeRule.onNodeWithText("India reference price: ₹299/year. Google Play supplies the localized annual price and final terms for your storefront.").fetchSemanticsNode()
        composeRule.onNodeWithText("₹299.00 / year").fetchSemanticsNode()
        composeRule.onNodeWithText("Subscription product: vibesync_premium_annual").fetchSemanticsNode()
        composeRule.onNodeWithTag("restore-purchases").fetchSemanticsNode()
        }
    }

    @Test
    fun fakeBillingClientExercisesAnnualPurchaseAndLocalizedListingPath() = runBlocking {
        val billing = FakeBillingGateway()
        val repository = SubscriptionRepository(
            billing,
            MemoryEntitlementStore(),
            PurchaseVerifier { null }
        ) { System.currentTimeMillis() }
        repository.refresh()
        repository.refreshProductListing()
        assertEquals("₹299.00", repository.product.value?.formattedPrice)
        assertTrue(repository.startPurchase(composeRule.activity))
        assertEquals(1, billing.purchaseLaunches)
    }

    @Test
    fun manifestRequestsInternetButNoLocationPermissionForAds() {
        val packageInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS or PackageManager.GET_PROVIDERS
        )
        val permissions = packageInfo.requestedPermissions.orEmpty().toSet()
        assertTrue(permissions.contains("android.permission.INTERNET"))
        assertTrue(permissions.contains("com.google.android.gms.permission.AD_ID"))
        assertTrue(permissions.contains("com.android.vending.BILLING"))
        val adStartupProviders = setOf(
            "com.google.android.gms.ads.MobileAdsInitProvider",
            "com.google.android.libraries.ads.mobile.sdk.MobileAdsInitProvider"
        )
        assertFalse(
            "No legacy or GMA Next-Gen ContentProvider may initialize ads before entitlement resolution",
            packageInfo.providers.orEmpty().any { it.name in adStartupProviders }
        )
        assertFalse(permissions.contains("android.permission.ACCESS_COARSE_LOCATION"))
        assertFalse(permissions.contains("android.permission.ACCESS_FINE_LOCATION"))
    }

    private class MemoryEntitlementStore(
        private val acceptWrites: Boolean = true
    ) : ProtectedEntitlementStore {
        var snapshot: EntitlementSnapshot? = null
        override fun load(): EntitlementSnapshot? = snapshot
        override fun save(snapshot: EntitlementSnapshot): Boolean {
            if (!acceptWrites) return false
            this.snapshot = snapshot
            return true
        }
        override fun clear() { snapshot = null }
        override fun protectionLevel(): String = "test fake"
    }

    private class FakeBillingGateway(
        var query: PurchasesQuery = PurchasesQuery.Success(emptyList())
    ) : BillingGateway {
        var listing: ProductListing? = ProductListing("₹299.00", "P1Y", "VibeSync Notes Premium")
        var ownershipQueries = 0
        var productQueries = 0
        var purchaseLaunches = 0
        val acknowledgedTokens = mutableListOf<String>()

        override fun setOnPurchasesUpdatedListener(listener: () -> Unit) = Unit

        override suspend fun queryOwnedSubscriptions(): PurchasesQuery {
            ownershipQueries++
            return query
        }

        override suspend fun queryProductListing(): ProductListing? {
            productQueries++
            return listing
        }

        override suspend fun launchAnnualPurchase(activity: Activity): Boolean {
            purchaseLaunches++
            return true
        }

        override suspend fun acknowledgePurchase(purchaseToken: String) {
            acknowledgedTokens += purchaseToken
        }
    }
}
