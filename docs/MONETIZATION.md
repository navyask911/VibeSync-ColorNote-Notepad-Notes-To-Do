# Android monetization — VibeSync 1.1.0

**Initial release model:** all features free, supported by AdMob banner advertising.  
**In-app purchases:** none in Android 1.1.0. Google Play Billing is not included in the Android dependency graph, manifest, or app flows.

## Release scope

- All Android 1.1.0 features are available without payment or an account.
- There is no subscription SKU, purchase flow, restore-purchases action, Billing client, purchase-signature verifier, or Premium upgrade screen.
- PDF export, encrypted backup/restore, scheduled local backup reminders, custom themes, typography controls, Vault locks, 90-day revision history, widgets and reminders are available without an in-app purchase.
- Play Billing may be evaluated for a future release; do not imply that purchases or subscriptions are available in this release.

## Advertising behavior

- Google Mobile Ads SDK (GMA Next-Gen) and Google User Messaging Platform (UMP) are the Android monetization SDKs.
- UMP consent handling is processed before the app explicitly initializes GMA.
- The app displays one adaptive banner at the bottom of the active Home Feed.
- No banner is placed in the editor, checklist editor, Archive, Trash, calendar, Backup & Vault, About Us, or Settings.
- No interstitial, app-open, rewarded, or native ad formats are used.
- Every banner request includes the non-personalized-ad extra `npa=1`.
- GMA coarse-location collection is disabled. The app does not declare Android location permissions for ads.
- Ad request construction does not include note titles or bodies, checklist contents, reminder details, tags, search queries, filenames, or backup contents.
- The in-app privacy-options action is shown when UMP reports that it is required.

## Android configuration

The Android release build uses the production AdMob app ID and banner unit ID committed in `apps/android/build.gradle.kts`, with Gradle property and environment overrides supported for release automation. The production validation rejects Google's official test-ID prefix. Debug builds and the explicitly opted-in manual `test-smoke` workflow use Google's test AdMob IDs.

Signing secrets remain external to the repository. The signed release workflow requires the four Android signing secrets; no Play Billing public key or Billing-related Actions Variable is required.

## Local features and data

App data remains in the on-device SQLCipher database. Local Vault locks use Android Keystore-protected key material with the user's master PIN and optional biometrics. Scheduled backup workers only record that a backup is due; the user returns to the app and enters the archive password before the encrypted archive is written. No password or derived key is persisted by the scheduled worker.

## Data disclosures

The app does not add Firebase Analytics, a publisher analytics service, a publisher crash-reporting service, or a billing backend. GMA and UMP may process information described in Google's version-matched SDK disclosures and their consent/policy documentation. Review the exact production SDK versions and final merged manifest when completing Play Console Data Safety.
