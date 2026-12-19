# VibeSync Privacy Policy

**VibeSync: ColorNote Notepad, Notes & To-Do**  
**Publisher:** VibeSyncro Technologies Pvt Ltd  
**Website:** [vibesyncro.com](https://vibesyncro.com)  
**Contact:** admin@vibesyncro.com  
**Last updated:** 19 December 2026

> **Policy status:** This policy describes the Android 1.1.0 initial release. The final production binary, Google SDK disclosures and Play Console Data Safety answers must be checked together before publication.

## At a glance

- **No account is required.**
- **No cloud note storage:** notes and checklists are designed to remain on your device.
- **No publisher-operated note cloud, account, or note-sync service.**
- **No separate product-analytics or crash-reporting product is integrated by VibeSync.**
- **No in-app purchases in Android 1.1.0:** Google Play Billing, subscriptions, purchase verification and restore-purchase flows are not included. All app features are available without payment.
- **Advertising:** Google UMP manages applicable consent choices and GMA Next-Gen requests one banner at the bottom of the Home Feed. GMA's own disclosure includes app-interaction, diagnostic, identifier and IP-derived approximate-location signals; see the exact-version caveat below.

## 1. Information VibeSync does not collect

VibeSync is designed not to collect, upload, or maintain publisher-side records of:

- Note titles, note text, checklist content, tags, colors, or attachments.
- Reminder titles, reminder schedules, or widget content.
- A personal profile, account credentials, or contact list.
- GPS or device location obtained through Android location permissions. The app does not declare coarse/fine location permission and GMA coarse-location collection is explicitly disabled. GMA may still derive approximate location from the IP address as described in Section 3; this SDK-level signal must not be described as absent.
- A publisher-operated product-analytics dataset, behavioral profile or crash-reporting service. The GMA SDK may independently collect interaction and diagnostic signals for its provider purposes; these are described in Section 3 and must be included in the Play Data Safety review.
- A remotely stored copy of your notes or backups.
- Billing profiles, payment credentials, purchase history or subscription records. Android 1.1.0 does not include Play Billing or an in-app purchase flow.

VibeSync does not require an account to create or use local notes.

### Android voice-to-note

Voice input is an optional, user-initiated editor feature. Android asks for `RECORD_AUDIO` permission only when the user starts voice capture. VibeSync requests Android's on-device speech recognizer and supplies the offline-preference flag; it does not send microphone audio to a publisher server or a cloud speech API. Android uses `INTERNET` for the AdMob/UMP advertising and consent path; wiki links and voice-to-note do not use that permission to upload note content. Availability depends on the OS on-device speech recognizer and its installed offline language pack. When that service or pack is unavailable, the app explains the requirement and can open system voice-input settings; it does not switch to an online recognizer. Once returned, the transcript is handled as note text and saved through the existing encrypted local repository.

## 2. Information stored on your device

The app's local database stores notes, checklist items, tags, reminders, note colors, local revisions, and settings. The database uses SQLCipher AES-256 encryption at rest, with its key protected using the native security facilities available on the device.

Android may retain widget configuration metadata (selected note IDs, widget IDs, quick-create type, and sticky color) in app-private preferences. Widget text is rendered from the existing encrypted SQLCipher database into the operating-system launcher surface; VibeSync does not create a parallel content cache or send widget content to a server. Android and the launcher may manage rendered widget snapshots under the device's local security and backup settings. Locked notes are masked as “Locked Note” in VibeSync widget rendering.

## 3. Advertising and consent in Android 1.1.0

The Android 1.1.0 release is free and is supported by a single adaptive banner displayed at the bottom of the main Home Feed.

The app uses:

- **Google AdMob / Google Mobile Ads (GMA) Next-Gen** to request and display the banner.
- **Google User Messaging Platform (UMP)** to present and manage consent choices where applicable.
- **Non-Personalized Ads (NPA) as the default ad-request configuration.**

UMP consent handling is processed before the app explicitly initializes GMA. The app's banner request includes the `npa=1` extra. GMA coarse-location collection is explicitly disabled, and the app does not declare Android location permissions for advertising.

GMA Next-Gen's currently published Play disclosure lists automatic collection/sharing of approximate location inferred from IP address, app interactions (such as app launches and taps), diagnostic information (including crash logs and performance signals), and device/account identifiers (including Android advertising ID and App Set ID). VibeSync calls `InitializationConfig.Builder.disableSdkCrashReporting()` so GMA does not register its default uncaught-exception handler; an instrumentation test checks that setting. This does not establish that all GMA diagnostic/performance collection is disabled. Google's published page may describe a newer SDK version than the 1.7.0 version pinned by this app. The publisher must verify the version-matched 1.7.0 disclosure and production binary before submitting the Data Safety form. Disabling optional coarse-location collection and omitting location permission does not remove IP-derived approximate-location processing. Google processes SDK information under its own terms and privacy documentation.

The app uses one banner placement only. It does not use interstitial, app-open, rewarded or native ad formats. The ad integration must not send note text, checklist items, reminder content, tags, filenames, search queries or backup contents to an advertising service. VibeSync does not ingest ad interaction events into a publisher-operated note or product-analytics profile. GMA may itself process app interactions and diagnostic information for advertising, measurement and fraud-prevention purposes, as described in Google's SDK disclosure.

You can review or change available consent choices through the in-app privacy options when UMP makes that option available. You can also use your device's advertising privacy controls.

## 4. No in-app purchases in Android 1.1.0

The initial Android release does not include Google Play Billing or any in-app purchase functionality. There is no subscription purchase, restore-purchases flow, purchase signature verification, Premium upgrade screen, or Billing permission. All app features are available without payment.

The single Home Feed banner remains subject to applicable UMP consent handling. No paid tier or ad-free purchase is offered by Android 1.1.0. Any future change to purchases or advertising will require a corresponding app, policy and Play Console disclosure update before release.

**Do not describe the Android 1.1.0 package as having a subscription, Premium tier, or in-app purchase.** They are not included in this release.

## 5. Local reminders and widgets

Reminders are scheduled using the operating system's local alarm and notification facilities. Android reminder records remain in the app's existing on-device SQLCipher database; no remote scheduler, account, or cloud notification service is used. Android widgets read and update the local app data through the existing SQLCipher database and shared repository. The widget configuration stores identifiers and presentation choices only; it does not store a second copy of note or checklist content. Checklist check/uncheck actions write immediately through the repository. Locked-note content is masked in widget presentation. No account, remote sync, cloud scheduler, or cloud widget-content service is used.

Android alarm delivery and notification posting depend on user-granted exact-alarm and notification access, notification-channel preferences, Doze quotas, background-execution rules, and device battery settings. Notification content may be displayed by Android according to the user's lock-screen privacy settings. Persistent status-bar pins remain until the user marks them done in the notification.

## 6. Backups, restore, and export

Backups and exports are user-controlled. VibeSync does not automatically upload notes or backups. A user may choose a destination outside the app when exporting or sharing a file; the privacy and security of that destination are then governed by the selected destination and any third-party service used by the user.

Encrypted backup and restore, ColorNote import, TXT/Markdown export, and formatted PDF export are available without payment. Scheduled local backup reminders are also available; a worker records that a backup is due, but the user must return to the app and enter the archive password before the encrypted archive is written. VibeSync does not store the backup password or its derived key.

Keep backup files secure. Anyone who obtains an unencrypted export may be able to read its contents.

## 7. Retention and deletion

- Notes remain on the device until the user deletes them or removes the app and its data.
- Deleted notes are intended to remain in Trash for **30 days**, after which the app may permanently purge them.
- Android 1.1.0 retains local revision history for **90 days** for all users.
- Individual-note Vault lock creation, PIN protection and optional biometric unlock are available without an in-app purchase.
- The user can delete notes, revisions, and local backups through the app's supported controls. A backup previously exported to another location must be deleted from that location separately.

Operating-system backups may have their own retention and restore behavior outside VibeSync's control.

## 8. Children's privacy

VibeSync is a general productivity product and is not designed to collect personal information from children. The advertising experience must comply with applicable platform policies and the publisher's approved audience configuration. Parents and guardians should supervise device-level advertising and privacy settings.

## 9. Security

The product's security target includes SQLCipher AES-256 database encryption and platform-protected key storage. The Android Vault uses Android Keystore-protected key material for local note-lock features. The master PIN verifier, app-lock settings, biometric challenge and per-note key bindings remain on the device. The app does not collect biometric templates or receive fingerprint/face images; Android controls biometric enrollment and recognition, and the app receives only the BiometricPrompt authentication result.

No software can guarantee absolute security. Device compromise, malware, weak device credentials, insecure exports, or access by someone who can unlock the device may expose locally stored information.

See [SECURITY.md](SECURITY.md) for the security contact and reporting process.

## 10. Changes to this policy

Material changes will be reflected in this document and, where appropriate, communicated through the app or the product website. A change to advertising, local storage, data handling, or the introduction of in-app purchases must be reviewed before release.

## 11. Contact

Privacy questions and requests: **admin@vibesyncro.com**  
Publisher: **VibeSyncro Technologies Pvt Ltd**  
Website: [vibesyncro.com](https://vibesyncro.com)

The email address is a launch contact and must be activated and monitored before public release.

## 12. Android monetization permission and network boundary

The Android app uses `INTERNET` for the AdMob/UMP consent and banner-ad path. The Google advertising-ID permission is present; the Play Billing SDK and `com.android.vending.BILLING` permission are not included in Android 1.1.0. No location permission is added for advertising. The advertising SDK receives standard consent/device signals and banner-ad request information; ad request builders are not supplied note text, checklist values, tags, reminder details, filenames, backup files or search queries.

Note creation/editing, search, checklist changes, local reminders/alarms, widgets, Vault, revisions, PDF rendering, encrypted backup, ColorNote import and TXT/Markdown export do not send user content to a network service. The Home Feed ad request includes `npa=1` by default. No interstitial, app-open or rewarded ad formats are used.

The app processes applicable UMP consent choices before explicitly initializing GMA Next-Gen. A single adaptive banner may then be shown at the bottom of the Home Feed. The app does not create purchase or subscription records and does not maintain a publisher-operated payment service.

### AdMob SDK collection clarification

VibeSync does not add a separate Firebase Analytics, product-analytics, telemetry or crash-reporting product. The GMA Next-Gen SDK may itself process IP-derived approximate location, app interactions, diagnostic signals and device/account identifiers under Google's provider disclosure. Setting `npa=1` requests non-personalized ads; it does not disable all SDK data processing. The publisher must verify the version-matched disclosure for the production binary. UMP is a separate consent SDK and must also be reviewed. Google Play requires third-party SDK collection to be reflected in the package's Data Safety declaration.
