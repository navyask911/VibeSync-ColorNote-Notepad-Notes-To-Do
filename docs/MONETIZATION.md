# VibeSync Monetization Design

**Model:** Free with limited advertising + Premium annual subscription  
**Publisher:** VibeSyncro Technologies Pvt Ltd  
**Premium SKU:** vibesync_premium_annual  
**India reference price:** ₹299 per annum

## Product rules

- Core notes and checklist features remain useful in Free.
- Free contains one adaptive banner at the bottom of the main feed only.
- Premium is ad-free and includes the approved Pro utilities.
- No interstitials, full-screen, or rewarded ads.
- Ads must never interrupt editing, checklist work, local reminders/alarms, import, backup, restore, or export.
- Premium entitlement must be resolved before advertising SDK initialization.
- If Premium is active, the app must not initialize AdMob or make ad-network requests.

## Entitlement manager

Create one shared entitlement interface with platform-specific purchase providers:

~~~text
PurchaseProvider
  ├── Android: Google Play Billing
  └── iOS: StoreKit 2
          |
          v
EntitlementManager
  ├── Query platform-owned transactions
  ├── Validate product ID and purchase state
  ├── Apply annual expiration / renewal semantics
  ├── Expose isPremium + expiry + source + last-verified state
  └── Persist protected offline cache
          |
          v
Feature gates and ad gate
~~~

The annual SKU is **vibesync_premium_annual**. The India storefront reference is ₹299/year. Other storefront prices must be read from Google Play or App Store product metadata; do not calculate or hardcode currency conversions.

### Required entitlement behavior

- Support purchase, pending, cancelled, expired, restored, billing-unavailable, and product-unavailable states.
- Use platform APIs to determine current ownership and subscription status.
- Keep the UI responsive when a store is temporarily unreachable.
- Never grant Premium based only on a user-editable preference or a fabricated callback.
- Cache the last verified entitlement locally in protected platform storage. Cache records should include product ID, status, expiry/renewal information where available, verification timestamp, and schema version.
- The cache is an offline continuity mechanism. Apply a conservative validity policy and refresh with the store when connectivity and platform APIs are available. Do not treat stale cache data as a permanent entitlement.
- Provide a visible **Restore Purchases** action. On Android and Apple platforms, restore/query the store's owned purchases using the current platform-supported APIs.
- Do not send transaction tokens or purchase history to a publisher-operated backend; none is part of the product design.

## Strict ad gating

The required startup sequence is:

1. Load protected local entitlement state.
2. Query/refresh store entitlement when possible.
3. Resolve the effective isPremium state.
4. If Premium is true, skip AdMob and UMP advertising initialization and make no ad request.
5. If Free, run the required UMP consent handling and initialize the advertising path only as permitted.
6. Render one adaptive banner at the bottom of the main feed.

**Do not initialize AdMob and then hide the banner for Premium.** Hiding the view does not satisfy the zero-ad-request requirement.

### Ad placement policy

| Placement | Free | Premium |
|---|---|---|
| Bottom of main feed | One adaptive banner | None |
| Note editor | None | None |
| Checklist editor | None | None |
| Reminder/alarm surface | None | None |
| Search results | None | None |
| Backup / restore / import / export | None | None |
| Interstitial or full-screen | Never | Never |
| Rewarded ad | Never | Never |

NPA is the default advertising mode. UMP consent choices and applicable regional requirements must be honored. Advertising requests must not contain note text, checklist items, reminder details, tags, filenames, or backup data.

## Free vs Premium disclosure

| Disclosure area | Free | Premium |
|---|---|---|
| Core notes/checklists | Available | Available |
| Ads | AdMob bottom-feed banner | No ads |
| Advertising SDK | Initialized only for Free when policy/consent allows | Not initialized |
| Ad network requests | May occur for approved banner requests | Zero |
| App analytics / usage telemetry | None | None |
| Note/checklist content sent to publisher | No | No |
| Intended store privacy disclosure | Advertising Data via AdMob only | Data Not Collected |

The phrase “Advertising Data via AdMob only” is the intended Free-tier Data Safety / Privacy Nutrition Label position from the task brief. Confirm the current Google and Apple SDK disclosures against the exact release build before submission. Do not omit data categories collected by the active advertising SDK merely because VibeSync does not itself persist those categories.

Premium's intended **Data Not Collected** label applies to VibeSync's app data handling. Store payment providers separately process purchase and payment information under their own policies.

## Premium utilities

The implemented Android Premium set for Phase 4 Step 2 is:

- 100% Ad-Free on Premium-first startup: no UMP/AdMob initialization, no ad views and no app-created ad requests.
- Unlimited locally saved custom hex accent themes.
- Expanded typography: Sans Serif, Serif, Monospace and Cursive families plus adjustable scale.
- Individual note AES Vault lock creation. Existing locked notes remain unlockable by Free users after downgrade.
- 90-day local version history; Free retains at most one prior revision per note.
- Formatted local PDF export.
- Automated scheduled local Daily/Weekly backups. WorkManager records a due marker; the user re-enters the archive password in the app to write the encrypted archive.

Free retains core notes/checklists, views, links, local search, offline voice input, reminders/alarms, widgets, Trash, manual encrypted backup/restore, offline ColorNote import and TXT/Markdown export. No additional paywall is introduced beyond this list.

### Per-note AES Vault entitlement decision

The earlier monetization brief notes that the referenced feature-comparison PDF page 7 was unavailable, so the original comparison table did not independently establish a Vault tier. For Android Phase 4 Step 2, the explicit Premium offer requirement names **Individual Note AES Vault Lock** as a Premium benefit; this implementation therefore makes **creation of new per-note AES Vault locks Premium**. This is a newly documented product decision, not a claim about an unavailable table row.

Existing locked notes remain accessible after a downgrade. Free users may still authenticate and unlock notes they already locked; the Premium check applies only when creating a new lock. No restore, downgrade or retention process is allowed to make an existing locked note inaccessible.

## Pricing and store presentation

- Show ₹299 per annum as the India reference tier.
- Use the store-returned localized display price and billing period for other markets.
- Clearly describe the renewal period and platform-managed cancellation/renewal behavior on the paywall.
- Do not claim a purchase succeeded until the store confirms the transaction.
- Provide Restore Purchases and a clear state for pending, failed, expired, and restored purchases.



## Phase 4 Step 2 — Android implementation record

- Android subscription SKU: `vibesync_premium_annual`; India reference price: ₹299/year. The upgrade sheet reads the formatted price and billing period from Google Play `ProductDetails`; other storefronts are not converted or hardcoded.
- Google Play purchase JSON signatures are checked against the Play Console RSA public key. Product ID, package name, purchase state and purchase timestamp are cross-checked before Premium is granted. Pending, invalid and mismatched purchase records do not grant Premium; purchased records are acknowledged.
- The local entitlement snapshot is encrypted with AES-256-GCM under a non-exportable Android Keystore key. Premium is granted only when `KeyInfo.isInsideSecureHardware` confirms that the key is hardware-backed (TEE or StrongBox). Devices that expose only software-backed Android Keystore fail closed: the entitlement remains UNKNOWN and the app does not grant Premium or persist an offline Premium cache on that device. Hardware-backed availability must be verified on the target physical device.
- The offline snapshot is a continuity aid, not publisher-server validation. A successful Google Play active-ownership query refreshes a 365-day annual offline-continuity window from verification time; after that estimated annual period without another successful query the cache expires to UNKNOWN and fails closed for ads and Premium features. With no billing backend, refunds, revocations or subscription-cancellation changes after the last query cannot be learned while offline. Google Play ownership is queried on launch and Restore Purchases when available.
- Startup first loads the protected cache and queries Google Play. Only after the entitlement state resolves as Free can UMP consent be requested and AdMob initialized. Premium bypasses both UMP and AdMob. Free requests UMP consent and initializes AdMob only when `canRequestAds()` permits it. Banner requests explicitly set `npa=1`.
- One anchored adaptive banner is placed at the bottom of the active main Home Feed only. Archives, Trash, editor, checklist, search, reminders/alarms, backups, restore, import and exports do not render ads. No interstitial, app-open or rewarded formats are used.
- Android INTERNET is included only for Play Billing and Free-tier AdMob/UMP. Advertising-ID and Billing permissions are declared for the SDK integrations; no location permission is requested for advertising. Note, checklist, tag, reminder, search, Vault, widget, backup, import and export content is not passed to these SDKs.
- Debug builds use Google's official test AdMob application and banner identifiers. Release packaging requires production AdMob app ID, production banner unit ID and the Play Console license RSA public key through external Gradle properties/environment variables; no live keys or production IDs are committed.
- The Play Console subscription product/base plan, ₹299 India price and regional storefront tiers are publisher-side setup. CI fakes Billing and ad startup; it cannot complete a real purchase or verify live ad inventory.

Premium gates formatted PDF export, scheduled local Daily/Weekly backups, custom hex accent themes, expanded typography (four font families and adjustable type scale), new individual-note Vault lock creation, and 90-day local version history. Free retains one previous revision per note. Core notes, checklists, views, links, offline voice input, reminders/alarms, widgets, Trash, manual encrypted backups, ColorNote import and TXT/Markdown export remain Free. Existing Vault-locked notes can still be unlocked by Free users after a downgrade.

Scheduled backup workers store no password or derived key. They record a local due marker only; the user must re-enter the backup password in the app to write the encrypted archive.

A Free-to-Premium upgrade removes the banner view and prevents subsequent app-created banner requests. The Google Mobile Ads SDK cannot be unloaded after it has already initialized earlier in the same Free process. On a cold launch where Premium is resolved first, UMP and AdMob are skipped entirely.



### AdMob SDK data-processing disclosure

The app adds no separate Firebase Analytics, product-analytics, telemetry or crash-reporting SDK. GMA Next-Gen SDK 1.7.0 still performs Google ad delivery and measurement processing as described in Google's version-specific SDK and Play Console disclosures. NPA (`npa=1`) requests non-personalized ads; it does not disable all SDK data processing. The publisher must complete the Play Data Safety form against the current GMA Next-Gen disclosure and the exact release binary before publishing.



#### Renewal-cache clarification

Google Play Billing's `Purchase.purchaseTime` for subscriptions is the original signup time and does not advance on recurring renewals. The Android client does not use that immutable timestamp to infer the renewal date. Instead, a successful `queryPurchasesAsync` result that returns the active subscription refreshes a 365-day encrypted annual offline-continuity window from the current verification time. If Play cannot be reached after that estimated annual period expires, the entitlement becomes UNKNOWN and fails closed; it is not silently converted to Free or Premium. With no publisher backend, a refund, revocation or cancellation after the last successful ownership query cannot be learned until Play is queried again.



#### Premium-first startup and explicit GMA Next-Gen initialization

The app removes the legacy Google Mobile Ads `MobileAdsInitProvider` from the merged manifest as a guard against any transitive legacy Ads artifact starting before entitlement resolution. GMA Next-Gen is initialized only by the app's injected initializer, after the protected entitlement resolves as Free and UMP confirms ad requests may proceed. UMP still requires the AdMob application ID metadata in the Android manifest; the Next-Gen Ads SDK receives that same ID through `InitializationConfig`. Premium-first startup skips both UMP and GMA Next-Gen initialization. The app also disables GMA Next-Gen's optional coarse-location collection and attaches `npa=1` to each banner request.



The app requires the Play Console offer to contain a recurring annual phase: ISO-8601 billing period `P1Y` and recurrence mode `INFINITE_RECURRING`. Prepaid one-time annual offers, finite introductory-only cycles and monthly/weekly offers are not exposed as this SKU's purchase offer. The Play Console base plan must therefore be configured as an auto-renewing annual subscription.



If Play Billing is unavailable and there is no valid protected cache, entitlement remains `UNKNOWN`. UNKNOWN fails closed for ads and Premium features, but it does not trigger Free-tier destructive actions: it does not prune Premium revision history or cancel an existing scheduled-backup registration. Those retention/schedule changes occur only after a definite Free or Premium result is available.
