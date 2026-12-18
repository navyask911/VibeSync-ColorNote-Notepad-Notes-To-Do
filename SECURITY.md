# Security Policy

**Publisher:** VibeSyncro Technologies Pvt Ltd  
**Product:** VibeSync: ColorNote Notepad, Notes & To-Do  
**Security contact:** admin@vibesyncro.com

> **Development status:** Android Phase 1–4 implementation is merged; Phase 5 Android privacy, onboarding and store-release hardening is under review. iOS is not gated or verified in this pass. Desktop remains deferred. Version 1.0 is still a support-policy placeholder and does not indicate that a production release has shipped.

## Supported versions

| Version | Support status | Notes |
|---|---|---|
| v1.0.x | Planned / placeholder | Security support begins when the first production release is published. |
| Pre-release builds | Best effort | Report vulnerabilities promptly; development builds may change without notice. |

Once releases begin, this table will identify the maintained production line and the final date for older versions.

## Reporting a vulnerability

Please report suspected vulnerabilities privately to **admin@vibesyncro.com**.

Include, where possible:

- A concise description and the affected platform/build.
- Steps to reproduce and the expected versus observed behavior.
- Impact assessment and any proof-of-concept needed to validate the issue.
- Whether the report involves local data exposure, backup handling, key storage, reminders/widgets, or the advertising boundary.

Do not include real private notes, passwords, recovery secrets, purchase tokens, or other personal information in a report. Use synthetic test data.

Please do not publish exploit details before the publisher has had a reasonable opportunity to investigate and prepare a fix. The security contact is a placeholder and must be activated before public launch.

## Scope

In-scope components include:

- VibeSync application code and local data repositories.
- SQLCipher configuration, database migrations, and FTS indexes.
- Key generation, key wrapping, unlock flows, biometric integration, and platform secure-storage adapters.
- Local reminder scheduling, reboot recovery, notification content exposure, and widget data exposure.
- Backup, restore, import, export, and deletion workflows.
- AdMob / UMP integration boundaries and Premium ad suppression.
- Play Billing and StoreKit 2 entitlement handling.

The product has no publisher-operated note-storage service in its design. Reports about third-party operating systems or store services should identify the VibeSync behavior that exposes or mishandles data, if any.

## Current platform scope

The active gate for Phase 5 is Android only. iOS source remains in the repository but is not gated or verified in this pass. Desktop is deferred and persistent notes are out of scope.

## Security design requirements

### Encryption at rest

- The local relational database is designed to be encrypted with **SQLCipher using AES-256**.
- SQLCipher must be configured and validated on the Android and iOS targets; the presence of the library alone is not proof that the database is encrypted.
- Plaintext fallback is not permitted when encryption initialization fails.
- Temporary plaintext files, debug database dumps, and sensitive logs are prohibited.
- Migrations and backups must preserve encryption and must not silently replace an encrypted database with an unencrypted copy.

### Key protection

The database key must not be hard-coded, committed, logged, or stored beside the database in plaintext.

| Platform | Native protection | Important qualification |
|---|---|---|
| Android | Android Keystore | Use hardware-backed key storage when the device supports it; detect and report the actual security level. |
| iOS | Apple Keychain; Secure Enclave-backed key operations where supported by the design | Do not claim that every Keychain item is Secure Enclave-backed. |



If a platform cannot provide the required protected-key behavior, the implementation must define a deliberate secure fallback or disable the affected protected feature with a clear explanation. It must never silently weaken protection.

### Local-only operation

- Notes, checklists, tags, reminders, revisions, and backups must not be transmitted by the app to a publisher-operated storage service.
- App analytics and usage telemetry are prohibited.
- Premium must be gated before advertising SDK initialization and must generate no ad-network requests.
- Free ad requests must be isolated from note content and limited to the approved banner placement.

### Data lifecycle

- Trash retention is 30 days.
- Premium local version history retention is 90 days.
- Delete and purge operations must be transaction-safe and must not leave orphaned FTS records, attachments, or revisions.
- Export and backup operations must not delete or mutate the saved original.

## Security verification expectations

Before a production release, verify at minimum:

1. SQLCipher is active on Android and iOS and a raw database inspection does not reveal note content.
2. Key material is protected by the intended platform API and never appears in logs or source control.
3. Incorrect unlock attempts do not corrupt data or leak secrets.
4. Database migrations, backup restore, and app upgrades preserve encrypted data.
5. Trash purge and revision cleanup follow the documented retention limits.
6. Network inspection confirms that note and checklist content are not sent to advertising endpoints.
7. Premium entitlement suppresses AdMob initialization and all ad requests.
8. Dependency and release-artifact reviews match the actual shipped binaries.

## Limitations

Encryption at rest does not protect data while the device is unlocked and the app is displaying it. It also cannot protect a device compromised by malware, a hostile administrator, or physical access to an unlocked session. User-exported files may have different protection depending on the chosen destination and export format.

This policy will be updated as implementation and testing establish the actual supported release versions and platform guarantees.


## Phase 1 Step 2 encrypted-database implementation record

The Android database adapter opens only the SQLCipher Community Edition database. It generates a 256-bit random database key and wraps it using an AES-256/GCM key held by Android Keystore; only the wrapped payload and IV are stored in app-private preferences. Missing or invalid protected-key material fails closed.

The iOS adapter calls the SQLCipher.swift 4.21.0 C API imported into the KMP Apple target. Its random 256-bit database key is stored as a device-only generic-password item in Apple Keychain. SQLCipher open/key/version errors fail closed. No ordinary/system SQLite persistence adapter is provided.

The SQLCipher database encrypts its complete on-disk pages, including the FTS5 index and revision blobs. Body and revision bytes are plaintext only while inside the unlocked application process/SQLCipher connection; column names ending in `_cipher` do not imply a second per-column encryption layer. Desktop persistent notes are out of scope in this step; no Desktop persistence implementation is present. Bundled SQLite exists only in in-memory test fixtures and is never an application persistence fallback.

Automated Android and iOS runtime tests verify SQLCipher availability, FTS5 queries, database reopen, encrypted file-header/content checks, foreign-key cascade behavior, and first-query cold-open latency. The CI run and measured latency values must be included in the Phase 1 Step 2 review report; a source-level dependency or successful app build alone is not proof of encryption.


## Phase 3 Step 1 Android reminder security notes

Reminder metadata remains in the existing SQLCipher schema-v3 `reminders` table. AlarmManager PendingIntents use explicit receiver components, immutable/update-current flags, and reminder-specific data URIs; reminder actions re-open the SQLCipher database and validate that the reminder is still active before acting. Locked note titles are masked in notification content. Persistent pins expose only a Mark Done action; alarms expose the supported snooze actions and Mark Done.

The Android app declares `SCHEDULE_EXACT_ALARM`, `POST_NOTIFICATIONS`, and `RECEIVE_BOOT_COMPLETED`. Exact alarm access and notification posting are checked at runtime; denial is handled without a plaintext or remote fallback. `USE_EXACT_ALARM` is not declared. Reboot/timezone/time-change and exact-alarm-permission restoration recovery reads only the existing encrypted reminder rows. The app does not maintain a second persistent schedule store.

Android does not guarantee unconditional exact delivery during Doze or vendor battery restrictions. `setExactAndAllowWhileIdle` is still subject to platform idle quotas, and notification sound/vibration/visibility can be changed by the user or OS. Verify physical-device behavior and lock-screen notification privacy before release. The headless Android instrumentation suite tests the recovery planner and injected scheduling permissions; it does not prove real reboot, sound/vibration, notification shade, or Doze behavior.


## Phase 3 Step 2 Android widget security notes

Widget note reads use the app's existing Android SQLCipher database through `AndroidEncryptedDatabase` and `NotesRepository`. No widget-specific database, plaintext file, note-body preference, or remote content cache is introduced. Widget preferences hold identifiers and quick-create configuration only. Checklist actions validate the selected note is active, is a checklist, and is not locked before they upsert the changed item using the repository.

Locked notes are mapped to a `Locked Note` presentation state before text or checklist rows are placed in a `RemoteViews`; the locked-state model contains no title, body, or child item list. If opening SQLCipher fails during a refresh, the widget uses an empty/fail-closed presentation instead of keeping stale note content visible. This masking is a widget display rule only and does not implement Vault authentication, biometrics, or another key-unlock path.

The manifest registers the three native `AppWidgetProvider` receivers for the system widget-update action. They do not require the host-only `BIND_APPWIDGET` permission for their in-app explicit refresh broadcasts. The `RemoteViewsService` is private and protected by `BIND_REMOTEVIEWS`, and the widget action receiver is non-exported. The action receiver performs checklist writes locally and does not expose a general exported database API. Widget actions do not use an Internet permission or external service; the separate Phase 4 Step 2 Billing and Free-tier advertising integrations add that permission at the app level. Android physical-device QA remains required for launcher lifecycle, stale widget snapshots, host resizing, and lock-state transitions; instrumentation does not prove every launcher implementation.


## Phase 3 Step 3 Android Vault security notes

The Android Vault keeps the existing SQLCipher database as the sole persistent note-content store. Schema v4 adds note_vault_keys inside SQLCipher; no plaintext SQLite or second note database is introduced. The existing body_cipher column is already protected by SQLCipher page encryption and is not wrapped with a second content cipher. FTS5 remains in SQLCipher, and locked-note Search results are rendered only as masked shield states.

Master PIN derivation uses PBKDF2-HMAC-SHA256 with 600,000 iterations, a random 16-byte salt, and a 256-bit output. Because Android Keystore is a key service rather than a general-purpose arbitrary-byte store, the derived verifier envelope is AES-GCM wrapped by a non-exportable Keystore AES key; app-private preferences contain only the wrapped envelope. Per-note AES-256 keys are generated in Android Keystore and are never exported. Each key authenticates a note-ID-bound AES-GCM challenge recorded in the SQLCipher note_vault_keys table. The verification path refuses to recreate an existing but invalid binding, refuses to replace an orphaned Keystore alias, and fails closed on missing aliases, malformed nonce/tag length, alias mismatch, or authentication-tag failure.

Biometric enrollment and unlock use AndroidX BiometricPrompt with a per-use-authenticated AES-GCM Keystore key in a CryptoObject. Strong fingerprint and face implementations accepted by Android's biometric framework are supported. Weak biometrics, missing hardware, absent enrollment, or Keystore invalidation use the master-PIN fallback. Android Keystore may report TEE, StrongBox, or software security levels depending on device capabilities; physical-device review must record the actual KeyInfo result rather than assume StrongBox is present.

App lock records background time and checks the configured immediate/1/5/15-minute policy on resume; app lock enabled also gates a cold launch. Locked note routes are checked before the editor is composed with content, including widget/deep-link routes. Widgets continue to mask locked body/checklist payloads and reject checklist writes to locked notes. Master PIN/Keystore material remains local; no account, cloud sync, telemetry, analytics, crash-reporting, advertising, or purchase SDK is introduced.

Automated instrumentation cannot prove a real sensor prompt, hardware-backed security level, StrongBox availability, invalidation after real biometric enrollment changes, OEM launcher privacy, or all lifecycle edge cases. These remain explicit physical-device QA items. iOS was not modified or verified in this Android-only pass; Desktop and Phase 4 remain out of scope.



## Phase 4 Step 2 Android monetization security notes

The Android manifest explicitly adds INTERNET for Google Play Billing and Free-tier AdMob/UMP. It declares Google advertising-ID and Play Billing permissions and does not request location permissions for ads. AdMob initialization is behind the resolved Free entitlement and UMP consent result. The only placement is one anchored adaptive banner in the main Home Feed; requests set `npa=1`. There are no interstitial, app-open or rewarded ad components.

Purchase signatures are checked with the configured Play Console RSA public key and cross-checked against the signed product ID, package name, purchase state and timestamp. Entitlement metadata is encrypted using AES-256-GCM under a non-exportable Android Keystore key. `KeyInfo.isInsideSecureHardware` is enforced before cache reads/writes; software-backed-only devices fail closed and do not receive cached Premium. The actual TEE/StrongBox security level must still be verified on target physical devices.

No publisher billing backend is part of the product. Each successful Play active-ownership query refreshes a 365-day annual offline-continuity cache; the immutable signed purchase timestamp is not used as a renewal timestamp. Play ownership is checked on launch and Restore Purchases where available. An offline device cannot detect a refund, revocation or cancellation after the last successful check; cached Premium can remain active through the estimated annual window. When that window expires without a new successful check, entitlement becomes UNKNOWN and fails closed. The protected cache is not server-side receipt validation.

Note titles/bodies, checklist values, tags, reminder contents, filenames, backup payloads and search terms are not supplied to Billing, UMP or ad request APIs. CI uses fake Billing and an injected ad-startup gate; real Play purchases, regional UMP forms and live ad delivery require manual device/store QA. A Free-to-Premium upgrade removes the banner but cannot unload an SDK that was initialized earlier in the same process; a Premium-first cold start bypasses UMP and AdMob.



### Subscription renewal cache clarification

The signed `Purchase.purchaseTime` is the initial subscription signup timestamp and remains unchanged on renewal. After a successful online Play ownership query returns the active subscription, the app refreshes a 365-day encrypted annual offline-continuity cache from that verification time. In the no-backend design, an offline device cannot receive later refund/revocation/cancellation/expiry changes; the cached entitlement becomes UNKNOWN after that estimated annual period without another successful ownership check. This limitation is explicit and must not be described as server-side expiry verification.



The Android manifest merger removes the legacy Google Mobile Ads `MobileAdsInitProvider` as a defensive guard. GMA Next-Gen is initialized explicitly only after the entitlement is Free and UMP consent permits requests. UMP still receives the required manifest app ID. Instrumentation checks the final package provider list.



An unresolved offline entitlement is not treated as a confirmed Free downgrade. UNKNOWN suppresses ads and Premium-only actions but preserves existing revision history and scheduled-backup registrations. Free-tier revision pruning and schedule cancellation run only after a definite Free result.



## Phase 5 Android privacy and ad-compliance audit

The Phase 5 source review is documented in [docs/PRIVACY-AUDIT.md](docs/PRIVACY-AUDIT.md). Reviewed note, checklist, search, reminder, widget, local import/export, backup, Vault and SQLCipher code paths do not construct direct network requests or supply content to Billing, UMP or ad request builders. User-initiated sharing hands a selected file URI to another app; recipient-app handling is outside VibeSync's network boundary.

The app does not integrate a separate product-analytics or crash-reporting product. Free-tier GMA Next-Gen is configured with `disableSdkCrashReporting()`, which opts out of the SDK's default uncaught-exception handler and is covered by instrumentation. However, GMA itself still discloses app-interaction and diagnostic signals; this setting does not prove every SDK diagnostic is absent. The publisher must account for the exact-version provider signals in Play Data Safety; this must not be described as “no SDK diagnostics.” The app's source audit is not a substitute for a production APK/AAB network capture. Premium-first startup skips UMP/GMA; Play Billing ownership/product refresh still occurs separately.
