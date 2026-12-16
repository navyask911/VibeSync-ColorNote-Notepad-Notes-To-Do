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

The task brief confirms “ad-free + Pro utilities” and a 90-day Premium version history. The complete list of paid utilities and the exact comparison rows on page 7 of the referenced PDF could not be checked because that PDF was not available. Treat any additional paywalled utilities as pending product-owner confirmation; do not invent entitlements in code or store copy.

## Pricing and store presentation

- Show ₹299 per annum as the India reference tier.
- Use the store-returned localized display price and billing period for other markets.
- Clearly describe the renewal period and platform-managed cancellation/renewal behavior on the paywall.
- Do not claim a purchase succeeded until the store confirms the transaction.
- Provide Restore Purchases and a clear state for pending, failed, expired, and restored purchases.
