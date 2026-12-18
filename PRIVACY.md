# VibeSync Privacy Policy

**VibeSync: ColorNote Notepad, Notes & To-Do**  
**Publisher:** VibeSyncro Technologies Pvt Ltd  
**Website:** [vibesyncro.com](https://vibesyncro.com)  
**Contact:** admin@vibesyncro.com  
**Last updated:** 16 December 2026

> **Policy status:** This is the intended consumer policy for the product being developed. It must be checked against the final app binaries, SDK configuration, and store disclosures before the first public release. It becomes effective when VibeSync is made available to users.

## At a glance

- **No account is required.**
- **No cloud note storage:** notes and checklists are designed to remain on your device.
- **No app analytics or usage telemetry.**
- **Free tier:** Google AdMob may process advertising identifiers and ad-request information. Google UMP is used to manage consent where required. Non-Personalized Ads are the default configuration.
- **Premium tier:** no advertising SDK initialization and no ad-network requests. The intended Premium privacy disclosure is **Data Not Collected** by VibeSync.

## 1. Information VibeSync does not collect

VibeSync is designed not to collect, upload, or maintain publisher-side records of:

- Note titles, note text, checklist content, tags, colors, or attachments.
- Reminder titles, reminder schedules, or widget content.
- A personal profile, account credentials, or contact list.
- Location, contacts, microphone/audio, camera, or photo-library data for advertising or analytics.
- App interaction analytics, behavioral profiles, crash analytics, or usage telemetry.
- A remotely stored copy of your notes or backups.

VibeSync does not require an account to create or use local notes.

### Android voice-to-note

Voice input is an optional, user-initiated editor feature. Android asks for `RECORD_AUDIO` permission only when the user starts voice capture. VibeSync requests Android's on-device speech recognizer and supplies the offline-preference flag; it does not send microphone audio to a publisher server or a cloud speech API. Phase 4 Step 2 adds `INTERNET` only for Google Play Billing and the Free-tier AdMob/UMP consent path; wiki links and voice-to-note do not use that permission to upload content. Availability depends on the OS on-device speech recognizer and its installed offline language pack. When that service or pack is unavailable, the app explains the requirement and can open system voice-input settings; it does not switch to an online recognizer. Once returned, the transcript is handled as note text and saved through the existing encrypted local repository.

## 2. Information stored on your device

The app's local database is intended to store notes, checklist items, tags, reminders, note colors, local revisions, and settings. The database is designed to use SQLCipher AES-256 encryption at rest, with its key protected using the native security facilities available on the device.

Android may retain widget configuration metadata (selected note IDs, widget IDs, quick-create type, and sticky color) in app-private preferences. Widget text is rendered from the existing encrypted SQLCipher database into the operating-system launcher surface; VibeSync does not create a parallel content cache or send widget content to a server. Android and the launcher may manage rendered widget snapshots under the device's local security and backup settings. Locked notes are masked as “Locked Note” in VibeSync widget rendering.

## 3. Free version: advertising and consent

The Free version is supported by a single adaptive banner displayed at the bottom of the main feed.

The Free version uses:

- **Google AdMob** to request and display the banner.
- **Google User Messaging Platform (UMP)** to present and manage consent choices where applicable.
- **Non-Personalized Ads (NPA) as the default ad configuration.**

An ad request may involve an advertising identifier and technical request information processed by Google to deliver, limit, measure, and protect advertising. The exact data and processing depend on the device, operating-system settings, region, consent status, and current Google SDK behavior. Google processes such information under its own terms and privacy documentation.

The ad integration must not send note text, checklist items, reminder content, tags, filenames, or backup contents to an advertising service. The app does not use ad interactions as product analytics.

You can review or change available consent choices through the in-app privacy options when provided. You can also use your device's advertising privacy controls.

## 4. Premium version

Premium is designed to be ad-free:

- The advertising SDK is not initialized for a Premium entitlement.
- No advertising request is sent to an ad network by the Premium app experience.
- VibeSync does not collect note or usage data for Premium.

**Premium privacy nutrition label target: Data Not Collected.**

The annual purchase is processed by the relevant app store using Google Play Billing or Apple StoreKit. The store handles payment credentials and its purchase records under its own privacy terms. VibeSync is designed to retain only the local entitlement state needed to unlock Premium features; no publisher billing backend is part of this product design.

## 5. Local reminders and widgets

Reminders are scheduled using the operating system's local alarm and notification facilities. Android reminder records remain in the app's existing on-device SQLCipher database; no remote scheduler, account, or cloud notification service is used. Android widgets read and update the local app data through the existing SQLCipher database and shared repository. The widget configuration stores identifiers and presentation choices only; it does not store a second copy of note or checklist content. Checklist check/uncheck actions write immediately through the repository. Locked-note content is masked in widget presentation. No account, remote sync, cloud scheduler, or cloud widget-content service is used.

Android alarm delivery and notification posting depend on user-granted exact-alarm and notification access, notification-channel preferences, Doze quotas, background-execution rules, and device battery settings. Notification content may be displayed by Android according to the user's lock-screen privacy settings. Persistent status-bar pins remain until the user marks them done in the notification.

## 6. Backups, restore, and export

Backups and exports are user-controlled. VibeSync does not automatically upload notes or backups. A user may choose a destination outside the app when exporting or sharing a file; the privacy and security of that destination are then governed by the selected destination and any third-party service used by the user.

Keep backup files secure. Anyone who obtains an unencrypted export may be able to read its contents.

## 7. Retention and deletion

- Notes remain on the device until the user deletes them or removes the app and its data.
- Deleted notes are intended to remain in Trash for **30 days**, after which the app may permanently purge them.
- Free retains at most one previous local revision per note; Premium retains revisions for **90 days** in the SQLCipher database.
- New individual-note Vault lock creation is Premium; existing locked notes remain unlockable by Free users.
- The user can delete notes, revisions, and local backups through the app's supported controls. A backup previously exported to another location must be deleted from that location separately.

Operating-system backups may have their own retention and restore behavior outside VibeSync's control.

## 8. Children's privacy

VibeSync is a general productivity product and is not designed to collect personal information from children. The Free advertising experience must comply with applicable platform policies and the publisher's approved audience configuration. Parents and guardians should supervise device-level advertising and privacy settings.

## 9. Security

The product's security target includes SQLCipher AES-256 database encryption and platform-protected key storage. No software can guarantee absolute security. Device compromise, malware, weak device credentials, insecure exports, or access by someone who can unlock the device may expose locally stored information.

See [SECURITY.md](SECURITY.md) for the security contact and reporting process.

## 10. Changes to this policy

Material changes will be reflected in this document and, where appropriate, communicated through the app or the product website. A change to advertising, local storage, or data handling must be reviewed before release.

## 11. Contact

Privacy questions and requests: **admin@vibesyncro.com**  
Publisher: **VibeSyncro Technologies Pvt Ltd**  
Website: [vibesyncro.com](https://vibesyncro.com)

The email address is a launch placeholder and must be activated and monitored before public release.


## 12. Local Vault and biometric privacy

The Android master PIN, its salted PBKDF2 verifier envelope, app-lock settings, biometric challenge, and per-note Keystore bindings stay on the device. The app does not collect biometric templates or receive fingerprint/face images; Android controls biometric enrollment and recognition, and the app receives only the BiometricPrompt authentication result. Per-note key-binding metadata is stored inside the existing SQLCipher database. Note bodies remain protected by SQLCipher and are not copied to a cloud service or separately indexed outside the encrypted database.

The Vault does not add an account, remote sync, telemetry, analytics, crash-reporting, advertising, or purchase service. A device without enrolled strong biometrics can use the master PIN. Device-level compromise or access to an already unlocked app session remains outside the protection that a local app lock can guarantee.



## 13. Android monetization permission and network boundary

The Android app adds INTERNET for Google Play Billing and the Free-tier AdMob/UMP consent path. Google advertising-ID and Play Billing permission declarations are also present; no location permission is added for advertising. These services receive only product/purchase details, consent/device signals and standard ad-request information as needed. They do not receive note text, checklist values, tags, reminder details, filenames, backup files or search queries.

Note creation/editing, search, checklist changes, local reminders/alarms, widgets, Vault, revisions, PDF rendering, encrypted backup, ColorNote import and TXT/Markdown export do not send user content to a network service. The Free ad request includes `npa=1` by default and appears only as a single adaptive Home Feed banner. There are no interstitial, app-open or rewarded formats.

Android resolves Premium before UMP or AdMob initialization. A Premium-first startup initializes neither advertising SDK and creates no ad request. If a user upgrades while a Free process is already running, the banner is removed and subsequent app-created requests stop; Google Mobile Ads cannot be unloaded from the process, so a cold Premium-first launch is the zero-initialization guarantee.

The no-backend design stores verified entitlement metadata locally in an AES-GCM envelope protected by a non-exportable hardware-backed Android Keystore key. Devices without hardware-backed Keystore support fail closed and do not receive Premium. A successful Play active-ownership query refreshes a 365-day annual offline-continuity period; refunds or revocations after that query cannot be learned while the device is offline.

Manual encrypted backups, restore, ColorNote import and TXT/Markdown export remain Free. Formatted PDF export and scheduled local backup are Premium. A scheduled worker records a due marker only; users re-enter the backup password to write the archive. VibeSync never stores that password or its derived key. New per-note Vault lock creation is Premium; existing locked notes remain unlockable by Free users. Free retains at most one previous revision per note; Premium retains revisions for 90 days.



### AdMob SDK collection clarification

VibeSync does not add a separate Firebase Analytics, product-analytics, telemetry or crash-reporting SDK. The Free-tier GMA Next-Gen SDK may itself process device, network, ad-delivery and measurement signals described by Google's current SDK disclosure. Setting `npa=1` requests non-personalized ads but does not mean that the SDK processes no data. The publisher must keep the Google Play Data Safety disclosure and this policy aligned with the exact SDK version and production binary.



### Renewal and offline entitlement boundary

Google Play Billing returns the original subscription signup time in `Purchase.purchaseTime`; it does not advance that value on renewals. The app refreshes the locally encrypted 365-day annual offline-continuity window only after a successful Play ownership query returns the active subscription. In the no-backend design, any subscription cancellation, refund or revocation that occurs after that check cannot reach the offline device until it reconnects to Play. The local cache can therefore remain valid through the estimated annual window.



To preserve Premium-first ad suppression, the Android manifest removes any legacy `MobileAdsInitProvider` and the app initializes GMA Next-Gen explicitly only after Free entitlement and UMP consent are confirmed. UMP retains the required AdMob app ID manifest metadata. GMA Next-Gen coarse-location collection is explicitly disabled; this does not remove the SDK's disclosed ad delivery and measurement processing when Free ads are enabled.



When neither Play nor the protected cache can establish an entitlement, the app treats the state as UNKNOWN rather than confirmed Free. This prevents accidental loss of local Premium revision history or cancellation of a saved local backup schedule while the device is offline. UNKNOWN does not initialize UMP or AdMob; destructive Free-tier retention occurs only after a definite Free entitlement response.
