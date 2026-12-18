# Google Play Data Safety — Android Submission Preparation

**Package:** `com.vibesyncNotepad.android`  
**Publisher:** VibeSyncro Technologies Pvt Ltd  
**Contact:** admin@vibesyncro.com  
**Status:** Draft for publisher review; not submitted in Play Console.

## Important correction before submission

The requested shorthand “Free: Advertising Data via AdMob only / Premium: Data Not Collected” is **not an accurate complete Data Safety declaration for the single Android package**.

Google Play requires the developer to account for collection and sharing by third-party SDKs included in the distributed app. The Data Safety form is completed for the package, not independently for the user's in-app subscription tier. VibeSync ships one Android package containing the Free AdMob/UMP path and Premium path. Therefore the package-level form must disclose the Free path's SDK data handling even though Premium-first runtime skips UMP/GMA.

Google's current GMA Next-Gen disclosure page lists the latest SDK version 25.6.0, while VibeSync pins 1.7.0. The table below is a conservative preparation list, **not a version-matched final attestation**. Verify the exact 1.7.0 SDK disclosures and every SDK in the release AAB before selecting final answers.

## Copy-ready explanation for the Play Console reviewer

> VibeSync stores notes, checklists, tags, reminders, local revisions and backups on the device. The app does not upload note or checklist content to a publisher server. The Free experience can initialize Google Mobile Ads (GMA) after Google UMP consent and can display one non-personalized adaptive banner on the Home Feed. The GMA SDK may automatically collect and share advertising, device, app-interaction and diagnostic data as described in Google's SDK disclosure. Premium-first startup skips UMP and GMA initialization and creates no ad request. Google Play Billing separately processes subscription transactions and entitlement queries. The app does not add a separate product-analytics or crash-reporting SDK.

## Candidate GMA data types to review in the form

The currently published GMA Next-Gen disclosure identifies these automatically collected/shared data types for advertising, analytics and fraud-prevention purposes. VibeSync opts out of GMA's default uncaught-exception handler using `InitializationConfig.Builder.disableSdkCrashReporting()`; an instrumentation test checks the option is enabled. Do not infer from this setting that all diagnostic or measurement collection is disabled:

| Google Play data type candidate | Provider disclosure | VibeSync handling notes |
|---|---|---|
| Approximate location | IP address may be used to estimate general location; Android coarse location may also be read if allowed. | No coarse/fine location permission is declared and optional GMA coarse-location collection is disabled; IP-derived approximate location still needs review/disclosure. |
| App interactions | App launch, taps and video views. | GMA may process app/ad interaction signals. This is provider SDK behavior, not a VibeSync note-content payload. |
| Diagnostics | SDK/app performance signals such as crash logs, launch time, hang rate and energy usage. | VibeSync calls `disableSdkCrashReporting()` so GMA does not register its default uncaught-exception handler. This does not establish that other GMA diagnostic/performance processing is absent. Keep the provider's exact-version diagnostics in the Data Safety review until verified against 1.7.0. |
| Device or other IDs | Android advertising ID, App Set ID and, if applicable, identifiers related to signed-in accounts. | Manifest declares AD_ID. Review current SDK behavior and whether any account identifier is applicable to this app. |

Google describes these data as collected and shared automatically by GMA Next-Gen for advertising, analytics and fraud prevention. Data is encrypted in transit using TLS according to that disclosure.

**Version caveat:** Google's current page states it describes GMA Next-Gen 25.6.0. VibeSync pins GMA Next-Gen 1.7.0. Obtain and archive the matching provider disclosure for the exact version shipped, then reconcile the Data Safety answers before release.

## UMP consent

Google UMP is invoked only for Free entitlement when the ad gate proceeds. It is a consent-management SDK, not a substitute for GMA disclosure. Review UMP 4.0.0's current privacy disclosure and include any applicable collection/sharing in the package form. The consent path must be checked with the regions and message configuration that will be used in production.

## Note and checklist data

The reviewed Android Billing, UMP and banner request builders do not receive note titles, note bodies, checklist values, tags, search query text, reminder content, filenames or backup archive bytes. The local content flows use SQLCipher, local AlarmManager notifications, app widgets and local SAF file I/O. These source findings must be confirmed against the final release artifact and a controlled device network capture.

A user may explicitly share/export a file to another application using Android's system chooser. Once the user hands a file to another application, that recipient's data handling is outside VibeSync's network boundary.

## Premium runtime disclosure

For a Premium-first startup, entitlement is restored before the ad path; UMP is not requested, GMA is not initialized and no ad request is created. This means the Premium experience does not invoke the advertising/consent SDK path.

**Do not enter “Data Not Collected” as the package-wide answer solely because a user is Premium.** The same package can run Free mode, and Play's declaration must cover the shipped package's SDK behavior. Google Play Billing is also used for purchase ownership/product lookup; store payment processing is subject to Google Play's own handling. A genuinely Premium-only binary with the ad/consent SDK path removed would require a separately reviewed package/build and an updated SDK inventory.

## Suggested declaration decisions (publisher must confirm)

- **Does the app collect or share any required user data types?** Do not answer “No” without first reconciling the exact GMA and UMP SDK versions. The current GMA disclosure indicates automatic collection/sharing.
- **Data types:** evaluate approximate location, app interactions, diagnostics, and device/other IDs using the exact GMA 1.7.0 disclosure. Also review UMP and Play Billing disclosures.
- **Purpose:** review advertising/marketing, analytics, fraud prevention/security/compliance classifications against the provider disclosures and actual configuration.
- **Optional vs required:** determine based on the actual runtime paths, user choices and current Play form definitions. Free advertising is a supported product mode; Premium skips the path.
- **Encrypted in transit:** GMA states its collected data is encrypted in transit with TLS; verify each applicable SDK.
- **Data deletion:** do not promise app-controlled deletion of Google's advertising/measurement records. Follow the SDK provider's retention and user-control behavior.

## Play submission checklist

1. Record the exact resolved release dependency graph and AAB version.
2. Retrieve provider disclosures for GMA Next-Gen 1.7.0 and UMP 4.0.0. Re-check Billing's data handling.
3. Review the current form definitions and classify every third-party SDK data type.
4. Ensure the public privacy policy and Play Console answers agree.
5. Check the final form against the production build, not only debug tests.
6. Save a dated copy of the submitted answers for future SDK upgrades.

## Official references

- [GMA Next-Gen Play data disclosure](https://developers.google.com/admob/android/next-gen/privacy/play-data-disclosure?hl=en) — the live disclosure currently lists only SDK 25.6.0, not the pinned 1.7.0 release.
- [GMA Next-Gen 1.7.0 release notes](https://developers.google.com/admob/android/next-gen/rel-notes) — 1.7.0 (18 November 2026) enables coarse location by default only when the app has ACCESS_COARSE_LOCATION permission.
- [GMA Next-Gen coarse-location targeting control](https://developers.google.com/admob/android/next-gen/targeting) — VibeSync explicitly disables SDK coarse-location collection.
- [Google Play Data Safety form guidance](https://support.google.com/googleplay/android-developer/answer/10787469?hl=en) — third-party SDK collection is included; developer is responsible for accuracy.
- [Google Play SDK requirements](https://support.google.com/googleplay/android-developer/answer/13323374?hl=en) — review permissions, collection and SDK compliance.
- [UMP privacy](https://developers.google.com/admob/android/privacy) — consent and privacy controls.
