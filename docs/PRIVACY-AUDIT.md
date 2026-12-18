# Phase 5 Android Privacy and Advertising Audit

**Audit date:** 18 December 2026  
**Scope:** Android source, manifest, Gradle dependency declarations and automated test boundaries. iOS is not gated or verified. Desktop remains deferred.  
**Status:** Source review completed; runtime dependency inventory and new CI tests are pending the Phase 5 PR workflow. No live packet capture or production APK SBOM is claimed.

## Executive result

- No app-owned HTTP client, socket, upload endpoint, analytics endpoint, crash-reporting service, or note-sync service was found in the reviewed Android note, checklist, search, reminder, widget, import, export, Vault, or backup source paths.
- The reviewed Billing, UMP and GMA request builders do not accept or receive note title/body, checklist values, search terms, reminder content, filenames, or backup payloads.
- The only app-integrated online product services are Google Play Billing and Free-tier Google UMP / GMA Next-Gen. Billing remains active for entitlement refresh and product lookup, including on a Premium account; Premium suppresses the advertising and consent path, not Play Billing.
- There are no separately integrated Firebase Analytics, Firebase Crashlytics, Sentry, Bugsnag, Amplitude, Mixpanel, Segment, Datadog, New Relic, Adjust or AppsFlyer SDKs in the declared dependency set or inspected source.
- GMA Next-Gen itself discloses SDK collection of ad-delivery/measurement signals, including app interactions and diagnostic information. Therefore “no analytics or crash-reporting SDK” is accurate only for *separate app-added analytics/crash products*; it is not accurate to say the GMA SDK collects no interaction or diagnostic data.
- A targeted resolved-runtime dependency guard is added to Android debug/release assembly and instrumentation tasks. Its first resolved CI result must be reviewed on this PR before the audit is treated as fully green.

## Reviewed code boundaries

| Area | Reviewed implementation | Finding |
|---|---|---|
| Billing | `AndroidMonetization.kt`, `GooglePlayBillingGateway` | Play product ID, listing metadata and owned-purchase records only; no note-domain values are used to build Billing params. |
| Consent | `GoogleAdsController.requestConsent` | UMP receives consent request parameters and manages consent state/forms; no note-domain data is supplied. |
| GMA initialization | `GoogleAdsController.initializeAds` | Uses the externally configured AdMob app ID and request configuration. GMA coarse-location collection is explicitly disabled. Calls `disableSdkCrashReporting()` before initialization so GMA does not register its default uncaught-exception handler; covered by `MonetizationWorkflowTest`. |
| Banner request | `AdMobFeedBanner` | Builder receives banner unit ID, adaptive size and a Google extras Bundle containing only `npa=1`. |
| Note/checklist/search | `NotesRepository`, feed/editor sources | Local SQLCipher/FTS operations; no request client or advertising SDK call in the reviewed content paths. |
| Reminders | `LocalReminderEngine.kt` | AlarmManager, explicit PendingIntents and local notification APIs; no remote scheduler or content request. |
| Widgets | `StickyWidgetProviders.kt`, `WidgetActionReceiver.kt`, `AndroidWidgetRefresh.kt` | AppWidgetManager, explicit local broadcasts and the app repository; no network service. |
| Import/export/backup | `BackupToolsScreen.kt`, `ColorNoteImporter.kt`, `VibeSyncBackupArchive.kt`, `OfflineNoteExporter.kt` | SAF local-only file selection, local parsing/crypto/rendering and local destinations; no upload client. |
| Persistence / Vault | `AndroidEncryptedDatabase.kt`, `AndroidVaultManager.kt` | SQLCipher and Android Keystore; no plaintext SQLite retry or network key store. |
| Voice | `OfflineSpeechRecognizer.kt` | OS on-device speech recognizer path; no cloud speech API fallback in the reviewed app code. |

### Content payload conclusion

No reviewed Billing, UMP or ad-request builder is populated with:
- note titles or bodies;
- checklist item text or checked state;
- search query or FTS snippet;
- reminder title, note association or schedule details;
- local filename or folder name;
- backup/archive bytes, password or derived key.

The source-level conclusion is that VibeSync does not intentionally upload those content fields to its integrated services.

Two boundaries must remain explicit:
1. User-initiated Android share/export can hand a file URI to another app through the system chooser. VibeSync does not upload the file itself, but the recipient application may transmit content under its own behavior after the user chooses it.
2. The OS, Play Store, Google SDKs and device networking stack are outside the app's source-code control. A source audit cannot prove what a production device sends at the packet level. Validate the release binary with a controlled network inspection before publication.

## Premium and Free startup behavior

The Android shell restores protected cached entitlement before starting the store refresh. The ad gate checks `isPremiumNow()` before requesting UMP consent and checks it again after consent completes, before GMA initialization. Premium-first startup therefore bypasses UMP/GMA initialization, ad view creation and app-created ad requests. Both legacy and Next-Gen eager MobileAds initialization providers are removed from the merged manifest.

The distinction below is important:

- **Premium ads/consent:** no UMP request, GMA initialization or ad request should occur when Premium is resolved before the ad path.
- **Google Play Billing:** `AndroidMonetizationRuntime.start()` still refreshes subscription ownership and the localized product listing on launch. This is store entitlement traffic, not advertising or note synchronization. Do not claim Premium online launch makes no outbound service interaction of any kind.
- **Premium offline usage:** note editing, local search, reminders, widgets, Vault, local exports and backup operations are designed to work without note-content network access. Billing refresh can fail when offline; a valid protected cached entitlement provides continuity. No live packet capture is claimed here.

The existing Phase 4 `MonetizationWorkflowTest` exercises Premium-before-UMP/GMA and the Free NPA gate. The Phase 5 PR adds a request-extras assertion that the banner extras contain exactly the NPA key.

## SDK and dependency review

### Declared Android dependencies

The reviewed direct Android source dependencies include SQLCipher, AndroidX SQLite, Activity Compose, Biometric, WorkManager, DocumentFile, Play Billing 9.2.1, GMA Next-Gen 1.7.0 and UMP 4.0.0. Test-only dependencies are AndroidX test runner/extension and Compose UI test libraries.

No direct Firebase Analytics, Firebase Crashlytics, Sentry, Bugsnag, Amplitude, Mixpanel, Segment, Datadog, New Relic, Adjust or AppsFlyer dependency is declared in the reviewed Gradle catalog/build files. The repository tree at the audit base contained no Gradle dependency lockfiles or dependency-verification metadata; therefore a source declaration scan alone is not a resolved transitive inventory.

### CI dependency guard

`verifyAndroidPrivacyDependencies` resolves the Android debug/release runtime classpaths and rejects known standalone analytics, telemetry and crash-reporting artifacts. It is attached to Android assemble and instrumentation tasks so CI reviews resolved modules rather than only direct declarations.

This is a targeted deny-list for known independent products, not a universal semantic detector for every possible SDK. Review the task's emitted resolved module list and the dependency graph again whenever dependency versions change. GMA's own documented ad-measurement processing is not treated as a separate analytics SDK and must remain disclosed.

## Advertising SDK data and privacy disclosure

GMA Next-Gen's currently published Play disclosure page describes automatic collection/sharing for advertising, analytics and fraud prevention of:
- approximate location inferred from IP address (plus Android coarse location if allowed);
- user product interactions such as app launch, taps and video views;
- diagnostic information including crash logs, launch time, hang rate and energy usage;
- device/account identifiers including Android advertising ID and App Set ID, and other account-related identifiers if applicable.

The published page states that it describes GMA Next-Gen version 25.6.0. VibeSync currently pins GMA Next-Gen 1.7.0. VibeSync now calls `InitializationConfig.Builder.disableSdkCrashReporting()` before GMA initialization; that opts out of GMA registering its default uncaught-exception handler and is asserted by an instrumentation test. This control does **not** prove that every GMA diagnostic, app-interaction or measurement signal is disabled. Use the provider disclosure as a conservative planning reference and verify the exact pinned/release SDK disclosure before submitting the Data Safety form. See [Play Data Safety preparation](PLAY-DATA-SAFETY.md).

The manifest has no coarse/fine location permission and GMA's optional coarse-location collection is disabled. IP-derived approximate location remains part of the provider's published disclosure and cannot be negated by disabling the Android location API.

## No separate analytics / crash-reporting service

No separate app analytics, behavioral-profiling, telemetry or crash-reporting package is intentionally integrated. The app opts out of GMA's default uncaught-exception handler with `disableSdkCrashReporting()`, and an Android instrumentation test verifies the resulting SDK configuration. However, the GMA SDK's own provider disclosure still includes interaction and diagnostic signals; the opt-out does not establish that all GMA diagnostics are absent. Do not state “no third-party SDK collects diagnostics or usage interactions.” Use the accurate distinction: VibeSync does not add a separate product analytics or crash-reporting service; Free-tier GMA still processes data described in Google's exact-version SDK disclosure.

## Limitations and release blockers

- This pass has not captured packets from a production-signed APK or physical Android device.
- This pass has not downloaded a complete production AAB SBOM from Play Console.
- The runtime dependency guard must pass on the Phase 5 PR head; inspect its emitted graph before sign-off.
- Match Data Safety entries to GMA 1.7.0 and UMP 4.0.0 disclosures and the exact production artifact, not merely the provider's newest documentation page.
- Play Data Safety is a package-level declaration. The same package is distributed with Free and Premium behavior; do not submit separate incompatible declarations for two runtime tiers. See [PLAY-DATA-SAFETY.md](PLAY-DATA-SAFETY.md).
- Perform physical-device network verification with synthetic note data before release. Confirm that note bodies, checklist text, search queries, reminders, filenames and backup content never appear in outbound request payloads.
- iOS and Desktop were not audited or gated by this Phase 5 Android pass.

## Source and provider references

- `shared/src/androidMain/kotlin/com/vibesync/android/monetization/AndroidMonetization.kt`
- `shared/src/androidMain/kotlin/com/vibesync/android/navigation/AndroidNavigationShell.kt`
- `shared/src/androidMain/kotlin/com/vibesync/android/navigation/BackupToolsScreen.kt`
- `shared/src/androidMain/kotlin/com/vibesync/android/navigation/LocalReminderEngine.kt`
- `apps/android/src/main/AndroidManifest.xml`
- [GMA Next-Gen Play data disclosure](https://developers.google.com/admob/android/next-gen/privacy/play-data-disclosure?hl=en) — currently published disclosure is for 25.6.0.
- [GMA Next-Gen 1.7.0 release notes](https://developers.google.com/admob/android/next-gen/rel-notes) — 1.7.0 (18 November 2026) enabled coarse-location collection by default when ACCESS_COARSE_LOCATION permission is granted.
- [GMA Next-Gen coarse-location targeting control](https://developers.google.com/admob/android/next-gen/targeting) — `setCoarseLocationCollectionEnabled(false)` opts out; VibeSync sets this explicitly and declares no location permission.
- [Google Play Data Safety requirements](https://support.google.com/googleplay/android-developer/answer/10787469)
