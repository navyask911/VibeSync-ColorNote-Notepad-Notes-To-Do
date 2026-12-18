# VibeSync Privacy Policy

**VibeSync: ColorNote Notepad, Notes & To-Do**  
**Publisher:** VibeSyncro Technologies Pvt Ltd  
**Website:** [vibesyncro.com](https://vibesyncro.com)  
**Contact:** admin@vibesyncro.com  
**Last updated:** 18 December 2026

> **Policy status:** This is the intended consumer policy for the product being developed. It must be checked against the final app binaries, SDK configuration, and store disclosures before the first public release. It becomes effective when VibeSync is made available to users.

## At a glance

- **No account is required.**
- **No cloud note storage:** notes and checklists are designed to remain on your device.
- **No publisher-operated note cloud, account or note-sync service.**
- **No separate product-analytics or crash-reporting product is integrated by VibeSync.**
- **Free tier:** Google UMP manages consent and GMA Next-Gen requests the Home Feed banner. GMA's own disclosure includes app-interaction, diagnostic, identifier and IP-derived approximate-location signals; see the exact-version caveat below.
- **Premium-first runtime:** UMP and GMA are not initialized and no ad request is created. Google Play Billing still checks store entitlement/product data. The single package's Play Data Safety form must still account for the Free SDK path; do not label the whole package Data Not Collected.

## 1. Information VibeSync does not collect

VibeSync is designed not to collect, upload, or maintain publisher-side records of:

- Note titles, note text, checklist content, tags, colors, or attachments.
- Reminder titles, reminder schedules, or widget content.
- A personal profile, account credentials, or contact list.
- GPS or device location obtained through Android location permissions. The app does not declare coarse/fine location permission and GMA coarse-location collection is explicitly disabled. GMA may still derive approximate location from the IP address as described in Section 3; this SDK-level signal must not be described as absent.
- A publisher-operated product-analytics dataset, behavioral profile or crash-reporting service. The Free GMA SDK may independently collect interaction and diagnostic signals for its provider purposes; these are described in Section 3 and must be included in the Play Data Safety review.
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

GMA Next-Gen's currently published Play disclosure lists automatic collection/sharing of approximate location inferred from IP address, app interactions (such as app launches and taps), diagnostic information (including crash logs and performance signals), and device/account identifiers (including Android advertising ID and App Set ID). VibeSync calls `InitializationConfig.Builder.disableSdkCrashReporting()` so GMA does not register its default uncaught-exception handler; an instrumentation test checks that setting. This does not establish that all GMA diagnostic/performance collection is disabled. Google's published page currently describes SDK version 25.6.0, whereas this app pins 1.7.0. The publisher must verify the version-matched 1.7.0 disclosure and production binary before submitting the Data Safety form. Disabling optional coarse-location collection and omitting location permission does not remove IP-derived approximate-location processing. Google processes SDK information under its own terms and privacy documentation.

The ad integration must not send note text, checklist items, reminder content, tags, filenames, or backup contents to an advertising service. VibeSync does not ingest ad interaction events into a publisher-operated note or product-analytics profile. GMA may itself process app interactions and diagnostic information for advertising, measurement and fraud-prevention purposes, as described in Google's SDK disclosure.

You can review or change available consent choices through the in-app privacy options when provided. You can also use your device's advertising privacy controls.

## 4. Premium version

Premium is designed to be ad-free:

- Premium-first startup bypasses UMP consent requests and GMA initialization.
- No ad view or app-created ad request is produced for a resolved Premium entitlement.
- The app does not upload note, checklist, reminder or backup content in Premium mode.
- Google Play Billing still refreshes subscription ownership and product details; this is separate from advertising traffic.

**Do not treat this runtime behavior as a package-wide “Data Not Collected” label.** The Play Data Safety declaration applies to the distributed package and must include data handled by its Free-tier GMA/UMP SDK path. The same package cannot truthfully provide one global Free declaration that includes SDK collection and a different global Premium declaration that omits it. See [PLAY-DATA-SAFETY.md](docs/PLAY-DATA-SAFETY.md).

The annual purchase is processed by Google Play Billing. Google Play handles payment credentials and store purchase records under its own privacy terms. VibeSync retains local entitlement state needed to unlock Premium features; no publisher billing backend is used.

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

VibeSync does not add a separate Firebase Analytics, product-analytics, telemetry or crash-reporting product. The Free-tier GMA Next-Gen SDK may itself process IP-derived approximate location, app interactions, diagnostic signals and device/account identifiers under Google's provider disclosure. Setting `npa=1` requests non-personalized ads; it does not disable all SDK data processing. The published provider page currently describes GMA Next-Gen 25.6.0 while VibeSync pins 1.7.0, so the publisher must verify the version-matched disclosure for the production binary. UMP is a separate consent SDK and must also be reviewed. Google Play requires third-party SDK collection to be reflected in the package's Data Safety declaration.



### Renewal and offline entitlement boundary

Google Play Billing returns the original subscription signup time in `Purchase.purchaseTime`; it does not advance that value on renewals. The app refreshes the locally encrypted 365-day annual offline-continuity window only after a successful Play ownership query returns the active subscription. In the no-backend design, any subscription cancellation, refund or revocation that occurs after that check cannot reach the offline device until it reconnects to Play. The local cache can therefore remain valid through the estimated annual window.



To preserve Premium-first ad suppression, the Android manifest removes any legacy `MobileAdsInitProvider` and the app initializes GMA Next-Gen explicitly only after Free entitlement and UMP consent are confirmed. UMP retains the required AdMob app ID manifest metadata. GMA Next-Gen coarse-location collection is explicitly disabled; this does not remove the SDK's disclosed ad delivery and measurement processing when Free ads are enabled.



When neither Play nor the protected cache can establish an entitlement, the app treats the state as UNKNOWN rather than confirmed Free. This prevents accidental loss of local Premium revision history or cancellation of a saved local backup schedule while the device is offline. UNKNOWN does not initialize UMP or AdMob; destructive Free-tier retention occurs only after a definite Free entitlement response.
